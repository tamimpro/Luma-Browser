package com.example.core

/**
 * Pure Kotlin layout and VFX policy for the single native YouTube Music mini player.
 * Keeps one clean reserved-space horizontal row with zero overlap at 360dp+ and pauses/simplifies
 * ambient motion when paused, backgrounded, battery saver is active, or reduced motion is requested.
 */
data class MiniPlayerRowBudget(
    val viewportWidthDp: Int,
    val barHeightDp: Int,
    val thumbSizeDp: Int,
    val showPrevButton: Boolean,
    val showPlayPauseButton: Boolean,
    val showNextButton: Boolean,
    val showCloseButton: Boolean,
    val buttonTouchDp: Int,
    val textAreaMinDp: Int,
    val hasOverlap: Boolean
)

object MiniPlayerPolicy {
    const val BAR_HEIGHT_DP = 68
    const val THUMB_SIZE_DP = 48
    const val HORIZONTAL_PAD_DP = 10
    const val GAP_AFTER_THUMB_DP = 10
    const val BUTTON_TOUCH_DP = 48
    const val COMPACT_WIDTH_THRESHOLD_DP = 356

    /**
     * Decides when to display the native Compose YouTube Music mini player.
     * - Shown when active media is from YouTube Music (or offline library) and the full player page is collapsed.
     * - Never overlaps the full-screen YouTube Music player page or unrelated websites.
     */
    fun shouldShowNativeMiniPlayer(
        currentUrl: String,
        isActive: Boolean,
        hasTitle: Boolean,
        isPlayerPageExpanded: Boolean,
        isFullscreenVideo: Boolean,
        isOfflineLocalOwner: Boolean
    ): Boolean {
        if (isFullscreenVideo) return false
        if (isOfflineLocalOwner && isActive) return true
        if (!isActive || !hasTitle) return false
        if (isPlayerPageExpanded) return false
        return YouTubeMusicPolicy.isYouTubeMusicUrl(currentUrl)
    }

    /**
     * Lightweight ambient VFX runs only when actively playing in the foreground without
     * battery saver or reduced-motion restrictions.
     */
    fun shouldAnimateVfx(
        isPlaying: Boolean,
        isAppForeground: Boolean,
        isPowerSaveMode: Boolean,
        isReducedMotion: Boolean
    ): Boolean {
        return isPlaying && isAppForeground && !isPowerSaveMode && !isReducedMotion
    }

    /**
     * Reserves explicit non-overlapping widths for thumbnail, title/artist text, and transport buttons.
     * Keeps all primary buttons >= 48dp touch target, showing the close/stop control whenever space allows
     * without crowding the title/artist text below a readable minimum.
     */
    fun computeMiniPlayerRowBudget(viewportWidthDp: Int): MiniPlayerRowBudget {
        val safeWidth = viewportWidthDp.coerceAtLeast(320)
        val showClose = safeWidth >= COMPACT_WIDTH_THRESHOLD_DP
        val showPrev = safeWidth >= 320
        val buttonCount = 2 + (if (showPrev) 1 else 0) + (if (showClose) 1 else 0)
        val controlsWidth = buttonCount * BUTTON_TOUCH_DP
        val fixedLeft = HORIZONTAL_PAD_DP + THUMB_SIZE_DP + GAP_AFTER_THUMB_DP
        val textWidth = (safeWidth - fixedLeft - controlsWidth - HORIZONTAL_PAD_DP).coerceAtLeast(0)
        val hasOverlap = textWidth < 64
        val finalShowClose = if (hasOverlap) false else showClose
        val finalButtonCount = 2 + (if (showPrev) 1 else 0) + (if (finalShowClose) 1 else 0)
        val finalTextWidth = (safeWidth - fixedLeft - (finalButtonCount * BUTTON_TOUCH_DP) - HORIZONTAL_PAD_DP)
            .coerceAtLeast(0)
        return MiniPlayerRowBudget(
            viewportWidthDp = safeWidth,
            barHeightDp = BAR_HEIGHT_DP,
            thumbSizeDp = THUMB_SIZE_DP,
            showPrevButton = showPrev,
            showPlayPauseButton = true,
            showNextButton = true,
            showCloseButton = finalShowClose,
            buttonTouchDp = BUTTON_TOUCH_DP,
            textAreaMinDp = finalTextWidth,
            hasOverlap = finalTextWidth < 56
        )
    }

    /**
     * Derives a calm, legible ambient tint seed from track metadata when artwork pixel sampling
     * is unavailable or pending. Always deterministic per track.
     */
    fun deriveFallbackAccentArgb(title: String, artist: String): Long {
        val seed = (title.trim().lowercase() + "|" + artist.trim().lowercase()).hashCode()
        val palette = longArrayOf(
            0xFF3E4CFFL, // cosmic indigo
            0xFF7B3FE4L, // nebula violet
            0xFF007EA7L, // deep ocean cyan
            0xFF9E2A6BL, // rose aurora
            0xFF1D6F5FL, // jade mist
            0xFF5A45A3L  // twilight iris
        )
        val idx = ((seed % palette.size) + palette.size) % palette.size
        return palette[idx]
    }
}
