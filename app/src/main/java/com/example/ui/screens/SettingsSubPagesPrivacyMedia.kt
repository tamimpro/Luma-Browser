package com.example.ui.screens

import android.content.Context
import android.os.Build
import android.os.PowerManager
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.BrightnessLow
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Https
import androidx.compose.material.icons.rounded.PlayCircleOutline
import androidx.compose.material.icons.rounded.RadioButtonChecked
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import com.example.core.BackgroundPlaybackPolicy
import com.example.media.BatteryOptimizationHelper
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.material.icons.rounded.Lock
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.FilterListManager
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.AodVisualPolicy
import com.example.core.AudioCapabilities
import com.example.core.AudioEqPreset
import com.example.core.AudioQualityPolicy
import com.example.core.BrowserSettings
import com.example.core.CrossfadeConfig
import com.example.core.DohProvider
import com.example.core.GoogleDomainPolicy
import com.example.core.PermissionDefaultMode
import com.example.core.PrivacyLevel
import com.example.core.SettingsCatalog
import com.example.core.SettingsSection
import com.example.core.SiteTrackingPolicy
import com.example.data.SitePermissionEntity
import com.example.data.SitePermissionType
import com.example.data.SiteSettingsEntity
import com.example.ui.theme.LumaSpace
import kotlin.math.roundToInt

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun PrivacySecuritySettingsPage(
    settings: BrowserSettings,
    sitePermissions: List<SitePermissionEntity>,
    siteSettings: List<SiteSettingsEntity>,
    listState: LazyListState,
    highlightItemId: String?,
    onSelectPrivacyLevel: (PrivacyLevel) -> Unit,
    onSetHttpsOnly: (Boolean) -> Unit,
    onSelectDoh: (DohProvider, String?) -> Unit,
    onShowCustomDohDialog: () -> Unit,
    onSetWebRtc: (Boolean) -> Unit,
    onShowWebRtcWarning: () -> Unit,
    onSetBlockPopups: (Boolean) -> Unit,
    onDisallowPopupsForSite: (String) -> Unit,
    onShowAddPopupSiteDialog: () -> Unit,
    onSetPermissionDefault: (SitePermissionType, PermissionDefaultMode) -> Unit,
    onShowSitePermissionsDialog: () -> Unit,
    onToggleSitePermission: (host: String, typeName: String, granted: Boolean) -> Unit,
    onDeleteSitePermission: (host: String, typeName: String) -> Unit,
    onUpsertSiteControl: (host: String, cookiesAllowed: Boolean, trackingPolicy: SiteTrackingPolicy, desktopMode: Boolean) -> Unit,
    onDeleteSiteControl: (host: String) -> Unit,
    onShowAddSiteControlDialog: () -> Unit,
    onShowClearDataDialog: () -> Unit,
    onShowClearPermissionsDialog: () -> Unit,
    onShowClearPopupAllowlistDialog: () -> Unit
) {
    LaunchedEffect(highlightItemId) {
        val index = when (highlightItemId) {
            "privacy_level" -> 1
            "filter_lists" -> 2
            "https_only" -> 3
            "secure_dns" -> 5
            "webrtc" -> 6
            "popups" -> 8
            "site_permissions" -> 10
            "site_controls" -> 11
            "clear_data" -> 13
            else -> null
        }
        if (index != null) listState.animateScrollToItem(index)
    }

    val allowedPopupSites = remember(settings.popupAllowedSites) {
        settings.popupAllowedSites.sorted()
    }
    val configurablePermissions = remember {
        listOf(
            SitePermissionType.LOCATION,
            SitePermissionType.CAMERA,
            SitePermissionType.MICROPHONE,
            SitePermissionType.NOTIFICATIONS
        )
    }
    val filterCtx = LocalContext.current
    val filterUiState by FilterListManager.uiState.collectAsStateWithLifecycle()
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

    LazyColumn(
        state = listState,
        contentPadding = PaddingValues(horizontal = LumaSpace.lg, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier
            .fillMaxSize()
            .widthIn(max = 760.dp)
            .clipToBounds()
            .testTag("settings_subpage_privacy_security")
    ) {
        stickyHeader(key = "hdr_priv_protection") {
            SettingsStickySectionHeader(title = SettingsSection.PRIV_PROTECTION.title)
        }
        item(key = "privacy_level") {
            SettingsCardContainer(
                highlighted = highlightItemId == "privacy_level",
                tag = "settings_item_privacy_level"
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SettingsIconBox(icon = Icons.Rounded.Shield, boxSize = 36.dp, iconSize = 19.dp)
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Privacy level",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Tracker blocking, ad defense, and fingerprinting.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.78f)
                        )
                    }
                    SettingsValueBadge(settings.privacyLevel.title)
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
                PrivacyLevel.entries.forEach { level ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { onSelectPrivacyLevel(level) }
                            .padding(vertical = 4.dp)
                    ) {
                        Row(
                            modifier = Modifier.heightIn(min = 48.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = settings.privacyLevel == level,
                                onClick = { onSelectPrivacyLevel(level) }
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = level.title,
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        Text(
                            text = when (level) {
                                PrivacyLevel.BALANCED -> "Blocks trackers/ads, isolates cookies, strips tracking params. Best compatibility."
                                PrivacyLevel.STRICT -> "Adds fingerprinting protection (canvas, WebGL, fonts). May break some sites."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.78f),
                            modifier = Modifier.padding(start = 48.dp, end = 8.dp, bottom = 4.dp)
                        )
                    }
                }
            }
        }
        item(key = "filter_lists") {
            SettingsCardContainer(
                highlighted = highlightItemId == "filter_lists",
                tag = "settings_item_filter_lists"
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SettingsIconBox(icon = Icons.Rounded.Block, boxSize = 36.dp, iconSize = 19.dp)
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Luma Ad & Tracker Shield",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = filterUiState.engineLabel,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.78f)
                        )
                    }
                    SettingsValueBadge("${filterUiState.totalNetworkRules} rules")
                }
                Text(
                    text = "${filterUiState.statusMessage} (${filterUiState.totalCosmeticRules} cosmetic, ${filterUiState.totalScriptletRules} safe scriptlets). Uses cached lists so pages load fast.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.76f)
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
                filterUiState.lists.forEach { src ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp)
                            .padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = src.displayName,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = if (src.usingBundledStarter) {
                                    "${src.description} (starter rules)"
                                } else {
                                    "${src.description} (${src.ruleCount} rules)"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Switch(
                            checked = src.enabled,
                            onCheckedChange = { enabled ->
                                FilterListManager.setSourceEnabled(filterCtx, src.sourceId, enabled)
                            },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("filter_list_toggle_${src.sourceId}")
                        )
                    }
                }
                OutlinedButton(
                    onClick = { FilterListManager.refreshNow(filterCtx) },
                    enabled = !filterUiState.isRefreshing,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("filter_lists_refresh_button")
                ) {
                    Text(if (filterUiState.isRefreshing) "Refreshing filter lists..." else "Refresh filter lists")
                }
            }
        }
        item(key = "https_only") {
            SettingsCardContainer(
                highlighted = highlightItemId == "https_only",
                tag = "settings_item_https_only"
            ) {
                SettingsToggleRow(
                    icon = Icons.Rounded.Https,
                    title = "HTTPS-Only Mode",
                    description = "Upgrades HTTP to HTTPS and blocks active mixed content.",
                    checked = settings.httpsOnlyEnabled,
                    switchTag = "https_only_switch",
                    onCheckedChange = onSetHttpsOnly
                )
            }
        }

        stickyHeader(key = "hdr_priv_network") {
            SettingsStickySectionHeader(title = SettingsSection.PRIV_NETWORK.title)
        }
        item(key = "secure_dns") {
            SettingsCardContainer(
                highlighted = highlightItemId == "secure_dns",
                tag = "settings_item_secure_dns"
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SettingsIconBox(icon = Icons.Rounded.Dns, boxSize = 36.dp, iconSize = 19.dp)
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Secure DNS (DoH & ECH)",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "DoH-only with ECH when supported. Local LAN bypasses DoH.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.78f)
                        )
                    }
                    SettingsValueBadge(settings.dohProvider.displayName)
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
                DohProvider.entries.forEach { provider ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable {
                                if (provider == DohProvider.CUSTOM) onShowCustomDohDialog()
                                else onSelectDoh(provider, null)
                            }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = settings.dohProvider == provider,
                            onClick = {
                                if (provider == DohProvider.CUSTOM) onShowCustomDohDialog()
                                else onSelectDoh(provider, null)
                            }
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = provider.displayName,
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = if (provider == DohProvider.CUSTOM && settings.customDohUri.isNotBlank()) {
                                    settings.customDohUri
                                } else {
                                    when (provider) {
                                        DohProvider.CLOUDFLARE -> "Fast resolver (1.1.1.1). No ISP fallback."
                                        DohProvider.QUAD9 -> "Security-focused (9.9.9.9). No ISP fallback."
                                        DohProvider.NEXTDNS -> "Privacy resolver (45.90.28.0). No ISP fallback."
                                        DohProvider.CUSTOM -> "Enter your own HTTPS DoH endpoint."
                                        DohProvider.OFF -> "Uses system DNS (ECH via DoH inactive)."
                                    }
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.74f),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
        item(key = "webrtc") {
            SettingsCardContainer(
                highlighted = highlightItemId == "webrtc",
                tag = "settings_item_webrtc"
            ) {
                SettingsToggleRow(
                    icon = Icons.Rounded.Videocam,
                    title = "WebRTC (video calls)",
                    description = "Off by default to avoid exposing local IPs via peer connections.",
                    checked = settings.webRtcEnabled,
                    switchTag = "webrtc_switch",
                    onCheckedChange = { wantEnable ->
                        if (wantEnable) onShowWebRtcWarning() else onSetWebRtc(false)
                    }
                )
            }
        }

        stickyHeader(key = "hdr_priv_popups") {
            SettingsStickySectionHeader(title = SettingsSection.PRIV_POPUPS.title)
        }
        item(key = "popups") {
            SettingsCardContainer(
                highlighted = highlightItemId == "popups",
                tag = "settings_item_popups"
            ) {
                SettingsToggleRow(
                    icon = Icons.Rounded.Block,
                    title = "Block popups",
                    description = "Blocks ad and script popups; real link taps and logins still work.",
                    checked = settings.blockPopupsEnabled,
                    valueLabel = if (settings.blockPopupsEnabled) "Blocked" else "Allowed",
                    switchTag = "block_popups_switch",
                    onCheckedChange = onSetBlockPopups
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
                Text(
                    text = "Allowed popup sites (${allowedPopupSites.size})",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
                if (allowedPopupSites.isEmpty()) {
                    Text(
                        text = "No sites allowed yet.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.72f)
                    )
                } else {
                    allowedPopupSites.forEach { host ->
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
                                    contentDescription = "Remove allowed popup site $host"
                                )
                            }
                        }
                    }
                }
                OutlinedButton(
                    onClick = onShowAddPopupSiteDialog,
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

        stickyHeader(key = "hdr_priv_permissions") {
            SettingsStickySectionHeader(title = SettingsSection.PRIV_PERMISSIONS.title)
        }
        item(key = "site_permissions") {
            SettingsCardContainer(
                highlighted = highlightItemId == "site_permissions",
                tag = "settings_item_site_permissions"
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SettingsIconBox(icon = Icons.Rounded.VerifiedUser, boxSize = 36.dp, iconSize = 19.dp)
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Site permissions",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Default rules. Remembered site choices override these.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.78f)
                        )
                    }
                    SettingsValueBadge("${sitePermissions.size} saved")
                }
                configurablePermissions.forEachIndexed { idx, permType ->
                    if (idx > 0) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                    }
                    val selectedMode = settings.permissionDefaultFor(permType)
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = permType.label,
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.Medium,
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
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Remembered decisions (${sitePermissions.size})",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        onClick = onShowSitePermissionsDialog,
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Text("View all")
                    }
                }
                if (sitePermissions.isEmpty()) {
                    Text(
                        text = "No per-site decisions saved yet.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.72f)
                    )
                } else {
                    sitePermissions.forEach { perm ->
                        val typeLabel = runCatching {
                            SitePermissionType.valueOf(perm.permissionType).label
                        }.getOrDefault(perm.permissionType)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp),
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
                                    text = "$typeLabel | ${if (perm.granted) "Allowed" else "Blocked"}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.72f)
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
                                    contentDescription = "Remove remembered permission for ${perm.host}"
                                )
                            }
                        }
                    }
                }
            }
        }
        item(key = "site_controls") {
            SettingsCardContainer(
                highlighted = highlightItemId == "site_controls",
                tag = "settings_item_site_controls"
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SettingsIconBox(icon = Icons.Rounded.Tune, boxSize = 36.dp, iconSize = 19.dp)
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Per-site controls",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Cookies, tracking policy, and desktop mode per site.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.78f)
                        )
                    }
                    SettingsValueBadge("${displayedRules.size} site${if (displayedRules.size == 1) "" else "s"}")
                }
                displayedRules.forEachIndexed { idx, rule ->
                    if (idx > 0) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
                    }
                    val policy = SiteTrackingPolicy.fromId(rule.trackingPolicy)
                    val isYt = GoogleDomainPolicy.isYoutubeHost(rule.host)
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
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
                                        contentDescription = "Remove site control for ${rule.host}"
                                    )
                                }
                            }
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp),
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
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp),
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
                            text = if (isYt) "Tracking protection (Strict on YouTube)" else "Tracking protection",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.72f)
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
                OutlinedButton(
                    onClick = onShowAddSiteControlDialog,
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

        stickyHeader(key = "hdr_priv_danger") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.background)
            ) {
                Spacer(modifier = Modifier.height(8.dp))
                SettingsStickySectionHeader(
                    title = SettingsSection.PRIV_DANGER.title,
                    isDanger = true
                )
            }
        }
        item(key = "clear_data") {
            SettingsCardContainer(
                highlighted = highlightItemId == "clear_data",
                isDanger = true,
                tag = "settings_item_clear_data"
            ) {
                SettingsNavRow(
                    icon = Icons.Rounded.Delete,
                    iconTint = MaterialTheme.colorScheme.error,
                    title = "Clear browsing data",
                    subtitle = "Permanently deletes selected history, cookies, cache, or site storage.",
                    isDanger = true,
                    tag = "clear_browsing_data_button",
                    onClick = onShowClearDataDialog
                )
                if (sitePermissions.isNotEmpty()) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.error.copy(alpha = 0.25f))
                    SettingsNavRow(
                        icon = Icons.Rounded.VerifiedUser,
                        iconTint = MaterialTheme.colorScheme.error,
                        title = "Clear all site permissions (${sitePermissions.size})",
                        subtitle = "Removes all remembered allow/block permission choices.",
                        isDanger = true,
                        tag = "clear_all_site_permissions_button",
                        onClick = onShowClearPermissionsDialog
                    )
                }
                if (allowedPopupSites.isNotEmpty()) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.error.copy(alpha = 0.25f))
                    SettingsNavRow(
                        icon = Icons.Rounded.Block,
                        iconTint = MaterialTheme.colorScheme.error,
                        title = "Clear popup allow list (${allowedPopupSites.size})",
                        subtitle = "Removes all sites allowed to open popups.",
                        isDanger = true,
                        tag = "clear_popup_allowlist_button",
                        onClick = onShowClearPopupAllowlistDialog
                    )
                }
            }
        }

        item(key = "priv_bottom_spacer") {
            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun MediaDownloadsSettingsPage(
    settings: BrowserSettings,
    audioCapabilities: AudioCapabilities,
    listState: LazyListState,
    highlightItemId: String?,
    onSetBackgroundPlay: (Boolean) -> Unit,
    onSetBackgroundCrossfade: (Boolean) -> Unit,
    onSetBackgroundCrossfadeSeconds: (Int) -> Unit,
    onSetAodAudioVisualEnabled: (Boolean) -> Unit,
    onSetLockScreenVfxEnabled: (Boolean) -> Unit,
    onSetEnhancedVideoPlayerEnabled: (Boolean) -> Unit = {},
    onSetPreferMaxAudioQuality: (Boolean) -> Unit,
    onSetAudioEqEnabled: (Boolean) -> Unit,
    onSelectAudioEqPreset: (AudioEqPreset) -> Unit,
    onSetAudioEqBand: (Int, Int) -> Unit,
    onSetAudioLoudnessEnabled: (Boolean) -> Unit,
    onSetAudioLoudnessGainMb: (Int) -> Unit,
    onSetSpatialAudioEnabled: (Boolean) -> Unit,
    onOpenDownloads: () -> Unit
) {
    LaunchedEffect(highlightItemId) {
        val index = when (highlightItemId) {
            "background_play" -> 1
            "crossfade" -> 2
            "aod_vfx" -> 3
            "lock_screen_vfx" -> 4
            "audio_quality" -> 6
            "download_manager" -> 8
            "download_location" -> 10
            else -> null
        }
        if (index != null) listState.animateScrollToItem(index)
    }

    val ctx = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val isPowerSave = remember(ctx) {
        val pm = ctx.getSystemService(Context.POWER_SERVICE) as? PowerManager
        pm?.isPowerSaveMode == true
    }
    var canUseFullScreenIntent by remember(ctx) {
        mutableStateOf(com.example.media.MediaPlaybackBridge.canUseFullScreenIntent(ctx))
    }
    var isIgnoringBatteryOpt by remember(ctx) {
        mutableStateOf(BatteryOptimizationHelper.isIgnoringBatteryOptimizations(ctx))
    }
    var showBatteryConsentDialog by remember { mutableStateOf(false) }
    var showOemBatteryGuideDialog by remember { mutableStateOf(false) }
    val batteryGuidance = remember {
        BackgroundPlaybackPolicy.buildManufacturerGuidance(
            rawManufacturer = Build.MANUFACTURER.orEmpty(),
            rawBrand = Build.BRAND.orEmpty()
        )
    }
    DisposableEffect(lifecycleOwner, ctx) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                canUseFullScreenIntent = com.example.media.MediaPlaybackBridge.canUseFullScreenIntent(ctx)
                isIgnoringBatteryOpt = BatteryOptimizationHelper.isIgnoringBatteryOptimizations(ctx)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val aodCapable = remember { Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1 }
    val normalizedBands = remember(settings.audioEqBandLevelsDb) {
        AudioQualityPolicy.normalizeBands(settings.audioEqBandLevelsDb)
    }
    val routeDetail = if (audioCapabilities.activeRouteName.isNotBlank()) {
        "${audioCapabilities.activeRoute.label} (${audioCapabilities.activeRouteName})"
    } else {
        audioCapabilities.activeRoute.label
    }

    LazyColumn(
        state = listState,
        contentPadding = PaddingValues(horizontal = LumaSpace.lg, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier
            .fillMaxSize()
            .widthIn(max = 760.dp)
            .clipToBounds()
            .testTag("settings_subpage_media_downloads")
    ) {
        stickyHeader(key = "hdr_media_playback") {
            SettingsStickySectionHeader(title = SettingsSection.MEDIA_PLAYBACK.title)
        }
        item(key = "background_play") {
            SettingsCardContainer(
                highlighted = highlightItemId == "background_play",
                tag = "settings_item_background_play"
            ) {
                SettingsToggleRow(
                    icon = Icons.Rounded.PlayCircleOutline,
                    title = "Background playback",
                    description = "Keep audio/video playing when switching tabs, swiping recents, or locking the screen until you stop it.",
                    checked = settings.backgroundPlayEnabled,
                    switchTag = "background_play_switch",
                    onCheckedChange = onSetBackgroundPlay
                )
                if (settings.backgroundPlayEnabled) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                    Text(
                        text = if (isIgnoringBatteryOpt) {
                            "Battery: Unrestricted (helps keep background playback alive until you stop it)."
                        } else {
                            "Battery: Optimized (Android may pause background playback after screen off)."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (isIgnoringBatteryOpt) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurface.copy(alpha = 0.78f)
                        },
                        modifier = Modifier.testTag("battery_optimization_status_label")
                    )
                    if (!isIgnoringBatteryOpt) {
                        OutlinedButton(
                            onClick = { showBatteryConsentDialog = true },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("battery_exemption_button")
                        ) {
                            Text("Allow unrestricted battery")
                        }
                    }
                    OutlinedButton(
                        onClick = { showOemBatteryGuideDialog = true },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("manufacturer_battery_guide_button")
                    ) {
                        Text("Battery tips for ${batteryGuidance.manufacturer.displayName}")
                    }
                }
            }
        }
        item(key = "enhanced_video_player") {
            SettingsCardContainer(
                highlighted = highlightItemId == "enhanced_video_player",
                tag = "settings_item_enhanced_video_player"
            ) {
                SettingsToggleRow(
                    icon = Icons.Rounded.PlayCircleOutline,
                    title = "Luma enhanced player controls",
                    description = if (settings.enhancedVideoPlayerEnabled) {
                        "ON uses Luma's custom fullscreen overlay on HTML5 sites. YouTube keeps its own player."
                    } else {
                        "OFF (default) uses each website's own inline and fullscreen player controls."
                    },
                    checked = settings.enhancedVideoPlayerEnabled,
                    switchTag = "enhanced_video_player_switch",
                    onCheckedChange = onSetEnhancedVideoPlayerEnabled
                )
            }
        }
        item(key = "crossfade") {
            SettingsCardContainer(
                highlighted = highlightItemId == "crossfade",
                tag = "settings_item_crossfade"
            ) {
                SettingsToggleRow(
                    icon = Icons.Rounded.RadioButtonChecked,
                    title = "Auto-crossfade next video",
                    description = if (settings.backgroundPlayEnabled) {
                        "Fades audio out/in across prefetched YouTube track transitions."
                    } else {
                        "Enable Background playback above to use auto-crossfade."
                    },
                    checked = settings.backgroundCrossfadeEnabled,
                    enabled = settings.backgroundPlayEnabled,
                    valueLabel = if (settings.backgroundCrossfadeEnabled) "${settings.backgroundCrossfadeSeconds}s" else "OFF",
                    switchTag = "background_crossfade_switch",
                    onCheckedChange = onSetBackgroundCrossfade
                )
                Text(
                    text = "Crossfade lead time: ${settings.backgroundCrossfadeSeconds}s",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f)
                )
                Slider(
                    value = settings.backgroundCrossfadeSeconds.toFloat(),
                    onValueChange = { onSetBackgroundCrossfadeSeconds(it.roundToInt()) },
                    valueRange = CrossfadeConfig.MIN_LEAD_SECONDS.toFloat()..
                        CrossfadeConfig.MAX_LEAD_SECONDS.toFloat(),
                    steps = CrossfadeConfig.MAX_LEAD_SECONDS - CrossfadeConfig.MIN_LEAD_SECONDS - 1,
                    enabled = settings.backgroundPlayEnabled && settings.backgroundCrossfadeEnabled,
                    modifier = Modifier.testTag("crossfade_seconds_slider")
                )
                Text(
                    text = "Single-session transition (fades out, switches video, fades in; not dual-stream).",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.68f)
                )
            }
        }
        item(key = "aod_vfx") {
            SettingsCardContainer(
                highlighted = highlightItemId == "aod_vfx",
                tag = "settings_item_aod_vfx"
            ) {
                SettingsToggleRow(
                    icon = Icons.Rounded.BrightnessLow,
                    title = "AOD-style VFX visual",
                    description = if (settings.backgroundPlayEnabled) {
                        AodVisualPolicy.platformSupportSummary(
                            aodAvailable = aodCapable,
                            powerSaveActive = isPowerSave
                        )
                    } else {
                        "Enable Background playback above to show AOD-style visuals."
                    },
                    checked = settings.aodAudioVisualEnabled,
                    enabled = settings.backgroundPlayEnabled,
                    switchTag = "aod_visual_switch",
                    onCheckedChange = onSetAodAudioVisualEnabled
                )
            }
        }
        item(key = "lock_screen_vfx") {
            SettingsCardContainer(
                highlighted = highlightItemId == "lock_screen_vfx",
                tag = "settings_item_lock_screen_vfx"
            ) {
                SettingsToggleRow(
                    icon = Icons.Rounded.Lock,
                    title = "Lock screen YouTube VFX",
                    description = if (settings.backgroundPlayEnabled) {
                        AodVisualPolicy.lockScreenSupportSummary(
                            fullScreenIntentAllowed = canUseFullScreenIntent,
                            powerSaveActive = isPowerSave
                        )
                    } else {
                        "Enable Background playback above to show lock screen VFX when YouTube plays."
                    },
                    checked = settings.lockScreenVfxEnabled,
                    enabled = settings.backgroundPlayEnabled,
                    switchTag = "lock_screen_vfx_switch",
                    onCheckedChange = onSetLockScreenVfxEnabled
                )
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE &&
                    settings.backgroundPlayEnabled &&
                    settings.lockScreenVfxEnabled &&
                    !canUseFullScreenIntent
                ) {
                    OutlinedButton(
                        onClick = {
                            runCatching {
                                val intent = Intent(
                                    Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT,
                                    Uri.parse("package:${ctx.packageName}")
                                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                ctx.startActivity(intent)
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("grant_fullscreen_intent_button")
                    ) {
                        Text("Allow full-screen lock display")
                    }
                }
            }
        }

        stickyHeader(key = "hdr_media_audio") {
            SettingsStickySectionHeader(title = SettingsSection.MEDIA_AUDIO.title)
        }
        item(key = "audio_quality") {
            SettingsCardContainer(
                highlighted = highlightItemId == "audio_quality",
                tag = "settings_item_audio_quality"
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SettingsIconBox(icon = Icons.Rounded.GraphicEq, boxSize = 36.dp, iconSize = 19.dp)
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Audio output quality",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = routeDetail,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.testTag("audio_active_route_label")
                        )
                    }
                    SettingsValueBadge(if (settings.preferMaxAudioQuality) "Max" else "Standard")
                }
                Text(
                    text = "Web streams are typically lossy (Opus/AAC), not lossless. EQ/loudness use Android audio effects when allowed by the device.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.74f)
                )
                if (audioCapabilities.statusNote.isNotBlank()) {
                    Text(
                        text = audioCapabilities.statusNote,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.72f)
                    )
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
                SettingsToggleRow(
                    title = "Prefer maximum source quality",
                    description = "Requests highest available bitrate without unnecessary downgrading.",
                    checked = settings.preferMaxAudioQuality,
                    switchTag = "prefer_max_audio_quality_switch",
                    onCheckedChange = onSetPreferMaxAudioQuality
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
                SettingsToggleRow(
                    title = "5-band equalizer",
                    description = "Choose a preset or tune bands (switches to Custom automatically).",
                    checked = settings.audioEqEnabled,
                    valueLabel = if (settings.audioEqEnabled) settings.audioEqPreset.label else "OFF",
                    switchTag = "audio_eq_switch",
                    onCheckedChange = onSetAudioEqEnabled
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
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
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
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
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
                SettingsToggleRow(
                    title = "Spatial audio",
                    description = if (audioCapabilities.spatialSupported) {
                        "Supported on this device. Applies when enabled for compatible routes."
                    } else {
                        "Unavailable: not supported by this device or Android version."
                    },
                    checked = audioCapabilities.spatialSupported && settings.spatialAudioEnabled,
                    enabled = audioCapabilities.spatialSupported,
                    valueLabel = if (!audioCapabilities.spatialSupported) "Unavailable" else if (settings.spatialAudioEnabled) "ON" else "OFF",
                    switchTag = "spatial_audio_switch",
                    onCheckedChange = onSetSpatialAudioEnabled
                )
            }
        }

        stickyHeader(key = "hdr_media_downloads") {
            SettingsStickySectionHeader(title = SettingsSection.MEDIA_DOWNLOADS_SEC.title)
        }
        item(key = "download_manager") {
            SettingsCardContainer(
                highlighted = highlightItemId == "download_manager",
                tag = "settings_item_download_manager"
            ) {
                SettingsNavRow(
                    icon = Icons.Rounded.Download,
                    title = "Download manager",
                    subtitle = "View active, paused, completed, and failed downloads",
                    tag = "open_downloads_button",
                    onClick = onOpenDownloads
                )
            }
        }

        stickyHeader(key = "hdr_media_info") {
            SettingsStickySectionHeader(title = SettingsSection.MEDIA_INFO.title)
        }
        item(key = "download_location") {
            SettingsCardContainer(
                highlighted = highlightItemId == "download_location",
                tag = "settings_item_download_location"
            ) {
                SettingsInfoRow(
                    icon = Icons.Rounded.Folder,
                    title = "Download location",
                    description = "Saved directly inside your Android Downloads folder.",
                    valueText = SettingsCatalog.DOWNLOAD_LOCATION_DISPLAY
                )
            }
        }

        item(key = "media_bottom_spacer") {
            Spacer(modifier = Modifier.height(24.dp))
        }
    }

    if (showBatteryConsentDialog) {
        AlertDialog(
            onDismissRequest = { showBatteryConsentDialog = false },
            title = { Text("Allow unrestricted battery?") },
            text = {
                Text(
                    "LumaBrowser asks Android to skip battery optimization only so supported background playback keeps running when your screen is off or you switch apps. It does not run background ads or tracking, and you can change this anytime in Android settings."
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showBatteryConsentDialog = false
                        BatteryOptimizationHelper.launchBatteryExemptionWithFallback(ctx)
                    },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("battery_consent_confirm_button")
                ) {
                    Text("Continue")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showBatteryConsentDialog = false },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("battery_consent_dismiss_button")
                ) {
                    Text("Not now")
                }
            }
        )
    }

    if (showOemBatteryGuideDialog) {
        AlertDialog(
            onDismissRequest = { showOemBatteryGuideDialog = false },
            title = { Text(batteryGuidance.title) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    batteryGuidance.steps.forEachIndexed { idx, step ->
                        Text(
                            text = "${idx + 1}. $step",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    Text(
                        text = batteryGuidance.settingsHint,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.72f)
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showOemBatteryGuideDialog = false
                        BatteryOptimizationHelper.launchManufacturerBatterySettings(ctx)
                    },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("oem_battery_open_settings_button")
                ) {
                    Text("Open battery settings")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showOemBatteryGuideDialog = false },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("oem_battery_close_button")
                ) {
                    Text("Close")
                }
            }
        )
    }
}
