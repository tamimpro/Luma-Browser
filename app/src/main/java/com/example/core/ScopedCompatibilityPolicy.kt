package com.example.core

import java.net.URI
import java.util.Locale

enum class ScopedResourceType(val raw: String) {
    WEB_MANIFEST("web_manifest"),
    WORKER("worker"),
    SHARED_WORKER("sharedworker"),
    WEBSOCKET("websocket"),
    FORM_ACTION("form"),
    SUB_FRAME("sub_frame"),
    SANDBOX_EMBED("sandbox"),
    OTHER("other");

    companion object {
        fun fromRaw(raw: String?): ScopedResourceType {
            return when (raw?.trim()?.lowercase(Locale.ROOT)) {
                "web_manifest", "manifest" -> WEB_MANIFEST
                "worker" -> WORKER
                "sharedworker", "shared_worker" -> SHARED_WORKER
                "websocket", "ws", "wss" -> WEBSOCKET
                "form", "form_action", "formaction" -> FORM_ACTION
                "sub_frame", "iframe", "frame" -> SUB_FRAME
                "sandbox" -> SANDBOX_EMBED
                else -> OTHER
            }
        }
    }
}

enum class ScopedCompatibilityVerdict {
    ALLOW_FIRST_PARTY_COMPAT,
    BLOCK_AD_OR_TRACKER,
    DEFAULT_POLICY
}

object ScopedCompatibilityPolicy {
    private val TWO_LABEL_PUBLIC_SUFFIXES = setOf(
        "co.uk", "org.uk", "gov.uk", "ac.uk",
        "com.bd", "org.bd", "net.bd", "gov.bd", "edu.bd",
        "com.au", "net.au", "org.au", "co.in", "co.jp", "co.nz",
        "com.br", "com.tr", "com.sg", "com.my", "com.pk"
    )

    private val BLOCKED_WORKER_OR_AD_MARKERS = listOf(
        "/sw-check-permissions",
        "/ntfc.php",
        "/popunder",
        "/pop-under",
        "/pop_under",
        "/clickunder",
        "/click-under",
        "/adframe",
        "/inpage-push",
        "/push-ad",
        "/adclick",
        "/ad_redirect"
    )

    private val CSP_REPORT_MARKERS = listOf(
        "/csp-report",
        "/csp_report",
        "/report-uri",
        "/report-to",
        "csp-endpoint"
    )

    fun extractHost(url: String): String {
        val trimmed = url.trim()
        if (trimmed.isBlank()) return ""
        return runCatching {
            val uri = if (trimmed.contains("://")) URI(trimmed) else URI("https://$trimmed")
            uri.host?.lowercase(Locale.ROOT)?.removeSuffix(".").orEmpty()
        }.getOrDefault("")
    }

    fun registrableSiteKey(urlOrHost: String): String {
        val host = extractHost(urlOrHost)
        if (host.isBlank()) return ""
        val labels = host.split(".").filter { it.isNotBlank() }
        if (labels.size <= 2) return host
        val lastTwo = "${labels[labels.size - 2]}.${labels[labels.size - 1]}"
        return if (lastTwo in TWO_LABEL_PUBLIC_SUFFIXES && labels.size >= 3) {
            "${labels[labels.size - 3]}.$lastTwo"
        } else {
            lastTwo
        }
    }

    fun isSameSiteOrFirstParty(pageUrl: String, requestUrl: String): Boolean {
        val pageHost = extractHost(pageUrl)
        val reqHost = extractHost(requestUrl)
        if (pageHost.isBlank() || reqHost.isBlank()) return false
        if (pageHost == reqHost) return true
        val pageSite = registrableSiteKey(pageHost)
        val reqSite = registrableSiteKey(reqHost)
        return pageSite.isNotBlank() && pageSite == reqSite
    }

    fun isBlockedWorkerOrAdPath(url: String): Boolean {
        val lower = url.lowercase(Locale.ROOT)
        return BLOCKED_WORKER_OR_AD_MARKERS.any { lower.contains(it) }
    }

