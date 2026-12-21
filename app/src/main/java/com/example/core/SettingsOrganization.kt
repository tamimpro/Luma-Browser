package com.example.core

import java.util.Locale

enum class SettingsGroup(
    val id: String,
    val title: String,
    val chipLabel: String
) {
    GENERAL("general", "General", "General"),
    APPEARANCE("appearance", "Appearance", "Appearance"),
    PRIVACY_SECURITY("privacy_security", "Privacy and Security", "Privacy"),
    MEDIA_DOWNLOADS("media_downloads", "Media and Downloads", "Media"),
    UPDATES_ABOUT("updates_about", "Updates and About", "Updates")
}

data class SettingsItemMeta(
    val id: String,
    val group: SettingsGroup,
    val title: String,
    val description: String,
    val keywords: List<String> = emptyList(),
    val isDestructive: Boolean = false
)

/**
 * Single source of truth for the organized Browser Settings hierarchy and live search matching.
 * Pure Kotlin so all grouping, labeling, and search logic can be verified in JVM unit tests.
 */
object SettingsCatalog {

    const val DOWNLOAD_LOCATION_DISPLAY = "Downloads/LumaBrowser"
    const val HOMEPAGE_DISPLAY = "Luma New Tab"
    const val STARTUP_DISPLAY = "Restore open tabs"
    const val TOOLBAR_BEHAVIOR_DISPLAY = "Auto-hide on scroll"
    const val URL_BAR_BEHAVIOR_DISPLAY = "Tap selects full URL"
    const val LANGUAGE_DISPLAY = "System language"

