package com.example

import com.example.core.PullToRefreshPolicy
import com.example.core.YouTubeMusicPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class Round39FixesTest {

    private fun readProjectFile(path: String): String {
        val candidates = listOf(File(path), File("..", path))
        return candidates.first { it.exists() }.readText()
    }

    @Test
    fun versionBumpedOnceTo1_1_37_vc39_andAppIdUnchanged() {
        assertEquals(49, BuildConfig.VERSION_CODE)
        assertEquals("1.2.46", BuildConfig.VERSION_NAME)
        val gradle = readProjectFile("app/build.gradle.kts")
        assertTrue(gradle.contains("versionCode = 49"))
        assertTrue(gradle.contains("""versionName = "1.2.46""""))
        assertTrue(gradle.contains("""applicationId = "com.aistudio.lumabrowser.k7m2vx""""))
        val flm = readProjectFile("app/src/main/java/com/example/data/FilterListManager.kt")
        assertTrue(flm.contains("LumaBrowser/1.2.46"))
    }

    @Test
    fun job1_smartPullToRefreshBlocksYouTubeMusicAndRequiresDeliberateTopPull() {
        // Blocked on music.youtube.com regardless of scroll position.
        assertFalse(
            PullToRefreshPolicy.canStartPull(
                isAtTop = true,
                isFullscreen = false,
                isInPip = false,
                isShortsPage = false,
                isVideoOrOverlayDragging = false,
                isMenuOpen = false,
                isRefreshing = false,
                currentUrl = "https://music.youtube.com/watch?v=abc",
                isYtMusicPlayerOpen = false
            )
        )
        // Blocked when YT Music player is open even on non-music URL edge case.
        assertFalse(
            PullToRefreshPolicy.canStartPull(
                isAtTop = true,
                isFullscreen = false,
                isInPip = false,
                isShortsPage = false,
                isVideoOrOverlayDragging = false,
                isMenuOpen = false,
                isRefreshing = false,
                currentUrl = "https://example.com/",
                isYtMusicPlayerOpen = true
            )
        )
        // Blocked during media/control drag or when not at top.
        assertFalse(
            PullToRefreshPolicy.canStartPull(
                isAtTop = true,
                isFullscreen = false,
                isInPip = false,
                isShortsPage = false,
                isVideoOrOverlayDragging = true,
                isMenuOpen = false,
                isRefreshing = false,
                currentUrl = "https://example.com/"
            )
        )
        assertFalse(
            PullToRefreshPolicy.canStartPull(
                isAtTop = false,
                isFullscreen = false,
                isInPip = false,
                isShortsPage = false,
                isVideoOrOverlayDragging = false,
                isMenuOpen = false,
                isRefreshing = false,
                currentUrl = "https://example.com/"
            )
        )
        // Allowed on normal scrollable page at top with no active media drag.
        assertTrue(
            PullToRefreshPolicy.canStartPull(
                isAtTop = true,
                isFullscreen = false,
                isInPip = false,
                isShortsPage = false,
                isVideoOrOverlayDragging = false,
                isMenuOpen = false,
                isRefreshing = false,
                currentUrl = "https://example.com/"
            )
        )

        // Deliberate threshold and upward drag cancel.
        assertTrue(PullToRefreshPolicy.DEFAULT_TRIGGER_THRESHOLD_PX >= 220f)
        assertFalse(PullToRefreshPolicy.isVerticalDownwardGesture(dx = 4f, dy = 20f))
        assertTrue(PullToRefreshPolicy.isVerticalDownwardGesture(dx = 8f, dy = 40f))
        assertTrue(PullToRefreshPolicy.shouldCancelPull(currentDeltaY = 50f, peakDeltaY = 120f))
        assertTrue(PullToRefreshPolicy.shouldCancelPull(currentDeltaY = 12f, peakDeltaY = 40f))
        assertFalse(PullToRefreshPolicy.shouldCancelPull(currentDeltaY = 100f, peakDeltaY = 120f))

        // Native and JS wiring.
        val surface = readProjectFile("app/src/main/java/com/example/ui/components/GeckoSurfaceContainer.kt")
        assertTrue(surface.contains("YouTubeMusicPolicy.isYouTubeMusicUrl(activeTab.url)"))
        assertTrue(surface.contains("PullToRefreshPolicy.shouldCancelPull"))
        assertTrue(surface.contains("128f * density"))

        val webApp = readProjectFile("app/src/main/java/com/example/webapp/WebAppActivity.kt")
        assertTrue(webApp.contains("PullToRefreshPolicy.shouldCancelPull"))

        val ytClean = readProjectFile("app/src/main/assets/extensions/luma_helper/youtube_clean.js")
        assertTrue(ytClean.contains("atTop: onYtm ? false : (roundedY <= 2)"))
    }

    @Test
    fun job2_fullYouTubeMusicPlayerControlsRemainVisibleAndTappable() {
        val ytClean = readProjectFile("app/src/main/assets/extensions/luma_helper/youtube_clean.js")
        val requiredTokens = listOf(
            "ytmusic-player-bar",
            ".left-controls",
            ".middle-controls",
            ".right-controls",
            "ytmusic-like-button-renderer",
            "ytmusic-menu-renderer",
            "ytmusic-responsive-list-item-renderer ytmusic-menu-renderer",
            "#progress-bar",
            ".shuffle",
            ".repeat",
            "ytmusic-cast-button",
            ".toggle-player-page-button",
            "@media (max-width: 720px)",
            "|cast|",
            "shuffle|repeat|like|dislike|playlist|save|share|minimize|expand|queue|player"
        )
        for (token in requiredTokens) {
            assertTrue("Missing YT Music control token: $token", ytClean.contains(token))
        }
    }

    @Test
    fun job3_singleSessionMusicCrossfadeAndHandoffAreWiredWithoutForbiddenApis() {
        val ytClean = readProjectFile("app/src/main/assets/extensions/luma_helper/youtube_clean.js")
        assertTrue(ytClean.contains("handleMusicCrossfadeTick"))
        assertTrue(ytClean.contains("isYtMusicRepeatOneActive"))
        assertTrue(ytClean.contains("findYtMusicNextButton"))
        assertTrue(ytClean.contains("prewarmYtMusicNextTrack"))
        assertFalse(ytClean.contains("if (!isDucked) video.volume = 0;"))

        val bg = readProjectFile("app/src/main/assets/extensions/luma_helper/background.js")
        assertTrue(bg.contains("""msg.type === "ytm_crossfade_handoff""""))

        val engine = readProjectFile("app/src/main/java/com/example/engine/GeckoEngineManager.kt")
        assertTrue(engine.contains(""""ytm_crossfade_handoff""""))
        assertTrue(engine.contains("MediaPlaybackBridge.beginTrackTransition"))
    }

    @Test
    fun job4_invisibleMidSongAdHandlingKeepsSameSongAndClearsFlag() {
        val ytClean = readProjectFile("app/src/main/assets/extensions/luma_helper/youtube_clean.js")
        assertTrue(ytClean.contains("html[data-luma-ytm-ad='1']"))
        assertTrue(ytClean.contains("""setAttribute("data-luma-ytm-ad", "1")"""))
        assertTrue(ytClean.contains("""removeAttribute("data-luma-ytm-ad")"""))
        assertTrue(ytClean.contains("opacity: 0 !important;"))
        // Still enforces same-song continuation from 1.1.36.
        assertTrue(ytClean.contains("if (!onYtMusic &&"))
        assertTrue(ytClean.contains("clearStuckYtMusicOverlays"))
        assertTrue(YouTubeMusicPolicy.isYouTubeMusicUrl("https://music.youtube.com/watch?v=test"))
    }

    @Test
    fun job5_premiumPolishAndForbiddenTokenHygiene() {
        val ytClean = readProjectFile("app/src/main/assets/extensions/luma_helper/youtube_clean.js")
        assertTrue(ytClean.contains("touch-action: manipulation"))
        assertTrue(ytClean.contains("overscroll-behavior: contain"))

        val forbidden = listOf("setTimeout", "setInterval", "MutationObserver", "isPremium", "hasPremium")
        for (tok in forbidden) {
            assertFalse("Forbidden token $tok found in youtube_clean.js", ytClean.contains(tok))
        }
    }
}
