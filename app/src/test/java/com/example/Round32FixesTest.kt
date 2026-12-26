package com.example

import com.example.core.AodAnimationSpeed
import com.example.core.AodVisualPolicy
import com.example.core.AodVisualStyle
import com.example.core.AudioFocusActionType
import com.example.core.AudioFocusSignal
import com.example.core.AudioSessionStateMachine
import com.example.core.BackgroundPlaybackPolicy
import com.example.core.GoogleDomainPolicy
import com.example.core.ManufacturerFamily
import com.example.core.PopupBlockerPolicy
import com.example.core.ScopeNavigationDecision
import com.example.core.WebAppDisplayMode
import com.example.core.WebAppPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class Round32FixesTest {

    private val root: File by lazy {
        generateSequence(File(".").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "app/build.gradle.kts").exists() }
            ?: error("Could not locate project root")
    }

    private fun readProjectFile(rel: String): String = File(root, rel).readText()

    @Test
    fun versionIs1_1_30Code32WithUnchangedAppId() {
        assertEquals("com.aistudio.lumabrowser.k7m2vx", BuildConfig.APPLICATION_ID)
        assertEquals(40, BuildConfig.VERSION_CODE)
        assertEquals("1.1.38", BuildConfig.VERSION_NAME)

        val gradle = readProjectFile("app/build.gradle.kts")
        assertTrue(gradle.contains("""applicationId = "com.aistudio.lumabrowser.k7m2vx""""))
        assertTrue(gradle.contains("versionCode = 40"))
        assertTrue(gradle.contains("""versionName = "1.1.38""""))
    }

    // -------------------------------------------------------------------------
    // JOB 1: YouTube and Shorts ad blocking without timers or allowlisting ads
    // -------------------------------------------------------------------------

    @Test
    fun job1_youtubeAdBlockingActiveOnNetworkAndShortsWithoutTimers() {
        val bgJs = readProjectFile("app/src/main/assets/extensions/luma_helper/background.js")
        // Must NOT disable ad blocking wholesale for YouTube pages.
        assertFalse(bgJs.contains("if (isYoutubeHost(pageHost)) return true;"))
        assertTrue(bgJs.contains("YOUTUBE_AD_HOST_RE"))
        assertTrue(bgJs.contains("YOUTUBE_AD_PATH_RE"))
        assertTrue(bgJs.contains("/youtubei/v1/player/ad_break"))
        assertTrue(bgJs.contains("/api/stats/ads"))
        assertTrue(bgJs.contains("/ptracking"))
        assertTrue(bgJs.contains("ads.youtube.com"))
        assertTrue(bgJs.contains("ad.youtube.com"))

        // GoogleDomainPolicy must never classify YouTube ad subdomains as normal YouTube.
        assertTrue(GoogleDomainPolicy.isYoutubeAdHost("https://ads.youtube.com/pagead/viewthroughconversion"))
        assertTrue(GoogleDomainPolicy.isYoutubeAdHost("https://ad.youtube.com/get_midroll_info"))
        assertFalse(GoogleDomainPolicy.isYoutubeHost("https://ads.youtube.com/"))
        assertFalse(GoogleDomainPolicy.isYoutubeHost("https://ad.youtube.com/"))
        assertTrue(GoogleDomainPolicy.isYoutubeHost("https://www.youtube.com/watch?v=abc"))
        assertTrue(GoogleDomainPolicy.isYoutubeHost("https://m.youtube.com/shorts/xyz"))
        assertTrue(GoogleDomainPolicy.isYoutubeHost("https://music.youtube.com/"))

        // PopupBlockerPolicy must block YouTube ad endpoints while allowing normal video playback.
        assertTrue(PopupBlockerPolicy.isBlockedVideoAdTagUrl("https://ads.youtube.com/pagead/adview"))
        assertTrue(PopupBlockerPolicy.isBlockedVideoAdTagUrl("https://ad.youtube.com/initplayback"))
        assertTrue(PopupBlockerPolicy.isBlockedVideoAdTagUrl("https://www.youtube.com/api/stats/ads?adformat=1"))
        assertTrue(PopupBlockerPolicy.isBlockedVideoAdTagUrl("https://www.youtube.com/youtubei/v1/player/ad_break"))
        assertTrue(PopupBlockerPolicy.isBlockedVideoAdTagUrl("https://www.youtube.com/ptracking?oid=1"))
        assertFalse(PopupBlockerPolicy.isBlockedVideoAdTagUrl("https://rr1---sn-abc.googlevideo.com/videoplayback?itag=22"))
        assertFalse(PopupBlockerPolicy.isBlockedVideoAdTagUrl("https://www.youtube.com/watch?v=dQw4w9WgXcQ"))

        // youtube_clean.js hides Shorts/feed/banner/overlay/companion ads and skips provable ads event-driven.
        val ytJs = readProjectFile("app/src/main/assets/extensions/luma_helper/youtube_clean.js")
        assertTrue(ytJs.contains("ytd-reel-video-renderer[is-ad]"))
        assertTrue(ytJs.contains("ytm-reel-video-renderer[is-ad]"))
        assertTrue(ytJs.contains("ytm-ad-slot-renderer"))
        assertTrue(ytJs.contains("ytd-in-feed-ad-layout-renderer"))
        assertTrue(ytJs.contains("ytd-companion-slot-renderer"))
        assertTrue(ytJs.contains("ytd-display-ad-renderer"))
        assertTrue(ytJs.contains("ytd-banner-promo-renderer"))
        assertTrue(ytJs.contains("isProvableAdPlaying"))
        assertTrue(ytJs.contains("handlePotentialAdVideo"))
        assertTrue(ytJs.contains("restoreAdSavedState"))
        assertTrue(ytJs.contains(".ytp-ad-skip-button"))
        // Must NEVER use forbidden timer, observer, or entitlement tokens.
        assertFalse(ytJs.contains("setTimeout"))
        assertFalse(ytJs.contains("setInterval"))
        assertFalse(ytJs.contains("MutationObserver"))
        assertFalse(ytJs.contains("isPremium"))
        assertFalse(ytJs.contains("hasPremium"))
    }

    // -------------------------------------------------------------------------
    // JOB 2: YouTube Music standalone shortcut, Premium branding, background play & VFX
    // -------------------------------------------------------------------------

    @Test
    fun job2_youtubeMusicHasDedicatedStandalonePresetBrandingAndMediaWiring() {
        val app = WebAppPolicy.buildFromPage(
            pageUrl = "https://music.youtube.com/",
            pageTitle = "YouTube Music",
            customName = "",
            manifest = null
        )
        assertEquals(WebAppPolicy.YOUTUBE_MUSIC_APP_ID, app.id)
        assertEquals("https://music.youtube.com/", app.startUrl)
        assertEquals("https://music.youtube.com/", app.scope)
        assertEquals(WebAppDisplayMode.STANDALONE, app.displayMode)
        assertEquals("#030303", app.themeColorHex)
        assertEquals("#030303", app.backgroundColorHex)
        assertTrue(app.isYouTubeOptimized)
        assertEquals(
            ScopeNavigationDecision.STAY_IN_APP_MODE,
            WebAppPolicy.evaluateNavigation(app, "https://music.youtube.com/watch?v=abc")
        )
        assertEquals(
            ScopeNavigationDecision.ALLOW_AUTH_IN_APP_RETURN,
            WebAppPolicy.evaluateNavigation(app, "https://accounts.google.com/signin")
        )
        assertEquals(
            ScopeNavigationDecision.OPEN_IN_BROWSER_TAB,
            WebAppPolicy.evaluateNavigation(app, "https://example.org/")
        )

        // Regular YouTube shortcut remains intact.
        val yt = WebAppPolicy.buildFromPage("https://m.youtube.com/", "YouTube", "", null)
        assertEquals(WebAppPolicy.YOUTUBE_APP_ID, yt.id)
        assertEquals("https://m.youtube.com/", yt.startUrl)

        // manifest.json injects youtube_clean.js on music.youtube.com and excludes popup/floating ad guards.
        val manifest = readProjectFile("app/src/main/assets/extensions/luma_helper/manifest.json")
        assertTrue(manifest.contains("*://music.youtube.com/*"))
        val ytCleanOccurrences = manifest.split("*://music.youtube.com/*").size - 1
        assertEquals(4, ytCleanOccurrences)

        // Cosmetic Premium branding for YouTube Music header.
        val ytJs = readProjectFile("app/src/main/assets/extensions/luma_helper/youtube_clean.js")
        assertTrue(ytJs.contains("ytmusic-nav-bar"))
        assertTrue(ytJs.contains("ytmusic-mobile-topbar-renderer"))
        assertTrue(ytJs.contains("ytmusic-upsell-dialog-renderer"))

        // WebAppActivity wires MediaSession.Delegate and AOD screen-off VFX for standalone YouTube Music.
        val webAppAct = readProjectFile("app/src/main/java/com/example/webapp/WebAppActivity.kt")
        assertTrue(webAppAct.contains("createStandaloneMediaDelegate"))
        assertTrue(webAppAct.contains("MediaPlaybackBridge.startOrUpdateService"))
        assertTrue(webAppAct.contains("ACTION_SCREEN_OFF"))
        assertTrue(webAppAct.contains("AodVisualActivity.launchIfAllowed"))
    }

    // -------------------------------------------------------------------------
    // JOB 3: AOD and lock-screen VFX use only fast and medium animations
    // -------------------------------------------------------------------------

    @Test
    fun job3_aodAndLockScreenVfxAllowOnlyFastAndMediumSpeeds() {
        val speeds = AodAnimationSpeed.entries
        assertEquals(setOf(AodAnimationSpeed.MEDIUM, AodAnimationSpeed.FAST), speeds.toSet())
        assertTrue(speeds.all { it.phaseStepMultiplier >= 1.2f })
        assertEquals(50L, AodVisualPolicy.FRAME_INTERVAL_MS)
        assertEquals(50L, AodVisualPolicy.resolveFrameIntervalMs(isPowerSaveActive = false))
        assertEquals(66L, AodVisualPolicy.resolveFrameIntervalMs(isPowerSaveActive = true))

        AodVisualStyle.entries.forEach { style ->
            val speed = AodVisualPolicy.speedForStyle(style)
            assertTrue(speed == AodAnimationSpeed.MEDIUM || speed == AodAnimationSpeed.FAST)
        }

        val aodAct = readProjectFile("app/src/main/java/com/example/media/AodVisualActivity.kt")
        assertTrue(aodAct.contains("AodVisualPolicy.resolveFrameIntervalMs"))
        assertTrue(aodAct.contains("AodVisualPolicy.speedForStyle(style)"))
        assertFalse(aodAct.contains("delay(85L)"))
        assertFalse(aodAct.contains("phase * 0.18f"))
        assertFalse(aodAct.contains("phase * 0.22f"))
        assertFalse(aodAct.contains("phase * 0.35f"))
        assertFalse(aodAct.contains("phase * 0.55f"))
        assertTrue(aodAct.contains("lock_screen_vfx_play_pause"))
        assertTrue(aodAct.contains("lock_screen_vfx_next"))
    }

    // -------------------------------------------------------------------------
    // JOB 4: All 28 requested ad and measurement domains/rules are blocked
    // -------------------------------------------------------------------------

    @Test
    fun job4_blocksAllRequestedAdAndMeasurementDomainsAcrossEngineLayers() {
        val requestedUrls = listOf(
            "https://googleadservices.com/pagead/conversion/123",
            "https://doubleclick.net/gampad/ads",
            "https://doubleclick.com/ad",
            "https://googlesyndication.com/pagead/js/adsbygoogle.js",
            "https://googleadservices.com/aclk",
            "https://googletagservices.com/tag/js/gpt.js",
            "https://googleads.com/ad",
            "https://googleadapis.com/ads",
            "https://2mdn.net/s0/creative.js",
            "https://adservice.google.com/adsid/integrator.js",
            "https://ads.youtube.com/pagead/adview",
            "https://ad.youtube.com/ad",
            "https://adform.net/adx",
            "https://innovid.com/vast",
            "https://sizmek.com/tag.js",
            "https://extremereach.com/vast",
            "https://flashtalking.com/ft.js",
            "https://c3metrics.com/pixel",
            "https://exactag.com/track",
            "https://weborama.com/ad",
            "https://nielsen.com/beacon",
            "https://comscore.com/score",
            "https://kantar.com/measure",
            "https://dynata.com/survey",
            "https://doubleverify.com/dv.js",
            "https://integralads.com/ias.js",
            "https://moatads.com/moat.js",
            "https://adsafeprotected.com/ias"
        )

        requestedUrls.forEach { url ->
            assertTrue("PopupBlockerPolicy must block $url", PopupBlockerPolicy.isBlockedAdOrPopupDomain(url))
            assertTrue("GoogleDomainPolicy must flag $url", GoogleDomainPolicy.isKnownAdOrTrackerHost(url))
        }

        // Verify narrow Google allowlist and normal playback/downloads remain safe.
        assertEquals(
            setOf("www.google.com", "accounts.google.com", "www.gstatic.com"),
            GoogleDomainPolicy.narrowFirstPartyAllowlist
        )
        assertFalse(PopupBlockerPolicy.isBlockedAdOrPopupDomain("https://www.google.com/search?q=luma"))
        assertFalse(PopupBlockerPolicy.isBlockedAdOrPopupDomain("https://accounts.google.com/signin"))
        assertFalse(PopupBlockerPolicy.isBlockedAdOrPopupDomain("https://www.gstatic.com/images/logo.png"))
        assertFalse(PopupBlockerPolicy.isBlockedAdOrPopupDomain("https://www.youtube.com/watch?v=abc"))
        assertFalse(PopupBlockerPolicy.isBlockedAdOrPopupDomain("https://music.youtube.com/"))
        assertFalse(PopupBlockerPolicy.isBlockedAdOrPopupDomain("https://example.org/downloads/app.apk"))

        // Verify all 28 domain tokens exist in background.js, popup_guard.js, and floating_ad_guard.js.
        val requiredTokens = listOf(
            "googleadservices.com/pagead", "doubleclick.net", "doubleclick.com",
            "googlesyndication.com", "googleadservices.com", "googletagservices.com",
            "googleads.com", "googleadapis.com", "2mdn.net", "adservice.google.com",
            "ads.youtube.com", "ad.youtube.com", "adform.net", "innovid.com",
            "sizmek.com", "extremereach.com", "flashtalking.com", "c3metrics.com",
            "exactag.com", "weborama.com", "nielsen.com", "comscore.com",
            "kantar.com", "dynata.com", "doubleverify.com", "integralads.com",
            "moatads.com", "adsafeprotected.com"
        )
        val jsFiles = listOf(
            "app/src/main/assets/extensions/luma_helper/background.js",
            "app/src/main/assets/extensions/luma_helper/popup_guard.js",
            "app/src/main/assets/extensions/luma_helper/floating_ad_guard.js"
        )
        jsFiles.forEach { rel ->
            val content = readProjectFile(rel)
            requiredTokens.forEach { token ->
                assertTrue("$rel missing token $token", content.contains(token))
            }
        }
    }

    // -------------------------------------------------------------------------
    // ITEM A (merged 1.1.30): Preserve real YouTube Shorts while blocking ads
    // -------------------------------------------------------------------------

    @Test
    fun itemA_shortsPreservedWhileOnlyAdElementsAndEndpointsAreBlocked() {
        val bgJs = readProjectFile("app/src/main/assets/extensions/luma_helper/background.js")
        assertTrue(bgJs.contains("YOUTUBE_SHORTS_CONTENT_PATH_RE"))
        assertTrue(bgJs.contains("youtubei\\/v1\\/reel\\/"))
        assertTrue(bgJs.contains("youtubei\\/v1\\/comment\\/"))
        assertTrue(bgJs.contains("!YOUTUBE_AD_PATH_RE.test(details.url)"))

        val ytJs = readProjectFile("app/src/main/assets/extensions/luma_helper/youtube_clean.js")
        assertTrue(ytJs.contains("function isShortsPage()"))
        assertTrue(ytJs.contains("ytd-reel-video-renderer[is-ad]:not([is-ad='false'])"))
        assertTrue(ytJs.contains("ytm-reel-video-renderer[is-ad]:not([is-ad='false'])"))
        assertTrue(ytJs.contains("ytm-reel-player-overlay-renderer[is-ad]:not([is-ad='false'])"))
        assertTrue(ytJs.contains("ytm-ad-badge-view-model:not([hidden]):not([aria-hidden='true'])"))
        assertTrue(ytJs.contains("ad-badge-view-model:not([hidden]):not([aria-hidden='true'])"))
        assertTrue(ytJs.contains("if (isAdAttr === \"false\") return false;"))
        assertTrue(ytJs.contains("if (isElementVisible(badges[i])) return true;"))
        assertTrue(ytJs.contains("if (isShortsPage() || isMusicYoutubeHost()) return null;"))
        assertTrue(ytJs.contains("resetCrossfade("))
        // Must NEVER hide real Shorts containers/shelves/comments wholesale.
        assertFalse(ytJs.contains("ytd-reel-shelf-renderer"))
        assertFalse(ytJs.contains("ytm-reel-shelf-renderer"))
        assertFalse(ytJs.contains("ytm-shorts-lockup-view-model"))
        // Still zero timers/observers/entitlement tokens.
        assertFalse(ytJs.contains("setTimeout"))
        assertFalse(ytJs.contains("setInterval"))
        assertFalse(ytJs.contains("MutationObserver"))
        assertFalse(ytJs.contains("isPremium"))
        assertFalse(ytJs.contains("hasPremium"))
    }

    // -------------------------------------------------------------------------
    // ITEM B (merged 1.1.30): Persistent background play, recovery, consent & OEM
    // -------------------------------------------------------------------------

    @Test
    fun itemB_backgroundPlaybackStaysAliveUntilUserStopsOrDisables() {
        // Service lifetime & START_STICKY policy
        assertTrue(
            BackgroundPlaybackPolicy.shouldKeepServiceAlive(
                backgroundPlayEnabled = true,
                isMediaActive = true,
                isTransitioningTrack = false,
                userExplicitlyStopped = false
            )
        )
        assertTrue(
            BackgroundPlaybackPolicy.resolveStartStickyMode(
                backgroundPlayEnabled = true,
                isMediaActive = true,
                isTransitioningTrack = false,
                userExplicitlyStopped = false
            )
        )
        assertFalse(
            BackgroundPlaybackPolicy.shouldKeepServiceAlive(
                backgroundPlayEnabled = true,
                isMediaActive = true,
                isTransitioningTrack = false,
                userExplicitlyStopped = true
            )
        )
        assertFalse(
            BackgroundPlaybackPolicy.shouldKeepServiceAlive(
                backgroundPlayEnabled = false,
                isMediaActive = true,
                isTransitioningTrack = false,
                userExplicitlyStopped = false
            )
        )
        assertTrue(
            BackgroundPlaybackPolicy.shouldKeepNotificationOnTaskRemoved(
                backgroundPlayEnabled = true,
                isMediaActive = true,
                isPlaying = true,
                userExplicitlyStopped = false
            )
        )
        assertFalse(
            BackgroundPlaybackPolicy.shouldKeepNotificationOnTaskRemoved(
                backgroundPlayEnabled = true,
                isMediaActive = true,
                isPlaying = true,
                userExplicitlyStopped = true
            )
        )
        assertTrue(
            BackgroundPlaybackPolicy.shouldAcquireWakeLock(
                backgroundPlayEnabled = true,
                isMediaActive = true,
                isPlaying = true,
                userExplicitlyStopped = false
            )
        )
        assertFalse(
            BackgroundPlaybackPolicy.shouldAcquireWakeLock(
                backgroundPlayEnabled = true,
                isMediaActive = true,
                isPlaying = false,
                userExplicitlyStopped = false
            )
        )

        // Network recovery resumes only when playback was interrupted and user did not pause/stop
        assertTrue(
            BackgroundPlaybackPolicy.shouldResumeAfterNetworkRestore(
                backgroundPlayEnabled = true,
                isMediaActive = true,
                lostDuringPlayback = true,
                userExplicitlyPaused = false,
                userExplicitlyStopped = false
            )
        )
        assertFalse(
            BackgroundPlaybackPolicy.shouldResumeAfterNetworkRestore(
                backgroundPlayEnabled = true,
                isMediaActive = true,
                lostDuringPlayback = true,
                userExplicitlyPaused = true,
                userExplicitlyStopped = false
            )
        )
        assertFalse(
            BackgroundPlaybackPolicy.shouldResumeAfterNetworkRestore(
                backgroundPlayEnabled = false,
                isMediaActive = true,
                lostDuringPlayback = true,
                userExplicitlyPaused = false,
                userExplicitlyStopped = false
            )
        )

        // Delayed audio focus gain resumes playback automatically
        val sm = AudioSessionStateMachine()
        sm.onFocusDelayed(shouldResumeWhenGranted = true)
        assertFalse(sm.hasFocus)
        assertTrue(sm.resumeOnGain)
        val afterGain = sm.onFocusChange(AudioFocusSignal.GAIN, isCurrentlyPlaying = false)
        assertEquals(AudioFocusActionType.RESUME, afterGain.action)

        // Battery exemption consent gating & OEM guidance detection
        assertTrue(
            BackgroundPlaybackPolicy.shouldOfferBatteryExemption(
                backgroundPlayEnabled = true,
                isIgnoringOptimizations = false,
                userDismissedOrDeclined = false
            )
        )
        assertFalse(
            BackgroundPlaybackPolicy.shouldOfferBatteryExemption(
                backgroundPlayEnabled = true,
                isIgnoringOptimizations = true,
                userDismissedOrDeclined = false
            )
        )
        assertEquals(ManufacturerFamily.SAMSUNG, BackgroundPlaybackPolicy.detectManufacturer("Samsung", "samsung"))
        assertEquals(ManufacturerFamily.XIAOMI, BackgroundPlaybackPolicy.detectManufacturer("Xiaomi", "Redmi"))
        assertEquals(ManufacturerFamily.OPPO, BackgroundPlaybackPolicy.detectManufacturer("OPPO", "OPPO"))
        assertEquals(ManufacturerFamily.REALME, BackgroundPlaybackPolicy.detectManufacturer("realme", "realme"))
        assertEquals(ManufacturerFamily.VIVO, BackgroundPlaybackPolicy.detectManufacturer("vivo", "iQOO"))
        assertEquals(ManufacturerFamily.ONEPLUS, BackgroundPlaybackPolicy.detectManufacturer("OnePlus", "OnePlus"))
        assertEquals(ManufacturerFamily.HUAWEI, BackgroundPlaybackPolicy.detectManufacturer("HUAWEI", "HONOR"))
        assertEquals(ManufacturerFamily.GOOGLE, BackgroundPlaybackPolicy.detectManufacturer("Google", "google"))
        assertTrue(BackgroundPlaybackPolicy.buildManufacturerGuidance("Samsung").steps.isNotEmpty())
        assertTrue(BackgroundPlaybackPolicy.buildManufacturerGuidance("Xiaomi").steps.isNotEmpty())

        // Manifest, service, standalone app, and settings consent dialog wiring checks
        val manifest = readProjectFile("app/src/main/AndroidManifest.xml")
        assertTrue(manifest.contains("android.permission.REQUEST_IGNORE_BATTERY_OPTIMIZATIONS"))
        assertTrue(manifest.contains("""android:stopWithTask="false""""))

        val service = readProjectFile("app/src/main/java/com/example/media/MediaPlaybackService.kt")
        assertTrue(service.contains("PARTIAL_WAKE_LOCK"))
        assertTrue(service.contains("START_STICKY"))
        assertTrue(service.contains("override fun onTaskRemoved"))
        assertTrue(service.contains("ConnectivityManager.NetworkCallback"))
        assertTrue(service.contains("AUDIOFOCUS_REQUEST_DELAYED"))
        assertTrue(service.contains("stopPlaybackAndService"))
        assertTrue(service.contains("if (!isForeground)"))

        val webAppAct = readProjectFile("app/src/main/java/com/example/webapp/WebAppActivity.kt")
        assertTrue(webAppAct.contains("MediaPlaybackBridge.onDuckCommand"))
        assertTrue(webAppAct.contains("MediaPlaybackBridge.onUnduckCommand"))
        assertTrue(webAppAct.contains("MediaPlaybackBridge.onRecoverAudioCommand"))

        val settingsUi = readProjectFile("app/src/main/java/com/example/ui/screens/SettingsSubPagesPrivacyMedia.kt")
        assertTrue(settingsUi.contains("battery_exemption_button"))
        assertTrue(settingsUi.contains("battery_consent_confirm_button"))
        assertTrue(settingsUi.contains("manufacturer_battery_guide_button"))
        assertTrue(settingsUi.contains("oem_battery_open_settings_button"))
        assertTrue(settingsUi.contains("BatteryOptimizationHelper.launchBatteryExemptionWithFallback"))
    }

    @Test
    fun zeroEmDashesInModifiedRound32Files() {
        val touched = listOf(
            "app/build.gradle.kts",
            "app/src/main/AndroidManifest.xml",
            "app/src/main/java/com/example/core/PrivacyConfig.kt",
            "app/src/main/java/com/example/core/AodVisualPolicy.kt",
            "app/src/main/java/com/example/core/WebAppPolicy.kt",
            "app/src/main/java/com/example/core/PopupBlockerPolicy.kt",
            "app/src/main/java/com/example/core/BackgroundPlaybackPolicy.kt",
            "app/src/main/java/com/example/core/AudioSessionPolicy.kt",
            "app/src/main/java/com/example/media/AodVisualActivity.kt",
            "app/src/main/java/com/example/media/MediaPlaybackService.kt",
            "app/src/main/java/com/example/media/BatteryOptimizationHelper.kt",
            "app/src/main/java/com/example/webapp/WebAppActivity.kt",
            "app/src/main/java/com/example/ui/screens/SettingsSubPagesPrivacyMedia.kt",
            "app/src/main/assets/extensions/luma_helper/manifest.json",
            "app/src/main/assets/extensions/luma_helper/background.js",
            "app/src/main/assets/extensions/luma_helper/youtube_clean.js",
            "app/src/main/assets/extensions/luma_helper/popup_guard.js",
            "app/src/main/assets/extensions/luma_helper/floating_ad_guard.js",
            "app/src/test/java/com/example/Round32FixesTest.kt"
        )
        touched.forEach { rel ->
            assertFalse("Em dash found in $rel", readProjectFile(rel).contains("\u2014"))
        }
    }
}
