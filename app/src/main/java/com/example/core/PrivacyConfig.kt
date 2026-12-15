package com.example.core

enum class PrivacyLevel(val id: String, val title: String, val summary: String) {
    BALANCED(
        id = "balanced",
        title = "Balanced",
        summary = "Strict tracker blocking, cookie isolation, query stripping and HTTPS-Only. Keeps timezone and canvas natural so sites and logins work normally."
    ),
    STRICT(
        id = "strict",
        title = "Strict",
        summary = "Adds full fingerprinting resistance on top of Balanced. May trigger extra captchas or alter canvas rendering on some sites."
    );

    companion object {
        fun fromId(id: String?): PrivacyLevel = entries.firstOrNull { it.id == id } ?: BALANCED
    }
}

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
        description = "Fast global DNS-over-HTTPS with fallback if unreachable."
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
