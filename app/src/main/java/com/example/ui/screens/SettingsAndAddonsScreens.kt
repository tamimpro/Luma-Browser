package com.example.ui.screens

import android.content.Context
import android.os.Build
import android.os.PowerManager
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.Videocam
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import kotlin.math.roundToInt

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
    onOpenAddons: () -> Unit,
    onOpenAbout: () -> Unit,
    onBack: () -> Unit
) {
    var showWebRtcWarning by remember { mutableStateOf(false) }
    var showCustomDohDialog by remember { mutableStateOf(false) }
    var showClearDataDialog by remember { mutableStateOf(false) }
    var showSitePermissionsDialog by remember { mutableStateOf(false) }
    var showAddSiteControlDialog by remember { mutableStateOf(false) }
    var showAddPopupSiteDialog by remember { mutableStateOf(false) }

    LibraryScaffold(title = "Settings", onBack = onBack) {
        LazyColumn(
            contentPadding = PaddingValues(LumaSpace.lg),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            item {
                SettingsSectionCard(
                    title = "Search Engine",
                    icon = Icons.Rounded.Search
                ) {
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

            item {
                SettingsSectionCard(
                    title = "Privacy Level",
                    icon = Icons.Rounded.Shield
                ) {
                    PrivacyLevel.entries.forEach { level ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { onSelectPrivacyLevel(level) }
                                .padding(vertical = 6.dp)
                        ) {
                            Row(
                                modifier = Modifier.heightIn(min = 44.dp),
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

                    Spacer(modifier = Modifier.height(8.dp))

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("HTTPS-Only Mode", style = MaterialTheme.typography.titleMedium)
                            Text(
                                text = "Upgrades HTTP connections to HTTPS and blocks active mixed content on HTTPS pages.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Switch(
                            checked = settings.httpsOnlyEnabled,
                            onCheckedChange = onSetHttpsOnly
                        )
                    }
                }
            }

            item {
                SettingsSectionCard(
                    title = "Site Permission Defaults",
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
                            Text(
                                text = permType.label,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth()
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
                        if (sitePermissions.isNotEmpty()) {
                            TextButton(
                                onClick = onClearSitePermissions,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("clear_all_site_permissions_button")
                            ) {
                                Text("Clear all")
                            }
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
                                        text = "$typeLabel • ${if (perm.granted) "Allowed" else "Blocked"}",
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

            item {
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
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                val options = if (isYt) {
                                    listOf(SiteTrackingPolicy.STRICT)
                                } else {
                                    SiteTrackingPolicy.entries
                                }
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
                                        label = { Text(label) }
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

            item {
                SettingsSectionCard(
                    title = "Popups & Redirects",
                    icon = Icons.Rounded.Block
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Block popups", style = MaterialTheme.typography.titleMedium)
                            Text(
                                text = "Blocks script, overlay, and ad popups by default. Real link taps, login popups, payments, and downloads still work.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Switch(
                            checked = settings.blockPopupsEnabled,
                            onCheckedChange = onSetBlockPopups,
                            modifier = Modifier.testTag("block_popups_switch")
                        )
                    }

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

            item {
                SettingsSectionCard(
                    title = "WebRTC (video calls)",
                    icon = Icons.Rounded.Videocam
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Enable WebRTC", style = MaterialTheme.typography.titleMedium)
                            Text(
                                text = "Off by default because peer connections can reveal your IP address to websites. Changes apply live; open pages may need reload.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Switch(
                            checked = settings.webRtcEnabled,
                            onCheckedChange = { wantEnable ->
                                if (wantEnable) showWebRtcWarning = true else onSetWebRtc(false)
                            },
                            modifier = Modifier.testTag("webrtc_switch")
                        )
                    }
                }
            }

            item {
                SettingsSectionCard(
                    title = "DNS-over-HTTPS & ECH",
                    icon = Icons.Rounded.Dns
                ) {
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

            item {
                SettingsSectionCard(
                    title = "Theme & Text Size",
                    icon = Icons.Rounded.Palette
                ) {
                    Text(
                        text = "Cosmic artwork themes",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    val artworkThemes = remember {
                        LumaThemeMode.entries.filter { it.hasArtwork }
                    }
                    val classicThemes = remember {
                        LumaThemeMode.entries.filter { !it.hasArtwork }
                    }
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
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = "Sites that support native dark mode automatically use their own dark styling. Sites without native dark mode stay in their original appearance (no forced darkening). You can override any site with Auto / Native / Off from the lock icon menu. New installs and theme reset default to Nebula.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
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
                    if (siteDarkOverrides.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(8.dp))
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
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
                    Spacer(modifier = Modifier.height(10.dp))
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
                    Spacer(modifier = Modifier.height(10.dp))
                    val clampedZoom = settings.defaultTextZoomPercent.coerceIn(50, 150)
                    Text(
                        text = if (clampedZoom == 100) "Default Text Size: 100% (Default)" else "Default Text Size: $clampedZoom%",
                        style = MaterialTheme.typography.labelLarge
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
                    Spacer(modifier = Modifier.height(10.dp))
                    OutlinedButton(
                        onClick = onResetThemeDefaults,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("reset_theme_defaults_button")
                    ) {
                        Text("Reset theme defaults (Nebula)")
                    }
                }
            }

            item {
                SettingsSectionCard(
                    title = "Add-ons, Data & Engine",
                    icon = Icons.Rounded.Security
                ) {
                    SettingsActionRow(
                        icon = Icons.Rounded.VerifiedUser,
                        iconTint = MaterialTheme.colorScheme.primary,
                        title = "Site permissions (${sitePermissions.size})",
                        onClick = { showSitePermissionsDialog = true }
                    )
                    SettingsActionRow(
                        icon = Icons.Rounded.Extension,
                        iconTint = MaterialTheme.colorScheme.primary,
                        title = "Firefox Add-ons",
                        onClick = onOpenAddons
                    )
                    SettingsActionRow(
                        icon = Icons.Rounded.Delete,
                        iconTint = MaterialTheme.colorScheme.error,
                        title = "Clear browsing data",
                        onClick = { showClearDataDialog = true }
                    )
                    val updateSubtitle = when (updateState) {
                        is AppUpdateState.Available -> "Update available (v${updateState.release.versionName})"
                        is AppUpdateState.Downloading -> "Downloading update..."
                        is AppUpdateState.ReadyToInstall -> "Ready to install"
                        is AppUpdateState.Checking -> "Checking for updates..."
                        is AppUpdateState.UpToDate -> "v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) is up to date"
                        else -> "Current v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})"
                    }
                    SettingsActionRow(
                        icon = Icons.Rounded.SystemUpdate,
                        iconTint = MaterialTheme.colorScheme.primary,
                        title = "Check for updates",
                        subtitle = updateSubtitle,
                        showBadge = updateState is AppUpdateState.Available || updateState is AppUpdateState.ReadyToInstall,
                        isLoading = updateState is AppUpdateState.Checking,
                        tag = "check_updates_button",
                        onClick = onCheckForUpdates
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Update prompt on startup",
                                style = MaterialTheme.typography.bodyLarge
                            )
                            Text(
                                text = "Quietly check once per hour and prompt when a new version is available.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Switch(
                            checked = settings.entryUpdatePromptsEnabled,
                            onCheckedChange = onSetEntryUpdatePrompts,
                            modifier = Modifier.testTag("entry_update_prompts_switch")
                        )
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Confirm before exiting",
                                style = MaterialTheme.typography.bodyLarge
                            )
                            Text(
                                text = "Show a warning before closing the app when pressing Back with nothing left to go back to.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Switch(
                            checked = settings.confirmBeforeExit,
                            onCheckedChange = onSetConfirmBeforeExit,
                            modifier = Modifier.testTag("confirm_before_exit_switch")
                        )
                    }
                    SettingsActionRow(
                        icon = Icons.Rounded.Info,
                        iconTint = MaterialTheme.colorScheme.secondary,
                        title = "About LumaBrowser",
                        onClick = onOpenAbout
                    )
                }
            }

            item {
                SettingsSectionCard(
                    title = "Background Play & Crossfade",
                    icon = androidx.compose.material.icons.Icons.Rounded.GraphicEq
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Background playback",
                                style = MaterialTheme.typography.bodyLarge
                            )
                            Text(
                                text = "Keep audio/video playing when switching tabs or turning off the screen.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Switch(
                            checked = settings.backgroundPlayEnabled,
                            onCheckedChange = onSetBackgroundPlay,
                            modifier = Modifier.testTag("background_play_switch")
                        )
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Auto-crossfade next video",
                                style = MaterialTheme.typography.bodyLarge
                            )
                            Text(
                                text = "Prefetches the next YouTube video and fades audio out/in across transitions.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Switch(
                            checked = settings.backgroundCrossfadeEnabled,
                            enabled = settings.backgroundPlayEnabled,
                            onCheckedChange = onSetBackgroundCrossfade,
                            modifier = Modifier.testTag("background_crossfade_switch")
                        )
                    }

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp)
                    ) {
                        Text(
                            text = "Crossfade lead time: ${settings.backgroundCrossfadeSeconds}s",
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Slider(
                            value = settings.backgroundCrossfadeSeconds.toFloat(),
                            onValueChange = { onSetBackgroundCrossfadeSeconds(kotlin.math.round(it).toInt()) },
                            valueRange = com.example.core.CrossfadeConfig.MIN_LEAD_SECONDS.toFloat()..
                                com.example.core.CrossfadeConfig.MAX_LEAD_SECONDS.toFloat(),
                            steps = com.example.core.CrossfadeConfig.MAX_LEAD_SECONDS -
                                com.example.core.CrossfadeConfig.MIN_LEAD_SECONDS - 1,
                            enabled = settings.backgroundPlayEnabled && settings.backgroundCrossfadeEnabled,
                            modifier = Modifier.testTag("crossfade_seconds_slider")
                        )
                        Text(
                            text = "Single-session GeckoView transition: one active media stream per tab (fades out, navigates to prefetched video, and fades in — not simultaneous dual-stream decoding).",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
                    Spacer(modifier = Modifier.height(6.dp))

                    val ctx = LocalContext.current
                    val isPowerSave = remember(ctx) {
                        val pm = ctx.getSystemService(Context.POWER_SERVICE) as? PowerManager
                        pm?.isPowerSaveMode == true
                    }
                    val aodCapable = remember { Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1 }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Lock-screen ambient visual",
                                style = MaterialTheme.typography.bodyLarge
                            )
                            Text(
                                text = AodVisualPolicy.platformSupportSummary(
                                    aodAvailable = aodCapable,
                                    powerSaveActive = isPowerSave
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Switch(
                            checked = settings.aodAudioVisualEnabled,
                            enabled = settings.backgroundPlayEnabled,
                            onCheckedChange = onSetAodAudioVisualEnabled,
                            modifier = Modifier.testTag("aod_visual_switch")
                        )
                    }
                }
            }

            item {
                SettingsSectionCard(
                    title = "Audio Output Quality",
                    icon = Icons.Rounded.GraphicEq
                ) {
                    val routeDetail = if (audioCapabilities.activeRouteName.isNotBlank()) {
                        "${audioCapabilities.activeRoute.label} (${audioCapabilities.activeRouteName})"
                    } else {
                        audioCapabilities.activeRoute.label
                    }
                    Text(
                        text = "Active output: $routeDetail",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.testTag("audio_active_route_label")
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = AudioQualityPolicy.HONEST_SOURCE_DISCLOSURE,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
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
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Prefer maximum source quality",
                                style = MaterialTheme.typography.bodyLarge
                            )
                            Text(
                                text = "Avoids downgrading audio tracks where sites expose multiple bitrates.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Switch(
                            checked = settings.preferMaxAudioQuality,
                            onCheckedChange = onSetPreferMaxAudioQuality,
                            modifier = Modifier.testTag("prefer_max_audio_quality_switch")
                        )
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
                    Spacer(modifier = Modifier.height(6.dp))

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "5-band equalizer",
                                style = MaterialTheme.typography.bodyLarge
                            )
                            Text(
                                text = "Shapes frequency response via Android audio effects when permitted.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Switch(
                            checked = settings.audioEqEnabled,
                            onCheckedChange = onSetAudioEqEnabled,
                            modifier = Modifier.testTag("audio_eq_switch")
                        )
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        AudioEqPreset.entries.forEach { preset ->
                            val selected = settings.audioEqPreset == preset
                            FilterChip(
                                selected = selected,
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
                                onValueChange = { raw ->
                                    onSetAudioEqBand(idx, raw.roundToInt())
                                },
                                valueRange = AudioQualityPolicy.MIN_BAND_DB.toFloat()..
                                    AudioQualityPolicy.MAX_BAND_DB.toFloat(),
                                steps = (AudioQualityPolicy.MAX_BAND_DB - AudioQualityPolicy.MIN_BAND_DB) - 1,
                                enabled = settings.audioEqEnabled,
                                modifier = Modifier.testTag("audio_eq_band_slider_$idx")
                            )
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
                    Spacer(modifier = Modifier.height(6.dp))

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Loudness boost",
                                style = MaterialTheme.typography.bodyLarge
                            )
                            Text(
                                text = "Gentle gain boost for quiet videos (${AudioQualityPolicy.formatLoudnessDb(settings.audioLoudnessGainMb)}).",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Switch(
                            checked = settings.audioLoudnessEnabled,
                            onCheckedChange = onSetAudioLoudnessEnabled,
                            modifier = Modifier.testTag("audio_loudness_switch")
                        )
                    }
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

                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
                    Spacer(modifier = Modifier.height(6.dp))

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Spatial audio",
                                style = MaterialTheme.typography.bodyLarge
                            )
                            Text(
                                text = if (audioCapabilities.spatialSupported) {
                                    "Supported by this device. Off by default; applies when enabled and supported by the output route."
                                } else {
                                    "Not supported by this device or Android version."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Switch(
                            checked = audioCapabilities.spatialSupported && settings.spatialAudioEnabled,
                            enabled = audioCapabilities.spatialSupported,
                            onCheckedChange = onSetSpatialAudioEnabled,
                            modifier = Modifier.testTag("spatial_audio_switch")
                        )
                    }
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
                    TextButton(onClick = onClearSitePermissions) { Text("Clear all") }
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
