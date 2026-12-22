package com.example.core

import java.util.Locale

/**
 * Per-site website dark-mode options (v1.1.22):
 * - AUTO (default): uses a site's native dark theme when supported, otherwise applies
 *   smart luminance-based AMOLED dark remapping without inverting images or media.
 * - NATIVE: signals dark color preference only (no smart remap).
 * - OFF: keeps the site in its original light appearance.
 * - Legacy stored "forced" values migrate safely to AUTO.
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
        description = "Uses the site's native dark theme when available, otherwise applies AMOLED dark mode without inverting media."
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
        description = "Keeps this site in its original light appearance without changing your browser theme."
    );

    companion object {
        /**
         * Safely parses stored mode IDs. Any legacy "forced" value migrates to AUTO.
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
    NATIVE("native"),
    SMART_AMOLED("smart")
}

/**
 * Pure policy for website dark-mode resolution in v1.1.22+:
 * - Under any dark browser theme (or private mode), sites without native dark support receive
 *   smart luminance-based AMOLED dark remapping (never crude global invert/hue-rotate).
 * - Sites with native dark mode receive prefers-color-scheme: dark signaling and are never double-darkened.
 * - Light browser themes keep websites completely untouched.
 * - Per-site OFF overrides restore the site's original light appearance.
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
     * Resolves website dark-mode behavior:
     * - OFF -> OFF (original light appearance)
     * - NATIVE -> NATIVE (signals prefers-color-scheme: dark only)
     * - AUTO -> OFF when browser theme is light; NATIVE when site supports dark natively;
     *           SMART_AMOLED when browser theme is dark and site has no native dark mode.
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
            SiteDarkMode.AUTO -> when {
                !globalDark -> ResolvedSiteDarkMode.OFF
                hasNativeDarkSupport -> ResolvedSiteDarkMode.NATIVE
                else -> ResolvedSiteDarkMode.SMART_AMOLED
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
     * Returns true when the site should receive smart luminance-based AMOLED dark remapping.
     * Always returns false for light themes, per-site OFF, per-site NATIVE, or sites with native dark mode.
     */
    fun shouldApplySmartDarkToHost(
        urlOrHost: String,
        themeMode: LumaThemeMode,
        isPrivateMode: Boolean,
        isSystemDark: Boolean,
        disabledHosts: Set<String>,
        siteDarkModes: Map<String, SiteDarkMode> = emptyMap(),
        hasNativeDarkSupport: Boolean = false
    ): Boolean {
        val siteMode = siteDarkModeForHost(urlOrHost, siteDarkModes, disabledHosts)
        return resolveEffectiveMode(
            urlOrHost = urlOrHost,
            siteMode = siteMode,
            themeMode = themeMode,
            isPrivateMode = isPrivateMode,
            isSystemDark = isSystemDark,
            hasNativeDarkSupport = hasNativeDarkSupport
        ) == ResolvedSiteDarkMode.SMART_AMOLED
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
        return if (isDarkThemeActive(themeMode, isPrivateMode, isSystemDark)) "#000000" else "#F4F6FB"
    }

    fun firstPaintBackgroundArgb(
        themeMode: LumaThemeMode,
        isPrivateMode: Boolean = false,
        isSystemDark: Boolean = true
    ): Int {
        return if (isDarkThemeActive(themeMode, isPrivateMode, isSystemDark)) {
            0xFF000000.toInt()
        } else {
            0xFFF4F6FB.toInt()
        }
    }
}
