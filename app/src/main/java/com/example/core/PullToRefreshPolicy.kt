package com.example.core

/**
 * Pure Kotlin pull-to-refresh gesture gating and progress calculation for standalone shortcuts.
 * Keeps video drags, Shorts vertical swipes, fullscreen/PiP video, and multi-touch gestures
 * completely protected from accidental reloads.
 */
data class PullToRefreshSnapshot(
    val isRefreshing: Boolean = false,
    val pullOffsetPx: Float = 0f,
    val triggerThresholdPx: Float = PullToRefreshPolicy.DEFAULT_TRIGGER_THRESHOLD_PX,
    val isDragging: Boolean = false
) {
    val progress: Float
        get() = if (triggerThresholdPx <= 0f) 0f else (pullOffsetPx / triggerThresholdPx).coerceIn(0f, 1f)

    val willTriggerOnRelease: Boolean
        get() = !isRefreshing && pullOffsetPx >= triggerThresholdPx
}

object PullToRefreshPolicy {
    const val DEFAULT_TRIGGER_THRESHOLD_PX = 160f
    const val MAX_PULL_OFFSET_PX = 230f
    const val DAMPING_FACTOR = 0.48f
    const val VERTICAL_DOMINANCE_RATIO = 1.35f
    const val REFRESH_TIMEOUT_MS = 10_000L
    const val TOP_SCROLL_EPSILON_PX = 2

    fun isShortsUrl(url: String): Boolean {
        val lower = url.lowercase()
        return lower.contains("/shorts/") || lower.endsWith("/shorts")
    }

    fun canStartPull(
        isAtTop: Boolean,
        isFullscreen: Boolean,
        isInPip: Boolean,
        isShortsPage: Boolean,
        isVideoOrOverlayDragging: Boolean,
        isMenuOpen: Boolean,
        isRefreshing: Boolean,
        pointerCount: Int = 1,
        currentUrl: String = ""
    ): Boolean {
        if (pointerCount != 1) return false
        if (isRefreshing || isFullscreen || isInPip || isMenuOpen) return false
        if (isShortsPage || isShortsUrl(currentUrl)) return false
        if (isVideoOrOverlayDragging) return false
        return isAtTop
    }

    fun isVerticalDownwardGesture(dx: Float, dy: Float, minDeltaPx: Float = 8f): Boolean {
        if (dy <= minDeltaPx) return false
        return dy >= kotlin.math.abs(dx) * VERTICAL_DOMINANCE_RATIO
    }

    fun computePullOffset(
        rawDeltaY: Float,
        damping: Float = DAMPING_FACTOR,
        maxOffsetPx: Float = MAX_PULL_OFFSET_PX
    ): Float {
        if (rawDeltaY <= 0f) return 0f
        return (rawDeltaY * damping).coerceIn(0f, maxOffsetPx)
    }

    fun shouldTriggerRefresh(
        pullOffsetPx: Float,
        triggerThresholdPx: Float = DEFAULT_TRIGGER_THRESHOLD_PX,
        isRefreshing: Boolean = false
    ): Boolean {
        return !isRefreshing && pullOffsetPx >= triggerThresholdPx
    }
}
