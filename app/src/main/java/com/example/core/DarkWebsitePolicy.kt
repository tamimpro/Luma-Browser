package com.example.core

import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

enum class SiteDarkMode(
    val id: String,
    val label: String,
    val shortLabel: String,
    val description: String
) {
    AUTO(
        id = "auto",
        label = "Auto",
        shortLabel = "Auto",
        description = "Uses the website's own dark mode when supported, or smart forced dark otherwise."
    ),
    NATIVE(
        id = "native",
        label = "Native",
        shortLabel = "Native",
        description = "Signals dark preference and lets the site use its own dark styling without remapping."
    ),
    FORCED(
        id = "forced",
        label = "Forced",
        shortLabel = "Forced",
        description = "Applies smart contrast-safe forced dark while keeping images and logos untouched."
    ),
    OFF(
        id = "off",
        label = "Off",
        shortLabel = "Off",
        description = "Keeps this site in its original appearance without changing your browser theme."
    );

    companion object {
        fun fromId(id: String?): SiteDarkMode =
            entries.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: AUTO
    }
}

enum class ResolvedSiteDarkMode(val id: String) {
    OFF("off"),
    NATIVE("native"),
    SMART("smart")
}

data class RgbaColor(
    val r: Int,
    val g: Int,
    val b: Int,
    val a: Double = 1.0
) {
    val chroma: Double
        get() {
            val maxC = max(r, max(g, b)) / 255.0
            val minC = min(r, min(g, b)) / 255.0
            return maxC - minC
        }

    val isVisible: Boolean get() = a >= 0.08
}

/**
 * Pure WCAG contrast & color remapping helpers mirroring dark_mode.js smart forced-dark logic.
 */
object DarkColorMath {
    val CANVAS_DARK = RgbaColor(14, 19, 34)       // #0E1322
    val CARD_DARK = RgbaColor(22, 29, 48)         // #161D30
    val ELEVATED_DARK = RgbaColor(30, 39, 64)     // #1E2740
    val NEUTRAL_BTN_DARK = RgbaColor(37, 49, 79)  // #25314F
    val INPUT_DARK = RgbaColor(26, 34, 56)        // #1A2238
    val PRIMARY_TEXT_LIGHT = RgbaColor(241, 245, 255)   // #F1F5FF
    val SECONDARY_TEXT_LIGHT = RgbaColor(210, 222, 245) // #D2DEF5
    val MUTED_TEXT_LIGHT = RgbaColor(182, 195, 222)     // #B6C3DE
    val PURE_WHITE = RgbaColor(255, 255, 255)
    val DEEP_INK = RgbaColor(13, 17, 26)          // #0D111A

