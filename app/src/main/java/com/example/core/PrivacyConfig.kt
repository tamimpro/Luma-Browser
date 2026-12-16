package com.example.core

import java.net.URI
import java.util.Locale

enum class PrivacyLevel(val id: String, val title: String, val summary: String) {
    BALANCED(
        id = "balanced",
        title = "Balanced (Recommended)",
        summary = "Default Enhanced Tracking Protection, isolated cookies, query stripping, DNS-over-HTTPS and ECH. Keeps timezone, locale, canvas and screen natural so Google Search and logins work normally."
    ),
    STRICT(
        id = "strict",
        title = "Strict",
        summary = "Strict tracking protection plus full resistFingerprinting and metric spoofing. Warning: Google Search may trigger captchas or block results in Strict mode."
    );

    companion object {
        fun fromId(id: String?): PrivacyLevel = entries.firstOrNull { it.id == id } ?: BALANCED
    }
}

enum class SiteTrackingPolicy(val id: String, val title: String) {
    GLOBAL_DEFAULT("default", "Use global default"),
    STANDARD("standard", "Allowed (Google-friendly)"),
    STRICT("strict", "Strict blocking");

    companion object {
        fun fromId(id: String?): SiteTrackingPolicy =
            entries.firstOrNull { it.id == id } ?: GLOBAL_DEFAULT
    }
}

data class SiteControlRule(
    val host: String,
    val cookiesAllowed: Boolean = true,
    val trackingPolicy: SiteTrackingPolicy = SiteTrackingPolicy.GLOBAL_DEFAULT,
    val desktopMode: Boolean = false
)

enum class DohProvider(
    val id: String,
    val displayName: String,
    val dohUri: String,
    val description: String
) {
    CLOUDFLARE(
        id = "cloudflare",
        displayName = "Cloudflare",
        dohUri = "https://mozilla.cloudflare-dns.com/dns-query",
        description = "Fast global DNS-over-HTTPS with automatic fallback if unreachable."
    ),
    QUAD9(
        id = "quad9",
        displayName = "Quad9",
        dohUri = "https://dns.quad9.net/dns-query",
        description = "Non-profit security-focused DNS-over-HTTPS resolver."
    ),
    NEXTDNS(
        id = "nextdns",
        displayName = "NextDNS",
        dohUri = "https://firefox.dns.nextdns.io/",
        description = "Privacy-oriented DNS-over-HTTPS resolver."
    ),
    CUSTOM(
        id = "custom",
        displayName = "Custom",
        dohUri = "",
        description = "Use your own HTTPS DNS resolver endpoint."
    ),
    OFF(
        id = "off",
        displayName = "Off",
        dohUri = "",
        description = "Use the system network DNS resolver."
    );

    companion object {
        fun fromId(id: String?): DohProvider = entries.firstOrNull { it.id == id } ?: CLOUDFLARE
    }
}

enum class LumaThemeMode(val id: String, val displayName: String) {
    DEEP_SPACE("deep_space", "Deep Space"),
    NEBULA("nebula", "Nebula"),
    LUNAR_LIGHT("lunar_light", "Lunar Light"),
    AMOLED_BLACK("amoled_black", "AMOLED Black"),
    DYNAMIC("dynamic", "Dynamic Wallpaper");

    companion object {
        fun fromId(id: String?): LumaThemeMode = entries.firstOrNull { it.id == id } ?: DEEP_SPACE
    }
}

data class BrowserSettings(
    val searchEngine: SearchEngine = SearchEngine.GOOGLE,
    val privacyLevel: PrivacyLevel = PrivacyLevel.BALANCED,
    val webRtcEnabled: Boolean = false,
    val dohProvider: DohProvider = DohProvider.CLOUDFLARE,
    val customDohUri: String = "",
    val httpsOnlyEnabled: Boolean = true,
    val blockPopupsEnabled: Boolean = true,
    val popupAllowedSites: Set<String> = emptySet(),
    val themeMode: LumaThemeMode = LumaThemeMode.DEEP_SPACE,
    val defaultTextZoomPercent: Int = 100
) {
    val effectiveDohUri: String
        get() = when (dohProvider) {
            DohProvider.CUSTOM -> customDohUri.trim()
            DohProvider.OFF -> ""
            else -> dohProvider.dohUri
        }

    val isFingerprintingProtectionEnabled: Boolean
        get() = privacyLevel == PrivacyLevel.STRICT
}

