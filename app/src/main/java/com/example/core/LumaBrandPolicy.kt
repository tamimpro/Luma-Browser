package com.example.core

/**
 * Pure brand-sanitization policy ensuring user-visible UI, media notifications,
 * dialogs, and error messages always show Luma rather than upstream engine names.
 */
object LumaBrandPolicy {

    const val APP_BRAND_NAME = "Luma"
    const val APP_FULL_NAME = "LumaBrowser"
    const val MEDIA_PLAYING_FALLBACK = "Luma is playing media"
    const val ENGINE_NAME = "Luma Engine"

    private val FIREFOX_PLAYING_REGEX = Regex(
        pattern = """(?i)\b(?:mozilla\s+)?firefox(?:\s+(?:browser|nightly|beta|focus))?\s+is\s+playing\s+media\b""",
    )
    private val BRAND_WORD_REGEX = Regex(
        pattern = """(?i)\b(?:mozilla\s+firefox|mozilla\s+geckoview|firefox|mozilla|geckoview)\b""",
    )
    private val MULTISPACE_REGEX = Regex("""\s{2,}""")

    /**
     * Replaces upstream browser/engine brand names in user-visible text with Luma.
     * Leaves URLs untouched when callers only pass display strings.
     */
    fun sanitizeUserVisibleBrand(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        var out = raw.replace(FIREFOX_PLAYING_REGEX, MEDIA_PLAYING_FALLBACK)
        out = out.replace(BRAND_WORD_REGEX) { match ->
            when {
                match.value.equals("Mozilla GeckoView", ignoreCase = true) -> ENGINE_NAME
                match.value.equals("GeckoView", ignoreCase = true) -> ENGINE_NAME
                else -> APP_BRAND_NAME
            }
        }
        return out.replace(MULTISPACE_REGEX, " ").trim()
    }

    /**
     * Produces a safe media-session notification title with no Firefox/Mozilla branding.
     */
    fun resolveMediaNotificationTitle(rawTitle: String?, fallbackHost: String? = null): String {
        val cleaned = sanitizeUserVisibleBrand(rawTitle)
        if (cleaned.isNotBlank()) return cleaned
        val host = sanitizeUserVisibleBrand(fallbackHost)
        return if (host.isNotBlank()) host else MEDIA_PLAYING_FALLBACK
    }

    /**
     * Produces a safe media-session subtitle/artist string with no Firefox/Mozilla branding.
     */
    fun resolveMediaNotificationSubtitle(rawArtist: String?, fallbackHost: String? = null): String {
        val cleaned = sanitizeUserVisibleBrand(rawArtist)
        if (cleaned.isNotBlank()) return cleaned
        val host = sanitizeUserVisibleBrand(fallbackHost)
        return if (host.isNotBlank()) host else MEDIA_PLAYING_FALLBACK
    }

    /**
     * Produces a safe notification content text for background playback notifications.
     */
    fun resolveMediaNotificationBody(rawTitle: String?, rawArtist: String?, fallbackHost: String? = null): String {
        val subtitle = sanitizeUserVisibleBrand(rawArtist)
        val host = sanitizeUserVisibleBrand(fallbackHost)
        val title = sanitizeUserVisibleBrand(rawTitle)
        return when {
            subtitle.isNotBlank() -> subtitle
            host.isNotBlank() -> "$MEDIA_PLAYING_FALLBACK ($host)"
            title.isNotBlank() && title != MEDIA_PLAYING_FALLBACK -> MEDIA_PLAYING_FALLBACK
            else -> MEDIA_PLAYING_FALLBACK
        }
    }
}
