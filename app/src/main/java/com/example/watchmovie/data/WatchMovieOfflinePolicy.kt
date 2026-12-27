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
    val pausedCount: Int = 0,
    val failedCount: Int = 0
)

sealed interface HlsPlaylistParseResult {
    data class MasterPlaylist(val bestVariantUrl: String, val qualityLabel: String) : HlsPlaylistParseResult
    data class MediaPlaylist(val segmentUrls: List<String>) : HlsPlaylistParseResult
    data class Unsupported(val reason: String) : HlsPlaylistParseResult
}

object WatchOfflinePolicy {
    const val OFFLINE_DIR_NAME = "watch_offline"
    const val THUMBS_DIR_NAME = "thumbs"
    const val MAX_CONCURRENT_DOWNLOADS = 2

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

    fun isSafeOfflineFile(filePath: String, offlineRootDir: File): Boolean {
        if (filePath.isBlank()) return false
        return runCatching {
            val rootCanonical = offlineRootDir.canonicalFile
            val targetCanonical = File(filePath).canonicalFile
            targetCanonical.path.startsWith(rootCanonical.path + File.separator) &&
                targetCanonical.isFile &&
                targetCanonical.length() > 0L
        }.getOrDefault(false)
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

        // Media playlist: reject DRM/encrypted or live streams honestly.
        if (lines.any { it.startsWith("#EXT-X-KEY") && !it.contains("METHOD=NONE", ignoreCase = true) }) {
            return HlsPlaylistParseResult.Unsupported("This stream is encrypted and cannot be saved offline.")
        }
        if (lines.none { it.startsWith("#EXT-X-ENDLIST") }) {
            return HlsPlaylistParseResult.Unsupported("Live streams cannot be saved for offline viewing.")
        }
        if (lines.any { it.startsWith("#EXT-X-MAP") }) {
            return HlsPlaylistParseResult.Unsupported("Segmented fMP4 streams are not yet supported offline.")
        }

        val segments = lines
            .filter { !it.startsWith("#") }
            .mapNotNull { rel ->
                runCatching { baseUri.resolve(rel).toString() }.getOrNull()
                    ?.takeIf { it.startsWith("https://", ignoreCase = true) || it.startsWith("http://", ignoreCase = true) }
            }

        if (segments.isEmpty()) {
            return HlsPlaylistParseResult.Unsupported("No video segments found in stream.")
        }
        return HlsPlaylistParseResult.MediaPlaylist(segments)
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
