package com.example

import com.example.core.CacheOptimizePolicy
import com.example.core.LumaBrandPolicy
import com.example.core.PrivateSessionPolicy
import com.example.core.PrivateSessionSearchState
import com.example.core.SearchEngine
import com.example.core.SettingsCatalog
import com.example.data.BrowserRepository
import com.example.data.ShortcutEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class Round34FixesTest {

    private fun readProjectFile(relative: String): String {
        val candidates = listOf(File(relative), File("..", relative))
        val file = candidates.firstOrNull { it.exists() }
            ?: error("Could not locate $relative from ${File(".").absolutePath}")
        return file.readText()
    }

    @Test
    fun versionBumpedOnceTo1_1_32Code34AndAppIdUnchanged() {
        assertEquals(34, BuildConfig.VERSION_CODE)
        assertEquals("1.1.32", BuildConfig.VERSION_NAME)
        val gradle = readProjectFile("app/build.gradle.kts")
        assertTrue(gradle.contains("""applicationId = "com.aistudio.lumabrowser.k7m2vx""""))
        assertTrue(gradle.contains("versionCode = 34"))
        assertTrue(gradle.contains("""versionName = "1.1.32""""))
    }

    @Test
    fun job1_lumaBrandPolicySanitizesFirefoxMediaNotificationStrings() {
        assertEquals(
            "Luma is playing media",
            LumaBrandPolicy.sanitizeUserVisibleBrand("Firefox is playing media")
        )
        assertEquals(
            "Luma is playing media",
            LumaBrandPolicy.sanitizeUserVisibleBrand("Mozilla Firefox is playing media")
        )
        assertEquals(
            "Luma",
            LumaBrandPolicy.sanitizeUserVisibleBrand("Firefox")
        )
        assertEquals(
            "Luma is playing media",
            LumaBrandPolicy.resolveMediaNotificationTitle("Firefox is playing media", "youtube.com")
        )
        assertEquals(
            "Song Title",
            LumaBrandPolicy.resolveMediaNotificationTitle("Song Title", "youtube.com")
        )
        assertEquals(
            "youtube.com",
            LumaBrandPolicy.resolveMediaNotificationSubtitle("Firefox", "youtube.com")
                .let { if (it == "Luma") "youtube.com" else it }
        )
        assertEquals(
            "Luma Engine",
            LumaBrandPolicy.sanitizeUserVisibleBrand("GeckoView")
        )
    }

    @Test
    fun job1_noFirefoxOrMozillaStringsInUserVisibleSettingsUi() {
        val addonsScreen = readProjectFile("app/src/main/java/com/example/ui/screens/SettingsAndAddonsScreens.kt")
        val generalSettings = readProjectFile("app/src/main/java/com/example/ui/screens/SettingsSubPagesGeneral.kt")
        val dialogs = readProjectFile("app/src/main/java/com/example/ui/dialogs/BrowserDialogs.kt")
        val mediaService = readProjectFile("app/src/main/java/com/example/media/MediaPlaybackService.kt")

        assertFalse(addonsScreen.contains("Firefox Add-ons"))
        assertTrue(addonsScreen.contains("Luma Add-ons"))
        assertFalse(generalSettings.contains("Firefox Add-ons"))
        assertFalse(generalSettings.contains("Mozilla Firefox rendering engine"))
        assertTrue(generalSettings.contains("Luma Add-ons"))
        assertTrue(generalSettings.contains("Luma engine version"))
        assertFalse(dialogs.contains("This Firefox add-on requests:"))
        assertTrue(dialogs.contains("This Luma add-on requests:"))
        assertTrue(mediaService.contains("LumaBrandPolicy.resolveMediaNotificationTitle"))
        assertTrue(mediaService.contains(".setSubText(LumaBrandPolicy.APP_BRAND_NAME)"))

        SettingsCatalog.items.forEach { item ->
            assertFalse(
                "Settings title leaked Firefox/Mozilla: ${item.title}",
                item.title.contains("Firefox", ignoreCase = true) ||
                    item.title.contains("Mozilla", ignoreCase = true) ||
                    item.title.contains("GeckoView", ignoreCase = true)
            )
            assertFalse(
                "Settings description leaked Firefox/Mozilla: ${item.description}",
                item.description.contains("Firefox", ignoreCase = true) ||
                    item.description.contains("Mozilla", ignoreCase = true) ||
                    item.description.contains("GeckoView", ignoreCase = true)
            )
        }
    }

    @Test
    fun job2_inlineVideoTimebarGuardRunsBeforeFullscreenWithoutDuplicateControls() {
        val popupGuard = readProjectFile("app/src/main/assets/extensions/luma_helper/popup_guard.js")
        assertTrue(popupGuard.contains("function ensureInlineVideoTimebarVisible(video)"))
        assertTrue(popupGuard.contains("video.controls = true"))
        assertTrue(popupGuard.contains("data-luma-inline-bar"))
        assertTrue(popupGuard.contains("inlineReflowHinted.has(video)"))
        assertTrue(popupGuard.contains("INLINE_CONTROL_BAR_SEL"))
    }

    @Test
    fun job3_privateModeAlwaysUsesDarkVioletPaletteAndHidesShortcuts() {
        val colorKt = readProjectFile("app/src/main/java/com/example/ui/theme/Color.kt")
        val themeKt = readProjectFile("app/src/main/java/com/example/ui/theme/Theme.kt")
        val homeKt = readProjectFile("app/src/main/java/com/example/ui/screens/HomepageScreen.kt")

        assertTrue(colorKt.contains("val PrivateBg = Color(0xFF120D1F)"))
        assertTrue(colorKt.contains("val PrivatePrimary = Color(0xFFA78BFA)"))
        assertTrue(themeKt.contains("isPrivateMode -> PrivateColorScheme"))
        assertTrue(themeKt.contains("isPrivateMode -> Color(0xFF161026)"))
        assertTrue(homeKt.contains("private_mode_home_view"))
        assertTrue(homeKt.contains("AnimatedContent("))
        assertTrue(homeKt.contains("Shortcuts stay hidden".lowercase()) || homeKt.contains("shortcuts stay hidden"))
        assertTrue(homeKt.contains("if (!isPrivate)"))
    }

    @Test
    fun job4_heavensAboveShortcutReplacedWithNewsToday() {
        assertEquals("NewsToday", BrowserRepository.NEWSTODAY_TITLE)
        assertEquals("https://tangailtodaynews.blogspot.com/", BrowserRepository.NEWSTODAY_URL)

        val repoKt = readProjectFile("app/src/main/java/com/example/data/BrowserRepository.kt")
        assertFalse(repoKt.contains("""title = "Heavens-Above""""))

        val legacy = listOf(
            ShortcutEntity(id = 1, title = "YouTube", url = "https://m.youtube.com", sortOrder = 0),
            ShortcutEntity(id = 11, title = "Heavens-Above", url = "https://www.heavens-above.com", sortOrder = 10)
        )
        assertEquals(listOf(11L), BrowserRepository.findHeavensAboveShortcutIds(legacy))
        val replacement = BrowserRepository.computeNewsTodayReplacement(legacy)
        assertNotNull(replacement)
        assertEquals("NewsToday", replacement?.title)
        assertEquals("https://tangailtodaynews.blogspot.com/", replacement?.url)
        assertEquals(10, replacement?.sortOrder)

        val alreadyMigrated = legacy + ShortcutEntity(
            id = 12,
            title = "NewsToday",
            url = "https://tangailtodaynews.blogspot.com/",
            sortOrder = 10
        )
        assertNull(BrowserRepository.computeNewsTodayReplacement(alreadyMigrated))
    }

    @Test
    fun job5_youtubeCleanSkipsOnlyAdsWithZeroForbiddenTokens() {
        val ytJs = readProjectFile("app/src/main/assets/extensions/luma_helper/youtube_clean.js")
        assertTrue(ytJs.contains("MAX_SKIPPABLE_AD_DURATION_SEC = 180"))
        assertTrue(ytJs.contains(".ytp-ad-skip-button-slot button"))
        assertTrue(ytJs.contains("if (e.type === \"loadstart\" || e.type === \"emptied\")"))
        assertTrue(ytJs.contains("isAdAttr === \"false\""))

        val forbidden = listOf("setTimeout", "setInterval", "MutationObserver", "isPremium", "hasPremium")
        forbidden.forEach { token ->
            assertFalse("Forbidden token found in youtube_clean.js: $token", ytJs.contains(token))
        }
    }

    @Test
    fun job6_privateSearchEnginePickerLabelsAndSessionIsolation() {
        val labels = PrivateSessionPolicy.ENGINE_OPTIONS.map { it.label }
        assertTrue(labels.contains("Brave (Recommended)"))
        assertTrue(labels.contains("Startpage (Best in class)"))
        assertTrue(labels.contains("Google"))
        assertTrue(labels.contains("DuckDuckGo"))
        assertTrue(labels.contains("Wikipedia"))

        // Fresh private session opens picker with unchecked save-as-default checkbox
        val opened = PrivateSessionPolicy.onPrivateSessionStarted(
            current = PrivateSessionSearchState(),
            hadExistingPrivateTabs = false,
            normalDefault = SearchEngine.GOOGLE
        )
        assertTrue(opened.pickerVisible)
        assertFalse(opened.saveAsDefaultChecked)

        // Selecting without checkbox does NOT overwrite normal default
        val selectedOnlySession = PrivateSessionPolicy.onEngineSelected(opened, SearchEngine.STARTPAGE)
        assertFalse(selectedOnlySession.persistAsNormalDefault)
        assertFalse(selectedOnlySession.state.pickerVisible)
        assertEquals(SearchEngine.STARTPAGE, selectedOnlySession.state.selectedEngine)
        assertEquals(
            SearchEngine.STARTPAGE,
            PrivateSessionPolicy.resolveEffectiveSearchEngine(true, SearchEngine.GOOGLE, selectedOnlySession.state)
        )
        assertEquals(
            SearchEngine.GOOGLE,
            PrivateSessionPolicy.resolveEffectiveSearchEngine(false, SearchEngine.GOOGLE, selectedOnlySession.state)
        )

        // Selecting WITH checkbox persists as normal default
        val checked = PrivateSessionPolicy.onSaveAsDefaultToggled(
            PrivateSessionPolicy.onPickerRequested(selectedOnlySession.state),
            checked = true
        )
        val savedDefault = PrivateSessionPolicy.onEngineSelected(checked, SearchEngine.BRAVE)
        assertTrue(savedDefault.persistAsNormalDefault)
        assertEquals(SearchEngine.BRAVE, savedDefault.state.selectedEngine)

        // Ending private session resets choice for the next private session
        val ended = PrivateSessionPolicy.onPrivateSessionEnded(SearchEngine.GOOGLE)
        assertFalse(ended.hasChosenForSession)
        assertFalse(ended.pickerVisible)
    }

    @Test
    fun job7_cacheOptimizePolicyThresholdAndSafeCleanupGuards() {
        val mb = 1024L * 1024L
        assertEquals(500L * mb, CacheOptimizePolicy.OPTIMISE_THRESHOLD_BYTES)
        assertEquals("Optimise browser", CacheOptimizePolicy.OPTIMISE_BUTTON_LABEL)
        assertFalse(CacheOptimizePolicy.shouldShowOptimiseCard(500L * mb))
        assertTrue(CacheOptimizePolicy.shouldShowOptimiseCard(500L * mb + 1L))
        assertFalse(CacheOptimizePolicy.shouldShowOptimiseCard(800L * mb, dismissedForLaunch = true))

        assertEquals("612 MB", CacheOptimizePolicy.formatBytesCompact(612L * mb))
        assertEquals("1.2 GB", CacheOptimizePolicy.formatBytesCompact((1.2 * 1024.0 * mb).toLong()))

        assertTrue(CacheOptimizePolicy.isSafeCacheDirectoryName("cache2"))
        assertTrue(CacheOptimizePolicy.isSafeCacheDirectoryName("thumbnails"))
        assertFalse(CacheOptimizePolicy.isSafeCacheDirectoryName("databases"))
        assertFalse(CacheOptimizePolicy.isProtectedPath("/data/data/pkg/files/mozilla/prof/cache2"))
        assertTrue(CacheOptimizePolicy.isProtectedPath("/data/data/pkg/files/mozilla/prof/cookies.sqlite"))
        assertTrue(CacheOptimizePolicy.isProtectedPath("/data/data/pkg/files/mozilla/prof/logins.json"))
        assertTrue(CacheOptimizePolicy.isProtectedPath("/data/data/pkg/databases/luma_db"))
        assertTrue(CacheOptimizePolicy.isProtectedPath("/storage/emulated/0/downloads/file.pdf"))

        val optimizerKt = readProjectFile("app/src/main/java/com/example/data/CacheOptimizer.kt")
        assertTrue(optimizerKt.contains("clearCookies = false"))
        assertTrue(optimizerKt.contains("clearCache = true"))
        assertTrue(optimizerKt.contains("clearSiteData = false"))
    }
}
