package com.example

import com.example.core.AmbientVfxMode
import com.example.core.AodVisualPolicy
import com.example.core.DarkWebsitePolicy
import com.example.core.LumaThemeMode
import com.example.core.PrivacyLevel
import com.example.core.ResolvedSiteDarkMode
import com.example.core.SiteDarkMode
import com.example.core.SiteDarkStatusReport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class Round25BugFixesTest {

    private val root: File by lazy {
        val cwd = File(System.getProperty("user.dir") ?: ".")
        if (File(cwd, "build.gradle.kts").exists() && cwd.name == "app") cwd.parentFile else cwd
    }

    @Test
    fun problem1ChromeStyleFaviconOnlyGroupStripHasNoWideLabelsOrCloseX() {
        val bar = File(root, "app/src/main/java/com/example/ui/components/FloatingAddressBar.kt").readText()
        assertFalse("Far-left colored dot was removed", bar.contains("group_strip_dot"))
        assertTrue(bar.contains("unified_bottom_chrome_bar"))
        assertTrue(bar.contains("group_chrome_row"))
        assertTrue(bar.contains("group_strip_favicon_"))
        assertTrue(bar.contains("group_strip_add_button"))
        assertTrue(bar.contains("group_strip_expand_button"))
        assertTrue(bar.contains("group_strip_close_active_badge"))
        assertTrue(bar.contains("contentDescription"))
        // Must not render the old wide group name + count pill or square chips
        val stripStart = bar.indexOf("private fun TabGroupChromeRow(")
        assertTrue("TabGroupChromeRow must exist", stripStart >= 0)
        val menuStart = bar.indexOf("DropdownMenu(", stripStart)
        val chipSection = if (menuStart > stripStart) bar.substring(stripStart, menuStart) else bar.substring(stripStart)
        assertFalse(chipSection.contains("group_strip_chip"))
        assertTrue(chipSection.contains("CircleShape"))
    }

    @Test
    fun problem2UrlBarAnchoredFlushToBottomWithoutShadowGap() {
        val bar = File(root, "app/src/main/java/com/example/ui/components/FloatingAddressBar.kt").readText()
        val main = File(root, "app/src/main/java/com/example/MainActivity.kt").readText()
        assertTrue(bar.contains("shadowElevation = 0.dp"))
        assertFalse(bar.contains(".navigationBarsPadding()"))
        assertTrue(bar.contains("WindowInsets.ime.union(WindowInsets.navigationBars).only(WindowInsetsSides.Bottom)"))
        assertTrue(bar.contains(".background(toolbarColors.toolbarBg)"))
        assertTrue(main.contains("WindowInsets.ime.union(WindowInsets.navigationBars).only(WindowInsetsSides.Bottom)"))
    }

    @Test
    fun problem3FailureModeAAndBFourSiteModesSafetyFallbackAndJsInvariants() {
        // 4 clear per-site modes
        assertEquals(
            setOf(SiteDarkMode.AUTO, SiteDarkMode.NATIVE, SiteDarkMode.AMOLED, SiteDarkMode.OFF),
            SiteDarkMode.entries.toSet()
        )
        assertEquals("Auto", SiteDarkMode.AUTO.label)
        assertEquals("Native dark", SiteDarkMode.NATIVE.label)
        assertEquals("AMOLED remap", SiteDarkMode.AMOLED.label)
        assertEquals("Original", SiteDarkMode.OFF.label)

        // Parsing & legacy migration
        assertEquals(SiteDarkMode.AMOLED, SiteDarkMode.fromId("amoled"))
        assertEquals(SiteDarkMode.AMOLED, SiteDarkMode.fromId("smart"))
        assertEquals(SiteDarkMode.OFF, SiteDarkMode.fromId("original"))
        assertEquals(SiteDarkMode.OFF, SiteDarkMode.fromId("off"))
        assertEquals(SiteDarkMode.AUTO, SiteDarkMode.fromId("forced"))

        // Encode/decode round trip preserves amoled, native, off
        val map = mapOf(
            "site-a.example" to SiteDarkMode.NATIVE,
            "site-b.example" to SiteDarkMode.AMOLED,
            "site-c.example" to SiteDarkMode.OFF
        )
        val decoded = DarkWebsitePolicy.decodeSiteDarkModes(DarkWebsitePolicy.encodeSiteDarkModes(map))
        assertEquals(SiteDarkMode.NATIVE, decoded["site-a.example"])
        assertEquals(SiteDarkMode.AMOLED, decoded["site-b.example"])
        assertEquals(SiteDarkMode.OFF, decoded["site-c.example"])

        // Failure Mode A: native dark under Nebula and every dark theme
        val darkThemes = listOf(
            LumaThemeMode.NEBULA,
            LumaThemeMode.DEEP_SPACE,
            LumaThemeMode.GALAXY,
            LumaThemeMode.PLANET_SURFACE,
            LumaThemeMode.DEEP_SPACE_STATION,
            LumaThemeMode.AURORA_SKY,
            LumaThemeMode.AMOLED_BLACK
        )
        darkThemes.forEach { theme ->
            assertEquals(
                ResolvedSiteDarkMode.NATIVE,
                DarkWebsitePolicy.resolveEffectiveMode(
                    urlOrHost = "https://github.com",
                    siteMode = SiteDarkMode.AUTO,
                    themeMode = theme,
                    isPrivateMode = false,
                    isSystemDark = true,
                    hasNativeDarkSupport = true
                )
            )
            assertEquals(
                ResolvedSiteDarkMode.SMART_AMOLED,
                DarkWebsitePolicy.resolveEffectiveMode(
                    urlOrHost = "https://complex.example",
                    siteMode = SiteDarkMode.AUTO,
                    themeMode = theme,
                    isPrivateMode = false,
                    isSystemDark = true,
                    hasNativeDarkSupport = false
                )
            )
        }

        // Strict RFP honesty check
        assertTrue(DarkWebsitePolicy.isRfpLimitingPrefersColorScheme(PrivacyLevel.STRICT))
        assertFalse(DarkWebsitePolicy.isRfpLimitingPrefersColorScheme(PrivacyLevel.BALANCED))
        assertTrue(
            DarkWebsitePolicy.settingsModeDescription(LumaThemeMode.NEBULA, true, PrivacyLevel.STRICT)
                .contains("Strict privacy limits prefers-color-scheme")
        )

        // Failure Mode B: learned Original safety fallback wins in AUTO, explicit AMOLED overrides it
        assertEquals(
            ResolvedSiteDarkMode.ORIGINAL_FALLBACK,
            DarkWebsitePolicy.resolveEffectiveMode(
                urlOrHost = "https://tricky-site.example",
                siteMode = SiteDarkMode.AUTO,
                themeMode = LumaThemeMode.NEBULA,
                isPrivateMode = false,
                isSystemDark = true,
                hasNativeDarkSupport = false,
                learnedOriginalFallback = true
            )
        )
        assertEquals(
            ResolvedSiteDarkMode.SMART_AMOLED,
            DarkWebsitePolicy.resolveEffectiveMode(
                urlOrHost = "https://tricky-site.example",
                siteMode = SiteDarkMode.AMOLED,
                themeMode = LumaThemeMode.NEBULA,
                isPrivateMode = false,
                isSystemDark = true,
                hasNativeDarkSupport = false,
                learnedOriginalFallback = true
            )
        )

        // Observable status labels with live telemetry
        val fallbackReport = SiteDarkStatusReport(
            host = "tricky-site.example",
            effectiveMode = "original_fallback",
            hasNativeDark = false,
            matchMediaDark = true,
            fallbackReason = "low_contrast",
            contrastPassRate = 0.62
        )
        assertEquals(
            "Original (safety fallback)",
            DarkWebsitePolicy.effectiveStatusLabel(
                urlOrHost = "https://tricky-site.example",
                siteMode = SiteDarkMode.AUTO,
                themeMode = LumaThemeMode.NEBULA,
                statusReport = fallbackReport
            )
        )
        assertEquals(
            "Off (light theme)",
            DarkWebsitePolicy.effectiveStatusLabel(
                urlOrHost = "https://example.com",
                siteMode = SiteDarkMode.AUTO,
                themeMode = LumaThemeMode.LUNAR_LIGHT
            )
        )
        assertEquals(
            "Off for this site",
            DarkWebsitePolicy.effectiveStatusLabel(
                urlOrHost = "https://example.com",
                siteMode = SiteDarkMode.OFF,
                themeMode = LumaThemeMode.NEBULA
            )
        )

        // dark_mode.js invariants for Failure Modes A & B
        val darkJs = File(root, "app/src/main/assets/extensions/luma_helper/dark_mode.js").readText()
        assertTrue(darkJs.contains("measureOriginalPageLuminance"))
        assertTrue(darkJs.contains("hasVisualMediaBackdrop"))
        assertTrue(darkJs.contains("getEffectiveBgRgb"))
        assertTrue(darkJs.contains("evaluateRemapReadability"))
        assertTrue(darkJs.contains("contrastRatio"))
        assertTrue(darkJs.contains("isIconFontElement"))
        assertTrue(darkJs.contains("shadowRoot"))
        assertTrue(darkJs.contains("dark_mode_status"))
        assertTrue(darkJs.contains("original_fallback"))
        assertTrue(darkJs.contains("inIncognitoContext"))
        assertTrue(darkJs.contains("setRootColorSchemeDark"))
        assertTrue(darkJs.contains("restoreRootColorScheme"))
        assertFalse(darkJs.contains("invert("))
        assertFalse(darkJs.contains("hue-rotate("))
        assertFalse(darkJs.contains("setInterval"))
        val darkJsCodeOnly = darkJs.lineSequence()
            .filterNot { it.trimStart().startsWith("//") }
            .joinToString("\n")
        assertFalse(darkJsCodeOnly.contains("location.reload("))

        // background.js invariants
        val bgJs = File(root, "app/src/main/assets/extensions/luma_helper/background.js").readText()
        assertTrue(bgJs.contains("bootScriptSeq"))
        assertTrue(bgJs.contains("dark_mode_status"))
        assertTrue(bgJs.contains("tabs.onActivated"))
        assertTrue(bgJs.contains("sender.tab.incognito"))
    }

    @Test
    fun problem4LockScreenYoutubeVfxPolicyAndManifestInvariants() {
        assertTrue(
            AodVisualPolicy.shouldShowLockScreenVfx(
                settingEnabled = true,
                backgroundPlayEnabled = true,
                isPlaying = true,
                isMediaActive = true,
                isDeviceLocked = true,
                isPowerSaveActive = false
            )
        )
        assertFalse(
            AodVisualPolicy.shouldShowLockScreenVfx(
                settingEnabled = false,
                backgroundPlayEnabled = true,
                isPlaying = true,
                isMediaActive = true,
                isDeviceLocked = true,
                isPowerSaveActive = false
            )
        )
        assertFalse(
            AodVisualPolicy.shouldShowLockScreenVfx(
                settingEnabled = true,
                backgroundPlayEnabled = true,
                isPlaying = true,
                isMediaActive = true,
                isDeviceLocked = true,
                isPowerSaveActive = true
            )
        )
        assertFalse(
            AodVisualPolicy.shouldShowLockScreenVfx(
                settingEnabled = true,
                backgroundPlayEnabled = true,
                isPlaying = false,
                isMediaActive = true,
                isDeviceLocked = true,
                isPowerSaveActive = false
            )
        )

        val lockedSummary = AodVisualPolicy.lockScreenSupportSummary(fullScreenIntentAllowed = false, powerSaveActive = false)
        assertTrue(lockedSummary.contains("media notification", ignoreCase = true))
        val aodSummary = AodVisualPolicy.platformSupportSummary(aodAvailable = true, powerSaveActive = false)
        assertTrue(aodSummary.contains("Always-On Display", ignoreCase = true))

        assertEquals(setOf(AmbientVfxMode.AOD, AmbientVfxMode.LOCK_SCREEN), AmbientVfxMode.entries.toSet())

        val manifest = File(root, "app/src/main/AndroidManifest.xml").readText()
        assertTrue(manifest.contains("android.permission.USE_FULL_SCREEN_INTENT"))

        val aodAct = File(root, "app/src/main/java/com/example/media/AodVisualActivity.kt").readText()
        assertFalse(aodAct.contains("FLAG_TURN_SCREEN_ON"))
        assertFalse(aodAct.contains("requestDismissKeyguard"))
        assertTrue(aodAct.contains("lock_screen_vfx_play_pause"))
        assertTrue(aodAct.contains("lock_screen_vfx_next"))
        assertTrue(aodAct.contains("FLAG_KEEP_SCREEN_ON"))
        assertTrue(aodAct.contains("clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)"))

        val service = File(root, "app/src/main/java/com/example/media/MediaPlaybackService.kt").readText()
        assertTrue(service.contains("ACTION_NEXT"))
        assertTrue(service.contains("VISIBILITY_PUBLIC"))
        assertTrue(service.contains("ACTION_SCREEN_ON"))
    }

    @Test
    fun versionIs1_1_23Code25AndZeroEmDashesInTouchedFiles() {
        assertEquals("com.aistudio.lumabrowser.k7m2vx", BuildConfig.APPLICATION_ID)
        assertEquals(34, BuildConfig.VERSION_CODE)
        assertEquals("1.1.32", BuildConfig.VERSION_NAME)

        val touchedFiles = listOf(
            "app/src/main/java/com/example/core/DarkWebsitePolicy.kt",
            "app/src/main/java/com/example/core/AodVisualPolicy.kt",
            "app/src/main/java/com/example/core/PrivacyConfig.kt",
            "app/src/main/java/com/example/core/SettingsOrganization.kt",
            "app/src/main/java/com/example/data/SettingsStore.kt",
            "app/src/main/java/com/example/engine/GeckoEngineManager.kt",
            "app/src/main/java/com/example/media/AodVisualActivity.kt",
            "app/src/main/java/com/example/media/MediaPlaybackService.kt",
            "app/src/main/java/com/example/ui/components/FloatingAddressBar.kt",
            "app/src/main/java/com/example/ui/dialogs/BrowserDialogs.kt",
            "app/src/main/java/com/example/ui/screens/SettingsSubPagesGeneral.kt",
            "app/src/main/java/com/example/ui/screens/SettingsSubPagesPrivacyMedia.kt",
            "app/src/main/java/com/example/ui/screens/SettingsAndAddonsScreens.kt",
            "app/src/main/java/com/example/ui/BrowserViewModel.kt",
            "app/src/main/java/com/example/MainActivity.kt",
            "app/src/main/assets/extensions/luma_helper/dark_mode.js",
            "app/src/main/assets/extensions/luma_helper/background.js",
            "app/src/test/java/com/example/Round25BugFixesTest.kt"
        )
        touchedFiles.forEach { rel ->
            val f = File(root, rel)
            assertTrue("Missing file $rel", f.exists())
            assertFalse("Unexpected em dash in $rel", f.readText().contains("\u2014"))
        }
    }
}