    fun relativeLuminance(color: RgbaColor): Double {
        if (!color.isVisible) return -1.0
        fun toLinear(channel: Int): Double {
            val v = channel.coerceIn(0, 255) / 255.0
            return if (v <= 0.03928) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * toLinear(color.r) + 0.7152 * toLinear(color.g) + 0.0722 * toLinear(color.b)
    }

    fun contrastRatio(fg: RgbaColor, bg: RgbaColor): Double {
        val l1 = relativeLuminance(fg).coerceAtLeast(0.0)
        val l2 = relativeLuminance(bg).coerceAtLeast(0.0)
        val lighter = max(l1, l2)
        val darker = min(l1, l2)
        return (lighter + 0.05) / (darker + 0.05)
    }

    fun parseHex(hex: String): RgbaColor? {
        val clean = hex.trim().removePrefix("#")
        return when (clean.length) {
            3 -> {
                val r = clean[0].toString().repeat(2).toIntOrNull(16) ?: return null
                val g = clean[1].toString().repeat(2).toIntOrNull(16) ?: return null
                val b = clean[2].toString().repeat(2).toIntOrNull(16) ?: return null
                RgbaColor(r, g, b)
            }
            6 -> {
                val r = clean.substring(0, 2).toIntOrNull(16) ?: return null
                val g = clean.substring(2, 4).toIntOrNull(16) ?: return null
                val b = clean.substring(4, 6).toIntOrNull(16) ?: return null
                RgbaColor(r, g, b)
            }
            else -> null
        }
    }

    /** True when a button background has enough saturation to represent a recognizable brand color. */
    fun isBrandColoredButton(bg: RgbaColor): Boolean {
        if (!bg.isVisible) return false
        val lum = relativeLuminance(bg)
        return bg.chroma >= 0.18 && lum < 0.85
    }

    /** Picks the highest-contrast readable text color for a preserved brand button background. */
    fun readableForegroundFor(bg: RgbaColor): RgbaColor {
        val whiteContrast = contrastRatio(PURE_WHITE, bg)
        val inkContrast = contrastRatio(DEEP_INK, bg)
        return if (whiteContrast >= inkContrast) PURE_WHITE else DEEP_INK
    }

    /**
     * Remaps light or dim-grey text colors so text stays crisp on dark surfaces (eliminating
     * dim grey-on-black text like #666/#777/#888 on darkened bus-ticket cards).
     */
    fun remapTextForDarkSurface(fg: RgbaColor): RgbaColor {
        if (!fg.isVisible) return fg
        val lum = relativeLuminance(fg)
        // Preserve already-bright readable colored links/accents (e.g. #84B8FF),
        // matching dark_mode.js text classification.
        if (lum >= 0.55 || (lum >= 0.34 && fg.chroma >= 0.24)) return fg
        return when {
            lum < 0.14 -> PRIMARY_TEXT_LIGHT
            lum < 0.34 -> SECONDARY_TEXT_LIGHT
            else -> MUTED_TEXT_LIGHT
        }
    }

    /** Returns the darkened surface token for a harsh light background color, or null if already dark/brand. */
    fun remapSurfaceForDarkTheme(bg: RgbaColor, isButton: Boolean = false, isElevated: Boolean = false): RgbaColor? {
        if (!bg.isVisible) return null
        val lum = relativeLuminance(bg)
        if (isButton && isBrandColoredButton(bg)) {
            // Keep recognizable brand color on CTA buttons
            return null
        }
        return if (lum > 0.44 || (isButton && lum > 0.30 && bg.chroma < 0.18)) {
            when {
                isButton -> NEUTRAL_BTN_DARK
                isElevated -> ELEVATED_DARK
                else -> CARD_DARK
            }
        } else {
            null
        }
    }

    /** Helper to verify two colors differ perceptually by checking luminance gap. */
    fun hasReadableContrast(fg: RgbaColor, bg: RgbaColor, minRatio: Double = 4.5): Boolean =
        contrastRatio(fg, bg) >= minRatio && abs(relativeLuminance(fg) - relativeLuminance(bg)) > 0.05
}

/**
 * Pure policy for Dark Theme website rendering:
 * - Supports per-site Auto / Native / Forced / Off mode (Auto by default).
 * - Auto respects native dark (`prefers-color-scheme: dark` CSS / `color-scheme: dark` / dark bg / YouTube).
 * - Smart forced dark applies to light websites without native dark, without inverting images/logos.
 * - Backward compatible with legacy `forceDarkDisabledHosts` (treated as SiteDarkMode.OFF).
 */
object DarkWebsitePolicy {

    fun isDarkThemeActive(
        themeMode: LumaThemeMode,
        isPrivateMode: Boolean = false,
        isSystemDark: Boolean = true
    ): Boolean {
        if (isPrivateMode) return true
        return when (themeMode) {
            LumaThemeMode.LUNAR_LIGHT -> false
            LumaThemeMode.DYNAMIC -> isSystemDark
            LumaThemeMode.DEEP_SPACE,
            LumaThemeMode.NEBULA,
            LumaThemeMode.GALAXY,
            LumaThemeMode.PLANET_SURFACE,
            LumaThemeMode.DEEP_SPACE_STATION,
            LumaThemeMode.AURORA_SKY,
            LumaThemeMode.AMOLED_BLACK -> true
        }
    }

    fun canonicalHostKey(urlOrHost: String): String {
        val raw = GoogleDomainPolicy.normalizeHost(urlOrHost)
        if (raw.isBlank()) return ""
        return raw.removePrefix("www.").removePrefix("m.").lowercase(Locale.US)
    }