object GoogleDomainPolicy {
    /**
     * Narrow first-party exception for Google search, consent and sign-in only.
     * Never includes youtube.com, googlevideo.com, doubleclick.net, googlesyndication.com,
     * googleadservices.com, or any ad endpoint.
     */
    val narrowFirstPartyAllowlist: Set<String> = linkedSetOf(
        "www.google.com",
        "accounts.google.com",
        "www.gstatic.com"
    )

    val narrowFirstPartyAllowlistArray: Array<String>
        get() = narrowFirstPartyAllowlist.toTypedArray()

    private val youtubeHosts = setOf(
        "youtube.com",
        "youtu.be",
        "youtube-nocookie.com",
        "googlevideo.com",
        "ytimg.com"
    )

    private val adOrAnalyticsHosts = setOf(
        "doubleclick.net",
        "googlesyndication.com",
        "googleadservices.com",
        "googletagmanager.com",
        "google-analytics.com",
        "adservice.google.com",
        "pagead2.googlesyndication.com"
    )

    private val googleDohFallbackRegex =
        Regex("""^([a-z0-9-]+\.)*google\.(com|[a-z]{2}|co\.[a-z]{2}|com\.[a-z]{2})$""")

    fun normalizeHost(urlOrHost: String): String {
        val trimmed = urlOrHost.trim().lowercase(Locale.US)
        if (trimmed.isEmpty()) return ""
        val extracted = if ("://" in trimmed) {
            try {
                URI(trimmed).host?.lowercase(Locale.US).orEmpty()
            } catch (_: Throwable) {
                ""
            }
        } else {
            trimmed.substringBefore('/').substringBefore(':').substringBefore('?')
        }
        return extracted.trimEnd('.')
    }

    private fun hostMatches(host: String, root: String): Boolean {
        return host == root || host.endsWith(".$root")
    }

    fun isYoutubeHost(urlOrHost: String): Boolean {
        val host = normalizeHost(urlOrHost)
        if (host.isEmpty()) return false
        return youtubeHosts.any { hostMatches(host, it) }
    }

    fun isKnownAdOrTrackerHost(urlOrHost: String): Boolean {
        val host = normalizeHost(urlOrHost)
        if (host.isEmpty()) return false
        return adOrAnalyticsHosts.any { hostMatches(host, it) } ||
            host.startsWith("adservice.google.")
    }

    /**
     * Strict narrow allowlist: returns true ONLY for www.google.com, accounts.google.com,
     * and www.gstatic.com. YouTube and ad endpoints are always false.
     */
    fun isGoogleServiceAllowlistedHost(urlOrHost: String): Boolean {
        val host = normalizeHost(urlOrHost)
        if (host.isEmpty()) return false
        if (isYoutubeHost(host) || isKnownAdOrTrackerHost(host)) return false
        return host in narrowFirstPartyAllowlist
    }

    /**
     * Used only for DoH-to-system-DNS retry on network/DNS errors, never for ad blocking.
     */
    fun isGoogleDohFallbackHost(urlOrHost: String): Boolean {
        val host = normalizeHost(urlOrHost)
        if (host.isEmpty() || isKnownAdOrTrackerHost(host)) return false
        return host in narrowFirstPartyAllowlist ||
            isYoutubeHost(host) ||
            googleDohFallbackRegex.matches(host)
    }

    fun canonicalControlHost(urlOrHost: String): String {
        val host = normalizeHost(urlOrHost)
        if (host.isEmpty()) return ""
        if (isYoutubeHost(host)) return "youtube.com"
        if (host == "google.com" || host in narrowFirstPartyAllowlist) return "google.com"
        return host.removePrefix("www.").removePrefix("m.")
    }

    fun shouldEnableTrackingProtection(
        urlOrHost: String,
        globalPrivacy: PrivacyLevel,
        siteRule: SiteControlRule?
    ): Boolean {
        // YouTube must always keep full tracking and ad blocking enabled.
        if (isYoutubeHost(urlOrHost)) return true
        if (siteRule != null) {
            when (siteRule.trackingPolicy) {
                SiteTrackingPolicy.STRICT -> return true
                SiteTrackingPolicy.STANDARD -> return false
                SiteTrackingPolicy.GLOBAL_DEFAULT -> Unit
            }
        }
        if (globalPrivacy == PrivacyLevel.BALANCED && isGoogleServiceAllowlistedHost(urlOrHost)) {
            return false
        }
        return true
    }

    fun effectiveDesktopMode(tabDesktopMode: Boolean, siteRule: SiteControlRule?): Boolean {
        return siteRule?.desktopMode ?: tabDesktopMode
    }
}

