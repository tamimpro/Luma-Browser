package com.example

import com.example.core.BackgroundPermissionSnapshot
import com.example.core.BackgroundPlaybackPolicy
import com.example.core.CompiledFilterSnapshot
import com.example.core.FilterRefreshPolicy
import com.example.core.FilterResourceType
import com.example.core.LumaFilterEngine
import com.example.core.PrivateSessionPolicy
import com.example.core.SearchEngine
import com.example.core.SettingsCatalog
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

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Round36FixesTest {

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
    fun job1_filterEngineParsesNetworkExceptionsOptionsCosmeticAndScriptlets() {
        val sampleRules = """
            [Adblock Plus 2.0]
            ! Sample rules for Luma filter engine tests
            ||doubleclick.net^
            ||tracker.example.org^${'$'}third-party,script
            @@||safe.doubleclick.net^
            ||ads.news.test/banner/
            ##.ad-slot
            news.test##.promo-banner
            news.test#@#.ad-slot
            news.test##+js(nobab)
            news.test##+js(noop-adsbygoogle)
            news.test##+js(nowoif)
            news.test##+js(unsafe-unknown-script)
            ##div[onclick="alert(1)"]{bad}
        """.trimIndent()

        val compiled = LumaFilterEngine.compileFromTexts(listOf(sampleRules), compiledAtMs = 123456L)

        // Network block and exception rules.
        assertTrue(compiled.evaluateRequest("https://doubleclick.net/ad.js", "https://news.test/").blocked)
        assertFalse(compiled.evaluateRequest("https://safe.doubleclick.net/ok.js", "https://news.test/").blocked)
        assertTrue(
            compiled.evaluateRequest(
                requestUrl = "https://tracker.example.org/t.js",
                documentUrl = "https://news.test/",
                resourceType = FilterResourceType.SCRIPT
            ).blocked
        )
        // Third-party script rule should NOT block first-party image.
        assertFalse(
            compiled.evaluateRequest(
                requestUrl = "https://tracker.example.org/logo.png",
                documentUrl = "https://example.org/",
                resourceType = FilterResourceType.IMAGE
            ).blocked
        )
        assertTrue(compiled.evaluateRequest("https://ads.news.test/banner/top.png", "https://news.test/").blocked)

        // Cosmetic selectors and exceptions.
        val newsSelectors = compiled.cosmeticSelectorsForHost("https://news.test/article")
        assertTrue(newsSelectors.contains(".promo-banner"))
        assertFalse(newsSelectors.contains(".ad-slot"))
        val otherSelectors = compiled.cosmeticSelectorsForHost("https://other.test/")
        assertTrue(otherSelectors.contains(".ad-slot"))
        assertFalse(otherSelectors.any { it.contains("{") })

        // Allowlisted safe scriptlets only.
        val scriptletMap = compiled.exportScriptletsByHost()
        val newsScriptlets = scriptletMap["news.test"].orEmpty()
        assertTrue(newsScriptlets.contains("nobab"))
        assertTrue(newsScriptlets.contains("noop-adsbygoogle"))
        assertTrue(newsScriptlets.contains("nowoif"))
        assertFalse(newsScriptlets.contains("unsafe-unknown-script"))

        // JSON snapshot round-trip.
        val encoded = compiled.toJsonString()
        val decoded = CompiledFilterSnapshot.fromJsonString(encoded)
        assertNotNull(decoded)
        assertEquals(123456L, decoded!!.compiledAtMs)
        assertEquals(compiled.networkBlockCount, decoded.networkBlockCount)
        assertEquals(compiled.networkExceptionCount, decoded.networkExceptionCount)
        assertEquals(compiled.cosmeticRuleCount, decoded.cosmeticRuleCount)
        assertEquals(compiled.scriptletRuleCount, decoded.scriptletRuleCount)
        assertTrue(decoded.evaluateRequest("https://doubleclick.net/ad.js", "https://news.test/").blocked)
    }

    @Test
    fun job1_filterEngineSafetyGuardsProtectGoogleRecaptchaYoutubeMediaAndDownloads() {
        val aggressiveRules = """
            ||google.com^
            ||accounts.google.com^
            ||gstatic.com^
            ||recaptcha.net^
            ||youtube.com^
            ||googlevideo.com^
            ||cdn.example.net^
            ||pagead2.googlesyndication.com^
        """.trimIndent()
        val snapshot = LumaFilterEngine.compileFromTexts(listOf(aggressiveRules))

        // Protected hosts & paths must never be blocked.
        listOf(
            "https://www.google.com/search?q=luma",
            "https://accounts.google.com/ServiceLogin",
            "https://www.gstatic.com/recaptcha/releases/v1/api.js",
            "https://www.recaptcha.net/recaptcha/api2/anchor",
            "https://www.youtube.com/watch?v=dQw4w9WgXcQ",
            "https://m.youtube.com/shorts/abc123",
            "https://rr2.sn-test.googlevideo.com/videoplayback?id=123",
            "https://cdn.example.net/stream/master.m3u8",
            "https://cdn.example.net/files/LumaBrowser.apk",
            "https://cdn.example.net/docs/manual.pdf"
        ).forEach { url ->
            assertFalse("Safety guard must allow $url", snapshot.evaluateRequest(url, "https://example.org/").blocked)
        }

        // Real ad host / YouTube ad path must still be blocked.
        assertTrue(snapshot.evaluateRequest("https://pagead2.googlesyndication.com/pagead/js/adsbygoogle.js", "https://news.test/").blocked)
        assertTrue(snapshot.evaluateRequest("https://cdn.example.net/tracker.js", "https://news.test/").blocked)
    }

    @Test
    fun job1_refreshPolicyAndStarterAssetsAndNoBraveInUserFacingUi() {
        val now = 1_700_000_000_000L
        assertTrue(FilterRefreshPolicy.isRefreshDue(0L, now))
        assertFalse(FilterRefreshPolicy.isRefreshDue(now - 60_000L, now))
        assertTrue(FilterRefreshPolicy.isRefreshDue(now - FilterRefreshPolicy.DEFAULT_REFRESH_INTERVAL_MS, now))

        assertFalse(FilterRefreshPolicy.isValidFilterListPayload("<!DOCTYPE html><html><body>404</body></html>"))
        assertFalse(FilterRefreshPolicy.isValidFilterListPayload("too short"))
        assertTrue(FilterRefreshPolicy.isValidFilterListPayload("[Adblock Plus 2.0]\n! Title: Test\n||example-ads.test^\n"))

        // Starter assets must exist and compile with real rules.
        val starterTexts = LumaFilterEngine.DEFAULT_SOURCES.map { src ->
            val content = readProjectFile("app/src/main/assets/${src.assetPath}")
            assertTrue("Starter asset empty: ${src.assetPath}", content.isNotBlank())
            content
        }
        val starterCompiled = LumaFilterEngine.compileFromTexts(starterTexts)
        assertTrue(starterCompiled.networkBlockCount > 0)
        assertTrue(starterCompiled.cosmeticRuleCount > 0)

        // UI source names & search engine labels must contain zero "Brave".
        LumaFilterEngine.DEFAULT_SOURCES.forEach { src ->
            assertFalse("Filter displayName leaked Brave: ${src.displayName}", src.displayName.contains("Brave", ignoreCase = true))
            assertFalse("Filter description leaked Brave: ${src.description}", src.description.contains("Brave", ignoreCase = true))
        }
        assertEquals("Brave Search", SearchEngine.BRAVE.displayName)
        assertTrue(PrivateSessionPolicy.ENGINE_OPTIONS.any { it.label == "Brave (Recommended)" })
        assertTrue(PrivateSessionPolicy.ENGINE_OPTIONS.any { it.label == "Startpage (Best in class)" })

        // Adblock UI/settings/notifications/about/errors must never contain Brave branding.
        SettingsCatalog.items.forEach { item ->
            assertFalse("Settings title leaked Brave: ${item.title}", item.title.contains("Brave", ignoreCase = true))
            assertFalse("Settings desc leaked Brave: ${item.description}", item.description.contains("Brave", ignoreCase = true))
        }
        val filterManagerSrc = readProjectFile("app/src/main/java/com/example/data/FilterListManager.kt")
        assertFalse("FilterListManager UI/error strings leaked Brave", filterManagerSrc.contains("Brave", ignoreCase = true))
        val settingsPrivacySrc = readProjectFile("app/src/main/java/com/example/ui/screens/SettingsSubPagesPrivacyMedia.kt")
        assertFalse("Adblock settings UI leaked Brave", settingsPrivacySrc.contains("Brave", ignoreCase = true))
        val notifServiceSrc = readProjectFile("app/src/main/java/com/example/media/MediaPlaybackService.kt")
        assertFalse("Notification service leaked Brave", notifServiceSrc.contains("Brave", ignoreCase = true))

        val manifest = readProjectFile("app/src/main/assets/extensions/luma_helper/manifest.json")
        assertTrue(manifest.contains("filter_cosmetic.js"))
        val bgJs = readProjectFile("app/src/main/assets/extensions/luma_helper/background.js")
        assertTrue(bgJs.contains("filterDomainSet"))
        assertTrue(bgJs.contains("filterExceptionDomainSet"))
        assertTrue(bgJs.contains("apply_cosmetic_rules"))
        val cosJs = readProjectFile("app/src/main/assets/extensions/luma_helper/filter_cosmetic.js")
        val cosCode = cosJs.lines().filterNot { it.trimStart().startsWith("//") }.joinToString("\n")
        assertFalse("No eval allowed in filter_cosmetic.js", cosCode.contains("eval("))
        assertFalse("No Function constructor allowed in filter_cosmetic.js", cosCode.contains("new Function("))
    }

    @Test
    fun job2_backgroundPermissionSnapshotsAndServiceHardening() {
        val allGranted = BackgroundPermissionSnapshot(
            runtimeNotificationGranted = true,
            appNotificationsEnabled = true,
            channelEnabled = true,
            channelLockscreenVisible = true,
            batteryUnrestricted = true
        )
        assertTrue(allGranted.notificationsFullyVisibleOnLockscreen)
        assertNull(BackgroundPlaybackPolicy.buildDetailedPermissionSummary(allGranted))

        val missingBoth = BackgroundPermissionSnapshot(false, false, false, false, false)
        assertTrue(BackgroundPlaybackPolicy.buildDetailedPermissionSummary(missingBoth)!!.contains("Luma"))

        val runtimeDenied = allGranted.copy(runtimeNotificationGranted = false)
        assertTrue(BackgroundPlaybackPolicy.buildDetailedPermissionSummary(runtimeDenied)!!.contains("notifications"))

        val channelBlocked = allGranted.copy(channelEnabled = false)
        assertTrue(BackgroundPlaybackPolicy.buildDetailedPermissionSummary(channelBlocked)!!.contains("channel is blocked"))

        val lockHidden = allGranted.copy(channelLockscreenVisible = false)
        assertFalse(lockHidden.notificationsFullyVisibleOnLockscreen)
        assertTrue(BackgroundPlaybackPolicy.buildDetailedPermissionSummary(lockHidden)!!.contains("hidden on the lockscreen"))

        val batteryRestricted = allGranted.copy(batteryUnrestricted = false)
        assertTrue(BackgroundPlaybackPolicy.buildDetailedPermissionSummary(batteryRestricted)!!.contains("unrestricted battery"))

        // Track transition survival on task removal & screen off.
        assertTrue(
            BackgroundPlaybackPolicy.shouldKeepNotificationOnTaskRemoved(
                backgroundPlayEnabled = true,
                isMediaActive = false,
                isPlaying = false,
                userExplicitlyStopped = false,
                isTransitioningTrack = true
            )
        )
        assertFalse(
            BackgroundPlaybackPolicy.shouldKeepNotificationOnTaskRemoved(
                backgroundPlayEnabled = true,
                isMediaActive = true,
                isPlaying = true,
                userExplicitlyStopped = true,
                isTransitioningTrack = true
            )
        )
        assertTrue(
            BackgroundPlaybackPolicy.shouldRenewWakeLockOnScreenOff(
                backgroundPlayEnabled = true,
                isMediaActive = true,
                isPlaying = true,
                userExplicitlyStopped = false,
                isTransitioningTrack = false
            )
        )

        val mediaService = readProjectFile("app/src/main/java/com/example/media/MediaPlaybackService.kt")
        assertTrue(mediaService.contains("addAction(Intent.ACTION_SCREEN_OFF)"))
        assertTrue(mediaService.contains(".setCategory(Notification.CATEGORY_TRANSPORT)"))
        assertTrue(mediaService.contains("val notification = buildNotification(info, session)"))
        assertTrue(mediaService.contains("if (info.isStandaloneOwner && info.ownerAppId.isNotBlank())"))

        val webAppActivity = readProjectFile("app/src/main/java/com/example/webapp/WebAppActivity.kt")
        assertTrue(webAppActivity.contains("!MediaPlaybackBridge.isTransitioningTrack"))
        assertTrue(webAppActivity.contains("ownerAppId = app.id"))
        assertTrue(webAppActivity.contains("readBackgroundPermissionSnapshot"))
        assertTrue(webAppActivity.contains("launchNotificationSettingsWithFallback"))

        val mainActivity = readProjectFile("app/src/main/java/com/example/MainActivity.kt")
        assertTrue(mainActivity.contains("Keep Luma background playback active"))
        assertTrue(mainActivity.contains("if (granted && !com.example.media.BatteryOptimizationHelper.isIgnoringBatteryOptimizations(context))"))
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
        val settingsPrivacy = readProjectFile("app/src/main/java/com/example/ui/screens/SettingsSubPagesPrivacyMedia.kt")
        assertTrue(settingsPrivacy.contains(""""filter_lists" -> 2"""))
        assertTrue(settingsPrivacy.contains("filter_lists_refresh_button"))
    }
}
