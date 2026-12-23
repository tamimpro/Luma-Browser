package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.DisposableEffect
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.BrightnessLow
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Contrast
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.automirrored.rounded.ExitToApp
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FormatSize
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Https
import androidx.compose.material.icons.rounded.Info
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PlayCircleOutline
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.RadioButtonChecked
import androidx.compose.material.icons.rounded.RestartAlt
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
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.R
import com.example.core.AudioCapabilities
import com.example.core.AudioEqPreset
import com.example.core.AudioQualityPolicy
import com.example.core.BrowserSettings
import com.example.core.DarkWebsitePolicy
import com.example.core.DefaultBrowserHelper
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
import com.example.ui.components.pressScale
import com.example.ui.components.rememberReducedMotion
import com.example.ui.theme.LumaBrandNavy
import com.example.ui.theme.LumaSpace
import com.example.ui.theme.artworkDrawableRes
import com.example.ui.theme.previewAccentColor
import com.example.ui.theme.previewBackgroundColor
import com.example.ui.theme.previewSecondaryColor
import com.example.ui.SettingsDeepLink
import com.example.update.AppUpdateState
import kotlinx.coroutines.delay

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
    onSetLockScreenVfxEnabled: (Boolean) -> Unit = {},
    onSetEnhancedVideoPlayerEnabled: (Boolean) -> Unit = {},
    onResetThemeDefaults: () -> Unit = {},
    onOpenDownloads: () -> Unit = {},
    onOpenAddons: () -> Unit,
    installedWebAppsCount: Int = 0,
    onOpenInstalledWebApps: () -> Unit = {},
    onOpenTips: () -> Unit = {},
    onOpenAbout: () -> Unit,
    initialDeepLink: SettingsDeepLink? = null,
    onConsumeDeepLink: () -> Unit = {},
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var defaultBrowserStatus by remember { mutableStateOf(DefaultBrowserHelper.getStatus(context)) }
    var showAlreadyDefaultInfo by remember { mutableStateOf(false) }
    var showDefaultBrowserFallbackInfo by remember { mutableStateOf(false) }
    val searchFocusRequester = remember { FocusRequester() }
    var pendingSearchFocus by remember { mutableStateOf(false) }

    val defaultBrowserLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        defaultBrowserStatus = DefaultBrowserHelper.getStatus(context)
    }

    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                defaultBrowserStatus = DefaultBrowserHelper.getStatus(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    var activeGroup by remember { mutableStateOf<SettingsGroup?>(null) }
    var searchQuery by remember { mutableStateOf("") }
    var highlightItemId by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(initialDeepLink) {
        val link = initialDeepLink ?: return@LaunchedEffect
        if (link.focusSearch) {
            activeGroup = null
            highlightItemId = null
            pendingSearchFocus = true
        } else if (link.group != null) {
            searchQuery = ""
            activeGroup = link.group
            highlightItemId = link.itemId
        } else {
            activeGroup = null
            highlightItemId = null
            pendingSearchFocus = false
        }
        onConsumeDeepLink()
    }

    val handleDefaultBrowserClick: () -> Unit = {
        val latest = DefaultBrowserHelper.getStatus(context)
        defaultBrowserStatus = latest
        if (latest.isDefault) {
            showAlreadyDefaultInfo = true
        } else {
            val reqIntent = DefaultBrowserHelper.createRequestDefaultBrowserIntent(context)
            if (reqIntent == null) {
                showDefaultBrowserFallbackInfo = true
            } else {
                val launched = runCatching {
                    defaultBrowserLauncher.launch(reqIntent)
                    true
                }.getOrDefault(false)
                if (!launched) {
                    val fallback = DefaultBrowserHelper.createFallbackDefaultAppsIntent(context)
                    val fallbackOk = fallback != null && runCatching {
                        defaultBrowserLauncher.launch(fallback)
                        true
                    }.getOrDefault(false)
                    if (!fallbackOk) {
                        showDefaultBrowserFallbackInfo = true
                    }
                }
            }
        }
    }

    LaunchedEffect(pendingSearchFocus, activeGroup) {
        if (pendingSearchFocus && activeGroup == null) {
            delay(180L)
            runCatching { searchFocusRequester.requestFocus() }
            pendingSearchFocus = false
        }
    }

    var showWebRtcWarning by remember { mutableStateOf(false) }
    var showCustomDohDialog by remember { mutableStateOf(false) }
    var showClearDataDialog by remember { mutableStateOf(false) }
    var showClearPermissionsDialog by remember { mutableStateOf(false) }
    var showClearPopupAllowlistDialog by remember { mutableStateOf(false) }
    var showResetThemeDialog by remember { mutableStateOf(false) }
    var showSitePermissionsDialog by remember { mutableStateOf(false) }
    var showAddSiteControlDialog by remember { mutableStateOf(false) }
    var showAddPopupSiteDialog by remember { mutableStateOf(false) }

    // System back returns from sub-page to category hub, then exits Settings.
    BackHandler(enabled = activeGroup != null) {
        activeGroup = null
        highlightItemId = null
    }

    // Briefly highlight the setting navigated to from search, then fade out.
    LaunchedEffect(highlightItemId, activeGroup) {
        val current = highlightItemId
        if (current != null && activeGroup != null) {
            delay(1_800L)
            if (highlightItemId == current) {
                highlightItemId = null
            }
        }
    }

    val geckoVersion = remember { GeckoEngineManager.getGeckoVersion() }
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

    val systemDarkForBadge = isSystemInDarkTheme()
    val currentValues = remember(
        settings,
        systemDarkForBadge,
        sitePermissions.size,
        siteSettings.size,
        siteDarkOverrides.size,
        updateValueText,
        geckoVersion
    ) {
        mapOf(
            "search_engine" to settings.searchEngine.displayName,
            "homepage_startup" to SettingsCatalog.HOMEPAGE_DISPLAY,
            "language" to SettingsCatalog.LANGUAGE_DISPLAY,
            "confirm_before_exit" to if (settings.confirmBeforeExit) "ON" else "OFF",
            "firefox_addons" to "Extensions",
            "theme_picker" to settings.themeMode.displayName,
            "site_dark_mode" to if (siteDarkOverrides.isEmpty()) {
                DarkWebsitePolicy.settingsModeBadge(settings.themeMode, isSystemDark = systemDarkForBadge)
            } else {
                "${siteDarkOverrides.size} overrides"
            },
            "text_size" to "$clampedZoom%",
            "toolbar_url_bar" to SettingsCatalog.TOOLBAR_BEHAVIOR_DISPLAY,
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
            "audio_quality" to if (settings.audioEqEnabled) settings.audioEqPreset.label else if (settings.preferMaxAudioQuality) "Max" else "Standard",
            "aod_vfx" to if (settings.aodAudioVisualEnabled) "ON" else "OFF",
            "lock_screen_vfx" to if (settings.lockScreenVfxEnabled) "ON" else "OFF",
            "download_manager" to "Open downloads",
            "download_location" to SettingsCatalog.DOWNLOAD_LOCATION_DISPLAY,
            "check_updates" to updateValueText,
            "update_prompt_toggle" to if (settings.entryUpdatePromptsEnabled) "ON" else "OFF",
            "app_version" to "v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
            "geckoview_version" to geckoVersion,
            "tips" to "15 tips",
            "about_app" to "LumaBrowser"
        )
    }

    val groupValueSummary: (SettingsGroup) -> String = { group ->
        when (group) {
            SettingsGroup.GENERAL -> "${settings.searchEngine.displayName} | Exit warn ${if (settings.confirmBeforeExit) "ON" else "OFF"}"
            SettingsGroup.APPEARANCE -> "${settings.themeMode.displayName} | Text $clampedZoom%"
            SettingsGroup.PRIVACY_SECURITY -> "${settings.privacyLevel.title.substringBefore(" (")} | DoH ${settings.dohProvider.displayName}"
            SettingsGroup.MEDIA_DOWNLOADS -> "BG ${if (settings.backgroundPlayEnabled) "ON" else "OFF"} | ${if (settings.backgroundCrossfadeEnabled) "Fade ${settings.backgroundCrossfadeSeconds}s" else "Fade OFF"}"
            SettingsGroup.UPDATES_ABOUT -> "v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) | Prompt ${if (settings.entryUpdatePromptsEnabled) "ON" else "OFF"}"
        }
    }

    val groupIcon: (SettingsGroup) -> ImageVector = { group ->
        when (group) {
            SettingsGroup.GENERAL -> Icons.Rounded.Tune
            SettingsGroup.APPEARANCE -> Icons.Rounded.Palette
            SettingsGroup.PRIVACY_SECURITY -> Icons.Rounded.Shield
            SettingsGroup.MEDIA_DOWNLOADS -> Icons.Rounded.GraphicEq
            SettingsGroup.UPDATES_ABOUT -> Icons.Rounded.SystemUpdate
        }
    }

    val itemIcon: (String) -> ImageVector = { id ->
        when (id) {
            "default_browser" -> if (defaultBrowserStatus.isDefault) Icons.Rounded.CheckCircle else Icons.Rounded.Public
            "search_engine" -> Icons.Rounded.Search
            "confirm_before_exit" -> Icons.AutoMirrored.Rounded.ExitToApp
            "firefox_addons" -> Icons.Rounded.Extension
            "homepage_startup" -> Icons.Rounded.Home
            "language" -> Icons.Rounded.Language
            "theme_picker" -> Icons.Rounded.Palette
            "text_size" -> Icons.Rounded.FormatSize
            "site_dark_mode" -> Icons.Rounded.Contrast
            "toolbar_url_bar" -> Icons.Rounded.WebAsset
            "reset_theme_defaults" -> Icons.Rounded.RestartAlt
            "privacy_level" -> Icons.Rounded.Shield
            "https_only" -> Icons.Rounded.Https
            "secure_dns" -> Icons.Rounded.Dns
            "webrtc" -> Icons.Rounded.Videocam
            "popups" -> Icons.Rounded.Block
            "site_permissions" -> Icons.Rounded.VerifiedUser
            "site_controls" -> Icons.Rounded.Tune
            "clear_data" -> Icons.Rounded.Delete
            "background_play" -> Icons.Rounded.PlayCircleOutline
            "crossfade" -> Icons.Rounded.RadioButtonChecked
            "aod_vfx" -> Icons.Rounded.BrightnessLow
            "lock_screen_vfx" -> Icons.Rounded.Lock
            "audio_quality" -> Icons.Rounded.GraphicEq
            "download_manager" -> Icons.Rounded.Download
            "download_location" -> Icons.Rounded.Folder
            "check_updates" -> Icons.Rounded.SystemUpdate
            "update_prompt_toggle" -> Icons.Rounded.NotificationsActive
            "tips" -> Icons.Rounded.AutoAwesome
            "geckoview_version" -> Icons.Rounded.Security
            else -> Icons.Rounded.Info
        }
    }

    val hubListState = rememberLazyListState()
    val generalListState = rememberLazyListState()
    val appearanceListState = rememberLazyListState()
    val privacyListState = rememberLazyListState()
    val mediaListState = rememberLazyListState()
    val updatesListState = rememberLazyListState()
    val reducedMotion = rememberReducedMotion()

    LibraryScaffold(
        title = activeGroup?.title ?: "Settings",
        onBack = {
            if (activeGroup != null) {
                activeGroup = null
                highlightItemId = null
            } else {
                onBack()
            }
        }
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clipToBounds()
        ) {
            AnimatedContent(
                targetState = activeGroup,
                transitionSpec = {
                    val forward = targetState != null && initialState == null
                    if (reducedMotion) {
                        ContentTransform(fadeIn(), fadeOut())
                    } else if (forward) {
                        (slideInHorizontally(LumaMotion.spec(false, 260)) { it / 3 } + fadeIn(LumaMotion.spec(false, 200)))
                            .togetherWith(slideOutHorizontally(LumaMotion.spec(false, 240)) { -it / 5 } + fadeOut(LumaMotion.spec(false, 160)))
                    } else {
                        (slideInHorizontally(LumaMotion.spec(false, 260)) { -it / 5 } + fadeIn(LumaMotion.spec(false, 200)))
                            .togetherWith(slideOutHorizontally(LumaMotion.spec(false, 240)) { it / 3 } + fadeOut(LumaMotion.spec(false, 160)))
                    }
                },
                label = "settingsPageTransition",
                modifier = Modifier.fillMaxSize()
            ) { pageGroup ->
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.TopCenter
                ) {
                    if (pageGroup == null) {
                        val isSearching = searchQuery.isNotBlank()
                        val searchResults = remember(searchQuery, currentValues) {
                            SettingsCatalog.search(searchQuery, currentValues)
                        }
                        val matchesDefaultBrowser = remember(searchQuery, defaultBrowserStatus) {
                            isSearching && SettingsCatalog.matchesTopLevelDefaultBrowser(searchQuery, defaultBrowserStatus.label)
                        }
                        val matchesTips = remember(searchQuery) {
                            isSearching && SettingsCatalog.matchesTopLevelTips(searchQuery)
                        }
                        val totalSearchCount = searchResults.size +
                            (if (matchesDefaultBrowser) 1 else 0) +
                            (if (matchesTips) 1 else 0)

                        LazyColumn(
                            state = hubListState,
                            contentPadding = PaddingValues(horizontal = LumaSpace.lg, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier
                                .fillMaxSize()
                                .widthIn(max = 760.dp)
                                .clipToBounds()
                                .testTag("settings_category_list")
                        ) {
                            item(key = "settings_search_bar") {
                                Column(
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(bottom = 2.dp)
                                ) {
                                    OutlinedTextField(
                                        value = searchQuery,
                                        onValueChange = { searchQuery = it },
                                        singleLine = true,
                                        placeholder = { Text("Search all settings...") },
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
                                            .focusRequester(searchFocusRequester)
                                            .testTag("settings_search_input")
                                    )
                                    if (isSearching) {
                                        Text(
                                            text = "$totalSearchCount result${if (totalSearchCount == 1) "" else "s"} across all categories",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.78f),
                                            modifier = Modifier.padding(horizontal = 4.dp)
                                        )
                                    }
                                }
                            }

                            if (!isSearching) {
                                item(key = "hub_default_browser_row") {
                                    val isDefault = defaultBrowserStatus.isDefault
                                    SettingsCardContainer(tag = "settings_item_default_browser") {
                                        SettingsNavRow(
                                            icon = if (isDefault) Icons.Rounded.CheckCircle else Icons.Rounded.Public,
                                            iconTint = if (isDefault) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary,
                                            title = "Set as default browser",
                                            subtitle = if (isDefault) {
                                                "Confirmed. Web links from other apps open in LumaBrowser."
                                            } else {
                                                "Open http and https links from other apps in LumaBrowser."
                                            },
                                            valueBadge = defaultBrowserStatus.label,
                                            showChevron = !isDefault,
                                            tag = "default_browser_row",
                                            onClick = handleDefaultBrowserClick
                                        )
                                    }
                                }

                                items(SettingsGroup.entries, key = { "cat_${it.id}" }) { group ->
                                    val count = remember(group) { SettingsCatalog.itemsInGroup(group).size }
                                    val hasUpdateBadge = group == SettingsGroup.UPDATES_ABOUT &&
                                        (updateState is AppUpdateState.Available || updateState is AppUpdateState.ReadyToInstall)
                                    SettingsCategoryCard(
                                        group = group,
                                        icon = groupIcon(group),
                                        currentValueSummary = groupValueSummary(group),
                                        itemCount = count,
                                        badgeDot = hasUpdateBadge,
                                        onClick = {
                                            highlightItemId = null
                                            activeGroup = group
                                        }
                                    )
                                }

                                item(key = "hub_tips_row") {
                                    SettingsCardContainer(tag = "settings_item_tips") {
                                        SettingsNavRow(
                                            icon = Icons.Rounded.AutoAwesome,
                                            iconTint = MaterialTheme.colorScheme.primary,
                                            title = "Tips and Highlights",
                                            subtitle = "Interactive guide to tab groups, privacy, audio, downloads, and more",
                                            valueBadge = "15 tips",
                                            tag = "open_tips_button",
                                            onClick = onOpenTips
                                        )
                                    }
                                }

                                item(key = "hub_version_footer") {
                                    Text(
                                        text = "LumaBrowser v${BuildConfig.VERSION_NAME} (code ${BuildConfig.VERSION_CODE}) | $geckoVersion",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.62f),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(top = 8.dp, bottom = 18.dp, start = 4.dp, end = 4.dp)
                                    )
                                }
                            } else if (totalSearchCount == 0) {
                                item(key = "settings_empty_search") {
                                    SettingsCardContainer(tag = "settings_empty_search_state") {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(vertical = 12.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Search,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(34.dp)
                                            )
                                            Text(
                                                text = "No settings match \"${searchQuery.trim()}\"",
                                                style = MaterialTheme.typography.titleMedium,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                            Text(
                                                text = "Try Nebula, DNS, Custom, WebRTC, EQ, downloads, or updates. (There is no custom theme editor.)",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.78f)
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
                            } else {
                                if (matchesDefaultBrowser) {
                                    item(key = "res_default_browser_hub") {
                                        SettingsSearchResultCard(
                                            item = SettingsCatalog.defaultBrowserHubItem,
                                            icon = if (defaultBrowserStatus.isDefault) Icons.Rounded.CheckCircle else Icons.Rounded.Public,
                                            currentValue = defaultBrowserStatus.label,
                                            groupLabel = "Settings",
                                            onClick = handleDefaultBrowserClick
                                        )
                                    }
                                }
                                if (matchesTips) {
                                    item(key = "res_tips_hub") {
                                        SettingsSearchResultCard(
                                            item = SettingsCatalog.tipsHubItem,
                                            icon = Icons.Rounded.AutoAwesome,
                                            currentValue = "15 tips",
                                            groupLabel = "Settings",
                                            onClick = onOpenTips
                                        )
                                    }
                                }
                                items(searchResults, key = { "res_${it.item.id}" }) { result ->
                                    SettingsSearchResultCard(
                                        item = result.item,
                                        icon = itemIcon(result.item.id),
                                        currentValue = result.currentValue,
                                        onClick = {
                                            highlightItemId = result.item.id
                                            activeGroup = result.item.group
                                        }
                                    )
                                }
                                item(key = "search_bottom_spacer") {
                                    Spacer(modifier = Modifier.height(24.dp))
                                }
                            }
                        }
                    } else {
                        when (pageGroup) {
                            SettingsGroup.GENERAL -> GeneralSettingsPage(
                                settings = settings,
                                listState = generalListState,
                                highlightItemId = highlightItemId,
                                onSelectSearchEngine = onSelectSearchEngine,
                                onSetConfirmBeforeExit = onSetConfirmBeforeExit,
                                onOpenAddons = onOpenAddons,
                                installedWebAppsCount = installedWebAppsCount,
                                onOpenInstalledWebApps = onOpenInstalledWebApps
                            )
                            SettingsGroup.APPEARANCE -> AppearanceSettingsPage(
                                settings = settings,
                                siteDarkOverrides = siteDarkOverrides,
                                listState = appearanceListState,
                                highlightItemId = highlightItemId,
                                onSelectTheme = onSelectTheme,
                                onSetTextZoom = onSetTextZoom,
                                onSetSiteDarkMode = onSetSiteDarkMode,
                                onToggleSiteForceDark = onToggleSiteForceDark,
                                onRequestResetThemeDefaults = { showResetThemeDialog = true }
                            )
                            SettingsGroup.PRIVACY_SECURITY -> PrivacySecuritySettingsPage(
                                settings = settings,
                                sitePermissions = sitePermissions,
                                siteSettings = siteSettings,
                                listState = privacyListState,
                                highlightItemId = highlightItemId,
                                onSelectPrivacyLevel = onSelectPrivacyLevel,
                                onSetHttpsOnly = onSetHttpsOnly,
                                onSelectDoh = onSelectDoh,
                                onShowCustomDohDialog = { showCustomDohDialog = true },
                                onSetWebRtc = onSetWebRtc,
                                onShowWebRtcWarning = { showWebRtcWarning = true },
                                onSetBlockPopups = onSetBlockPopups,
                                onDisallowPopupsForSite = onDisallowPopupsForSite,
                                onShowAddPopupSiteDialog = { showAddPopupSiteDialog = true },
                                onSetPermissionDefault = onSetPermissionDefault,
                                onShowSitePermissionsDialog = { showSitePermissionsDialog = true },
                                onToggleSitePermission = onToggleSitePermission,
                                onDeleteSitePermission = onDeleteSitePermission,
                                onUpsertSiteControl = onUpsertSiteControl,
                                onDeleteSiteControl = onDeleteSiteControl,
                                onShowAddSiteControlDialog = { showAddSiteControlDialog = true },
                                onShowClearDataDialog = { showClearDataDialog = true },
                                onShowClearPermissionsDialog = { showClearPermissionsDialog = true },
                                onShowClearPopupAllowlistDialog = { showClearPopupAllowlistDialog = true }
                            )
                            SettingsGroup.MEDIA_DOWNLOADS -> MediaDownloadsSettingsPage(
                                settings = settings,
                                audioCapabilities = audioCapabilities,
                                listState = mediaListState,
                                highlightItemId = highlightItemId,
                                onSetBackgroundPlay = onSetBackgroundPlay,
                                onSetBackgroundCrossfade = onSetBackgroundCrossfade,
                                onSetBackgroundCrossfadeSeconds = onSetBackgroundCrossfadeSeconds,
                                onSetAodAudioVisualEnabled = onSetAodAudioVisualEnabled,
                                onSetLockScreenVfxEnabled = onSetLockScreenVfxEnabled,
                                onSetEnhancedVideoPlayerEnabled = onSetEnhancedVideoPlayerEnabled,
                                onSetPreferMaxAudioQuality = onSetPreferMaxAudioQuality,
                                onSetAudioEqEnabled = onSetAudioEqEnabled,
                                onSelectAudioEqPreset = onSelectAudioEqPreset,
                                onSetAudioEqBand = onSetAudioEqBand,
                                onSetAudioLoudnessEnabled = onSetAudioLoudnessEnabled,
                                onSetAudioLoudnessGainMb = onSetAudioLoudnessGainMb,
                                onSetSpatialAudioEnabled = onSetSpatialAudioEnabled,
                                onOpenDownloads = onOpenDownloads
                            )
                            SettingsGroup.UPDATES_ABOUT -> UpdatesAboutSettingsPage(
                                settings = settings,
                                updateState = updateState,
                                updateValueText = updateValueText,
                                geckoVersion = geckoVersion,
                                listState = updatesListState,
                                highlightItemId = highlightItemId,
                                onCheckForUpdates = onCheckForUpdates,
                                onSetEntryUpdatePrompts = onSetEntryUpdatePrompts,
                                onOpenAbout = onOpenAbout
                            )
                        }
                    }
                }
            }
        }
    }

    if (showAlreadyDefaultInfo) {
        AlertDialog(
            onDismissRequest = { showAlreadyDefaultInfo = false },
            icon = {
                Icon(
                    imageVector = Icons.Rounded.CheckCircle,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.secondary
                )
            },
            title = { Text("Already your default browser") },
            text = {
                Text(
                    "LumaBrowser is currently set as your device's default browser for http and https links. " +
                        "To pick a different browser, open Android Settings > Apps > Default apps > Browser app."
                )
            },
            confirmButton = {
                TextButton(
                    onClick = { showAlreadyDefaultInfo = false },
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Text("OK")
                }
            }
        )
    }

    if (showDefaultBrowserFallbackInfo) {
        AlertDialog(
            onDismissRequest = { showDefaultBrowserFallbackInfo = false },
            title = { Text("Default browser settings") },
            text = {
                Text(
                    "Android did not open the browser role prompt on this device. " +
                        "You can select LumaBrowser manually under Android Settings > Apps > Default apps > Browser app."
                )
            },
            confirmButton = {
                TextButton(
                    onClick = { showDefaultBrowserFallbackInfo = false },
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Text("OK")
                }
            }
        )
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
                Text("This resets your theme to Nebula, sets text size back to 100%, and clears all saved per-site dark mode overrides. Cancel makes no changes.")
            },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    ),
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
                Text("This permanently removes all ${sitePermissions.size} remembered allow/block permission decisions. Sites will ask again next time. Cancel makes no changes.")
            },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    ),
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

    if (showClearPopupAllowlistDialog) {
        val sitesToClear = remember(settings.popupAllowedSites) { settings.popupAllowedSites.toList() }
        AlertDialog(
            onDismissRequest = { showClearPopupAllowlistDialog = false },
            title = { Text("Clear popup allow list?") },
            text = {
                Text("This removes all ${sitesToClear.size} sites allowed to open popups. Popups will be blocked on those sites again. Cancel makes no changes.")
            },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    ),
                    onClick = {
                        showClearPopupAllowlistDialog = false
                        sitesToClear.forEach { onDisallowPopupsForSite(it) }
                    },
                    modifier = Modifier.testTag("confirm_clear_popup_allowlist_button")
                ) { Text("Clear list") }
            },
            dismissButton = {
                TextButton(onClick = { showClearPopupAllowlistDialog = false }) { Text("Cancel") }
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
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "Selected items will be permanently removed. Cancel makes no changes.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    CheckRow("Browsing history", cHist) { cHist = it }
                    CheckRow("Cookies and logins", cCookies) { cCookies = it }
                    CheckRow("Cached images and files", cCache) { cCache = it }
                    CheckRow("Offline site storage", cSite) { cSite = it }
                }
            },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    ),
                    enabled = cHist || cCookies || cCache || cSite,
                    onClick = {
                        showClearDataDialog = false
                        onClearData(cHist, cCookies, cCache, cSite)
                    }
                ) { Text("Clear") }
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
internal fun ThemePreviewGrid(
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
                                .background(Color.Black)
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
