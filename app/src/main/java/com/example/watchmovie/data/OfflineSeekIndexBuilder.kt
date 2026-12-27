package com.example.watchmovie.data

import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.util.Locale
import kotlin.math.ceil

data class OfflineSegmentEntry(
    val offset: Long,
    val length: Long,
    val durationSec: Double,
    val isInitSegment: Boolean = false,
    val isDiscontinuity: Boolean = false
)

/**
 * Builds and resolves app-private VOD HLS byte-range playlists (`.lumaoff.m3u8`)
 * pointing directly at AES-128-CTR encrypted `.lumaoff` files.
 *
 * This gives Media3's `HlsMediaSource` exact segment boundaries, `#EXTINF` durations,
 * `#EXT-X-MAP` init headers for fMP4, and `#EXT-X-DISCONTINUITY` markers so seeking,
 * -10s/+10s skipping, and scrub bar dragging work instantaneously while the video bytes
 * remain 100% encrypted inside `.lumaoff`.
 */
object OfflineSeekIndexBuilder {

    const val PLAYLIST_SUFFIX = ".m3u8"
    const val SEGMENT_META_SUFFIX = ".segidx"

    fun playlistFileFor(videoFile: File): File = File("${videoFile.absolutePath}$PLAYLIST_SUFFIX")
    fun segmentMetaFileFor(videoFile: File): File = File("${videoFile.absolutePath}$SEGMENT_META_SUFFIX")

    fun writeLocalHlsPlaylist(
        videoFile: File,
        entries: List<OfflineSegmentEntry>,
        isFmp4: Boolean
    ): File? {
        val mediaEntries = entries.filter { !it.isInitSegment && it.length > 0L }
        if (mediaEntries.isEmpty()) return null
        val playlistFile = playlistFileFor(videoFile)
        val uriString = videoFile.toURI().toString()
        val version = if (isFmp4 || entries.any { it.isInitSegment }) 7 else 4
        val maxSegDur = mediaEntries.maxOfOrNull { it.durationSec }?.takeIf { it > 0.0 } ?: 6.0
        val targetDuration = ceil(maxSegDur).toInt().coerceAtLeast(1)

        val sb = StringBuilder(mediaEntries.size * 96 + 256)
        sb.append("#EXTM3U\n")
        sb.append("#EXT-X-VERSION:").append(version).append('\n')
        sb.append("#EXT-X-TARGETDURATION:").append(targetDuration).append('\n')
        sb.append("#EXT-X-MEDIA-SEQUENCE:0\n")
        sb.append("#EXT-X-PLAYLIST-TYPE:VOD\n")

        var initEmitted = false
        for (entry in entries) {
            if (entry.length <= 0L) continue
            if (entry.isInitSegment) {
                if (entry.isDiscontinuity && initEmitted) {
                    sb.append("#EXT-X-DISCONTINUITY\n")
                }
                sb.append("#EXT-X-MAP:URI=\"").append(uriString)
                    .append("\",BYTERANGE=\"").append(entry.length).append('@').append(entry.offset).append("\"\n")
                initEmitted = true
            } else {
                if (entry.isDiscontinuity) {
                    sb.append("#EXT-X-DISCONTINUITY\n")
                }
                val dur = if (entry.durationSec > 0.0 && entry.durationSec.isFinite()) entry.durationSec else 6.0
                sb.append("#EXTINF:").append(String.format(Locale.US, "%.3f", dur)).append(",\n")
                sb.append("#EXT-X-BYTERANGE:").append(entry.length).append('@').append(entry.offset).append('\n')
                sb.append(uriString).append('\n')
            }
        }
        sb.append("#EXT-X-ENDLIST\n")

        return runCatching {
            val tmp = File("${playlistFile.absolutePath}.tmp")
            tmp.writeText(sb.toString(), Charsets.UTF_8)
            if (playlistFile.exists()) playlistFile.delete()
            if (!tmp.renameTo(playlistFile)) {
                tmp.copyTo(playlistFile, overwrite = true)
                tmp.delete()
            }
            playlistFile
        }.getOrNull()
    }

