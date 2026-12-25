package com.example.core

import java.util.Locale

/**
 * Pure policy for unnecessary cache auto-cleaning on exit and the >500 MB
 * homepage Optimise browser prompt. Never includes user data directories.
 */
enum class CacheOptimizePhase {
    IDLE,
    SCANNING,
    CLEANING,
    DONE
}

data class CacheOptimizeUiState(
    val measuredCacheBytes: Long = 0L,
    val lastFreedBytes: Long = 0L,
    val phase: CacheOptimizePhase = CacheOptimizePhase.IDLE,
    val progress: Float = 0f,
    val statusText: String = "",
    val screenVisible: Boolean = false,
    val dismissedForLaunch: Boolean = false
)

object CacheOptimizePolicy {

    const val OPTIMISE_THRESHOLD_BYTES: Long = 500L * 1024L * 1024L
    const val OPTIMISE_BUTTON_LABEL = "Optimise browser"

    private val SAFE_TEMP_CACHE_DIR_NAMES = setOf(
        "cache",
        "cache2",
        "startupcache",
        "thumbnails",
        "shader-cache",
        "fontconfig",
        "gpucache",
        "image_cache",
        "okhttp_cache",
        "luma_temp_cache",
        "exoplayer"
    )

    private val PROTECTED_PATH_TOKENS = listOf(
        "cookies",
        "places.sqlite",
        "logins.json",
        "key4.db",
        "cert9.db",
        "formhistory",
        "prefs.js",
        "bookmarks",
        "downloads",
        "datastore",
        "shared_prefs",
        "databases"
    )

    fun shouldShowOptimiseCard(measuredCacheBytes: Long, dismissedForLaunch: Boolean = false): Boolean {
        return !dismissedForLaunch && measuredCacheBytes > OPTIMISE_THRESHOLD_BYTES
    }

    fun isSafeCacheDirectoryName(dirName: String): Boolean {
        val lower = dirName.trim().lowercase(Locale.ROOT)
        return lower in SAFE_TEMP_CACHE_DIR_NAMES
    }

    fun isProtectedPath(path: String): Boolean {
        val lower = path.lowercase(Locale.ROOT)
        return PROTECTED_PATH_TOKENS.any { lower.contains(it) }
    }

    fun formatBytesCompact(bytes: Long): String {
        val safe = bytes.coerceAtLeast(0L)
        val mb = safe / (1024.0 * 1024.0)
        return when {
            mb >= 1024.0 -> String.format(Locale.US, "%.1f GB", mb / 1024.0)
            mb >= 1.0 -> String.format(Locale.US, "%.0f MB", mb)
            safe > 0L -> "<1 MB"
            else -> "0 MB"
        }
    }
}
