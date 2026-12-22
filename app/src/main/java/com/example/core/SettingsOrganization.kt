package com.example.core

import java.util.Locale

enum class SettingsGroup(
    val id: String,
    val title: String,
    val shortSummary: String
) {
    GENERAL(
        id = "general",
        title = "General",
        shortSummary = "Search engine, exit warning, add-ons"
    ),
    APPEARANCE(
        id = "appearance",
        title = "Appearance",
        shortSummary = "Themes, dark mode, text size"
    ),
    PRIVACY_SECURITY(
        id = "privacy_security",
        title = "Privacy and Security",
        shortSummary = "Protection, DNS, WebRTC, permissions"
    ),
    MEDIA_DOWNLOADS(
        id = "media_downloads",
        title = "Media and Downloads",
        shortSummary = "Background audio, EQ, AOD, downloads"
    ),
    UPDATES_ABOUT(
        id = "updates_about",
        title = "Updates and About",
        shortSummary = "Updates, version, GeckoView engine"
    )
}

enum class SettingsSection(
    val id: String,
    val group: SettingsGroup,
    val title: String,
    val isDanger: Boolean = false
) {
    // General
    GEN_SEARCH("gen_search", SettingsGroup.GENERAL, "Search"),
    GEN_BEHAVIOUR("gen_behaviour", SettingsGroup.GENERAL, "Browser & Extensions"),
    GEN_INFO("gen_info", SettingsGroup.GENERAL, "App Behaviour (Read-only)"),

    // Appearance
    APP_THEME("app_theme", SettingsGroup.APPEARANCE, "Theme"),
    APP_DISPLAY("app_display", SettingsGroup.APPEARANCE, "Webpage Display"),
    APP_INFO("app_info", SettingsGroup.APPEARANCE, "Toolbar Behaviour (Read-only)"),
    APP_DANGER("app_danger", SettingsGroup.APPEARANCE, "Danger Zone", isDanger = true),

    // Privacy and Security
    PRIV_PROTECTION("priv_protection", SettingsGroup.PRIVACY_SECURITY, "Protection & HTTPS"),
    PRIV_NETWORK("priv_network", SettingsGroup.PRIVACY_SECURITY, "Secure DNS & Network"),
    PRIV_POPUPS("priv_popups", SettingsGroup.PRIVACY_SECURITY, "Popups & Redirects"),
    PRIV_PERMISSIONS("priv_permissions", SettingsGroup.PRIVACY_SECURITY, "Site Permissions & Controls"),
    PRIV_DANGER("priv_danger", SettingsGroup.PRIVACY_SECURITY, "Danger Zone", isDanger = true),

    // Media and Downloads
    MEDIA_PLAYBACK("media_playback", SettingsGroup.MEDIA_DOWNLOADS, "Playback"),
    MEDIA_AUDIO("media_audio", SettingsGroup.MEDIA_DOWNLOADS, "Audio Output"),
    MEDIA_DOWNLOADS_SEC("media_downloads", SettingsGroup.MEDIA_DOWNLOADS, "Downloads"),
    MEDIA_INFO("media_info", SettingsGroup.MEDIA_DOWNLOADS, "Storage Path (Read-only)"),

    // Updates and About
    UPD_ACTIONS("upd_actions", SettingsGroup.UPDATES_ABOUT, "Updates"),
    UPD_ABOUT("upd_about", SettingsGroup.UPDATES_ABOUT, "About & Engine"),
    UPD_INFO("upd_info", SettingsGroup.UPDATES_ABOUT, "Version Details (Read-only)")
}

data class SettingsItemMeta(
    val id: String,
    val group: SettingsGroup,
    val section: SettingsSection,
    val title: String,
    val description: String,
    val keywords: List<String> = emptyList(),
    val isReadOnly: Boolean = false,
    val isDestructive: Boolean = false
)

data class SettingsSearchResult(
    val item: SettingsItemMeta,
    val currentValue: String,
    val rank: Int
)