    fun writeSegmentMeta(videoFile: File, entries: List<OfflineSegmentEntry>) {
        if (entries.isEmpty()) return
        runCatching {
            val text = buildString {
                for (e in entries) {
                    append(e.offset).append(',')
                        .append(e.length).append(',')
                        .append(String.format(Locale.US, "%.4f", e.durationSec)).append(',')
                        .append(if (e.isInitSegment) 1 else 0).append(',')
                        .append(if (e.isDiscontinuity) 1 else 0).append('\n')
                }
            }
            segmentMetaFileFor(videoFile).writeText(text, Charsets.UTF_8)
        }
    }

    fun readSegmentMeta(videoFile: File): List<OfflineSegmentEntry> {
        val meta = segmentMetaFileFor(videoFile)
        if (!meta.exists() || !meta.isFile) return emptyList()
        return runCatching {
            meta.readLines(Charsets.UTF_8).mapNotNull { line ->
                val parts = line.trim().split(',')
                if (parts.size < 5) return@mapNotNull null
                val offset = parts[0].toLongOrNull() ?: return@mapNotNull null
                val length = parts[1].toLongOrNull() ?: return@mapNotNull null
                val dur = parts[2].toDoubleOrNull() ?: 0.0
                val isInit = parts[3] == "1"
                val isDisc = parts[4] == "1"
                OfflineSegmentEntry(offset, length, dur, isInit, isDisc)
            }
        }.getOrDefault(emptyList())
    }

    /**
     * Ensures an existing `.lumaoff` file (including ones downloaded before `.m3u8` indexing)
     * has a seekable `.lumaoff.m3u8` sidecar if it is a concatenated fMP4 or MPEG-TS stream.
     *
     * Runs fast O(fragments) header-skipping IO for fMP4 and streaming packet scan for TS.
     * Returns `null` for standard progressive MP4/MKV/WebM files that already seek natively.
     */
    fun ensureSeekIndexForExistingFile(
        videoFile: File,
        formatHint: String,
        offlineRootDir: File,
        fallbackDurationMs: Long = 0L
    ): File? {
        if (!videoFile.exists() || !videoFile.isFile) return null
        val existingPlaylist = playlistFileFor(videoFile)
        if (existingPlaylist.exists() && existingPlaylist.length() > 32L) {
            return existingPlaylist
        }
        val savedMeta = readSegmentMeta(videoFile)
        if (savedMeta.isNotEmpty()) {
            val isFmp4Hint = formatHint.equals("FMP4", ignoreCase = true) ||
                savedMeta.any { it.isInitSegment }
            writeLocalHlsPlaylist(videoFile, savedMeta, isFmp4 = isFmp4Hint)?.let { return it }
        }

        return runCatching {
            PlaintextVaultReader(videoFile, offlineRootDir).use { reader ->
                val probeLen = minOf(512L, reader.payloadLength).toInt()
                if (probeLen < 16) return@use null
                val probe = ByteArray(probeLen)
                reader.readAt(0L, probe, 0, probeLen)

                val isMp4Header = probeLen >= 8 &&
                    probe[4] == 'f'.code.toByte() &&
                    probe[5] == 't'.code.toByte() &&
                    probe[6] == 'y'.code.toByte() &&
                    probe[7] == 'p'.code.toByte()

                val isTsHeader = probeLen >= 377 &&
                    probe[0] == 0x47.toByte() &&
                    probe[188] == 0x47.toByte() &&
                    probe[376] == 0x47.toByte()

                val hintUpper = formatHint.trim().uppercase(Locale.US)
                when {
                    isMp4Header || hintUpper == "FMP4" || hintUpper == "M4S" -> {
                        val fmp4Entries = indexConcatenatedFmp4(reader, fallbackDurationMs)
                        if (fmp4Entries.size >= 2) {
                            writeLocalHlsPlaylist(videoFile, fmp4Entries, isFmp4 = true)
                        } else {
                            null
                        }
                    }
                    isTsHeader || hintUpper == "TS" || hintUpper == "MPEGTS" -> {
                        val tsEntries = indexConcatenatedTs(reader, fallbackDurationMs)
                        if (tsEntries.size >= 2) {
                            writeLocalHlsPlaylist(videoFile, tsEntries, isFmp4 = false)
                        } else {
                            null
                        }
                    }
                    else -> null
                }
            }
        }.getOrNull()
    }

