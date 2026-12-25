package com.example.core

import java.net.URI
import java.util.Locale

enum class PrivacyLevel(val id: String, val title: String, val summary: String) {
    BALANCED(
        id = "balanced",
        title = "Balanced (Recommended)",
        summary = "Blocks known trackers and ad networks, isolates cross-site cookies (dFPI), strips tracking query params, and uses DNS-over-HTTPS (with ECH when DoH is active and supported by the site). Fingerprinting randomization (RFP/FPP) is OFF in Balanced so browser fingerprint remains standard for site compatibility."
    ),
    STRICT(
        id = "strict",
        title = "Strict",
        summary = "Strict tracking protection plus Gecko fingerprinting protection (reduces canvas, WebGL, font, and device fingerprinting). May break some web apps or trigger extra verification."
    );

    companion object {
        fun fromId(id: String?): PrivacyLevel = entries.firstOrNull { it.id == id } ?: BALANCED
    }
}

enum class PermissionDefaultMode(val id: String, val label: String) {
    ASK("ask", "Ask"),
    ALLOW("allow", "Allow"),
    BLOCK("block", "Block");

    companion object {
        fun fromId(id: String?): PermissionDefaultMode =
            entries.firstOrNull { it.id == id } ?: ASK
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
    val bootstrapAddress: String,
    val description: String
) {
    CLOUDFLARE(
        id = "cloudflare",
        displayName = "Cloudflare",
        dohUri = "https://mozilla.cloudflare-dns.com/dns-query",
        bootstrapAddress = "1.1.1.1",
        description = "Fast DoH-only resolver (IP bootstrap 1.1.1.1). Never silently falls back to ISP DNS."
    ),
    QUAD9(
        id = "quad9",
        displayName = "Quad9",
        dohUri = "https://dns.quad9.net/dns-query",
        bootstrapAddress = "9.9.9.9",
        description = "Non-profit security-focused DoH-only resolver (IP bootstrap 9.9.9.9). Never silently falls back to ISP DNS."
    ),
    NEXTDNS(
        id = "nextdns",
        displayName = "NextDNS",
        dohUri = "https://firefox.dns.nextdns.io/",
        bootstrapAddress = "45.90.28.0",
        description = "Privacy-oriented DoH-only resolver (IP bootstrap 45.90.28.0). Never silently falls back to ISP DNS."
    ),
    CUSTOM(
        id = "custom",
        displayName = "Custom",
        dohUri = "",
        bootstrapAddress = "",
        description = "Use your own HTTPS DNS resolver endpoint in DoH-only mode."
    ),
    OFF(
        id = "off",
        displayName = "Off",
        dohUri = "",
        bootstrapAddress = "",
        description = "Use the system network DNS resolver (ECH via DoH is inactive while Off)."
    );

    fun alternateProvider(): DohProvider = when (this) {
        CLOUDFLARE -> QUAD9
        QUAD9 -> CLOUDFLARE
        NEXTDNS -> CLOUDFLARE
        CUSTOM -> CLOUDFLARE
        OFF -> OFF
    }

    companion object {
        fun fromId(id: String?): DohProvider = entries.firstOrNull { it.id == id } ?: CLOUDFLARE
    }
}

enum class LumaThemeMode(
    val id: String,
    val displayName: String,
    val subtitle: String,
    val hasArtwork: Boolean = false
) {
    DEEP_SPACE("deep_space", "Deep Space", "Deep cosmic navy"),
    NEBULA("nebula", "Nebula", "Glowing violet & rose star nursery", hasArtwork = true),
    GALAXY("galaxy", "Galaxy", "Spiral galactic core & gold dust lanes", hasArtwork = true),
    PLANET_SURFACE("planet_surface", "Planet Surface", "Ringed horizon over twilight terrain", hasArtwork = true),
    DEEP_SPACE_STATION("deep_space_station", "Deep Space Station", "Orbital outpost above deep cosmos", hasArtwork = true),
    AURORA_SKY("aurora_sky", "Aurora Sky", "Emerald & violet polar ribbons", hasArtwork = true),
    LUNAR_LIGHT("lunar_light", "Lunar Light", "Clean daylight surfaces"),
    AMOLED_BLACK("amoled_black", "AMOLED Black", "True pure black"),
    DYNAMIC("dynamic", "Dynamic Wallpaper", "Matches system theme");

    companion object {
        fun fromId(id: String?): LumaThemeMode = entries.firstOrNull { it.id == id } ?: NEBULA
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
    val themeMode: LumaThemeMode = LumaThemeMode.NEBULA,
    val defaultTextZoomPercent: Int = 100,
    val entryUpdatePromptsEnabled: Boolean = true,
    val forceDarkDisabledHosts: Set<String> = emptySet(),
    val siteDarkModes: Map<String, SiteDarkMode> = emptyMap(),
    val learnedDarkFallbackHosts: Set<String> = emptySet(),
    val locationPermissionDefault: PermissionDefaultMode = PermissionDefaultMode.ASK,
    val cameraPermissionDefault: PermissionDefaultMode = PermissionDefaultMode.ASK,
    val microphonePermissionDefault: PermissionDefaultMode = PermissionDefaultMode.ASK,
    val notificationsPermissionDefault: PermissionDefaultMode = PermissionDefaultMode.ASK,
    val backgroundPlayEnabled: Boolean = true,
    val backgroundCrossfadeEnabled: Boolean = true,
    val backgroundCrossfadeSeconds: Int = CrossfadeConfig.DEFAULT_LEAD_SECONDS,
    val confirmBeforeExit: Boolean = true,
    val preferMaxAudioQuality: Boolean = true,
    val audioEqEnabled: Boolean = false,
    val audioEqPreset: AudioEqPreset = AudioEqPreset.FLAT,
    val audioEqBandLevelsDb: List<Int> = AudioEqPreset.FLAT.bandLevelsDb,
    val audioLoudnessEnabled: Boolean = false,
    val audioLoudnessGainMb: Int = AudioQualityPolicy.DEFAULT_LOUDNESS_MB,
    val spatialAudioEnabled: Boolean = false,
    val aodAudioVisualEnabled: Boolean = true,
    val lockScreenVfxEnabled: Boolean = true,
    val enhancedVideoPlayerEnabled: Boolean = false,
    val lastSeenTipIndex: Int = 0
) {
    val effectiveDohUri: String
        get() = when (dohProvider) {
            DohProvider.CUSTOM -> customDohUri.trim()
            DohProvider.OFF -> ""
            else -> dohProvider.dohUri
        }

    val isFingerprintingProtectionEnabled: Boolean
        get() = privacyLevel == PrivacyLevel.STRICT

    val isEchActiveWhenSupported: Boolean
        get() = dohProvider != DohProvider.OFF && effectiveDohUri.isNotBlank()

    fun permissionDefaultFor(type: com.example.data.SitePermissionType): PermissionDefaultMode = when (type) {
        com.example.data.SitePermissionType.LOCATION -> locationPermissionDefault
        com.example.data.SitePermissionType.CAMERA -> cameraPermissionDefault
        com.example.data.SitePermissionType.MICROPHONE -> microphonePermissionDefault
        com.example.data.SitePermissionType.NOTIFICATIONS -> notificationsPermissionDefault
    }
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

    /**
     * Narrow static/reCAPTCHA support hosts needed to keep Google verification frames
     * and query parameters coherent. Never includes YouTube or ad domains.
     */
    val captchaAuthSupportAllowlist: Set<String> = linkedSetOf(
        "ssl.gstatic.com",
        "fonts.gstatic.com",
        "recaptcha.net",
        "www.recaptcha.net"
    )

    val queryParamAllowlist: Set<String> = linkedSetOf<String>().apply {
        addAll(narrowFirstPartyAllowlist)
        addAll(captchaAuthSupportAllowlist)
    }

    val queryParamAllowlistArray: Array<String>
        get() = queryParamAllowlist.toTypedArray()

    private val youtubeHosts = setOf(
        "youtube.com",
        "youtu.be",
        "youtube-nocookie.com",
        "googlevideo.com",
        "ytimg.com"
    )

    private val youtubeAdHosts = setOf(
        "ads.youtube.com",
        "ad.youtube.com"
    )

    private val adOrAnalyticsHosts = setOf(
        "doubleclick.net",
        "doubleclick.com",
        "googlesyndication.com",
        "googleadservices.com",
        "googletagservices.com",
        "googleads.com",
        "googleadapis.com",
        "2mdn.net",
        "googletagmanager.com",
        "google-analytics.com",
        "adservice.google.com",
        "pagead2.googlesyndication.com",
        "ads.youtube.com",
        "ad.youtube.com",
        "adform.net",
        "innovid.com",
        "sizmek.com",
        "extremereach.com",
        "flashtalking.com",
        "c3metrics.com",
        "exactag.com",
        "weborama.com",
        "nielsen.com",
        "comscore.com",
        "kantar.com",
        "dynata.com",
        "doubleverify.com",
        "integralads.com",
        "moatads.com",
        "adsafeprotected.com",
        "agl002.online",
        "spix.agl002.online",
        "v-c.spix.agl002.online",
        "fygonotabozyju.com",
        "cdn.fygonotabozyju.com"
    )

    private val aglRotatingAdHostRegex =
        Regex("""(?:^|\.)(?:[a-z0-9-]+\.)*agl\d{2,4}\.(?:online|site|xyz|top|click|fun|live|shop|info|icu|pro)$""", RegexOption.IGNORE_CASE)

    private val fygonotabozyjuAdHostRegex =
        Regex("""(?:^|\.)(?:[a-z0-9-]+\.)*fygonotabozyju\.[a-z]{2,}$""", RegexOption.IGNORE_CASE)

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

    fun isYoutubeAdHost(urlOrHost: String): Boolean {
        val host = normalizeHost(urlOrHost)
        if (host.isEmpty()) return false
        return youtubeAdHosts.any { hostMatches(host, it) }
    }

    fun isYoutubeHost(urlOrHost: String): Boolean {
        val host = normalizeHost(urlOrHost)
        if (host.isEmpty()) return false
        if (youtubeAdHosts.any { hostMatches(host, it) }) return false
        return youtubeHosts.any { hostMatches(host, it) }
    }

    fun isKnownAdOrTrackerHost(urlOrHost: String): Boolean {
        val host = normalizeHost(urlOrHost)
        if (host.isEmpty()) return false
        return adOrAnalyticsHosts.any { hostMatches(host, it) } ||
            host.startsWith("adservice.google.") ||
            aglRotatingAdHostRegex.containsMatchIn(host) ||
            fygonotabozyjuAdHostRegex.containsMatchIn(host)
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
     * Narrow allowlist for preserving query parameters on Google search/sign-in and
     * reCAPTCHA verification frames. YouTube and ad endpoints are always false.
     */
    fun isGoogleOrCaptchaQueryAllowlistedHost(urlOrHost: String): Boolean {
        val host = normalizeHost(urlOrHost)
        if (host.isEmpty()) return false
        if (isYoutubeHost(host) || isKnownAdOrTrackerHost(host)) return false
        return host in queryParamAllowlist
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

