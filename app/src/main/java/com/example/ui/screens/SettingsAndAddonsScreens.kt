package com.example.ui.screens

import android.content.Context
import android.os.Build
import android.os.PowerManager
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.WebAsset
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.R
import com.example.core.AodVisualPolicy
import com.example.core.AudioCapabilities
import com.example.core.AudioEqPreset
import com.example.core.AudioQualityPolicy
import com.example.core.BrowserSettings
import com.example.core.DohProvider
import com.example.core.GoogleDomainPolicy
import com.example.core.LumaThemeMode
import com.example.core.PermissionDefaultMode
import com.example.core.PopupBlockerPolicy
import com.example.core.PrivacyLevel
import com.example.core.SearchEngine
import com.example.core.SettingsCatalog
import com.example.core.SettingsGroup
import com.example.core.SiteDarkMode
import com.example.core.SiteTrackingPolicy
import com.example.data.SitePermissionEntity
import com.example.data.SitePermissionType
import com.example.data.SiteSettingsEntity
import com.example.engine.AddonInfo
import com.example.engine.GeckoEngineManager
import com.example.ui.components.LumaMotion
import com.example.ui.components.StarlightPulseDot
import com.example.ui.components.pressScale
import com.example.ui.components.rememberReducedMotion
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import com.example.ui.theme.LumaBrandNavy
import com.example.ui.theme.LumaSpace
import com.example.ui.theme.artworkDrawableRes
import com.example.ui.theme.previewAccentColor
import com.example.ui.theme.previewBackgroundColor
import com.example.ui.theme.previewSecondaryColor
import com.example.update.AppUpdateState
import com.example.update.AppUpdater
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SettingsScreen(
    settings: BrowserSettings,
    sitePermissions: List<SitePermissionEntity>,
    siteSettings: List<SiteSettingsEntity> = emptyList(),
    currentSiteHost: String = "",
    updateState: AppUpdateState = AppUpdateState.Idle,
    onSelectSearchEngine: (SearchEngine) -> Unit,
    onSelectPrivacyLevel: (PrivacyLevel) -> Unit,
    onSetWebRtc: (Boolean) -> Unit,
    onSelectDoh: (DohProvider, String?) -> Unit,
    onSetHttpsOnly: (Boolean) -> Unit,
    onSelectTheme: (LumaThemeMode) -> Unit,
    onSetTextZoom: (Int) -> Unit,
    onToggleSitePermission: (host: String, typeName: String, granted: Boolean) -> Unit,
    onDeleteSitePermission: (host: String, typeName: String) -> Unit,
    onClearSitePermissions: () -> Unit,
    onSetPermissionDefault: (SitePermissionType, PermissionDefaultMode) -> Unit = { _, _ -> },
    onUpsertSiteControl: (host: String, cookiesAllowed: Boolean, trackingPolicy: SiteTrackingPolicy, desktopMode: Boolean) -> Unit = { _, _, _, _ -> },
    onDeleteSiteControl: (host: String) -> Unit = {},
    onToggleSiteForceDark: (host: String, disabled: Boolean) -> Unit = { _, _ -> },
    onSetSiteDarkMode: (host: String, mode: SiteDarkMode) -> Unit = { _, _ -> },
    onSetBlockPopups: (Boolean) -> Unit = {},
    onAllowPopupsForSite: (String) -> Unit = {},
    onDisallowPopupsForSite: (String) -> Unit = {},
    onClearData: (history: Boolean, cookies: Boolean, cache: Boolean, siteData: Boolean) -> Unit,
    onCheckForUpdates: () -> Unit = {},
    onSetEntryUpdatePrompts: (Boolean) -> Unit = {},
    onSetConfirmBeforeExit: (Boolean) -> Unit = {},
    onSetBackgroundPlay: (Boolean) -> Unit = {},
    onSetBackgroundCrossfade: (Boolean) -> Unit = {},
    onSetBackgroundCrossfadeSeconds: (Int) -> Unit = {},
    audioCapabilities: AudioCapabilities = AudioCapabilities(),
    onSetPreferMaxAudioQuality: (Boolean) -> Unit = {},
    onSetAudioEqEnabled: (Boolean) -> Unit = {},
    onSelectAudioEqPreset: (AudioEqPreset) -> Unit = {},
    onSetAudioEqBand: (Int, Int) -> Unit = { _, _ -> },
    onSetAudioLoudnessEnabled: (Boolean) -> Unit = {},
    onSetAudioLoudnessGainMb: (Int) -> Unit = {},
    onSetSpatialAudioEnabled: (Boolean) -> Unit = {},
    onSetAodAudioVisualEnabled: (Boolean) -> Unit = {},
    onResetThemeDefaults: () -> Unit = {},
    onOpenDownloads: () -> Unit = {},
    onOpenAddons: () -> Unit,
    onOpenAbout: () -> Unit,
    onBack: () -> Unit
) {
    var searchQuery by remember { mutableStateOf("") }
    val expandedGroups = remember {
        mutableStateMapOf(
            SettingsGroup.GENERAL to true,
            SettingsGroup.APPEARANCE to true,
            SettingsGroup.PRIVACY_SECURITY to true,
            SettingsGroup.MEDIA_DOWNLOADS to true,
            SettingsGroup.UPDATES_ABOUT to true
        )
    }
    var showWebRtcWarning by remember { mutableStateOf(false) }
    var showCustomDohDialog by remember { mutableStateOf(false) }
    var showClearDataDialog by remember { mutableStateOf(false) }
    var showClearPermissionsDialog by remember { mutableStateOf(false) }
    var showResetThemeDialog by remember { mutableStateOf(false) }
    var showSitePermissionsDialog by remember { mutableStateOf(false) }
    var showAddSiteControlDialog by remember { mutableStateOf(false) }
    var showAddPopupSiteDialog by remember { mutableStateOf(false) }

    val geckoVersion = remember { GeckoEngineManager.getGeckoVersion() }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val clampedZoom = settings.defaultTextZoomPercent.coerceIn(50, 150)
    val updateValueText = when (updateState) {
        is AppUpdateState.Available -> "v${updateState.release.versionName} available"
        is AppUpdateState.Downloading -> "Downloading..."
        is AppUpdateState.ReadyToInstall -> "Ready to install"
        is AppUpdateState.Checking -> "Checking..."
        is AppUpdateState.UpToDate -> "Up to date"
        else -> "v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})"
    }

    val siteDarkOverrides = remember(settings.siteDarkModes, settings.forceDarkDisabledHosts) {
        val merged = sortedMapOf<String, SiteDarkMode>()
        settings.forceDarkDisabledHosts.forEach { host ->
            if (host.isNotBlank()) merged[host] = SiteDarkMode.OFF
        }
        settings.siteDarkModes.forEach { (host, mode) ->
            if (host.isNotBlank()) {
                if (mode == SiteDarkMode.AUTO) merged.remove(host) else merged[host] = mode
            }
        }
        merged.entries.toList()
    }

    val currentValues = remember(
        settings,
        sitePermissions.size,
        siteDarkOverrides.size,
        updateValueText,
        geckoVersion
    ) {
        mapOf(
            "search_engine" to settings.searchEngine.displayName,
            "homepage_startup" to "${SettingsCatalog.HOMEPAGE_DISPLAY}, ${SettingsCatalog.STARTUP_DISPLAY}",
            "language" to SettingsCatalog.LANGUAGE_DISPLAY,
            "confirm_before_exit" to if (settings.confirmBeforeExit) "ON" else "OFF",
            "firefox_addons" to "Manage extensions",
            "theme_picker" to settings.themeMode.displayName,
            "site_dark_mode" to if (siteDarkOverrides.isEmpty()) "No forced dark" else "${siteDarkOverrides.size} site overrides",
            "text_size" to "$clampedZoom%",
            "toolbar_url_bar" to "${SettingsCatalog.TOOLBAR_BEHAVIOR_DISPLAY}, ${SettingsCatalog.URL_BAR_BEHAVIOR_DISPLAY}",
            "reset_theme_defaults" to "Nebula",
            "privacy_level" to settings.privacyLevel.title,
            "https_only" to if (settings.httpsOnlyEnabled) "ON" else "OFF",
            "secure_dns" to settings.dohProvider.displayName,
            "webrtc" to if (settings.webRtcEnabled) "ON" else "OFF",
            "popups" to if (settings.blockPopupsEnabled) "Blocked" else "Allowed",
            "site_permissions" to "${sitePermissions.size} saved",
            "site_controls" to "${siteSettings.size.coerceAtLeast(1)} sites",
            "clear_data" to "History, cookies, cache",
            "background_play" to if (settings.backgroundPlayEnabled) "ON" else "OFF",
            "crossfade" to if (settings.backgroundCrossfadeEnabled) "${settings.backgroundCrossfadeSeconds}s" else "OFF",
            "audio_quality" to if (settings.preferMaxAudioQuality) "Max quality" else "Standard",
            "aod_vfx" to if (settings.aodAudioVisualEnabled) "ON" else "OFF",
            "download_manager" to "Open downloads",
            "download_location" to SettingsCatalog.DOWNLOAD_LOCATION_DISPLAY,
            "check_updates" to updateValueText,
            "update_prompt_toggle" to if (settings.entryUpdatePromptsEnabled) "ON" else "OFF",
            "app_version" to "v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
            "geckoview_version" to geckoVersion,
            "about_app" to "LumaBrowser"
        )
    }

    val isSearching = searchQuery.isNotBlank()
    val visibleIds = remember(searchQuery, currentValues) {
        SettingsCatalog.visibleItemIds(searchQuery, currentValues)
    }
    val visibleGroups = remember(searchQuery, currentValues) {
        SettingsCatalog.visibleGroups(searchQuery, currentValues)
    }
    fun showItem(id: String): Boolean = id in visibleIds
    fun isGroupExpanded(group: SettingsGroup): Boolean =
        isSearching || (expandedGroups[group] ?: true)

    fun groupItemCount(group: SettingsGroup): Int =
        SettingsCatalog.itemsInGroup(group).count { it.id in visibleIds }

    val groupSummary: (SettingsGroup) -> String = { group ->
        when (group) {
            SettingsGroup.GENERAL -> "${settings.searchEngine.displayName} \u00B7 Exit warning ${if (settings.confirmBeforeExit) "ON" else "OFF"}"
            SettingsGroup.APPEARANCE -> "${settings.themeMode.displayName} \u00B7 Text $clampedZoom%"
            SettingsGroup.PRIVACY_SECURITY -> "${settings.privacyLevel.title} \u00B7 DoH ${settings.dohProvider.displayName}"
            SettingsGroup.MEDIA_DOWNLOADS -> "Background ${if (settings.backgroundPlayEnabled) "ON" else "OFF"} \u00B7 Crossfade ${if (settings.backgroundCrossfadeEnabled) "${settings.backgroundCrossfadeSeconds}s" else "OFF"}"
            SettingsGroup.UPDATES_ABOUT -> "v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) \u00B7 Prompt ${if (settings.entryUpdatePromptsEnabled) "ON" else "OFF"}"
        }
    }

    val groupIcon: (SettingsGroup) -> androidx.compose.ui.graphics.vector.ImageVector = { group ->
        when (group) {
            SettingsGroup.GENERAL -> Icons.Rounded.Tune
            SettingsGroup.APPEARANCE -> Icons.Rounded.Palette
            SettingsGroup.PRIVACY_SECURITY -> Icons.Rounded.Shield
            SettingsGroup.MEDIA_DOWNLOADS -> Icons.Rounded.GraphicEq
            SettingsGroup.UPDATES_ABOUT -> Icons.Rounded.SystemUpdate
        }
    }

    LibraryScaffold(title = "Settings", onBack = onBack) {
        Box(modifier = Modifier.fillMaxSize()) {
            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(horizontal = LumaSpace.lg, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 760.dp)
                    .align(Alignment.TopCenter)
                    .testTag("settings_list")
            ) {
                item(key = "settings_search_bar") {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 6.dp)
                    ) {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            singleLine = true,
                            placeholder = { Text("Search settings...") },
                            leadingIcon = {
                                Icon(Icons.Rounded.Search, contentDescription = null)
                            },
                            trailingIcon = {
                                if (searchQuery.isNotEmpty()) {
                                    IconButton(
                                        onClick = { searchQuery = "" },
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .testTag("settings_search_clear")
                                    ) {
                                        Icon(Icons.Rounded.Close, contentDescription = "Clear search")
                                    }
                                }
                            },
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("settings_search_input")
                        )

                        if (!isSearching) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                SettingsGroup.entries.forEachIndexed { idx, group ->
                                    FilterChip(
                                        selected = expandedGroups[group] == true,
                                        onClick = {
                                            expandedGroups[group] = true
                                            // Offset by 1 for the search/chip header item, then 2 items per group (stickyHeader + body)
                                            val targetIndex = 1 + idx * 2
                                            scope.launch {
                                                listState.animateScrollToItem(targetIndex)
                                            }
                                        },
                                        label = { Text(group.chipLabel) },
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .testTag("settings_jump_${group.id}")
                                    )
                                }
                            }
                        } else {
                            Text(
                                text = "${visibleIds.size} matching setting${if (visibleIds.size == 1) "" else "s"} across ${visibleGroups.size} section${if (visibleGroups.size == 1) "" else "s"}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 4.dp)
                            )
                        }
                    }
                }

                if (visibleGroups.isEmpty()) {
                    item(key = "settings_empty_search") {
                        Card(
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 16.dp)
                                .testTag("settings_empty_search_state")
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Search,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(36.dp)
                                )
                                Text(
                                    text = "No settings match \"${searchQuery.trim()}\"",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = "Try searching for theme, DNS, WebRTC, audio, downloads, or updates.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                OutlinedButton(
                                    onClick = { searchQuery = "" },
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("settings_clear_search_button")
                                ) {
                                    Text("Clear search")
                                }
                            }
                        }
                    }
                }

                // Group 1: General
                if (SettingsGroup.GENERAL in visibleGroups) {
                    stickyHeader(key = "header_general") {
                        SettingsStickyGroupHeader(
                            groupId = SettingsGroup.GENERAL.id,
                            title = SettingsGroup.GENERAL.title,
                            summary = groupSummary(SettingsGroup.GENERAL),
                            itemCount = groupItemCount(SettingsGroup.GENERAL),
                            icon = groupIcon(SettingsGroup.GENERAL),
                            expanded = isGroupExpanded(SettingsGroup.GENERAL),
                            onToggle = {
                                if (!isSearching) {
                                    expandedGroups[SettingsGroup.GENERAL] = !(expandedGroups[SettingsGroup.GENERAL] ?: true)
                                }
                            }
                        )
                    }
                    item(key = "body_general") {
                        SettingsGroupAnimatedBody(expanded = isGroupExpanded(SettingsGroup.GENERAL)) {
                            if (showItem("search_engine")) {
                                SettingsSectionCard(
                                    title = "Search engine",
                                    icon = Icons.Rounded.Search
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text(
                                            text = "Default engine for address bar searches.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.weight(1f)
                                        )
                                        SettingsValueBadge(settings.searchEngine.displayName)
                                    }
                                    Spacer(modifier = Modifier.height(6.dp))
                                    SearchEngine.entries.forEach { engine ->
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .heightIn(min = 48.dp)
                                                .clip(RoundedCornerShape(10.dp))
                                                .clickable { onSelectSearchEngine(engine) }
                                                .padding(vertical = 4.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            RadioButton(
                                                selected = settings.searchEngine == engine,
                                                onClick = { onSelectSearchEngine(engine) }
                                            )
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text(engine.displayName, style = MaterialTheme.typography.bodyLarge)
                                        }
                                    }
                                }
                            }

                            if (showItem("homepage_startup") || showItem("language") || showItem("confirm_before_exit") || showItem("firefox_addons")) {
                                SettingsSectionCard(
                                    title = "Startup, Language & Add-ons",
                                    icon = Icons.Rounded.Home
                                ) {
                                    if (showItem("homepage_startup")) {
                                        SettingsInfoRow(
                                            icon = Icons.Rounded.Home,
                                            title = "Homepage and startup",
                                            description = "New tabs open Luma New Tab and launches restore your open normal tabs.",
                                            valueText = "${SettingsCatalog.HOMEPAGE_DISPLAY} \u00B7 ${SettingsCatalog.STARTUP_DISPLAY}"
                                        )
                                    }
                                    if (showItem("language")) {
                                        if (showItem("homepage_startup")) {
                                            HorizontalDivider(
                                                modifier = Modifier.padding(vertical = 6.dp),
                                                color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
                                            )
                                        }
                                        SettingsInfoRow(
                                            icon = Icons.Rounded.Language,
                                            title = "Language",
                                            description = "Follows your Android device language automatically.",
                                            valueText = SettingsCatalog.LANGUAGE_DISPLAY
                                        )
                                    }
                                    if (showItem("confirm_before_exit")) {
                                        if (showItem("homepage_startup") || showItem("language")) {
                                            HorizontalDivider(
                                                modifier = Modifier.padding(vertical = 6.dp),
                                                color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
                                            )
                                        }
                                        SettingsToggleRow(
                                            title = "Confirm before exiting",
                                            description = "Show a warning before closing the app when pressing Back with nothing left to go back to.",
                                            checked = settings.confirmBeforeExit,
                                            switchTag = "confirm_before_exit_switch",
                                            onCheckedChange = onSetConfirmBeforeExit
                                        )
                                    }
                                    if (showItem("firefox_addons")) {
                                        if (showItem("homepage_startup") || showItem("language") || showItem("confirm_before_exit")) {
                                            HorizontalDivider(
                                                modifier = Modifier.padding(vertical = 6.dp),
                                                color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
                                            )
                                        }
                                        SettingsActionRow(
                                            icon = Icons.Rounded.Extension,
                                            iconTint = MaterialTheme.colorScheme.primary,
                                            title = "Firefox Add-ons",
                                            subtitle = "Install and manage GeckoView extensions",
                                            tag = "open_addons_button",
                                            onClick = onOpenAddons
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Group 2: Appearance
                if (SettingsGroup.APPEARANCE in visibleGroups) {
                    stickyHeader(key = "header_appearance") {
                        SettingsStickyGroupHeader(
                            groupId = SettingsGroup.APPEARANCE.id,
                            title = SettingsGroup.APPEARANCE.title,
                            summary = groupSummary(SettingsGroup.APPEARANCE),
                            itemCount = groupItemCount(SettingsGroup.APPEARANCE),
                            icon = groupIcon(SettingsGroup.APPEARANCE),
                            expanded = isGroupExpanded(SettingsGroup.APPEARANCE),
                            onToggle = {
                                if (!isSearching) {
                                    expandedGroups[SettingsGroup.APPEARANCE] = !(expandedGroups[SettingsGroup.APPEARANCE] ?: true)
                                }
                            }
                        )
                    }
                    item(key = "body_appearance") {
                        SettingsGroupAnimatedBody(expanded = isGroupExpanded(SettingsGroup.APPEARANCE)) {
                            if (showItem("theme_picker") || showItem("site_dark_mode")) {
                                SettingsSectionCard(
                                    title = "Theme & Dark Mode",
                                    icon = Icons.Rounded.Palette
                                ) {
                                    if (showItem("theme_picker")) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Text(
                                                text = "Cosmic artwork themes",
                                                style = MaterialTheme.typography.labelLarge,
                                                color = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.weight(1f)
                                            )
                                            SettingsValueBadge(settings.themeMode.displayName)
                                        }
                                        Spacer(modifier = Modifier.height(8.dp))
                                        val artworkThemes = remember { LumaThemeMode.entries.filter { it.hasArtwork } }
                                        val classicThemes = remember { LumaThemeMode.entries.filter { !it.hasArtwork } }
                                        ThemePreviewGrid(
                                            modes = artworkThemes,
                                            selectedMode = settings.themeMode,
                                            onSelectTheme = onSelectTheme
                                        )
                                        Spacer(modifier = Modifier.height(14.dp))
                                        Text(
                                            text = "Classic & system themes",
                                            style = MaterialTheme.typography.labelLarge,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        Spacer(modifier = Modifier.height(8.dp))
                                        ThemePreviewGrid(
                                            modes = classicThemes,
                                            selectedMode = settings.themeMode,
                                            onSelectTheme = onSelectTheme
                                        )
                                    }

                                    if (showItem("site_dark_mode")) {
                                        if (showItem("theme_picker")) {
                                            Spacer(modifier = Modifier.height(12.dp))
                                            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
                                            Spacer(modifier = Modifier.height(10.dp))
                                        }
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Text(
                                                text = "Dark mode behaviour",
                                                style = MaterialTheme.typography.titleMedium,
                                                modifier = Modifier.weight(1f)
                                            )
                                            SettingsValueBadge("No forced dark")
                                        }
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Text(
                                            text = "Sites that support native dark mode automatically use their own dark styling. Sites without native dark mode stay in their original appearance (no forced darkening). Override any site with Auto / Native / Off from the lock icon menu. Default theme is Nebula.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        if (siteDarkOverrides.isNotEmpty()) {
                                            Spacer(modifier = Modifier.height(8.dp))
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
                            }

                            if (showItem("text_size") || showItem("toolbar_url_bar")) {
                                SettingsSectionCard(
                                    title = "Text Size, Toolbar & URL Bar",
                                    icon = Icons.Rounded.WebAsset
                                ) {
                                    if (showItem("text_size")) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Text(
                                                text = "Default text size",
                                                style = MaterialTheme.typography.titleMedium,
                                                modifier = Modifier.weight(1f)
                                            )
                                            SettingsValueBadge(
                                                if (clampedZoom == 100) "100% (Default)" else "$clampedZoom%"
                                            )
                                        }
                                        Text(
                                            text = "Scales webpage text across tabs.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Slider(
                                            value = clampedZoom.toFloat(),
                                            onValueChange = { onSetTextZoom(((it / 10f).roundToInt() * 10).coerceIn(50, 150)) },
                                            valueRange = 50f..150f,
                                            steps = 9,
                                            modifier = Modifier.testTag("text_size_slider")
                                        )
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text("50%", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            Text("100% (Default)", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                            Text("150%", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                    }
                                    if (showItem("toolbar_url_bar")) {
                                        if (showItem("text_size")) {
                                            HorizontalDivider(
                                                modifier = Modifier.padding(vertical = 10.dp),
                                                color = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
                                            )
                                        }
                                        SettingsInfoRow(
                                            icon = Icons.Rounded.WebAsset,
                                            title = "Toolbar and URL bar behaviour",
                                            description = "URL bar hides smoothly on scroll to give more reading space, and tapping the address bar selects the whole URL.",
                                            valueText = "${SettingsCatalog.TOOLBAR_BEHAVIOR_DISPLAY} \u00B7 ${SettingsCatalog.URL_BAR_BEHAVIOR_DISPLAY}"
                                        )
                                    }
                                }
                            }

                            if (showItem("reset_theme_defaults")) {
                                SettingsDangerCard(title = "Reset appearance") {
                                    Text(
                                        text = "Restores the default Nebula theme, 100% text size, and removes saved per-site dark mode overrides.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Spacer(modifier = Modifier.height(10.dp))
                                    OutlinedButton(
                                        onClick = { showResetThemeDialog = true },
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.65f)),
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
                        }
                    }
                }

                // Group 3: Privacy and Security
                if (SettingsGroup.PRIVACY_SECURITY in visibleGroups) {
                    stickyHeader(key = "header_privacy_security") {
                        SettingsStickyGroupHeader(
                            groupId = SettingsGroup.PRIVACY_SECURITY.id,
                            title = SettingsGroup.PRIVACY_SECURITY.title,
                            summary = groupSummary(SettingsGroup.PRIVACY_SECURITY),
                            itemCount = groupItemCount(SettingsGroup.PRIVACY_SECURITY),
                            icon = groupIcon(SettingsGroup.PRIVACY_SECURITY),
                            expanded = isGroupExpanded(SettingsGroup.PRIVACY_SECURITY),
                            onToggle = {
                                if (!isSearching) {
                                    expandedGroups[SettingsGroup.PRIVACY_SECURITY] = !(expandedGroups[SettingsGroup.PRIVACY_SECURITY] ?: true)
                                }
                            }
                        )
                    }
                    item(key = "body_privacy_security") {
                        SettingsGroupAnimatedBody(expanded = isGroupExpanded(SettingsGroup.PRIVACY_SECURITY)) {
                            if (showItem("privacy_level") || showItem("https_only")) {
                                SettingsSectionCard(
                                    title = "Protection Level & HTTPS",
                                    icon = Icons.Rounded.Shield
                                ) {
                                    if (showItem("privacy_level")) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Text(
                                                text = "Privacy level",
                                                style = MaterialTheme.typography.titleMedium,
                                                modifier = Modifier.weight(1f)
                                            )
                                            SettingsValueBadge(settings.privacyLevel.title)
                                        }
                                        Spacer(modifier = Modifier.height(6.dp))
                                        PrivacyLevel.entries.forEach { level ->
                                            Column(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clip(RoundedCornerShape(10.dp))
                                                    .clickable { onSelectPrivacyLevel(level) }
                                                    .padding(vertical = 6.dp)
                                            ) {
                                                Row(
                                                    modifier = Modifier.heightIn(min = 48.dp),
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    RadioButton(
                                                        selected = settings.privacyLevel == level,
                                                        onClick = { onSelectPrivacyLevel(level) }
                                                    )
                                                    Spacer(modifier = Modifier.width(8.dp))
                                                    Text(
                                                        text = level.title,
                                                        style = MaterialTheme.typography.titleMedium,
                                                        fontWeight = FontWeight.SemiBold
                                                    )
                                                }
                                                Text(
                                                    text = level.summary,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.padding(start = 48.dp, end = 8.dp)
                                                )
                                            }
                                        }
                                    }
                                    if (showItem("https_only")) {
                                        if (showItem("privacy_level")) {
                                            HorizontalDivider(
                                                modifier = Modifier.padding(vertical = 8.dp),
                                                color = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
                                            )
                                        }
                                        SettingsToggleRow(
                                            title = "HTTPS-Only Mode",
                                            description = "Upgrades HTTP connections to HTTPS and blocks active mixed content on HTTPS pages.",
                                            checked = settings.httpsOnlyEnabled,
                                            switchTag = "https_only_switch",
                                            onCheckedChange = onSetHttpsOnly
                                        )
                                    }
                                }
                            }

                            if (showItem("secure_dns")) {
                                SettingsSectionCard(
                                    title = "Secure DNS (DoH & ECH)",
                                    icon = Icons.Rounded.Dns
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text(
                                            text = "Active resolver",
                                            style = MaterialTheme.typography.labelLarge,
                                            color = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.weight(1f)
                                        )
                                        SettingsValueBadge(settings.dohProvider.displayName)
                                    }
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(
                                        text = "DoH-only mode with IP bootstrap is active while DoH is enabled. Encrypted Client Hello (ECH) is active when DoH is enabled and the site supports it. If DoH fails, LumaBrowser retries an alternate DoH server and never silently falls back to ISP DNS. Local network addresses (192.168.x.x, 10.x.x.x, localhost, .local) bypass DoH so local servers and FTP work directly. DoH and ECH protect DNS and SNI lookups, not your IP address.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Spacer(modifier = Modifier.height(8.dp))
                                    DohProvider.entries.forEach { provider ->
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .heightIn(min = 48.dp)
                                                .clip(RoundedCornerShape(10.dp))
                                                .clickable {
                                                    if (provider == DohProvider.CUSTOM) {
                                                        showCustomDohDialog = true
                                                    } else {
                                                        onSelectDoh(provider, null)
                                                    }
                                                }
                                                .padding(vertical = 6.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            RadioButton(
                                                selected = settings.dohProvider == provider,
                                                onClick = {
                                                    if (provider == DohProvider.CUSTOM) showCustomDohDialog = true
                                                    else onSelectDoh(provider, null)
                                                }
                                            )
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(provider.displayName, style = MaterialTheme.typography.bodyLarge)
                                                Text(
                                                    text = if (provider == DohProvider.CUSTOM && settings.customDohUri.isNotBlank()) {
                                                        settings.customDohUri
                                                    } else {
                                                        provider.description
                                                    },
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            if (showItem("webrtc")) {
                                SettingsSectionCard(
                                    title = "WebRTC (video calls)",
                                    icon = Icons.Rounded.Videocam
                                ) {
                                    SettingsToggleRow(
                                        title = "Enable WebRTC",
                                        description = "Off by default because peer connections can reveal your IP address to websites. Changes apply live; open pages may need reload.",
                                        checked = settings.webRtcEnabled,
                                        switchTag = "webrtc_switch",
                                        onCheckedChange = { wantEnable ->
                                            if (wantEnable) showWebRtcWarning = true else onSetWebRtc(false)
                                        }
                                    )
                                }
                            }

                            if (showItem("popups")) {
                                SettingsSectionCard(
                                    title = "Popups & Redirects",
                                    icon = Icons.Rounded.Block
                                ) {
                                    SettingsToggleRow(
                                        title = "Block popups",
                                        description = "Blocks script, overlay, and ad popups by default. Real link taps, login popups, payments, and downloads still work.",
                                        checked = settings.blockPopupsEnabled,
                                        valueLabel = if (settings.blockPopupsEnabled) "Blocked" else "Allowed",
                                        switchTag = "block_popups_switch",
                                        onCheckedChange = onSetBlockPopups
                                    )

                                    HorizontalDivider(
                                        modifier = Modifier.padding(vertical = 10.dp),
                                        color = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
                                    )

                                    Text(
                                        text = "Sites allowed to open popups (${settings.popupAllowedSites.size})",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Spacer(modifier = Modifier.height(6.dp))
                                    val allowedSites = remember(settings.popupAllowedSites) {
                                        settings.popupAllowedSites.sorted()
                                    }
                                    if (allowedSites.isEmpty()) {
                                        Text(
                                            text = "No sites in allow list. Tap the blocked popup indicator on any site to allow it.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    } else {
                                        allowedSites.forEach { host ->
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .heightIn(min = 48.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(
                                                    text = host,
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.weight(1f)
                                                )
                                                IconButton(
                                                    onClick = { onDisallowPopupsForSite(host) },
                                                    modifier = Modifier.minimumInteractiveComponentSize()
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Rounded.Delete,
                                                        contentDescription = "Remove allowed popup site"
                                                    )
                                                }
                                            }
                                        }
                                    }

                                    Spacer(modifier = Modifier.height(8.dp))
                                    OutlinedButton(
                                        onClick = { showAddPopupSiteDialog = true },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 48.dp)
                                            .testTag("add_popup_allowed_site_button")
                                    ) {
                                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text("Allow popups for a site")
                                    }
                                }
                            }

                            if (showItem("site_permissions")) {
                                SettingsSectionCard(
                                    title = "Site Permissions",
                                    icon = Icons.Rounded.VerifiedUser
                                ) {
                                    Text(
                                        text = "Choose how websites request sensitive permissions by default. Individual per-site decisions override these defaults.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Spacer(modifier = Modifier.height(10.dp))
                                    val configurablePermissions = remember {
                                        listOf(
                                            SitePermissionType.LOCATION,
                                            SitePermissionType.CAMERA,
                                            SitePermissionType.MICROPHONE,
                                            SitePermissionType.NOTIFICATIONS
                                        )
                                    }
                                    configurablePermissions.forEachIndexed { idx, permType ->
                                        if (idx > 0) {
                                            HorizontalDivider(
                                                modifier = Modifier.padding(vertical = 8.dp),
                                                color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
                                            )
                                        }
                                        val selectedMode = settings.permissionDefaultFor(permType)
                                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                Text(
                                                    text = permType.label,
                                                    style = MaterialTheme.typography.titleSmall,
                                                    fontWeight = FontWeight.SemiBold,
                                                    modifier = Modifier.weight(1f)
                                                )
                                                SettingsValueBadge(selectedMode.label)
                                            }
                                            Row(
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .horizontalScroll(rememberScrollState())
                                            ) {
                                                PermissionDefaultMode.entries.forEach { mode ->
                                                    FilterChip(
                                                        selected = selectedMode == mode,
                                                        onClick = { onSetPermissionDefault(permType, mode) },
                                                        label = { Text(mode.label) },
                                                        modifier = Modifier
                                                            .heightIn(min = 48.dp)
                                                            .testTag("perm_default_${permType.name.lowercase()}_${mode.id}")
                                                    )
                                                }
                                            }
                                        }
                                    }

                                    HorizontalDivider(
                                        modifier = Modifier.padding(vertical = 10.dp),
                                        color = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
                                    )

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = "Remembered per-site decisions (${sitePermissions.size})",
                                            style = MaterialTheme.typography.labelLarge,
                                            color = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.weight(1f)
                                        )
                                        TextButton(
                                            onClick = { showSitePermissionsDialog = true },
                                            modifier = Modifier.minimumInteractiveComponentSize()
                                        ) {
                                            Text("View")
                                        }
                                    }

                                    if (sitePermissions.isEmpty()) {
                                        Text(
                                            text = "No per-site decisions remembered yet. When you check \"Remember this decision\" on a permission prompt, it appears here.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    } else {
                                        sitePermissions.forEach { perm ->
                                            val typeLabel = runCatching {
                                                SitePermissionType.valueOf(perm.permissionType).label
                                            }.getOrDefault(perm.permissionType)
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .heightIn(min = 48.dp)
                                                    .padding(vertical = 2.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = perm.host,
                                                        style = MaterialTheme.typography.bodyMedium,
                                                        fontWeight = FontWeight.Medium,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                    Text(
                                                        text = "$typeLabel \u00B7 ${if (perm.granted) "Allowed" else "Blocked"}",
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                                Switch(
                                                    checked = perm.granted,
                                                    onCheckedChange = { granted ->
                                                        onToggleSitePermission(perm.host, perm.permissionType, granted)
                                                    }
                                                )
                                                IconButton(
                                                    onClick = { onDeleteSitePermission(perm.host, perm.permissionType) },
                                                    modifier = Modifier
                                                        .minimumInteractiveComponentSize()
                                                        .testTag("delete_site_perm_${perm.host}_${perm.permissionType}")
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Rounded.Delete,
                                                        contentDescription = "Remove remembered permission"
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            if (showItem("site_controls")) {
                                SettingsSectionCard(
                                    title = "Per-Site Controls",
                                    icon = Icons.Rounded.Tune
                                ) {
                                    Text(
                                        text = "Override cookies, tracking protection, and desktop mode per site. YouTube always keeps strict ad and tracker blocking active.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Spacer(modifier = Modifier.height(10.dp))
                                    val displayedRules = remember(siteSettings) {
                                        if (siteSettings.any { it.host == "google.com" }) {
                                            siteSettings
                                        } else {
                                            listOf(
                                                SiteSettingsEntity(
                                                    host = "google.com",
                                                    cookiesAllowed = true,
                                                    trackingPolicy = SiteTrackingPolicy.STANDARD.id,
                                                    desktopMode = false
                                                )
                                            ) + siteSettings
                                        }
                                    }
                                    displayedRules.forEachIndexed { idx, rule ->
                                        if (idx > 0) {
                                            HorizontalDivider(
                                                modifier = Modifier.padding(vertical = 8.dp),
                                                color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
                                            )
                                        }
                                        val policy = SiteTrackingPolicy.fromId(rule.trackingPolicy)
                                        val isYt = GoogleDomainPolicy.isYoutubeHost(rule.host)
                                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(
                                                    text = rule.host,
                                                    style = MaterialTheme.typography.titleSmall,
                                                    fontWeight = FontWeight.SemiBold,
                                                    modifier = Modifier.weight(1f)
                                                )
                                                if (rule.host != "google.com") {
                                                    IconButton(
                                                        onClick = { onDeleteSiteControl(rule.host) },
                                                        modifier = Modifier.minimumInteractiveComponentSize()
                                                    ) {
                                                        Icon(
                                                            imageVector = Icons.Rounded.Delete,
                                                            contentDescription = "Remove site rule"
                                                        )
                                                    }
                                                }
                                            }
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(
                                                    text = "Allow cookies",
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    modifier = Modifier.weight(1f)
                                                )
                                                Switch(
                                                    checked = rule.cookiesAllowed,
                                                    onCheckedChange = { allowed ->
                                                        onUpsertSiteControl(rule.host, allowed, policy, rule.desktopMode)
                                                    }
                                                )
                                            }
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(
                                                    text = "Desktop mode",
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    modifier = Modifier.weight(1f)
                                                )
                                                Switch(
                                                    checked = rule.desktopMode,
                                                    onCheckedChange = { desk ->
                                                        onUpsertSiteControl(rule.host, rule.cookiesAllowed, policy, desk)
                                                    }
                                                )
                                            }
                                            Text(
                                                text = if (isYt) "Tracking & ad blocking (Always Strict on YouTube)" else "Tracking protection",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                            Row(
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .horizontalScroll(rememberScrollState())
                                            ) {
                                                val options = if (isYt) listOf(SiteTrackingPolicy.STRICT) else SiteTrackingPolicy.entries
                                                options.forEach { opt ->
                                                    val label = when (opt) {
                                                        SiteTrackingPolicy.GLOBAL_DEFAULT -> "Default"
                                                        SiteTrackingPolicy.STANDARD -> "Google-friendly"
                                                        SiteTrackingPolicy.STRICT -> "Strict"
                                                    }
                                                    FilterChip(
                                                        selected = if (isYt) opt == SiteTrackingPolicy.STRICT else policy == opt,
                                                        onClick = {
                                                            onUpsertSiteControl(rule.host, rule.cookiesAllowed, opt, rule.desktopMode)
                                                        },
                                                        label = { Text(label) },
                                                        modifier = Modifier.heightIn(min = 48.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(10.dp))
                                    OutlinedButton(
                                        onClick = { showAddSiteControlDialog = true },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 48.dp)
                                            .testTag("add_site_control_button")
                                    ) {
                                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text("Add site control")
                                    }
                                }
                            }

                            if (showItem("clear_data")) {
                                SettingsDangerCard(title = "Danger Zone") {
                                    SettingsActionRow(
                                        icon = Icons.Rounded.Delete,
                                        iconTint = MaterialTheme.colorScheme.error,
                                        title = "Clear browsing data",
                                        subtitle = "Remove history, cookies, cache, or offline site storage",
                                        tag = "clear_browsing_data_button",
                                        onClick = { showClearDataDialog = true }
                                    )
                                    if (sitePermissions.isNotEmpty()) {
                                        HorizontalDivider(
                                            modifier = Modifier.padding(vertical = 4.dp),
                                            color = MaterialTheme.colorScheme.error.copy(alpha = 0.25f)
                                        )
                                        SettingsActionRow(
                                            icon = Icons.Rounded.VerifiedUser,
                                            iconTint = MaterialTheme.colorScheme.error,
                                            title = "Clear all site permissions (${sitePermissions.size})",
                                            subtitle = "Reset every remembered allow/block permission decision",
                                            tag = "clear_all_site_permissions_button",
                                            onClick = { showClearPermissionsDialog = true }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Group 4: Media and Downloads
                if (SettingsGroup.MEDIA_DOWNLOADS in visibleGroups) {
                    stickyHeader(key = "header_media_downloads") {
                        SettingsStickyGroupHeader(
                            groupId = SettingsGroup.MEDIA_DOWNLOADS.id,
                            title = SettingsGroup.MEDIA_DOWNLOADS.title,
                            summary = groupSummary(SettingsGroup.MEDIA_DOWNLOADS),
                            itemCount = groupItemCount(SettingsGroup.MEDIA_DOWNLOADS),
                            icon = groupIcon(SettingsGroup.MEDIA_DOWNLOADS),
                            expanded = isGroupExpanded(SettingsGroup.MEDIA_DOWNLOADS),
                            onToggle = {
                                if (!isSearching) {
                                    expandedGroups[SettingsGroup.MEDIA_DOWNLOADS] = !(expandedGroups[SettingsGroup.MEDIA_DOWNLOADS] ?: true)
                                }
                            }
                        )
                    }
                    item(key = "body_media_downloads") {
                        SettingsGroupAnimatedBody(expanded = isGroupExpanded(SettingsGroup.MEDIA_DOWNLOADS)) {
                            if (showItem("background_play") || showItem("crossfade") || showItem("aod_vfx")) {
                                SettingsSectionCard(
                                    title = "Playback, Crossfade & AOD VFX",
                                    icon = Icons.Rounded.GraphicEq
                                ) {
                                    if (showItem("background_play")) {
                                        SettingsToggleRow(
                                            title = "Background playback",
                                            description = "Keep audio/video playing when switching tabs or turning off the screen.",
                                            checked = settings.backgroundPlayEnabled,
                                            switchTag = "background_play_switch",
                                            onCheckedChange = onSetBackgroundPlay
                                        )
                                    }
                                    if (showItem("crossfade")) {
                                        if (showItem("background_play")) {
                                            HorizontalDivider(
                                                modifier = Modifier.padding(vertical = 6.dp),
                                                color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
                                            )
                                        }
                                        SettingsToggleRow(
                                            title = "Auto-crossfade next video",
                                            description = "Prefetches the next YouTube video and fades audio out/in across transitions.",
                                            checked = settings.backgroundCrossfadeEnabled,
                                            enabled = settings.backgroundPlayEnabled,
                                            valueLabel = if (settings.backgroundCrossfadeEnabled) "${settings.backgroundCrossfadeSeconds}s" else "OFF",
                                            switchTag = "background_crossfade_switch",
                                            onCheckedChange = onSetBackgroundCrossfade
                                        )
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(top = 4.dp)
                                        ) {
                                            Text(
                                                text = "Crossfade lead time: ${settings.backgroundCrossfadeSeconds}s",
                                                style = MaterialTheme.typography.bodyMedium
                                            )
                                            Slider(
                                                value = settings.backgroundCrossfadeSeconds.toFloat(),
                                                onValueChange = { onSetBackgroundCrossfadeSeconds(it.roundToInt()) },
                                                valueRange = com.example.core.CrossfadeConfig.MIN_LEAD_SECONDS.toFloat()..
                                                    com.example.core.CrossfadeConfig.MAX_LEAD_SECONDS.toFloat(),
                                                steps = com.example.core.CrossfadeConfig.MAX_LEAD_SECONDS -
                                                    com.example.core.CrossfadeConfig.MIN_LEAD_SECONDS - 1,
                                                enabled = settings.backgroundPlayEnabled && settings.backgroundCrossfadeEnabled,
                                                modifier = Modifier.testTag("crossfade_seconds_slider")
                                            )
                                            Text(
                                                text = "Single-session GeckoView transition: one active media stream per tab (fades out, navigates to prefetched video, and fades in; not simultaneous dual-stream decoding).",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                    if (showItem("aod_vfx")) {
                                        if (showItem("background_play") || showItem("crossfade")) {
                                            HorizontalDivider(
                                                modifier = Modifier.padding(vertical = 8.dp),
                                                color = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
                                            )
                                        }
                                        val ctx = LocalContext.current
                                        val isPowerSave = remember(ctx) {
                                            val pm = ctx.getSystemService(Context.POWER_SERVICE) as? PowerManager
                                            pm?.isPowerSaveMode == true
                                        }
                                        val aodCapable = remember { Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1 }
                                        SettingsToggleRow(
                                            title = "AOD VFX lock-screen visual",
                                            description = AodVisualPolicy.platformSupportSummary(
                                                aodAvailable = aodCapable,
                                                powerSaveActive = isPowerSave
                                            ),
                                            checked = settings.aodAudioVisualEnabled,
                                            enabled = settings.backgroundPlayEnabled,
                                            switchTag = "aod_visual_switch",
                                            onCheckedChange = onSetAodAudioVisualEnabled
                                        )
                                    }
                                }
                            }

                            if (showItem("audio_quality")) {
                                SettingsSectionCard(
                                    title = "Audio Output Quality",
                                    icon = Icons.Rounded.GraphicEq
                                ) {
                                    val routeDetail = if (audioCapabilities.activeRouteName.isNotBlank()) {
                                        "${audioCapabilities.activeRoute.label} (${audioCapabilities.activeRouteName})"
                                    } else {
                                        audioCapabilities.activeRoute.label
                                    }
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text(
                                            text = "Active output",
                                            style = MaterialTheme.typography.labelLarge,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        SettingsValueBadge(
                                            text = routeDetail,
                                            containerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = AudioQualityPolicy.HONEST_SOURCE_DISCLOSURE,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.testTag("audio_active_route_label")
                                    )
                                    if (audioCapabilities.statusNote.isNotBlank()) {
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Text(
                                            text = audioCapabilities.statusNote,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(8.dp))
                                    SettingsToggleRow(
                                        title = "Prefer maximum source quality",
                                        description = "Avoids downgrading audio tracks where sites expose multiple bitrates.",
                                        checked = settings.preferMaxAudioQuality,
                                        switchTag = "prefer_max_audio_quality_switch",
                                        onCheckedChange = onSetPreferMaxAudioQuality
                                    )
                                    HorizontalDivider(
                                        modifier = Modifier.padding(vertical = 6.dp),
                                        color = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
                                    )
                                    SettingsToggleRow(
                                        title = "5-band equalizer",
                                        description = "Shapes frequency response via Android audio effects when permitted.",
                                        checked = settings.audioEqEnabled,
                                        valueLabel = if (settings.audioEqEnabled) settings.audioEqPreset.label else "OFF",
                                        switchTag = "audio_eq_switch",
                                        onCheckedChange = onSetAudioEqEnabled
                                    )
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .horizontalScroll(rememberScrollState())
                                            .padding(vertical = 4.dp),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        AudioEqPreset.entries.forEach { preset ->
                                            FilterChip(
                                                selected = settings.audioEqPreset == preset,
                                                onClick = { onSelectAudioEqPreset(preset) },
                                                enabled = settings.audioEqEnabled,
                                                label = { Text(preset.label) },
                                                modifier = Modifier
                                                    .heightIn(min = 48.dp)
                                                    .testTag("audio_eq_preset_${preset.id}")
                                            )
                                        }
                                    }
                                    val normalizedBands = remember(settings.audioEqBandLevelsDb) {
                                        AudioQualityPolicy.normalizeBands(settings.audioEqBandLevelsDb)
                                    }
                                    AudioQualityPolicy.BAND_LABELS.forEachIndexed { idx, label ->
                                        val dbVal = normalizedBands[idx]
                                        Column(modifier = Modifier.fillMaxWidth()) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween
                                            ) {
                                                Text(label, style = MaterialTheme.typography.labelMedium)
                                                Text(
                                                    AudioQualityPolicy.formatDb(dbVal),
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = if (settings.audioEqEnabled) {
                                                        MaterialTheme.colorScheme.primary
                                                    } else {
                                                        MaterialTheme.colorScheme.onSurfaceVariant
                                                    }
                                                )
                                            }
                                            Slider(
                                                value = dbVal.toFloat(),
                                                onValueChange = { raw -> onSetAudioEqBand(idx, raw.roundToInt()) },
                                                valueRange = AudioQualityPolicy.MIN_BAND_DB.toFloat()..
                                                    AudioQualityPolicy.MAX_BAND_DB.toFloat(),
                                                steps = (AudioQualityPolicy.MAX_BAND_DB - AudioQualityPolicy.MIN_BAND_DB) - 1,
                                                enabled = settings.audioEqEnabled,
                                                modifier = Modifier.testTag("audio_eq_band_slider_$idx")
                                            )
                                        }
                                    }
                                    HorizontalDivider(
                                        modifier = Modifier.padding(vertical = 6.dp),
                                        color = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
                                    )
                                    SettingsToggleRow(
                                        title = "Loudness boost",
                                        description = "Gentle gain boost for quiet videos (${AudioQualityPolicy.formatLoudnessDb(settings.audioLoudnessGainMb)}).",
                                        checked = settings.audioLoudnessEnabled,
                                        valueLabel = if (settings.audioLoudnessEnabled) {
                                            AudioQualityPolicy.formatLoudnessDb(settings.audioLoudnessGainMb)
                                        } else {
                                            "OFF"
                                        },
                                        switchTag = "audio_loudness_switch",
                                        onCheckedChange = onSetAudioLoudnessEnabled
                                    )
                                    Slider(
                                        value = AudioQualityPolicy.clampLoudnessMb(settings.audioLoudnessGainMb).toFloat(),
                                        onValueChange = { raw ->
                                            val snapped = ((raw / 50f).roundToInt() * 50)
                                                .coerceIn(AudioQualityPolicy.MIN_LOUDNESS_MB, AudioQualityPolicy.MAX_LOUDNESS_MB)
                                            onSetAudioLoudnessGainMb(snapped)
                                        },
                                        valueRange = AudioQualityPolicy.MIN_LOUDNESS_MB.toFloat()..
                                            AudioQualityPolicy.MAX_LOUDNESS_MB.toFloat(),
                                        enabled = settings.audioLoudnessEnabled,
                                        modifier = Modifier.testTag("audio_loudness_slider")
                                    )
                                    HorizontalDivider(
                                        modifier = Modifier.padding(vertical = 6.dp),
                                        color = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
                                    )
                                    SettingsToggleRow(
                                        title = "Spatial audio",
                                        description = if (audioCapabilities.spatialSupported) {
                                            "Supported by this device. Off by default; applies when enabled and supported by the output route."
                                        } else {
                                            "Not supported by this device or Android version."
                                        },
                                        checked = audioCapabilities.spatialSupported && settings.spatialAudioEnabled,
                                        enabled = audioCapabilities.spatialSupported,
                                        valueLabel = if (!audioCapabilities.spatialSupported) "N/A" else if (settings.spatialAudioEnabled) "ON" else "OFF",
                                        switchTag = "spatial_audio_switch",
                                        onCheckedChange = onSetSpatialAudioEnabled
                                    )
                                }
                            }

                            if (showItem("download_manager") || showItem("download_location")) {
                                SettingsSectionCard(
                                    title = "Downloads",
                                    icon = Icons.Rounded.Download
                                ) {
                                    if (showItem("download_manager")) {
                                        SettingsActionRow(
                                            icon = Icons.Rounded.Download,
                                            iconTint = MaterialTheme.colorScheme.primary,
                                            title = "Download manager",
                                            subtitle = "View active, paused, completed, and failed downloads",
                                            tag = "open_downloads_button",
                                            onClick = onOpenDownloads
                                        )
                                    }
                                    if (showItem("download_location")) {
                                        if (showItem("download_manager")) {
                                            HorizontalDivider(
                                                modifier = Modifier.padding(vertical = 6.dp),
                                                color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
                                            )
                                        }
                                        SettingsInfoRow(
                                            icon = Icons.Rounded.Folder,
                                            title = "Download location",
                                            description = "Files are saved directly to your device Downloads folder.",
                                            valueText = SettingsCatalog.DOWNLOAD_LOCATION_DISPLAY
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Group 5: Updates and About
                if (SettingsGroup.UPDATES_ABOUT in visibleGroups) {
                    stickyHeader(key = "header_updates_about") {
                        SettingsStickyGroupHeader(
                            groupId = SettingsGroup.UPDATES_ABOUT.id,
                            title = SettingsGroup.UPDATES_ABOUT.title,
                            summary = groupSummary(SettingsGroup.UPDATES_ABOUT),
                            itemCount = groupItemCount(SettingsGroup.UPDATES_ABOUT),
                            icon = groupIcon(SettingsGroup.UPDATES_ABOUT),
                            expanded = isGroupExpanded(SettingsGroup.UPDATES_ABOUT),
                            onToggle = {
                                if (!isSearching) {
                                    expandedGroups[SettingsGroup.UPDATES_ABOUT] = !(expandedGroups[SettingsGroup.UPDATES_ABOUT] ?: true)
                                }
                            }
                        )
                    }
                    item(key = "body_updates_about") {
                        SettingsGroupAnimatedBody(expanded = isGroupExpanded(SettingsGroup.UPDATES_ABOUT)) {
                            SettingsSectionCard(
                                title = "Updates & Engine Info",
                                icon = Icons.Rounded.SystemUpdate
                            ) {
                                val shownCheckUpdates = showItem("check_updates")
                                val shownUpdatePrompt = showItem("update_prompt_toggle")
                                val shownAppVersion = showItem("app_version")
                                val shownGeckoVersion = showItem("geckoview_version")
                                if (shownCheckUpdates) {
                                    SettingsActionRow(
                                        icon = Icons.Rounded.SystemUpdate,
                                        iconTint = MaterialTheme.colorScheme.primary,
                                        title = "Check for updates",
                                        subtitle = updateValueText,
                                        showBadge = updateState is AppUpdateState.Available || updateState is AppUpdateState.ReadyToInstall,
                                        isLoading = updateState is AppUpdateState.Checking,
                                        tag = "check_updates_button",
                                        onClick = onCheckForUpdates
                                    )
                                }
                                if (shownUpdatePrompt) {
                                    if (shownCheckUpdates) {
                                        HorizontalDivider(
                                            modifier = Modifier.padding(vertical = 6.dp),
                                            color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
                                        )
                                    }
                                    SettingsToggleRow(
                                        title = "Update prompt when app opens",
                                        description = "Checks direct version.json on every open and resume from background. Later dismisses only for the current open.",
                                        checked = settings.entryUpdatePromptsEnabled,
                                        switchTag = "entry_update_prompts_switch",
                                        onCheckedChange = onSetEntryUpdatePrompts
                                    )
                                }
                                if (shownAppVersion) {
                                    if (shownCheckUpdates || shownUpdatePrompt) {
                                        HorizontalDivider(
                                            modifier = Modifier.padding(vertical = 6.dp),
                                            color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
                                        )
                                    }
                                    SettingsInfoRow(
                                        icon = Icons.Rounded.Info,
                                        title = "Version",
                                        description = "Installed LumaBrowser build (${BuildConfig.APPLICATION_ID}).",
                                        valueText = "v${BuildConfig.VERSION_NAME} (code ${BuildConfig.VERSION_CODE})",
                                        tag = "settings_app_version_row"
                                    )
                                }
                                if (shownGeckoVersion) {
                                    if (shownCheckUpdates || shownUpdatePrompt || shownAppVersion) {
                                        HorizontalDivider(
                                            modifier = Modifier.padding(vertical = 6.dp),
                                            color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
                                        )
                                    }
                                    SettingsInfoRow(
                                        icon = Icons.Rounded.Security,
                                        title = "GeckoView version",
                                        description = "Mozilla Firefox rendering engine powering LumaBrowser.",
                                        valueText = geckoVersion,
                                        tag = "settings_geckoview_version_row"
                                    )
                                }
                                if (showItem("about_app")) {
                                    if (shownCheckUpdates || shownUpdatePrompt || shownAppVersion || shownGeckoVersion) {
                                        HorizontalDivider(
                                            modifier = Modifier.padding(vertical = 6.dp),
                                            color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
                                        )
                                    }
                                    SettingsActionRow(
                                        icon = Icons.Rounded.Info,
                                        iconTint = MaterialTheme.colorScheme.secondary,
                                        title = "About LumaBrowser",
                                        subtitle = "Full version, engine, and package details",
                                        tag = "open_about_button",
                                        onClick = onOpenAbout
                                    )
                                }
                            }
                        }
                    }
                }

                item(key = "settings_bottom_spacer") {
                    Spacer(modifier = Modifier.height(24.dp))
                }
            }
        }
    }

    if (showWebRtcWarning) {
        AlertDialog(
            onDismissRequest = { showWebRtcWarning = false },
            title = { Text("Enable WebRTC?") },
            text = {
                Text("WebRTC allows video and voice calls in the browser, but websites can see your network IP addresses through peer connections.")
            },
            confirmButton = {
                Button(onClick = {
                    showWebRtcWarning = false
                    onSetWebRtc(true)
                }) { Text("Enable anyway") }
            },
            dismissButton = {
                TextButton(onClick = { showWebRtcWarning = false }) { Text("Keep off") }
            }
        )
    }

    if (showResetThemeDialog) {
        AlertDialog(
            onDismissRequest = { showResetThemeDialog = false },
            title = { Text("Reset theme defaults?") },
            text = {
                Text("This resets your theme to Nebula, sets text size back to 100%, and clears saved per-site dark mode overrides.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        showResetThemeDialog = false
                        onResetThemeDefaults()
                    },
                    modifier = Modifier.testTag("confirm_reset_theme_button")
                ) { Text("Reset") }
            },
            dismissButton = {
                TextButton(onClick = { showResetThemeDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showClearPermissionsDialog) {
        AlertDialog(
            onDismissRequest = { showClearPermissionsDialog = false },
            title = { Text("Clear all site permissions?") },
            text = {
                Text("This removes all ${sitePermissions.size} remembered allow/block permission decisions. Sites will ask again next time.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        showClearPermissionsDialog = false
                        onClearSitePermissions()
                    },
                    modifier = Modifier.testTag("confirm_clear_permissions_button")
                ) { Text("Clear all") }
            },
            dismissButton = {
                TextButton(onClick = { showClearPermissionsDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showCustomDohDialog) {
        var uriInput by remember { mutableStateOf(settings.customDohUri.ifBlank { "https://" }) }
        AlertDialog(
            onDismissRequest = { showCustomDohDialog = false },
            title = { Text("Custom DNS-over-HTTPS URL") },
            text = {
                OutlinedTextField(
                    value = uriInput,
                    onValueChange = { uriInput = it },
                    label = { Text("HTTPS resolver endpoint") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(onClick = {
                    showCustomDohDialog = false
                    onSelectDoh(DohProvider.CUSTOM, uriInput.trim())
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showCustomDohDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showClearDataDialog) {
        var cHist by remember { mutableStateOf(true) }
        var cCookies by remember { mutableStateOf(true) }
        var cCache by remember { mutableStateOf(true) }
        var cSite by remember { mutableStateOf(false) }

        AlertDialog(
            onDismissRequest = { showClearDataDialog = false },
            title = { Text("Clear browsing data") },
            text = {
                Column {
                    CheckRow("Browsing history", cHist) { cHist = it }
                    CheckRow("Cookies and logins", cCookies) { cCookies = it }
                    CheckRow("Cached images and files", cCache) { cCache = it }
                    CheckRow("Offline site storage", cSite) { cSite = it }
                }
            },
            confirmButton = {
                Button(onClick = {
                    showClearDataDialog = false
                    onClearData(cHist, cCookies, cCache, cSite)
                }) { Text("Clear") }
            },
            dismissButton = {
                TextButton(onClick = { showClearDataDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showSitePermissionsDialog) {
        AlertDialog(
            onDismissRequest = { showSitePermissionsDialog = false },
            title = { Text("Remembered Site Permissions") },
            text = {
                if (sitePermissions.isEmpty()) {
                    Text(
                        text = "No site permissions saved yet. Permissions allowed or blocked in normal tabs appear here.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    LazyColumn(modifier = Modifier.heightIn(max = 320.dp)) {
                        items(sitePermissions, key = { "${it.host}_${it.permissionType}" }) { perm ->
                            val typeLabel = runCatching {
                                SitePermissionType.valueOf(perm.permissionType).label
                            }.getOrDefault(perm.permissionType)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = perm.host,
                                        style = MaterialTheme.typography.titleSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = typeLabel,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Switch(
                                    checked = perm.granted,
                                    onCheckedChange = { granted ->
                                        onToggleSitePermission(perm.host, perm.permissionType, granted)
                                    }
                                )
                                IconButton(
                                    onClick = { onDeleteSitePermission(perm.host, perm.permissionType) },
                                    modifier = Modifier.minimumInteractiveComponentSize()
                                ) {
                                    Icon(Icons.Rounded.Delete, contentDescription = "Remove permission")
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = { showSitePermissionsDialog = false }) { Text("Done") }
            },
            dismissButton = {
                if (sitePermissions.isNotEmpty()) {
                    TextButton(onClick = {
                        showSitePermissionsDialog = false
                        showClearPermissionsDialog = true
                    }) { Text("Clear all") }
                }
            }
        )
    }

    if (showAddSiteControlDialog) {
        val suggested = GoogleDomainPolicy.canonicalControlHost(currentSiteHost)
        var domainInput by remember { mutableStateOf(suggested) }
        AlertDialog(
            onDismissRequest = { showAddSiteControlDialog = false },
            title = { Text("Add Site Control") },
            text = {
                OutlinedTextField(
                    value = domainInput,
                    onValueChange = { domainInput = it },
                    label = { Text("Domain (example.com)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val normalized = GoogleDomainPolicy.canonicalControlHost(domainInput)
                        if (normalized.isNotBlank()) {
                            onUpsertSiteControl(
                                normalized,
                                true,
                                SiteTrackingPolicy.GLOBAL_DEFAULT,
                                false
                            )
                        }
                        showAddSiteControlDialog = false
                    }
                ) { Text("Add") }
            },
            dismissButton = {
                TextButton(onClick = { showAddSiteControlDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showAddPopupSiteDialog) {
        val suggested = PopupBlockerPolicy.canonicalSiteHost(currentSiteHost)
        var domainInput by remember { mutableStateOf(suggested) }
        AlertDialog(
            onDismissRequest = { showAddPopupSiteDialog = false },
            title = { Text("Allow Popups for Site") },
            text = {
                OutlinedTextField(
                    value = domainInput,
                    onValueChange = { domainInput = it },
                    label = { Text("Domain (example.com)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val normalized = PopupBlockerPolicy.canonicalSiteHost(domainInput)
                        if (normalized.isNotBlank()) {
                            onAllowPopupsForSite(normalized)
                        }
                        showAddPopupSiteDialog = false
                    },
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) { Text("Allow") }
            },
            dismissButton = {
                TextButton(
                    onClick = { showAddPopupSiteDialog = false },
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun ThemePreviewGrid(
    modes: List<LumaThemeMode>,
    selectedMode: LumaThemeMode,
    onSelectTheme: (LumaThemeMode) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        modes.chunked(2).forEach { rowModes ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                rowModes.forEach { mode ->
                    ThemePreviewCard(
                        mode = mode,
                        selected = selectedMode == mode,
                        onClick = { onSelectTheme(mode) },
                        modifier = Modifier.weight(1f)
                    )
                }
                if (rowModes.size == 1) {
                    Spacer(modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun ThemePreviewCard(
    mode: LumaThemeMode,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interaction = remember { MutableInteractionSource() }
    val artworkRes = mode.artworkDrawableRes()
    val accent = mode.previewAccentColor()
    val secondary = mode.previewSecondaryColor()
    val bg = mode.previewBackgroundColor()
    val isLightPreview = mode == LumaThemeMode.LUNAR_LIGHT
    val titleColor = if (isLightPreview) Color(0xFF10172A) else Color(0xFFF4F6FD)
    val subtitleColor = if (isLightPreview) Color(0xFF475569) else Color(0xFFD0D8EC)

    Card(
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(
            width = if (selected) 2.dp else 1.dp,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.7f)
        ),
        colors = CardDefaults.cardColors(containerColor = bg),
        modifier = modifier
            .height(if (artworkRes != null) 132.dp else 94.dp)
            .pressScale(interaction, 0.97f)
            .clip(RoundedCornerShape(14.dp))
            .clickable(
                interactionSource = interaction,
                indication = androidx.compose.material3.ripple(),
                onClick = onClick
            )
            .testTag("theme_card_${mode.id}")
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            if (artworkRes != null) {
                Image(
                    painter = painterResource(id = artworkRes),
                    contentDescription = mode.displayName,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    Color.Black.copy(alpha = 0.14f),
                                    Color.Black.copy(alpha = 0.24f),
                                    bg.copy(alpha = 0.90f)
                                )
                            )
                        )
                )
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.linearGradient(
                                colors = listOf(
                                    bg,
                                    accent.copy(alpha = if (isLightPreview) 0.18f else 0.24f)
                                )
                            )
                        )
                )
            }

            // Accent swatch dots at top-start
            Row(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(10.dp),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(accent)
                )
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(secondary)
                )
            }

            if (selected) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp)
                        .size(24.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = "Selected theme",
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(15.dp)
                    )
                }
            }

            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 9.dp)
            ) {
                Text(
                    text = mode.displayName,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = titleColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = mode.subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = subtitleColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun SettingsActionRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    iconTint: androidx.compose.ui.graphics.Color,
    title: String,
    subtitle: String? = null,
    showBadge: Boolean = false,
    isLoading: Boolean = false,
    tag: String? = null,
    onClick: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .then(if (tag != null) Modifier.testTag(tag) else Modifier)
            .pressScale(interaction, 0.985f)
            .clip(RoundedCornerShape(10.dp))
            .clickable(
                interactionSource = interaction,
                indication = androidx.compose.material3.ripple(),
                onClick = onClick
            )
            .padding(horizontal = 4.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = iconTint)
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (isLoading) {
            CircularProgressIndicator(
                modifier = Modifier
                    .size(18.dp)
                    .testTag("settings_row_loading"),
                strokeWidth = 2.2.dp
            )
        } else if (showBadge) {
            val reducedMotion = rememberReducedMotion()
            StarlightPulseDot(
                color = MaterialTheme.colorScheme.primary,
                reducedMotion = reducedMotion,
                size = 11.dp
            )
        }
    }
}

@Composable
private fun CheckRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(checked = checked, onCheckedChange = onCheckedChange)
        Spacer(modifier = Modifier.width(8.dp))
        Text(label)
    }
}

@Composable
private fun SettingsSectionCard(
    title: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    content: @Composable () -> Unit
) {
    val reducedMotion = rememberReducedMotion()
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(animationSpec = LumaMotion.spec(reducedMotion, 210))
    ) {
        Column(modifier = Modifier.padding(LumaSpace.lg)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(modifier = Modifier.width(10.dp))
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            }
            Spacer(modifier = Modifier.height(10.dp))
            content()
        }
    }
}

@Composable
fun AddonsScreen(
    addons: List<AddonInfo>,
    onInstallUrl: (String) -> Unit,
    onInstallUblock: () -> Unit,
    onToggleAddon: (AddonInfo, Boolean) -> Unit,
    onUninstallAddon: (AddonInfo) -> Unit,
    onOpenOptions: (String) -> Unit,
    onBack: () -> Unit
) {
    var xpiUrl by remember { mutableStateOf("") }

    LibraryScaffold(title = "Firefox Add-ons", onBack = onBack) {
        LazyColumn(
            contentPadding = PaddingValues(LumaSpace.lg),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Column(modifier = Modifier.padding(LumaSpace.lg)) {
                        Text("Recommended Ad & Tracker Blocker", style = MaterialTheme.typography.titleMedium)
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Install uBlock Origin directly from Mozilla Add-ons via GeckoView WebExtensionController.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Button(
                            onClick = onInstallUblock,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                        ) {
                            Text("Install uBlock Origin")
                        }
                    }
                }
            }

            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Column(modifier = Modifier.padding(LumaSpace.lg)) {
                        Text("Install from .xpi URL", style = MaterialTheme.typography.titleMedium)
                        Spacer(modifier = Modifier.height(8.dp))
                        OutlinedTextField(
                            value = xpiUrl,
                            onValueChange = { xpiUrl = it },
                            label = { Text("https://.../*.xpi") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        OutlinedButton(
                            onClick = {
                                if (xpiUrl.isNotBlank()) {
                                    onInstallUrl(xpiUrl)
                                    xpiUrl = ""
                                }
                            },
                            enabled = xpiUrl.isNotBlank(),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                        ) {
                            Text("Install Add-on")
                        }
                    }
                }
            }

            item {
                Text(
                    text = "Installed Add-ons (${addons.size})",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }

            items(addons, key = { it.id }) { ext ->
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${ext.name} ${ext.version}".trim(),
                                    style = MaterialTheme.typography.titleMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (ext.description.isNotBlank()) {
                                    Text(
                                        text = ext.description,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            Switch(
                                checked = ext.enabled,
                                onCheckedChange = { onToggleAddon(ext, it) }
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End
                        ) {
                            if (!ext.optionsPageUrl.isNullOrBlank()) {
                                TextButton(
                                    onClick = { onOpenOptions(ext.optionsPageUrl) },
                                    modifier = Modifier.minimumInteractiveComponentSize()
                                ) {
                                    Text("Options")
                                }
                            }
                            if (!ext.isBuiltIn) {
                                IconButton(
                                    onClick = { onUninstallAddon(ext) },
                                    modifier = Modifier.minimumInteractiveComponentSize()
                                ) {
                                    Icon(Icons.Rounded.Delete, contentDescription = "Uninstall add-on")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun AboutScreen(onBack: () -> Unit) {
    val geckoVersion = remember { GeckoEngineManager.getGeckoVersion() }
    LibraryScaffold(title = "About LumaBrowser", onBack = onBack) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(LumaSpace.lg),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Image(
                            painter = painterResource(id = R.drawable.ic_luma_logo),
                            contentDescription = "LumaBrowser logo",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .size(56.dp)
                                .aspectRatio(1f)
                                .clip(RoundedCornerShape(14.dp))
                                .background(LumaBrandNavy)
                        )
                        Spacer(modifier = Modifier.width(14.dp))
                        Column {
                            Text("LumaBrowser ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})", style = MaterialTheme.typography.headlineSmall)
                            Text(
                                text = "Engine: $geckoVersion",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                    Text(
                        text = "Package: ${BuildConfig.APPLICATION_ID}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}
