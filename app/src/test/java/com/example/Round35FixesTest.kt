package com.example

import com.example.core.AddressBarFocusPolicy
import com.example.core.AddressBarState
import com.example.core.GoogleDomainPolicy
import com.example.core.PrivateSessionPolicy
import com.example.core.PrivateSessionSearchState
import com.example.core.SearchEngine
import com.example.engine.GeckoEngineManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class Round35FixesTest {

    private fun readProjectFile(relative: String): String {
        val candidates = listOf(File(relative), File("..", relative))
        val file = candidates.firstOrNull { it.exists() }
            ?: error("Could not locate $relative from ${File(".").absolutePath}")
        return file.readText()
    }

    @Test
    fun versionBumpedOnceTo1_1_34Code36AndAppIdUnchanged() {
        assertEquals(37, BuildConfig.VERSION_CODE)
        assertEquals("1.1.35", BuildConfig.VERSION_NAME)
        val gradle = readProjectFile("app/build.gradle.kts")
        assertTrue(gradle.contains("""applicationId = "com.aistudio.lumabrowser.k7m2vx""""))
        assertTrue(gradle.contains("versionCode = 37"))
        assertTrue(gradle.contains("""versionName = "1.1.35""""))
    }

    @Test
    fun job1_privateSearchPickerRemovesDefaultCheckboxAndRequiresChoiceEverySession() {
        val labels = PrivateSessionPolicy.ENGINE_OPTIONS.map { it.label }
        assertTrue(labels.contains("Brave (Recommended)"))
        assertTrue(labels.contains("Startpage (Best in class)"))
        assertTrue(labels.contains("DuckDuckGo"))
        assertTrue(labels.contains("Google"))
        assertTrue(labels.contains("Wikipedia"))

        val policySrc = readProjectFile("app/src/main/java/com/example/core/PrivateSessionPolicy.kt")
        val dialogSrc = readProjectFile("app/src/main/java/com/example/ui/dialogs/PrivateSearchEngineDialog.kt")
        val vmSrc = readProjectFile("app/src/main/java/com/example/ui/BrowserViewModel.kt")

        assertFalse(policySrc.contains("saveAsDefaultChecked"))
        assertFalse(policySrc.contains("Also save as my normal default"))
        assertFalse(policySrc.contains("persistAsNormalDefault"))
        assertFalse(dialogSrc.contains("Checkbox"))
        assertFalse(dialogSrc.contains("Also save as my normal default"))
        assertFalse(dialogSrc.contains("Use current"))
        assertFalse(vmSrc.contains("togglePrivateSearchSaveAsDefault"))
        assertTrue(dialogSrc.contains("dismissOnBackPress = canDismiss"))
        assertTrue(dialogSrc.contains("dismissOnClickOutside = canDismiss"))

        // Starting a fresh private session always requires choosing regardless of normal default.
        val started = PrivateSessionPolicy.onPrivateSessionStarted(
            current = PrivateSessionSearchState(),
            hadExistingPrivateTabs = false,
            normalDefault = SearchEngine.GOOGLE
        )
        assertTrue(started.pickerVisible)
        assertFalse(started.hasChosenForSession)

        // Dismissing before choosing keeps the picker open.
        val afterBlockedDismiss = PrivateSessionPolicy.onPickerDismissed(started)
        assertTrue(afterBlockedDismiss.pickerVisible)
        assertFalse(afterBlockedDismiss.hasChosenForSession)

        // Selecting an engine closes picker, marks chosen, and bumps transition nonce.
        val chosen = PrivateSessionPolicy.onEngineSelected(started, SearchEngine.STARTPAGE)
        assertFalse(chosen.pickerVisible)
        assertTrue(chosen.hasChosenForSession)
        assertEquals(SearchEngine.STARTPAGE, chosen.selectedEngine)
        assertEquals(started.selectionRevealNonce + 1, chosen.selectionRevealNonce)

        // Re-opening after choice allows dismissal.
        val reopened = PrivateSessionPolicy.onPickerRequested(chosen)
        assertTrue(reopened.pickerVisible)
        val dismissedAfterChoice = PrivateSessionPolicy.onPickerDismissed(reopened)
        assertFalse(dismissedAfterChoice.pickerVisible)
        assertEquals(SearchEngine.STARTPAGE, dismissedAfterChoice.selectedEngine)

        // Ending private session clears choice so next session asks again.
        val ended = PrivateSessionPolicy.onPrivateSessionEnded(SearchEngine.GOOGLE)
        assertFalse(ended.hasChosenForSession)
        assertFalse(ended.pickerVisible)
        val restarted = PrivateSessionPolicy.onPrivateSessionStarted(
            current = ended,
            hadExistingPrivateTabs = false,
            normalDefault = SearchEngine.STARTPAGE
        )
        assertTrue(restarted.pickerVisible)
        assertFalse(restarted.hasChosenForSession)
    }

    @Test
    fun job2_privateHomepageShowsHonestProtectionInfoAndSelectionTransitionAnimation() {
        val homeSrc = readProjectFile("app/src/main/java/com/example/ui/screens/HomepageScreen.kt")
        assertTrue(homeSrc.contains("private_mode_home_view"))
        assertTrue(homeSrc.contains("private_protections_info_group"))
        assertTrue(homeSrc.contains("private_honest_limits_card"))
        assertTrue(homeSrc.contains("Cleared when all private tabs close"))
        assertTrue(homeSrc.contains("Not saved on this device"))
        assertTrue(homeSrc.contains("Good to know"))
        assertTrue(homeSrc.contains("do not hide your IP address"))
        assertTrue(homeSrc.contains("Files you download stay on your device"))
        assertTrue(homeSrc.contains("privateSelectionNonce"))
        assertTrue(homeSrc.contains("slideInVertically"))
        assertTrue(homeSrc.contains("scaleIn("))
        assertTrue(homeSrc.contains("rememberReducedMotion"))
        // Keep lightweight transitions only (no infinite loop animations added in private card).
        assertFalse(homeSrc.contains("rememberInfiniteTransition"))
    }

    @Test
    fun job3_googleCaptchaConsistencyHelpersAndSafeAllowlist() {
        // Preserve strict narrowFirstPartyAllowlist contract.
        assertEquals(
            setOf("www.google.com", "accounts.google.com", "www.gstatic.com"),
            GoogleDomainPolicy.narrowFirstPartyAllowlist
        )

        // New query-param allowlist covers reCAPTCHA & Google static assets, never YouTube/ads.
        listOf(
            "https://www.google.com/search?q=test",
            "https://accounts.google.com/signin",
            "https://www.gstatic.com/recaptcha/releases/test.js",
            "https://ssl.gstatic.com/accounts/ui/logo.png",
            "https://fonts.gstatic.com/s/roboto/v30/font.woff2",
            "https://www.recaptcha.net/recaptcha/api.js",
            "https://recaptcha.net/recaptcha/api2/anchor"
        ).forEach { url ->
            assertTrue("Expected query-param allowlist host: $url", GoogleDomainPolicy.isGoogleOrCaptchaQueryAllowlistedHost(url))
        }

        listOf(
            "https://www.youtube.com/watch?v=abc",
            "https://m.youtube.com/",
            "https://rr1.sn-test.googlevideo.com/videoplayback",
            "https://doubleclick.net",
            "https://googlesyndication.com",
            "https://googleadservices.com",
            "https://adservice.google.com"
        ).forEach { url ->
            assertFalse("Must never allowlist YouTube or ad host: $url", GoogleDomainPolicy.isGoogleOrCaptchaQueryAllowlistedHost(url))
        }

        // Coherent UA fallback uses real Android release and GeckoView version.
        val ua = GeckoEngineManager.buildCoherentMobileUserAgentFallback("15", "138.0.2")
        assertEquals("Mozilla/5.0 (Android 15; Mobile; rv:138.0) Gecko/138.0 Firefox/138.0", ua)
        val uaBlank = GeckoEngineManager.buildCoherentMobileUserAgentFallback("", "")
        assertTrue(uaBlank.startsWith("Mozilla/5.0 (Android 14; Mobile; rv:"))

        // Accept-Languages header stays clean and deduplicated.
        assertEquals(
            "en-US,en,bn-BD,bn",
            GeckoEngineManager.buildAcceptLanguagesHeader(arrayOf("en-US", "en", " ", "und", "en", "bn-BD", "bn"))
        )

        val geckoSrc = readProjectFile("app/src/main/java/com/example/engine/GeckoEngineManager.kt")
        assertFalse(geckoSrc.contains("rv:162.0"))
        assertTrue(geckoSrc.contains("intl.accept_languages"))
        assertTrue(geckoSrc.contains("network.dns.echconfig.fallback_to_origin_when_all_failed: true"))
        assertTrue(geckoSrc.contains(""""network.dns.echconfig.fallback_to_origin_when_all_failed", true"""))
        assertTrue(geckoSrc.contains("GoogleDomainPolicy.queryParamAllowlistArray"))

        val bgJs = readProjectFile("app/src/main/assets/extensions/luma_helper/background.js")
        assertTrue(bgJs.contains(""""ssl.gstatic.com""""))
        assertTrue(bgJs.contains(""""fonts.gstatic.com""""))
        assertTrue(bgJs.contains(""""recaptcha.net""""))
        assertTrue(bgJs.contains(""""www.recaptcha.net""""))
    }

    @Test
    fun job4_newBlankTabNeverAutoOpensKeyboardOrAutofocusesUrlBar() {
        val fromBrowsing = AddressBarFocusPolicy.onNavigationCommitted(
            AddressBarState(),
            "https://example.org/article"
        )
        val blankNewTab = AddressBarFocusPolicy.onExplicitNewBlankTab(fromBrowsing)
        assertFalse(blankNewTab.isEditing)
        assertFalse(blankNewTab.requestFocusAndKeyboard)
        assertFalse(blankNewTab.selectAllPending)
        assertEquals("", blankNewTab.displayUrl)
        assertEquals("", blankNewTab.editingText)

        // Keyboard opens only after the user explicitly taps the address bar.
        val tapped = AddressBarFocusPolicy.onTapAddressBar(blankNewTab, activeTabUrl = "")
        assertTrue(tapped.isEditing)
        assertTrue(tapped.requestFocusAndKeyboard)
    }

    @Test
    fun hygieneAndNonRegressionInvariantsHold() {
        val ytJs = readProjectFile("app/src/main/assets/extensions/luma_helper/youtube_clean.js")
        listOf("setTimeout", "setInterval", "MutationObserver", "isPremium", "hasPremium").forEach { token ->
            assertFalse("Forbidden token in youtube_clean.js: $token", ytJs.contains(token))
        }
        val mainActivity = readProjectFile("app/src/main/java/com/example/MainActivity.kt")
        val webAppActivity = readProjectFile("app/src/main/java/com/example/webapp/WebAppActivity.kt")
        assertEquals(1, Regex("""requestedOrientation\s*=""").findAll(mainActivity).count())
        assertEquals(1, Regex("""requestedOrientation\s*=""").findAll(webAppActivity).count())
    }
}
