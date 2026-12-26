package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SaveAlt
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.OfflineMediaPolicy
import com.example.core.OfflineSaveStatus
import com.example.core.OfflineSaveTaskState
import com.example.core.OfflineTrackItem

/**
 * In-app Offline Music Library screen supporting real saved tracks, storage size display,
 * active save progress/cancel, honest error/retry states, playback, and removal.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OfflineLibraryScreen(
    tracks: List<OfflineTrackItem>,
    saveState: OfflineSaveTaskState,
    totalStorageBytes: Long,
    playingTrackId: String?,
    isPlaying: Boolean,
    onPlayTrack: (OfflineTrackItem) -> Unit,
    onTogglePause: () -> Unit,
    onDeleteTrack: (String) -> Unit,
    onCancelSave: () -> Unit,
    onRetrySave: () -> Unit,
    onDismissSaveStatus: () -> Unit,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "Offline Library",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "${tracks.size} saved | ${OfflineMediaPolicy.formatStorageSize(totalStorageBytes)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.testTag("offline_library_storage_summary")
                        )
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("offline_library_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back"
                        )
                    }
                }
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (saveState.status != OfflineSaveStatus.IDLE) {
                item(key = "save_status_banner") {
                    SaveStatusCard(
                        state = saveState,
                        onCancel = onCancelSave,
                        onRetry = onRetrySave,
                        onDismiss = onDismissSaveStatus
                    )
                }
            }

            if (tracks.isEmpty()) {
                item(key = "empty_state") {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 24.dp)
                            .testTag("offline_library_empty_state")
                    ) {
                        Column(
                            modifier = Modifier.padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.SaveAlt,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(40.dp)
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            Text(
                                text = "No offline tracks saved yet",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "Use Save for offline on supported direct audio streams to listen here without internet. DRM-protected streams are never faked or bypassed.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            } else {
                items(items = tracks, key = { it.id }) { item ->
                    val isCurrent = playingTrackId == item.id
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = if (isCurrent) {
                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerLow
                            }
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("offline_track_card_${item.id}")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.MusicNote,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(28.dp)
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = item.title,
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = listOfNotNull(
                                        item.artist.ifBlank { null },
                                        OfflineMediaPolicy.formatStorageSize(item.fileSizeBytes)
                                    ).joinToString(" | "),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            IconButton(
                                onClick = {
                                    if (isCurrent) onTogglePause() else onPlayTrack(item)
                                },
                                modifier = Modifier.testTag("offline_track_play_${item.id}")
                            ) {
                                Icon(
                                    imageVector = if (isCurrent && isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                    contentDescription = if (isCurrent && isPlaying) "Pause" else "Play"
                                )
                            }
                            IconButton(
                                onClick = { onDeleteTrack(item.id) },
                                modifier = Modifier.testTag("offline_track_delete_${item.id}")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteOutline,
                                    contentDescription = "Remove saved track"
                                )
                            }
                        }
                    }
                }
            }

            item(key = "bottom_spacer") {
                Spacer(modifier = Modifier.height(96.dp))
            }
        }
    }
}

@Composable
private fun SaveStatusCard(
    state: OfflineSaveTaskState,
    onCancel: () -> Unit,
    onRetry: () -> Unit,
    onDismiss: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = if (state.status == OfflineSaveStatus.FAILED) {
            MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        },
        modifier = Modifier
            .fillMaxWidth()
            .testTag("offline_save_status_card")
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = when (state.status) {
                            OfflineSaveStatus.CHECKING -> "Checking stream..."
                            OfflineSaveStatus.SAVING -> "Saving ${state.title} (${state.progressPercent}%)"
                            OfflineSaveStatus.SAVED -> "Saved ${state.title}"
                            OfflineSaveStatus.FAILED -> "Could not save ${state.title}"
                            OfflineSaveStatus.CANCELLED -> "Save cancelled"
                            OfflineSaveStatus.IDLE -> ""
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (state.errorMessage.isNotBlank()) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = state.errorMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                    } else if (state.status == OfflineSaveStatus.SAVING && state.bytesDownloaded > 0L) {
                        val sizeText = if (state.totalBytes > 0L) {
                            "${OfflineMediaPolicy.formatStorageSize(state.bytesDownloaded)} / ${OfflineMediaPolicy.formatStorageSize(state.totalBytes)}"
                        } else {
                            OfflineMediaPolicy.formatStorageSize(state.bytesDownloaded)
                        }
                        Text(
                            text = sizeText,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                when (state.status) {
                    OfflineSaveStatus.CHECKING, OfflineSaveStatus.SAVING -> {
                        TextButton(
                            onClick = onCancel,
                            modifier = Modifier.testTag("offline_save_cancel_button")
                        ) {
                            Text("Cancel")
                        }
                    }
                    OfflineSaveStatus.FAILED -> {
                        IconButton(
                            onClick = onRetry,
                            modifier = Modifier.testTag("offline_save_retry_button")
                        ) {
                            Icon(imageVector = Icons.Rounded.Refresh, contentDescription = "Retry")
                        }
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier.testTag("offline_save_dismiss_button")
                        ) {
                            Icon(imageVector = Icons.Rounded.Close, contentDescription = "Dismiss")
                        }
                    }
                    else -> {
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier.testTag("offline_save_dismiss_button")
                        ) {
                            Icon(imageVector = Icons.Rounded.Close, contentDescription = "Dismiss")
                        }
                    }
                }
            }
            if (state.status == OfflineSaveStatus.SAVING || state.status == OfflineSaveStatus.CHECKING) {
                Spacer(modifier = Modifier.height(8.dp))
                if (state.totalBytes > 0L && state.status == OfflineSaveStatus.SAVING) {
                    LinearProgressIndicator(
                        progress = { (state.progressPercent / 100f).coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth()
                    )
                } else {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
            }
        }
    }
}
