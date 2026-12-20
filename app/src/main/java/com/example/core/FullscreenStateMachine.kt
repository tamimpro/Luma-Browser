package com.example.core

import android.content.pm.ActivityInfo

enum class FullscreenOrientation {
    PORTRAIT,
    LANDSCAPE
}

data class VideoAspect(
    val width: Int,
    val height: Int
) {
    val isValid: Boolean get() = width > 0 && height > 0
    val isLandscape: Boolean get() = isValid && width.toFloat() / height.toFloat() > 1.05f
}

data class FullscreenState(
    val isFullscreen: Boolean = false,
    val fullscreenTabId: String? = null,
    val orientation: FullscreenOrientation = FullscreenOrientation.PORTRAIT,
    val chromeHidden: Boolean = false,
    val keepScreenOn: Boolean = false,
    val storedAspectByTab: Map<String, VideoAspect> = emptyMap()
)

sealed interface FullscreenEffect {
    data class ApplyFullscreen(
        val orientation: FullscreenOrientation,
        val hideSystemBars: Boolean,
        val keepScreenOn: Boolean
    ) : FullscreenEffect

    data object SnapPortraitThenRelease : FullscreenEffect
    data object None : FullscreenEffect
}

data class FullscreenTransition(
    val state: FullscreenState,
    val effect: FullscreenEffect
)

/**
 * Single source of truth state machine for fullscreen video across all websites.
 * Only GeckoView ContentDelegate.onFullScreen may enter fullscreen, and only for the active tab.
 * Video aspect reports are stored per tab and never rotate the screen outside fullscreen.
 */
object FullscreenStateMachine {

    fun onGeckoFullScreenChanged(
        current: FullscreenState,
        tabId: String,
        activeTabId: String?,
        entered: Boolean
    ): FullscreenTransition {
        if (entered) {
            if (tabId != activeTabId) {
                // Ignore fullscreen requests from background tabs.
                return FullscreenTransition(current, FullscreenEffect.None)
            }
            val aspect = current.storedAspectByTab[tabId]
            val targetOrientation = if (aspect?.isLandscape == true) {
                FullscreenOrientation.LANDSCAPE
            } else {
                FullscreenOrientation.PORTRAIT
            }
            val next = current.copy(
                isFullscreen = true,
                fullscreenTabId = tabId,
                orientation = targetOrientation,
                chromeHidden = true,
                keepScreenOn = true
            )
            return FullscreenTransition(
                state = next,
                effect = FullscreenEffect.ApplyFullscreen(
                    orientation = targetOrientation,
                    hideSystemBars = true,
                    keepScreenOn = true
                )
            )
        } else {
            return exitFullscreen(current)
        }
    }

    fun onVideoAspectReported(
        current: FullscreenState,
        tabId: String,
        activeTabId: String?,
        width: Int,
        height: Int
    ): FullscreenTransition {
        if (width <= 0 || height <= 0) {
            return FullscreenTransition(current, FullscreenEffect.None)
        }
        val aspect = VideoAspect(width, height)
        val updatedMap = current.storedAspectByTab + (tabId to aspect)

        // Never rotate the screen when not actively in fullscreen for this tab.
        if (!current.isFullscreen || current.fullscreenTabId != tabId || tabId != activeTabId) {
            return FullscreenTransition(
                state = current.copy(storedAspectByTab = updatedMap),
                effect = FullscreenEffect.None
            )
        }

        val targetOrientation = if (aspect.isLandscape) {
            FullscreenOrientation.LANDSCAPE
        } else {
            FullscreenOrientation.PORTRAIT
        }
        val next = current.copy(
            orientation = targetOrientation,
            storedAspectByTab = updatedMap
        )
        val effect = if (targetOrientation != current.orientation) {
            FullscreenEffect.ApplyFullscreen(
                orientation = targetOrientation,
                hideSystemBars = true,
                keepScreenOn = true
            )
        } else {
            FullscreenEffect.None
        }
        return FullscreenTransition(next, effect)
    }

    fun onExitButton(current: FullscreenState): FullscreenTransition = exitFullscreen(current)