    /**
     * Walks top-level MP4 boxes skipping `mdat` payloads completely via random access.
     * Detects concatenated fMP4 (`ftyp` + `moov` + multiple `moof+mdat` pairs) and extracts
     * exact byte ranges + durations from `tfdt`/`mdhd` (or `trun`) headers.
     */
    internal fun indexConcatenatedFmp4(
        reader: PlaintextVaultReader,
        fallbackDurationMs: Long = 0L
    ): List<OfflineSegmentEntry> {
        val totalLen = reader.payloadLength
        var pos = 0L
        val hdr = ByteArray(16)
        var firstMoofOffset = -1L
        var hasSidxOrMfra = false
        val timescalesByTrack = HashMap<Int, Long>()
        val moofStarts = mutableListOf<Long>()
        val moofDecodeTimes = mutableListOf<Double>() // seconds, NaN if unavailable

        var guard = 0
        while (pos + 8L <= totalLen && guard++ < 50_000) {
            val read = reader.readAt(pos, hdr, 0, minOf(16L, totalLen - pos).toInt())
            if (read < 8) break
            var boxSize = readUInt32(hdr, 0)
            val boxType = String(hdr, 4, 4, Charsets.ISO_8859_1)
            var headerLen = 8L
            if (boxSize == 1L) {
                if (read < 16) break
                boxSize = readInt64(hdr, 8)
                headerLen = 16L
            } else if (boxSize == 0L) {
                boxSize = totalLen - pos
            }
            if (boxSize < headerLen || pos + boxSize > totalLen) break

            when (boxType) {
                "sidx", "mfra" -> hasSidxOrMfra = true
                "moov" -> {
                    if (firstMoofOffset < 0L && boxSize <= 4 * 1024 * 1024L) {
                        val moovBuf = ByteArray(boxSize.toInt())
                        reader.readAt(pos, moovBuf, 0, moovBuf.size)
                        parseMoovTimescales(moovBuf, headerLen.toInt(), moovBuf.size, timescalesByTrack)
                    }
                }
                "moof" -> {
                    if (firstMoofOffset < 0L) firstMoofOffset = pos
                    moofStarts.add(pos)
                    val readMoofSize = minOf(boxSize, 256 * 1024L).toInt()
                    val moofBuf = ByteArray(readMoofSize)
                    reader.readAt(pos, moofBuf, 0, readMoofSize)
                    moofDecodeTimes.add(parseMoofStartSeconds(moofBuf, headerLen.toInt(), moofBuf.size, timescalesByTrack))
                }
            }
            pos += boxSize
        }

        // Only build an HLS index when we actually have a multi-fragment fMP4 without a native seek table.
        if (firstMoofOffset <= 0L || moofStarts.size < 2 || hasSidxOrMfra) return emptyList()

        val entries = mutableListOf<OfflineSegmentEntry>()
        entries.add(
            OfflineSegmentEntry(
                offset = 0L,
                length = firstMoofOffset,
                durationSec = 0.0,
                isInitSegment = true
            )
        )

        val validDeltas = mutableListOf<Double>()
        for (i in 0 until moofStarts.lastIndex) {
            val t0 = moofDecodeTimes[i]
            val t1 = moofDecodeTimes[i + 1]
            if (!t0.isNaN() && !t1.isNaN() && t1 > t0 && (t1 - t0) < 120.0) {
                validDeltas.add(t1 - t0)
            }
        }
        val defaultSegDur = when {
            validDeltas.isNotEmpty() -> validDeltas.average()
            fallbackDurationMs > 0L -> (fallbackDurationMs / 1000.0) / moofStarts.size.toDouble()
            else -> 4.0
        }.coerceIn(0.5, 60.0)

        for (i in moofStarts.indices) {
            val start = moofStarts[i]
            val end = if (i + 1 < moofStarts.size) moofStarts[i + 1] else totalLen
            val segLen = end - start
            val t0 = moofDecodeTimes[i]
            val prevT = if (i > 0) moofDecodeTimes[i - 1] else Double.NaN
            val t1 = if (i + 1 < moofDecodeTimes.size) moofDecodeTimes[i + 1] else Double.NaN
            val isDisc = i > 0 && !prevT.isNaN() && !t0.isNaN() && t0 < prevT
            val dur = when {
                !t0.isNaN() && !t1.isNaN() && t1 > t0 && (t1 - t0) < 120.0 -> t1 - t0
                else -> defaultSegDur
            }
            entries.add(
                OfflineSegmentEntry(
                    offset = start,
                    length = segLen,
                    durationSec = dur,
                    isInitSegment = false,
                    isDiscontinuity = isDisc
                )
            )
        }
        return entries
    }

