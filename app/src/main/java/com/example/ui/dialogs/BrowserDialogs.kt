package com.example.ui.dialogs

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AddToHomeScreen
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChromeReaderMode
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DesktopWindows
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.FindInPage
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Tab
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.R
import com.example.core.BlockedPopupEntry
import com.example.core.BrowserSettings
import com.example.core.BrowserTab
import com.example.core.DarkWebsitePolicy
import com.example.core.GoogleDomainPolicy
import com.example.core.GroupColor
import com.example.core.PageSecurityState
import com.example.core.SiteControlRule
import com.example.core.SiteDarkMode
import com.example.core.SiteTrackingPolicy
import com.example.core.TabGroup
import com.example.core.UrlUtils
import com.example.data.ShortcutEntity
import com.example.engine.ContextMenuRequest
import com.example.engine.PendingAddonInstall
import com.example.engine.SitePermissionRequest
import com.example.engine.WebPromptRequest
import com.example.ui.components.LumaMotion
import com.example.ui.components.pressScale
import com.example.ui.components.rememberReducedMotion
import com.example.ui.theme.LumaBrandNavy
import com.example.ui.theme.LumaSpace
import com.example.update.AppUpdateState
import com.example.update.AppUpdater

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BrowserMenuSheet(
    tab: BrowserTab?,
    isBookmarked: Boolean,
    onDismiss: () -> Unit,
    onBack: () -> Unit,
    onForward: () -> Unit,
    onReloadOrStop: () -> Unit,
    onNewTab: () -> Unit,
    onNewPrivateTab: () -> Unit,
    onNewDarkWebTab: () -> Unit = {},
    onGoHome: () -> Unit,
    onToggleBookmark: () -> Unit,
    onOpenBookmarks: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenDownloads: () -> Unit,
    onOpenOfflineLibrary: () -> Unit = {},
    onOpenAddons: () -> Unit,
    onOpenQr: () -> Unit,
    onFindInPage: () -> Unit,
    onToggleDesktopMode: () -> Unit,
    onToggleReaderMode: () -> Unit,
    onTranslatePage: () -> Unit,
    onSaveAsPdf: () -> Unit,
    onPinToHomeScreen: () -> Unit,
    isInstallablePwa: Boolean = false,
    onShare: () -> Unit,
    onCopyLink: () -> Unit,
    onOpenShield: () -> Unit = {},
    hasUpdateBadge: Boolean = false,
    onOpenSettings: () -> Unit
) {
    val onWebPage = tab != null && tab.hasCommittedPage
    val isFtpPage = tab?.isFtpPage == true
    val reducedMotion = rememberReducedMotion()
    var revealed by remember { mutableStateOf(reducedMotion) }
    LaunchedEffect(Unit) { revealed = true }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val verticalScrollState = rememberScrollState()
    val surfaceColor = MaterialTheme.colorScheme.surface

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = surfaceColor,
        contentWindowInsets = { WindowInsets(0, 0, 0, 0) },
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
        ) {
            val maxSheetListHeight = (maxHeight * 0.85f).coerceAtLeast(240.dp)
            Box(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = maxSheetListHeight)
                        .verticalScroll(verticalScrollState)
                        .padding(horizontal = LumaSpace.lg, vertical = LumaSpace.xs)
                ) {
                // Only show the horizontal quick-action strip when on a web or FTP page
                if (onWebPage) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(LumaSpace.sm)
                    ) {
                        QuickActionChip(
                            icon = Icons.AutoMirrored.Rounded.ArrowBack,
                            label = "Back",
                            enabled = true,
                            onClick = { onDismiss(); onBack() }
                        )
                        if (!isFtpPage) {
                            QuickActionChip(
                                icon = Icons.AutoMirrored.Rounded.ArrowForward,
                                label = "Forward",
                                enabled = tab.canGoForward,
                                onClick = { onDismiss(); onForward() }
                            )
                        }
                        QuickActionChip(
                            icon = if (tab.isLoading) Icons.Rounded.Close else Icons.Rounded.Refresh,
                            label = if (tab.isLoading) "Stop" else "Reload",
                            onClick = { onDismiss(); onReloadOrStop() }
                        )
                        QuickActionChip(
                            icon = if (isBookmarked) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                            label = if (isBookmarked) "Saved" else "Bookmark",
                            onClick = { onDismiss(); onToggleBookmark() }
                        )
                        QuickActionChip(
                            icon = Icons.Rounded.Home,
                            label = "Home",
                            onClick = { onDismiss(); onGoHome() }
                        )
                        QuickActionChip(
                            icon = Icons.Rounded.ContentCopy,
                            label = "Copy link",
                            onClick = { onDismiss(); onCopyLink() }
                        )
                        if (!isFtpPage) {
                            QuickActionChip(
                                icon = Icons.Rounded.ChromeReaderMode,
                                label = "Reader",
                                onClick = { onDismiss(); onToggleReaderMode() }
                            )
                            QuickActionChip(
                                icon = Icons.Rounded.Translate,
                                label = "Translate",
                                onClick = { onDismiss(); onTranslatePage() }
                            )
                            QuickActionChip(
                                icon = Icons.Rounded.PictureAsPdf,
                                label = "Save PDF",
                                onClick = { onDismiss(); onSaveAsPdf() }
                            )
                            QuickActionChip(
                                icon = Icons.Rounded.AddToHomeScreen,
                                label = "Pin site",
                                onClick = { onDismiss(); onPinToHomeScreen() }
                            )
                        }
                        QuickActionChip(
                            icon = Icons.Rounded.QrCodeScanner,
                            label = "Scan QR",
                            onClick = { onDismiss(); onOpenQr() }
                        )
                    }

                    if (!isFtpPage) {
                        Spacer(modifier = Modifier.height(LumaSpace.sm))
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .clickable {
                                    onDismiss()
                                    onOpenShield()
                                }
                                .testTag("menu_shield_row")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Shield,
                                    contentDescription = "Site security and trackers",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Site Security & Certificate",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = "${tab.blockedTrackersCount} trackers & ads blocked on this page",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.testTag("menu_tracker_count")
                                    )
                                }
                            }
                        }
                    }

                    HorizontalDivider(
                        modifier = Modifier.padding(vertical = LumaSpace.md),
                        color = MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)
                    )
                }

                // Primary menu items in predictable order, hiding page-only items cleanly on Home
                AnimatedMenuEntry(visible = revealed, index = 0, reducedMotion = reducedMotion) {
                    MenuRow(
                        icon = Icons.Rounded.Add,
                        label = "New tab",
                        tag = "menu_new_tab",
                        onClick = { onDismiss(); onNewTab() }
                    )
                }
                AnimatedMenuEntry(visible = revealed, index = 1, reducedMotion = reducedMotion) {
                    MenuRow(
                        icon = Icons.Rounded.VisibilityOff,
                        label = "New private tab",
                        tag = "menu_new_private_tab",
                        onClick = { onDismiss(); onNewPrivateTab() }
                    )
                }
                AnimatedMenuEntry(visible = revealed, index = 2, reducedMotion = reducedMotion) {
                    MenuRow(
                        icon = Icons.Rounded.Security,
                        label = "New DarkWeb tab",
                        tag = "menu_new_darkweb_tab",
                        onClick = { onDismiss(); onNewDarkWebTab() }
                    )
                }
                AnimatedMenuEntry(visible = revealed, index = 3, reducedMotion = reducedMotion) {
                    MenuRow(
                        icon = Icons.Rounded.Bookmark,
                        label = "Bookmarks",
                        tag = "menu_bookmarks",
                        onClick = { onDismiss(); onOpenBookmarks() }
                    )
                }
                AnimatedMenuEntry(visible = revealed, index = 4, reducedMotion = reducedMotion) {
                    MenuRow(
                        icon = Icons.Rounded.History,
                        label = "History",
                        tag = "menu_history",
                        onClick = { onDismiss(); onOpenHistory() }
                    )
                }
                AnimatedMenuEntry(visible = revealed, index = 5, reducedMotion = reducedMotion) {
                    MenuRow(
                        icon = Icons.Rounded.Download,
                        label = "Downloads",
                        tag = "menu_downloads",
                        onClick = { onDismiss(); onOpenDownloads() }
                    )
                }
                AnimatedMenuEntry(visible = revealed, index = 5, reducedMotion = reducedMotion) {
                    MenuRow(
                        icon = Icons.Rounded.Download,
                        label = "Offline Library",
                        tag = "menu_offline_library",
                        onClick = { onDismiss(); onOpenOfflineLibrary() }
                    )
                }
                AnimatedMenuEntry(visible = revealed, index = 6, reducedMotion = reducedMotion) {
                    MenuRow(
                        icon = Icons.Rounded.Extension,
                        label = "Add-ons",
                        tag = "menu_addons",
                        onClick = { onDismiss(); onOpenAddons() }
                    )
                }
                if (!onWebPage) {
                    AnimatedMenuEntry(visible = revealed, index = 6, reducedMotion = reducedMotion) {
                        MenuRow(
                            icon = Icons.Rounded.QrCodeScanner,
                            label = "Scan QR code",
                            tag = "menu_scan_qr",
                            onClick = { onDismiss(); onOpenQr() }
                        )
                    }
                }

                if (onWebPage) {
                    HorizontalDivider(
                        modifier = Modifier.padding(vertical = LumaSpace.sm),
                        color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)
                    )

                    if (!isFtpPage) {
                        AnimatedMenuEntry(visible = revealed, index = 6, reducedMotion = reducedMotion) {
                            val interaction = remember { MutableInteractionSource() }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .pressScale(interaction, 0.985f)
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable(
                                        interactionSource = interaction,
                                        indication = androidx.compose.material3.ripple()
                                    ) {
                                        onDismiss()
                                        onToggleDesktopMode()
                                    }
                                    .padding(horizontal = 12.dp, vertical = 6.dp)
                                    .testTag("menu_desktop_mode"),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.DesktopWindows,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(modifier = Modifier.width(14.dp))
                                Text(
                                    text = "Desktop mode",
                                    style = MaterialTheme.typography.bodyLarge,
                                    modifier = Modifier.weight(1f)
                                )
                                Switch(
                                    checked = tab?.desktopMode == true,
                                    onCheckedChange = {
                                        onDismiss()
                                        onToggleDesktopMode()
                                    }
                                )
                            }
                        }

                        AnimatedMenuEntry(visible = revealed, index = 7, reducedMotion = reducedMotion) {
                            MenuRow(
                                icon = Icons.Rounded.FindInPage,
                                label = "Find in page",
                                tag = "menu_find_in_page",
                                onClick = { onDismiss(); onFindInPage() }
                            )
                        }
                        AnimatedMenuEntry(visible = revealed, index = 8, reducedMotion = reducedMotion) {
                            MenuRow(
                                icon = Icons.Rounded.AddToHomeScreen,
                                label = if (isInstallablePwa) "Install app" else "Add to Home screen",
                                tag = "menu_add_to_home_screen",
                                onClick = { onDismiss(); onPinToHomeScreen() }
                            )
                        }
                    }
                    AnimatedMenuEntry(visible = revealed, index = 9, reducedMotion = reducedMotion) {
                        MenuRow(
                            icon = Icons.Rounded.Share,
                            label = "Share",
                            tag = "menu_share",
                            onClick = { onDismiss(); onShare() }
                        )
                    }
                }

                HorizontalDivider(
                    modifier = Modifier.padding(vertical = LumaSpace.sm),
                    color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)
                )

                AnimatedMenuEntry(visible = revealed, index = 9, reducedMotion = reducedMotion) {
                    MenuRow(
                        icon = Icons.Rounded.Settings,
                        label = "Settings",
                        tint = MaterialTheme.colorScheme.primary,
                        tag = "menu_settings_item",
                        showBadge = hasUpdateBadge,
                        onClick = { onDismiss(); onOpenSettings() }
                    )
                }

                Spacer(modifier = Modifier.height(LumaSpace.xl))
            }

            if (verticalScrollState.canScrollBackward) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .height(16.dp)
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(surfaceColor, surfaceColor.copy(alpha = 0f))
                            )
                        )
                )
            }
            if (verticalScrollState.canScrollForward) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(24.dp)
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(surfaceColor.copy(alpha = 0f), surfaceColor)
                            )
                        )
                )
            }
            }
        }
    }
}