    fun isCspReportEndpoint(url: String): Boolean {
        val lower = url.lowercase(Locale.ROOT)
        return CSP_REPORT_MARKERS.any { lower.contains(it) }
    }

    /**
     * Narrow compatibility evaluation for resource types flagged in BrowserAudit warnings.
     * Never blanket-allows cross-site trackers, ad networks, video ad tags, or CSP report beacons.
     * Never allowlists youtube.com, googlevideo.com, or ad domains.
     */
    fun evaluateRequest(
        pageUrl: String,
        requestUrl: String,
        resourceType: ScopedResourceType,
        hasUserGesture: Boolean = false,
        isKnownAdDomain: Boolean = false,
        isRememberedAdDomain: Boolean = false,
        isVideoAdTag: Boolean = false
    ): ScopedCompatibilityVerdict {
        val sameSite = isSameSiteOrFirstParty(pageUrl, requestUrl)
        val lowerReq = requestUrl.lowercase(Locale.ROOT)

        // Never weaken ad/tracker or video-ad-tag blocking regardless of resource type.
        if (isKnownAdDomain || isVideoAdTag) {
            return ScopedCompatibilityVerdict.BLOCK_AD_OR_TRACKER
        }

        // Cross-site remembered ad domains and ad-path markers remain strictly blocked.
        if (!sameSite && isRememberedAdDomain) {
            return ScopedCompatibilityVerdict.BLOCK_AD_OR_TRACKER
        }
        if (isBlockedWorkerOrAdPath(lowerReq)) {
            return ScopedCompatibilityVerdict.BLOCK_AD_OR_TRACKER
        }

        // Keep third-party CSP report-uri/report-to tracker beacons blocked when cross-site.
        if (!sameSite && isCspReportEndpoint(lowerReq)) {
            return ScopedCompatibilityVerdict.BLOCK_AD_OR_TRACKER
        }

        return when (resourceType) {
            ScopedResourceType.WEB_MANIFEST -> {
                if (sameSite) ScopedCompatibilityVerdict.ALLOW_FIRST_PARTY_COMPAT
                else ScopedCompatibilityVerdict.DEFAULT_POLICY
            }
            ScopedResourceType.WORKER, ScopedResourceType.SHARED_WORKER -> {
                if (sameSite) ScopedCompatibilityVerdict.ALLOW_FIRST_PARTY_COMPAT
                else ScopedCompatibilityVerdict.DEFAULT_POLICY
            }
            ScopedResourceType.WEBSOCKET -> {
                if (sameSite) ScopedCompatibilityVerdict.ALLOW_FIRST_PARTY_COMPAT
                else ScopedCompatibilityVerdict.DEFAULT_POLICY
            }
            ScopedResourceType.FORM_ACTION -> {
                if (sameSite || hasUserGesture) ScopedCompatibilityVerdict.ALLOW_FIRST_PARTY_COMPAT
                else ScopedCompatibilityVerdict.DEFAULT_POLICY
            }
            ScopedResourceType.SUB_FRAME, ScopedResourceType.SANDBOX_EMBED -> {
                if (sameSite) ScopedCompatibilityVerdict.ALLOW_FIRST_PARTY_COMPAT
                else ScopedCompatibilityVerdict.DEFAULT_POLICY
            }
            ScopedResourceType.OTHER -> ScopedCompatibilityVerdict.DEFAULT_POLICY
        }
    }

    /**
     * Documents the honest engine limit for BrowserAudit CORS Content-Length exposure tests
     * and font skipped checks so callers never apply unsafe CORS overrides.
     */
    const val CORS_CONTENT_LENGTH_NOTE =
        "CORS Content-Length exposure is controlled by Gecko engine and server headers; no unsafe override applied."

    const val FONT_AUDIT_SKIPPED_NOTE =
        "Font checks skipped by BrowserAudit are test-harness limits; no web-font policy weakened."
}