    /**
     * Scans a concatenated MPEG-TS stream in 188-byte packets to locate PAT (`PID 0x0000`)
     * segment boundaries and real PCR timestamps so old TS downloads also become seekable.
     */
    internal fun indexConcatenatedTs(
        reader: PlaintextVaultReader,
        fallbackDurationMs: Long = 0L
    ): List<OfflineSegmentEntry> {
        val totalLen = reader.payloadLength
        val chunkSize = 188 * 2048 // ~385 KB aligned to 188-byte TS packets
        val buf = ByteArray(chunkSize)
        var pos = 0L
        var lastCutOffset = 0L
        var lastCutPtsSec = Double.NaN
        var lastSeenPtsSec = Double.NaN
        val rawCuts = mutableListOf<Pair<Long, Double>>() // (offset, ptsSec)
        rawCuts.add(0L to Double.NaN)

        val minSegBytes = 188L * 1000L // ~188 KB minimum between segment cuts
        val maxSegBytes = 188L * 12000L // ~2.25 MB fallback cut if PAT is rare

        while (pos + 188L <= totalLen) {
            val toRead = minOf(chunkSize.toLong(), totalLen - pos).toInt()
            val aligned = toRead - (toRead % 188)
            if (aligned < 188) break
            val read = reader.readAt(pos, buf, 0, aligned)
            if (read < 188) break

            var i = 0
            while (i + 188 <= read) {
                if (buf[i] == 0x47.toByte()) {
                    val b1 = buf[i + 1].toInt() and 0xFF
                    val b2 = buf[i + 2].toInt() and 0xFF
                    val pid = ((b1 and 0x1F) shl 8) or b2
                    val pusi = (b1 and 0x40) != 0
                    val afc = (buf[i + 3].toInt() ushr 4) and 0x03
                    val pktOffset = pos + i

                    if (afc == 2 || afc == 3) {
                        val afLen = buf[i + 4].toInt() and 0xFF
                        if (afLen >= 7 && i + 12 <= read) {
                            val flags = buf[i + 5].toInt() and 0xFF
                            if ((flags and 0x10) != 0) { // PCR flag
                                val pcrBase = ((buf[i + 6].toLong() and 0xFFL) shl 25) or
                                    ((buf[i + 7].toLong() and 0xFFL) shl 17) or
                                    ((buf[i + 8].toLong() and 0xFFL) shl 9) or
                                    ((buf[i + 9].toLong() and 0xFFL) shl 1) or
                                    ((buf[i + 10].toLong() and 0x80L) ushr 7)
                                val pcrSec = pcrBase / 90_000.0
                                lastSeenPtsSec = pcrSec
                                if (rawCuts.last().second.isNaN() && pktOffset - rawCuts.last().first < 256 * 1024L) {
                                    rawCuts[rawCuts.lastIndex] = rawCuts.last().first to pcrSec
                                    lastCutPtsSec = pcrSec
                                }
                            }
                        }
                    }

                    val distFromLast = pktOffset - lastCutOffset
                    val isPatBoundary = pid == 0 && pusi && distFromLast >= minSegBytes
                    val isForcedBoundary = pid == 0 && pusi && distFromLast >= maxSegBytes
                    if (isPatBoundary || isForcedBoundary) {
                        val ptsDelta = if (!lastCutPtsSec.isNaN() && !lastSeenPtsSec.isNaN()) {
                            lastSeenPtsSec - lastCutPtsSec
                        } else {
                            Double.NaN
                        }
                        if (ptsDelta.isNaN() || ptsDelta >= 1.5 || ptsDelta < 0.0 || isForcedBoundary) {
                            rawCuts.add(pktOffset to lastSeenPtsSec)
                            lastCutOffset = pktOffset
                            lastCutPtsSec = lastSeenPtsSec
                        }
                    }
                }
                i += 188
            }
            pos += read
        }

        if (rawCuts.size < 2) return emptyList()

        val validDeltas = mutableListOf<Double>()
        for (i in 0 until rawCuts.lastIndex) {
            val t0 = rawCuts[i].second
            val t1 = rawCuts[i + 1].second
            if (!t0.isNaN() && !t1.isNaN() && t1 > t0 && (t1 - t0) < 120.0) {
                validDeltas.add(t1 - t0)
            }
        }
        val avgDur = when {
            validDeltas.isNotEmpty() -> validDeltas.average()
            fallbackDurationMs > 0L -> (fallbackDurationMs / 1000.0) / rawCuts.size.toDouble()
            else -> 4.0
        }.coerceIn(0.5, 60.0)

        val entries = mutableListOf<OfflineSegmentEntry>()
        for (i in rawCuts.indices) {
            val start = rawCuts[i].first
            val end = if (i + 1 < rawCuts.size) rawCuts[i + 1].first else totalLen
            if (end <= start) continue
            val t0 = rawCuts[i].second
            val t1 = if (i + 1 < rawCuts.size) rawCuts[i + 1].second else lastSeenPtsSec
            val isDisc = !t0.isNaN() && !t1.isNaN() && (t1 + 0.5 < t0)
            val dur = if (!t0.isNaN() && !t1.isNaN() && t1 > t0 && (t1 - t0) < 120.0) {
                t1 - t0
            } else {
                avgDur
            }
            entries.add(
                OfflineSegmentEntry(
                    offset = start,
                    length = end - start,
                    durationSec = dur,
                    isInitSegment = false,
                    isDiscontinuity = isDisc
                )
            )
        }
        return entries
    }

