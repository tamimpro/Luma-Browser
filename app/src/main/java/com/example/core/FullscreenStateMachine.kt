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

/**
 * Snapshot of the Activity's orientation state captured right before entering fullscreen,
 * used on exit so the app always returns to the exact pre-fullscreen orientation mode.
 */
data class PreFullscreenOrientationSnapshot(
    val orientation: FullscreenOrientation = FullscreenOrientation.PORTRAIT,
    val requestedOrientation: Int = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED,
    val isInMultiWindow: Boolean = false
)

data class FullscreenState(
    val isFullscreen: Boolean = false,
    val fullscreenTabId: String? = null,
    val orientation: FullscreenOrientation = FullscreenOrientation.PORTRAIT,
    val chromeHidden: Boolean = false,
    val keepScreenOn: Boolean = false,
    val storedAspectByTab: Map<String, VideoAspect> = emptyMap(),
    val preFullscreenSnapshot: PreFullscreenOrientationSnapshot? = null
)

sealed interface FullscreenEffect {
    data class ApplyFullscreen(
        val orientation: FullscreenOrientation,
        val hideSystemBars: Boolean,
        val keepScreenOn: Boolean,
        val skipOrientationLock: Boolean = false
    ) : FullscreenEffect

    data class RestoreOrientation(
        val targetOrientation: FullscreenOrientation,
        val restoredRequestedOrientation: Int,
        val holdTargetUntilUprightOrSettle: Boolean,
        val skipOrientationLock: Boolean = false
    ) : FullscreenEffect

    data object None : FullscreenEffect
}

data class FullscreenTransition(
    val state: FullscreenState,
    val effect: FullscreenEffect
)

/**
 * Single source of truth state machine for fullscreen video across all websites.
 * Only GeckoView ContentDelegate.onFullScreen may enter fullscreen, and only for the active tab.
 * Captures the exact pre-fullscreen orientation snapshot on entry and restores it cleanly on exit,
 * preventing stale landscape locks across repeated enter/exit, Back, Settings, PiP, and split-screen.
 */
object FullscreenStateMachine {

    fun isExplicitOrientationLock(requestedOrientation: Int): Boolean {
        return when (requestedOrientation) {
            ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED,
            ActivityInfo.SCREEN_ORIENTATION_SENSOR,
            ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR,
            ActivityInfo.SCREEN_ORIENTATION_USER,
            ActivityInfo.SCREEN_ORIENTATION_FULL_USER -> false
            else -> true
        }
    }

    /**
     * Prevents a browser-applied fullscreen landscape lock (or mid-exit stale config) from ever
     * poisoning the saved pre-fullscreen orientation snapshot on repeated enter/exit cycles.
     */
    fun sanitizePreFullscreenSnapshot(
        rawSnapshot: PreFullscreenOrientationSnapshot?,
        browserLockedForFullscreen: Boolean,
        lastUserSnapshot: PreFullscreenOrientationSnapshot?
    ): PreFullscreenOrientationSnapshot {
        if (browserLockedForFullscreen) {
            return lastUserSnapshot ?: PreFullscreenOrientationSnapshot(
                orientation = FullscreenOrientation.PORTRAIT,
                requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED,
                isInMultiWindow = rawSnapshot?.isInMultiWindow ?: false
            )
        }
        val base = rawSnapshot ?: return PreFullscreenOrientationSnapshot(
            orientation = FullscreenOrientation.PORTRAIT,
            requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED,
            isInMultiWindow = false
        )
        // SCREEN_ORIENTATION_SENSOR_LANDSCAPE is applied only by the browser fullscreen player;
        // if encountered before entering fullscreen, treat user preference as UNSPECIFIED.
        val safeRequested = if (base.requestedOrientation == ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE) {
            ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        } else {
            base.requestedOrientation
        }
        val safeOrientation = if (base.requestedOrientation == ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE) {
            lastUserSnapshot?.orientation ?: FullscreenOrientation.PORTRAIT
        } else {
            base.orientation
        }
        return base.copy(
            orientation = safeOrientation,
            requestedOrientation = safeRequested
        )
    }

    /**
     * Decides when a temporary portrait hold after exiting fullscreen should be released back to
     * the user's pre-fullscreen requestedOrientation (typically UNSPECIFIED so rotation works).
     */
    fun shouldReleasePortraitHold(
        isFullscreenNow: Boolean,
        isInMultiWindow: Boolean,
        autoRotateEnabled: Boolean,
        configIsPortrait: Boolean,
        sensorDegrees: Int?,
        elapsedSinceExitMs: Long,
        minSettleMs: Long = 350L,
        maxHoldMs: Long = 1800L
    ): Boolean {
        if (isFullscreenNow || isInMultiWindow) return false
        if (elapsedSinceExitMs < minSettleMs) return false
        // With system rotation lock ON (auto-rotate OFF), UNSPECIFIED obeys the portrait lock.
        if (!autoRotateEnabled && configIsPortrait) return true
        // Upright portrait sensor angle releases immediately after settle.
        if (sensorDegrees != null && sensorDegrees >= 0 && (sensorDegrees in 0..40 || sensorDegrees in 320..359)) {
            return true
        }
        // Bounded fallback (e.g. flat on a desk / ORIENTATION_UNKNOWN / broken sensor) so no lock lingers.
        return elapsedSinceExitMs >= maxHoldMs
    }

