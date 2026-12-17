package com.example.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PopupBlockerPolicyTest {

    @Test
    fun `blocks script and timer triggered popups without user gesture`() {
        val decision = PopupBlockerPolicy.evaluateNewWindow(
            sourcePageUrl = "https://news.example.com/article",
            targetUrl = "https://promo.other.net/offer",
            hasUserGesture = false,
            blockPopupsEnabled = true,
            allowedSites = emptySet(),
            lastTap = null,
            nowMs = 10_000L
        )
        assertEquals(PopupDecision.Block(BlockedPopupReason.SCRIPT_OR_TIMER), decision)
    }

    @Test
    fun `blocks invisible overlay trap popups even with user gesture`() {
        val tap = UserTapContext(
            pageUrl = "https://stream.example.com/watch",
            href = "",
            isVisibleLink = false,
            isOverlayTrap = true,
            isInteractiveButton = false,
            timestampMs = 9_800L
        )
        val decision = PopupBlockerPolicy.evaluateNewWindow(
            sourcePageUrl = "https://stream.example.com/watch",
            targetUrl = "https://random-landing.biz/spin",
            hasUserGesture = true,
            blockPopupsEnabled = true,
            allowedSites = emptySet(),
            lastTap = tap,
            nowMs = 10_000L
        )
        assertEquals(PopupDecision.Block(BlockedPopupReason.OVERLAY_TRAP), decision)
    }

    @Test
    fun `allows genuine visible link tap and blocks link hijack to unrelated third-party domain`() {
        val goodTap = UserTapContext(
            pageUrl = "https://blog.example.com/post",
            href = "https://en.wikipedia.org/wiki/Moon",
            isVisibleLink = true,
            isOverlayTrap = false,
            isInteractiveButton = false,
            timestampMs = 9_900L
        )
        val allowed = PopupBlockerPolicy.evaluateNewWindow(
            sourcePageUrl = "https://blog.example.com/post",
            targetUrl = "https://en.wikipedia.org/wiki/Moon",
            hasUserGesture = true,
            blockPopupsEnabled = true,
            allowedSites = emptySet(),
            lastTap = goodTap,
            nowMs = 10_000L
        )
        assertEquals(PopupDecision.Allow, allowed)

        val hijacked = PopupBlockerPolicy.evaluateNewWindow(
            sourcePageUrl = "https://blog.example.com/post",
            targetUrl = "https://unrelated-popup.xyz/win",
            hasUserGesture = true,
            blockPopupsEnabled = true,
            allowedSites = emptySet(),
            lastTap = goodTap,
            nowMs = 10_000L
        )
        assertEquals(PopupDecision.Block(BlockedPopupReason.OVERLAY_TRAP), hijacked)
    }

    @Test
    fun `allows user-initiated login and payment popups`() {
        val buttonTap = UserTapContext(
            pageUrl = "https://shop.example.com/cart",
            href = "",
            isVisibleLink = false,
            isOverlayTrap = false,
            isInteractiveButton = true,
            timestampMs = 9_850L
        )
        val loginDecision = PopupBlockerPolicy.evaluateNewWindow(
            sourcePageUrl = "https://shop.example.com/cart",
            targetUrl = "https://accounts.google.com/o/oauth2/v2/auth?client_id=123",
            hasUserGesture = true,
            blockPopupsEnabled = true,
            allowedSites = emptySet(),
            lastTap = buttonTap,
            nowMs = 10_000L
        )
        assertEquals(PopupDecision.Allow, loginDecision)

        val paymentDecision = PopupBlockerPolicy.evaluateNewWindow(
            sourcePageUrl = "https://shop.example.com/cart",
            targetUrl = "https://checkout.stripe.com/c/pay/cs_test_123",
            hasUserGesture = true,
            blockPopupsEnabled = true,
            allowedSites = emptySet(),
            lastTap = buttonTap,
            nowMs = 10_000L
        )
        assertEquals(PopupDecision.Allow, paymentDecision)
    }

    @Test
    fun `blocks known ad and popunder domains on all websites unless site is allowlisted`() {
        assertTrue(PopupBlockerPolicy.isBlockedAdOrPopupDomain("https://go.popads.net/click?x=1"))
        assertTrue(PopupBlockerPolicy.isBlockedAdOrPopupDomain("https://cdn.propellerads.com/script"))
        assertTrue(PopupBlockerPolicy.isBlockedAdOrPopupDomain("https://googleads.g.doubleclick.net/pagead"))
        assertTrue(PopupBlockerPolicy.isBlockedAdOrPopupDomain("https://random-host.example/afu.php?zoneid=99"))
        assertFalse(PopupBlockerPolicy.isBlockedAdOrPopupDomain("https://www.google.com/search?q=luma"))

        val tap = UserTapContext(
            pageUrl = "https://movies.example.com/page",
            href = "https://go.popads.net/offer",
            isVisibleLink = true,
            isOverlayTrap = false,
            isInteractiveButton = false,
            timestampMs = 9_900L
        )
        val blocked = PopupBlockerPolicy.evaluateNewWindow(
            sourcePageUrl = "https://movies.example.com/page",
            targetUrl = "https://go.popads.net/offer",
            hasUserGesture = true,
            blockPopupsEnabled = true,
            allowedSites = emptySet(),
            lastTap = tap,
            nowMs = 10_000L
        )
        assertEquals(PopupDecision.Block(BlockedPopupReason.AD_DOMAIN), blocked)

        val allowedForSite = PopupBlockerPolicy.evaluateNewWindow(
            sourcePageUrl = "https://movies.example.com/page",
            targetUrl = "https://go.popads.net/offer",
            hasUserGesture = true,
            blockPopupsEnabled = true,
            allowedSites = setOf("movies.example.com"),
            lastTap = tap,
            nowMs = 10_000L
        )
        assertEquals(PopupDecision.Allow, allowedForSite)

        assertTrue(
            PopupBlockerPolicy.shouldBlockSameTabAdRedirect(
                currentPageUrl = "https://article.example.com/read",
                targetUrl = "https://offer.adsterra.com/landing",
                isDirectNavigation = false,
                isRedirect = true,
                blockPopupsEnabled = true,
                allowedSites = emptySet()
            )
        )
        assertFalse(
            PopupBlockerPolicy.shouldBlockSameTabAdRedirect(
                currentPageUrl = "https://article.example.com/read",
                targetUrl = "https://offer.adsterra.com/landing",
                isDirectNavigation = true,
                isRedirect = false,
                blockPopupsEnabled = true,
                allowedSites = emptySet()
            )
        )
    }

    @Test
    fun `blocks unwanted external app intents and allows explicit visible app link tap`() {
        // Redirect chain to market:// must be blocked
        val blockedRedirect = PopupBlockerPolicy.evaluateExternalAppNavigation(
            sourcePageUrl = "https://randomsite.example/page",
            targetUri = "market://details?id=com.spam.app",
            hasUserGesture = true,
            isRedirect = true,
            isDirectNavigation = false,
            lastTap = null,
            nowMs = 10_000L
        )
        assertTrue(blockedRedirect is ExternalAppDecision.Block)

        // Overlay tap firing intent:// must be blocked
        val overlayTap = UserTapContext(
            pageUrl = "https://randomsite.example/page",
            href = "",
            isVisibleLink = false,
            isOverlayTrap = true,
            isInteractiveButton = false,
            timestampMs = 9_900L
        )
        val blockedOverlay = PopupBlockerPolicy.evaluateExternalAppNavigation(
            sourcePageUrl = "https://randomsite.example/page",
            targetUri = "intent://open#Intent;scheme=app;package=com.spam.app;end",
            hasUserGesture = true,
            isRedirect = false,
            isDirectNavigation = false,
            lastTap = overlayTap,
            nowMs = 10_000L
        )
        assertTrue(blockedOverlay is ExternalAppDecision.Block)

        // Genuine visible link directly targeting Play Store app is allowed
        val realAppLinkTap = UserTapContext(
            pageUrl = "https://developer.example.com/download",
            href = "https://play.google.com/store/apps/details?id=org.mozilla.firefox",
            isVisibleLink = true,
            isOverlayTrap = false,
            isInteractiveButton = false,
            timestampMs = 9_900L
        )
        val allowedTap = PopupBlockerPolicy.evaluateExternalAppNavigation(
            sourcePageUrl = "https://developer.example.com/download",
            targetUri = "https://play.google.com/store/apps/details?id=org.mozilla.firefox",
            hasUserGesture = true,
            isRedirect = false,
            isDirectNavigation = false,
            lastTap = realAppLinkTap,
            nowMs = 10_000L
        )
        assertEquals(ExternalAppDecision.Allow, allowedTap)
    }

    @Test
    fun `blocks in-page push notification and gambling ad networks while preserving normal sites`() {
        assertTrue(PopupBlockerPolicy.isBlockedAdOrPopupDomain("https://cdn.notix.io/ent/current/enot.min.js"))
        assertTrue(PopupBlockerPolicy.isBlockedAdOrPopupDomain("https://alwingulla.com/88/tag.min.js"))
        assertTrue(PopupBlockerPolicy.isBlockedAdOrPopupDomain("https://promo.1xbet.com/bonus"))
        assertTrue(PopupBlockerPolicy.isBlockedAdOrPopupDomain("https://pushame.com/inpage-push?zoneid=12&pubid=4"))
        assertTrue(PopupBlockerPolicy.isBlockedAdOrPopupDomain("https://site.example/ntfc.php?p=123"))
        assertFalse(PopupBlockerPolicy.isBlockedAdOrPopupDomain("https://github.com/tamimpro/Luma-Browser"))
        assertFalse(PopupBlockerPolicy.isBlockedAdOrPopupDomain("https://www.google.com/search?q=luma"))
    }

    @Test
    fun `smart popup bypass navigates straight to remembered real link or download on first tap`() {
        val realLinkTap = UserTapContext(
            pageUrl = "https://files.example.org/item/42",
            href = "https://files.example.org/download/archive.zip",
            isVisibleLink = true,
            isOverlayTrap = true,
            isInteractiveButton = false,
            isDownloadTarget = true,
            isAuthOrPaymentTarget = false,
            targetBlank = false,
            timestampMs = 9_900L
        )
        val bypass = PopupBlockerPolicy.resolveSmartBypass(
            sourcePageUrl = "https://files.example.org/item/42",
            blockedTargetUrl = "https://go.popads.net/click?zoneid=99",
            lastTap = realLinkTap,
            nowMs = 10_000L
        )
        assertEquals(
            SmartBypassAction.NavigateToRememberedLink(
                url = "https://files.example.org/download/archive.zip",
                isDownload = true,
                referrerUrl = "https://files.example.org/item/42"
            ),
            bypass
        )

        // Same-tab ad hijack after tapping a real download link must be blocked so smart bypass runs
        assertTrue(
            PopupBlockerPolicy.shouldBlockSameTabAdRedirect(
                currentPageUrl = "https://files.example.org/item/42",
                targetUrl = "https://random-promo.biz/bonus",
                isDirectNavigation = false,
                isRedirect = true,
                blockPopupsEnabled = true,
                allowedSites = emptySet(),
                lastTap = realLinkTap,
                nowMs = 10_000L
            )
        )

        // Genuine external link matching the remembered href must NOT be blocked
        val realExternalTap = UserTapContext(
            pageUrl = "https://blog.example.org/post",
            href = "https://docs.mozilla.org/guide",
            isVisibleLink = true,
            isOverlayTrap = false,
            isInteractiveButton = false,
            timestampMs = 9_900L
        )
        assertFalse(
            PopupBlockerPolicy.shouldBlockSameTabAdRedirect(
                currentPageUrl = "https://blog.example.org/post",
                targetUrl = "https://docs.mozilla.org/guide",
                isDirectNavigation = false,
                isRedirect = false,
                blockPopupsEnabled = true,
                allowedSites = emptySet(),
                lastTap = realExternalTap,
                nowMs = 10_000L
            )
        )

        // If the tapped target itself was an ad link, stay on page instead of navigating to it
        val adCardTap = UserTapContext(
            pageUrl = "https://stream.example.org/watch",
            href = "https://promo.1xbet.com/play-now",
            isVisibleLink = true,
            isOverlayTrap = false,
            isInteractiveButton = false,
            timestampMs = 9_900L
        )
        assertEquals(
            SmartBypassAction.StayOnPage,
            PopupBlockerPolicy.resolveSmartBypass(
                sourcePageUrl = "https://stream.example.org/watch",
                blockedTargetUrl = "https://go.popads.net/pop",
                lastTap = adCardTap,
                nowMs = 10_000L
            )
        )
    }

    @Test
    fun `blocks cross-site same-tab redirect on video player tap while allowing genuine episode links and learning domains`() {
        PopupBlockerPolicy.clearRememberedRedirectDomainsForTesting()

        val videoPlayTap = UserTapContext(
            pageUrl = "https://videos.example.org/episode-1",
            href = "",
            isVisibleLink = false,
            isOverlayTrap = false,
            isInteractiveButton = false,
            isVideoPlayerTap = true,
            videoCurrentTimeSec = 124.5,
            timestampMs = 9_900L
        )
        // Cross-site same-tab redirect fired right after tapping the video player MUST be blocked
        assertTrue(
            PopupBlockerPolicy.shouldBlockSameTabAdRedirect(
                currentPageUrl = "https://videos.example.org/episode-1",
                targetUrl = "https://unknown-offer-redirect.biz/promo?id=88",
                isDirectNavigation = false,
                isRedirect = false,
                blockPopupsEnabled = true,
                allowedSites = emptySet(),
                lastTap = videoPlayTap,
                nowMs = 10_000L
            )
        )

        // Same-site navigation after video tap (e.g. next episode on same site) MUST be allowed
        assertFalse(
            PopupBlockerPolicy.shouldBlockSameTabAdRedirect(
                currentPageUrl = "https://videos.example.org/episode-1",
                targetUrl = "https://videos.example.org/episode-2",
                isDirectNavigation = false,
                isRedirect = false,
                blockPopupsEnabled = true,
                allowedSites = emptySet(),
                lastTap = videoPlayTap,
                nowMs = 10_000L
            )
        )

        // Genuine visible episode link to a partner host matching href MUST be allowed
        val episodeLinkTap = UserTapContext(
            pageUrl = "https://videos.example.org/episode-1",
            href = "https://mirror.partner-stream.net/watch/ep-2",
            isVisibleLink = true,
            isOverlayTrap = false,
            isInteractiveButton = false,
            isVideoPlayerTap = false,
            timestampMs = 9_900L
        )
        assertFalse(
            PopupBlockerPolicy.shouldBlockSameTabAdRedirect(
                currentPageUrl = "https://videos.example.org/episode-1",
                targetUrl = "https://mirror.partner-stream.net/watch/ep-2",
                isDirectNavigation = false,
                isRedirect = false,
                blockPopupsEnabled = true,
                allowedSites = emptySet(),
                lastTap = episodeLinkTap,
                nowMs = 10_000L
            )
        )

        // Learning a slipped redirect domain for a site blocks future redirects even without a fresh video tap
        assertTrue(
            PopupBlockerPolicy.rememberRedirectDomainForSite(
                sourceUrlOrHost = "https://videos.example.org/episode-1",
                redirectUrlOrHost = "https://sneaky-ad-hop.xyz/landing"
            )
        )
        val exported = PopupBlockerPolicy.exportRememberedRedirectDomains()
        assertTrue(exported.contains("videos.example.org|sneaky-ad-hop.xyz"))

        PopupBlockerPolicy.clearRememberedRedirectDomainsForTesting()
        PopupBlockerPolicy.loadRememberedRedirectDomains(exported)
        assertTrue(
            PopupBlockerPolicy.shouldBlockSameTabAdRedirect(
                currentPageUrl = "https://videos.example.org/episode-2",
                targetUrl = "https://sneaky-ad-hop.xyz/new-campaign",
                isDirectNavigation = false,
                isRedirect = false,
                blockPopupsEnabled = true,
                allowedSites = emptySet(),
                lastTap = null,
                nowMs = 20_000L
            )
        )
        PopupBlockerPolicy.clearRememberedRedirectDomainsForTesting()
    }
}
