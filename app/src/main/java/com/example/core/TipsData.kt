package com.example.core

sealed interface TipAction {
    data object OpenTabSwitcher : TipAction
    data object OpenPrivateTab : TipAction
    data object OpenDownloads : TipAction
    data object OpenSettingsHub : TipAction
    data object OpenSettingsSearch : TipAction
    data class OpenSettingsItem(val group: SettingsGroup, val itemId: String) : TipAction
}

data class BrowserTip(
    val id: String,
    val eyebrow: String,
    val title: String,
    val description: String,
    val actionLabel: String? = null,
    val action: TipAction? = null
)

object TipCatalog {

    val tips: List<BrowserTip> = listOf(
        BrowserTip(
            id = "tab_groups",
            eyebrow = "Tabs",
            title = "Chrome-style tab groups",
            description = "Organize tabs into colored, named groups with counts and collapse controls. Member tabs carry their group color.",
            actionLabel = "Try it",
            action = TipAction.OpenTabSwitcher
        ),
        BrowserTip(
            id = "private_tabs",
            eyebrow = "Privacy",
            title = "Isolated private tabs",
            description = "Private tabs keep zero history, no thumbnails, and block screenshots automatically when you switch into them.",
            actionLabel = "Open private tab",
            action = TipAction.OpenPrivateTab
        ),
        BrowserTip(
            id = "ad_blocking",
            eyebrow = "Privacy",
            title = "Built-in ad and tracker defense",
            description = "Choose Balanced or Strict protection to block trackers, ad endpoints, and fingerprinting scripts across sites.",
            actionLabel = "Try it",
            action = TipAction.OpenSettingsItem(SettingsGroup.PRIVACY_SECURITY, "privacy_level")
        ),
        BrowserTip(
            id = "popup_bypass",
            eyebrow = "Privacy",
            title = "Smart popup bypass",
            description = "Blocks unwanted script and ad popups while allowing genuine link taps. Manage exceptions per site anytime.",
            actionLabel = "Try it",
            action = TipAction.OpenSettingsItem(SettingsGroup.PRIVACY_SECURITY, "popups")
        ),
        BrowserTip(
            id = "background_play",
            eyebrow = "Media",
            title = "Background play and crossfade",
            description = "Keep video audio playing when switching tabs or locking the screen, with smooth prefetch crossfade between tracks.",
            actionLabel = "Try it",
            action = TipAction.OpenSettingsItem(SettingsGroup.MEDIA_DOWNLOADS, "background_play")
        ),
        BrowserTip(
            id = "fullscreen_gestures",
            eyebrow = "Video",
            title = "Fullscreen video gestures",
            description = "Swipe vertically in fullscreen video to adjust brightness or volume, or drag horizontally to seek smoothly. Exiting always restores orientation."
        ),
        BrowserTip(
            id = "download_manager",
            eyebrow = "Downloads",
            title = "Multi-thread download manager",
            description = "Downloads run with parallel range segments when servers support them, plus pause, resume, and retry inside Downloads/LumaBrowser.",
            actionLabel = "Try it",
            action = TipAction.OpenDownloads
        ),
        BrowserTip(
            id = "secure_dns",
            eyebrow = "Network",
            title = "Secure DNS and unblock",
            description = "DNS-over-HTTPS is enabled by default with Cloudflare, Quad9, NextDNS, or a custom DoH resolver to keep lookups encrypted.",
            actionLabel = "Try it",
            action = TipAction.OpenSettingsItem(SettingsGroup.PRIVACY_SECURITY, "secure_dns")
        ),
        BrowserTip(
            id = "themes",
            eyebrow = "Appearance",
            title = "Cosmic and classic themes",
            description = "Switch between Nebula default, Galaxy, Planet Surface, Deep Space Station, Aurora Sky, Lunar Light, AMOLED Black, and Dynamic Wallpaper.",
            actionLabel = "Try it",
            action = TipAction.OpenSettingsItem(SettingsGroup.APPEARANCE, "theme_picker")
        ),
        BrowserTip(
            id = "settings_search",
            eyebrow = "Settings",
            title = "Instant settings search",
            description = "Search from the Settings hub to match options across every category, jump straight to the right page, and highlight the setting.",
            actionLabel = "Try it",
            action = TipAction.OpenSettingsSearch
        ),
        BrowserTip(
            id = "update_prompt",
            eyebrow = "Updates",
            title = "In-app update prompts",
            description = "Checks direct release version.json on every open and resume, keeping your data when installing updates. Toggle it off anytime.",
            actionLabel = "Try it",
            action = TipAction.OpenSettingsItem(SettingsGroup.UPDATES_ABOUT, "update_prompt_toggle")
        ),
        BrowserTip(
            id = "default_browser",
            eyebrow = "General",
            title = "Set as default browser",
            description = "Open web links from other apps straight in LumaBrowser without losing existing tabs or leaking into private browsing.",
            actionLabel = "Try it",
            action = TipAction.OpenSettingsHub
        ),
        BrowserTip(
            id = "ftp_browser",
            eyebrow = "Network",
            title = "Built-in FTP and FTPS browser",
            description = "Type an ftp:// or ftps:// address in the URL bar to browse directories, sign in securely when needed, and download files directly."
        ),
        BrowserTip(
            id = "aod_vfx",
            eyebrow = "Media",
            title = "AOD VFX ambient visual",
            description = "Displays a low-power waveform visual when audio plays with the screen locked so media controls stay calm and battery-friendly.",
            actionLabel = "Try it",
            action = TipAction.OpenSettingsItem(SettingsGroup.MEDIA_DOWNLOADS, "aod_vfx")
        ),
        BrowserTip(
            id = "exit_warning",
            eyebrow = "Safety",
            title = "Accidental exit warning",
            description = "Asks for confirmation before closing LumaBrowser when you press Back on the last screen so open tabs stay safe.",
            actionLabel = "Try it",
            action = TipAction.OpenSettingsItem(SettingsGroup.GENERAL, "confirm_before_exit")
        )
    )

    /**
     * Resumes at the last seen tip sensibly: if the user already completed the deck
     * (reached the final tip), reopening starts cleanly from the first tip again.
     */
    fun initialPageFor(lastSeenIndex: Int): Int {
        if (tips.isEmpty()) return 0
        if (lastSeenIndex < 0 || lastSeenIndex >= tips.lastIndex) return 0
        return lastSeenIndex
    }
}
