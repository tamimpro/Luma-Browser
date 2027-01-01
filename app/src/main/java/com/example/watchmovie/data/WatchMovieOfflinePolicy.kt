package com.example.watchmovie.data

import com.example.watchmovie.model.WatchMediaItem
import com.example.watchmovie.model.WatchPlaybackRequest
import org.json.JSONObject
import java.io.File
import java.net.URI
import java.security.MessageDigest
import java.util.Locale

data class WatchOfflineLiveProgress(
    val speedBytesPerSec: Long = 0L,
    val etaSeconds: Long = -1L
)

data class WatchOfflineStorageSummary(
    val usedBytes: Long = 0L,
    val availableBytes: Long = 0L,
    val completedMovies: Int = 0,
    val completedEpisodes: Int = 0,
    val activeCount: Int = 0,
    val waitingCount: Int = 0,
    val pausedCount: Int = 0,
    val failedCount: Int = 0
)

class TransientHttpException(val statusCode: Int, message: String) : java.io.IOException(message)

data class HlsSegmentSpec(
    val url: String,
    val byteRangeStart: Long = -1L,
    val byteRangeEnd: Long = -1L,
    val keyMethod: String = "",
    val keyUri: String = "",
    val keyIvHex: String = "",
    val mediaSequence: Long = 0L,
    val isInitSegment: Boolean = false,
    val durationSec: Double = 0.0,
    val isDiscontinuity: Boolean = false
)

sealed interface HlsPlaylistParseResult {
    data class MasterPlaylist(val bestVariantUrl: String, val qualityLabel: String) : HlsPlaylistParseResult
    data class MediaPlaylist(
        val segments: List<HlsSegmentSpec>,
        val isFmp4: Boolean = false,
        val totalDurationMs: Long = 0L
    ) : HlsPlaylistParseResult {
        val segmentUrls: List<String> get() = segments.map { it.url }
    }
    data class Unsupported(val reason: String) : HlsPlaylistParseResult
}

object WatchOfflinePolicy {
    const val OFFLINE_DIR_NAME = "watch_offline"
    const val THUMBS_DIR_NAME = "thumbs"
    const val SUBS_DIR_NAME = "subs"
    const val MAX_CONCURRENT_DOWNLOADS = 2
    const val MAX_TRANSIENT_RETRIES = 3

    fun isTransientHttpStatus(code: Int): Boolean =
        code == 408 || code == 425 || code == 429 || code in 500..599

    fun isTransientNetworkError(throwable: Throwable?): Boolean {
        var cur: Throwable? = throwable
        var depth = 0
        while (cur != null && depth < 6) {
            when (cur) {
                is TransientHttpException -> return true
                is java.net.UnknownHostException,
                is java.net.SocketTimeoutException,
                is java.net.ConnectException,
                is java.net.NoRouteToHostException,
                is java.net.SocketException,
                is java.io.EOFException,
                is java.io.InterruptedIOException,
                is javax.net.ssl.SSLException -> return true
            }
            val msg = cur.message.orEmpty().lowercase(Locale.US)
            if (msg.contains("unable to resolve host") ||
                msg.contains("network is unreachable") ||
                msg.contains("connection reset") ||
                msg.contains("connection abort") ||
                msg.contains("broken pipe") ||
                msg.contains("timeout") ||
                msg.contains("timed out") ||
                msg.contains("unexpected end of stream") ||
                msg.contains("software caused connection abort") ||
                msg.contains("no internet")
            ) {
                return true
            }
            cur = cur.cause
            depth++
        }
        return false
    }

    fun isActiveOrQueuedStatus(status: String): Boolean =
        status == WatchOfflineStatus.DOWNLOADING ||
            status == WatchOfflineStatus.QUEUED ||
            status == WatchOfflineStatus.WAITING_FOR_NETWORK

    fun retryBackoffMs(attemptIndex: Int): Long = when (attemptIndex) {
        0 -> 1_500L
        1 -> 3_000L
        else -> 6_000L
    }

    fun buildOfflineKey(itemId: String, seasonNumber: Int = 0, episodeNumber: Int = 0): String =
        if (episodeNumber > 0) {
            WatchPlaybackRequest.buildEpisodeProgressKey(itemId, seasonNumber, episodeNumber)
        } else {
            itemId
        }