    fun onGeckoFullScreenChanged(
        current: FullscreenState,
        tabId: String,
        activeTabId: String?,
        entered: Boolean,
        currentSnapshot: PreFullscreenOrientationSnapshot? = null
    ): FullscreenTransition {
        if (entered) {
            if (tabId != activeTabId) {
                // Ignore fullscreen requests from background tabs.
                return FullscreenTransition(current, FullscreenEffect.None)
            }
            // Preserve the original snapshot if already in fullscreen (e.g., aspect update or re-entry).
            val snapshot = if (current.isFullscreen && current.preFullscreenSnapshot != null) {
                current.preFullscreenSnapshot
            } else {
                sanitizePreFullscreenSnapshot(
                    rawSnapshot = currentSnapshot,
                    browserLockedForFullscreen = false,
                    lastUserSnapshot = null
                )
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
                keepScreenOn = true,
                preFullscreenSnapshot = snapshot
            )
            return FullscreenTransition(
                state = next,
                effect = FullscreenEffect.ApplyFullscreen(
                    orientation = targetOrientation,
                    hideSystemBars = true,
                    keepScreenOn = true,
                    skipOrientationLock = snapshot.isInMultiWindow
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
        val skipLock = current.preFullscreenSnapshot?.isInMultiWindow == true
        val effect = if (targetOrientation != current.orientation) {
            FullscreenEffect.ApplyFullscreen(
                orientation = targetOrientation,
                hideSystemBars = true,
                keepScreenOn = true,
                skipOrientationLock = skipLock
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

    fun onExitedPictureInPicture(current: FullscreenState): FullscreenTransition = exitFullscreen(current)

    fun onAppResumed(current: FullscreenState): FullscreenTransition {
        // Only clear stale fullscreen locks; never clobber a non-fullscreen user's orientation.
        if (current.isFullscreen || current.chromeHidden || current.keepScreenOn || current.preFullscreenSnapshot != null) {
            return exitFullscreen(current)
        }
        return FullscreenTransition(current, FullscreenEffect.None)
    }

    fun exitFullscreen(
        current: FullscreenState,
        isInMultiWindowNow: Boolean = false
    ): FullscreenTransition {
        if (!current.isFullscreen && !current.chromeHidden && !current.keepScreenOn && current.preFullscreenSnapshot == null) {
            return FullscreenTransition(current, FullscreenEffect.None)
        }
        val snapshot = current.preFullscreenSnapshot
        val targetOrientation = snapshot?.orientation ?: FullscreenOrientation.PORTRAIT
        val rawRestoredReq = snapshot?.requestedOrientation ?: ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        val restoredReq = if (rawRestoredReq == ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE) {
            ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        } else {
            rawRestoredReq
        }
        val skipLock = isInMultiWindowNow || snapshot?.isInMultiWindow == true
        // If user had sensor/unspecified orientation and was in portrait before fullscreen,
        // snap to portrait immediately on exit and then release back to UNSPECIFIED after reflow.
        val holdUntilUpright = !skipLock &&
            !isExplicitOrientationLock(restoredReq) &&
            targetOrientation == FullscreenOrientation.PORTRAIT

        val next = current.copy(
            isFullscreen = false,
            fullscreenTabId = null,
            orientation = targetOrientation,
            chromeHidden = false,
            keepScreenOn = false,
            preFullscreenSnapshot = null
        )
        return FullscreenTransition(
            state = next,
            effect = FullscreenEffect.RestoreOrientation(
                targetOrientation = targetOrientation,
                restoredRequestedOrientation = restoredReq,
                holdTargetUntilUprightOrSettle = holdUntilUpright,
                skipOrientationLock = skipLock
            )
        )
    }

    fun onGeckoFullScreenChangedGuarded(
        current: FullscreenState,
        tabId: String,
        activeTabId: String?,
        entered: Boolean,
        settingsOverlayWasOpen: Boolean,
        explicitExitRequested: Boolean,
        currentSnapshot: PreFullscreenOrientationSnapshot? = null
    ): FullscreenTransition {
        if (!entered && current.isFullscreen && settingsOverlayWasOpen && !explicitExitRequested) {
            // Dismissing an in-player settings overlay (e.g. YouTube menu/bottom sheet) must never
            // kick the user out of fullscreen or flip orientation.
            return FullscreenTransition(current, FullscreenEffect.None)
        }
        return onGeckoFullScreenChanged(
            current = current,
            tabId = tabId,
            activeTabId = activeTabId,
            entered = entered,
            currentSnapshot = currentSnapshot
        )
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
