package com.example.core

import java.util.Locale

enum class OfflineSaveStatus {
    IDLE,
    CHECKING,
    SAVING,
    SAVED,
    FAILED,
    CANCELLED
}

data class OfflineTrackItem(
    val id: String,
    val title: String,
    val artist: String,
    val sourcePageUrl: String,
    val artworkUrl: String = "",
    val localFilePath: String,
    val fileSizeBytes: Long,
    val durationMs: Long = -1L,
    val mimeType: String = "audio/mpeg",
    val savedAtMs: Long = 0L
)

data class OfflineSaveTaskState(
    val trackId: String = "",
    val title: String = "",
    val artist: String = "",
    val status: OfflineSaveStatus = OfflineSaveStatus.IDLE,
    val progressPercent: Int = 0,
    val bytesDownloaded: Long = 0L,
    val totalBytes: Long = -1L,
    val errorMessage: String = ""
)

data class OfflineRequestValidation(
    val allowed: Boolean,
    val reason: String = ""
)

/**
 * Pure Kotlin validation and formatting helpers for real in-app offline audio saving.
 * Strictly rejects DRM-protected and blob-only MSE streams with honest user-facing errors.
 */
object OfflineMediaPolicy {

    const val ERROR_DRM_PROTECTED =
        "This stream is DRM-protected and cannot be saved for offline playback inside LumaBrowser."
    const val ERROR_BLOB_ONLY =
        "YouTube Music is streaming this track via a protected session buffer (not a direct downloadable file), so it cannot be saved honestly for offline playback."
    const val ERROR_INVALID_URL =
        "No playable direct audio stream was found for this track."

    fun buildTrackKey(title: String, artist: String, pageUrl: String): String {
        val normTitle = title.trim().lowercase(Locale.ROOT)
        val normArtist = artist.trim().lowercase(Locale.ROOT)
        val videoId = extractVideoId(pageUrl)
        val raw = if (videoId.isNotBlank()) "ytm_$videoId" else "${normTitle}_${normArtist}"
        return sanitizeFileStem(raw).ifBlank { "track_${Math.abs((title + artist + pageUrl).hashCode())}" }
    }

    fun extractVideoId(url: String): String {
        val trimmed = url.trim()
        if (trimmed.isEmpty()) return ""
        val match = Regex("""[?&]v=([A-Za-z0-9_-]{6,20})""").find(trimmed)
        return match?.groupValues?.getOrNull(1).orEmpty()
    }

    fun canSaveStreamDirectly(directAudioUrl: String, isDrm: Boolean): Boolean {
        if (isDrm) return false
        val url = directAudioUrl.trim().lowercase(Locale.ROOT)
        if (url.isEmpty()) return false
        if (url.startsWith("blob:") || url.startsWith("data:") || url.startsWith("about:")) return false
        return url.startsWith("https://") || url.startsWith("http://")
    }

    fun validateOfflineRequest(
        directAudioUrl: String,
        isDrm: Boolean,
        title: String
    ): OfflineRequestValidation {
        if (isDrm) {
            return OfflineRequestValidation(allowed = false, reason = ERROR_DRM_PROTECTED)
        }
        val trimmed = directAudioUrl.trim().lowercase(Locale.ROOT)
        if (trimmed.startsWith("blob:")) {
            return OfflineRequestValidation(allowed = false, reason = ERROR_BLOB_ONLY)
        }
        if (!canSaveStreamDirectly(directAudioUrl, isDrm = false)) {
            return OfflineRequestValidation(
                allowed = false,
                reason = if (trimmed.isEmpty()) ERROR_BLOB_ONLY else ERROR_INVALID_URL
            )
        }
        if (title.isBlank()) {
            return OfflineRequestValidation(allowed = false, reason = "Track metadata is not ready yet. Try again in a moment.")
        }
        return OfflineRequestValidation(allowed = true)
    }

    fun sanitizeFileStem(input: String): String {
        val cleaned = input.lowercase(Locale.ROOT)
            .replace(Regex("""[^a-z0-9_-]+"""), "_")
            .trim('_')
        return cleaned.take(64)
    }

    fun inferExtensionFromMime(mimeType: String, url: String): String {
        val m = mimeType.lowercase(Locale.ROOT)
        return when {
            m.contains("webm") -> "webm"
            m.contains("mp4") || m.contains("m4a") || m.contains("aac") -> "m4a"
            m.contains("ogg") || m.contains("opus") -> "ogg"
            m.contains("flac") -> "flac"
            m.contains("mpeg") || m.contains("mp3") -> "mp3"
            else -> {
                val cleanUrl = url.substringBefore('?').substringBefore('#').lowercase(Locale.ROOT)
                when {
                    cleanUrl.endsWith(".m4a") -> "m4a"
                    cleanUrl.endsWith(".webm") -> "webm"
                    cleanUrl.endsWith(".ogg") || cleanUrl.endsWith(".opus") -> "ogg"
                    cleanUrl.endsWith(".flac") -> "flac"
                    else -> "mp3"
                }
            }
        }
    }

    fun formatStorageSize(bytes: Long): String {
        val safe = bytes.coerceAtLeast(0L)
        return when {
            safe < 1024L -> "$safe B"
            safe < 1024L * 1024L -> String.format(Locale.US, "%.1f KB", safe / 1024.0)
            safe < 1024L * 1024L * 1024L -> String.format(Locale.US, "%.1f MB", safe / (1024.0 * 1024.0))
            else -> String.format(Locale.US, "%.2f GB", safe / (1024.0 * 1024.0 * 1024.0))
        }
    }
}