@Composable
private fun AnimatedMenuEntry(
    visible: Boolean,
    index: Int,
    reducedMotion: Boolean,
    content: @Composable () -> Unit
) {
    if (reducedMotion) {
        content()
    } else {
        AnimatedVisibility(
            visible = visible,
            enter = fadeIn(
                animationSpec = LumaMotion.spec(
                    reducedMotion = false,
                    durationMillis = 150,
                    delayMillis = (index * 10).coerceAtMost(70)
                )
            ) + slideInVertically(
                animationSpec = LumaMotion.spec(
                    reducedMotion = false,
                    durationMillis = 160,
                    delayMillis = (index * 10).coerceAtMost(70)
                ),
                initialOffsetY = { it / 5 }
            )
        ) {
            content()
        }
    }
}

@Composable
private fun QuickActionChip(
    icon: ImageVector,
    label: String,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier
            .heightIn(min = 48.dp)
            .alpha(if (enabled) 1f else 0.42f)
            .pressScale(interaction)
            .clip(RoundedCornerShape(14.dp))
            .clickable(
                enabled = enabled,
                interactionSource = interaction,
                indication = androidx.compose.material3.ripple(),
                onClick = onClick
            )
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
private fun MenuRow(
    icon: ImageVector,
    label: String,
    enabled: Boolean = true,
    tint: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    tag: String? = null,
    showBadge: Boolean = false,
    onClick: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .then(if (tag != null) Modifier.testTag(tag) else Modifier)
            .alpha(if (enabled) 1f else 0.42f)
            .pressScale(interaction, 0.985f)
            .clip(RoundedCornerShape(12.dp))
            .clickable(
                enabled = enabled,
                interactionSource = interaction,
                indication = androidx.compose.material3.ripple(),
                onClick = onClick
            )
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = tint)
        Spacer(modifier = Modifier.width(14.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f)
        )
        if (showBadge) {
            Box(
                modifier = Modifier
                    .size(9.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary)
                    .testTag("menu_update_badge")
            )
        }
    }
}

