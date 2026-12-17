package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.core.LocalNetworkPolicy
import com.example.core.ParsedFtpUrl
import com.example.engine.FtpEntry
import com.example.engine.FtpErrorKind
import java.util.Locale

enum class FtpSortField(val label: String) {
    NAME("Name"),
    SIZE("Size"),
    DATE("Date")
}

data class FtpTabUiState(
    val parsedUrl: ParsedFtpUrl,
    val isLoading: Boolean = true,
    val entries: List<FtpEntry> = emptyList(),
    val usedTls: Boolean = parsedUrl.isFtps,
    val supportsRestResume: Boolean = false,
    val serverBanner: String = "",
    val errorKind: FtpErrorKind? = null,
    val errorMessage: String = "",
    val canRetryWithLogin: Boolean = false,
    val showLoginDialog: Boolean = false,
    val hasExplicitCredentials: Boolean = false,
    val prefillUsername: String = ""
)

@Composable
fun FtpBrowserScreen(
    state: FtpTabUiState,
    bottomPadding: Dp,
    onNavigateToPath: (String) -> Unit,
    onNavigateParent: () -> Unit,
    onRefresh: () -> Unit,
    onDownloadFile: (FtpEntry) -> Unit,
    onOpenLoginDialog: () -> Unit,
    onDismissLoginDialog: () -> Unit,
    onSubmitCredentials: (username: String, password: String, useFtps: Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    var searchQuery by remember(state.parsedUrl.toRedactedUrl()) { mutableStateOf("") }
    var sortField by remember { mutableStateOf(FtpSortField.NAME) }
    var sortAscending by remember { mutableStateOf(true) }

    val filteredAndSorted = remember(state.entries, searchQuery, sortField, sortAscending) {
        val q = searchQuery.trim().lowercase(Locale.US)
        val filtered = if (q.isEmpty()) {
            state.entries
        } else {
            state.entries.filter { it.name.lowercase(Locale.US).contains(q) }
        }
        val dirs = filtered.filter { it.isDirectory }
        val files = filtered.filter { !it.isDirectory }
        val cmp: Comparator<FtpEntry> = when (sortField) {
            FtpSortField.NAME -> compareBy(String.CASE_INSENSITIVE_ORDER) { it.name }
            FtpSortField.SIZE -> compareBy<FtpEntry> { it.sizeBytes }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.name }
            FtpSortField.DATE -> compareBy<FtpEntry> { it.modifiedAtMs }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.name }
        }
        val effectiveCmp = if (sortAscending) cmp else cmp.reversed()
        dirs.sortedWith(effectiveCmp) + files.sortedWith(effectiveCmp)
    }

    val parentPath = remember(state.parsedUrl.path) {
        LocalNetworkPolicy.parentPath(state.parsedUrl.path)
    }
    val breadcrumbSegments = remember(state.parsedUrl.path) {
        val norm = LocalNetworkPolicy.normalizeFtpPath(state.parsedUrl.path)
        if (norm == "/") emptyList() else norm.trimStart('/').split('/').filter { it.isNotBlank() }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .testTag("ftp_browser_screen")
    ) {
        // Header: Server identity + Encryption badge + Refresh & Login actions
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainer,
            tonalElevation = 1.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Surface(
                        shape = CircleShape,
                        color = if (state.usedTls) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.72f)
                        }
                    ) {
                        Box(
                            modifier = Modifier.padding(8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (state.usedTls) Icons.Rounded.Lock else Icons.Rounded.WarningAmber,
                                contentDescription = if (state.usedTls) "FTPS Encrypted" else "Plain FTP Unencrypted",
                                tint = if (state.usedTls) {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onErrorContainer
                                },
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "${state.parsedUrl.host}:${state.parsedUrl.port}",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = if (state.usedTls) {
                                "FTPS encrypted • ${if (state.hasExplicitCredentials) "Signed in" else "Anonymous"}"
                            } else {
                                "Plain FTP (unencrypted) • ${if (state.hasExplicitCredentials) "Signed in" else "Anonymous"}"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = if (state.usedTls) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.error
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(
                        onClick = onOpenLoginDialog,
                        modifier = Modifier.testTag("ftp_login_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Key,
                            contentDescription = "FTP server sign in",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(
                        onClick = onRefresh,
                        modifier = Modifier.testTag("ftp_refresh_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "Refresh directory",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                // Breadcrumbs row
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (parentPath != null) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            onClick = onNavigateParent,
                            modifier = Modifier.testTag("ftp_up_button")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.ArrowUpward,
                                    contentDescription = "Parent folder",
                                    modifier = Modifier.size(16.dp),
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = "Up",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (breadcrumbSegments.isEmpty()) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerHigh
                        },
                        onClick = { onNavigateToPath("/") }
                    ) {
                        Text(
                            text = "/",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (breadcrumbSegments.isEmpty()) {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                        )
                    }

                    var running = ""
                    breadcrumbSegments.forEachIndexed { idx, seg ->
                        running += "/$seg"
                        val targetPath = running
                        val isLast = idx == breadcrumbSegments.lastIndex
                        Text(
                            text = "›",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (isLast) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerHigh
                            },
                            onClick = { if (!isLast) onNavigateToPath(targetPath) }
                        ) {
                            Text(
                                text = seg,
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                color = if (isLast) {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                            )
                        }
                    }
                }
            }
        }

        // Filter & Sort bar (shown when directory has entries or search active)
        AnimatedVisibility(
            visible = state.errorKind == null && (!state.isLoading || state.entries.isNotEmpty()),
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Filter files and folders…") },
                    singleLine = true,
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                    },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Clear filter",
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("ftp_search_input")
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    FtpSortField.entries.forEach { field ->
                        val selected = sortField == field
                        FilterChip(
                            selected = selected,
                            onClick = {
                                if (selected) {
                                    sortAscending = !sortAscending
                                } else {
                                    sortField = field
                                    sortAscending = field == FtpSortField.NAME
                                }
                            },
                            label = {
                                Text(
                                    text = if (selected) {
                                        "${field.label} ${if (sortAscending) "↑" else "↓"}"
                                    } else {
                                        field.label
                                    }
                                )
                            },
                            modifier = Modifier.testTag("ftp_sort_${field.name.lowercase(Locale.US)}")
                        )
                    }
                    Spacer(modifier = Modifier.weight(1f))
                    Text(
                        text = "${filteredAndSorted.size} items",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

        // Main directory body
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            when {
                state.isLoading && state.entries.isEmpty() -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(34.dp),
                            strokeWidth = 3.dp
                        )
                        Spacer(modifier = Modifier.height(14.dp))
                        Text(
                            text = "Connecting to ${state.parsedUrl.host}…",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Bypassing DoH and HTTPS-Only for direct FTP access",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                state.errorKind != null -> {
                    FtpErrorCard(
                        state = state,
                        onRetry = onRefresh,
                        onOpenLogin = onOpenLoginDialog,
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(20.dp)
                    )
                }

                filteredAndSorted.isEmpty() -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Folder,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                            modifier = Modifier.size(44.dp)
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = if (searchQuery.isNotBlank()) "No matching files" else "Folder is empty",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = if (searchQuery.isNotBlank()) {
                                "Try a different filter or clear the search box."
                            } else {
                                "This directory on ${state.parsedUrl.host} has no files."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                else -> {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("ftp_entry_list"),
                        contentPadding = PaddingValues(
                            start = 12.dp,
                            end = 12.dp,
                            top = 8.dp,
                            bottom = bottomPadding + 16.dp
                        ),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(
                            items = filteredAndSorted,
                            key = { "${if (it.isDirectory) "d" else "f"}:${it.fullPath}" }
                        ) { entry ->
                            FtpEntryRow(
                                entry = entry,
                                onClick = {
                                    if (entry.isDirectory) {
                                        onNavigateToPath(entry.fullPath)
                                    } else {
                                        onDownloadFile(entry)
                                    }
                                }
                            )
                        }
                    }
                }
            }
        }
    }

    if (state.showLoginDialog) {
        FtpLoginDialog(
            host = state.parsedUrl.host,
            port = state.parsedUrl.port,
            initialUsername = state.prefillUsername,
            initialUseFtps = state.parsedUrl.isFtps || state.usedTls,
            errorHint = if (state.errorKind == FtpErrorKind.LOGIN_REJECTED) state.errorMessage else null,
            onDismiss = onDismissLoginDialog,
            onSubmit = onSubmitCredentials
        )
    }
}

@Composable
private fun FtpEntryRow(
    entry: FtpEntry,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .testTag(if (entry.isDirectory) "ftp_folder_row" else "ftp_file_row")
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 11.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = if (entry.isDirectory) {
                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f)
                } else {
                    MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f)
                }
            ) {
                Box(
                    modifier = Modifier.size(38.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (entry.isDirectory) {
                            Icons.Rounded.Folder
                        } else {
                            Icons.AutoMirrored.Rounded.InsertDriveFile
                        },
                        contentDescription = if (entry.isDirectory) "Folder" else "File",
                        tint = if (entry.isDirectory) {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSecondaryContainer
                        },
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = entry.name,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                val subtitle = buildString {
                    if (entry.isDirectory) {
                        append("Folder")
                    } else {
                        append(formatFtpBytes(entry.sizeBytes))
                    }
                    if (entry.modifiedDisplay.isNotBlank()) {
                        append(" • ")
                        append(entry.modifiedDisplay)
                    }
                }
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (!entry.isDirectory) {
                Spacer(modifier = Modifier.width(8.dp))
                Icon(
                    imageVector = Icons.Rounded.Download,
                    contentDescription = "Download ${entry.name}",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@Composable
private fun FtpErrorCard(
    state: FtpTabUiState,
    onRetry: () -> Unit,
    onOpenLogin: () -> Unit,
    modifier: Modifier = Modifier
) {
    val heading = when (state.errorKind) {
        FtpErrorKind.UNREACHABLE -> "Server unreachable"
        FtpErrorKind.WRONG_PORT -> "Connection refused"
        FtpErrorKind.LOGIN_REQUIRED -> "Sign in required"
        FtpErrorKind.LOGIN_REJECTED -> "Login rejected"
        FtpErrorKind.PERMISSION_DENIED -> "Permission denied"
        FtpErrorKind.TIMEOUT -> "Connection timed out"
        FtpErrorKind.TLS_FAILED -> "FTPS encryption failed"
        FtpErrorKind.NOT_FOUND -> "Folder not found"
        else -> "Could not open FTP server"
    }

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        tonalElevation = 2.dp,
        modifier = modifier
            .fillMaxWidth()
            .testTag("ftp_error_card")
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.CloudOff,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(24.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = heading,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            Text(
                text = state.errorMessage.ifBlank { "Unable to read directory from ${state.parsedUrl.host}." },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.padding(top = 4.dp)
            ) {
                Button(
                    onClick = onRetry,
                    modifier = Modifier.testTag("ftp_retry_button")
                ) {
                    Text("Retry")
                }
                if (state.canRetryWithLogin) {
                    OutlinedButton(
                        onClick = onOpenLogin,
                        modifier = Modifier.testTag("ftp_error_signin_button")
                    ) {
                        Text("Sign in")
                    }
                }
            }
        }
    }
}

@Composable
private fun FtpLoginDialog(
    host: String,
    port: Int,
    initialUsername: String,
    initialUseFtps: Boolean,
    errorHint: String?,
    onDismiss: () -> Unit,
    onSubmit: (username: String, password: String, useFtps: Boolean) -> Unit
) {
    var username by remember(initialUsername) { mutableStateOf(initialUsername) }
    var password by remember { mutableStateOf("") }
    var useFtps by remember(initialUseFtps) { mutableStateOf(initialUseFtps) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "Sign in to $host:$port",
                style = MaterialTheme.typography.titleMedium
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (!useFtps) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.85f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("ftp_unencrypted_warning")
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.WarningAmber,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Plain FTP is unencrypted. Your username and password will be sent in clear text on this network. Credentials are kept in memory only and never saved to history or URLs.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                        }
                    }
                }
                if (!errorHint.isNullOrBlank()) {
                    Text(
                        text = errorHint,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it },
                    label = { Text("Username") },
                    placeholder = { Text("anonymous") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("ftp_username_input")
                )
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("Password") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("ftp_password_input")
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { useFtps = !useFtps }
                        .padding(vertical = 4.dp)
                ) {
                    Checkbox(
                        checked = useFtps,
                        onCheckedChange = { useFtps = it }
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Require encrypted FTPS (AUTH TLS)",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSubmit(username.trim(), password, useFtps) },
                modifier = Modifier.testTag("ftp_login_submit_button")
            ) {
                Text("Connect")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

private fun formatFtpBytes(bytes: Long): String {
    if (bytes < 0L) return "Unknown size"
    if (bytes < 1024L) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return String.format(Locale.US, "%.1f KB", kb)
    val mb = kb / 1024.0
    if (mb < 1024.0) return String.format(Locale.US, "%.1f MB", mb)
    val gb = mb / 1024.0
    return String.format(Locale.US, "%.2f GB", gb)
}
