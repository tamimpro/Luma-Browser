package com.example

import com.example.core.FloatingAdPolicy
import com.example.core.FloatingAdVerdict
import com.example.core.FloatingElementSnapshot
import com.example.core.PopupBlockerPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class FloatingAdBlockingTest {

    // ---- Network-level floating/anchor/vignette/social-bar/in-page-push blocking ----

    @Test
    fun networkPolicyBlocksFloatingAnchorVignetteAndSocialBarSdks() {
        val blockedUrls = listOf(
            "https://pagead2.googlesyndication.com/pagead/js/adsbygoogle.js",
            "https://securepubads.g.doubleclick.net/tag/js/gpt.js",
            "https://c.amazon-adsystem.com/aax2/apstag.js",
            "https://scripts.mediavine.com/tags/example.js",
            "https://ads.adthrive.com/sites/12345/ads.min.js",
            "https://s.vdo.ai/core/vdo.js",
            "https://cdn.in-page-push.com/inpage.js",
            "https://cdn.monetag.com/zone/ipp.js",
            "https://pl23456789.highrevenuegate.com/invoke.js",
            "https://news-site.example/assets/social-bar/widget.js",
            "https://news-site.example/static/anchor-ad/init.js",
            "https://news-site.example/ads/floating-ad/loader.js",
            "https://news-site.example/ads/vignette-ad/show.js",
            "https://news-site.example/js/corner-ad.js"
        )
        blockedUrls.forEach { url ->
            assertTrue("Expected network block for $url", PopupBlockerPolicy.isBlockedAdOrPopupDomain(url))
        }
    }

    @Test
    fun networkPolicyNeverBlocksLegalCookieConsentPlatforms() {
        val cmpUrls = listOf(
            "https://fundingchoicesmessages.google.com/i/pub-12345?ers=1",
            "https://cdn.cookielaw.org/scripttemplates/otSDKStub.js",
            "https://optanon.blob.core.windows.net/",
            "https://consent.cookiebot.com/uc.js",
            "https://sdk.privacy-center.org/loader.js",
            "https://app.usercentrics.eu/browser-ui/latest/loader.js",
            "https://cmp.osano.com/abc123/osano.js"
        )
        cmpUrls.forEach { url ->
            assertFalse("CMP consent URL must never be blocked: $url", PopupBlockerPolicy.isBlockedAdOrPopupDomain(url))
        }
        assertTrue(PopupBlockerPolicy.isAllowedConsentPlatformHost("https://fundingchoicesmessages.google.com/i/pub-1"))
        assertTrue(PopupBlockerPolicy.isAllowedConsentPlatformHost("https://cdn.cookielaw.org/otSDKStub.js"))
    }

    @Test
    fun networkPolicyProtectsYoutubeMediaAndRealDownloads() {
        assertFalse(PopupBlockerPolicy.isBlockedAdOrPopupDomain("https://m.youtube.com/watch?v=abc"))
        assertFalse(PopupBlockerPolicy.isBlockedVideoAdTagUrl("https://rr1---sn-test.googlevideo.com/videoplayback?id=1"))
        assertFalse(PopupBlockerPolicy.isBlockedVideoAdTagUrl("https://cdn.media-site.example/hls/master.m3u8"))
        assertTrue(PopupBlockerPolicy.isRealDownloadFileUrl("https://downloads.example.org/releases/app-1.0.10.apk"))
        assertFalse(PopupBlockerPolicy.isBlockedAdOrPopupDomain("https://downloads.example.org/releases/app-1.0.10.apk"))
    }

    // ---- Cosmetic / Heuristic floating ad classification ----

    @Test
    fun blocksBottomStickyAnchorAndVignetteAds() {
        val stickyBanner = FloatingElementSnapshot(
            tagName = "DIV",
            idAndClass = "sticky-ad bottom-ad-wrapper",
            position = "fixed",
            zIndex = 9999,
            widthPx = 390,
            heightPx = 72,
            hasCloseCross = true,
            hasExternalLinksOnly = true
        )
        assertEquals(FloatingAdVerdict.BLOCK_FLOATING_AD, FloatingAdPolicy.evaluate(stickyBanner))

        val googleAnchor = FloatingElementSnapshot(
            tagName = "INS",
            idAndClass = "adsbygoogle adsbygoogle-noablate",
            position = "fixed",
            zIndex = 2147483647,
            widthPx = 390,
            heightPx = 90,
            hasAdDomainOrIframe = true
        )
        assertEquals(FloatingAdVerdict.BLOCK_FLOATING_AD, FloatingAdPolicy.evaluate(googleAnchor))

        val vignetteOverlay = FloatingElementSnapshot(
            tagName = "DIV",
            idAndClass = "google_vignette",
            position = "fixed",
            zIndex = 2147483647,
            widthPx = 390,
            heightPx = 844,
            hasAdDomainOrIframe = true
        )
        assertEquals(FloatingAdVerdict.BLOCK_FLOATING_AD, FloatingAdPolicy.evaluate(vignetteOverlay))
    }

    @Test
    fun blocksStackedRisingNotificationAdsWithCloseCross() {
        // 2-3 small floating notification ads rising up at once with an X button and no same-origin links
        val stackedCard = FloatingElementSnapshot(
            tagName = "DIV",
            idAndClass = "x8f29a_card",
            position = "fixed",
            zIndex = 999999,
            widthPx = 340,
            heightPx = 88,
            isDirectChildOfBodyOrHtml = true,
            hasCloseCross = true,
            sameOriginLinkCount = 0,
            stackedSimilarCardCount = 3,
            textSnippet = "1 unread message - Tap to open"
        )
        assertEquals(FloatingAdVerdict.BLOCK_FLOATING_AD, FloatingAdPolicy.evaluate(stackedCard))
    }

    @Test
    fun blocksSingleCornerAdFakeCloseCrossAndShadowDomHost() {
        val cornerAd = FloatingElementSnapshot(
            tagName = "DIV",
            idAndClass = "promo_box_91",
            position = "fixed",
            zIndex = 9999,
            widthPx = 220,
            heightPx = 110,
            isDirectChildOfBodyOrHtml = true,
            hasCloseCross = true,
            hasExternalLinksOnly = true,
            textSnippet = "Sponsored - Claim your bonus"
        )
        assertEquals(FloatingAdVerdict.BLOCK_FLOATING_AD, FloatingAdPolicy.evaluate(cornerAd))

        val fakeCloseCross = FloatingElementSnapshot(
            tagName = "DIV",
            idAndClass = "popup_77",
            position = "fixed",
            zIndex = 500,
            widthPx = 300,
            heightPx = 100,
            hasCloseCross = true,
            hasFakeCloseLink = true
        )
        assertEquals(FloatingAdVerdict.BLOCK_FLOATING_AD, FloatingAdPolicy.evaluate(fakeCloseCross))

        val shadowDomHost = FloatingElementSnapshot(
            tagName = "DIV",
            idAndClass = "sh_91a2",
            position = "fixed",
            zIndex = 2147483647,
            widthPx = 330,
            heightPx = 92,
            isDirectChildOfBodyOrHtml = true,
            isShadowHost = true,
            sameOriginLinkCount = 0
        )
        assertEquals(FloatingAdVerdict.BLOCK_FLOATING_AD, FloatingAdPolicy.evaluate(shadowDomHost))
    }

    // ---- False-positive protection ----

    @Test
    fun protectsSiteNavigationHeadersAndBottomNavBars() {
        val stickyHeader = FloatingElementSnapshot(
            tagName = "HEADER",
            idAndClass = "site-header sticky",
            position = "sticky",
            zIndex = 1000,
            widthPx = 390,
            heightPx = 60,
            sameOriginLinkCount = 5,
            textSnippet = "Home News Sports Tech"
        )
        assertEquals(FloatingAdVerdict.ALLOW_PROTECTED, FloatingAdPolicy.evaluate(stickyHeader))

        val bottomNav = FloatingElementSnapshot(
            tagName = "DIV",
            idAndClass = "bottom-nav",
            role = "navigation",
            position = "fixed",
            zIndex = 9999,
            widthPx = 390,
            heightPx = 64,
            sameOriginLinkCount = 4,
            textSnippet = "Home Search Library Profile"
        )
        assertEquals(FloatingAdVerdict.ALLOW_PROTECTED, FloatingAdPolicy.evaluate(bottomNav))
    }

    @Test
    fun protectsCookieConsentLoginDownloadMediaPlayerAndCheckoutControls() {
        val cookieConsent = FloatingElementSnapshot(
            tagName = "DIV",
            idAndClass = "onetrust-banner-sdk",
            position = "fixed",
            zIndex = 2147483647,
            widthPx = 390,
            heightPx = 180,
            isDirectChildOfBodyOrHtml = true,
            hasCloseCross = true,
            textSnippet = "We use cookies to personalize content. Accept all or Reject all."
        )
        assertEquals(FloatingAdVerdict.ALLOW_PROTECTED, FloatingAdPolicy.evaluate(cookieConsent))

        val loginDialog = FloatingElementSnapshot(
            tagName = "DIV",
            idAndClass = "auth-modal",
            position = "fixed",
            zIndex = 10000,
            widthPx = 340,
            heightPx = 280,
            isDirectChildOfBodyOrHtml = true,
            hasCloseCross = true,
            hasInteractiveFormInput = true,
            textSnippet = "Sign in to your account or Continue with Google"
        )
        assertEquals(FloatingAdVerdict.ALLOW_PROTECTED, FloatingAdPolicy.evaluate(loginDialog))

        val downloadBar = FloatingElementSnapshot(
            tagName = "DIV",
            idAndClass = "release-download-bar",
            position = "fixed",
            zIndex = 1000,
            widthPx = 390,
            heightPx = 64,
            hasCloseCross = true,
            hasRealDownloadLink = true,
            textSnippet = "Download latest release (v2.4.apk)"
        )
        assertEquals(FloatingAdVerdict.ALLOW_PROTECTED, FloatingAdPolicy.evaluate(downloadBar))

        val miniVideoPlayer = FloatingElementSnapshot(
            tagName = "DIV",
            idAndClass = "vjs-mini-player",
            position = "fixed",
            zIndex = 9999,
            widthPx = 220,
            heightPx = 124,
            isDirectChildOfBodyOrHtml = true,
            hasCloseCross = true,
            hasMediaPlayerElement = true
        )
        assertEquals(FloatingAdVerdict.ALLOW_PROTECTED, FloatingAdPolicy.evaluate(miniVideoPlayer))

        val checkoutStickyBar = FloatingElementSnapshot(
            tagName = "DIV",
            idAndClass = "checkout-bar sticky",
            position = "fixed",
            zIndex = 9999,
            widthPx = 390,
            heightPx = 72,
            isDirectChildOfBodyOrHtml = true,
            textSnippet = "$29.99 - Add to cart - Buy now"
        )
        assertEquals(FloatingAdVerdict.ALLOW_PROTECTED, FloatingAdPolicy.evaluate(checkoutStickyBar))
    }

    @Test
    fun extensionAssetsRegisterFloatingAdGuardExcludingYoutube() {
        val extDir = listOf(
            File("src/main/assets/extensions/luma_helper"),
            File("app/src/main/assets/extensions/luma_helper")
        ).firstOrNull { it.exists() }
        assertTrue("luma_helper extension directory must exist", extDir != null)
        val manifestText = File(extDir!!, "manifest.json").readText()
        assertTrue("manifest.json must register floating_ad_guard.js", manifestText.contains("\"floating_ad_guard.js\""))
        assertTrue("floating_ad_guard.js must exist", File(extDir, "floating_ad_guard.js").exists())
        val guardText = File(extDir, "floating_ad_guard.js").readText()
        assertTrue("floating_ad_guard.js must handle ShadowRoot", guardText.contains("ShadowRoot"))
        assertTrue("floating_ad_guard.js must reclaim ad body spacing/scroll", guardText.contains("reclaimAdBodySpacingAndScroll"))
        assertTrue("floating_ad_guard.js must pause during fullscreen playback", guardText.contains("isFullscreenPaused"))
    }
}