@Composable
fun SiteShieldDialog(
    tab: BrowserTab?,
    settings: BrowserSettings,
    siteRule: SiteControlRule? = null,
    onCopyUrl: (String) -> Unit = {},
    onUpdateSiteControl: (host: String, cookiesAllowed: Boolean, trackingPolicy: SiteTrackingPolicy, desktopMode: Boolean) -> Unit = { _, _, _, _ -> },
    onToggleSiteForceDark: (host: String, disabled: Boolean) -> Unit = { _, _ -> },
    onSetSiteDarkMode: (host: String, mode: SiteDarkMode) -> Unit = { _, _ -> },
    siteDarkStatus: com.example.core.SiteDarkStatusReport? = null,
    onDismiss: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val onPage = tab != null && tab.hasCommittedPage
    val isFtp = tab?.isFtpPage == true
    val isFtps = isFtp && tab?.url?.lowercase()?.startsWith("ftps://") == true
    val securityState = tab?.securityState ?: PageSecurityState.LOADING_NEUTRAL
    val hasMixedWarning = onPage && tab.hasMixedContentWarning
    val isSecureConnection = onPage && securityState == PageSecurityState.SECURE && !hasMixedWarning
    val isInsecureWarning = onPage && (securityState == PageSecurityState.INSECURE_WARNING || hasMixedWarning)
    val safeFullUrl = if (onPage) UrlUtils.stripUserinfo(tab.url) else ""
    val host = if (onPage) tab.host else "Start page"
    val controlHost = if (onPage && !isFtp) GoogleDomainPolicy.canonicalControlHost(tab.url) else ""
    val darkSiteHost = if (onPage && !isFtp) DarkWebsitePolicy.canonicalHostKey(tab.url) else ""
    val isDarkTheme = DarkWebsitePolicy.isDarkThemeActive(
        themeMode = settings.themeMode,
        isPrivateMode = tab?.isPrivate == true,
        isSystemDark = isSystemInDarkTheme()
    )
    val currentSiteDarkMode = if (darkSiteHost.isNotBlank()) {
        DarkWebsitePolicy.siteDarkModeForHost(
            urlOrHost = darkSiteHost,
            siteDarkModes = settings.siteDarkModes,
            disabledHosts = settings.forceDarkDisabledHosts
        )
    } else {
        SiteDarkMode.AUTO
    }
    val isYt = onPage && GoogleDomainPolicy.isYoutubeHost(tab.url)
    val effectiveTpEnabled = if (onPage && !isFtp) {
        GoogleDomainPolicy.shouldEnableTrackingProtection(tab.url, settings.privacyLevel, siteRule)
    } else {
        true
    }
    val cookiesAllowed = siteRule?.cookiesAllowed ?: true
    val policy = siteRule?.trackingPolicy ?: SiteTrackingPolicy.GLOBAL_DEFAULT
    val desktop = siteRule?.desktopMode ?: (tab?.desktopMode == true)
    val certInfo = tab?.certificateInfo

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = when {
                    !onPage || isSecureConnection -> Icons.Rounded.Lock
                    isInsecureWarning -> Icons.Rounded.LockOpen
                    else -> Icons.Rounded.Shield
                },
                contentDescription = null,
                tint = when {
                    isInsecureWarning -> MaterialTheme.colorScheme.error
                    !onPage || isSecureConnection -> MaterialTheme.colorScheme.primary
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                }
            )
        },
        title = {
            Text(
                text = host,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.testTag("cert_sheet_host")
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .testTag("site_shield_dialog_content"),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = if (isInsecureWarning) Icons.Rounded.LockOpen else Icons.Rounded.Lock,
                        contentDescription = null,
                        tint = when {
                            isInsecureWarning -> MaterialTheme.colorScheme.error
                            !onPage || isSecureConnection -> MaterialTheme.colorScheme.primary
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = when {
                            !onPage -> "Local start page"
                            hasMixedWarning -> "Mixed content detected: connection not fully secure"
                            isFtps && isSecureConnection -> "Encrypted FTPS connection (TLS)"
                            isFtp -> "Plain FTP connection (unencrypted)"
                            isSecureConnection -> "Encrypted HTTPS connection"
                            isInsecureWarning -> "Connection is not encrypted"
                            else -> "Checking connection security…"
                        },
                        style = MaterialTheme.typography.bodyMedium
                    )
                }

                // Full URL display + one-tap Copy so user can inspect & verify the exact address
                if (onPage && safeFullUrl.isNotBlank()) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 10.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = safeFullUrl,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("cert_sheet_full_url")
                            )
                            IconButton(
                                onClick = { onCopyUrl(safeFullUrl) },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("cert_sheet_copy_url")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.ContentCopy,
                                    contentDescription = "Copy full URL",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }

                // Certificate Details section bound to the committed page
                if (onPage && !isFtp) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(
                                1.dp,
                                MaterialTheme.colorScheme.outline.copy(alpha = 0.5f),
                                RoundedCornerShape(12.dp)
                            )
                            .testTag("certificate_details_card")
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "Certificate details",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary
                            )
                            if (certInfo != null) {
                                CertDetailRow("Host", certInfo.host)
                                CertDetailRow("Issuer", certInfo.issuer)
                                CertDetailRow("Valid from", certInfo.notBeforeUtc)
                                CertDetailRow("Valid until", certInfo.notAfterUtc)
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = "SHA-256 fingerprint",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = certInfo.sha256Fingerprint,
                                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                            color = MaterialTheme.colorScheme.onSurface,
                                            modifier = Modifier
                                                .weight(1f)
                                                .testTag("cert_sheet_fingerprint")
                                        )
                                        IconButton(
                                            onClick = { onCopyUrl(certInfo.sha256Fingerprint) },
                                            modifier = Modifier.minimumInteractiveComponentSize()
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.ContentCopy,
                                                contentDescription = "Copy SHA-256 fingerprint",
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }
                                }
                            } else if (isSecureConnection) {
                                Text(
                                    text = "TLS verified by Luma for $host. Certificate chain metadata was not exposed for this response.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            } else if (isInsecureWarning) {
                                Text(
                                    text = "No trusted TLS certificate. Certificate errors are hard-blocked and cannot be bypassed.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error
                                )
                            } else {
                                Text(
                                    text = "Waiting for committed TLS handshake…",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
                ShieldStatRow("Global privacy", settings.privacyLevel.title)
                ShieldStatRow(
                    "Fingerprinting protection",
                    if (settings.privacyLevel == com.example.core.PrivacyLevel.STRICT) {
                        "Active (Strict)"
                    } else {
                        "Off in Balanced"
                    }
                )
                if (!isFtp) {
                    ShieldStatRow(
                        "Site tracking shield",
                        when {
                            isYt -> "Strict (YouTube Ad-Free)"
                            effectiveTpEnabled -> "Blocking trackers & ads"
                            else -> "Allowed for site"
                        }
                    )
                    ShieldStatRow(
                        "Trackers & ads blocked",
                        "${tab?.blockedTrackersCount ?: 0}",
                        valueTag = "shield_tracker_count"
                    )
                }
                ShieldStatRow("HTTPS-Only mode", if (settings.httpsOnlyEnabled) "On" else "Off")
                ShieldStatRow("DNS-over-HTTPS", settings.dohProvider.displayName)
                ShieldStatRow(
                    "ECH (Encrypted Client Hello)",
                    if (settings.isEchActiveWhenSupported) "When supported" else "Requires DoH"
                )
                ShieldStatRow("WebRTC", if (settings.webRtcEnabled) "Enabled" else "Blocked")

                if (onPage && !isFtp && controlHost.isNotBlank()) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
                    Text(
                        text = "Site Controls ($controlHost)",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                    if (darkSiteHost.isNotBlank()) {
                        val effectiveDarkLabel = DarkWebsitePolicy.effectiveStatusLabel(
                            urlOrHost = darkSiteHost,
                            siteMode = currentSiteDarkMode,
                            themeMode = settings.themeMode,
                            isPrivateMode = tab?.isPrivate == true,
                            isSystemDark = isSystemInDarkTheme(),
                            hasNativeDarkSupport = isYt,
                            statusReport = siteDarkStatus
                        )
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "Website dark mode",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Medium
                                )
                                Text(
                                    text = effectiveDarkLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.testTag("site_dark_mode_status_label")
                                )
                            }
                            if (isDarkTheme || currentSiteDarkMode != SiteDarkMode.AUTO) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    SiteDarkMode.entries.forEach { mode ->
                                        val selected = mode == currentSiteDarkMode
                                        Surface(
                                            onClick = {
                                                onSetSiteDarkMode(darkSiteHost, mode)
                                                onToggleSiteForceDark(darkSiteHost, mode == SiteDarkMode.OFF)
                                            },
                                            shape = RoundedCornerShape(10.dp),
                                            color = if (selected) {
                                                MaterialTheme.colorScheme.primaryContainer
                                            } else {
                                                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                                            },
                                            border = androidx.compose.foundation.BorderStroke(
                                                width = if (selected) 1.5.dp else 1.dp,
                                                color = if (selected) {
                                                    MaterialTheme.colorScheme.primary
                                                } else {
                                                    MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
                                                }
                                            ),
                                            modifier = Modifier
                                                .weight(1f)
                                                .heightIn(min = 48.dp)
                                                .testTag("site_dark_mode_${mode.id}")
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Text(
                                                    text = mode.shortLabel,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                                    color = if (selected) {
                                                        MaterialTheme.colorScheme.onPrimaryContainer
                                                    } else {
                                                        MaterialTheme.colorScheme.onSurfaceVariant
                                                    },
                                                    maxLines = 1
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                            val fallbackNote = if (siteDarkStatus?.effectiveMode == "original_fallback") {
                                " Switched to Original automatically to keep text, buttons, and forms readable."
                            } else {
                                ""
                            }
                            val rfpNote = if (isDarkTheme && DarkWebsitePolicy.isRfpLimitingPrefersColorScheme(settings.privacyLevel)) {
                                " Strict privacy limits prefers-color-scheme on websites."
                            } else {
                                ""
                            }
                            Text(
                                text = when {
                                    !isDarkTheme && currentSiteDarkMode == SiteDarkMode.AUTO ->
                                        "Off because ${settings.themeMode.displayName} is a light theme."
                                    isYt && currentSiteDarkMode == SiteDarkMode.AUTO ->
                                        "YouTube uses its own native dark mode under Auto."
                                    else -> currentSiteDarkMode.description + fallbackNote + rfpNote
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    if (!isYt) {
                        val adBlockEnabledForSite = policy != SiteTrackingPolicy.STANDARD
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Block ads & trackers",
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.weight(1f)
                            )
                            Switch(
                                checked = adBlockEnabledForSite,
                                onCheckedChange = { enableBlocking ->
                                    val nextPolicy = if (enableBlocking) {
                                        SiteTrackingPolicy.GLOBAL_DEFAULT
                                    } else {
                                        SiteTrackingPolicy.STANDARD
                                    }
                                    onUpdateSiteControl(controlHost, cookiesAllowed, nextPolicy, desktop)
                                },
                                modifier = Modifier.testTag("site_adblock_switch")
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Allow cookies",
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f)
                        )
                        Switch(
                            checked = cookiesAllowed,
                            onCheckedChange = { allowed ->
                                onUpdateSiteControl(controlHost, allowed, policy, desktop)
                            }
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Desktop mode",
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f)
                        )
                        Switch(
                            checked = desktop,
                            onCheckedChange = { desk ->
                                onUpdateSiteControl(controlHost, cookiesAllowed, policy, desk)
                            }
                        )
                    }
                    if (!isYt) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            listOf(
                                SiteTrackingPolicy.GLOBAL_DEFAULT to "Default",
                                SiteTrackingPolicy.STANDARD to "Allow",
                                SiteTrackingPolicy.STRICT to "Strict"
                            ).forEach { (opt, label) ->
                                val selected = policy == opt
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (selected) MaterialTheme.colorScheme.primaryContainer
                                    else MaterialTheme.colorScheme.surfaceVariant,
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 40.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable {
                                            onUpdateSiteControl(controlHost, cookiesAllowed, opt, desktop)
                                        }
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text(
                                            text = label,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer
                                            else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onDismiss()
                    onOpenSettings()
                },
                modifier = Modifier.minimumInteractiveComponentSize()
            ) {
                Text("Privacy settings")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.minimumInteractiveComponentSize()
            ) {
                Text("Close")
            }
        }
    )
}

@Composable
private fun ShieldStatRow(label: String, value: String, valueTag: String? = null) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = if (valueTag != null) Modifier.testTag(valueTag) else Modifier
        )
    }
}

