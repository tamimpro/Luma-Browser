package com.example.core

import java.util.Locale

/**
 * Per-site website dark-mode options (v1.1.23):
 * - AUTO (default): uses a site's native dark theme when supported, otherwise applies
 *   safe luminance-based AMOLED dark remapping, and automatically falls back to Original
 *   if the contrast safety gate detects unreadable output.
 * - NATIVE: signals dark color preference only (no smart remap).
 * - AMOLED: explicitly applies smart luminance-based AMOLED remapping (still protecting
 *   media, photos, canvas, QR codes, charts, and vivid buttons).
 * - OFF: keeps the site in its original website appearance.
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
        description = "Uses native dark when supported, safe AMOLED remap when readable, or Original if remap would be unclear."
    ),
    NATIVE(
        id = "native",
        label = "Native dark",
        shortLabel = "Native",
        description = "Calls the website's own native dark theme only without applying AMOLED remapping."
    ),
    AMOLED(
        id = "amoled",
        label = "AMOLED remap",
        shortLabel = "AMOLED",
        description = "Applies smart luminance-based AMOLED dark remapping while protecting media, icons, charts, and vivid buttons."
    ),
    OFF(
        id = "off",
        label = "Original",
        shortLabel = "Original",
        description = "Keeps this site in its original appearance without changing your browser theme."
    );

    companion object {
        /**
         * Safely parses stored mode IDs. Legacy "forced" values migrate to AUTO.
         */
        fun fromId(id: String?): SiteDarkMode = when (id?.trim()?.lowercase(Locale.US)) {
            "native" -> NATIVE
            "amoled", "smart" -> AMOLED
            "off", "original" -> OFF
            "forced" -> AUTO
            else -> AUTO
        }
    }
}

enum class ResolvedSiteDarkMode(val id: String) {
    OFF("off"),
    NATIVE("native"),
    SMART_AMOLED("smart"),
    ORIGINAL_FALLBACK("original_fallback")
}

/**
 * Live page-reported dark-mode telemetry from dark_mode.js so Site Controls shows honest
 * observed page state rather than assuming dark mode succeeded.
 */
data class SiteDarkStatusReport(
    val host: String,
    val effectiveMode: String,
    val hasNativeDark: Boolean,
    val matchMediaDark: Boolean,
    val documentColorScheme: String = "",
    val fallbackReason: String = "",
    val contrastPassRate: Double = -1.0
)