    private fun parseMoovTimescales(
        buf: ByteArray,
        start: Int,
        end: Int,
        out: MutableMap<Int, Long>
    ) {
        var pos = start
        while (pos + 8 <= end) {
            var size = readUInt32(buf, pos).toInt()
            val type = String(buf, pos + 4, 4, Charsets.ISO_8859_1)
            if (size == 1 && pos + 16 <= end) size = readInt64(buf, pos + 8).toInt()
            if (size <= 0 || size == 0) size = end - pos
            if (size < 8 || pos + size > end) break
            if (type == "trak") {
                parseTrakTimescale(buf, pos + 8, pos + size, out)
            }
            pos += size
        }
    }

    private fun parseTrakTimescale(
        buf: ByteArray,
        start: Int,
        end: Int,
        out: MutableMap<Int, Long>
    ) {
        var trackId = 0
        var timescale = 0L
        var pos = start
        while (pos + 8 <= end) {
            val size = readUInt32(buf, pos).toInt()
            val type = String(buf, pos + 4, 4, Charsets.ISO_8859_1)
            if (size < 8 || pos + size > end) break
            when (type) {
                "tkhd" -> {
                    if (pos + 24 <= pos + size) {
                        val ver = buf[pos + 8].toInt() and 0xFF
                        val idOff = if (ver == 1) pos + 28 else pos + 20
                        if (idOff + 4 <= pos + size) trackId = readUInt32(buf, idOff).toInt()
                    }
                }
                "mdia" -> {
                    var mp = pos + 8
                    val mEnd = pos + size
                    while (mp + 8 <= mEnd) {
                        val ms = readUInt32(buf, mp).toInt()
                        val mt = String(buf, mp + 4, 4, Charsets.ISO_8859_1)
                        if (ms < 8 || mp + ms > mEnd) break
                        if (mt == "mdhd" && mp + 24 <= mp + ms) {
                            val ver = buf[mp + 8].toInt() and 0xFF
                            val tsOff = if (ver == 1) mp + 28 else mp + 20
                            if (tsOff + 4 <= mp + ms) timescale = readUInt32(buf, tsOff)
                        }
                        mp += ms
                    }
                }
            }
            pos += size
        }
        if (trackId > 0 && timescale > 0L) {
            out[trackId] = timescale
        }
    }

