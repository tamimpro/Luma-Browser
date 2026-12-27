package com.example

import com.example.watchmovie.data.LumaOfflineVault
import com.example.watchmovie.data.OfflineSeekIndexBuilder
import com.example.watchmovie.data.OfflineSegmentEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.file.Files

class OfflineSeekIndexBuilderTest {

    @Test
    fun writeLocalHlsPlaylist_emitsValidVodByteRangePlaylistForFmp4() {
        val tempDir = Files.createTempDirectory("luma_hls_idx_test").toFile()
        try {
            val videoFile = File(tempDir, "movie.lumaoff")
            videoFile.writeBytes(ByteArray(2048))

            val entries = listOf(
                OfflineSegmentEntry(offset = 0L, length = 512L, durationSec = 0.0, isInitSegment = true),
                OfflineSegmentEntry(offset = 512L, length = 500L, durationSec = 4.2),
                OfflineSegmentEntry(offset = 1012L, length = 520L, durationSec = 4.8, isDiscontinuity = true),
                OfflineSegmentEntry(offset = 1532L, length = 516L, durationSec = 3.5)
            )

            val playlistFile = OfflineSeekIndexBuilder.writeLocalHlsPlaylist(videoFile, entries, isFmp4 = true)
            assertNotNull(playlistFile)
            val content = playlistFile!!.readText(Charsets.UTF_8)
            assertTrue(content.contains("#EXTM3U"))
            assertTrue(content.contains("#EXT-X-VERSION:7"))
            assertTrue(content.contains("#EXT-X-PLAYLIST-TYPE:VOD"))
            assertTrue(content.contains("#EXT-X-TARGETDURATION:5"))
            assertTrue(content.contains("#EXT-X-MAP:URI=\"${videoFile.toURI()}\",BYTERANGE=\"512@0\""))
            assertTrue(content.contains("#EXTINF:4.200,"))
            assertTrue(content.contains("#EXT-X-BYTERANGE:500@512"))
            assertTrue(content.contains("#EXT-X-DISCONTINUITY\n#EXTINF:4.800,"))
            assertTrue(content.contains("#EXT-X-ENDLIST"))
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun ensureSeekIndexForExistingFile_buildsIndexForEncryptedConcatenatedFmp4() {
        val tempDir = Files.createTempDirectory("luma_fmp4_retro_test").toFile()
        try {
            val ftyp = mp4Box("ftyp", "isom\u0000\u0000\u0002\u0000isom".toByteArray(Charsets.ISO_8859_1))
            val tkhd = fullBox("tkhd", 0, ByteBuffer.allocate(20).putInt(0).putInt(0).putInt(1).putInt(0).putInt(0).array())
            val mdhd = fullBox("mdhd", 0, ByteBuffer.allocate(16).putInt(0).putInt(0).putInt(1000).putInt(0).array())
            val mdia = mp4Box("mdia", mdhd)
            val trak = mp4Box("trak", tkhd + mdia)
            val moov = mp4Box("moov", trak)

            val moof1 = buildMoof(trackId = 1, baseDecodeTime = 0L)
            val mdat1 = mp4Box("mdat", ByteArray(64) { 0x11 })
            val moof2 = buildMoof(trackId = 1, baseDecodeTime = 4000L)
            val mdat2 = mp4Box("mdat", ByteArray(64) { 0x22 })
            // Discontinuity reset back to 0 should place marker before segment 3 (index 2).
            val moof3 = buildMoof(trackId = 1, baseDecodeTime = 0L)
            val mdat3 = mp4Box("mdat", ByteArray(64) { 0x33 })

            val payload = concat(ftyp, moov, moof1, mdat1, moof2, mdat2, moof3, mdat3)
            val videoFile = writeEncryptedVaultFile(tempDir, "gopal.lumaoff", payload)

            val playlistFile = OfflineSeekIndexBuilder.ensureSeekIndexForExistingFile(
                videoFile = videoFile,
                formatHint = "FMP4",
                offlineRootDir = tempDir,
                fallbackDurationMs = 12_000L
            )
            assertNotNull("Expected retroactive .m3u8 seek index for concatenated fMP4", playlistFile)
            val text = playlistFile!!.readText(Charsets.UTF_8)
            assertTrue(text.contains("#EXT-X-VERSION:7"))
            assertTrue(text.contains("#EXT-X-MAP:"))
            assertTrue(text.contains("#EXTINF:4.000,"))
            val seg3Offset = ftyp.size + moov.size + moof1.size + mdat1.size + moof2.size + mdat2.size
            assertTrue(
                "Discontinuity marker must precede segment 3 (where tfdt resets to 0)",
                text.contains("#EXT-X-DISCONTINUITY\n#EXTINF:4.000,\n#EXT-X-BYTERANGE:${moof3.size + mdat3.size}@$seg3Offset")
            )
            assertTrue(text.contains("#EXT-X-ENDLIST"))
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun ensureSeekIndexForExistingFile_returnsNullForProgressiveMp4() {
        val tempDir = Files.createTempDirectory("luma_prog_mp4_test").toFile()
        try {
            val ftyp = mp4Box("ftyp", "isom\u0000\u0000\u0002\u0000isom".toByteArray(Charsets.ISO_8859_1))
            val moov = mp4Box("moov", ByteArray(32))
            val mdat = mp4Box("mdat", ByteArray(128))
            val videoFile = writeEncryptedVaultFile(tempDir, "prog.lumaoff", concat(ftyp, moov, mdat))

            val playlistFile = OfflineSeekIndexBuilder.ensureSeekIndexForExistingFile(
                videoFile = videoFile,
                formatHint = "MP4",
                offlineRootDir = tempDir,
                fallbackDurationMs = 60_000L
            )
            assertNull(playlistFile)
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun ensureSeekIndexForExistingFile_buildsIndexForEncryptedConcatenatedTs() {
        val tempDir = Files.createTempDirectory("luma_ts_retro_test").toFile()
        try {
            // ~500 KB TS payload with PAT (PID 0x0000, PUSI=1) at 0s and ~220 KB, with PCR values 0s and 5s.
            val packetCount = 2400
            val payload = ByteArray(packetCount * 188)
            for (p in 0 until packetCount) {
                val base = p * 188
                payload[base] = 0x47.toByte()
                when (p) {
                    0, 1200 -> {
                        // PAT PID 0x0000, PUSI=1, adaptation+payload
                        payload[base + 1] = 0x40.toByte()
                        payload[base + 2] = 0x00.toByte()
                        payload[base + 3] = 0x10.toByte()
                    }
                    10, 600, 1150, 1210 -> {
                        // Video PID 0x0100 with adaptation field + PCR flag
                        payload[base + 1] = 0x01.toByte()
                        payload[base + 2] = 0x00.toByte()
                        payload[base + 3] = 0x30.toByte()
                        payload[base + 4] = 0x07.toByte() // adaptation length
                        payload[base + 5] = 0x10.toByte() // PCR flag
                        val pcrBase = when (p) {
                            10 -> 90_000L   // 1s
                            600 -> 270_000L // 3s
                            1150 -> 450_000L // 5s
                            else -> 540_000L // 6s
                        }
                        payload[base + 6] = ((pcrBase ushr 25) and 0xFFL).toByte()
                        payload[base + 7] = ((pcrBase ushr 17) and 0xFFL).toByte()
                        payload[base + 8] = ((pcrBase ushr 9) and 0xFFL).toByte()
                        payload[base + 9] = ((pcrBase ushr 1) and 0xFFL).toByte()
                        payload[base + 10] = ((pcrBase and 0x01L) shl 7).toByte()
                    }
                    else -> {
                        payload[base + 1] = 0x01.toByte()
                        payload[base + 2] = 0x00.toByte()
                        payload[base + 3] = 0x10.toByte()
                    }
                }
            }
            val videoFile = writeEncryptedVaultFile(tempDir, "stream.lumaoff", payload)

            val playlistFile = OfflineSeekIndexBuilder.ensureSeekIndexForExistingFile(
                videoFile = videoFile,
                formatHint = "TS",
                offlineRootDir = tempDir,
                fallbackDurationMs = 10_000L
            )
            assertNotNull("Expected retroactive .m3u8 seek index for concatenated TS", playlistFile)
            val text = playlistFile!!.readText(Charsets.UTF_8)
            assertTrue(text.contains("#EXT-X-VERSION:4"))
            assertTrue(text.contains("#EXT-X-BYTERANGE:"))
            assertTrue(text.contains("#EXT-X-ENDLIST"))
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun detailPageAndSeekIndex_wiringChecks() {
        val controllerSrc = File("src/main/java/com/example/watchmovie/player/WatchPlayerController.kt").readText()
        assertTrue(controllerSrc.contains("OfflineSeekIndexBuilder.ensureSeekIndexForExistingFile"))
        assertTrue(controllerSrc.contains("OfflineSeekIndexBuilder.playlistFileFor"))
        assertTrue(controllerSrc.contains("prepareMediaItem(activeStream, req.subtitles, isOfflineLocal = isLocal"))

        val catalogSrc = File("src/main/java/com/example/watchmovie/ui/WatchMovieCatalogScreen.kt").readText()
        assertTrue(catalogSrc.contains("MoviePosterCard(item = item, onClick = { onOpenDetail(item) })"))
        assertTrue(catalogSrc.contains("MoviePosterCard(item = movie, onClick = { onOpenDetail(movie) })"))

        val rootSrc = File("src/main/java/com/example/watchmovie/ui/WatchMovieRoot.kt").readText()
        assertEquals(4, Regex("""onOpenDetail\s*=\s*\{\s*watchViewModel\.openDetail\(it\)\s*\}""").findAll(rootSrc).count())

        val detailSrc = File("src/main/java/com/example/watchmovie/ui/WatchMovieDetailScreen.kt").readText()
        assertTrue(detailSrc.contains("watch_detail_poster"))
        assertTrue(detailSrc.contains("Save for Offline"))
        assertTrue(detailSrc.contains("detail != null && detail.streams.isNotEmpty() && !isMultiEpisodeSeries"))

        val vmSrc = File("src/main/java/com/example/watchmovie/ui/WatchMovieViewModel.kt").readText()
        assertTrue(vmSrc.contains("targetDetail?.seasons?.flatMap { it.episodes }?.singleOrNull()"))
    }

    private fun writeEncryptedVaultFile(rootDir: File, name: String, plainPayload: ByteArray): File {
        val master = LumaOfflineVault.ensureNoMediaAndKey(rootDir)
        val salt = ByteArray(8) { (it + 7).toByte() }
        val fileKey = LumaOfflineVault.deriveFileKey(master, salt)
        val encrypted = plainPayload.copyOf()
        LumaOfflineVault.xorCtr(fileKey, salt, 0L, encrypted, 0, encrypted.size)
        val file = File(rootDir, name)
        file.outputStream().use { out ->
            out.write(LumaOfflineVault.buildVaultHeader(salt))
            out.write(encrypted)
        }
        return file
    }

    private fun buildMoof(trackId: Int, baseDecodeTime: Long): ByteArray {
        val tfhd = fullBox("tfhd", 0, ByteBuffer.allocate(4).putInt(trackId).array())
        val tfdt = fullBox("tfdt", 1, ByteBuffer.allocate(8).putLong(baseDecodeTime).array())
        val traf = mp4Box("traf", tfhd + tfdt)
        return mp4Box("moof", traf)
    }

    private fun fullBox(type: String, version: Int, body: ByteArray): ByteArray {
        val full = ByteArray(4 + body.size)
        full[0] = version.toByte()
        System.arraycopy(body, 0, full, 4, body.size)
        return mp4Box(type, full)
    }

    private fun mp4Box(type: String, body: ByteArray): ByteArray {
        val size = 8 + body.size
        val out = ByteArray(size)
        ByteBuffer.wrap(out).putInt(size)
        val typeBytes = type.toByteArray(Charsets.ISO_8859_1)
        System.arraycopy(typeBytes, 0, out, 4, 4)
        System.arraycopy(body, 0, out, 8, body.size)
        return out
    }

    private fun concat(vararg arrays: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        for (a in arrays) out.write(a)
        return out.toByteArray()
    }
}
