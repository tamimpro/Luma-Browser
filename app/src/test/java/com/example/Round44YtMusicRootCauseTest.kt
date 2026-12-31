package com.example

import com.example.core.YouTubeMusicPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Round44YtMusicRootCauseTest {

    private fun projectFile(pathFromRoot: String): File {
        val fromRoot = File(pathFromRoot)
        if (fromRoot.exists()) return fromRoot
        return File(pathFromRoot.removePrefix("app/"))
    }

    @Test
    fun versionAndUserAgentMatchRound44() {
        assertEquals(49, BuildConfig.VERSION_CODE)
        assertEquals("1.2.46", BuildConfig.VERSION_NAME)

        val gradle = projectFile("app/build.gradle.kts").readText()
        assertTrue(gradle.contains("versionCode = 49"))
        assertTrue(gradle.contains("""versionName = "1.2.46""""))
        assertTrue(gradle.contains("""applicationId = "com.aistudio.lumabrowser.k7m2vx""""))

        val flm = projectFile("app/src/main/java/com/example/data/FilterListManager.kt").readText()
        assertTrue(flm.contains("LumaBrowser/1.2.46"))

        val wf = File(".github/workflows/android.yml").takeIf { it.exists() }
            ?: File("../.github/workflows/android.yml")
        val wfText = wf.readText()
        assertTrue(wfText.contains("KEYSTORE_PASSPHRASE"))
        assertTrue(wfText.contains("debug.keystore.enc"))
        assertTrue(wfText.contains(""""whatsNew":["Overall user experience increased"]"""))
    }

    @Test
    fun youtubeCleanUsesSingleNativeMiniOwnerAndRemovesConflictingNarrowHeuristic() {
        val js = projectFile("app/src/main/assets/extensions/luma_helper/youtube_clean.js").readText()
        assertTrue(js.contains("var nativeMiniPlayerActive = false;"))
        assertTrue(js.contains("apply_ytm_native_mini"))
        assertTrue(js.contains("""var nativeMiniVal = (!pageOpen && nativeMiniPlayerActive) ? "1" : "0";"""))
        assertFalse(js.contains("var narrow = (window.innerWidth || 0) <= 720;"))
        assertFalse(js.contains("transition: transform 120ms ease, opacity 120ms ease;"))

        // Preserve Round38-Round42 static hygiene constraints.
        assertFalse(js.contains("setTimeout"))
        assertFalse(js.contains("setInterval"))
        assertFalse(js.contains("MutationObserver"))
        assertFalse(js.contains("isPremium"))
        assertFalse(js.contains("hasPremium"))

        // Prevent silent initialization TypeError when document.readyState !== "loading".
        val initIdx = js.indexOf("function initListeners()")
        assertTrue(initIdx > 0)
        assertTrue(js.indexOf("var doc = window.document;") in 0 until initIdx)
        assertTrue(js.indexOf("var adSavedMediaState = new WeakMap();") in 0 until initIdx)
        assertTrue(js.indexOf("var OVERLAY_SELECTORS = [") in 0 until initIdx)
        assertTrue(js.indexOf("var SKIP_BUTTON_SEL =") in 0 until initIdx)
    }

    @Test
    fun youtubeCleanFixesOverlayLocksProgressBarOverlapAndAdSkipRecovery() {
        val js = projectFile("app/src/main/assets/extensions/luma_helper/youtube_clean.js").readText()
        assertTrue(js.contains("function isPopulatedLegitPopup(el)"))
        assertTrue(js.contains("function releaseStaleInertAndPointerLocks(docRef)"))
        assertTrue(js.contains("function hasPotentialYtmOverlayLock()"))
        assertTrue(js.contains("function isYtMusicControlUsable(el)"))
        assertTrue(js.contains("function resetMediaDragState()"))
        assertTrue(js.contains("touchcancel"))
        assertTrue(js.contains("z-index: 2 !important;"))
        assertTrue(js.contains("z-index: 3 !important;"))
        assertTrue(js.contains("padding: 24px 8px 8px 8px !important;"))
        assertTrue(js.contains("lastAdSkipClickTs"))
        assertTrue(js.contains("video_command_ack"))
        assertTrue(js.contains("ytm_ad_state"))
    }

    @Test
    fun protectedYouTubeMusicApiPathsMatchBackgroundScriptAndStillBlockAds() {
        val allowed = listOf(
            "https://music.youtube.com/youtubei/v1/get_queue",
            "https://music.youtube.com/youtubei/v1/updated_metadata",
            "https://music.youtube.com/youtubei/v1/feedback",
            "https://music.youtube.com/youtubei/v1/like/like",
            "https://music.youtube.com/youtubei/v1/playlist/create",
            "https://music.youtube.com/youtubei/v1/account/get_setting",
            "https://music.youtube.com/youtubei/v1/player",
            "https://music.youtube.com/youtubei/v1/next"
        )
        allowed.forEach { url ->
            assertTrue("Expected protected API path: $url", YouTubeMusicPolicy.isProtectedYouTubeMusicApiPath(url))
        }

        val blocked = listOf(
            "https://music.youtube.com/youtubei/v1/player/ad_break",
            "https://music.youtube.com/pagead/interaction/",
            "https://music.youtube.com/api/stats/ads?adformat=15",
            "https://www.youtube.com/youtubei/v1/get_queue"
        )
        blocked.forEach { url ->
            assertFalse("Expected NOT protected API path: $url", YouTubeMusicPolicy.isProtectedYouTubeMusicApiPath(url))
        }

        val bg = projectFile("app/src/main/assets/extensions/luma_helper/background.js").readText()
        assertTrue(bg.contains("get_queue|updated_metadata|feedback"))
        assertTrue(bg.contains("music|comment|like|playlist|account"))
        assertTrue(bg.contains("apply_ytm_native_mini"))
    }

    @Test
    fun nativeKotlinUsesSingleOwnersForMiniPlayerAndMediaSessionTrackCommands() {
        val engine = projectFile("app/src/main/java/com/example/engine/GeckoEngineManager.kt").readText()
        assertTrue(engine.contains("fun notifyYtmNativeMiniState(active: Boolean)"))
        assertTrue(engine.contains("lastSentYtmNativeMini"))
        assertTrue(engine.contains("val isYtmEvent = com.example.core.YouTubeMusicPolicy.isYouTubeMusicUrl(pageUrl)"))

        val tabMgr = projectFile("app/src/main/java/com/example/engine/TabSessionManager.kt").readText()
        assertTrue(tabMgr.contains("if (com.example.core.YouTubeMusicPolicy.isYouTubeMusicUrl(tabUrl) && session != null)"))
        assertTrue(tabMgr.contains("session.nextTrack()"))
        assertTrue(tabMgr.contains("session.previousTrack()"))

        val main = projectFile("app/src/main/java/com/example/MainActivity.kt").readText()
        assertTrue(main.contains("GeckoEngineManager.notifyYtmNativeMiniState("))

        val webApp = projectFile("app/src/main/java/com/example/webapp/WebAppActivity.kt").readText()
        assertTrue(webApp.contains("GeckoEngineManager.notifyYtmNativeMiniState("))
        assertTrue(webApp.contains("mediaSession.nextTrack()"))
        assertTrue(webApp.contains("mediaSession.previousTrack()"))
    }

    @Test
    fun modifiedRound44FilesContainNoEmDashes() {
        val files = listOf(
            "app/src/main/assets/extensions/luma_helper/youtube_clean.js",
            "app/src/main/assets/extensions/luma_helper/background.js",
            "app/src/main/java/com/example/core/YouTubeMusicPolicy.kt",
            "app/src/main/java/com/example/engine/GeckoEngineManager.kt",
            "app/src/main/java/com/example/engine/TabSessionManager.kt",
            "app/src/main/java/com/example/MainActivity.kt",
            "app/src/main/java/com/example/webapp/WebAppActivity.kt",
            "app/src/test/java/com/example/Round44YtMusicRootCauseTest.kt"
        )
        files.forEach { path ->
            val content = projectFile(path).readText()
            assertFalse("Unexpected em dash in $path", content.contains('\u2014'))
        }
    }
}
