package com.example.core

import java.util.Locale

/**
 * Per-site website dark-mode options (v1.0.14):
 * - Forced darkening has been completely removed.
 * - Sites with native dark mode use their own dark styling.
 * - Sites without native dark mode remain in their original appearance.
 * - Legacy stored "forced" values migrate safely to AUTO with zero forced darkening.
 */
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
        description = "Uses the website's own dark mode when supported; otherwise keeps the site's original appearance."
    ),
    NATIVE(
        id = "native",
        label = "Native",
        shortLabel = "Native",
        description = "Signals dark color preference so websites with native dark themes use their own dark mode."
    ),
    OFF(
        id = "off",
        label = "Off",
        shortLabel = "Off",
        description = "Keeps this site in its original light preference without changing your browser theme."
    );

    companion object {
        /**
         * Safely parses stored mode IDs. Any legacy "forced" value migrates to AUTO
         * so no user setting crashes and no site is force-darkened after update.
         */
        fun fromId(id: String?): SiteDarkMode = when (id?.trim()?.lowercase(Locale.US)) {
            "native" -> NATIVE
            "off" -> OFF
            "forced" -> AUTO
            else -> AUTO
        }
    }
}

enum class ResolvedSiteDarkMode(val id: String) {
    OFF("off"),
    NATIVE("native")
}

/**
 * Pure policy for website dark-mode signaling in v1.0.14+:
 * - No forced darkening / CSS inversion / color remapping is ever applied.
 * - Native dark preference is signaled when the browser theme is dark (or user selects Native).
 * - Legacy `forceDarkDisabledHosts` and legacy `"forced"` entries migrate safely without data loss.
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
            // Subdomains inherit parent domain override (e.g. m.news.example -> news.example)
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

    /**
     * Resolves website color-scheme preference. Never returns a forced-dark mode.
     * - OFF -> OFF (original appearance / no dark preference signaled)
     * - NATIVE -> NATIVE (signals prefers-color-scheme: dark so native dark sites use their own theme)
     * - AUTO -> NATIVE when browser theme is dark (or private), otherwise OFF
     */
    fun resolveEffectiveMode(
        urlOrHost: String,
        siteMode: SiteDarkMode,
        themeMode: LumaThemeMode,
        isPrivateMode: Boolean,
        isSystemDark: Boolean,
        hasNativeDarkSupport: Boolean = false
    ): ResolvedSiteDarkMode {
        val globalDark = isDarkThemeActive(themeMode, isPrivateMode, isSystemDark)
        return when (siteMode) {
            SiteDarkMode.OFF -> ResolvedSiteDarkMode.OFF
            SiteDarkMode.NATIVE -> ResolvedSiteDarkMode.NATIVE
            SiteDarkMode.AUTO -> {
                if (globalDark || hasNativeDarkSupport && globalDark) {
                    ResolvedSiteDarkMode.NATIVE
                } else {
                    ResolvedSiteDarkMode.OFF
                }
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

    /**
     * Decodes stored overrides and migrates any legacy `"host=forced"` entries safely
     * by omitting them (which maps to AUTO -> no forced darkening).
     */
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

    /** True if the raw stored preference set still contains any legacy `"=forced"` entry. */
    fun hasLegacyForcedEntries(entries: Set<String>): Boolean =
        entries.any { it.substringAfter('=', "").equals("forced", ignoreCase = true) }

    /** Migrates a raw stored set by dropping legacy `"=forced"` entries while preserving `native` and `off`. */
    fun migrateLegacyForcedEntries(entries: Set<String>): Set<String> =
        encodeSiteDarkModes(decodeSiteDarkModes(entries))

    /** Detects native dark-mode signals from raw HTML/CSS text. */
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

    /**
     * Kept for backward compatibility; always returns false in v1.0.14+ because
     * forced website darkening has been completely removed.
     */
    fun shouldApplySmartDarkToHost(
        urlOrHost: String,
        themeMode: LumaThemeMode,
        isPrivateMode: Boolean,
        isSystemDark: Boolean,
        disabledHosts: Set<String>,
        siteDarkModes: Map<String, SiteDarkMode> = emptyMap(),
        hasNativeDarkSupport: Boolean = false
    ): Boolean = false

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