@Composable
private fun CertDetailRow(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ContextMenuSheet(
    request: ContextMenuRequest,
    availableGroups: List<TabGroup>,
    onDismiss: () -> Unit,
    onOpenNewTab: (String) -> Unit,
    onOpenInGroup: (String) -> Unit,
    onOpenInSpecificGroup: (String, String) -> Unit,
    onOpenPrivateTab: (String) -> Unit,
    onCopyLink: (String) -> Unit,
    onShare: (String) -> Unit,
    onDownload: (String) -> Unit
) {
    var pickGroupMode by remember { mutableStateOf(false) }
    val targetUrl = request.linkUrl?.takeIf { it.isNotBlank() } ?: request.imageUrl.orEmpty()
    val isImageOnly = request.linkUrl.isNullOrBlank() && !request.imageUrl.isNullOrBlank()
    val noun = if (isImageOnly) "image" else "link"

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = LumaSpace.lg, vertical = LumaSpace.sm)
        ) {
            Text(
                text = request.title?.takeIf { it.isNotBlank() } ?: targetUrl,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = targetUrl,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            HorizontalDivider(
                modifier = Modifier.padding(vertical = LumaSpace.md),
                color = MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)
            )

            if (pickGroupMode) {
                Text("Choose a tab group", style = MaterialTheme.typography.labelLarge)
                Spacer(modifier = Modifier.height(8.dp))
                availableGroups.forEach { group ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable {
                                onDismiss()
                                onOpenInSpecificGroup(group.id, targetUrl)
                            }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(12.dp)
                                .clip(CircleShape)
                                .background(Color(group.color.argb))
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(group.name, style = MaterialTheme.typography.bodyLarge)
                    }
                }
                TextButton(
                    onClick = { pickGroupMode = false },
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Text("Back")
                }
            } else {
                ContextOption("Open $noun in new tab") { onDismiss(); onOpenNewTab(targetUrl) }
                ContextOption("Open $noun in new tab in group") { onDismiss(); onOpenInGroup(targetUrl) }
                if (availableGroups.isNotEmpty()) {
                    ContextOption("Open $noun in another group") { pickGroupMode = true }
                }
                ContextOption("Open $noun in private tab") { onDismiss(); onOpenPrivateTab(targetUrl) }
                ContextOption("Copy $noun") { onDismiss(); onCopyLink(targetUrl) }
                ContextOption("Share $noun") { onDismiss(); onShare(targetUrl) }
                ContextOption("Download $noun") { onDismiss(); onDownload(targetUrl) }
            }
            Spacer(modifier = Modifier.height(LumaSpace.md))
        }
    }
}

