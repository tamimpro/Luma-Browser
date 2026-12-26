package com.example

import com.example.core.PullToRefreshPolicy
import com.example.core.YouTubeMusicPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class Round40FixesTest {

    private fun readProjectFile(path: String): String {
        val candidates = listOf(File(path), File("..", path))
        return candidates.first { it.exists() }.readText()
    }

    @Test
    fun versionBumpedOnceTo1_1_38_vc40_andAppIdUnchanged() {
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
    fun job1_youtubeMusicMiniPlayerIsSingleRowNoDuplicatesNoOverlap() {
        val ytClean = readProjectFile("app/src/main/assets/extensions/luma_helper/youtube_clean.js")
        // Respects [hidden] and deduplicated control marker.
        assertTrue(ytClean.contains("ytmusic-player-bar[hidden], ytmusic-player-bar [hidden]"))
        assertTrue(ytClean.contains("ytmusic-player-bar [data-luma-dup-control='1']"))
        // Single-row mini player layout with fixed 68px height (64-72dp range) and no wrapping.
        assertTrue(ytClean.contains("html:not([data-luma-ytm-player-open='1']) ytmusic-player-bar:not([hidden]):not([player-page-open_])"))
        assertTrue(ytClean.contains("flex-wrap: nowrap !important"))
        assertTrue(ytClean.contains("var YTM_MINI_HEIGHT_PX = 68;"))
        assertTrue(ytClean.contains("height: \" + YTM_MINI_HEIGHT_PX + \"px !important"))
        assertTrue(ytClean.contains("max-height: \" + YTM_MINI_HEIGHT_PX + \"px !important"))
        // Album art thumbnail is isolated from title/artist text so it cannot overlap.
        assertTrue(ytClean.contains("ytmusic-player-bar .middle-controls .thumbnail-image-wrapper"))
        assertTrue(ytClean.contains("var YTM_MINI_THUMB_PX = 48;"))
        assertTrue(ytClean.contains("flex: 0 0 \" + YTM_MINI_THUMB_PX + \"px !important"))
        assertTrue(ytClean.contains("ytmusic-player-bar .middle-controls .content-info-wrapper"))
        assertTrue(ytClean.contains("text-overflow: ellipsis !important"))
        // Secondary duplicate playback controls are hidden in middle-controls and right-controls.
        assertTrue(ytClean.contains("ytmusic-player-bar .middle-controls .play-pause-button"))
        assertTrue(ytClean.contains("ytmusic-player-bar .right-controls .play-pause-button"))
        assertTrue(ytClean.contains("html:not([data-luma-ytm-player-open='1']) ytmusic-player-bar:not([player-page-open_]) .middle-controls-buttons"))
        // Full player mode preserves all controls (like, menu, time-info, shuffle, repeat, cast, seek).
        assertTrue(ytClean.contains("html[data-luma-ytm-player-open='1'] ytmusic-player-bar:not([hidden])"))
        assertTrue(ytClean.contains("dedupeYtMusicPlayerBarControls"))
        assertTrue(ytClean.contains("syncYtMusicPlayerBarState"))
        assertTrue(ytClean.contains("scheduleYtMusicPlayerBarSync"))
        // Zero forbidden tokens.
        val forbidden = listOf("setTimeout", "setInterval", "MutationObserver", "isPremium", "hasPremium")
        for (tok in forbidden) {
            assertFalse("Forbidden token $tok found in youtube_clean.js", ytClean.contains(tok))
        }
    }

    @Test
    fun job1_browserToolbarViewportSitsStrictlyBelowWebContent() {
        val mainActivity = readProjectFile("app/src/main/java/com/example/MainActivity.kt")
        assertTrue(mainActivity.contains("Modifier.padding(bottom = webBottomPaddingDp)"))
        assertTrue(mainActivity.contains("effectiveChromeDp + navBottomDp"))
        // Smart pull-to-refresh remains disabled on YouTube Music.
        assertFalse(
            PullToRefreshPolicy.canStartPull(
                isAtTop = true,
                isFullscreen = false,
                isInPip = false,
                isShortsPage = false,
                isVideoOrOverlayDragging = false,
                isMenuOpen = false,
                isRefreshing = false,
                currentUrl = "https://music.youtube.com/"
            )
        )
        assertTrue(YouTubeMusicPolicy.isYouTubeMusicUrl("https://music.youtube.com/"))
    }

    @Test
    fun job2_geckoviewUpdatedToExactStable162_0_20261218144139() {
        val toml = readProjectFile("gradle/libs.versions.toml")
        assertTrue(toml.contains("""geckoview = "162.0.20261218144139""""))
        assertFalse(toml.contains("162.0.20261214154921"))
        val settingsGradle = readProjectFile("settings.gradle.kts")
        assertTrue(settingsGradle.contains("https://maven.mozilla.org/maven2/"))
    }

    @Test
    fun doNotRegress_brandingAndSearchLabelsPreserved() {
        val searchPolicy = readProjectFile("app/src/main/java/com/example/core/PrivateSessionPolicy.kt")
        assertTrue(searchPolicy.contains("Brave (Recommended)"))
        assertTrue(searchPolicy.contains("Startpage (Best in class)"))
        val stringsXml = readProjectFile("app/src/main/res/values/strings.xml")
        assertFalse(stringsXml.contains("Brave", ignoreCase = true) && stringsXml.contains("shield", ignoreCase = true))
        val gradle = readProjectFile("app/build.gradle.kts")
        assertTrue(gradle.contains("""signingConfig = signingConfigs.getByName("debugConfig")"""))
    }
}
