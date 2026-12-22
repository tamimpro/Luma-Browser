package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ExitToApp
import androidx.compose.material.icons.rounded.Contrast
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.FormatSize
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.WebAsset
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.core.BrowserSettings
import com.example.core.DarkWebsitePolicy
import com.example.core.LumaThemeMode
import com.example.core.SearchEngine
import com.example.core.SettingsCatalog
import com.example.core.SettingsSection
import com.example.core.SiteDarkMode
import com.example.ui.theme.LumaSpace
import com.example.update.AppUpdateState
import kotlin.math.roundToInt

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun GeneralSettingsPage(
    settings: BrowserSettings,
    listState: LazyListState,
    highlightItemId: String?,
    onSelectSearchEngine: (SearchEngine) -> Unit,
    onSetConfirmBeforeExit: (Boolean) -> Unit,
    onOpenAddons: () -> Unit,
    installedWebAppsCount: Int = 0,
    onOpenInstalledWebApps: () -> Unit = {}
) {
    LaunchedEffect(highlightItemId) {
        val index = when (highlightItemId) {
            "search_engine" -> 1
            "confirm_before_exit" -> 3
            "firefox_addons" -> 4
            "installed_web_apps" -> 5
            "homepage_startup" -> 7
            "language" -> 8
            else -> null
        }
        if (index != null) listState.animateScrollToItem(index)
    }

    LazyColumn(
        state = listState,
        contentPadding = PaddingValues(horizontal = LumaSpace.lg, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier
            .fillMaxSize()
            .widthIn(max = 760.dp)
            .clipToBounds()
            .testTag("settings_subpage_general")
    ) {
        stickyHeader(key = "hdr_gen_search") {
            SettingsStickySectionHeader(title = SettingsSection.GEN_SEARCH.title)
        }
        item(key = "search_engine") {
            SettingsCardContainer(
                highlighted = highlightItemId == "search_engine",
                tag = "settings_item_search_engine"
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SettingsIconBox(icon = Icons.Rounded.Search, boxSize = 36.dp, iconSize = 19.dp)
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Search engine",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Default engine for address bar searches.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.78f)
                        )
                    }
                    SettingsValueBadge(settings.searchEngine.displayName)
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
                SearchEngine.entries.forEach { engine ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 50.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { onSelectSearchEngine(engine) }
                            .padding(horizontal = 4.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = settings.searchEngine == engine,
                            onClick = { onSelectSearchEngine(engine) }
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = engine.displayName,
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = engine.hostHint,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.68f)
                            )
                        }
                    }
                }
            }
        }

        stickyHeader(key = "hdr_gen_behaviour") {
            SettingsStickySectionHeader(title = SettingsSection.GEN_BEHAVIOUR.title)
        }
        item(key = "confirm_before_exit") {
            SettingsCardContainer(
                highlighted = highlightItemId == "confirm_before_exit",
                tag = "settings_item_confirm_before_exit"
            ) {
                SettingsToggleRow(
                    icon = Icons.AutoMirrored.Rounded.ExitToApp,
                    title = "Confirm before exiting",
                    description = "Warn before closing when pressing Back with nothing left to go back to.",
                    checked = settings.confirmBeforeExit,
                    switchTag = "confirm_before_exit_switch",
                    onCheckedChange = onSetConfirmBeforeExit
                )
            }
        }
        item(key = "firefox_addons") {
            SettingsCardContainer(
                highlighted = highlightItemId == "firefox_addons",
                tag = "settings_item_firefox_addons"
            ) {
                SettingsNavRow(
                    icon = Icons.Rounded.Extension,
                    title = "Firefox Add-ons",
                    subtitle = "Install and manage GeckoView extensions",
                    tag = "open_addons_button",
                    onClick = onOpenAddons
                )
            }
        }
        item(key = "installed_web_apps") {
            SettingsCardContainer(
                highlighted = highlightItemId == "installed_web_apps",
                tag = "settings_item_installed_web_apps"
            ) {
                SettingsNavRow(
                    icon = Icons.Rounded.WebAsset,
                    title = "Installed web apps",
                    subtitle = if (installedWebAppsCount == 0) {
                        "Manage standalone Home screen shortcuts"
                    } else {
                        "$installedWebAppsCount saved"
                    },
                    tag = "open_installed_webapps_button",
                    onClick = onOpenInstalledWebApps
                )
            }
        }

        stickyHeader(key = "hdr_gen_info") {
            SettingsStickySectionHeader(title = SettingsSection.GEN_INFO.title)
        }
        item(key = "homepage_startup") {
            SettingsCardContainer(
                highlighted = highlightItemId == "homepage_startup",
                tag = "settings_item_homepage_startup"
            ) {
                SettingsInfoRow(
                    icon = Icons.Rounded.Home,
                    title = "Homepage and startup",
                    description = "Restores open normal tabs on launch; new tabs open Luma New Tab.",
                    valueText = "${SettingsCatalog.HOMEPAGE_DISPLAY} | ${SettingsCatalog.STARTUP_DISPLAY}"
                )
            }
        }
        item(key = "language") {
            SettingsCardContainer(
                highlighted = highlightItemId == "language",
                tag = "settings_item_language"
            ) {
                SettingsInfoRow(
                    icon = Icons.Rounded.Language,
                    title = "Language",
                    description = "Uses your Android device language for menus and prompts.",
                    valueText = SettingsCatalog.LANGUAGE_DISPLAY
                )
            }
        }

        item(key = "gen_bottom_spacer") {
            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun AppearanceSettingsPage(
    settings: BrowserSettings,
    siteDarkOverrides: List<Map.Entry<String, SiteDarkMode>>,
    listState: LazyListState,
    highlightItemId: String?,
    onSelectTheme: (LumaThemeMode) -> Unit,
    onSetTextZoom: (Int) -> Unit,
    onSetSiteDarkMode: (host: String, mode: SiteDarkMode) -> Unit,
    onToggleSiteForceDark: (host: String, disabled: Boolean) -> Unit,
    onRequestResetThemeDefaults: () -> Unit
) {
    val clampedZoom = settings.defaultTextZoomPercent.coerceIn(50, 150)

    LaunchedEffect(highlightItemId) {
        val index = when (highlightItemId) {
            "theme_picker" -> 1
            "text_size" -> 3
            "site_dark_mode" -> 4
            "toolbar_url_bar" -> 6
            "reset_theme_defaults" -> 8
            else -> null
        }
        if (index != null) listState.animateScrollToItem(index)
    }

    LazyColumn(
        state = listState,
        contentPadding = PaddingValues(horizontal = LumaSpace.lg, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier
            .fillMaxSize()
            .widthIn(max = 760.dp)
            .clipToBounds()
            .testTag("settings_subpage_appearance")
    ) {
        stickyHeader(key = "hdr_app_theme") {
            SettingsStickySectionHeader(title = SettingsSection.APP_THEME.title)
        }
        item(key = "theme_picker") {
            val artworkThemes = remember { LumaThemeMode.entries.filter { it.hasArtwork } }
            val classicThemes = remember { LumaThemeMode.entries.filter { !it.hasArtwork } }
            SettingsCardContainer(
                highlighted = highlightItemId == "theme_picker",
                tag = "settings_item_theme_picker"
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SettingsIconBox(icon = Icons.Rounded.Palette, boxSize = 36.dp, iconSize = 19.dp)
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Theme",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "9 built-in themes. Default is Nebula (no custom theme editor).",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.78f)
                        )
                    }
                    SettingsValueBadge(settings.themeMode.displayName)
                }
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "Cosmic artwork",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
                ThemePreviewGrid(
                    modes = artworkThemes,
                    selectedMode = settings.themeMode,
                    onSelectTheme = onSelectTheme
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Classic & system",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
                ThemePreviewGrid(
                    modes = classicThemes,
                    selectedMode = settings.themeMode,
                    onSelectTheme = onSelectTheme
                )
            }
        }

        stickyHeader(key = "hdr_app_display") {
            SettingsStickySectionHeader(title = SettingsSection.APP_DISPLAY.title)
        }
        item(key = "text_size") {
            SettingsCardContainer(
                highlighted = highlightItemId == "text_size",
                tag = "settings_item_text_size"
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SettingsIconBox(icon = Icons.Rounded.FormatSize, boxSize = 36.dp, iconSize = 19.dp)
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Default text size",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Scales webpage text across tabs.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.78f)
                        )
                    }
                    SettingsValueBadge(
                        if (clampedZoom == 100) "100%" else "$clampedZoom%"
                    )
                }
                Slider(
                    value = clampedZoom.toFloat(),
                    onValueChange = { onSetTextZoom(((it / 10f).roundToInt() * 10).coerceIn(50, 150)) },
                    valueRange = 50f..150f,
                    steps = 9,
                    modifier = Modifier.testTag("text_size_slider")
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("50%", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (clampedZoom != 100) {
                        TextButton(
                            onClick = { onSetTextZoom(100) },
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Text("Reset to 100%")
                        }
                    } else {
                        Text("100% (Default)", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                    }
                    Text("150%", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        item(key = "site_dark_mode") {
            SettingsCardContainer(
                highlighted = highlightItemId == "site_dark_mode",
                tag = "settings_item_site_dark_mode"
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SettingsIconBox(icon = Icons.Rounded.Contrast, boxSize = 36.dp, iconSize = 19.dp)
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Dark mode behaviour",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = DarkWebsitePolicy.settingsModeDescription(
                                themeMode = settings.themeMode,
                                isSystemDark = isSystemInDarkTheme(),
                                privacyLevel = settings.privacyLevel
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.78f)
                        )
                    }
                    SettingsValueBadge(
                        DarkWebsitePolicy.settingsModeBadge(
                            themeMode = settings.themeMode,
                            isSystemDark = isSystemInDarkTheme()
                        )
                    )
                }
                if (siteDarkOverrides.isNotEmpty()) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
                    Text(
                        text = "Per-site dark mode overrides (${siteDarkOverrides.size})",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                    siteDarkOverrides.forEach { (host, mode) ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = host,
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = mode.label,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            TextButton(
                                onClick = {
                                    onSetSiteDarkMode(host, SiteDarkMode.AUTO)
                                    onToggleSiteForceDark(host, false)
                                },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("reset_site_dark_mode_$host")
                            ) {
                                Text("Reset")
                            }
                        }
                    }
                }
            }
        }

        stickyHeader(key = "hdr_app_info") {
            SettingsStickySectionHeader(title = SettingsSection.APP_INFO.title)
        }
        item(key = "toolbar_url_bar") {
            SettingsCardContainer(
                highlighted = highlightItemId == "toolbar_url_bar",
                tag = "settings_item_toolbar_url_bar"
            ) {
                SettingsInfoRow(
                    icon = Icons.Rounded.WebAsset,
                    title = "Toolbar and URL bar behaviour",
                    description = "Bars hide smoothly on scroll; tapping the address bar selects the full URL.",
                    valueText = "${SettingsCatalog.TOOLBAR_BEHAVIOR_DISPLAY} | ${SettingsCatalog.URL_BAR_BEHAVIOR_DISPLAY}"
                )
            }
        }

        stickyHeader(key = "hdr_app_danger") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.background)
            ) {
                Spacer(modifier = Modifier.height(6.dp))
                SettingsStickySectionHeader(
                    title = SettingsSection.APP_DANGER.title,
                    isDanger = true
                )
            }
        }
        item(key = "reset_theme_defaults") {
            SettingsCardContainer(
                highlighted = highlightItemId == "reset_theme_defaults",
                isDanger = true,
                tag = "settings_item_reset_theme_defaults"
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    SettingsIconBox(
                        icon = Icons.Rounded.RestartAlt,
                        tint = MaterialTheme.colorScheme.error,
                        boxSize = 36.dp,
                        iconSize = 19.dp
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Reset theme defaults",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.error
                        )
                        Text(
                            text = "Restores Nebula theme, resets text size to 100%, and clears per-site dark mode overrides.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.78f)
                        )
                    }
                }
                OutlinedButton(
                    onClick = onRequestResetThemeDefaults,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.7f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("reset_theme_defaults_button")
                ) {
                    Text(
                        text = "Reset theme defaults (Nebula)",
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        }

        item(key = "app_bottom_spacer") {
            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun UpdatesAboutSettingsPage(
    settings: BrowserSettings,
    updateState: AppUpdateState,
    updateValueText: String,
    geckoVersion: String,
    listState: LazyListState,
    highlightItemId: String?,
    onCheckForUpdates: () -> Unit,
    onSetEntryUpdatePrompts: (Boolean) -> Unit,
    onOpenAbout: () -> Unit
) {
    LaunchedEffect(highlightItemId) {
        val index = when (highlightItemId) {
            "check_updates" -> 1
            "update_prompt_toggle" -> 2
            "about_app" -> 4
            "app_version" -> 6
            "geckoview_version" -> 7
            else -> null
        }
        if (index != null) listState.animateScrollToItem(index)
    }

    LazyColumn(
        state = listState,
        contentPadding = PaddingValues(horizontal = LumaSpace.lg, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier
            .fillMaxSize()
            .widthIn(max = 760.dp)
            .clipToBounds()
            .testTag("settings_subpage_updates_about")
    ) {
        stickyHeader(key = "hdr_upd_actions") {
            SettingsStickySectionHeader(title = SettingsSection.UPD_ACTIONS.title)
        }
        item(key = "check_updates") {
            SettingsCardContainer(
                highlighted = highlightItemId == "check_updates",
                tag = "settings_item_check_updates"
            ) {
                SettingsNavRow(
                    icon = Icons.Rounded.SystemUpdate,
                    title = "Check for updates",
                    subtitle = "Checks direct release version.json and installs over existing data.",
                    valueBadge = updateValueText,
                    showBadge = updateState is AppUpdateState.Available || updateState is AppUpdateState.ReadyToInstall,
                    isLoading = updateState is AppUpdateState.Checking,
                    tag = "check_updates_button",
                    onClick = onCheckForUpdates
                )
            }
        }
        item(key = "update_prompt_toggle") {
            SettingsCardContainer(
                highlighted = highlightItemId == "update_prompt_toggle",
                tag = "settings_item_update_prompt_toggle"
            ) {
                SettingsToggleRow(
                    icon = Icons.Rounded.NotificationsActive,
                    title = "Update prompt when app opens",
                    description = "Checks on every open and resume. Later dismisses only for that open.",
                    checked = settings.entryUpdatePromptsEnabled,
                    switchTag = "entry_update_prompts_switch",
                    onCheckedChange = onSetEntryUpdatePrompts
                )
            }
        }

        stickyHeader(key = "hdr_upd_about") {
            SettingsStickySectionHeader(title = SettingsSection.UPD_ABOUT.title)
        }
        item(key = "about_app") {
            SettingsCardContainer(
                highlighted = highlightItemId == "about_app",
                tag = "settings_item_about_app"
            ) {
                SettingsNavRow(
                    icon = Icons.Rounded.Info,
                    iconTint = MaterialTheme.colorScheme.secondary,
                    title = "About LumaBrowser",
                    subtitle = "Full version, engine, and package details",
                    tag = "open_about_button",
                    onClick = onOpenAbout
                )
            }
        }

        stickyHeader(key = "hdr_upd_info") {
            SettingsStickySectionHeader(title = SettingsSection.UPD_INFO.title)
        }
        item(key = "app_version") {
            SettingsCardContainer(
                highlighted = highlightItemId == "app_version",
                tag = "settings_item_app_version"
            ) {
                SettingsInfoRow(
                    icon = Icons.Rounded.Info,
                    title = "Version",
                    description = "Package ID: ${BuildConfig.APPLICATION_ID}",
                    valueText = "v${BuildConfig.VERSION_NAME} (code ${BuildConfig.VERSION_CODE})",
                    tag = "settings_app_version_row"
                )
            }
        }
        item(key = "geckoview_version") {
            SettingsCardContainer(
                highlighted = highlightItemId == "geckoview_version",
                tag = "settings_item_geckoview_version"
            ) {
                SettingsInfoRow(
                    icon = Icons.Rounded.Security,
                    title = "GeckoView version",
                    description = "Mozilla Firefox rendering engine powering LumaBrowser.",
                    valueText = geckoVersion,
                    tag = "settings_geckoview_version_row"
                )
            }
        }

        item(key = "upd_bottom_spacer") {
            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}