    fun buildSafeFileStem(offlineKey: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(offlineKey.toByteArray(Charsets.UTF_8))
            .take(12)
            .joinToString("") { "%02x".format(it) }
        val clean = offlineKey.replace(Regex("[^a-zA-Z0-9_-]"), "_").take(32).trim('_')
        return if (clean.isNotEmpty()) "${clean}_$digest" else "video_$digest"
    }

    fun inferVideoExtension(remoteUrl: String, formatHint: String = "", mimeType: String = ""): String {
        val hint = formatHint.trim().uppercase(Locale.US)
        val mime = mimeType.trim().lowercase(Locale.US)
        val path = runCatching { URI(remoteUrl).rawPath.orEmpty().lowercase(Locale.US) }.getOrDefault(remoteUrl.lowercase(Locale.US))
        return when {
            hint == "HLS" || hint == "M3U8" || path.endsWith(".m3u8") -> "ts"
            hint == "MKV" || path.endsWith(".mkv") || mime.contains("matroska") -> "mkv"
            hint == "WEBM" || path.endsWith(".webm") || mime.contains("webm") -> "webm"
            hint == "MOV" || path.endsWith(".mov") || mime.contains("quicktime") -> "mov"
            hint == "TS" || path.endsWith(".ts") || mime.contains("mp2t") -> "ts"
            else -> "mp4"
        }
    }

    fun isHlsUrl(url: String, formatHint: String = ""): Boolean {
        val hint = formatHint.trim().uppercase(Locale.US)
        if (hint == "HLS" || hint == "M3U8") return true
        val lower = url.trim().lowercase(Locale.US)
        return lower.contains(".m3u8")
    }

    fun isSafeOfflineFile(filePath: String, offlineRootDir: File): Boolean =
        resolveExistingOfflineFile(filePath, offlineRootDir) != null

    /**
     * Resolves a stored offline vault path safely inside [offlineRootDir].
     * If the absolute directory prefix shifted across an OS/app update (for example
     * `/data/data/...` vs `/data/user/0/...`), falls back to matching the safe basename
     * directly inside [offlineRootDir] so completed downloads are never falsely lost.
     */
    fun resolveExistingOfflineFile(filePath: String, offlineRootDir: File): File? {
        if (filePath.isBlank()) return null
        return runCatching {
            val rootCanonical = offlineRootDir.canonicalFile
            val rootPrefix = rootCanonical.path + File.separator
            val direct = File(filePath).canonicalFile
            if (direct.path.startsWith(rootPrefix) && LumaOfflineVault.isPlayableVaultFile(direct)) {
                return@runCatching direct
            }
            val safeName = File(filePath).name
            if (safeName.isBlank() || safeName == "." || safeName == ".." ||
                safeName.contains('/') || safeName.contains('\\')
            ) {
                return@runCatching null
            }
            val relocated = File(rootCanonical, safeName).canonicalFile
            if (relocated.path.startsWith(rootPrefix) && LumaOfflineVault.isPlayableVaultFile(relocated)) {
                relocated
            } else {
                null
            }
        }.getOrNull()
    }

    fun resolveExistingThumbFile(filePath: String, thumbsDir: File): File? {
        if (filePath.isBlank()) return null
        return runCatching {
            val rootCanonical = thumbsDir.canonicalFile
            val rootPrefix = rootCanonical.path + File.separator
            val direct = File(filePath).canonicalFile
            if (direct.path.startsWith(rootPrefix) && direct.exists() && direct.isFile && direct.length() > 0L) {
                return@runCatching direct
            }
            val safeName = File(filePath).name
            if (safeName.isBlank() || safeName == "." || safeName == ".." ||
                safeName.contains('/') || safeName.contains('\\')
            ) {
                return@runCatching null
            }
            val relocated = File(rootCanonical, safeName).canonicalFile
            if (relocated.path.startsWith(rootPrefix) && relocated.exists() && relocated.isFile && relocated.length() > 0L) {
                relocated
            } else {
                null
            }
        }.getOrNull()
    }