@Composable
private fun ContextOption(label: String, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .pressScale(interaction, 0.985f)
            .clip(RoundedCornerShape(12.dp))
            .clickable(
                interactionSource = interaction,
                indication = androidx.compose.material3.ripple(),
                onClick = onClick
            )
            .padding(horizontal = 10.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
fun FindInPageBar(
    query: String,
    onQueryChange: (String) -> Unit,
    onNext: (Boolean) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        tonalElevation = 6.dp,
        shadowElevation = 8.dp,
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(18.dp))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = query,
                onValueChange = onQueryChange,
                placeholder = { Text("Find in page") },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            IconButton(
                onClick = { onNext(false) },
                modifier = Modifier.minimumInteractiveComponentSize()
            ) {
                Icon(Icons.Rounded.KeyboardArrowUp, contentDescription = "Previous match")
            }
            IconButton(
                onClick = { onNext(true) },
                modifier = Modifier.minimumInteractiveComponentSize()
            ) {
                Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "Next match")
            }
            IconButton(
                onClick = onClose,
                modifier = Modifier.minimumInteractiveComponentSize()
            ) {
                Icon(Icons.Rounded.Close, contentDescription = "Close find")
            }
        }
    }
}

@Composable
fun WebPromptDialog(
    prompt: WebPromptRequest,
    onDismiss: () -> Unit
) {
    when (prompt) {
        is WebPromptRequest.Alert -> {
            AlertDialog(
                onDismissRequest = { onDismiss(); prompt.onDismiss() },
                title = { Text(prompt.title) },
                text = { Text(prompt.message) },
                confirmButton = {
                    Button(onClick = { onDismiss(); prompt.onDismiss() }) { Text("OK") }
                }
            )
        }
        is WebPromptRequest.Confirm -> {
            AlertDialog(
                onDismissRequest = { onDismiss(); prompt.onResult(false) },
                title = { Text(prompt.title) },
                text = { Text(prompt.message) },
                confirmButton = {
                    Button(onClick = { onDismiss(); prompt.onResult(true) }) { Text(prompt.positiveLabel) }
                },
                dismissButton = {
                    TextButton(onClick = { onDismiss(); prompt.onResult(false) }) { Text(prompt.negativeLabel) }
                }
            )
        }
        is WebPromptRequest.TextInput -> {
            var input by remember { mutableStateOf(prompt.defaultValue) }
            AlertDialog(
                onDismissRequest = { onDismiss(); prompt.onResult(null) },
                title = { Text(prompt.title) },
                text = {
                    Column {
                        if (prompt.message.isNotBlank()) {
                            Text(prompt.message)
                            Spacer(modifier = Modifier.height(8.dp))
                        }
                        OutlinedTextField(
                            value = input,
                            onValueChange = { input = it },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                },
                confirmButton = {
                    Button(onClick = { onDismiss(); prompt.onResult(input) }) { Text("OK") }
                },
                dismissButton = {
                    TextButton(onClick = { onDismiss(); prompt.onResult(null) }) { Text("Cancel") }
                }
            )
        }
        is WebPromptRequest.Auth -> {
            var user by remember { mutableStateOf(prompt.defaultUsername) }
            var pass by remember { mutableStateOf("") }
            AlertDialog(
                onDismissRequest = { onDismiss(); prompt.onResult(null, null) },
                title = { Text(prompt.title) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (prompt.message.isNotBlank()) Text(prompt.message)
                        if (!prompt.onlyPassword) {
                            OutlinedTextField(
                                value = user,
                                onValueChange = { user = it },
                                label = { Text("Username") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        OutlinedTextField(
                            value = pass,
                            onValueChange = { pass = it },
                            label = { Text("Password") },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                },
                confirmButton = {
                    Button(onClick = { onDismiss(); prompt.onResult(user, pass) }) { Text("Sign in") }
                },
                dismissButton = {
                    TextButton(onClick = { onDismiss(); prompt.onResult(null, null) }) { Text("Cancel") }
                }
            )
        }
        is WebPromptRequest.Choice -> {
            val selectedIds = remember {
                mutableStateListOf<String>().apply {
                    addAll(prompt.options.filter { it.selected }.map { it.id })
                }
            }
            AlertDialog(
                onDismissRequest = { onDismiss(); prompt.onResult(null) },
                title = { Text(prompt.title) },
                text = {
                    LazyColumn(modifier = Modifier.heightIn(max = 320.dp)) {
                        items(prompt.options, key = { it.id }) { opt ->
                            val isSelected = opt.id in selectedIds
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .clickable(enabled = !opt.disabled && !opt.isHeader) {
                                        if (prompt.multiple) {
                                            if (isSelected) selectedIds.remove(opt.id) else selectedIds.add(opt.id)
                                        } else {
                                            onDismiss()
                                            prompt.onResult(arrayOf(opt.id))
                                        }
                                    }
                                    .padding(vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (!opt.isHeader) {
                                    if (prompt.multiple) {
                                        Checkbox(checked = isSelected, onCheckedChange = null)
                                    } else {
                                        RadioButton(selected = isSelected, onClick = null)
                                    }
                                    Spacer(modifier = Modifier.width(8.dp))
                                }
                                Text(
                                    text = opt.label,
                                    fontWeight = if (opt.isHeader) FontWeight.Bold else FontWeight.Normal
                                )
                            }
                        }
                    }
                },
                confirmButton = {
                    if (prompt.multiple) {
                        Button(onClick = { onDismiss(); prompt.onResult(selectedIds.toTypedArray()) }) {
                            Text("OK")
                        }
                    }
                },
                dismissButton = {
                    TextButton(onClick = { onDismiss(); prompt.onResult(null) }) { Text("Cancel") }
                }
            )
        }
        is WebPromptRequest.ColorPick -> {
            val presets = listOf("#7C9BFF", "#5EEAD4", "#FFB74D", "#FF7A90", "#C084FC", "#FFFFFF", "#111833", "#000000")
            var hex by remember { mutableStateOf(prompt.defaultColorHex) }
            AlertDialog(
                onDismissRequest = { onDismiss(); prompt.onResult(null) },
                title = { Text(prompt.title) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            presets.forEach { colorHex ->
                                val parsed = runCatching { Color(android.graphics.Color.parseColor(colorHex)) }
                                    .getOrDefault(Color.Gray)
                                Box(
                                    modifier = Modifier
                                        .size(32.dp)
                                        .clip(CircleShape)
                                        .background(parsed)
                                        .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape)
                                        .clickable { hex = colorHex }
                                )
                            }
                        }
                        OutlinedTextField(
                            value = hex,
                            onValueChange = { hex = it },
                            label = { Text("Hex color") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                },
                confirmButton = {
                    Button(onClick = { onDismiss(); prompt.onResult(hex) }) { Text("Select") }
                },
                dismissButton = {
                    TextButton(onClick = { onDismiss(); prompt.onResult(null) }) { Text("Cancel") }
                }
            )
        }
        is WebPromptRequest.DateTimePick -> {
            var value by remember { mutableStateOf(prompt.defaultValue) }
            AlertDialog(
                onDismissRequest = { onDismiss(); prompt.onResult(null) },
                title = { Text(prompt.title) },
                text = {
                    OutlinedTextField(
                        value = value,
                        onValueChange = { value = it },
                        label = { Text("YYYY-MM-DD or HH:MM") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                },
                confirmButton = {
                    Button(onClick = { onDismiss(); prompt.onResult(value) }) { Text("Set") }
                },
                dismissButton = {
                    TextButton(onClick = { onDismiss(); prompt.onResult(null) }) { Text("Cancel") }
                }
            )
        }
        is WebPromptRequest.BeforeUnload -> {
            AlertDialog(
                onDismissRequest = { onDismiss(); prompt.onResult(false) },
                title = { Text("Leave page?") },
                text = { Text("Changes you made may not be saved.") },
                confirmButton = {
                    Button(onClick = { onDismiss(); prompt.onResult(true) }) { Text("Leave") }
                },
                dismissButton = {
                    TextButton(onClick = { onDismiss(); prompt.onResult(false) }) { Text("Stay") }
                }
            )
        }
    }
}

@Composable
fun SitePermissionDialog(
    request: SitePermissionRequest,
    onDismiss: () -> Unit
) {
    // Never precheck "Remember this decision"; user must opt in explicitly.
    var rememberChoice by remember(request) { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = { onDismiss(); request.onDecision(false, false) },
        title = { Text(request.title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("${request.host} wants to ${request.permissionLabel}.")
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { rememberChoice = !rememberChoice }
                        .padding(vertical = 4.dp)
                        .testTag("permission_remember_row"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(
                        checked = rememberChoice,
                        onCheckedChange = { rememberChoice = it },
                        modifier = Modifier.testTag("permission_remember_checkbox")
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (request.isPrivate) {
                            "Remember for this private session"
                        } else {
                            "Remember this decision"
                        },
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                // Equal-weight Block and Allow buttons; no visual bias or dark pattern.
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = { onDismiss(); request.onDecision(false, rememberChoice) },
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("permission_block_button")
                    ) {
                        Text("Block")
                    }
                    OutlinedButton(
                        onClick = { onDismiss(); request.onDecision(true, rememberChoice) },
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("permission_allow_button")
                    ) {
                        Text("Allow")
                    }
                }
            }
        },
        confirmButton = {}
    )
}

@Composable
fun AddonInstallPromptDialog(
    request: PendingAddonInstall,
    onDecision: (Boolean) -> Unit
) {
    AlertDialog(
        onDismissRequest = { onDecision(false) },
        title = { Text("Install ${request.name}?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("This Luma add-on requests:")
                val items = (request.permissions + request.origins).take(8)
                if (items.isEmpty()) {
                    Text("No extra host permissions requested.", style = MaterialTheme.typography.bodySmall)
                } else {
                    items.forEach { perm ->
                        Text("- $perm", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = { onDecision(true) }) { Text("Install") }
        },
        dismissButton = {
            TextButton(onClick = { onDecision(false) }) { Text("Cancel") }
        }
    )
}

@Composable
fun GroupEditorDialog(
    group: TabGroup,
    onDismiss: () -> Unit,
    onRename: (String) -> Unit,
    onRecolor: (GroupColor) -> Unit,
    onUngroup: () -> Unit
) {
    var name by remember(group.id) { mutableStateOf(group.name) }
    var selectedColor by remember(group.id) { mutableStateOf(group.color) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit Tab Group") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Group name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    GroupColor.entries.forEach { color ->
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                                .background(Color(color.argb))
                                .border(
                                    width = if (selectedColor == color) 2.5.dp else 0.dp,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    shape = CircleShape
                                )
                                .clickable {
                                    selectedColor = color
                                    onRecolor(color)
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            if (selectedColor == color) {
                                Icon(
                                    Icons.Rounded.Check,
                                    contentDescription = null,
                                    tint = Color(0xFF060916),
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }
                TextButton(
                    onClick = { onUngroup(); onDismiss() },
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Text("Ungroup tabs", color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                onRename(name)
                onDismiss()
            }) { Text("Save") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun ShortcutEditorDialog(
    existing: ShortcutEntity?,
    onDismiss: () -> Unit,
    onSave: (title: String, url: String) -> Unit,
    onDelete: (() -> Unit)? = null
) {
    var title by remember { mutableStateOf(existing?.title.orEmpty()) }
    var url by remember { mutableStateOf(existing?.url ?: "https://") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (existing == null) "Add Shortcut" else "Edit Shortcut") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = { Text("URL") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (onDelete != null) {
                    TextButton(
                        onClick = { onDelete(); onDismiss() },
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Text("Delete shortcut", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (url.isNotBlank()) {
                        onSave(title.ifBlank { url }, url)
                        onDismiss()
                    }
                },
                enabled = url.isNotBlank(),
                modifier = Modifier.testTag("save_shortcut_button")
            ) { Text("Save") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun ShortcutActionsDialog(
    shortcut: ShortcutEntity,
    onDismiss: () -> Unit,
    onOpenPrivateTab: () -> Unit,
    onOpenGroupTab: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = shortcut.title,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = shortcut.url,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(bottom = 8.dp)
                )
                ShortcutActionRow(
                    icon = Icons.Rounded.VisibilityOff,
                    label = "Open in private tab",
                    onClick = { onDismiss(); onOpenPrivateTab() }
                )
                ShortcutActionRow(
                    icon = Icons.Rounded.Tab,
                    label = "Open in group tab",
                    onClick = { onDismiss(); onOpenGroupTab() }
                )
                ShortcutActionRow(
                    icon = Icons.Rounded.Edit,
                    label = "Edit",
                    onClick = { onDismiss(); onEdit() }
                )
                ShortcutActionRow(
                    icon = Icons.Rounded.Delete,
                    label = "Delete",
                    tint = MaterialTheme.colorScheme.error,
                    onClick = { onDismiss(); onDelete() }
                )
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}

@Composable
private fun ShortcutActionRow(
    icon: ImageVector,
    label: String,
    tint: Color = MaterialTheme.colorScheme.onSurface,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
        Spacer(modifier = Modifier.width(12.dp))
        Text(text = label, style = MaterialTheme.typography.bodyLarge, color = tint)
    }
}

@Composable
fun MoveToGroupDialog(
    groups: List<TabGroup>,
    onDismiss: () -> Unit,
    onSelectGroup: (String) -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Move to another group") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                groups.forEach { group ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable {
                                onSelectGroup(group.id)
                                onDismiss()
                            }
                            .padding(horizontal = 10.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(12.dp)
                                .clip(CircleShape)
                                .background(Color(group.color.argb))
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(group.name, style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun WhatsNewExpandableSection(
    bullets: List<String>,
    expanded: Boolean,
    onToggle: () -> Unit
) {
    if (bullets.isEmpty()) return
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .border(
                1.dp,
                MaterialTheme.colorScheme.outline.copy(alpha = 0.25f),
                RoundedCornerShape(14.dp)
            )
            .testTag("update_whats_new_section")
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clickable(onClick = onToggle)
                    .padding(horizontal = 12.dp, vertical = 10.dp)
                    .testTag("update_whats_new_toggle"),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "What's new",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
                Icon(
                    imageVector = if (expanded) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                    contentDescription = if (expanded) "Collapse What's new" else "Expand What's new"
                )
            }
            if (expanded) {
                Column(
                    modifier = Modifier.padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    bullets.forEach { bullet ->
                        Text(
                            text = "- $bullet",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun AppUpdateDialog(
    state: AppUpdateState,
    onDismiss: () -> Unit,
    onMinimize: () -> Unit = onDismiss,
    whatsNewExpanded: Boolean = false,
    onToggleWhatsNew: () -> Unit = {},
    onCheckAgain: () -> Unit,
    onStartDownload: () -> Unit,
    onCancelDownload: () -> Unit,
    onOpenUnknownAppsSettings: () -> Unit,
    onInstallReadyApk: () -> Unit,
    onDirectDownload: (String) -> Unit = {}
) {
    val reducedMotion = rememberReducedMotion()
    val cardScale = remember { Animatable(if (reducedMotion) 1f else 0.94f) }
    LaunchedEffect(reducedMotion) {
        if (!reducedMotion) {
            cardScale.animateTo(1f, animationSpec = LumaMotion.springSnappy(false))
        }
    }

    AlertDialog(
        onDismissRequest = {
            if (state is AppUpdateState.Downloading || state is AppUpdateState.Verifying) {
                onMinimize()
            } else {
                onDismiss()
            }
        },
        modifier = Modifier
            .graphicsLayer {
                scaleX = cardScale.value
                scaleY = cardScale.value
            }
            .testTag("app_update_dialog"),
        icon = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Image(
                    painter = painterResource(id = R.drawable.ic_luma_logo),
                    contentDescription = "LumaBrowser logo",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .size(48.dp)
                        .aspectRatio(1f)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color.Black)
                )
            }
        },
        title = {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("LumaBrowser")
                Text(
                    text = "App update",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                ShieldStatRow(
                    label = "Installed",
                    value = "v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})"
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))

                when (state) {
                    AppUpdateState.Idle,
                    AppUpdateState.Checking -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.4.dp
                            )
                            Text(
                                text = "Checking for the latest LumaBrowser release...",
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                    is AppUpdateState.UpToDate -> {
                        Text(
                            text = "LumaBrowser is up to date.",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium
                        )
                    }
                    is AppUpdateState.Available -> {
                        val release = state.release
                        Text(
                            text = "Version ${release.versionName} is ready to install.",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        ShieldStatRow(
                            label = "New version",
                            value = "v${release.versionName} (${release.remoteVersionCode})"
                        )
                        if (release.sizeBytes > 0L) {
                            ShieldStatRow(label = "Update size", value = AppUpdater.formatBytes(release.sizeBytes))
                        }
                        if (release.commit.isNotBlank()) {
                            ShieldStatRow(label = "Build", value = release.commit.take(7))
                        }
                        WhatsNewExpandableSection(
                            bullets = release.whatsNew,
                            expanded = whatsNewExpanded,
                            onToggle = onToggleWhatsNew
                        )
                        Text(
                            text = "Your tabs, bookmarks, history, add-ons, and settings stay intact.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    is AppUpdateState.Downloading -> {
                        val total = state.totalBytes
                        val downloaded = state.bytesDownloaded
                        val progress = if (total > 0L) {
                            (downloaded.toFloat() / total.toFloat()).coerceIn(0f, 1f)
                        } else {
                            null
                        }
                        val pctText = if (progress != null) "${(progress * 100f).toInt()}%" else "Downloading"
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Downloading v${state.release.versionName}...",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = pctText,
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.testTag("update_download_percent")
                            )
                        }
                        if (progress != null) {
                            LinearProgressIndicator(
                                progress = { progress },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .clip(RoundedCornerShape(4.dp))
                            )
                        } else {
                            LinearProgressIndicator(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .clip(RoundedCornerShape(4.dp))
                            )
                        }
                        ShieldStatRow(
                            label = "Transferred",
                            value = if (total > 0L) {
                                "${AppUpdater.formatBytes(downloaded)} / ${AppUpdater.formatBytes(total)}"
                            } else {
                                AppUpdater.formatBytes(downloaded)
                            }
                        )
                        WhatsNewExpandableSection(
                            bullets = state.release.whatsNew,
                            expanded = whatsNewExpanded,
                            onToggle = onToggleWhatsNew
                        )
                    }
                    is AppUpdateState.Verifying -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.testTag("update_verifying_row")
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.4.dp
                            )
                            Text(
                                text = "Verifying package signature for v${state.release.versionName}...",
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                    is AppUpdateState.ReadyToInstall -> {
                        val fileSize = state.apkFile.length().takeIf { it > 0L }
                        val sizeSuffix = if (fileSize != null) " (${AppUpdater.formatBytes(fileSize)})" else ""
                        if (state.needsUnknownAppsPermission) {
                            Text(
                                text = "Version ${state.release.versionName} verified and saved$sizeSuffix. Allow LumaBrowser to install unknown apps in Android Settings, then return here to install.",
                                style = MaterialTheme.typography.bodyMedium
                            )
                        } else {
                            Text(
                                text = "Version ${state.release.versionName} verified and ready to install$sizeSuffix. All user data will be preserved.",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium
                            )
                        }
                        WhatsNewExpandableSection(
                            bullets = state.release.whatsNew,
                            expanded = whatsNewExpanded,
                            onToggle = onToggleWhatsNew
                        )
                    }
                    is AppUpdateState.Error -> {
                        Text(
                            text = state.message,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error
                        )
                        val directUrl = state.directDownloadUrl
                        if (!directUrl.isNullOrBlank()) {
                            TextButton(
                                onClick = { onDirectDownload(directUrl) },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("update_direct_download_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Download,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Direct download APK")
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            when (state) {
                is AppUpdateState.Available -> {
                    Button(
                        onClick = onStartDownload,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("update_download_button")
                    ) {
                        Text("Update")
                    }
                }
                is AppUpdateState.Downloading -> {
                    Button(
                        onClick = onMinimize,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("update_minimize_button")
                    ) {
                        Text("Minimize")
                    }
                }
                is AppUpdateState.Verifying -> {
                    Button(
                        onClick = onMinimize,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("update_minimize_button")
                    ) {
                        Text("Minimize")
                    }
                }
                is AppUpdateState.ReadyToInstall -> {
                    if (state.needsUnknownAppsPermission) {
                        Button(
                            onClick = onOpenUnknownAppsSettings,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("update_settings_button")
                        ) {
                            Text("Open Settings")
                        }
                    } else {
                        Button(
                            onClick = onInstallReadyApk,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("update_install_button")
                        ) {
                            Text("Install")
                        }
                    }
                }
                is AppUpdateState.UpToDate,
                is AppUpdateState.Error -> {
                    Button(
                        onClick = onCheckAgain,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("update_retry_button")
                    ) {
                        Text(if (state is AppUpdateState.Error) "Retry" else "Check again")
                    }
                }
                AppUpdateState.Idle,
                AppUpdateState.Checking -> Unit
            }
        },
        dismissButton = {
            if (state is AppUpdateState.Downloading) {
                TextButton(
                    onClick = onCancelDownload,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("update_cancel_button")
                ) {
                    Text("Cancel")
                }
            } else {
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("update_later_button")
                ) {
                    Text(if (state is AppUpdateState.Available) "Later" else "Close")
                }
            }
        }
    )
}

@Composable
fun EntryUpdatePromptDialog(
    release: com.example.update.ReleaseAssetInfo,
    whatsNewExpanded: Boolean = false,
    onToggleWhatsNew: () -> Unit = {},
    onDownloadNow: () -> Unit,
    onLater: () -> Unit
) {
    val reducedMotion = rememberReducedMotion()
    val badgeScale = remember { Animatable(if (reducedMotion) 1f else 0.84f) }
    LaunchedEffect(reducedMotion) {
        if (!reducedMotion) {
            badgeScale.animateTo(1f, animationSpec = LumaMotion.orbSpring(false))
        }
    }
    AlertDialog(
        onDismissRequest = onLater,
        icon = {
            Box(
                modifier = Modifier
                    .graphicsLayer {
                        scaleX = badgeScale.value
                        scaleY = badgeScale.value
                    }
                    .size(48.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color.Black)
                    .border(
                        1.dp,
                        LumaMotion.OrbitBlue.copy(alpha = 0.55f),
                        RoundedCornerShape(14.dp)
                    ),
                contentAlignment = Alignment.Center
            ) {
                Image(
                    painter = painterResource(id = R.drawable.ic_luma_logo),
                    contentDescription = "LumaBrowser logo",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .size(36.dp)
                        .aspectRatio(1f)
                )
            }
        },
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                com.example.ui.components.StarlightPulseDot(
                    color = LumaMotion.OrbitPink,
                    reducedMotion = reducedMotion,
                    size = 10.dp
                )
                Text(
                    text = "Update available",
                    style = MaterialTheme.typography.titleLarge
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "LumaBrowser ${release.versionName} (build ${release.remoteVersionCode}) is ready to download.",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium
                )
                if (release.sizeBytes > 0L) {
                    ShieldStatRow(
                        label = "Update size",
                        value = AppUpdater.formatBytes(release.sizeBytes)
                    )
                }
                WhatsNewExpandableSection(
                    bullets = release.whatsNew,
                    expanded = whatsNewExpanded,
                    onToggle = onToggleWhatsNew
                )
                Text(
                    text = "Installed: ${com.example.BuildConfig.VERSION_NAME} (build ${com.example.BuildConfig.VERSION_CODE}). Your tabs, bookmarks, and settings will be kept when updating.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            Button(
                onClick = onDownloadNow,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("entry_update_download_now_button")
            ) {
                Text("Update")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onLater,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("entry_update_later_button")
            ) {
                Text("Later")
            }
        }
    )
}

@Composable
fun BlockedPopupsDialog(
    sourceHost: String,
    blockedEntries: List<BlockedPopupEntry>,
    isSiteAllowed: Boolean,
    onToggleAllowSite: (Boolean) -> Unit,
    onOpenBlockedUrlOnce: (String) -> Unit,
    onOpenPopupSettings: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Rounded.Block,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
        },
        title = {
            Text(
                text = if (sourceHost.isNotBlank()) "Blocked on $sourceHost" else "Blocked popups",
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (sourceHost.isNotBlank()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Allow popups for this site",
                                style = MaterialTheme.typography.titleSmall
                            )
                            Text(
                                text = "Applies only to $sourceHost and is remembered.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Switch(
                            checked = isSiteAllowed,
                            onCheckedChange = onToggleAllowSite,
                            modifier = Modifier.testTag("allow_popups_for_site_switch")
                        )
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
                }

                if (blockedEntries.isEmpty()) {
                    Text(
                        text = "No blocked popups on this page.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    Text(
                        text = "Blocked items (${blockedEntries.size})",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                    LazyColumn(
                        modifier = Modifier.heightIn(max = 260.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(blockedEntries, key = { it.id }) { entry ->
                            val displayHost = UrlUtils.extractHost(entry.targetUrl)
                                .ifBlank { entry.targetUrl.take(64) }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = displayHost,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = entry.reason.label,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                if (entry.targetUrl.isNotBlank()) {
                                    TextButton(
                                        onClick = {
                                            onDismiss()
                                            onOpenBlockedUrlOnce(entry.targetUrl)
                                        },
                                        modifier = Modifier.minimumInteractiveComponentSize()
                                    ) {
                                        Text("Open")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onDismiss()
                    onOpenPopupSettings()
                },
                modifier = Modifier.minimumInteractiveComponentSize()
            ) {
                Text("Popup settings")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.minimumInteractiveComponentSize()
            ) {
                Text("Close")
            }
        }
    )
}

@Composable
fun ExitConfirmationDialog(
    onStay: () -> Unit,
    onExit: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onStay,
        modifier = Modifier.testTag("exit_confirm_dialog"),
        icon = {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
        },
        title = {
            Text(
                text = "Exit LumaBrowser?",
                style = MaterialTheme.typography.titleMedium
            )
        },
        text = {
            Text(
                text = "Are you sure you want to close the browser?",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        },
        confirmButton = {
            Button(
                onClick = onExit,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("exit_confirm_exit_button")
            ) {
                Text("Exit")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onStay,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("exit_confirm_stay_button")
            ) {
                Text("Stay")
            }
        }
    )
}