/**
 * Single source of truth for the multi-page Browser Settings hierarchy and ranked search.
 * Pure Kotlin so grouping, accuracy, and ranking can be verified in JVM unit tests.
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
            section = SettingsSection.GEN_SEARCH,
            title = "Search engine",
            description = "Default engine for address bar searches.",
            keywords = listOf("google", "duckduckgo", "brave", "startpage", "wikipedia", "query", "search", "default")
        ),
        SettingsItemMeta(
            id = "confirm_before_exit",
            group = SettingsGroup.GENERAL,
            section = SettingsSection.GEN_BEHAVIOUR,
            title = "Confirm before exiting",
            description = "Warn before closing when pressing Back on the last screen.",
            keywords = listOf("exit", "quit", "back", "warning", "accidental", "close")
        ),
        SettingsItemMeta(
            id = "firefox_addons",
            group = SettingsGroup.GENERAL,
            section = SettingsSection.GEN_BEHAVIOUR,
            title = "Firefox Add-ons",
            description = "Install and manage GeckoView extensions.",
            keywords = listOf("extensions", "addon", "add-on", "ublock", "xpi", "plugin")
        ),
        SettingsItemMeta(
            id = "homepage_startup",
            group = SettingsGroup.GENERAL,
            section = SettingsSection.GEN_INFO,
            title = "Homepage and startup",
            description = "Fixed: restores open normal tabs; new tabs open Luma New Tab.",
            keywords = listOf("home", "homepage", "startup", "restore", "tabs", "new tab", "launch"),
            isReadOnly = true
        ),
        SettingsItemMeta(
            id = "language",
            group = SettingsGroup.GENERAL,
            section = SettingsSection.GEN_INFO,
            title = "Language",
            description = "Follows your Android device language automatically.",
            keywords = listOf("locale", "region", "language", "system"),
            isReadOnly = true
        ),

        // Appearance
        SettingsItemMeta(
            id = "theme_picker",
            group = SettingsGroup.APPEARANCE,
            section = SettingsSection.APP_THEME,
            title = "Theme",
            description = "9 built-in cosmic, classic, and system themes.",
            keywords = listOf(
                "nebula", "galaxy", "planet", "planet surface", "deep space",
                "deep space station", "aurora", "aurora sky", "lunar", "lunar light",
                "amoled", "amoled black", "dynamic", "dynamic wallpaper",
                "artwork", "light", "dark", "palette", "color", "theme"
            )
        ),
        SettingsItemMeta(
            id = "text_size",
            group = SettingsGroup.APPEARANCE,
            section = SettingsSection.APP_DISPLAY,
            title = "Default text size",
            description = "Scale webpage text between 50% and 150%.",
            keywords = listOf("font", "zoom", "size", "scale", "readability", "large")
        ),
        SettingsItemMeta(
            id = "site_dark_mode",
            group = SettingsGroup.APPEARANCE,
            section = SettingsSection.APP_DISPLAY,
            title = "Dark mode behaviour",
            description = "Uses sites' native dark mode with no forced darkening.",
            keywords = listOf("dark", "forced", "native", "night", "per-site", "override")
        ),
        SettingsItemMeta(
            id = "toolbar_url_bar",
            group = SettingsGroup.APPEARANCE,
            section = SettingsSection.APP_INFO,
            title = "Toolbar and URL bar behaviour",
            description = "Fixed: bars hide on scroll; tap selects full URL.",
            keywords = listOf("toolbar", "url", "address", "hide", "scroll", "select", "bar"),
            isReadOnly = true
        ),
        SettingsItemMeta(
            id = "reset_theme_defaults",
            group = SettingsGroup.APPEARANCE,
            section = SettingsSection.APP_DANGER,
            title = "Reset theme defaults",
            description = "Restores Nebula theme, 100% text size, and clears dark overrides.",
            keywords = listOf("reset", "default", "nebula", "restore", "danger"),
            isDestructive = true
        ),

        // Privacy and Security
        SettingsItemMeta(
            id = "privacy_level",
            group = SettingsGroup.PRIVACY_SECURITY,
            section = SettingsSection.PRIV_PROTECTION,
            title = "Privacy level",
            description = "Tracker blocking, ad defense, and fingerprinting protection.",
            keywords = listOf("strict", "balanced", "tracking", "adblock", "ads", "fingerprint", "shield")
        ),
        SettingsItemMeta(
            id = "https_only",
            group = SettingsGroup.PRIVACY_SECURITY,
            section = SettingsSection.PRIV_PROTECTION,
            title = "HTTPS-Only Mode",
            description = "Upgrades HTTP to HTTPS and blocks active mixed content.",
            keywords = listOf("ssl", "tls", "secure", "http", "mixed content", "encryption")
        ),
        SettingsItemMeta(
            id = "secure_dns",
            group = SettingsGroup.PRIVACY_SECURITY,
            section = SettingsSection.PRIV_NETWORK,
            title = "Secure DNS (DoH and ECH)",
            description = "DoH-only resolver (Cloudflare, Quad9, NextDNS, Custom, or Off).",
            keywords = listOf("dns", "doh", "ech", "cloudflare", "quad9", "nextdns", "custom", "off", "resolver", "privacy")
        ),
        SettingsItemMeta(
            id = "webrtc",
            group = SettingsGroup.PRIVACY_SECURITY,
            section = SettingsSection.PRIV_NETWORK,
            title = "WebRTC (video calls)",
            description = "Off by default to prevent peer connections exposing your IP.",
            keywords = listOf("ip", "leak", "video", "call", "rtc", "peer")
        ),
        SettingsItemMeta(
            id = "popups",
            group = SettingsGroup.PRIVACY_SECURITY,
            section = SettingsSection.PRIV_POPUPS,
            title = "Popups and redirects",
            description = "Blocks script and ad popups while allowing real link taps.",
            keywords = listOf("popup", "redirect", "allow", "block", "overlay", "allowlist")
        ),
        SettingsItemMeta(
            id = "site_permissions",
            group = SettingsGroup.PRIVACY_SECURITY,
            section = SettingsSection.PRIV_PERMISSIONS,
            title = "Site permissions",
            description = "Default Ask/Allow/Block rules and remembered site decisions.",
            keywords = listOf("location", "camera", "microphone", "notifications", "permission", "ask", "allow", "block", "deny")
        ),
        SettingsItemMeta(
            id = "site_controls",
            group = SettingsGroup.PRIVACY_SECURITY,
            section = SettingsSection.PRIV_PERMISSIONS,
            title = "Per-site controls",
            description = "Cookies, tracking policy, and desktop mode per host.",
            keywords = listOf("cookies", "desktop", "tracking", "google", "youtube", "host", "site")
        ),
        SettingsItemMeta(
            id = "clear_data",
            group = SettingsGroup.PRIVACY_SECURITY,
            section = SettingsSection.PRIV_DANGER,
            title = "Clear browsing data",
            description = "Deletes history, cookies, cache, or offline site storage.",
            keywords = listOf("delete", "wipe", "clear", "history", "cookies", "cache", "storage", "danger", "remove"),
            isDestructive = true
        ),

        // Media and Downloads
        SettingsItemMeta(
            id = "background_play",
            group = SettingsGroup.MEDIA_DOWNLOADS,
            section = SettingsSection.MEDIA_PLAYBACK,
            title = "Background playback",
            description = "Keep audio playing when switching tabs or locking screen.",
            keywords = listOf("audio", "video", "youtube", "background", "screen off", "media", "playback")
        ),
        SettingsItemMeta(
            id = "crossfade",
            group = SettingsGroup.MEDIA_DOWNLOADS,
            section = SettingsSection.MEDIA_PLAYBACK,
            title = "Auto-crossfade next video",
            description = "Prefetches next track and fades audio out/in between videos.",
            keywords = listOf("fade", "crossfade", "transition", "lead", "seconds", "youtube", "playlist")
        ),
        SettingsItemMeta(
            id = "aod_vfx",
            group = SettingsGroup.MEDIA_DOWNLOADS,
            section = SettingsSection.MEDIA_PLAYBACK,
            title = "AOD VFX lock-screen visual",
            description = "Low-power ambient visual while audio plays with screen off.",
            keywords = listOf("aod", "vfx", "lock", "always on", "ambient", "visual", "screen off", "waveform")
        ),
        SettingsItemMeta(
            id = "lock_screen_vfx",
            group = SettingsGroup.MEDIA_DOWNLOADS,
            section = SettingsSection.MEDIA_PLAYBACK,
            title = "Lock screen VFX",
            description = "Shows dim ambient VFX over the lock screen during background YouTube play.",
            keywords = listOf("lock", "lock screen", "vfx", "ambient", "youtube", "background", "stars", "nebula", "waves", "equalizer")
        ),
        SettingsItemMeta(
            id = "audio_quality",
            group = SettingsGroup.MEDIA_DOWNLOADS,
            section = SettingsSection.MEDIA_AUDIO,
            title = "Audio output quality",
            description = "Max source quality, 5-band EQ (incl. Custom), loudness, spatial.",
            keywords = listOf(
                "eq", "equalizer", "flat", "bass", "vocal", "warm", "treble", "custom",
                "loudness", "boost", "spatial", "bluetooth", "speaker", "headphones", "sound", "quality", "audio"
            )
        ),
        SettingsItemMeta(
            id = "download_manager",
            group = SettingsGroup.MEDIA_DOWNLOADS,
            section = SettingsSection.MEDIA_DOWNLOADS_SEC,
            title = "Download manager",
            description = "Open active, paused, completed, and failed downloads.",
            keywords = listOf("download", "downloads", "files", "pause", "resume", "manager")
        ),
        SettingsItemMeta(
            id = "download_location",
            group = SettingsGroup.MEDIA_DOWNLOADS,
            section = SettingsSection.MEDIA_INFO,
            title = "Download location",
            description = "Fixed folder inside your device Downloads directory.",
            keywords = listOf("folder", "path", "storage", "save", "location", "directory", "download"),
            isReadOnly = true
        ),

        // Updates and About
        SettingsItemMeta(
            id = "check_updates",
            group = SettingsGroup.UPDATES_ABOUT,
            section = SettingsSection.UPD_ACTIONS,
            title = "Check for updates",
            description = "Checks direct release version.json and updates over existing data.",
            keywords = listOf("update", "updates", "release", "apk", "download", "upgrade", "version.json", "check")
        ),
        SettingsItemMeta(
            id = "update_prompt_toggle",
            group = SettingsGroup.UPDATES_ABOUT,
            section = SettingsSection.UPD_ACTIONS,
            title = "Update prompt when app opens",
            description = "Prompts once per open/resume when a newer version is available.",
            keywords = listOf("prompt", "dialog", "notify", "startup", "resume", "auto", "update", "updates")
        ),
        SettingsItemMeta(
            id = "about_app",
            group = SettingsGroup.UPDATES_ABOUT,
            section = SettingsSection.UPD_ABOUT,
            title = "About LumaBrowser",
            description = "Open full engine, version, and package details.",
            keywords = listOf("about", "info", "engine", "package", "credits", "lumabrowser")
        ),
        SettingsItemMeta(
            id = "app_version",
            group = SettingsGroup.UPDATES_ABOUT,
            section = SettingsSection.UPD_INFO,
            title = "Version",
            description = "Installed LumaBrowser version name, build code, and package ID.",
            keywords = listOf("version", "build", "versionCode", "package", "applicationid", "id"),
            isReadOnly = true
        ),
        SettingsItemMeta(
            id = "geckoview_version",
            group = SettingsGroup.UPDATES_ABOUT,
            section = SettingsSection.UPD_INFO,
            title = "GeckoView version",
            description = "Mozilla Firefox rendering engine powering LumaBrowser.",
            keywords = listOf("gecko", "geckoview", "mozilla", "firefox", "engine", "about"),
            isReadOnly = true
        )
    )

    fun itemsInGroup(group: SettingsGroup): List<SettingsItemMeta> =
        items.filter { it.group == group }

    fun itemById(id: String): SettingsItemMeta? =
        items.firstOrNull { it.id == id }

    fun sectionsInGroup(group: SettingsGroup): List<SettingsSection> =
        SettingsSection.entries.filter { it.group == group }

    private fun matchRank(
        item: SettingsItemMeta,
        tokens: List<String>,
        currentValue: String
    ): Int? {
        val titleLower = item.title.lowercase(Locale.US)
        val keywordsLower = item.keywords.map { it.lowercase(Locale.US) }
        val descLower = item.description.lowercase(Locale.US)
        val groupLower = item.group.title.lowercase(Locale.US)
        val valueLower = currentValue.lowercase(Locale.US)

        val haystack = buildString {
            append(titleLower)
            append(' ')
            append(descLower)
            append(' ')
            append(groupLower)
            append(' ')
            append(valueLower)
            append(' ')
            keywordsLower.forEach {
                append(it)
                append(' ')
            }
        }
        if (!tokens.all { haystack.contains(it) }) return null

        val fullQuery = tokens.joinToString(" ")
        return when {
            titleLower == fullQuery -> 0
            titleLower.startsWith(fullQuery) -> 1
            tokens.all { titleLower.contains(it) } -> 2
            keywordsLower.any { it == fullQuery } -> 3
            tokens.all { t -> keywordsLower.any { kw -> kw.contains(t) } } -> 4
            tokens.all { valueLower.contains(it) } -> 5
            tokens.all { descLower.contains(it) } -> 6
            else -> 7
        }
    }

    fun matchesQuery(
        item: SettingsItemMeta,
        rawQuery: String,
        currentValue: String = ""
    ): Boolean {
        val tokens = rawQuery.trim().lowercase(Locale.US)
            .split(Regex("""\s+"""))
            .filter { it.isNotEmpty() }
        if (tokens.isEmpty()) return true
        return matchRank(item, tokens, currentValue) != null
    }

    fun search(
        rawQuery: String,
        currentValuesById: Map<String, String> = emptyMap()
    ): List<SettingsSearchResult> {
        val tokens = rawQuery.trim().lowercase(Locale.US)
            .split(Regex("""\s+"""))
            .filter { it.isNotEmpty() }
        if (tokens.isEmpty()) return emptyList()

        return items.mapNotNull { item ->
            val currentValue = currentValuesById[item.id].orEmpty()
            val rank = matchRank(item, tokens, currentValue) ?: return@mapNotNull null
            SettingsSearchResult(item = item, currentValue = currentValue, rank = rank)
        }.sortedWith(
            compareBy<SettingsSearchResult> { it.rank }
                .thenBy { it.item.group.ordinal }
                .thenBy { it.item.title.lowercase(Locale.US) }
        )
    }

    fun visibleItemIds(
        rawQuery: String,
        currentValuesById: Map<String, String> = emptyMap()
    ): Set<String> {
        if (rawQuery.isBlank()) return items.mapTo(linkedSetOf()) { it.id }
        return search(rawQuery, currentValuesById).mapTo(linkedSetOf()) { it.item.id }
    }

    /**
     * Direct top-level Settings hub entries (not nested under any category sub-page).
     */
    val defaultBrowserHubItem: SettingsItemMeta = SettingsItemMeta(
        id = "default_browser",
        group = SettingsGroup.GENERAL,
        section = SettingsSection.GEN_SEARCH,
        title = "Set as default browser",
        description = "Open http and https links from other apps in LumaBrowser.",
        keywords = listOf("default", "browser", "link", "links", "role", "open", "apps", "external", "http", "https")
    )

    val tipsHubItem: SettingsItemMeta = SettingsItemMeta(
        id = "tips",
        group = SettingsGroup.UPDATES_ABOUT,
        section = SettingsSection.UPD_ABOUT,
        title = "Tips and Highlights",
        description = "Interactive guide to tab groups, privacy, audio, downloads, and more.",
        keywords = listOf("tips", "guide", "help", "tutorial", "features", "highlights", "learn", "shortcuts")
    )

    fun matchesTopLevelDefaultBrowser(rawQuery: String, currentValue: String = ""): Boolean {
        val tokens = rawQuery.trim().lowercase(Locale.US)
            .split(Regex("""\s+"""))
            .filter { it.isNotEmpty() }
        if (tokens.isEmpty()) return false
        return matchRank(defaultBrowserHubItem, tokens, currentValue) != null
    }

    fun matchesTopLevelTips(rawQuery: String): Boolean {
        val tokens = rawQuery.trim().lowercase(Locale.US)
            .split(Regex("""\s+"""))
            .filter { it.isNotEmpty() }
        if (tokens.isEmpty()) return false
        return matchRank(tipsHubItem, tokens, "15 tips") != null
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