/**
 * Pure policy for website dark-mode resolution in v1.1.23+:
 * - Under any dark browser theme (or private mode), native-dark sites receive dark
 *   color-scheme signaling (Failure Mode A) and unsupported sites receive careful smart
 *   AMOLED remapping with a contrast safety gate and Original fallback (Failure Mode B).
 * - Light browser themes remove all remap cleanly and restore original/native light.
 * - Per-site Original (OFF), Native dark, and AMOLED remap choices win over Auto.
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

    /**
     * In Firefox/Gecko, privacy.resistFingerprinting forces prefers-color-scheme to light
     * to reduce browser fingerprint surface.
     */
    fun isRfpLimitingPrefersColorScheme(privacyLevel: PrivacyLevel): Boolean =
        privacyLevel == PrivacyLevel.STRICT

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
     * - OFF -> OFF (original website appearance)
     * - NATIVE -> NATIVE (signals prefers-color-scheme: dark only)
     * - AMOLED -> SMART_AMOLED when browser theme is dark (explicit user choice)
     * - AUTO -> OFF when browser theme is light; NATIVE when site supports dark natively;
     *           ORIGINAL_FALLBACK when readability gate marked the site unsafe;
     *           SMART_AMOLED otherwise.
     */
    fun resolveEffectiveMode(
        urlOrHost: String,
        siteMode: SiteDarkMode,
        themeMode: LumaThemeMode,
        isPrivateMode: Boolean,
        isSystemDark: Boolean,
        hasNativeDarkSupport: Boolean = false,
        learnedOriginalFallback: Boolean = false
    ): ResolvedSiteDarkMode {
        val globalDark = isDarkThemeActive(themeMode, isPrivateMode, isSystemDark)
        return when (siteMode) {
            SiteDarkMode.OFF -> ResolvedSiteDarkMode.OFF
            SiteDarkMode.NATIVE -> ResolvedSiteDarkMode.NATIVE
            SiteDarkMode.AMOLED -> if (globalDark) ResolvedSiteDarkMode.SMART_AMOLED else ResolvedSiteDarkMode.OFF
            SiteDarkMode.AUTO -> when {
                !globalDark -> ResolvedSiteDarkMode.OFF
                hasNativeDarkSupport -> ResolvedSiteDarkMode.NATIVE
                learnedOriginalFallback -> ResolvedSiteDarkMode.ORIGINAL_FALLBACK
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
     * Decodes stored overrides and migrates legacy `"host=forced"` entries safely to AUTO.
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

    /** Migrates a raw stored set by dropping legacy `"=forced"` entries while preserving overrides. */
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
     */
    fun shouldApplySmartDarkToHost(
        urlOrHost: String,
        themeMode: LumaThemeMode,
        isPrivateMode: Boolean,
        isSystemDark: Boolean,
        disabledHosts: Set<String>,
        siteDarkModes: Map<String, SiteDarkMode> = emptyMap(),
        hasNativeDarkSupport: Boolean = false,
        learnedOriginalFallback: Boolean = false
    ): Boolean {
        val siteMode = siteDarkModeForHost(urlOrHost, siteDarkModes, disabledHosts)
        return resolveEffectiveMode(
            urlOrHost = urlOrHost,
            siteMode = siteMode,
            themeMode = themeMode,
            isPrivateMode = isPrivateMode,
            isSystemDark = isSystemDark,
            hasNativeDarkSupport = hasNativeDarkSupport,
            learnedOriginalFallback = learnedOriginalFallback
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

    /** True if the site (or parent domain) previously triggered an automatic safety fallback to Original. */
    fun isLearnedFallbackHost(
        urlOrHost: String,
        learnedFallbackHosts: Set<String>
    ): Boolean {
        if (learnedFallbackHosts.isEmpty()) return false
        val raw = GoogleDomainPolicy.normalizeHost(urlOrHost)
        val canon = canonicalHostKey(urlOrHost)
        if (raw.isBlank() && canon.isBlank()) return false
        return learnedFallbackHosts.any { entry ->
            val clean = canonicalHostKey(entry)
            clean.isNotBlank() && (clean == canon || clean == raw || canon.endsWith(".$clean"))
        }
    }

    /** Adds or removes a canonical host from the persisted learned fallback set (capped at 200 entries). */
    fun withLearnedFallbackHost(
        current: Set<String>,
        urlOrHost: String,
        add: Boolean
    ): Set<String> {
        val key = canonicalHostKey(urlOrHost)
        if (key.isBlank()) return current
        val normalized = current.map { canonicalHostKey(it) }.filter { it.isNotBlank() }
        return if (add) {
            (normalized + key).distinct().takeLast(200).toSet()
        } else {
            normalized.filterNot { it == key }.toSet()
        }
    }

    /**
     * Observable user-facing label describing the effective website dark-mode state.
     * Uses live page-reported telemetry when available for the active host.
     */
    fun effectiveStatusLabel(
        urlOrHost: String,
        siteMode: SiteDarkMode,
        themeMode: LumaThemeMode,
        isPrivateMode: Boolean = false,
        isSystemDark: Boolean = true,
        hasNativeDarkSupport: Boolean = false,
        statusReport: SiteDarkStatusReport? = null
    ): String {
        val globalDark = isDarkThemeActive(themeMode, isPrivateMode, isSystemDark)
        if (siteMode == SiteDarkMode.OFF) return "Off for this site"
        if (siteMode == SiteDarkMode.NATIVE) return "Native dark"
        if (!globalDark) return "Off (light theme)"
        if (statusReport != null) {
            return when (statusReport.effectiveMode) {
                "native" -> "Native dark"
                "smart" -> "AMOLED remap"
                "original_fallback" -> "Original (safety fallback)"
                "off" -> "Original"
                else -> if (siteMode == SiteDarkMode.AMOLED) "AMOLED remap" else if (hasNativeDarkSupport) "Native dark" else "AMOLED remap"
            }
        }
        return when {
            siteMode == SiteDarkMode.AMOLED -> "AMOLED remap"
            hasNativeDarkSupport -> "Native dark"
            else -> "AMOLED remap"
        }
    }

    /** Short badge summary for the Appearance Settings row. */
    fun settingsModeBadge(
        themeMode: LumaThemeMode,
        isSystemDark: Boolean = true
    ): String = if (isDarkThemeActive(themeMode, isPrivateMode = false, isSystemDark = isSystemDark)) {
        "Native / AMOLED"
    } else {
        "Off (light theme)"
    }

    /** Clear description for the Appearance Settings row reflecting the active browser theme. */
    fun settingsModeDescription(
        themeMode: LumaThemeMode,
        isSystemDark: Boolean = true,
        privacyLevel: PrivacyLevel = PrivacyLevel.BALANCED
    ): String = if (isDarkThemeActive(themeMode, isPrivateMode = false, isSystemDark = isSystemDark)) {
        val rfpNote = if (isRfpLimitingPrefersColorScheme(privacyLevel)) {
            " Note: Strict privacy limits prefers-color-scheme on websites, so AMOLED remap handles most sites."
        } else {
            ""
        }
        "Active for ${themeMode.displayName}: calls native dark when supported, applies safe AMOLED remap when readable, or falls back to Original if contrast fails. Override any site from the lock menu.$rfpNote"
    } else {
        "Off because ${themeMode.displayName} is a light theme. Switch to Nebula or any dark theme to darken websites automatically."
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