    fun onBackPressed(current: FullscreenState): FullscreenTransition = exitFullscreen(current)

    fun onTabSwitched(current: FullscreenState, newActiveTabId: String?): FullscreenTransition {
        return if (current.isFullscreen && current.fullscreenTabId != newActiveTabId) {
            exitFullscreen(current)
        } else {
            FullscreenTransition(current, FullscreenEffect.None)
        }
    }

    fun onPageLoadStarted(current: FullscreenState, tabId: String): FullscreenTransition {
        return if (current.isFullscreen && current.fullscreenTabId == tabId) {
            exitFullscreen(current)
        } else {
            FullscreenTransition(current, FullscreenEffect.None)
        }
    }

    fun onAppBackgrounded(current: FullscreenState): FullscreenTransition = exitFullscreen(current)

    fun onEnterPictureInPicture(current: FullscreenState): FullscreenTransition = exitFullscreen(current)

    fun onAppResumed(current: FullscreenState): FullscreenTransition {
        return if (!current.isFullscreen) {
            FullscreenTransition(
                state = current.copy(
                    orientation = FullscreenOrientation.PORTRAIT,
                    chromeHidden = false,
                    keepScreenOn = false
                ),
                effect = FullscreenEffect.SnapPortraitThenRelease
            )
        } else {
            FullscreenTransition(current, FullscreenEffect.None)
        }
    }

    fun exitFullscreen(current: FullscreenState): FullscreenTransition {
        if (!current.isFullscreen && !current.chromeHidden && !current.keepScreenOn) {
            return FullscreenTransition(current, FullscreenEffect.None)
        }
        val next = current.copy(
            isFullscreen = false,
            fullscreenTabId = null,
            orientation = FullscreenOrientation.PORTRAIT,
            chromeHidden = false,
            keepScreenOn = false
        )
        return FullscreenTransition(next, FullscreenEffect.SnapPortraitThenRelease)
    }

    fun onGeckoFullScreenChangedGuarded(
        current: FullscreenState,
        tabId: String,
        activeTabId: String?,
        entered: Boolean,
        settingsOverlayWasOpen: Boolean,
        explicitExitRequested: Boolean
    ): FullscreenTransition {
        if (!entered && current.isFullscreen && settingsOverlayWasOpen && !explicitExitRequested) {
            // Dismissing an in-player settings overlay (e.g. YouTube menu/bottom sheet) must never
            // kick the user out of fullscreen or flip orientation.
            return FullscreenTransition(current, FullscreenEffect.None)
        }
        return onGeckoFullScreenChanged(current, tabId, activeTabId, entered)
    }

    /**
     * Returns true when a committed URL change represents the same video/document path
     * (only hash or non-video query flags changed, e.g. quality/settings panel state).
     */
    fun isSameDocumentForFullscreen(previousUrl: String, newUrl: String): Boolean {
        if (previousUrl == newUrl) return true
        val prevNoHash = previousUrl.substringBefore('#')
        val nextNoHash = newUrl.substringBefore('#')
        if (prevNoHash == nextNoHash) return true
        val prevHost = GoogleDomainPolicy.normalizeHost(prevNoHash)
        val nextHost = GoogleDomainPolicy.normalizeHost(nextNoHash)
        if (prevHost != nextHost) return false
        if (GoogleDomainPolicy.isYoutubeHost(prevHost)) {
            val prevVideoId = extractQueryParam(prevNoHash, "v")
            val nextVideoId = extractQueryParam(nextNoHash, "v")
            if (!prevVideoId.isNullOrBlank() && prevVideoId == nextVideoId) return true
        }
        return false
    }

    private fun extractQueryParam(url: String, key: String): String? {
        val qIndex = url.indexOf('?')
        if (qIndex < 0) return null
        return url.substring(qIndex + 1)
            .split('&')
            .firstOrNull { it.startsWith("$key=") }
            ?.substringAfter('=')
            ?.takeIf { it.isNotBlank() }
    }

    fun toAndroidOrientation(orientation: FullscreenOrientation): Int {
        return when (orientation) {
            FullscreenOrientation.LANDSCAPE -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            FullscreenOrientation.PORTRAIT -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        }
    }
}