    fun serializeHeaders(headers: Map<String, String>): String {
        val safe = headers.filter { (k, v) ->
            val key = k.trim().lowercase(Locale.US)
            (key == "referer" || key == "origin" || key == "user-agent") && v.isNotBlank()
        }
        if (safe.isEmpty()) return ""
        val obj = JSONObject()
        safe.forEach { (k, v) -> obj.put(k, v) }
        return obj.toString()
    }

    fun deserializeHeaders(headersJson: String): Map<String, String> {
        if (headersJson.isBlank()) return emptyMap()
        return runCatching {
            val obj = JSONObject(headersJson)
            buildMap {
                val keys = obj.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    val value = obj.optString(key, "")
                    if (value.isNotBlank()) put(key, value)
                }
            }
        }.getOrDefault(emptyMap())
    }

    fun progressFraction(entity: MovieOfflineVideoEntity): Float {
        if (entity.status == WatchOfflineStatus.COMPLETED) return 1f
        if (entity.totalSegments > 0) {
            return (entity.downloadedSegments.toFloat() / entity.totalSegments.toFloat()).coerceIn(0f, 1f)
        }
        if (entity.totalBytes > 0L) {
            return (entity.downloadedBytes.toFloat() / entity.totalBytes.toFloat()).coerceIn(0f, 1f)
        }
        return 0f
    }

    fun progressPercent(entity: MovieOfflineVideoEntity): Int =
        (progressFraction(entity) * 100f).toInt().coerceIn(0, 100)

    fun formatBytes(bytes: Long): String {
        if (bytes <= 0L) return "0 MB"
        val kb = 1024.0
        val mb = kb * 1024.0
        val gb = mb * 1024.0
        return when {
            bytes >= gb -> String.format(Locale.US, "%.2f GB", bytes / gb)
            bytes >= mb -> String.format(Locale.US, "%.1f MB", bytes / mb)
            bytes >= kb -> String.format(Locale.US, "%.0f KB", bytes / kb)
            else -> "$bytes B"
        }
    }

    fun formatSpeed(bytesPerSec: Long): String {
        if (bytesPerSec <= 0L) return ""
        return "${formatBytes(bytesPerSec)}/s"
    }

    fun formatEta(etaSeconds: Long): String {
        if (etaSeconds <= 0L) return ""
        val h = etaSeconds / 3600L
        val m = (etaSeconds % 3600L) / 60L
        val s = etaSeconds % 60L
        return when {
            h > 0L -> "${h}h ${m}m left"
            m > 0L -> "${m}m ${s}s left"
            else -> "${s}s left"
        }
    }

    fun parseHlsPlaylist(
        playlistUrl: String,
        playlistBody: String,
        preferredQualityHeight: Int = 720
    ): HlsPlaylistParseResult {
        val lines = playlistBody.lines().map { it.trim() }.filter { it.isNotEmpty() }
        if (lines.none { it.startsWith("#EXTM3U") }) {
            return HlsPlaylistParseResult.Unsupported("Not a valid HLS playlist.")
        }
        val baseUri = runCatching { URI(playlistUrl) }.getOrNull()
            ?: return HlsPlaylistParseResult.Unsupported("Invalid playlist URL.")

        // Master playlist: select best variant close to preferred quality (or highest if <= 0).
        if (lines.any { it.startsWith("#EXT-X-STREAM-INF") }) {
            data class Variant(val url: String, val height: Int, val bandwidth: Long, val label: String)
            val variants = mutableListOf<Variant>()
            var i = 0
            while (i < lines.size) {
                val line = lines[i]
                if (line.startsWith("#EXT-X-STREAM-INF")) {
                    val resMatch = Regex("""RESOLUTION=\d+x(\d+)""", RegexOption.IGNORE_CASE).find(line)
                    val bwMatch = Regex("""BANDWIDTH=(\d+)""", RegexOption.IGNORE_CASE).find(line)
                    val height = resMatch?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
                    val bw = bwMatch?.groupValues?.getOrNull(1)?.toLongOrNull() ?: 0L
                    var j = i + 1
                    while (j < lines.size && lines[j].startsWith("#")) j++
                    if (j < lines.size) {
                        val resolved = runCatching { baseUri.resolve(lines[j]).toString() }.getOrNull().orEmpty()
                        if (resolved.startsWith("https://", ignoreCase = true) || resolved.startsWith("http://", ignoreCase = true)) {
                            val label = if (height > 0) "${height}p" else ""
                            variants.add(Variant(resolved, height, bw, label))
                        }
                    }
                    i = j
                }
                i++
            }
            if (variants.isEmpty()) {
                return HlsPlaylistParseResult.Unsupported("No downloadable stream qualities found.")
            }
            val chosen = if (preferredQualityHeight > 0) {
                variants.filter { it.height in 1..preferredQualityHeight }.maxByOrNull { it.height * 1_000_000L + it.bandwidth / 1000L }
                    ?: variants.minByOrNull { kotlin.math.abs((it.height.takeIf { h -> h > 0 } ?: 720) - preferredQualityHeight) }
                    ?: variants.maxByOrNull { it.bandwidth }!!
            } else {
                variants.maxByOrNull { it.height * 1_000_000L + it.bandwidth / 1000L }!!
            }
            return HlsPlaylistParseResult.MasterPlaylist(chosen.url, chosen.label)
        }

        // Media playlist: reject only live streams and hardware DRM (SAMPLE-AES / Widevine).
        val isVod = lines.any { it.startsWith("#EXT-X-ENDLIST") } ||
            lines.any { it.equals("#EXT-X-PLAYLIST-TYPE:VOD", ignoreCase = true) }
        if (!isVod) {
            return HlsPlaylistParseResult.Unsupported("Live streams cannot be saved for offline viewing.")
        }

        var currentKeyMethod = "NONE"
        var currentKeyUri = ""
        var currentKeyIvHex = ""
        var mediaSequence = lines.firstOrNull { it.startsWith("#EXT-X-MEDIA-SEQUENCE:") }
            ?.substringAfter(":")
            ?.trim()
            ?.toLongOrNull() ?: 0L
        var pendingRangeStart = -1L
        var pendingRangeEnd = -1L
        var lastRangeEndByUrl = mutableMapOf<String, Long>()
        var isFmp4 = false
        var totalDurationSec = 0.0
        var pendingDurationSec = 0.0
        var pendingDiscontinuity = false
        val segments = mutableListOf<HlsSegmentSpec>()

        for (line in lines) {
            when {
                line.equals("#EXT-X-DISCONTINUITY", ignoreCase = true) -> {
                    pendingDiscontinuity = true
                }
                line.startsWith("#EXTINF:") -> {
                    val durSec = line.substringAfter("#EXTINF:").substringBefore(',').trim().toDoubleOrNull()
                    if (durSec != null && durSec > 0.0 && durSec.isFinite()) {
                        totalDurationSec += durSec
                        pendingDurationSec = durSec
                    }
                }
                line.startsWith("#EXT-X-KEY:") -> {
                    val method = extractHlsAttr(line, "METHOD").uppercase(Locale.US).ifBlank { "NONE" }
                    if (method != "NONE" && method != "AES-128") {
                        return HlsPlaylistParseResult.Unsupported("DRM-protected streams ($method) cannot be saved offline.")
                    }
                    currentKeyMethod = method
                    val rawKeyUri = extractHlsAttr(line, "URI")
                    currentKeyUri = if (method == "AES-128" && rawKeyUri.isNotBlank()) {
                        runCatching { baseUri.resolve(rawKeyUri).toString() }.getOrDefault("")
                    } else {
                        ""
                    }
                    currentKeyIvHex = extractHlsAttr(line, "IV")
                }
                line.startsWith("#EXT-X-MAP:") -> {
                    val rawUri = extractHlsAttr(line, "URI")
                    val resolved = runCatching { baseUri.resolve(rawUri).toString() }.getOrNull().orEmpty()
                    if (resolved.startsWith("https://", ignoreCase = true) || resolved.startsWith("http://", ignoreCase = true)) {
                        isFmp4 = true
                        val brSpec = extractHlsAttr(line, "BYTERANGE")
                        val (s, e) = parseByteRange(brSpec, lastRangeEndByUrl[resolved] ?: -1L)
                        if (e >= 0L) lastRangeEndByUrl[resolved] = e
                        segments.add(
                            HlsSegmentSpec(
                                url = resolved,
                                byteRangeStart = s,
                                byteRangeEnd = e,
                                keyMethod = currentKeyMethod,
                                keyUri = currentKeyUri,
                                keyIvHex = currentKeyIvHex,
                                mediaSequence = mediaSequence,
                                isInitSegment = true
                            )
                        )
                    }
                }
                line.startsWith("#EXT-X-BYTERANGE:") -> {
                    val spec = line.substringAfter(":").trim()
                    val (s, e) = parseByteRange(spec, -1L)
                    pendingRangeStart = s
                    pendingRangeEnd = e
                }
                !line.startsWith("#") -> {
                    val resolved = runCatching { baseUri.resolve(line).toString() }.getOrNull().orEmpty()
                    if (resolved.startsWith("https://", ignoreCase = true) || resolved.startsWith("http://", ignoreCase = true)) {
                        val hasExplicitStart = pendingRangeStart >= 0L
                        val start = when {
                            hasExplicitStart -> pendingRangeStart
                            pendingRangeEnd >= 0L -> (lastRangeEndByUrl[resolved]?.plus(1L) ?: 0L)
                            else -> -1L
                        }
                        val end = when {
                            start >= 0L && pendingRangeEnd >= start -> pendingRangeEnd
                            start >= 0L && pendingRangeEnd < 0L -> -1L
                            else -> -1L
                        }
                        if (end >= 0L) lastRangeEndByUrl[resolved] = end
                        segments.add(
                            HlsSegmentSpec(
                                url = resolved,
                                byteRangeStart = start,
                                byteRangeEnd = end,
                                keyMethod = currentKeyMethod,
                                keyUri = currentKeyUri,
                                keyIvHex = currentKeyIvHex,
                                mediaSequence = mediaSequence,
                                isInitSegment = false,
                                durationSec = pendingDurationSec,
                                isDiscontinuity = pendingDiscontinuity
                            )
                        )
                        mediaSequence++
                        pendingRangeStart = -1L
                        pendingRangeEnd = -1L
                        pendingDurationSec = 0.0
                        pendingDiscontinuity = false
                    }
                }
            }
        }

        if (segments.isEmpty()) {
            return HlsPlaylistParseResult.Unsupported("No video segments found in stream.")
        }
        val totalDurationMs = (totalDurationSec * 1000.0).toLong().coerceAtLeast(0L)
        return HlsPlaylistParseResult.MediaPlaylist(
            segments = segments,
            isFmp4 = isFmp4,
            totalDurationMs = totalDurationMs
        )
    }

    private fun extractHlsAttr(line: String, name: String): String {
        val quoted = Regex("""\b$name="([^"]*)"""", RegexOption.IGNORE_CASE).find(line)
        if (quoted != null) return quoted.groupValues[1]
        val unquoted = Regex("""\b$name=([^,\s]+)""", RegexOption.IGNORE_CASE).find(line)
        return unquoted?.groupValues?.getOrNull(1).orEmpty()
    }

    private fun parseByteRange(spec: String, previousEnd: Long): Pair<Long, Long> {
        if (spec.isBlank()) return -1L to -1L
        val parts = spec.split("@")
        val length = parts.getOrNull(0)?.trim()?.toLongOrNull() ?: return -1L to -1L
        if (length <= 0L) return -1L to -1L
        val explicitOffset = parts.getOrNull(1)?.trim()?.toLongOrNull()
        val start = explicitOffset ?: if (previousEnd >= 0L) previousEnd + 1L else 0L
        return start to (start + length - 1L)
    }

    fun buildMediaItemFromOffline(entity: MovieOfflineVideoEntity): WatchMediaItem = WatchMediaItem(
        id = entity.itemId,
        title = entity.title,
        detailUrl = entity.detailUrl,
        sourceHost = entity.sourceHost,
        posterUrl = entity.posterUrl,
        backdropUrl = entity.thumbnailUrl.ifBlank { entity.posterUrl },
        mediaType = com.example.watchmovie.model.WatchMediaType.fromId(entity.mediaType),
        year = entity.year,
        quality = entity.quality,
        language = entity.language,
        rating = entity.rating,
        ottPlatform = entity.ottPlatform
    )
}
