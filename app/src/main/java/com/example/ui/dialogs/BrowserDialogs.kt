package com.example.ui.dialogs

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AddToHomeScreen
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChromeReaderMode
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DesktopWindows
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.FindInPage
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.BrowserTab
import com.example.core.GroupColor
import com.example.core.TabGroup
import com.example.data.ShortcutEntity
import com.example.engine.ContextMenuRequest
import com.example.engine.PendingAddonInstall
import com.example.engine.SitePermissionRequest
import com.example.engine.WebPromptRequest

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BrowserMenuSheet(
    tab: BrowserTab?,
    isBookmarked: Boolean,
    onDismiss: () -> Unit,
    onNewTab: () -> Unit,
    onNewPrivateTab: () -> Unit,
    onGoHome: () -> Unit,
    onToggleBookmark: () -> Unit,
    onOpenBookmarks: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenDownloads: () -> Unit,
    onOpenAddons: () -> Unit,
    onOpenQr: () -> Unit,
    onFindInPage: () -> Unit,
    onToggleDesktopMode: () -> Unit,
    onToggleReaderMode: () -> Unit,
    onTranslatePage: () -> Unit,
    onSaveAsPdf: () -> Unit,
    onPinToHomeScreen: () -> Unit,
    onShare: () -> Unit,
    onCopyLink: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val onWebPage = tab != null && !tab.isHomepage

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp)
        ) {
            if (onWebPage) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    QuickActionIcon(
                        icon = if (isBookmarked) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                        label = if (isBookmarked) "Saved" else "Bookmark",
                        onClick = { onDismiss(); onToggleBookmark() }
                    )
                    QuickActionIcon(
                        icon = Icons.Rounded.Share,
                        label = "Share",
                        onClick = { onDismiss(); onShare() }
                    )
                    QuickActionIcon(
                        icon = Icons.Rounded.ContentCopy,
                        label = "Copy",
                        onClick = { onDismiss(); onCopyLink() }
                    )
                    QuickActionIcon(
                        icon = Icons.Rounded.Home,
                        label = "Home",
                        onClick = { onDismiss(); onGoHome() }
                    )
                }
                HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp))
            }

            MenuRow(Icons.Rounded.Add, "New Tab") { onDismiss(); onNewTab() }
            MenuRow(Icons.Rounded.VisibilityOff, "New Private Tab") { onDismiss(); onNewPrivateTab() }
            MenuRow(Icons.Rounded.Bookmark, "Bookmarks") { onDismiss(); onOpenBookmarks() }
            MenuRow(Icons.Rounded.History, "History") { onDismiss(); onOpenHistory() }
            MenuRow(Icons.Rounded.Download, "Downloads") { onDismiss(); onOpenDownloads() }
            MenuRow(Icons.Rounded.Extension, "Add-ons") { onDismiss(); onOpenAddons() }
            MenuRow(Icons.Rounded.QrCodeScanner, "Scan QR Code") { onDismiss(); onOpenQr() }

            if (onWebPage) {
                HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))
                MenuRow(Icons.Rounded.FindInPage, "Find in Page") { onDismiss(); onFindInPage() }
                MenuRow(Icons.Rounded.ChromeReaderMode, "Reader Mode") { onDismiss(); onToggleReaderMode() }
                MenuRow(Icons.Rounded.Translate, "Translate Page") { onDismiss(); onTranslatePage() }
                MenuRow(Icons.Rounded.PictureAsPdf, "Save Page as PDF") { onDismiss(); onSaveAsPdf() }
                MenuRow(Icons.Rounded.AddToHomeScreen, "Add to Home Screen") { onDismiss(); onPinToHomeScreen() }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onDismiss(); onToggleDesktopMode() }
                        .padding(horizontal = 10.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.DesktopWindows, contentDescription = null)
                    Spacer(modifier = Modifier.width(14.dp))
                    Text("Desktop site", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                    Switch(checked = tab?.desktopMode == true, onCheckedChange = { onDismiss(); onToggleDesktopMode() })
                }
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))
            MenuRow(Icons.Rounded.Settings, "Settings") { onDismiss(); onOpenSettings() }
            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Composable
private fun QuickActionIcon(icon: ImageVector, label: String, onClick: () -> Unit) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        Icon(icon, contentDescription = label, tint = MaterialTheme.colorScheme.primary)
        Spacer(modifier = Modifier.height(4.dp))
        Text(label, style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
private fun MenuRow(icon: ImageVector, label: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(modifier = Modifier.width(14.dp))
        Text(label, style = MaterialTheme.typography.bodyLarge)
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

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 8.dp)
        ) {
            Text(
                text = request.title?.takeIf { it.isNotBlank() } ?: targetUrl,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = targetUrl,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp))

            if (pickGroupMode) {
                Text("Choose a tab group", style = MaterialTheme.typography.labelLarge)
                Spacer(modifier = Modifier.height(8.dp))
                availableGroups.forEach { group ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable {
                                onDismiss()
                                onOpenInSpecificGroup(group.id, targetUrl)
                            }
                            .padding(12.dp),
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
                TextButton(onClick = { pickGroupMode = false }) { Text("Back") }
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
            Spacer(modifier = Modifier.height(18.dp))
        }
    }
}

@Composable
private fun ContextOption(label: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 13.dp),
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
        tonalElevation = 8.dp,
        shadowElevation = 8.dp,
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp)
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
            IconButton(onClick = { onNext(false) }) {
                Icon(Icons.Rounded.KeyboardArrowUp, contentDescription = "Previous match")
            }
            IconButton(onClick = { onNext(true) }) {
                Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "Next match")
            }
            IconButton(onClick = onClose) {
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
            val presets = listOf("#7B8BFF", "#5EEAD4", "#FFB74D", "#FF7A90", "#C084FC", "#FFFFFF", "#111833", "#000000")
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
                                        .size(28.dp)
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
    AlertDialog(
        onDismissRequest = { onDismiss(); request.onDecision(false) },
        title = { Text(request.title) },
        text = { Text("${request.host} wants to ${request.permissionLabel}.") },
        confirmButton = {
            Button(onClick = { onDismiss(); request.onDecision(true) }) { Text("Allow") }
        },
        dismissButton = {
            TextButton(onClick = { onDismiss(); request.onDecision(false) }) { Text("Block") }
        }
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
                Text("This Firefox add-on requests:")
                val items = (request.permissions + request.origins).take(8)
                if (items.isEmpty()) {
                    Text("No extra host permissions requested.", style = MaterialTheme.typography.bodySmall)
                } else {
                    items.forEach { perm ->
                        Text("• $perm", style = MaterialTheme.typography.bodySmall)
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
                                .size(28.dp)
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
                    onClick = { onUngroup(); onDismiss() }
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
                    TextButton(onClick = { onDelete(); onDismiss() }) {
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
