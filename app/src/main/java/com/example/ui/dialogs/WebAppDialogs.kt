package com.example.ui.dialogs

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.InstallMobile
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.InstalledWebApp
import com.example.core.UrlUtils
import com.example.core.WebAppManifestInfo
import com.example.core.WebAppPolicy
import com.example.data.WebAppRegistry

@Composable
fun InstallWebAppDialog(
    pageUrl: String,
    pageTitle: String,
    isPrivateTab: Boolean,
    manifest: WebAppManifestInfo?,
    onDismiss: () -> Unit,
    onConfirmInstall: (customName: String, allowOpenNormal: Boolean) -> Unit
) {
    val context = LocalContext.current
    val isYt = remember(pageUrl) { WebAppPolicy.isYoutubeAppHost(pageUrl) }
    val isInstallable = remember(manifest, isYt) {
        isYt || (manifest != null && WebAppPolicy.isInstallablePwa(manifest))
    }
    val initialName: String = remember(pageUrl, pageTitle, manifest, isYt) {
        when {
            isYt -> "YouTube"
            manifest != null && manifest.bestDisplayName.isNotBlank() -> manifest.bestDisplayName
            pageTitle.isNotBlank() -> pageTitle.take(30)
            else -> UrlUtils.extractHost(pageUrl).ifBlank { "Web App" }
        }
    }
    var appName by remember(initialName) { mutableStateOf(initialName) }
    var previewBitmap by remember { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(pageUrl, appName, manifest) {
        val candidate = manifest?.let { WebAppPolicy.resolveShortcutIconCandidate(it) }
        val resolvedIconUrl = candidate?.src?.let {
            WebAppPolicy.resolveAbsoluteUrl(manifest.manifestUrl.ifBlank { pageUrl }, it)
        }.orEmpty()
        val themeHex = if (isYt) WebAppPolicy.YOUTUBE_THEME_HEX else manifest?.themeColor.orEmpty()
        val preview = runCatching {
            WebAppRegistry.fetchAndCacheIcon(
                context = context,
                appId = "preview_tmp",
                iconUrl = resolvedIconUrl,
                appName = appName.ifBlank { initialName },
                themeColorHex = themeHex,
                isMaskable = candidate?.isMaskable == true
            ).first
        }.getOrNull() ?: WebAppRegistry.renderMonogramIconBitmap(appName.ifBlank { initialName }, themeHex)
        previewBitmap = preview
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Rounded.InstallMobile,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
        },
        title = {
            Text(
                text = when {
                    isPrivateTab -> "Private tab shortcut"
                    isInstallable -> "Install app"
                    else -> "Add to Home screen"
                },
                modifier = Modifier.testTag("install_webapp_dialog_title")
            )
        },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                if (isPrivateTab) {
                    Text(
                        text = WebAppPolicy.privateTabBlockMessage(),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Shortcuts always open in normal standalone mode so private history is not leaked.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        val bmp = previewBitmap
                        if (bmp != null) {
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = "Shortcut icon preview",
                                modifier = Modifier
                                    .size(56.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .testTag("install_webapp_icon_preview")
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .size(56.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(MaterialTheme.colorScheme.primaryContainer),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = WebAppPolicy.monogramForName(appName),
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = UrlUtils.extractHost(pageUrl),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = when {
                                    isYt -> "YouTube standalone app mode (no URL bar, ad-free playback preserved)"
                                    isInstallable -> "Opens in standalone app mode without URL bar"
                                    else -> "Shortcut opens cleanly in standalone mode inside LumaBrowser"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    OutlinedTextField(
                        value = appName,
                        onValueChange = { nextName -> appName = nextName.take(30) },
                        label = { Text("App name") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("install_webapp_name_input")
                    )

                    Text(
                        text = "Runs in standalone app mode inside LumaBrowser (not a WebAPK).",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        confirmButton = {
            if (isPrivateTab) {
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("install_webapp_private_ok")
                ) {
                    Text("Got it")
                }
            } else {
                Button(
                    onClick = { onConfirmInstall(appName.trim().ifBlank { initialName }, false) },
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("install_webapp_confirm_button")
                ) {
                    Text(if (isInstallable) "Install" else "Add")
                }
            }
        },
        dismissButton = {
            if (!isPrivateTab) {
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Text("Cancel")
                }
            }
        }
    )
}

@Composable
fun InstalledWebAppsDialog(
    apps: List<InstalledWebApp>,
    onOpenApp: (InstalledWebApp) -> Unit,
    onRenameApp: (id: String, newName: String) -> Unit,
    onRemoveApp: (InstalledWebApp) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var renamingApp by remember { mutableStateOf<InstalledWebApp?>(null) }
    var renameText by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "Installed web apps",
                modifier = Modifier.testTag("installed_webapps_dialog_title")
            )
        },
        text = {
            if (apps.isEmpty()) {
                Text(
                    text = "No web apps added yet. Open any site menu and choose Add to Home screen or Install app.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 320.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(apps, key = { it.id }) { app ->
                            val icon = remember(app.id, app.iconFilePath) {
                                WebAppRegistry.loadCachedIconOrMonogram(context, app)
                            }
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Image(
                                        bitmap = icon.asImageBitmap(),
                                        contentDescription = app.name,
                                        modifier = Modifier
                                            .size(38.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = app.name,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = UrlUtils.extractHost(app.startUrl),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    IconButton(
                                        onClick = { onOpenApp(app) },
                                        modifier = Modifier.minimumInteractiveComponentSize()
                                    ) {
                                        Icon(Icons.Rounded.OpenInNew, contentDescription = "Open ${app.name}")
                                    }
                                    IconButton(
                                        onClick = {
                                            renamingApp = app
                                            renameText = app.name
                                        },
                                        modifier = Modifier.minimumInteractiveComponentSize()
                                    ) {
                                        Icon(Icons.Rounded.Edit, contentDescription = "Rename ${app.name}")
                                    }
                                    IconButton(
                                        onClick = { onRemoveApp(app) },
                                        modifier = Modifier.minimumInteractiveComponentSize()
                                    ) {
                                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "Remove ${app.name}")
                                    }
                                }
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "Removing an app clears its registry entry here. If pinned on your home screen, remove the launcher icon manually.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.minimumInteractiveComponentSize()
            ) {
                Text("Done")
            }
        }
    )

    renamingApp?.let { target ->
        AlertDialog(
            onDismissRequest = { renamingApp = null },
            title = { Text("Rename app") },
            text = {
                OutlinedTextField(
                    value = renameText,
                    onValueChange = { renameText = it.take(30) },
                    singleLine = true,
                    label = { Text("Name") },
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onRenameApp(target.id, renameText.trim().ifBlank { target.name })
                        renamingApp = null
                    },
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { renamingApp = null },
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Text("Cancel")
                }
            }
        )
    }
}