    private fun parseMoofStartSeconds(
        buf: ByteArray,
        start: Int,
        end: Int,
        timescales: Map<Int, Long>
    ): Double {
        var pos = start
        while (pos + 8 <= end) {
            val size = readUInt32(buf, pos).toInt()
            val type = String(buf, pos + 4, 4, Charsets.ISO_8859_1)
            if (size < 8 || pos + size > end) break
            if (type == "traf") {
                var tp = pos + 8
                val tEnd = pos + size
                var trackId = 0
                var decodeTime = -1L
                while (tp + 8 <= tEnd) {
                    val ts = readUInt32(buf, tp).toInt()
                    val tt = String(buf, tp + 4, 4, Charsets.ISO_8859_1)
                    if (ts < 8 || tp + ts > tEnd) break
                    if (tt == "tfhd" && tp + 16 <= tp + ts) {
                        trackId = readUInt32(buf, tp + 12).toInt()
                    } else if (tt == "tfdt" && tp + 16 <= tp + ts) {
                        val ver = buf[tp + 8].toInt() and 0xFF
                        decodeTime = if (ver == 1 && tp + 20 <= tp + ts) {
                            readInt64(buf, tp + 12)
                        } else {
                            readUInt32(buf, tp + 12)
                        }
                    }
                    tp += ts
                }
                val scale = timescales[trackId] ?: timescales.values.firstOrNull() ?: 0L
                if (decodeTime >= 0L && scale > 0L) {
                    return decodeTime.toDouble() / scale.toDouble()
                }
            }
            pos += size
        }
        return Double.NaN
    }

    private fun readUInt32(buf: ByteArray, off: Int): Long =
        ((buf[off].toLong() and 0xFFL) shl 24) or
            ((buf[off + 1].toLong() and 0xFFL) shl 16) or
            ((buf[off + 2].toLong() and 0xFFL) shl 8) or
            (buf[off + 3].toLong() and 0xFFL)

    private fun readInt64(buf: ByteArray, off: Int): Long =
        ByteBuffer.wrap(buf, off, 8).long

    internal class PlaintextVaultReader(
        videoFile: File,
        offlineRootDir: File
    ) : AutoCloseable {
        private val raf = RandomAccessFile(videoFile, "r")
        private val totalDiskLen = raf.length()
        private val salt: ByteArray?
        private val fileKey: ByteArray?
        private val dataStart: Long
        val payloadLength: Long

        init {
            val detectedSalt = if (totalDiskLen >= LumaOfflineVault.HEADER_SIZE) {
                val hdr = ByteArray(LumaOfflineVault.HEADER_SIZE)
                raf.seek(0L)
                raf.readFully(hdr)
                if (LumaOfflineVault.hasVaultMagic(hdr)) hdr.copyOfRange(8, 16) else null
            } else {
                null
            }
            if (detectedSalt != null) {
                salt = detectedSalt
                val master = LumaOfflineVault.ensureNoMediaAndKey(offlineRootDir)
                fileKey = LumaOfflineVault.deriveFileKey(master, detectedSalt)
                dataStart = LumaOfflineVault.HEADER_SIZE.toLong()
                payloadLength = (totalDiskLen - dataStart).coerceAtLeast(0L)
            } else {
                salt = null
                fileKey = null
                dataStart = 0L
                payloadLength = totalDiskLen
            }
        }

        fun readAt(plainOffset: Long, buffer: ByteArray, bufferOffset: Int, length: Int): Int {
            if (plainOffset >= payloadLength || length <= 0) return 0
            val toRead = minOf(length.toLong(), payloadLength - plainOffset).toInt()
            raf.seek(dataStart + plainOffset)
            val read = raf.read(buffer, bufferOffset, toRead)
            if (read <= 0) return 0
            val k = fileKey
            val s = salt
            if (k != null && s != null) {
                LumaOfflineVault.xorCtr(k, s, plainOffset, buffer, bufferOffset, read)
            }
            return read
        }

        override fun close() {
            raf.close()
        }
    }
}