    fun siteDarkModeForHost(
        urlOrHost: String,
        siteDarkModes: Map<String, SiteDarkMode>,
        disabledHosts: Set<String> = emptySet()
    ): SiteDarkMode {
        val raw = GoogleDomainPolicy.normalizeHost(urlOrHost)
        val canon = canonicalHostKey(urlOrHost)
        if (raw.isBlank() && canon.isBlank()) return SiteDarkMode.AUTO
        if (siteDarkModes.isNotEmpty()) {
            val direct = siteDarkModes.entries.firstOrNull { (k, _) ->
                val ck = canonicalHostKey(k)
                ck.isNotBlank() && (ck == canon || ck == raw)
            }?.value
            if (direct != null) return direct
            // Check parent domain match (e.g. ticket.example.com inherits example.com)
            val parentMatch = siteDarkModes.entries.firstOrNull { (k, _) ->
                val ck = canonicalHostKey(k)
                ck.isNotBlank() && canon.endsWith(".$ck")
            }?.value
            if (parentMatch != null) return parentMatch
        }
        return if (isForceDarkDisabledForHost(urlOrHost, disabledHosts)) {
            SiteDarkMode.OFF
        } else {
            SiteDarkMode.AUTO
        }
    }

    fun resolveEffectiveMode(
        urlOrHost: String,
        siteMode: SiteDarkMode,
        themeMode: LumaThemeMode,
        isPrivateMode: Boolean,
        isSystemDark: Boolean,
        hasNativeDarkSupport: Boolean
    ): ResolvedSiteDarkMode {
        val globalDark = isDarkThemeActive(themeMode, isPrivateMode, isSystemDark)
        if (!globalDark) {
            return if (siteMode == SiteDarkMode.FORCED) ResolvedSiteDarkMode.SMART else ResolvedSiteDarkMode.OFF
        }
        val isYoutube = GoogleDomainPolicy.isYoutubeHost(urlOrHost)
        return when (siteMode) {
            SiteDarkMode.OFF -> ResolvedSiteDarkMode.OFF
            SiteDarkMode.NATIVE -> ResolvedSiteDarkMode.NATIVE
            SiteDarkMode.FORCED -> ResolvedSiteDarkMode.SMART
            SiteDarkMode.AUTO -> {
                if (isYoutube || hasNativeDarkSupport) ResolvedSiteDarkMode.NATIVE else ResolvedSiteDarkMode.SMART
            }
        }
    }

    fun withSiteDarkMode(
        currentModes: Map<String, SiteDarkMode>,
        urlOrHost: String,
        mode: SiteDarkMode
    ): Map<String, SiteDarkMode> {
        val key = canonicalHostKey(urlOrHost)
        if (key.isBlank()) return currentModes
        val normalized = currentModes.entries
            .mapNotNull { (k, v) -> canonicalHostKey(k).takeIf { it.isNotBlank() }?.let { it to v } }
            .toMap()
        return if (mode == SiteDarkMode.AUTO) {
            normalized - key
        } else {
            normalized + (key to mode)
        }
    }

    fun encodeSiteDarkModes(modes: Map<String, SiteDarkMode>): Set<String> {
        return modes.entries
            .mapNotNull { (k, v) ->
                val clean = canonicalHostKey(k)
                if (clean.isBlank() || v == SiteDarkMode.AUTO) null else "$clean=${v.id}"
            }
            .toSet()
    }

    fun decodeSiteDarkModes(entries: Set<String>): Map<String, SiteDarkMode> {
        if (entries.isEmpty()) return emptyMap()
        val result = LinkedHashMap<String, SiteDarkMode>()
        for (entry in entries) {
            val sep = entry.indexOf('=')
            if (sep <= 0 || sep >= entry.length - 1) continue
            val host = canonicalHostKey(entry.substring(0, sep))
            val mode = SiteDarkMode.fromId(entry.substring(sep + 1))
            if (host.isNotBlank() && mode != SiteDarkMode.AUTO) {
                result[host] = mode
            }
        }
        return result
    }

    /** Detects native dark-mode signals from raw HTML/CSS text (used by fixtures & unit tests). */
    fun detectNativeDarkSignalsFromMarkup(htmlOrCss: String): Boolean {
        if (htmlOrCss.isBlank()) return false
        val lower = htmlOrCss.lowercase(Locale.US)
        if (Regex("""<meta[^>]+name\s*=\s*["']color-scheme["'][^>]+content\s*=\s*["'][^"']*\bdark\b""").containsMatchIn(lower)) {
            return true
        }
        if (Regex("""prefers-color-scheme\s*:\s*dark""").containsMatchIn(lower)) {
            return true
        }
        if (Regex("""color-scheme\s*:\s*(?:light\s+)?dark""").containsMatchIn(lower)) {
            return true
        }
        if (Regex("""(?:data-theme|data-color-mode)\s*=\s*["']dark["']""").containsMatchIn(lower)) {
            return true
        }
        return false
    }

