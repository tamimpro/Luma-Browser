package com.example.core

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.engine.GeckoEngineManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class RedirectAndPerformanceTest {

    // =========================================================================
    // BUG 6: 302 REDIRECTS, WRAPPER UNWRAPPING & POPUP RECOVERY
    // =========================================================================

    @Test
    fun `unwraps google url and common redirect wrappers safely while rejecting ad destinations`() {
        val googleWrapped =
            "https://www.google.com/url?sa=t&source=web&rct=j&url=https%3A%2F%2Fdocs.example.org%2Fguide%3Fpage%3D2&ved=abc"
        assertTrue(RedirectResolver.isKnownRedirectWrapperUrl(googleWrapped))
        assertEquals(
            "https://docs.example.org/guide?page=2",
            RedirectResolver.unwrapKnownRedirectUrl(googleWrapped)
        )

        val googleUkWrapped =
            "https://www.google.co.uk/url?q=https%3A%2F%2Fen.wikipedia.org%2Fwiki%2FAndroid"
        assertEquals(
            "https://en.wikipedia.org/wiki/Android",
            RedirectResolver.unwrapKnownRedirectUrl(googleUkWrapped)
        )

        val fbWrapped =
            "https://l.facebook.com/l.php?u=https%3A%2F%2Fnews.example.com%2Fstory"
        assertEquals(
            "https://news.example.com/story",
            RedirectResolver.unwrapKnownRedirectUrl(fbWrapped)
        )

        val ddgWrapped =
            "https://duckduckgo.com/l/?uddg=https%3A%2F%2Fdeveloper.android.com%2Fcompose"
        assertEquals(
            "https://developer.android.com/compose",
            RedirectResolver.unwrapKnownRedirectUrl(ddgWrapped)
        )

        // Nested wrapper unwrapping
        val nested =
            "https://www.google.com/url?url=https%3A%2F%2Fl.facebook.com%2Fl.php%3Fu%3Dhttps%253A%252F%252Ffinal.example.net%252Fitem"
        assertEquals(
            "https://final.example.net/item",
            RedirectResolver.unwrapKnownRedirectUrl(nested)
        )

        // Wrapper leading to a blocked ad/popunder domain must return null
        val adWrapped =
            "https://www.google.com/url?url=https%3A%2F%2Fgo.popads.net%2Fclick%3Fzoneid%3D99"
        assertNull(RedirectResolver.unwrapKnownRedirectUrl(adWrapped))

        // Normal destination URLs are not wrappers
        assertFalse(RedirectResolver.isKnownRedirectWrapperUrl("https://example.org/article"))
        assertNull(RedirectResolver.unwrapKnownRedirectUrl("https://example.org/article"))
    }

    @Test
    fun `redirect stub fallback enforces loop protection and blocks ad domains`() {
        val stubUrl = "https://www.google.com/url?q=https%3A%2F%2Ftarget.example.org"
        assertTrue(
            RedirectResolver.canFollowRedirectStubTarget(
                stubPageUrl = stubUrl,
                targetUrl = "https://target.example.org/article",
                previouslyFollowedTargets = emptySet()
            )
        )

        // Same URL as stub -> rejected
        assertFalse(
            RedirectResolver.canFollowRedirectStubTarget(
                stubPageUrl = stubUrl,
                targetUrl = stubUrl,
                previouslyFollowedTargets = emptySet()
            )
        )

        // Already followed target -> loop protection rejects
        assertFalse(
            RedirectResolver.canFollowRedirectStubTarget(
                stubPageUrl = stubUrl,
                targetUrl = "https://target.example.org/article",
                previouslyFollowedTargets = setOf("https://target.example.org/article")
            )
        )

        // Max 3 hops reached -> rejected
        assertFalse(
            RedirectResolver.canFollowRedirectStubTarget(
                stubPageUrl = stubUrl,
                targetUrl = "https://hop4.example.org",
                previouslyFollowedTargets = setOf(
                    "https://hop1.example.org",
                    "https://hop2.example.org",
                    "https://hop3.example.org"
                )
            )
        )

        // Ad domain target -> rejected
        assertFalse(
            RedirectResolver.canFollowRedirectStubTarget(
                stubPageUrl = stubUrl,
                targetUrl = "https://offer.adsterra.com/promo",
                previouslyFollowedTargets = emptySet()
            )
        )
    }

    @Test
    fun `popup blocker never kills legitimate 302 redirect chains and recovers blocked wrapper popups`() {
        // 302 redirect leaving google.com/url to real destination must NOT be blocked
        assertFalse(
            PopupBlockerPolicy.shouldBlockSameTabAdRedirect(
                currentPageUrl = "https://www.google.com/url?url=https%3A%2F%2Fexample.org%2Fpage",
                targetUrl = "https://example.org/page",
                isDirectNavigation = false,
                isRedirect = true,
                blockPopupsEnabled = true,
                allowedSites = emptySet(),
                lastTap = null,
                nowMs = 10_000L
            )
        )

        // 302 redirect from a real visible link tap to a clean non-ad destination must NOT be blocked
        val searchResultTap = UserTapContext(
            pageUrl = "https://www.google.com/search?q=android",
            href = "https://www.google.com/url?url=https%3A%2F%2Fpublisher.example.org%2Fgo%2F123",
            isVisibleLink = true,
            isOverlayTrap = false,
            isInteractiveButton = false,
            timestampMs = 9_800L
        )
        assertFalse(
            PopupBlockerPolicy.shouldBlockSameTabAdRedirect(
                currentPageUrl = "https://www.google.com/search?q=android",
                targetUrl = "https://final-article.example.net/post",
                isDirectNavigation = false,
                isRedirect = true,
                blockPopupsEnabled = true,
                allowedSites = emptySet(),
                lastTap = searchResultTap,
                nowMs = 10_000L
            )
        )

        // If a popup targeting a google.com/url wrapper was blocked, smart bypass recovers the clean final URL
        val recovered = PopupBlockerPolicy.resolveSmartBypass(
            sourcePageUrl = "https://www.google.com/search?q=kotlin",
            blockedTargetUrl = "https://www.google.com/url?url=https%3A%2F%2Fkotlinlang.org%2Fdocs%2Fhome.html",
            lastTap = null,
            nowMs = 10_000L
        )
        assertEquals(
            SmartBypassAction.NavigateToRememberedLink(
                url = "https://kotlinlang.org/docs/home.html",
                isDownload = false,
                referrerUrl = "https://www.google.com/search?q=kotlin"
            ),
            recovered
        )
    }

    // =========================================================================
    // BUG 7: HIGH REFRESH RATE SELECTION & GECKO RENDER PREFS
    // =========================================================================

    @Test
    fun `selects highest supported display refresh mode matching resolution and respects power or thermal throttle`() {
        val modes = listOf(
            DisplayModeCandidate(modeId = 1, physicalWidth = 1080, physicalHeight = 2400, refreshRateHz = 60f),
            DisplayModeCandidate(modeId = 2, physicalWidth = 1080, physicalHeight = 2400, refreshRateHz = 90f),
            DisplayModeCandidate(modeId = 3, physicalWidth = 1080, physicalHeight = 2400, refreshRateHz = 120f),
            DisplayModeCandidate(modeId = 4, physicalWidth = 1440, physicalHeight = 3200, refreshRateHz = 144f)
        )

        val best1080 = DisplayRefreshRateController.selectPreferredDisplayMode(
            modes = modes,
            currentWidth = 1080,
            currentHeight = 2400,
            isPowerSaveMode = false,
            isThermallyThrottled = false
        )
        assertNotNull(best1080)
        assertEquals(3, best1080?.modeId)
        assertEquals(120f, best1080?.refreshRateHz)

        val best1440 = DisplayRefreshRateController.selectPreferredDisplayMode(
            modes = modes,
            currentWidth = 1440,
            currentHeight = 3200,
            isPowerSaveMode = false,
            isThermallyThrottled = false
        )
        assertEquals(4, best1440?.modeId)
        assertEquals(144f, best1440?.refreshRateHz)

        // Power save mode returns null so system manages power
        assertNull(
            DisplayRefreshRateController.selectPreferredDisplayMode(
                modes = modes,
                currentWidth = 1080,
                currentHeight = 2400,
                isPowerSaveMode = true,
                isThermallyThrottled = false
            )
        )

        // Thermal throttle returns null
        assertNull(
            DisplayRefreshRateController.selectPreferredDisplayMode(
                modes = modes,
                currentWidth = 1080,
                currentHeight = 2400,
                isPowerSaveMode = false,
                isThermallyThrottled = true
            )
        )

        // 60Hz-only display returns null (keep default)
        val sixtyOnly = listOf(
            DisplayModeCandidate(modeId = 1, physicalWidth = 1080, physicalHeight = 2400, refreshRateHz = 60f)
        )
        assertNull(
            DisplayRefreshRateController.selectPreferredDisplayMode(
                modes = sixtyOnly,
                currentWidth = 1080,
                currentHeight = 2400,
                isPowerSaveMode = false,
                isThermallyThrottled = false
            )
        )
    }

    @Test
    fun `gecko runtime config enables vsync high refresh rate and hardware WebRender`() {
        val yaml = GeckoEngineManager.buildRuntimeConfigYaml(
            BrowserSettings()
        )
        assertTrue(yaml.contains("layout.frame_rate: -1"))
        assertTrue(yaml.contains("gfx.webrender.all: true"))
        assertTrue(yaml.contains("layers.acceleration.force-enabled: true"))
    }

    // =========================================================================
    // BUG 9: VIDEO AD TAG BLOCKING, SAFE MEDIA PASSTHROUGH & EXTENSION ASSETS
    // =========================================================================

    @Test
    fun `blocks video ad network tags while never blocking googlevideo, manifests, segments, or real downloads`() {
        // Video ad SDKs & VAST/VMAP/preroll tags MUST be blocked
        assertTrue(PopupBlockerPolicy.isBlockedVideoAdTagUrl("https://imasdk.googleapis.com/js/sdkloader/ima3.js"))
        assertTrue(PopupBlockerPolicy.isBlockedVideoAdTagUrl("https://pubads.g.doubleclick.net/gampad/ads?sz=640x480"))
        assertTrue(PopupBlockerPolicy.isBlockedVideoAdTagUrl("https://ads.example.net/player/vast.xml"))
        assertTrue(PopupBlockerPolicy.isBlockedVideoAdTagUrl("https://ads.example.net/player/vmap.xml"))
        assertTrue(PopupBlockerPolicy.isBlockedVideoAdTagUrl("https://vast.exoclick.com/vast.php?idzone=123"))

        // Real video playback, manifests, segments, and range requests MUST NEVER be blocked
        assertFalse(PopupBlockerPolicy.isBlockedVideoAdTagUrl("https://rr1---sn-4g5ednsd.googlevideo.com/videoplayback?range=0-1048575"))
        assertFalse(PopupBlockerPolicy.isBlockedVideoAdTagUrl("https://www.youtube.com/watch?v=dQw4w9WgXcQ"))
        assertFalse(PopupBlockerPolicy.isBlockedVideoAdTagUrl("https://cdn.example.org/hls/master.m3u8"))
        assertFalse(PopupBlockerPolicy.isBlockedVideoAdTagUrl("https://cdn.example.org/hls/seg_001.ts"))
        assertFalse(PopupBlockerPolicy.isBlockedVideoAdTagUrl("https://cdn.example.org/dash/chunk_04.m4s"))
        assertFalse(PopupBlockerPolicy.isBlockedVideoAdTagUrl("https://cdn.example.org/video/movie.mp4?range=0-65535"))

        // Real downloads on clean hosts recognized; ad domains excluded
        assertTrue(PopupBlockerPolicy.isRealDownloadFileUrl("https://releases.example.org/files/luma-1.0.8.apk"))
        assertTrue(PopupBlockerPolicy.isRealDownloadFileUrl("https://cdn.example.org/archive/report.pdf?download=1"))
        assertFalse(PopupBlockerPolicy.isRealDownloadFileUrl("https://go.popads.net/fake-setup.apk"))
    }

    @Test
    fun `webextension assets include redirect stub detection, scroll pause, video ad skip, and download protection`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val popupGuard = context.assets.open("extensions/luma_helper/popup_guard.js").bufferedReader().use { it.readText() }
        val background = context.assets.open("extensions/luma_helper/background.js").bufferedReader().use { it.readText() }

        assertTrue(popupGuard.contains("detectAndReportRedirectStub"))
        assertTrue(popupGuard.contains("isFastScrolling"))
        assertTrue(popupGuard.contains("trySafeSkipInVideoAd"))
        assertTrue(popupGuard.contains("hidePlayerAdOverlays"))

        assertTrue(background.contains("redirect_stub_detected"))
        assertTrue(background.contains("VIDEO_AD_TAG_RE"))
        assertTrue(background.contains("isRealDownloadFileRequest"))
    }
}
