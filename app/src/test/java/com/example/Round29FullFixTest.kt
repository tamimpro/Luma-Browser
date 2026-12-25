package com.example

import android.content.pm.ActivityInfo
import com.example.core.BrowserSettings
import com.example.core.FullscreenOverlayPlacement
import com.example.core.FullscreenOverlayPolicy
import com.example.core.FullscreenOrientation
import com.example.core.FullscreenVideoState
import com.example.core.GoogleDomainPolicy
import com.example.core.OrientationController
import com.example.core.OrientationOwner
import com.example.core.OrientationPhase
import com.example.core.PopupBlockerPolicy
import com.example.core.PreFullscreenOrientationSnapshot
import com.example.core.PrivacyLevel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class Round29FullFixTest {

    private val root: File by lazy {
        generateSequence(File(".").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "app/build.gradle.kts").exists() }
            ?: error("Could not locate project root")
    }

    private fun projectFile(rel: String): File = File(root, rel)

    // --- Version, appId, and hygiene ---

    @Test
    fun versionIs1_1_27Code29WithUnchangedAppIdAndZeroEmDashes() {
        assertEquals("com.aistudio.lumabrowser.k7m2vx", BuildConfig.APPLICATION_ID)
        assertEquals(37, BuildConfig.VERSION_CODE)
        assertEquals("1.1.35", BuildConfig.VERSION_NAME)

        val gradle = projectFile("app/build.gradle.kts").readText()
        assertTrue(gradle.contains("""applicationId = "com.aistudio.lumabrowser.k7m2vx""""))
        assertTrue(gradle.contains("versionCode = 37"))
        assertTrue(gradle.contains("""versionName = "1.1.35""""))

        val modifiedFiles = listOf(
            "app/build.gradle.kts",
            "app/src/main/java/com/example/core/OrientationController.kt",
            "app/src/main/java/com/example/core/FullscreenVideoModel.kt",
            "app/src/main/java/com/example/core/PrivacyConfig.kt",
            "app/src/main/java/com/example/core/PopupBlockerPolicy.kt",
            "app/src/main/java/com/example/data/SettingsStore.kt",
            "app/src/main/java/com/example/webapp/WebAppActivity.kt",
            "app/src/main/java/com/example/engine/GeckoEngineManager.kt",
            "app/src/main/java/com/example/ui/BrowserViewModel.kt",
            "app/src/main/java/com/example/ui/components/FullscreenVideoControls.kt",
            "app/src/main/java/com/example/ui/components/GeckoSurfaceContainer.kt",
            "app/src/main/java/com/example/ui/screens/SettingsSubPagesPrivacyMedia.kt",
            "app/src/main/java/com/example/ui/screens/SettingsAndAddonsScreens.kt",
            "app/src/main/java/com/example/MainActivity.kt",
            "app/src/main/assets/extensions/luma_helper/background.js",
            "app/src/main/assets/extensions/luma_helper/youtube_clean.js",
            "app/src/main/assets/extensions/luma_helper/video_buffer_cache.js",
            "app/src/main/assets/extensions/luma_helper/popup_guard.js",
            "app/src/main/assets/extensions/luma_helper/floating_ad_guard.js",
            "app/src/main/assets/extensions/luma_helper/dark_mode.js",
            "app/src/test/java/com/example/Round29FullFixTest.kt"
        )
        modifiedFiles.forEach { rel ->
            val content = projectFile(rel).readText()
            assertFalse("Em dash found in $rel", content.contains("\u2014"))
        }
    }

    // --- Bug 1 & Bug 3: OrientationController phase, single-capture snapshot, first exit & cycles ---

    @Test
    fun orientationPhasesTransitionCleanlyOnFirstExitAndRestorePortrait() {
        val controller = OrientationController()
        assertEquals(OrientationPhase.NORMAL, controller.state.phase)

        val enterSnapshot = PreFullscreenOrientationSnapshot(
            orientation = FullscreenOrientation.PORTRAIT,
            requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED,
            isInMultiWindow = false
        )
        val enterAction = controller.requestFullscreenOrientation(
            owner = OrientationOwner.BROWSER_FULLSCREEN,
            targetOrientation = FullscreenOrientation.LANDSCAPE,
            reason = "yt_fullscreen_enter",
            preLockSnapshot = enterSnapshot,
            isInMultiWindow = false
        )
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE, enterAction.requestedOrientation)
        assertEquals(OrientationPhase.FULLSCREEN, controller.state.phase)
        assertEquals(FullscreenOrientation.PORTRAIT, controller.state.preLockSnapshot?.orientation)

        // Attempt to overwrite snapshot mid-fullscreen (e.g. from landscape config change) must be ignored.
        val poisonedSnapshot = PreFullscreenOrientationSnapshot(
            orientation = FullscreenOrientation.LANDSCAPE,
            requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE,
            isInMultiWindow = false
        )
        controller.requestFullscreenOrientation(
            owner = OrientationOwner.BROWSER_FULLSCREEN,
            targetOrientation = FullscreenOrientation.LANDSCAPE,
            reason = "yt_fullscreen_reassert",
            preLockSnapshot = poisonedSnapshot,
            isInMultiWindow = false
        )
        assertEquals(
            "Pre-fullscreen snapshot must never be overwritten by landscape lock",
            FullscreenOrientation.PORTRAIT,
            controller.state.preLockSnapshot?.orientation
        )

        // First exit must snap immediately to PORTRAIT (not stay stuck in landscape).
        val exitAction = controller.releaseOwner(
            owner = OrientationOwner.BROWSER_FULLSCREEN,
            reason = "yt_fullscreen_exit_first",
            isInMultiWindow = false,
            nowMs = 1_000L
        )
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT, exitAction.requestedOrientation)
        assertEquals(OrientationPhase.EXITING_FULLSCREEN, controller.state.phase)
        assertTrue(controller.state.portraitHoldActive)

        // Watchdog releases portrait hold under 1s back to UNSPECIFIED (RESTORED).
        val releaseAction = controller.evaluateWatchdog(
            actualRequestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT,
            isBrowserFullscreenActive = false,
            isWatchFullscreenActive = false,
            isInMultiWindow = false,
            autoRotateEnabled = false,
            configIsPortrait = true,
            sensorDegrees = 0,
            nowMs = 1_900L
        )
        assertNotNull(releaseAction)
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED, releaseAction!!.requestedOrientation)
        assertEquals(OrientationPhase.RESTORED, controller.state.phase)
        assertFalse(controller.state.portraitHoldActive)
    }

    @Test
    fun tenRepeatedFullscreenCyclesAlwaysEnterLandscapeAndExitToPortrait() {
        val controller = OrientationController()
        var nowMs = 10_000L

        repeat(10) { cycle ->
            val snapshot = controller.captureSafeSnapshot(
                currentIsLandscape = false,
                currentRequestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED,
                isInMultiWindow = false
            )
            val enter = controller.requestFullscreenOrientation(
                owner = OrientationOwner.BROWSER_FULLSCREEN,
                targetOrientation = FullscreenOrientation.LANDSCAPE,
                reason = "cycle_${cycle}_enter",
                preLockSnapshot = snapshot,
                isInMultiWindow = false
            )
            assertEquals("Cycle $cycle enter", ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE, enter.requestedOrientation)
            assertEquals(OrientationPhase.FULLSCREEN, controller.state.phase)

            val exit = controller.releaseOwner(
                owner = OrientationOwner.BROWSER_FULLSCREEN,
                reason = "cycle_${cycle}_exit",
                isInMultiWindow = false,
                nowMs = nowMs
            )
            assertEquals("Cycle $cycle first exit", ActivityInfo.SCREEN_ORIENTATION_PORTRAIT, exit.requestedOrientation)
            assertEquals(OrientationPhase.EXITING_FULLSCREEN, controller.state.phase)

            val holdRelease = controller.evaluateWatchdog(
                actualRequestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT,
                isBrowserFullscreenActive = false,
                isWatchFullscreenActive = false,
                isInMultiWindow = false,
                autoRotateEnabled = true,
                configIsPortrait = true,
                sensorDegrees = 0,
                nowMs = nowMs + 400L
            )
            assertNotNull("Cycle $cycle hold release", holdRelease)
            assertEquals(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED, holdRelease!!.requestedOrientation)
            assertEquals(OrientationPhase.RESTORED, controller.state.phase)
            nowMs += 2_000L
        }
    }

    @Test
    fun portraitVideoStaysUnspecifiedAndWatchdogRecoversStaleLockUnder1Second() {
        val controller = OrientationController()
        val snap = PreFullscreenOrientationSnapshot(
            orientation = FullscreenOrientation.PORTRAIT,
            requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED,
            isInMultiWindow = false
        )
        val portraitEnter = controller.requestFullscreenOrientation(
            owner = OrientationOwner.BROWSER_FULLSCREEN,
            targetOrientation = FullscreenOrientation.PORTRAIT,
            reason = "shorts_enter",
            preLockSnapshot = snap,
            isInMultiWindow = false
        )
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED, portraitEnter.requestedOrientation)

        // Simulate stale landscape lock surviving when fullscreen is no longer active.
        val recovered = controller.evaluateWatchdog(
            actualRequestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE,
            isBrowserFullscreenActive = false,
            isWatchFullscreenActive = false,
            isInMultiWindow = false,
            autoRotateEnabled = false,
            configIsPortrait = false,
            sensorDegrees = 90,
            nowMs = 5_000L
        )
        assertNotNull(recovered)
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED, recovered!!.requestedOrientation)
        assertTrue(recovered.recoveredFromStaleLock)
        assertEquals(OrientationPhase.RESTORED, controller.state.phase)
        assertTrue(OrientationController.DEFAULT_MAX_PORTRAIT_HOLD_MS < 1_000L)
    }

    @Test
    fun recoverOnUserBackOrPortraitReleasesActiveHoldOrStaleLock() {
        val controller = OrientationController()
        controller.requestFullscreenOrientation(
            owner = OrientationOwner.BROWSER_FULLSCREEN,
            targetOrientation = FullscreenOrientation.LANDSCAPE,
            reason = "enter",
            preLockSnapshot = PreFullscreenOrientationSnapshot(
                FullscreenOrientation.PORTRAIT,
                ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED,
                false
            ),
            isInMultiWindow = false
        )
        // While fullscreen is still active, recovery must be a no-op.
        assertNull(
            controller.recoverOnUserPortraitOrBack(
                actualRequestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE,
                isBrowserFullscreenActive = true,
                isWatchFullscreenActive = false
            )
        )
        // Once fullscreen ends, recovery forces UNSPECIFIED immediately.
        val action = controller.recoverOnUserPortraitOrBack(
            actualRequestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE,
            isBrowserFullscreenActive = false,
            isWatchFullscreenActive = false
        )
        assertNotNull(action)
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED, action!!.requestedOrientation)
        assertEquals(OrientationPhase.RESTORED, controller.state.phase)
    }

    @Test
    fun webAppActivityWiresOrientationControllerCutoutAndTrackingPolicy() {
        val src = projectFile("app/src/main/java/com/example/webapp/WebAppActivity.kt").readText()
        assertTrue(src.contains("OrientationController"))
        assertTrue(src.contains("applyOrientationAction"))
        assertTrue(src.contains("LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES"))
        assertTrue(src.contains("installVideoAspectListener"))
        assertTrue(src.contains("GoogleDomainPolicy.shouldEnableTrackingProtection"))
        assertTrue(src.contains("notifyStandaloneAppMode"))
        assertTrue(src.contains("portraitHoldListener"))
        assertTrue(src.contains("orientationWatchdogJob"))
    }

    @Test
    fun viewModelExpiresStaleFullscreenOverlayFlagToFixFirstExit() {
        val vm = projectFile("app/src/main/java/com/example/ui/BrowserViewModel.kt").readText()
        assertTrue(vm.contains("fullscreenOverlayOpenAtMs"))
        assertTrue(vm.contains("lastSeekDispatchedAtMs"))
        assertTrue(vm.contains("lastSeekDispatchedTargetSec"))
        assertTrue(vm.contains("setEnhancedVideoPlayerEnabled"))
    }

    // --- Bug 2: Open App removed only in standalone YouTube mode ---

    @Test
    fun youtubeCleanScopesOpenAppRemovalToStandaloneAndProtectsAccountControls() {
        val ytJs = projectFile("app/src/main/assets/extensions/luma_helper/youtube_clean.js").readText()
        assertTrue(ytJs.contains("data-luma-standalone-yt"))
        assertTrue(ytJs.contains("detectDisplayModeStandalone"))
        assertTrue(ytJs.contains("applyStandaloneFlag"))
        assertTrue(ytJs.contains("hideOpenAppButtonsInTopbar"))
        assertTrue(ytJs.contains("OPEN_APP_TEXT_RE"))
        assertTrue(ytJs.contains("PROTECTED_TOPBAR_RE"))
        assertTrue(ytJs.contains("scheduleOpenAppSweep"))
        assertTrue(ytJs.contains("yt-navigate-finish"))
        assertTrue(ytJs.contains("isOverlayRelatedClick"))
        assertTrue(ytJs.contains("emitVideoAspectIfAvailable"))
        assertTrue(ytJs.contains("fullscreen_exit_intent"))
        assertFalse(ytJs.contains("setTimeout"))
        assertFalse(ytJs.contains("setInterval"))
        assertFalse(ytJs.contains("MutationObserver"))

        val bgJs = projectFile("app/src/main/assets/extensions/luma_helper/background.js").readText()
        assertTrue(bgJs.contains("standaloneAppHosts"))
        assertTrue(bgJs.contains("standalone_app_mode"))
        assertTrue(bgJs.contains("standaloneAppMode"))
    }

    // --- Bug 4: Seek lag & buffering spinner suppression ---

    @Test
    fun bufferedSeekSuppressesBufferingSpinnerWhileUnbufferedShowsIt() {
        val bufferedState = FullscreenVideoState(
            tabId = "t1",
            hasActiveVideo = true,
            isPlaying = true,
            isBuffering = true,
            currentTimeSec = 30.0,
            durationSec = 120.0,
            bufferedEndSec = 60.0,
            seekPendingUntilMs = 2_000L
        )
        assertTrue(bufferedState.isTargetBuffered(30.0))
        assertTrue(bufferedState.isTargetBuffered(59.8))
        assertFalse(bufferedState.isTargetBuffered(60.0))
        assertFalse(bufferedState.shouldShowBufferingSpinner(nowMs = 1_500L))

        val unbufferedState = bufferedState.copy(currentTimeSec = 75.0)
        assertFalse(unbufferedState.isTargetBuffered(75.0))
        assertTrue(unbufferedState.shouldShowBufferingSpinner(nowMs = 1_500L))

        val expiredPendingState = bufferedState.copy(seekPendingUntilMs = 1_000L)
        assertTrue(expiredPendingState.shouldShowBufferingSpinner(nowMs = 1_500L))

        val controlsSrc = projectFile("app/src/main/java/com/example/ui/components/FullscreenVideoControls.kt").readText()
        assertTrue(controlsSrc.contains("state.shouldShowBufferingSpinner()"))
    }

    @Test
    fun videoBufferCacheThrottlesObserverAndDeduplicatesBannerWrites() {
        val js = projectFile("app/src/main/assets/extensions/luma_helper/video_buffer_cache.js").readText()
        assertTrue(js.contains("lastBannerText"))
        assertTrue(js.contains("setTimeout"))
        assertTrue(js.contains("added.length") || js.contains("mutationMayContainVideo"))
    }

    // --- Bug 5: Google search narrow allowlist preserved ---

    @Test
    fun googleDomainPolicyKeepsNarrowAllowlistAndNeverAllowlistsYoutubeOrAds() {
        assertEquals(
            setOf("www.google.com", "accounts.google.com", "www.gstatic.com"),
            GoogleDomainPolicy.narrowFirstPartyAllowlist
        )
        assertTrue(GoogleDomainPolicy.isGoogleServiceAllowlistedHost("https://www.google.com/search?q=luma"))
        assertTrue(GoogleDomainPolicy.isGoogleServiceAllowlistedHost("https://accounts.google.com/signin"))
        assertTrue(GoogleDomainPolicy.isGoogleServiceAllowlistedHost("https://www.gstatic.com/images/logo.png"))

        assertFalse(GoogleDomainPolicy.isGoogleServiceAllowlistedHost("https://www.youtube.com/watch?v=abc"))
        assertFalse(GoogleDomainPolicy.isGoogleServiceAllowlistedHost("https://m.youtube.com"))
        assertFalse(GoogleDomainPolicy.isGoogleServiceAllowlistedHost("https://rr1.sn-test.googlevideo.com/videoplayback"))
        assertFalse(GoogleDomainPolicy.isGoogleServiceAllowlistedHost("https://doubleclick.net"))
        assertFalse(GoogleDomainPolicy.isGoogleServiceAllowlistedHost("https://googlesyndication.com"))
        assertFalse(GoogleDomainPolicy.isGoogleServiceAllowlistedHost("https://googleadservices.com"))
        assertFalse(GoogleDomainPolicy.isGoogleServiceAllowlistedHost("https://adservice.google.com"))

        // Tracking protection stays off only for narrow Google allowlist in BALANCED mode, always on for YouTube.
        assertFalse(GoogleDomainPolicy.shouldEnableTrackingProtection("https://www.google.com", PrivacyLevel.BALANCED, null))
        assertTrue(GoogleDomainPolicy.shouldEnableTrackingProtection("https://www.youtube.com", PrivacyLevel.BALANCED, null))
    }

    // --- Bug 6: Website own player by default ---

    @Test
    fun enhancedVideoPlayerDefaultsToFalseAndHidesNativeOverlayByDefault() {
        assertFalse(BrowserSettings().enhancedVideoPlayerEnabled)

        val genericVideo = FullscreenVideoState(
            tabId = "t1",
            pageUrl = "https://video.example.org/watch/42",
            tabUrl = "https://video.example.org/watch/42",
            hasActiveVideo = true,
            isYoutubeHost = false
        )
        assertEquals(
            FullscreenOverlayPlacement.HIDDEN,
            FullscreenOverlayPolicy.resolvePlacement(
                isFullscreen = true,
                isInPip = false,
                activeTabUrl = "https://video.example.org/watch/42",
                videoState = genericVideo
            )
        )
        assertEquals(
            FullscreenOverlayPlacement.NATIVE_CONTROLS,
            FullscreenOverlayPolicy.resolvePlacement(
                isFullscreen = true,
                isInPip = false,
                activeTabUrl = "https://video.example.org/watch/42",
                videoState = genericVideo,
                enhancedVideoPlayerEnabled = true
            )
        )
        assertEquals(
            FullscreenOverlayPlacement.GENERIC_FALLBACK_TOP_CENTER,
            FullscreenOverlayPolicy.resolvePlacement(
                isFullscreen = true,
                isInPip = false,
                activeTabUrl = "https://video.example.org/watch/42",
                videoState = FullscreenVideoState()
            )
        )

        val settingsUi = projectFile("app/src/main/java/com/example/ui/screens/SettingsSubPagesPrivacyMedia.kt").readText()
        assertTrue(settingsUi.contains("enhanced_video_player_switch"))
    }

    // --- Bug 7: Adult/casino ads blocked + scroll throttling ---

    @Test
    fun popupBlockerPolicyBlocksAdultCamAndCasinoAdDomainsAndMarkers() {
        val sampleBlockedDomains = listOf(
            "chaturbate.com",
            "bongacams.com",
            "stripchat.com",
            "livejasmin.com",
            "jerkmate.com",
            "bet365.com",
            "stake.com",
            "bc.game",
            "1xbet.mobi",
            "melbet.org",
            "mostbet.org",
            "baji.live",
            "jilibet.com"
        )
        sampleBlockedDomains.forEach { domain ->
            assertTrue("Expected $domain in blockedAdAndPopunderDomains", domain in PopupBlockerPolicy.blockedAdAndPopunderDomains)
            assertTrue("Expected isBlockedAdOrPopupDomain($domain)", PopupBlockerPolicy.isBlockedAdOrPopupDomain("https://$domain/promo"))
        }

        val sampleMarkers = listOf(
            "/adult-ad",
            "/cam-ad",
            "/casino-ad",
            "/betting-ad",
            "/slot-ad",
            "/gambling-ad",
            "/18plus",
            "/popunder/",
            "/clickunder/"
        )
        sampleMarkers.forEach { marker ->
            assertTrue("Expected $marker in fakeDownloadOrPopunderPathMarkers", marker in PopupBlockerPolicy.fakeDownloadOrPopunderPathMarkers)
        }
    }

    @Test
    fun floatingAdGuardPopupGuardAndDarkModePauseOrThrottleDuringScroll() {
        val floatingJs = projectFile("app/src/main/assets/extensions/luma_helper/floating_ad_guard.js").readText()
        assertTrue(floatingJs.contains("isScrollingNow"))
        assertTrue(floatingJs.contains("requestAnimationFrame(flushPendingCandidates)"))
        assertTrue(floatingJs.contains("320"))
        assertTrue(floatingJs.contains("chaturbate.com"))
        assertTrue(floatingJs.contains("bet365.com"))
        assertFalse("Should no longer use queueMicrotask storm", floatingJs.contains("queueMicrotask(flushPendingCandidates)"))

        val popupJs = projectFile("app/src/main/assets/extensions/luma_helper/popup_guard.js").readText()
        assertTrue(popupJs.contains("GAMBLING_CTA_RE"))
        assertTrue(popupJs.contains("chaturbate.com"))
        assertTrue(popupJs.contains("1xbet.mobi"))

        val darkJs = projectFile("app/src/main/assets/extensions/luma_helper/dark_mode.js").readText()
        assertTrue(darkJs.contains("isDarkScrollActive"))
        assertTrue(darkJs.contains("250"))
    }
}
