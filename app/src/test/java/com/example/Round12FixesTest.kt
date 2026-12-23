package com.example

import com.example.core.BlockedPopupReason
import com.example.core.FullscreenOverlayPlacement
import com.example.core.FullscreenOverlayPolicy
import com.example.core.FullscreenVideoState
import com.example.core.PopupBlockerPolicy
import com.example.core.PopupDecision
import com.example.core.ResumeRecoveryAction
import com.example.core.SmartBypassAction
import com.example.core.UserTapContext
import com.example.core.VideoProbeResult
import com.example.core.VideoRecoveryPolicy
import com.example.core.VideoRecoverySnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class Round12FixesTest {

    // -------------------------------------------------------------------------
    // BUG 1: YouTube & generic fullscreen controls overlap
    // -------------------------------------------------------------------------

    @Test
    fun `youtube fullscreen hides all browser overlays in portrait and landscape`() {
        val ytVideo = FullscreenVideoState(
            tabId = "t1",
            pageUrl = "https://m.youtube.com/watch?v=abc",
            tabUrl = "https://m.youtube.com/watch?v=abc",
            hasActiveVideo = true,
            isYoutubeHost = true
        )
        assertEquals(
            FullscreenOverlayPlacement.HIDDEN,
            FullscreenOverlayPolicy.resolvePlacement(
                isFullscreen = true,
                isInPip = false,
                activeTabUrl = "https://m.youtube.com/watch?v=abc",
                videoState = ytVideo
            )
        )
        // Even if video metadata has not arrived yet, YouTube URL must keep overlay hidden.
        assertEquals(
            FullscreenOverlayPlacement.HIDDEN,
            FullscreenOverlayPolicy.resolvePlacement(
                isFullscreen = true,
                isInPip = false,
                activeTabUrl = "https://www.youtube.com/watch?v=xyz",
                videoState = FullscreenVideoState()
            )
        )
    }

    @Test
    fun `embedded youtube iframe fullscreen hides browser overlay on third party page`() {
        val embedState = FullscreenVideoState(
            tabId = "t2",
            pageUrl = "https://www.youtube-nocookie.com/embed/abc",
            tabUrl = "https://blog.example.com/post",
            hasActiveVideo = true,
            isYoutubeHost = false
        )
        assertTrue(FullscreenOverlayPolicy.isYoutubeFullscreenContext("https://blog.example.com/post", embedState))
        assertEquals(
            FullscreenOverlayPlacement.HIDDEN,
            FullscreenOverlayPolicy.resolvePlacement(
                isFullscreen = true,
                isInPip = false,
                activeTabUrl = "https://blog.example.com/post",
                videoState = embedState
            )
        )
    }

    @Test
    fun `generic fullscreen uses native controls with video and top-center fallback without video`() {
        val activeGeneric = FullscreenVideoState(
            tabId = "t3",
            pageUrl = "https://video.example.org/watch/1",
            tabUrl = "https://video.example.org/watch/1",
            hasActiveVideo = true,
            isYoutubeHost = false
        )
        assertEquals(
            FullscreenOverlayPlacement.HIDDEN,
            FullscreenOverlayPolicy.resolvePlacement(
                isFullscreen = true,
                isInPip = false,
                activeTabUrl = "https://video.example.org/watch/1",
                videoState = activeGeneric
            )
        )
        assertEquals(
            FullscreenOverlayPlacement.NATIVE_CONTROLS,
            FullscreenOverlayPolicy.resolvePlacement(
                isFullscreen = true,
                isInPip = false,
                activeTabUrl = "https://video.example.org/watch/1",
                videoState = activeGeneric,
                enhancedVideoPlayerEnabled = true
            )
        )
        assertEquals(
            FullscreenOverlayPlacement.GENERIC_FALLBACK_TOP_CENTER,
            FullscreenOverlayPolicy.resolvePlacement(
                isFullscreen = true,
                isInPip = false,
                activeTabUrl = "https://video.example.org/watch/1",
                videoState = FullscreenVideoState()
            )
        )
        assertEquals(
            FullscreenOverlayPlacement.HIDDEN,
            FullscreenOverlayPolicy.resolvePlacement(
                isFullscreen = true,
                isInPip = true,
                activeTabUrl = "https://video.example.org/watch/1",
                videoState = activeGeneric
            )
        )
        assertEquals(
            FullscreenOverlayPlacement.HIDDEN,
            FullscreenOverlayPolicy.resolvePlacement(
                isFullscreen = false,
                isInPip = false,
                activeTabUrl = "https://video.example.org/watch/1",
                videoState = activeGeneric
            )
        )
    }

    @Test
    fun `fullscreen safe margins account for landscape and display cutout`() {
        val portrait = FullscreenOverlayPolicy.safeMargins(isLandscape = false, hasDisplayCutout = false)
        val landscape = FullscreenOverlayPolicy.safeMargins(isLandscape = true, hasDisplayCutout = false)
        val cutoutLandscape = FullscreenOverlayPolicy.safeMargins(isLandscape = true, hasDisplayCutout = true)
        assertTrue(landscape.horizontalDp > portrait.horizontalDp)
        assertTrue(cutoutLandscape.horizontalDp > landscape.horizontalDp)
        assertTrue(cutoutLandscape.topDp > portrait.topDp)
    }

    // -------------------------------------------------------------------------
    // BUG 2: YouTube permanent black screen after long backgrounding
    // -------------------------------------------------------------------------

    @Test
    fun `resume recovery distinguishes brief background, long background, lock, memory pressure, and killed session`() {
        val now = 200_000L
        assertEquals(
            ResumeRecoveryAction.NONE,
            VideoRecoveryPolicy.decideOnResume(
                sessionExists = true,
                sessionOpen = true,
                hasCrashedOrKilled = false,
                isHomepage = false,
                isFtpPage = false,
                backgroundDurationMs = 5_000L,
                screenWasLocked = false,
                hadMemoryPressure = false,
                hasMediaSnapshot = true,
                isYoutubePage = true,
                recentAutoRestores = emptyList(),
                nowMs = now
            )
        )
        assertEquals(
            ResumeRecoveryAction.REBIND_SURFACE_AND_PROBE,
            VideoRecoveryPolicy.decideOnResume(
                sessionExists = true,
                sessionOpen = true,
                hasCrashedOrKilled = false,
                isHomepage = false,
                isFtpPage = false,
                backgroundDurationMs = 45_000L,
                screenWasLocked = false,
                hadMemoryPressure = false,
                hasMediaSnapshot = true,
                isYoutubePage = true,
                recentAutoRestores = emptyList(),
                nowMs = now
            )
        )
        assertEquals(
            ResumeRecoveryAction.REBIND_SURFACE_AND_PROBE,
            VideoRecoveryPolicy.decideOnResume(
                sessionExists = true,
                sessionOpen = true,
                hasCrashedOrKilled = false,
                isHomepage = false,
                isFtpPage = false,
                backgroundDurationMs = 2_000L,
                screenWasLocked = true,
                hadMemoryPressure = false,
                hasMediaSnapshot = true,
                isYoutubePage = true,
                recentAutoRestores = emptyList(),
                nowMs = now
            )
        )
        assertEquals(
            ResumeRecoveryAction.REBIND_SURFACE_AND_PROBE,
            VideoRecoveryPolicy.decideOnResume(
                sessionExists = true,
                sessionOpen = true,
                hasCrashedOrKilled = false,
                isHomepage = false,
                isFtpPage = false,
                backgroundDurationMs = 1_000L,
                screenWasLocked = false,
                hadMemoryPressure = true,
                hasMediaSnapshot = false,
                isYoutubePage = false,
                recentAutoRestores = emptyList(),
                nowMs = now
            )
        )
        assertEquals(
            ResumeRecoveryAction.RECREATE_SESSION_AND_RESTORE,
            VideoRecoveryPolicy.decideOnResume(
                sessionExists = true,
                sessionOpen = true,
                hasCrashedOrKilled = true,
                isHomepage = false,
                isFtpPage = false,
                backgroundDurationMs = 10_000L,
                screenWasLocked = false,
                hadMemoryPressure = false,
                hasMediaSnapshot = true,
                isYoutubePage = true,
                recentAutoRestores = emptyList(),
                nowMs = now
            )
        )
        assertEquals(
            ResumeRecoveryAction.NONE,
            VideoRecoveryPolicy.decideOnResume(
                sessionExists = false,
                sessionOpen = false,
                hasCrashedOrKilled = true,
                isHomepage = true,
                isFtpPage = false,
                backgroundDurationMs = 120_000L,
                screenWasLocked = true,
                hadMemoryPressure = true,
                hasMediaSnapshot = false,
                isYoutubePage = false,
                recentAutoRestores = emptyList(),
                nowMs = now
            )
        )
    }

    @Test
    fun `auto restore rate limit prevents crash loops and probe detects dead video decoder`() {
        val now = 300_000L
        val r1 = VideoRecoveryPolicy.recordAutoRestoreTimestamp(emptyList(), now - 20_000L)
        assertTrue(VideoRecoveryPolicy.canAutoRestoreKilledTab(r1, now))
        val r2 = VideoRecoveryPolicy.recordAutoRestoreTimestamp(r1, now - 5_000L)
        assertFalse(VideoRecoveryPolicy.canAutoRestoreKilledTab(r2, now))
        assertTrue(VideoRecoveryPolicy.canAutoRestoreKilledTab(r2, now + 65_000L))

        val snapshot = VideoRecoverySnapshot(
            tabId = "yt1",
            url = "https://m.youtube.com/watch?v=abc",
            positionSec = 142.0,
            durationSec = 600.0,
            wasPlaying = true,
            isYoutube = true,
            savedAtMs = now - 40_000L
        )
        val deadProbe = VideoProbeResult(
            tabId = "yt1",
            hasVideo = true,
            videoWidth = 0,
            readyState = 0,
            hasError = false,
            currentTimeSec = 0.0,
            paused = true
        )
        val healthyProbe = VideoProbeResult(
            tabId = "yt1",
            hasVideo = true,
            videoWidth = 1280,
            readyState = 4,
            hasError = false,
            currentTimeSec = 142.0,
            paused = false
        )
        assertTrue(VideoRecoveryPolicy.shouldReloadAfterProbe(snapshot, deadProbe, emptyList(), now))
        assertFalse(VideoRecoveryPolicy.shouldReloadAfterProbe(snapshot, healthyProbe, emptyList(), now))
        assertFalse(VideoRecoveryPolicy.shouldReloadAfterProbe(snapshot, deadProbe, r2, now))
        assertTrue(VideoRecoveryPolicy.shouldResumeAfterRestore(snapshot))
        assertFalse(VideoRecoveryPolicy.shouldResumeAfterRestore(snapshot.copy(wasPlaying = false)))
    }

    @Test
    fun `tab activation recovers killed tab or memory-pressured video tab and mergeSnapshot preserves state`() {
        val now = 500_000L
        assertEquals(
            ResumeRecoveryAction.RECREATE_SESSION_AND_RESTORE,
            VideoRecoveryPolicy.decideOnTabActivated(
                sessionExists = true,
                sessionOpen = false,
                hasCrashedOrKilled = false,
                isHomepage = false,
                isFtpPage = false,
                hadMemoryPressureSinceDeactivated = false,
                hasMediaSnapshot = true,
                recentAutoRestores = emptyList(),
                nowMs = now
            )
        )
        assertEquals(
            ResumeRecoveryAction.REBIND_SURFACE_AND_PROBE,
            VideoRecoveryPolicy.decideOnTabActivated(
                sessionExists = true,
                sessionOpen = true,
                hasCrashedOrKilled = false,
                isHomepage = false,
                isFtpPage = false,
                hadMemoryPressureSinceDeactivated = true,
                hasMediaSnapshot = true,
                recentAutoRestores = emptyList(),
                nowMs = now
            )
        )
        val initial = VideoRecoveryPolicy.mergeSnapshot(
            existing = null,
            tabId = "yt1",
            url = "https://m.youtube.com/watch?v=abc",
            positionSec = 95.5,
            durationSec = 300.0,
            isPlaying = true,
            nowMs = now
        )
        val updated = VideoRecoveryPolicy.mergeSnapshot(
            existing = initial,
            tabId = "yt1",
            url = "https://m.youtube.com/watch?v=abc#t=95",
            positionSec = null,
            isPlaying = null,
            nowMs = now + 5_000L
        )
        assertEquals(95.5, updated.positionSec, 0.01)
        assertTrue(updated.wasPlaying)
        assertTrue(updated.isYoutube)
        assertTrue(VideoRecoveryPolicy.isHeavyMemoryPressure(VideoRecoveryPolicy.TRIM_MEMORY_RUNNING_CRITICAL))
        assertTrue(VideoRecoveryPolicy.isHeavyMemoryPressure(VideoRecoveryPolicy.TRIM_MEMORY_BACKGROUND))
        assertFalse(VideoRecoveryPolicy.isHeavyMemoryPressure(VideoRecoveryPolicy.TRIM_MEMORY_UI_HIDDEN))
    }

    // -------------------------------------------------------------------------
    // BUG 3: Strictly cosmetic YouTube Premium header logo swap
    // -------------------------------------------------------------------------

    @Test
    fun `youtube_clean applies pure css premium logo for desktop and mobile in light and dark without timers`() {
        val candidates = listOf(
            File("src/main/assets/extensions/luma_helper/youtube_clean.js"),
            File("app/src/main/assets/extensions/luma_helper/youtube_clean.js")
        )
        val scriptFile = candidates.firstOrNull { it.exists() }
            ?: error("Could not locate youtube_clean.js")
        val script = scriptFile.readText()

        assertTrue("Must contain light SVG logo", script.contains("PREMIUM_SVG_LIGHT"))
        assertTrue("Must contain dark SVG logo", script.contains("PREMIUM_SVG_DARK"))
        assertTrue("Must target desktop logo", script.contains("ytd-topbar-logo-renderer #logo-icon"))
        assertTrue("Must target mobile logo", script.contains("ytm-home-logo a"))
        assertTrue("Must respond to prefers-color-scheme", script.contains("prefers-color-scheme: dark"))
        assertTrue("Must respond to YouTube SPA navigation", script.contains("yt-navigate-finish"))
        assertTrue("Must preserve exportFunction", script.contains("exportFunction"))
        assertTrue("Must keep ad slot hiding", script.contains("ytm-promoted-sparkles-web-renderer"))
        assertTrue("Must keep overlay ad hiding", script.contains(".ytp-ad-overlay-container"))
        assertFalse("Must not poll with setInterval", script.contains("setInterval"))
        assertFalse("Must not use setTimeout", script.contains("setTimeout"))
        assertFalse("Must not use MutationObserver", script.contains("MutationObserver"))
        assertFalse("Must not fake Premium entitlements", script.contains("isPremium"))
        assertFalse("Must not fake Premium subscription state", script.contains("hasPremium"))
    }

    // -------------------------------------------------------------------------
    // BUG 4: Brave-like download-link tap popup bypass
    // -------------------------------------------------------------------------

    @Test
    fun `movie download link under overlay honors recovered sharelink once and blocks ad popups`() {
        val now = 10_000L
        val moviePage = "https://movies-hub.example.net/film/interstellar"
        val realSharelink = "https://sharelink.example.org/file/abc123"
        val adPopup = "https://go.popads.net/afu.php?zoneid=99"
        val secondPopup = "https://spam-offer.example.biz/win"

        val tap = UserTapContext(
            pageUrl = moviePage,
            href = realSharelink,
            isVisibleLink = true,
            isOverlayTrap = true,
            isInteractiveButton = false,
            timestampMs = now - 100L,
            isDownloadTarget = true,
            targetBlank = true,
            tapId = 42L,
            recoveredFromOverlay = true
        )

        // Ad popup is ALWAYS blocked
        assertEquals(
            PopupDecision.Block(BlockedPopupReason.AD_DOMAIN),
            PopupBlockerPolicy.evaluateNewWindow(
                sourcePageUrl = moviePage,
                targetUrl = adPopup,
                hasUserGesture = true,
                blockPopupsEnabled = true,
                allowedSites = emptySet(),
                lastTap = tap,
                nowMs = now
            )
        )

        // Real sharelink href recovered from under the overlay is allowed ONCE
        assertEquals(
            PopupDecision.Allow,
            PopupBlockerPolicy.evaluateNewWindow(
                sourcePageUrl = moviePage,
                targetUrl = realSharelink,
                hasUserGesture = true,
                blockPopupsEnabled = true,
                allowedSites = emptySet(),
                lastTap = tap,
                nowMs = now,
                tapAlreadyHonored = false
            )
        )

        // After the tap was honored once, a second popup on the same tap is blocked
        assertEquals(
            PopupDecision.Block(BlockedPopupReason.SCRIPT_OR_TIMER),
            PopupBlockerPolicy.evaluateNewWindow(
                sourcePageUrl = moviePage,
                targetUrl = realSharelink,
                hasUserGesture = true,
                blockPopupsEnabled = true,
                allowedSites = emptySet(),
                lastTap = tap,
                nowMs = now,
                tapAlreadyHonored = true
            )
        )

        // An unrelated hijack URL on that overlay tap stays blocked
        assertEquals(
            PopupDecision.Block(BlockedPopupReason.OVERLAY_TRAP),
            PopupBlockerPolicy.evaluateNewWindow(
                sourcePageUrl = moviePage,
                targetUrl = secondPopup,
                hasUserGesture = true,
                blockPopupsEnabled = true,
                allowedSites = emptySet(),
                lastTap = tap,
                nowMs = now,
                tapAlreadyHonored = false
            )
        )

        // Smart bypass also skips once honored so there is never a double navigation
        assertEquals(
            SmartBypassAction.StayOnPage,
            PopupBlockerPolicy.resolveSmartBypass(
                sourcePageUrl = moviePage,
                blockedTargetUrl = adPopup,
                lastTap = tap,
                nowMs = now,
                tapAlreadyHonored = true
            )
        )
    }

    @Test
    fun `sharelink continue button opens clean intermediate chain once and keeps fake download ads blocked`() {
        val now = 20_000L
        val sharePage = "https://sharelink.example.org/file/abc123"
        val nextHop = "https://cdn-files.example.io/token/movie.mkv"

        val continueBtnTap = UserTapContext(
            pageUrl = sharePage,
            href = "",
            isVisibleLink = false,
            isOverlayTrap = false,
            isInteractiveButton = true,
            timestampMs = now - 80L,
            isDownloadTarget = false,
            isContinueOrDownloadButton = true,
            tapId = 77L
        )

        // First clean navigation from Continue button is allowed
        assertEquals(
            PopupDecision.Allow,
            PopupBlockerPolicy.evaluateNewWindow(
                sourcePageUrl = sharePage,
                targetUrl = nextHop,
                hasUserGesture = true,
                blockPopupsEnabled = true,
                allowedSites = emptySet(),
                lastTap = continueBtnTap,
                nowMs = now,
                tapAlreadyHonored = false
            )
        )

        // Second popup spawned by the same Continue tap is blocked
        assertEquals(
            PopupDecision.Block(BlockedPopupReason.SCRIPT_OR_TIMER),
            PopupBlockerPolicy.evaluateNewWindow(
                sourcePageUrl = sharePage,
                targetUrl = "https://other.example.biz/offer",
                hasUserGesture = true,
                blockPopupsEnabled = true,
                allowedSites = emptySet(),
                lastTap = continueBtnTap,
                nowMs = now,
                tapAlreadyHonored = true
            )
        )

        // Fake ad download domain stays blocked even from a Continue button
        assertEquals(
            PopupDecision.Block(BlockedPopupReason.AD_DOMAIN),
            PopupBlockerPolicy.evaluateNewWindow(
                sourcePageUrl = sharePage,
                targetUrl = "https://offer.adsterra.com/download-now-ad",
                hasUserGesture = true,
                blockPopupsEnabled = true,
                allowedSites = emptySet(),
                lastTap = continueBtnTap,
                nowMs = now,
                tapAlreadyHonored = false
            )
        )

        // Generic non-download, non-continue button still blocks unrelated cross-site popups
        val genericBtnTap = continueBtnTap.copy(isContinueOrDownloadButton = false, tapId = 78L)
        assertEquals(
            PopupDecision.Block(BlockedPopupReason.SCRIPT_OR_TIMER),
            PopupBlockerPolicy.evaluateNewWindow(
                sourcePageUrl = sharePage,
                targetUrl = "https://unrelated.example.biz/promo",
                hasUserGesture = true,
                blockPopupsEnabled = true,
                allowedSites = emptySet(),
                lastTap = genericBtnTap,
                nowMs = now,
                tapAlreadyHonored = false
            )
        )

        // Final file download URL passes same-tab redirect checks cleanly
        assertFalse(
            PopupBlockerPolicy.shouldBlockSameTabAdRedirect(
                currentPageUrl = sharePage,
                targetUrl = nextHop,
                isDirectNavigation = false,
                isRedirect = true,
                blockPopupsEnabled = true,
                allowedSites = emptySet(),
                lastTap = continueBtnTap,
                nowMs = now
            )
        )
    }

    @Test
    fun `remembered redirect ad domains remain blocked in evaluateNewWindow and resolveSmartBypass`() {
        val now = 30_000L
        val moviePage = "https://movies-test.example.net/watch"
        val badRedirect = "https://sneaky-redirect.example.xyz/landing"
        PopupBlockerPolicy.clearRememberedRedirectDomainsForTesting()
        try {
            assertTrue(PopupBlockerPolicy.rememberRedirectDomainForSite(moviePage, badRedirect))
            val btnTap = UserTapContext(
                pageUrl = moviePage,
                href = "",
                isVisibleLink = false,
                isOverlayTrap = false,
                isInteractiveButton = true,
                timestampMs = now - 50L,
                isContinueOrDownloadButton = true,
                tapId = 99L
            )
            assertEquals(
                PopupDecision.Block(BlockedPopupReason.AD_DOMAIN),
                PopupBlockerPolicy.evaluateNewWindow(
                    sourcePageUrl = moviePage,
                    targetUrl = badRedirect,
                    hasUserGesture = true,
                    blockPopupsEnabled = true,
                    allowedSites = emptySet(),
                    lastTap = btnTap,
                    nowMs = now
                )
            )
            assertEquals(
                SmartBypassAction.StayOnPage,
                PopupBlockerPolicy.resolveSmartBypass(
                    sourcePageUrl = moviePage,
                    blockedTargetUrl = "https://go.popads.net/click",
                    lastTap = btnTap.copy(href = badRedirect, isVisibleLink = true),
                    nowMs = now
                )
            )
        } finally {
            PopupBlockerPolicy.clearRememberedRedirectDomainsForTesting()
        }
    }
}