    fun isForceDarkDisabledForHost(
        urlOrHost: String,
        disabledHosts: Set<String>
    ): Boolean {
        if (disabledHosts.isEmpty()) return false
        val raw = GoogleDomainPolicy.normalizeHost(urlOrHost)
        val canon = canonicalHostKey(urlOrHost)
        if (raw.isBlank() && canon.isBlank()) return false
        return disabledHosts.any { entry ->
            val clean = canonicalHostKey(entry)
            clean.isNotBlank() && (clean == canon || clean == raw)
        }
    }

    fun shouldApplySmartDarkToHost(
        urlOrHost: String,
        themeMode: LumaThemeMode,
        isPrivateMode: Boolean,
        isSystemDark: Boolean,
        disabledHosts: Set<String>,
        siteDarkModes: Map<String, SiteDarkMode> = emptyMap(),
        hasNativeDarkSupport: Boolean = false
    ): Boolean {
        if (urlOrHost.isBlank()) return false
        val lower = urlOrHost.trim().lowercase(Locale.US)
        if (!lower.startsWith("http://") && !lower.startsWith("https://")) {
            if ("://" in lower) return false
        }
        val siteMode = siteDarkModeForHost(urlOrHost, siteDarkModes, disabledHosts)
        return resolveEffectiveMode(
            urlOrHost = urlOrHost,
            siteMode = siteMode,
            themeMode = themeMode,
            isPrivateMode = isPrivateMode,
            isSystemDark = isSystemDark,
            hasNativeDarkSupport = hasNativeDarkSupport
        ) == ResolvedSiteDarkMode.SMART
    }

    fun withHostForceDarkDisabled(
        disabledHosts: Set<String>,
        urlOrHost: String,
        disabled: Boolean
    ): Set<String> {
        val key = canonicalHostKey(urlOrHost)
        if (key.isBlank()) return disabledHosts
        val normalized = disabledHosts.map { canonicalHostKey(it) }.filter { it.isNotBlank() }.toSet()
        return if (disabled) normalized + key else normalized - key
    }

    fun firstPaintBackgroundHex(
        themeMode: LumaThemeMode,
        isPrivateMode: Boolean = false,
        isSystemDark: Boolean = true
    ): String {
        if (!isDarkThemeActive(themeMode, isPrivateMode, isSystemDark)) return "#F4F6FB"
        if (isPrivateMode) return "#120A1E"
        return when (themeMode) {
            LumaThemeMode.AMOLED_BLACK -> "#000000"
            LumaThemeMode.NEBULA -> "#0F081E"
            LumaThemeMode.GALAXY -> "#090B1A"
            LumaThemeMode.PLANET_SURFACE -> "#120C14"
            LumaThemeMode.DEEP_SPACE_STATION -> "#071019"
            LumaThemeMode.AURORA_SKY -> "#061217"
            else -> "#0B0F1E"
        }
    }

    fun firstPaintBackgroundArgb(
        themeMode: LumaThemeMode,
        isPrivateMode: Boolean = false,
        isSystemDark: Boolean = true
    ): Int {
        if (!isDarkThemeActive(themeMode, isPrivateMode, isSystemDark)) return 0xFFF4F6FB.toInt()
        if (isPrivateMode) return 0xFF120A1E.toInt()
        return when (themeMode) {
            LumaThemeMode.AMOLED_BLACK -> 0xFF000000.toInt()
            LumaThemeMode.NEBULA -> 0xFF0F081E.toInt()
            LumaThemeMode.GALAXY -> 0xFF090B1A.toInt()
            LumaThemeMode.PLANET_SURFACE -> 0xFF120C14.toInt()
            LumaThemeMode.DEEP_SPACE_STATION -> 0xFF071019.toInt()
            LumaThemeMode.AURORA_SKY -> 0xFF061217.toInt()
            else -> 0xFF0B0F1E.toInt()
        }
    }
}