    val items: List<SettingsItemMeta> = listOf(
        // General
        SettingsItemMeta(
            id = "search_engine",
            group = SettingsGroup.GENERAL,
            title = "Search engine",
            description = "Default engine used when searching from the address bar.",
            keywords = listOf("google", "duckduckgo", "brave", "bing", "ecosia", "query", "search")
        ),
        SettingsItemMeta(
            id = "homepage_startup",
            group = SettingsGroup.GENERAL,
            title = "Homepage and startup",
            description = "Opens your saved tabs on launch and Luma New Tab for new tabs.",
            keywords = listOf("home", "homepage", "startup", "restore", "tabs", "new tab", "launch")
        ),
        SettingsItemMeta(
            id = "language",
            group = SettingsGroup.GENERAL,
            title = "Language",
            description = "Uses your Android device language for browser menus and prompts.",
            keywords = listOf("locale", "region", "translate", "language")
        ),
        SettingsItemMeta(
            id = "confirm_before_exit",
            group = SettingsGroup.GENERAL,
            title = "Confirm before exiting",
            description = "Show a warning before closing when pressing Back on the last screen.",
            keywords = listOf("exit", "quit", "back", "warning", "accidental", "close")
        ),
        SettingsItemMeta(
            id = "firefox_addons",
            group = SettingsGroup.GENERAL,
            title = "Firefox Add-ons",
            description = "Install and manage GeckoView browser extensions such as uBlock Origin.",
            keywords = listOf("extensions", "addon", "add-on", "ublock", "xpi", "plugin")
        ),

        // Appearance
        SettingsItemMeta(
            id = "theme_picker",
            group = SettingsGroup.APPEARANCE,
            title = "Theme",
            description = "Choose Nebula cosmic artwork or classic and system color palettes.",
            keywords = listOf("nebula", "cosmos", "aurora", "light", "dark", "amoled", "dynamic", "wallpaper", "color")
        ),
        SettingsItemMeta(
            id = "site_dark_mode",
            group = SettingsGroup.APPEARANCE,
            title = "Dark mode behaviour",
            description = "Uses each website's native dark mode with no forced darkening.",
            keywords = listOf("dark", "forced", "native", "night", "per-site", "override")
        ),
        SettingsItemMeta(
            id = "text_size",
            group = SettingsGroup.APPEARANCE,
            title = "Default text size",
            description = "Scale webpage text between 50% and 150%.",
            keywords = listOf("font", "zoom", "size", "scale", "readability", "large")
        ),
        SettingsItemMeta(
            id = "toolbar_url_bar",
            group = SettingsGroup.APPEARANCE,
            title = "Toolbar and URL bar behaviour",
            description = "Bars hide smoothly on scroll and tapping the address bar selects the full URL.",
            keywords = listOf("toolbar", "url", "address", "hide", "scroll", "select", "bar")
        ),
        SettingsItemMeta(
            id = "reset_theme_defaults",
            group = SettingsGroup.APPEARANCE,
            title = "Reset theme defaults",
            description = "Restore Nebula theme, 100% text size, and clear per-site dark overrides.",
            keywords = listOf("reset", "default", "nebula", "restore"),
            isDestructive = true
        ),

        // Privacy and Security
        SettingsItemMeta(
            id = "privacy_level",
            group = SettingsGroup.PRIVACY_SECURITY,
            title = "Privacy level",
            description = "Control tracker blocking, ad protection, and fingerprinting defenses.",
            keywords = listOf("strict", "balanced", "tracking", "adblock", "ads", "fingerprint", "shield")
        ),
        SettingsItemMeta(
            id = "https_only",
            group = SettingsGroup.PRIVACY_SECURITY,
            title = "HTTPS-Only Mode",
            description = "Upgrades HTTP links to HTTPS and blocks active mixed content.",
            keywords = listOf("ssl", "tls", "secure", "http", "mixed content", "encryption")
        ),
        SettingsItemMeta(
            id = "secure_dns",
            group = SettingsGroup.PRIVACY_SECURITY,
            title = "Secure DNS (DoH and ECH)",
            description = "DNS-over-HTTPS with IP bootstrap and Encrypted Client Hello when supported.",
            keywords = listOf("dns", "doh", "ech", "cloudflare", "quad9", "adguard", "custom", "privacy")
        ),
        SettingsItemMeta(
            id = "webrtc",
            group = SettingsGroup.PRIVACY_SECURITY,
            title = "WebRTC (video calls)",
            description = "Off by default to avoid exposing local IP addresses through peer connections.",
            keywords = listOf("ip", "leak", "video", "call", "rtc", "peer")
        ),
        SettingsItemMeta(
            id = "popups",
            group = SettingsGroup.PRIVACY_SECURITY,
            title = "Popups and redirects",
            description = "Block script and ad popups while allowing real link taps and logins.",
            keywords = listOf("popup", "redirect", "allow", "block", "overlay")
        ),
        SettingsItemMeta(
            id = "site_permissions",
            group = SettingsGroup.PRIVACY_SECURITY,
            title = "Site permissions",
            description = "Default ask/allow/block policies and remembered per-site decisions.",
            keywords = listOf("location", "camera", "microphone", "notifications", "permission", "allow", "deny")
        ),
        SettingsItemMeta(
            id = "site_controls",
            group = SettingsGroup.PRIVACY_SECURITY,
            title = "Per-site controls",
            description = "Override cookies, tracking protection, and desktop mode for specific hosts.",
            keywords = listOf("cookies", "desktop", "tracking", "google", "youtube", "host", "site")
        ),
        SettingsItemMeta(
            id = "clear_data",
            group = SettingsGroup.PRIVACY_SECURITY,
            title = "Clear browsing data",
            description = "Permanently remove history, cookies, cache, or offline site storage.",
            keywords = listOf("delete", "wipe", "clear", "history", "cookies", "cache", "storage", "danger"),
            isDestructive = true
        ),

        // Media and Downloads
        SettingsItemMeta(
            id = "background_play",
            group = SettingsGroup.MEDIA_DOWNLOADS,
            title = "Background playback",
            description = "Keep audio and video playing when switching tabs or locking the screen.",
            keywords = listOf("audio", "video", "youtube", "background", "screen off", "media")
        ),
        SettingsItemMeta(
            id = "crossfade",
            group = SettingsGroup.MEDIA_DOWNLOADS,
            title = "Auto-crossfade next video",
            description = "Prefetch the next YouTube track and fade audio smoothly across transitions.",
            keywords = listOf("fade", "crossfade", "transition", "lead", "seconds", "youtube", "playlist")
        ),
        SettingsItemMeta(
            id = "audio_quality",
            group = SettingsGroup.MEDIA_DOWNLOADS,
            title = "Audio output quality",
            description = "Source quality preference, 5-band equalizer, loudness boost, and spatial audio.",
            keywords = listOf("eq", "equalizer", "loudness", "boost", "spatial", "bluetooth", "speaker", "headphones", "sound", "quality")
        ),
        SettingsItemMeta(
            id = "aod_vfx",
            group = SettingsGroup.MEDIA_DOWNLOADS,
            title = "AOD VFX lock-screen visual",
            description = "Ambient audio visualization shown on the lock screen during background playback.",
            keywords = listOf("aod", "vfx", "lock", "ambient", "visual", "screen off", "waveform")
        ),
        SettingsItemMeta(
            id = "download_manager",
            group = SettingsGroup.MEDIA_DOWNLOADS,
            title = "Download manager",
            description = "View active, paused, completed, and failed downloads.",
            keywords = listOf("download", "downloads", "files", "pause", "resume", "manager")
        ),
        SettingsItemMeta(
            id = "download_location",
            group = SettingsGroup.MEDIA_DOWNLOADS,
            title = "Download location",
            description = "Completed files are saved to your device Downloads folder.",
            keywords = listOf("folder", "path", "storage", "save", "location", "directory")
        ),

        // Updates and About
        SettingsItemMeta(
            id = "check_updates",
            group = SettingsGroup.UPDATES_ABOUT,
            title = "Check for updates",
            description = "Checks the latest direct release version.json and installs over existing data.",
            keywords = listOf("update", "release", "apk", "download", "upgrade", "version.json")
        ),
        SettingsItemMeta(
            id = "update_prompt_toggle",
            group = SettingsGroup.UPDATES_ABOUT,
            title = "Update prompt when app opens",
            description = "Check direct version.json on launch and resume, prompting at most once per open.",
            keywords = listOf("prompt", "dialog", "notify", "startup", "resume", "auto", "update")
        ),
        SettingsItemMeta(
            id = "app_version",
            group = SettingsGroup.UPDATES_ABOUT,
            title = "Version",
            description = "Installed LumaBrowser version name and version code.",
            keywords = listOf("version", "build", "versionCode", "package", "id")
        ),
        SettingsItemMeta(
            id = "geckoview_version",
            group = SettingsGroup.UPDATES_ABOUT,
            title = "GeckoView version",
            description = "Mozilla Firefox rendering engine powering LumaBrowser.",
            keywords = listOf("gecko", "geckoview", "mozilla", "firefox", "engine", "about")
        ),
        SettingsItemMeta(
            id = "about_app",
            group = SettingsGroup.UPDATES_ABOUT,
            title = "About LumaBrowser",
            description = "View full engine details, version information, and package ID.",
            keywords = listOf("about", "info", "engine", "package", "credits")
        )
    )

