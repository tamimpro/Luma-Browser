package com.example.core

import java.util.Locale

/**
 * Pure policy for Dark Theme website rendering:
 * - Native dark (`prefers-color-scheme: dark`) is signaled first for all dark themes.
 * - Smart forced dark applies to light websites unless the user opted that host out.
 * - Turning forced dark off for one site never alters global theme mode.
 * - Light theme keeps websites in their natural light appearance.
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
        disabledHosts: Set<String>
    ): Boolean {
        if (!isDarkThemeActive(themeMode, isPrivateMode, isSystemDark)) return false
        if (urlOrHost.isBlank()) return false
        val lower = urlOrHost.trim().lowercase(Locale.US)
        if (!lower.startsWith("http://") && !lower.startsWith("https://")) {
            // Bare host checks in unit tests or host lookups
            if ("://" in lower) return false
        }
        return !isForceDarkDisabledForHost(urlOrHost, disabledHosts)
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
