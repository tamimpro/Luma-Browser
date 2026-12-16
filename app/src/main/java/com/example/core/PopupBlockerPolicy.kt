package com.example.core

import java.net.URI
import java.util.Locale

enum class BlockedPopupReason(val label: String) {
    SCRIPT_OR_TIMER("Script popup"),
    OVERLAY_TRAP("Invisible overlay ad"),
    AD_DOMAIN("Ad or popunder domain"),
    EXTERNAL_APP("External app redirect")
}

data class BlockedPopupEntry(
    val id: String,
    val sourceHost: String,
    val targetUrl: String,
    val reason: BlockedPopupReason,
    val timestampMs: Long = System.currentTimeMillis()
)

data class ExternalAppBlockNotice(
    val id: String,
    val tabId: String,
    val sourceHost: String,
    val targetUri: String,
    val displayTarget: String,
    val timestampMs: Long = System.currentTimeMillis()
)

data class UserTapContext(
    val pageUrl: String,
    val href: String,
    val isVisibleLink: Boolean,
    val isOverlayTrap: Boolean,
    val isInteractiveButton: Boolean,
    val timestampMs: Long
)

sealed interface PopupDecision {
    data object Allow : PopupDecision
    data class Block(val reason: BlockedPopupReason) : PopupDecision
}

sealed interface ExternalAppDecision {
    data object Allow : ExternalAppDecision
    data class Block(val displayTarget: String) : ExternalAppDecision
}

/**
 * Pure decision engine for blocking script-triggered popups, invisible overlay traps,
 * known ad/popunder/redirect-chain domains on all websites, and unwanted external app intents.
 */
object PopupBlockerPolicy {

    const val USER_TAP_VALID_WINDOW_MS = 1800L

    /**
     * Known ad, popunder, redirect-chain, push-spam, and fake download/play networks across the web.
     */
    private val blockedAdAndPopunderDomains: Set<String> = setOf(
        // Major ad exchanges & ad click redirectors
        "doubleclick.net",
        "googlesyndication.com",
        "googleadservices.com",
        "adservice.google.com",
        "pagead2.googlesyndication.com",
        "adnxs.com",
        "adroll.com",
        "criteo.com",
        "pubmatic.com",
        "rubiconproject.com",
        "openx.net",
        "casalemedia.com",
        "smartadserver.com",
        "serving-sys.com",
        "yieldmo.com",
        "sharethrough.com",
        "triplelift.com",
        "spotxchange.com",
        "teads.tv",
        "undertone.com",
        "zedo.com",
        "bidvertiser.com",
        "infolinks.com",
        "chitika.com",
        "adblade.com",
        "mgid.com",
        "taboola.com",
        "outbrain.com",
        "revcontent.com",
        "adskeeper.co.uk",
        "adskeeper.com",
        // Popunder, clickunder, and aggressive mobile redirect networks
        "popads.net",
        "popcash.net",
        "popunder.net",
        "propellerads.com",
        "propellerclick.com",
        "monetag.com",
        "exoclick.com",
        "exosrv.com",
        "realsrv.com",
        "juicyads.com",
        "adsterra.com",
        "adsterratools.com",
        "highcpmrevenuegate.com",
        "effectivegatecpm.com",
        "profitablegatecpm.com",
        "topcreativeformat.com",
        "highperformanceformat.com",
        "clickadu.com",
        "clickadilla.com",
        "hilltopads.net",
        "hilltopads.com",
        "adcash.com",
        "acscdn.com",
        "trafficjunky.net",
        "trafficstars.com",
        "plugrush.com",
        "ero-advertising.com",
        "admaven.com",
        "ad-maven.com",
        "pushground.com",
        "richpush.co",
        "galaksion.com",
        "evadav.com",
        "zeropark.com",
        "adspyglass.com",
        "adnium.com",
        "onclickalgo.com",
        "onclickmax.com",
        "onclickperformance.com",
        "onclickprediction.com",
        "oclasrv.com",
        "pushame.com",
        "dolohen.com",
        "inpagepush.com",
        "alwingulla.com",
        "pemsrv.com",
        "trwl1.com",
        "tsyndicate.com",
        "betteradsystem.com",
        "padstm.com",
        "dtscout.com",
        "a-ads.com",
        "trafficfactory.biz",
        "magsrv.com",
        "adxadserv.com",
        "adsco.re",
        "redirectvoluum.com",
        "voluumtrk.com",
        "bemobtracks.com",
        "binom.org",
        "trackvoluum.com",
        "clkrev.com",
        "clksite.com",
        "betgorebysson.club",
        "pushance.com",
        "notix.io",
        "propu.sh",
        "fpyf8.com",
        "d3al52d8cojds7.cloudfront.net",
        // Aggressive ad-wrapper shorteners & fake download redirectors
        "adf.ly",
        "sh.st",
        "shorte.st",
        "ouo.io",
        "ouo.press",
        "bc.vc",
        "exe.io",
        "shrinkme.io",
        "fc.lc",
        "za.gl",
        "cuty.io"
    )

