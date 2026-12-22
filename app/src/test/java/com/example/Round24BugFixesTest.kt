package com.example

import com.example.core.DarkWebsitePolicy
import com.example.core.FullscreenVideoState
import com.example.core.LumaThemeMode
import com.example.core.PopupBlockerPolicy
import com.example.core.ResolvedSiteDarkMode
import com.example.core.SiteDarkMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class Round24BugFixesTest {

    private val root: File by lazy {
        val cwd = File(System.getProperty("user.dir") ?: ".")
        if (File(cwd, "build.gradle.kts").exists() && cwd.name == "app") cwd.parentFile else cwd
    }

    @Test
    fun amoledDarkThemeUsesTrueBlackFirstPaintAndSmartRemapWithoutInvert() {
        val darkThemes = listOf(
            LumaThemeMode.AMOLED_BLACK,
            LumaThemeMode.DEEP_SPACE,
            LumaThemeMode.NEBULA,
            LumaThemeMode.GALAXY,
            LumaThemeMode.PLANET_SURFACE,
            LumaThemeMode.DEEP_SPACE_STATION,
            LumaThemeMode.AURORA_SKY
        )
        darkThemes.forEach { mode ->
            assertEquals(
                "Expected #000000 first paint for $mode",
                "#000000",
                DarkWebsitePolicy.firstPaintBackgroundHex(mode, isPrivateMode = false, isSystemDark = false)
            )
            assertEquals(
                0xFF000000.toInt(),
                DarkWebsitePolicy.firstPaintBackgroundArgb(mode, isPrivateMode = false, isSystemDark = false)
            )
            assertEquals(
                ResolvedSiteDarkMode.SMART_AMOLED,
                DarkWebsitePolicy.resolveEffectiveMode(
                    urlOrHost = "https://www.shohoz.com/bus-tickets",
                    siteMode = SiteDarkMode.AUTO,
                    themeMode = mode,
                    isPrivateMode = false,
                    isSystemDark = false,
                    hasNativeDarkSupport = false
                )
            )
            assertEquals(
                ResolvedSiteDarkMode.NATIVE,
                DarkWebsitePolicy.resolveEffectiveMode(
                    urlOrHost = "https://github.com",
                    siteMode = SiteDarkMode.AUTO,
                    themeMode = mode,
                    isPrivateMode = false,
                    isSystemDark = false,
                    hasNativeDarkSupport = true
                )
            )
        }

        // Private mode also uses true AMOLED black
        assertEquals(
            "#000000",
            DarkWebsitePolicy.firstPaintBackgroundHex(LumaThemeMode.LUNAR_LIGHT, isPrivateMode = true, isSystemDark = false)
        )

        // Light browser theme stays completely untouched
        assertEquals(
            "#F4F6FB",
            DarkWebsitePolicy.firstPaintBackgroundHex(LumaThemeMode.LUNAR_LIGHT, isPrivateMode = false, isSystemDark = true)
        )
        assertEquals(
            ResolvedSiteDarkMode.OFF,
            DarkWebsitePolicy.resolveEffectiveMode(
                urlOrHost = "https://www.shohoz.com/bus-tickets",
                siteMode = SiteDarkMode.AUTO,
                themeMode = LumaThemeMode.LUNAR_LIGHT,
                isPrivateMode = false,
                isSystemDark = true,
                hasNativeDarkSupport = false
            )
        )

        // Per-site OFF disables smart dark for that host & subdomains
        val perSite = DarkWebsitePolicy.withSiteDarkMode(emptyMap(), "https://www.shohoz.com", SiteDarkMode.OFF)
        assertFalse(
            DarkWebsitePolicy.shouldApplySmartDarkToHost(
                urlOrHost = "https://m.shohoz.com/search",
                themeMode = LumaThemeMode.AMOLED_BLACK,
                isPrivateMode = false,
                isSystemDark = true,
                disabledHosts = emptySet(),
                siteDarkModes = perSite,
                hasNativeDarkSupport = false
            )
        )
        assertTrue(
            DarkWebsitePolicy.shouldApplySmartDarkToHost(
                urlOrHost = "https://example.org",
                themeMode = LumaThemeMode.AMOLED_BLACK,
                isPrivateMode = false,
                isSystemDark = true,
                disabledHosts = emptySet(),
                siteDarkModes = perSite,
                hasNativeDarkSupport = false
            )
        )

        // dark_mode.js invariants
        val darkJs = File(root, "app/src/main/assets/extensions/luma_helper/dark_mode.js").readText()
        assertTrue(darkJs.contains("#000000"))
        assertTrue(darkJs.contains("localStorage"))
        assertTrue(darkJs.contains("restoreSmartDarkArtifacts"))
        assertTrue(darkJs.contains("history.pushState"))
        assertTrue(darkJs.contains("MutationObserver"))
        assertFalse(darkJs.contains("invert("))
        assertFalse(darkJs.contains("hue-rotate("))
        assertFalse(darkJs.contains("setInterval"))

        // GeckoView display background uses #000000 for dark themes
        val engineKt = File(root, "app/src/main/java/com/example/engine/GeckoEngineManager.kt").readText()
        assertTrue(engineKt.contains("""val bgHex = if (darkActive) "#000000" else "#FFFFFF""""))
    }

    @Test
    fun urlBarUsesSingleUnionInsetAndRemovesDuplicateNavigationBarsPadding() {
        val mainActivity = File(root, "app/src/main/java/com/example/MainActivity.kt").readText()
        val addressBar = File(root, "app/src/main/java/com/example/ui/components/FloatingAddressBar.kt").readText()
        assertTrue(
            "MainActivity must apply single union(ime, navigationBars) bottom inset",
            mainActivity.contains("WindowInsets.ime.union(WindowInsets.navigationBars).only(WindowInsetsSides.Bottom)")
        )
        assertFalse(
            "FloatingAddressBar must not double-pad navigationBarsPadding() when parent handles union inset",
            addressBar.contains(".navigationBarsPadding()")
        )
        assertTrue(addressBar.contains("WindowInsets.ime.union(WindowInsets.navigationBars).only(WindowInsetsSides.Bottom)"))
        assertTrue(addressBar.contains(".background(toolbarColors.toolbarBg)"))
    }

    @Test
    fun adBlockingRulesBlockModernAdsAndProtectLegitimateSites() {
        val blockedUrls = listOf(
            "https://cdn.popmyads.com/pop.js",
            "https://ads.cpmstar.com/banner.js",
            "https://go.ad-maven.net/script",
            "https://example.com/fake_player/start",
            "https://example.com/download-ad?id=12",
            "https://example.com/interstitial-ad/mobile",
            "https://example.com/popunder.js",
            "https://imasdk.google.com/js/sdkloader/ima3.js",
            "https://ads.exosrv.com/vast.xml",
            "https://v.exoclick.com/preroll"
        )
        blockedUrls.forEach { url ->
            val blocked = PopupBlockerPolicy.isBlockedAdOrPopupDomain(url) ||
                PopupBlockerPolicy.isBlockedVideoAdTagUrl(url)
            assertTrue("Expected blocked ad URL: $url", blocked)
        }

        val allowedUrls = listOf(
            "https://accounts.google.com/o/oauth2/v2/auth",
            "https://login.microsoftonline.com/common/oauth2/authorize",
            "https://challenges.cloudflare.com/turnstile/v0/api.js",
            "https://js.hcaptcha.com/1/api.js",
            "https://www.recaptcha.net/recaptcha/api.js",
            "https://checkout.stripe.com/c/pay/cs_test_123",
            "https://www.paypal.com/checkoutnow",
            "https://payment.bkash.com/tokenized/checkout",
            "https://www.sslcommerz.com/payment",
            "https://releases.example.org/LumaBrowser.apk",
            "https://docs.example.org/manual.pdf",
            "https://cdn.example.org/hls/master.m3u8",
            "https://cdn.example.org/video/seg-12.ts",
            "https://rr1---sn-abc.googlevideo.com/videoplayback?range=0-1048576"
        )
        allowedUrls.forEach { url ->
            assertFalse("Must NOT block legitimate URL as ad domain: $url", PopupBlockerPolicy.isBlockedAdOrPopupDomain(url))
            assertFalse("Must NOT block legitimate URL as video ad: $url", PopupBlockerPolicy.isBlockedVideoAdTagUrl(url))
        }

        val popupJs = File(root, "app/src/main/assets/extensions/luma_helper/popup_guard.js").readText()
        assertTrue(popupJs.contains("neutralizeFakePlayOrDownloadTraps"))
        assertTrue(popupJs.contains("bindInlineDoubleTapSeek"))
        assertTrue(popupJs.contains("showInlineSeekHud"))
        assertTrue(popupJs.contains("hideInlineSeekHud"))
    }

    @Test
    fun videoFormattingSeekingCapabilityAndDoubleTapAccumulationWork() {
        assertEquals("0:00", FullscreenVideoState.formatTimestamp(0.0))
        assertEquals("0:00", FullscreenVideoState.formatTimestamp(-5.0))
        assertEquals("0:00", FullscreenVideoState.formatTimestamp(Double.NaN))
        assertEquals("0:00", FullscreenVideoState.formatTimestamp(Double.POSITIVE_INFINITY))
        assertEquals("2:05", FullscreenVideoState.formatTimestamp(125.0))
        assertEquals("1:01:05", FullscreenVideoState.formatTimestamp(3665.0))

        assertTrue(FullscreenVideoState.isSeekCapable(durationSec = 180.0, isLive = false))
        assertFalse(FullscreenVideoState.isSeekCapable(durationSec = 180.0, isLive = true))
        assertFalse(FullscreenVideoState.isSeekCapable(durationSec = 0.0, isLive = false))
        assertFalse(FullscreenVideoState.isSeekCapable(durationSec = Double.POSITIVE_INFINITY, isLive = false))
        assertFalse(FullscreenVideoState.isSeekCapable(durationSec = 120.0, isLive = false, seekStartSec = 10.0, seekEndSec = 10.2))

        assertEquals(0.0, FullscreenVideoState.clampSeekTarget(-15.0, 0.0, 120.0), 0.001)
        assertEquals(120.0, FullscreenVideoState.clampSeekTarget(250.0, 0.0, 120.0), 0.001)
        assertEquals(15.0, FullscreenVideoState.clampSeekTarget(5.0, 15.0, 90.0), 0.001)
        assertEquals(45.5, FullscreenVideoState.clampSeekTarget(45.5, 0.0, 120.0), 0.001)
        assertEquals(0.0, FullscreenVideoState.clampSeekTarget(Double.NaN, 0.0, 120.0), 0.001)
        assertEquals(0.0, FullscreenVideoState.clampSeekTarget(50.0, 10.0, 10.0), 0.001)

        val tap1 = FullscreenVideoState.accumulateDoubleTapSeek(currentSide = 0, currentBurstSec = 0, tapSide = 1)
        assertEquals(1 to 10, tap1)
        val tap2 = FullscreenVideoState.accumulateDoubleTapSeek(currentSide = tap1.first, currentBurstSec = tap1.second, tapSide = 1)
        assertEquals(1 to 20, tap2)
        val switchSide = FullscreenVideoState.accumulateDoubleTapSeek(currentSide = tap2.first, currentBurstSec = tap2.second, tapSide = -1)
        assertEquals(-1 to 10, switchSide)
    }

    @Test
    fun versionIs1_1_22Code24AndLogoRoundAssetsAndZeroEmDashesPreserved() {
        assertEquals("com.aistudio.lumabrowser.k7m2vx", BuildConfig.APPLICATION_ID)
        assertEquals(27, BuildConfig.VERSION_CODE)
        assertEquals("1.1.25", BuildConfig.VERSION_NAME)

        assertTrue(File(root, "app/src/main/res/drawable-nodpi/ic_luma_logo.png").exists())
        assertTrue(File(root, "app/src/main/res/drawable-nodpi/ic_luma_monochrome_mark.png").exists())
        assertTrue(File(root, "app/src/main/res/font/space_grotesk.ttf").exists())

        val touchedFiles = listOf(
            "app/src/main/java/com/example/core/DarkWebsitePolicy.kt",
            "app/src/main/java/com/example/core/PopupBlockerPolicy.kt",
            "app/src/main/java/com/example/core/FullscreenVideoModel.kt",
            "app/src/main/java/com/example/engine/GeckoEngineManager.kt",
            "app/src/main/java/com/example/ui/components/FloatingAddressBar.kt",
            "app/src/main/java/com/example/ui/components/GeckoSurfaceContainer.kt",
            "app/src/main/java/com/example/ui/components/FullscreenVideoControls.kt",
            "app/src/main/java/com/example/MainActivity.kt",
            "app/src/main/assets/extensions/luma_helper/dark_mode.js",
            "app/src/main/assets/extensions/luma_helper/background.js",
            "app/src/main/assets/extensions/luma_helper/popup_guard.js"
        )
        touchedFiles.forEach { rel ->
            val content = File(root, rel).readText()
            assertFalse("Unexpected em dash found in $rel", content.contains("\u2014"))
        }
    }
}