    fun itemsInGroup(group: SettingsGroup): List<SettingsItemMeta> =
        items.filter { it.group == group }

    fun matchesQuery(
        item: SettingsItemMeta,
        rawQuery: String,
        currentValue: String = ""
    ): Boolean {
        val tokens = rawQuery.trim().lowercase(Locale.US)
            .split(Regex("""\s+"""))
            .filter { it.isNotEmpty() }
        if (tokens.isEmpty()) return true
        val haystack = buildString {
            append(item.title)
            append(' ')
            append(item.description)
            append(' ')
            append(item.group.title)
            append(' ')
            append(currentValue)
            append(' ')
            item.keywords.forEach {
                append(it)
                append(' ')
            }
        }.lowercase(Locale.US)
        return tokens.all { haystack.contains(it) }
    }

    fun visibleItemIds(
        rawQuery: String,
        currentValuesById: Map<String, String> = emptyMap()
    ): Set<String> {
        if (rawQuery.isBlank()) return items.mapTo(linkedSetOf()) { it.id }
        return items.filter { item ->
            matchesQuery(item, rawQuery, currentValuesById[item.id].orEmpty())
        }.mapTo(linkedSetOf()) { it.id }
    }

    fun visibleGroups(
        rawQuery: String,
        currentValuesById: Map<String, String> = emptyMap()
    ): List<SettingsGroup> {
        val visible = visibleItemIds(rawQuery, currentValuesById)
        return SettingsGroup.entries.filter { group ->
            items.any { it.group == group && it.id in visible }
        }
    }
}