    private val trustedAuthAndPaymentDomains: Set<String> = setOf(
        "accounts.google.com",
        "myaccount.google.com",
        "login.microsoftonline.com",
        "login.live.com",
        "appleid.apple.com",
        "github.com",
        "gitlab.com",
        "auth0.com",
        "okta.com",
        "paypal.com",
        "stripe.com",
        "checkout.stripe.com",
        "js.stripe.com",
        "pay.google.com",
        "razorpay.com",
        "api.razorpay.com",
        "braintreegateway.com",
        "adyen.com",
        "checkout.com",
        "sslcommerz.com",
        "bkash.com",
        "nagad.com.bd",
        "bka.sh"
    )

    private val fakeDownloadOrPopunderPathMarkers = listOf(
        "/afu.php",
        "/popunder",
        "/clickunder",
        "/adclick",
        "/ad_redirect",
        "/offer/redirect",
        "/fake-player",
        "/download-now-ad"
    )

    private val popupAdQueryKeys = setOf(
        "zoneid",
        "popunder",
        "clickunder",
        "ad_domain",
        "creative_id",
        "campaign_id",
        "bannerid"
    )

    private fun hostMatches(host: String, domain: String): Boolean {
        return host == domain || host.endsWith(".$domain")
    }

    fun canonicalSiteHost(urlOrHost: String): String {
        val normalized = GoogleDomainPolicy.normalizeHost(urlOrHost)
        if (normalized.isBlank()) return ""
        return normalized.removePrefix("www.").removePrefix("m.")
    }

    fun isSitePopupAllowed(sourceUrlOrHost: String, allowedSites: Set<String>): Boolean {
        if (allowedSites.isEmpty()) return false
        val canonical = canonicalSiteHost(sourceUrlOrHost)
        if (canonical.isBlank()) return false
        return allowedSites.any { entry ->
            val clean = canonicalSiteHost(entry)
            clean.isNotBlank() && (canonical == clean || canonical.endsWith(".$clean"))
        }
    }

    fun isBlockedAdOrPopupDomain(urlOrHost: String): Boolean {
        val host = GoogleDomainPolicy.normalizeHost(urlOrHost)
        if (host.isBlank()) return false
        if (GoogleDomainPolicy.isGoogleServiceAllowlistedHost(host)) return false
        if (host.startsWith("adservice.google.")) return true
        if (blockedAdAndPopunderDomains.any { hostMatches(host, it) }) return true

        val lowerUrl = urlOrHost.lowercase(Locale.US)
        if (fakeDownloadOrPopunderPathMarkers.any { lowerUrl.contains(it) }) {
            return true
        }
        val queryPart = lowerUrl.substringAfter('?', "")
        if (queryPart.isNotEmpty()) {
            val matchedAdKeys = popupAdQueryKeys.count { key ->
                queryPart.contains("$key=")
            }
            if (matchedAdKeys >= 2) return true
        }
        return false
    }

    fun isTrustedAuthOrPaymentUrl(url: String): Boolean {
        val host = GoogleDomainPolicy.normalizeHost(url)
        if (host.isBlank()) return false
        if (trustedAuthAndPaymentDomains.any { hostMatches(host, it) }) return true
        val lower = url.lowercase(Locale.US)
        return lower.contains("/oauth") ||
            lower.contains("/signin") ||
            lower.contains("/login") ||
            lower.contains("/checkout") ||
            lower.contains("/payment")
    }

    fun isSameSite(urlA: String, urlB: String): Boolean {
        val hostA = canonicalSiteHost(urlA)
        val hostB = canonicalSiteHost(urlB)
        if (hostA.isBlank() || hostB.isBlank()) return false
        if (hostA == hostB) return true
        val rootA = registrableSuffix(hostA)
        val rootB = registrableSuffix(hostB)
        return rootA.isNotBlank() && rootA == rootB
    }

