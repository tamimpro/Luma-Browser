package com.example

import com.example.core.LumaFilterEngine
import com.example.core.YouTubeMusicPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class Round38FixesTest {

    private fun readProjectFile(path: String): String {
        val candidates = listOf(File(path), File("..", path))
        return candidates.first { it.exists() }.readText()
    }

    @Test
    fun versionBumpedOnceTo1_1_36_vc38_andAppIdUnchanged() {
        assertEquals(41, BuildConfig.VERSION_CODE)
        assertEquals("1.1.39", BuildConfig.VERSION_NAME)
        val gradle = readProjectFile("app/build.gradle.kts")
        assertTrue(gradle.contains("versionCode = 41"))
        assertTrue(gradle.contains("""versionName = "1.1.39""""))
        assertTrue(gradle.contains("""applicationId = "com.aistudio.lumabrowser.k7m2vx""""))
        val flm = readProjectFile("app/src/main/java/com/example/data/FilterListManager.kt")
        assertTrue(flm.contains("LumaBrowser/1.1.39"))
    }

    @Test
    fun youtubeMusicDesktopUaPolicyIsNarrowlyScoped() {
        assertTrue(YouTubeMusicPolicy.isYouTubeMusicUrl("https://music.youtube.com/"))
        assertTrue(YouTubeMusicPolicy.isYouTubeMusicUrl("https://music.youtube.com/watch?v=abc"))
        assertFalse(YouTubeMusicPolicy.isYouTubeMusicUrl("https://m.youtube.com/watch?v=abc"))
        assertFalse(YouTubeMusicPolicy.isYouTubeMusicUrl("https://www.youtube.com/watch?v=abc"))
        assertFalse(YouTubeMusicPolicy.isYouTubeMusicUrl("https://example.com/"))

        assertTrue(YouTubeMusicPolicy.shouldUseDesktopModeForYouTubeMusic("https://music.youtube.com/", false))
        assertFalse(YouTubeMusicPolicy.shouldUseDesktopModeForYouTubeMusic("https://music.youtube.com/", true, siteRuleDesktopOverride = false))
        assertFalse(YouTubeMusicPolicy.shouldUseDesktopModeForYouTubeMusic("https://m.youtube.com/", false))
        assertFalse(YouTubeMusicPolicy.shouldUseDesktopModeForYouTubeMusic("https://www.youtube.com/", false))
        assertTrue(YouTubeMusicPolicy.shouldUseDesktopModeForYouTubeMusic("https://example.com/", true))
    }

    @Test
    fun youtubeMusicProtectedApiEndpointsAllowPlayerTabsWhileStillBlockingAds() {
        assertTrue(YouTubeMusicPolicy.isProtectedYouTubeMusicApiPath("https://music.youtube.com/youtubei/v1/next?prettyPrint=false"))
        assertTrue(YouTubeMusicPolicy.isProtectedYouTubeMusicApiPath("https://music.youtube.com/youtubei/v1/browse?prettyPrint=false"))
        assertTrue(YouTubeMusicPolicy.isProtectedYouTubeMusicApiPath("https://music.youtube.com/youtubei/v1/player?prettyPrint=false"))
        assertTrue(YouTubeMusicPolicy.isProtectedYouTubeMusicApiPath("https://music.youtube.com/youtubei/v1/music/get_search_suggestions"))
        assertTrue(YouTubeMusicPolicy.isProtectedYouTubeMusicApiPath("https://music.youtube.com/youtubei/v1/comment/get"))
        assertTrue(YouTubeMusicPolicy.isProtectedYouTubeMusicApiPath("https://music.youtube.com/youtubei/v1/guide"))

        // Ad endpoints must NEVER be protected.
        assertFalse(YouTubeMusicPolicy.isProtectedYouTubeMusicApiPath("https://music.youtube.com/youtubei/v1/player/ad_break"))
        assertFalse(YouTubeMusicPolicy.isProtectedYouTubeMusicApiPath("https://music.youtube.com/pagead/adview"))
        assertFalse(YouTubeMusicPolicy.isProtectedYouTubeMusicApiPath("https://music.youtube.com/api/stats/ads"))
        assertFalse(YouTubeMusicPolicy.isProtectedYouTubeMusicApiPath("https://music.youtube.com/youtubei/v1/next?ad_break=1"))
        assertFalse(YouTubeMusicPolicy.isProtectedYouTubeMusicApiPath("https://www.youtube.com/youtubei/v1/next"))

        // LumaFilterEngine wires the same narrow protection.
        assertTrue(
            LumaFilterEngine.isProtectedMediaOrDownload(
                "https://music.youtube.com/youtubei/v1/browse?prettyprint=false",
                "music.youtube.com"
            )
        )
        assertFalse(
            LumaFilterEngine.isProtectedMediaOrDownload(
                "https://music.youtube.com/youtubei/v1/player/ad_break",
                "music.youtube.com"
            )
        )
    }

    @Test
    fun avSwitchRestorePolicyPreservesPositionOnlyWhenResetNearZero() {
        // YT Music unexpectedly restarted from 0s after Song <-> Video switch.
        val restore = YouTubeMusicPolicy.resolveAvSwitchRestoreTarget(
            savedPosSec = 74.5,
            newPosSec = 0.2,
            wasPlaying = true,
            switchAgeMs = 1_200L,
            switchAvailable = true,
            newDurationSec = 210.0
        )
        assertTrue(restore.shouldSeek)
        assertEquals(74.5, restore.targetPositionSec, 0.01)
        assertTrue(restore.desiredPlaying)
        assertTrue(restore.shouldClearSnapshot)

        // Clamps safely when video version is shorter than saved song position.
        val clamped = YouTubeMusicPolicy.resolveAvSwitchRestoreTarget(
            savedPosSec = 195.0,
            newPosSec = 0.0,
            wasPlaying = false,
            switchAgeMs = 900L,
            switchAvailable = true,
            newDurationSec = 180.0
        )
        assertTrue(clamped.shouldSeek)
        assertEquals(179.5, clamped.targetPositionSec, 0.01)
        assertFalse(clamped.desiredPlaying)

        // Does NOT fight YouTube Music when it already kept position.
        val kept = YouTubeMusicPolicy.resolveAvSwitchRestoreTarget(
            savedPosSec = 74.5,
            newPosSec = 74.1,
            wasPlaying = true,
            switchAgeMs = 1_000L,
            switchAvailable = true,
            newDurationSec = 210.0
        )
        assertFalse(kept.shouldSeek)
        assertEquals(74.1, kept.targetPositionSec, 0.01)

        // Expired snapshot or unavailable switch must never seek.
        val expired = YouTubeMusicPolicy.resolveAvSwitchRestoreTarget(
            savedPosSec = 60.0,
            newPosSec = 0.0,
            wasPlaying = true,
            switchAgeMs = YouTubeMusicPolicy.AV_SWITCH_WINDOW_MS + 1L,
            switchAvailable = true
        )
        assertFalse(expired.shouldSeek)

        val unavailable = YouTubeMusicPolicy.resolveAvSwitchRestoreTarget(
            savedPosSec = 60.0,
            newPosSec = 0.0,
            wasPlaying = true,
            switchAgeMs = 500L,
            switchAvailable = false
        )
        assertFalse(unavailable.shouldSeek)
    }

    @Test
    fun scriptsAndManifestProtectYouTubeMusicPlayerUiAndAvSwitchWithoutForbiddenTokens() {
        val manifest = readProjectFile("app/src/main/assets/extensions/luma_helper/manifest.json")
        assertTrue(manifest.contains("*://music.youtube.com/*"))
        // Excluded from popup_guard, floating_ad_guard, and filter_cosmetic (plus injected into youtube_clean).
        assertTrue(manifest.split("*://music.youtube.com/*").size - 1 >= 4)

        val cosmetic = readProjectFile("app/src/main/assets/extensions/luma_helper/filter_cosmetic.js")
        assertTrue(cosmetic.contains("""initHost === "music.youtube.com""""))

        val darkMode = readProjectFile("app/src/main/assets/extensions/luma_helper/dark_mode.js")
        assertTrue(darkMode.contains("""pageHost === "music.youtube.com""""))

        val bg = readProjectFile("app/src/main/assets/extensions/luma_helper/background.js")
        assertTrue(bg.contains("YOUTUBE_MUSIC_PLAYER_API_RE"))
        assertTrue(bg.contains("""msg.type === "ytm_av_switch""""))

        val ytClean = readProjectFile("app/src/main/assets/extensions/luma_helper/youtube_clean.js")
        assertTrue(ytClean.contains("ytmusic-player-page[player-page-open_]:not([hidden])"))
        assertTrue(ytClean.contains("ytmusic-lyrics-shelf-renderer:not([hidden])"))
        assertTrue(ytClean.contains("ytmusic-description-shelf-renderer:not([hidden])"))
        assertTrue(ytClean.contains("ytmusic-player-queue:not([hidden])"))
        assertTrue(ytClean.contains("ytmusic-av-toggle:not([hidden])"))
        assertTrue(ytClean.contains("clearStuckYtMusicOverlays"))
        assertTrue(ytClean.contains("tp-yt-iron-overlay-backdrop[data-luma-dismissed-backdrop='1']"))
        assertTrue(ytClean.contains("YTM_SKIP_BUTTON_SEL"))
        assertTrue(ytClean.contains("hasActiveAdUiMarker"))
        assertTrue(ytClean.contains("ytm_ad_state"))
        assertTrue(ytClean.contains("boundVideoEl = null;"))
        assertFalse(ytClean.contains("visibility: visible !important; opacity: 1 !important; pointer-events: auto;"))
        assertTrue(ytClean.contains("captureAvSwitchIntentIfApplicable"))
        assertTrue(ytClean.contains("maybeRestoreAfterAvSwitch"))
        assertTrue(ytClean.contains("sawLoadStart"))
        assertTrue(ytClean.contains("ytm_av_switch"))
        // Forbidden tokens must never appear in youtube_clean.js.
        val forbidden = listOf("setTimeout", "setInterval", "MutationObserver", "isPremium", "hasPremium")
        for (tok in forbidden) {
            assertFalse("Forbidden token $tok found in youtube_clean.js", ytClean.contains(tok))
        }

        val bufferHelper = readProjectFile("app/src/main/assets/extensions/luma_helper/video_buffer_cache.js")
        assertTrue(bufferHelper.contains("isYtMusicHost && navigator.onLine !== false"))
    }

    @Test
    fun midSongAdPolicyNeverSkipsSongOrQueueAndIgnoresStaleAdClassOnShortSongs() {
        // Real mid-song ad (25s with active ad UI marker) on music.youtube.com: mute/fast-forward only, never seek/advance.
        val midAd = YouTubeMusicPolicy.evaluateYtMusicAdPlayback(
            isMusicYoutubeHost = true,
            hasAdShowingClass = true,
            hasAdInterruptingClass = false,
            hasActiveAdUiMarker = true,
            durationSec = 25.0
        )
        assertTrue(midAd.isConfirmedAd)
        assertTrue(midAd.shouldMuteAndFastForward)
        assertFalse(midAd.shouldSeekToEnd)
        assertFalse(midAd.shouldAdvanceQueue)
        assertFalse(midAd.shouldRestoreMainSong)

        // Short normal song (150s) with stale .ad-showing class and no active ad UI marker: MUST NOT touch song!
        val staleShortSong = YouTubeMusicPolicy.evaluateYtMusicAdPlayback(
            isMusicYoutubeHost = true,
            hasAdShowingClass = true,
            hasAdInterruptingClass = false,
            hasActiveAdUiMarker = false,
            durationSec = 150.0
        )
        assertFalse(staleShortSong.isConfirmedAd)
        assertFalse(staleShortSong.shouldMuteAndFastForward)
        assertFalse(staleShortSong.shouldSeekToEnd)
        assertFalse(staleShortSong.shouldAdvanceQueue)
        assertTrue(staleShortSong.shouldRestoreMainSong)

        // Main song over 120s even with stale marker: never flagged as ad on YT Music.
        val longSong = YouTubeMusicPolicy.evaluateYtMusicAdPlayback(
            isMusicYoutubeHost = true,
            hasAdShowingClass = true,
            hasAdInterruptingClass = true,
            hasActiveAdUiMarker = true,
            durationSec = 210.0
        )
        assertFalse(longSong.isConfirmedAd)
        assertTrue(longSong.shouldRestoreMainSong)

        // Normal YouTube video ad still allows skip-to-end.
        val ytVideoAd = YouTubeMusicPolicy.evaluateYtMusicAdPlayback(
            isMusicYoutubeHost = false,
            hasAdShowingClass = true,
            hasAdInterruptingClass = false,
            hasActiveAdUiMarker = true,
            durationSec = 15.0
        )
        assertTrue(ytVideoAd.isConfirmedAd)
        assertTrue(ytVideoAd.shouldSeekToEnd)
        assertFalse(ytVideoAd.shouldAdvanceQueue)
    }

    @Test
    fun stuckOverlayBackdropPolicyClearsOrphansAndKeepsLegitimateDialogs() {
        assertTrue(
            YouTubeMusicPolicy.shouldDismissOverlayBackdrop(
                backdropOpened = true,
                hasVisibleNonUpsellDialog = false,
                hasSuppressedUpsellDialog = false
            )
        )
        assertTrue(
            YouTubeMusicPolicy.shouldDismissOverlayBackdrop(
                backdropOpened = false,
                hasVisibleNonUpsellDialog = false,
                hasSuppressedUpsellDialog = true
            )
        )
        assertFalse(
            YouTubeMusicPolicy.shouldDismissOverlayBackdrop(
                backdropOpened = true,
                hasVisibleNonUpsellDialog = true,
                hasSuppressedUpsellDialog = false
            )
        )
        assertFalse(
            YouTubeMusicPolicy.shouldDismissOverlayBackdrop(
                backdropOpened = false,
                hasVisibleNonUpsellDialog = false,
                hasSuppressedUpsellDialog = false
            )
        )
    }

    @Test
    fun nativeWiringPreservesTransitionAndUnobstructedBottomTabs() {
        val engine = readProjectFile("app/src/main/java/com/example/engine/GeckoEngineManager.kt")
        assertTrue(engine.contains(""""ytm_av_switch""""))
        assertTrue(engine.contains(""""ytm_ad_state""""))
        assertTrue(engine.contains("MediaPlaybackBridge.beginTrackTransition"))

        val bg = readProjectFile("app/src/main/assets/extensions/luma_helper/background.js")
        assertTrue(bg.contains("""msg.type === "ytm_ad_state""""))

        val sessionMgr = readProjectFile("app/src/main/java/com/example/engine/TabSessionManager.kt")
        assertTrue(sessionMgr.contains("YouTubeMusicPolicy.shouldUseDesktopModeForYouTubeMusic"))

        val webApp = readProjectFile("app/src/main/java/com/example/webapp/WebAppActivity.kt")
        assertTrue(webApp.contains("YouTubeMusicPolicy.shouldUseDesktopModeForYouTubeMusic"))
        assertTrue(webApp.contains("Alignment.TopCenter"))
        assertTrue(webApp.contains("YouTubeMusicPolicy.isYouTubeMusicUrl(currentUrl)"))
    }
}
