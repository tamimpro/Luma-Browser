package com.example

import com.example.core.BrightnessRestoreTracker
import com.example.core.ReaderArticleParser
import com.example.core.SettingsCatalog
import com.example.core.WebPageTranslator
import com.example.watchmovie.data.TransientHttpException
import com.example.watchmovie.data.WatchOfflinePolicy
import com.example.watchmovie.data.WatchOfflineStatus
import com.example.watchmovie.player.NEXT_EPISODE_WINDOW_MS
import com.example.watchmovie.player.shouldShowNextEpisodeButton
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Round49FixesTest {

    private fun projectFile(path: String): File {
        val direct = File(path)
        if (direct.exists()) return direct
        val fromModule = File("../$path")
        if (fromModule.exists()) return fromModule
        return direct
    }

    @Test
    fun versionAndUpdaterWhatsNewMatchUserSpec() {
        assertEquals(49, BuildConfig.VERSION_CODE)
        assertEquals("1.2.46", BuildConfig.VERSION_NAME)
        val gradle = projectFile("app/build.gradle.kts").readText()
        assertTrue(gradle.contains("versionCode = 49"))
        assertTrue(gradle.contains("""versionName = "1.2.46""""))
        assertTrue(gradle.contains("""applicationId = "com.aistudio.lumabrowser.k7m2vx""""))

        val flm = projectFile("app/src/main/java/com/example/data/FilterListManager.kt").readText()
        assertTrue(flm.contains("LumaBrowser/1.2.46"))

        val workflow = projectFile(".github/workflows/android.yml").readText()
        assertTrue(
            workflow.contains(""""whatsNew":["Overall user experience increased"]""")
        )
    }

    @Test
    fun watchOfflineTransientErrorAndAutoResumePolicy() {
        assertTrue(WatchOfflinePolicy.isActiveOrQueuedStatus(WatchOfflineStatus.WAITING_FOR_NETWORK))
        assertTrue(WatchOfflinePolicy.isActiveOrQueuedStatus(WatchOfflineStatus.DOWNLOADING))
        assertTrue(WatchOfflinePolicy.isActiveOrQueuedStatus(WatchOfflineStatus.QUEUED))
        assertFalse(WatchOfflinePolicy.isActiveOrQueuedStatus(WatchOfflineStatus.FAILED))
        assertFalse(WatchOfflinePolicy.isActiveOrQueuedStatus(WatchOfflineStatus.PAUSED))

        assertTrue(WatchOfflinePolicy.isTransientHttpStatus(429))
        assertTrue(WatchOfflinePolicy.isTransientHttpStatus(500))
        assertTrue(WatchOfflinePolicy.isTransientHttpStatus(503))
        assertFalse(WatchOfflinePolicy.isTransientHttpStatus(404))
        assertFalse(WatchOfflinePolicy.isTransientHttpStatus(403))

        assertTrue(WatchOfflinePolicy.isTransientNetworkError(UnknownHostException("offline")))
        assertTrue(WatchOfflinePolicy.isTransientNetworkError(SocketTimeoutException("timeout")))
        assertTrue(WatchOfflinePolicy.isTransientNetworkError(IOException("connection reset")))
        assertTrue(WatchOfflinePolicy.isTransientNetworkError(TransientHttpException(503, "down")))
        assertFalse(WatchOfflinePolicy.isTransientNetworkError(IllegalStateException("bad")))

        assertTrue(WatchOfflinePolicy.retryBackoffMs(0) < WatchOfflinePolicy.retryBackoffMs(2))
    }

    @Test
    fun watchOfflineDownloadServiceIsRegisteredWithDataSyncType() {
        val manifest = projectFile("app/src/main/AndroidManifest.xml").readText()
        assertTrue(manifest.contains(".watchmovie.data.WatchOfflineDownloadService"))
        assertTrue(manifest.contains("""android:foregroundServiceType="dataSync""""))

        val service = projectFile("app/src/main/java/com/example/watchmovie/data/WatchOfflineDownloadService.kt").readText()
        assertTrue(service.contains("startForeground("))
        assertTrue(service.contains("SERVICE_NOTIFICATION_ID"))
        assertTrue(service.contains("ACTION_STOP"))
    }

    @Test
    fun nextEpisodeButtonOnlyShowsInLast60SecondsWhenNextExists() {
        assertEquals(60_000L, NEXT_EPISODE_WINDOW_MS)
        // Exactly 60s remaining -> visible
        assertTrue(shouldShowNextEpisodeButton(hasNextEpisode = true, controlsLocked = false, isEnded = false, durationMs = 180_000L, positionMs = 120_000L))
        // 60.001s remaining -> hidden
        assertFalse(shouldShowNextEpisodeButton(hasNextEpisode = true, controlsLocked = false, isEnded = false, durationMs = 180_000L, positionMs = 119_999L))
        // 0s remaining -> visible
        assertTrue(shouldShowNextEpisodeButton(hasNextEpisode = true, controlsLocked = false, isEnded = false, durationMs = 180_000L, positionMs = 180_000L))
        // Ended -> visible
        assertTrue(shouldShowNextEpisodeButton(hasNextEpisode = true, controlsLocked = false, isEnded = true, durationMs = 180_000L, positionMs = 180_000L))
        // No next episode -> hidden
        assertFalse(shouldShowNextEpisodeButton(hasNextEpisode = false, controlsLocked = false, isEnded = true, durationMs = 180_000L, positionMs = 180_000L))
        // Locked controls -> hidden
        assertFalse(shouldShowNextEpisodeButton(hasNextEpisode = true, controlsLocked = true, isEnded = false, durationMs = 180_000L, positionMs = 175_000L))
        // Unknown duration -> hidden until ended
        assertFalse(shouldShowNextEpisodeButton(hasNextEpisode = true, controlsLocked = false, isEnded = false, durationMs = 0L, positionMs = 10_000L))
    }

    @Test
    fun brightnessRestoreTrackerRestoresSystemDefaultAndExplicitPriorValue() {
        val tracker = BrightnessRestoreTracker()
        assertNull(tracker.consumeRestoreValue())

        // Case 1: system default (-1f)
        tracker.captureIfNeeded(-1f)
        val clamped = tracker.recordOverrideApplied(1.5f)
        assertEquals(1.0f, clamped, 0.0001f)
        assertTrue(tracker.hasOverride)
        assertEquals(-1f, tracker.consumeRestoreValue() ?: -99f, 0.0001f)
        assertFalse(tracker.hasOverride)
        // Idempotent restore
        assertNull(tracker.consumeRestoreValue())

        // Case 2: explicit prior value (0.35f), repeated adjustments must keep original 0.35f
        tracker.captureIfNeeded(0.35f)
        tracker.recordOverrideApplied(0.8f)
        tracker.recordOverrideApplied(0.95f)
        assertEquals(0.35f, tracker.consumeRestoreValue() ?: -99f, 0.0001f)
    }

    @Test
    fun googleTranslatorPinsEnglishAndBengaliAndParsesResponse() {
        val pinned = WebPageTranslator.SUPPORTED_LANGUAGES.filter { it.isPinned }.map { it.code }
        assertEquals(listOf("en", "bn"), pinned)
        assertEquals("English", WebPageTranslator.languageDisplayName("en"))
        assertEquals("Bengali", WebPageTranslator.languageDisplayName("bn"))
        assertEquals("Auto-detect", WebPageTranslator.languageDisplayName("auto"))

        val url = WebPageTranslator.buildRequestUrl("Hello world", "bn", "auto")
        assertTrue(url.startsWith("https://translate.googleapis.com/translate_a/single?client=gtx"))
        assertTrue(url.contains("sl=auto"))
        assertTrue(url.contains("tl=bn"))

        val sampleJson = """[[["হ্যালো ","Hello ",null,null,1],["বিশ্ব","world",null,null,1]],null,"en"]"""
        val (translated, detected) = WebPageTranslator.parseGoogleTranslateResponse(sampleJson)
        assertEquals("হ্যালো বিশ্ব", translated)
        assertEquals("en", detected)

        val split = WebPageTranslator.splitBatchResponse("One\n[[LUMA_TR_SPLIT]]\nTwo\n[[LUMA_TR_SPLIT]]\nThree", 3)
        assertEquals(listOf("One", "Two", "Three"), split)
        assertNull(WebPageTranslator.splitBatchResponse("Only one item", 2))
    }

    @Test
    fun readerArticleParserValidatesStructuredBlocks() {
        assertNull(ReaderArticleParser.parse(null))
        assertNull(ReaderArticleParser.parse(JSONObject().put("title", "Empty").put("blocks", JSONArray())))

        val articleJson = JSONObject()
            .put("url", "https://example.com/post")
            .put("title", "Sample Article")
            .put("siteName", "Example")
            .put("wordCount", 440)
            .put("readingMinutes", 2)
            .put(
                "blocks",
                JSONArray()
                    .put(JSONObject().put("type", "heading").put("level", 2).put("text", "Intro"))
                    .put(JSONObject().put("type", "paragraph").put("text", "Body paragraph text."))
                    .put(JSONObject().put("type", "quote").put("text", "Quoted wisdom."))
                    .put(JSONObject().put("type", "code").put("text", "println(42)"))
                    .put(JSONObject().put("type", "image").put("url", "javascript:alert(1)").put("caption", "Bad"))
                    .put(JSONObject().put("type", "image").put("url", "https://example.com/img.jpg").put("caption", "Good"))
            )
        val parsed = ReaderArticleParser.parse(articleJson)
        assertNotNull(parsed)
        assertEquals("Sample Article", parsed!!.title)
        assertEquals(5, parsed.blocks.size)
    }

    @Test
    fun addonsUiIsRemovedWhileBuiltInLumaHelperIsPreserved() {
        assertNull(SettingsCatalog.itemById("firefox_addons"))
        val mainActivity = projectFile("app/src/main/java/com/example/MainActivity.kt").readText()
        assertFalse(mainActivity.contains("AddonsScreen"))
        assertFalse(mainActivity.contains("ActivePanel.Addons"))
        assertFalse(mainActivity.contains("AddonInstallPromptDialog"))

        val dialogs = projectFile("app/src/main/java/com/example/ui/dialogs/BrowserDialogs.kt").readText()
        assertFalse(dialogs.contains("menu_addons"))
        assertFalse(dialogs.contains("AddonInstallPromptDialog"))

        val engine = projectFile("app/src/main/java/com/example/engine/GeckoEngineManager.kt").readText()
        assertTrue(engine.contains("""installBuiltIn("resource://android/assets/extensions/luma_helper/")"""))
        assertFalse(engine.contains("UBLOCK_ORIGIN_XPI_URL"))
        assertFalse(engine.contains("installExtensionFromUrl"))
    }

    @Test
    fun xHamsterAdRulesProtectMediaAndCoreUi() {
        val bg = projectFile("app/src/main/assets/extensions/luma_helper/background.js").readText()
        assertTrue(bg.contains("xhspot.com"))
        assertTrue(bg.contains("trafficstars.net"))
        assertTrue(bg.contains("XHAMSTER_CDN_HOST_RE"))
        assertTrue(bg.contains("XHAMSTER_AD_HOST_RE"))

        val guard = projectFile("app/src/main/assets/extensions/luma_helper/floating_ad_guard.js").readText()
        assertTrue(guard.contains("xplayer"))
        assertTrue(guard.contains("age[-_]?gate"))

        val cosmetic = projectFile("app/src/main/assets/extensions/luma_helper/filter_cosmetic.js").readText()
        assertTrue(cosmetic.contains("ts_popunder=1"))
        assertTrue(cosmetic.contains("luma-xh-clean-css"))
    }

    @Test
    fun noEmDashInNewOrModifiedFiles() {
        val files = listOf(
            "app/src/main/java/com/example/core/FullscreenBrightnessHelper.kt",
            "app/src/main/java/com/example/core/WebPageTranslator.kt",
            "app/src/main/java/com/example/core/ReaderModeModels.kt",
            "app/src/main/java/com/example/ui/components/WebTranslatorBar.kt",
            "app/src/main/java/com/example/ui/components/NativeReaderOverlay.kt",
            "app/src/main/java/com/example/watchmovie/data/WatchOfflineDownloadService.kt",
            "app/src/main/assets/extensions/luma_helper/translator_content.js",
            "app/src/main/assets/extensions/luma_helper/reader_content.js"
        )
        files.forEach { path ->
            val text = projectFile(path).readText()
            assertFalse("Em dash found in $path", text.contains('\u2014'))
        }
    }
}