    private fun registrableSuffix(host: String): String {
        val parts = host.split('.').filter { it.isNotBlank() }
        if (parts.size <= 2) return host
        return parts.takeLast(2).joinToString(".")
    }

    fun isPlayStoreWebUrl(url: String): Boolean {
        val lower = url.trim().lowercase(Locale.US)
        return lower.startsWith("https://play.google.com/store/apps") ||
            lower.startsWith("http://play.google.com/store/apps")
    }

    fun isExternalOrStoreTarget(url: String): Boolean {
        return UrlUtils.isExternalScheme(url) || isPlayStoreWebUrl(url)
    }

    fun describeExternalTarget(uriString: String): String {
        val trimmed = uriString.trim()
        val lower = trimmed.lowercase(Locale.US)
        return when {
            lower.startsWith("market:") || isPlayStoreWebUrl(trimmed) -> "Google Play Store"
            lower.startsWith("intent:") -> {
                val pkg = Regex("""package=([a-zA-Z0-9._]+)""").find(trimmed)?.groupValues?.getOrNull(1)
                if (!pkg.isNullOrBlank()) "External app ($pkg)" else "External app (intent://)"
            }
            else -> {
                val scheme = trimmed.substringBefore(':').lowercase(Locale.US)
                if (scheme.isNotBlank()) "External app ($scheme://)" else "External app"
            }
        }
    }

    /**
     * Evaluates whether a new window / popup request (window.open or target=_blank)
     * should be allowed or blocked.
     */
    fun evaluateNewWindow(
        sourcePageUrl: String,
        targetUrl: String,
        hasUserGesture: Boolean,
        blockPopupsEnabled: Boolean,
        allowedSites: Set<String>,
        lastTap: UserTapContext?,
        nowMs: Long = System.currentTimeMillis()
    ): PopupDecision {
        // Known ad and popunder domains are always blocked as popups regardless of user gesture,
        // unless the user explicitly allowlisted this site's popups.
        val siteAllowed = isSitePopupAllowed(sourcePageUrl, allowedSites)
        if (isBlockedAdOrPopupDomain(targetUrl) && !siteAllowed) {
            return PopupDecision.Block(BlockedPopupReason.AD_DOMAIN)
        }

        if (!blockPopupsEnabled || siteAllowed) {
            return PopupDecision.Allow
        }

        // Script-triggered or timer-triggered popup without user gesture.
        if (!hasUserGesture) {
            return PopupDecision.Block(BlockedPopupReason.SCRIPT_OR_TIMER)
        }

        val freshTap = lastTap?.takeIf { (nowMs - it.timestampMs) in 0..USER_TAP_VALID_WINDOW_MS }

        // Invisible overlay trap detected at tap target.
        if (freshTap != null && freshTap.isOverlayTrap) {
            return PopupDecision.Block(BlockedPopupReason.OVERLAY_TRAP)
        }

        // Genuine tap on a visible <a href="..."> link.
        if (freshTap != null && freshTap.isVisibleLink && !freshTap.isOverlayTrap) {
            if (hrefMatchesTarget(freshTap.href, targetUrl)) {
                return PopupDecision.Allow
            }
            // User tapped a visible link to one URL, but script hijacked window.open to a different domain!
            if (freshTap.href.isNotBlank() && !isSameSite(freshTap.href, targetUrl) && !isTrustedAuthOrPaymentUrl(targetUrl)) {
                return PopupDecision.Block(BlockedPopupReason.OVERLAY_TRAP)
            }
            return PopupDecision.Allow
        }

        // User tapped a visible interactive button (e.g. "Sign in with Google", payment checkout, same-site tool).
        if (freshTap != null && freshTap.isInteractiveButton && !freshTap.isOverlayTrap) {
            if (isTrustedAuthOrPaymentUrl(targetUrl) || isSameSite(sourcePageUrl, targetUrl)) {
                return PopupDecision.Allow
            }
            return PopupDecision.Block(BlockedPopupReason.SCRIPT_OR_TIMER)
        }

        // If the content script did not report a tap yet (e.g. fast cold load before script attach),
        // still allow trusted auth/payment popups or same-site user-gesture opens, but block cross-site blind opens.
        if (freshTap == null) {
            if (isTrustedAuthOrPaymentUrl(targetUrl) || isSameSite(sourcePageUrl, targetUrl)) {
                return PopupDecision.Allow
            }
            return PopupDecision.Block(BlockedPopupReason.SCRIPT_OR_TIMER)
        }

        // User tapped non-link page background / empty div and script fired window.open.
        return PopupDecision.Block(BlockedPopupReason.OVERLAY_TRAP)
    }

    /**
     * Evaluates whether an in-tab redirect or sub-navigation should be blocked as an ad/popunder hijack.
     */
    fun shouldBlockSameTabAdRedirect(
        currentPageUrl: String,
        targetUrl: String,
        isDirectNavigation: Boolean,
        isRedirect: Boolean,
        blockPopupsEnabled: Boolean,
        allowedSites: Set<String>
    ): Boolean {
        if (!blockPopupsEnabled) return false
        if (isDirectNavigation) return false
        if (isSitePopupAllowed(currentPageUrl, allowedSites)) return false
        if (!isBlockedAdOrPopupDomain(targetUrl)) return false
        // Do not block if user is already browsing that exact host intentionally.
        if (!isRedirect && isSameSite(currentPageUrl, targetUrl)) return false
        return true
    }

    /**
     * Evaluates whether an external app intent (market://, intent://, Play Store, custom scheme)
     * should be allowed or blocked with an "Allow once" notice.
     */
    fun evaluateExternalAppNavigation(
        sourcePageUrl: String,
        targetUri: String,
        hasUserGesture: Boolean,
        isRedirect: Boolean,
        isDirectNavigation: Boolean,
        lastTap: UserTapContext?,
        nowMs: Long = System.currentTimeMillis()
    ): ExternalAppDecision {
        if (isDirectNavigation) {
            return ExternalAppDecision.Allow
        }
        val display = describeExternalTarget(targetUri)

        // Play Store web URLs opened while already on Google Search or Play Store are normal web navigation.
        if (isPlayStoreWebUrl(targetUri)) {
            val sourceHost = GoogleDomainPolicy.normalizeHost(sourcePageUrl)
            if (sourceHost == "play.google.com" || GoogleDomainPolicy.isGoogleServiceAllowlistedHost(sourceHost)) {
                return ExternalAppDecision.Allow
            }
        }

        // Redirect chains or non-gesture jumps to market://, intent://, or Play Store are blocked.
        if (!hasUserGesture || isRedirect) {
            return ExternalAppDecision.Block(display)
        }

        val freshTap = lastTap?.takeIf { (nowMs - it.timestampMs) in 0..USER_TAP_VALID_WINDOW_MS }
        if (freshTap == null || freshTap.isOverlayTrap || !freshTap.isVisibleLink) {
            return ExternalAppDecision.Block(display)
        }

        // Allow only when the user physically tapped a visible link whose href clearly leads to that app/scheme.
        val tappedHref = freshTap.href.trim()
        if (tappedHref.isBlank()) {
            return ExternalAppDecision.Block(display)
        }
        val targetLower = targetUri.trim().lowercase(Locale.US)
        val hrefLower = tappedHref.lowercase(Locale.US)
        val targetScheme = targetLower.substringBefore(':')
        val hrefScheme = hrefLower.substringBefore(':')

        val clearlyMatches = when {
            isPlayStoreWebUrl(targetUri) -> isPlayStoreWebUrl(tappedHref)
            targetScheme == "market" || targetScheme == "intent" ->
                hrefLower == targetLower || hrefScheme == targetScheme || isPlayStoreWebUrl(tappedHref)
            else ->
                hrefLower == targetLower || (targetScheme.isNotBlank() && hrefScheme == targetScheme)
        }
        return if (clearlyMatches) {
            ExternalAppDecision.Allow
        } else {
            ExternalAppDecision.Block(display)
        }
    }

    private fun hrefMatchesTarget(href: String, targetUrl: String): Boolean {
        val cleanHref = href.trim()
        val cleanTarget = targetUrl.trim()
        if (cleanHref.isBlank() || cleanTarget.isBlank()) return false
        if (cleanHref.equals(cleanTarget, ignoreCase = true)) return true
        return try {
            val hUri = URI(cleanHref)
            val tUri = URI(cleanTarget)
            val hHost = hUri.host?.lowercase(Locale.US).orEmpty()
            val tHost = tUri.host?.lowercase(Locale.US).orEmpty()
            hHost.isNotBlank() && (hHost == tHost || isSameSite(hHost, tHost))
        } catch (_: Throwable) {
            false
        }
    }
}
