package com.example.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import com.example.core.DownloadOrderHelper
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.UrlUtils
import com.example.data.BookmarkEntity
import com.example.data.DownloadEntity
import com.example.data.DownloadStatus
import com.example.data.HistoryEntity
import com.example.engine.DownloadLiveMetrics
import com.example.engine.DownloadManagerEngine
import com.example.ui.components.AstronomyEmptyState
import com.example.ui.components.EmptyIllustrationKind
import com.example.ui.components.LumaMotion
import com.example.ui.components.OrbitalProgressBar
import com.example.ui.components.SiteFavicon
import com.example.ui.components.StarlightPulseDot
import com.example.ui.components.pressScale
import com.example.ui.components.rememberReducedMotion
import com.example.ui.theme.LumaSpace
import kotlinx.coroutines.delay
import java.text.DateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun BookmarksScreen(
    bookmarks: List<BookmarkEntity>,
    onOpenUrl: (String) -> Unit,
    onDelete: (Long) -> Unit,
    onBack: () -> Unit
) {
    LibraryScaffold(
        title = "Bookmarks",
        onBack = onBack
    ) {
        if (bookmarks.isEmpty()) {
            AstronomyEmptyState(
                kind = EmptyIllustrationKind.BOOKMARKS,
                title = "No bookmarks yet",
                subtitle = "Save pages from the browser menu to reach them here.",
                modifier = Modifier.fillMaxSize()
            )
        } else {
            LazyColumn(
                contentPadding = PaddingValues(LumaSpace.lg),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(bookmarks, key = { it.id }) { item ->
                    val interaction = remember { MutableInteractionSource() }
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        modifier = Modifier
                            .fillMaxWidth()
                            .animateItem()
                            .pressScale(interaction, 0.985f)
                            .clickable(
                                interactionSource = interaction,
                                indication = androidx.compose.material3.ripple()
                            ) { onOpenUrl(item.url) }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 56.dp)
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            SiteFavicon(
                                url = item.url,
                                title = item.title,
                                size = 28.dp,
                                cornerRadius = 7.dp
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = item.title,
                                    style = MaterialTheme.typography.titleMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = item.url,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            IconButton(
                                onClick = { onDelete(item.id) },
                                modifier = Modifier.minimumInteractiveComponentSize()
                            ) {
                                Icon(Icons.Rounded.Delete, contentDescription = "Delete bookmark")
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HistoryScreen(
    history: List<HistoryEntity>,
    onOpenUrl: (String) -> Unit,
    onDelete: (Long) -> Unit,
    onClearAll: () -> Unit,
    onBack: () -> Unit
) {
    LibraryScaffold(
        title = "History",
        onBack = onBack,
        trailingAction = {
            if (history.isNotEmpty()) {
                TextButton(
                    onClick = onClearAll,
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Icon(Icons.Rounded.DeleteSweep, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Clear")
                }
            }
        }
    ) {
        if (history.isEmpty()) {
            AstronomyEmptyState(
                kind = EmptyIllustrationKind.HISTORY,
                title = "No browsing history",
                subtitle = "Visited pages appear here. Private tabs leave no record.",
                modifier = Modifier.fillMaxSize()
            )
        } else {
            LazyColumn(
                contentPadding = PaddingValues(LumaSpace.lg),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(history, key = { it.id }) { item ->
                    val interaction = remember { MutableInteractionSource() }
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        modifier = Modifier
                            .fillMaxWidth()
                            .animateItem()
                            .pressScale(interaction, 0.985f)
                            .clickable(
                                interactionSource = interaction,
                                indication = androidx.compose.material3.ripple()
                            ) { onOpenUrl(item.url) }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 56.dp)
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            SiteFavicon(
                                url = item.url,
                                title = item.title,
                                size = 28.dp,
                                cornerRadius = 7.dp
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = item.title,
                                    style = MaterialTheme.typography.titleMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${UrlUtils.extractHost(item.url)} · ${DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(item.visitedAt))}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            IconButton(
                                onClick = { onDelete(item.id) },
                                modifier = Modifier.minimumInteractiveComponentSize()
                            ) {
                                Icon(Icons.Rounded.Delete, contentDescription = "Delete history entry")
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun DownloadsScreen(
    downloads: List<DownloadEntity>,
    liveMetrics: Map<Long, DownloadLiveMetrics> = emptyMap(),
    focusDownloadId: Long? = null,
    onOpenDownload: (DownloadEntity) -> Unit,
    onShareDownload: (DownloadEntity) -> Unit,
    onPause: (Long) -> Unit = {},
    onResume: (Long) -> Unit = {},
    onCancel: (Long) -> Unit = {},
    onRetry: (Long) -> Unit = {},
    onOpenSourceLink: (String) -> Unit = {},
    onDelete: (Long) -> Unit,
    onClearAll: () -> Unit,
    onBack: () -> Unit
) {
    val reducedMotion = rememberReducedMotion()
    val listState = rememberLazyListState()
    var highlightedId by remember(focusDownloadId) { mutableStateOf(focusDownloadId) }
    val orderedDownloads = remember(downloads, focusDownloadId) {
        DownloadOrderHelper.prioritizeFocused(downloads, focusDownloadId) { it.id }
    }

    LaunchedEffect(focusDownloadId, orderedDownloads.size) {
        val targetId = focusDownloadId ?: return@LaunchedEffect
        val idx = orderedDownloads.indexOfFirst { it.id == targetId }
        if (idx >= 0) {
            highlightedId = targetId
            try {
                listState.animateScrollToItem(idx)
            } catch (_: Throwable) {}
            delay(4500L)
            if (highlightedId == targetId) {
                highlightedId = null
            }
        }
    }

    LibraryScaffold(
        title = "Downloads",
        onBack = onBack,
        trailingAction = {
            if (downloads.isNotEmpty()) {
                TextButton(
                    onClick = onClearAll,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("downloads_clear_all_button")
                ) {
                    Text("Clear list")
                }
            }
        }
    ) {
        if (downloads.isEmpty()) {
            AstronomyEmptyState(
                kind = EmptyIllustrationKind.DOWNLOADS,
                title = "No downloads yet",
                subtitle = "Files and saved PDFs downloaded in LumaBrowser appear here.",
                modifier = Modifier.fillMaxSize()
            )
        } else {
            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(LumaSpace.lg),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(orderedDownloads, key = { it.id }) { item ->
                    val status = runCatching { DownloadStatus.valueOf(item.status) }
                        .getOrDefault(DownloadStatus.FAILED)
                    val metrics = liveMetrics[item.id]
                    val bytesNow = metrics?.bytesDownloaded ?: item.bytesDownloaded
                    val totalNow = (metrics?.totalBytes?.takeIf { it > 0L } ?: item.totalBytes)
                    val modeNote = metrics?.connectionModeNote?.takeIf { it.isNotBlank() }
                        ?: item.connectionModeNote.trim()
                    val isHighlighted = highlightedId == item.id
                    val cardBorderColor by animateColorAsState(
                        targetValue = if (isHighlighted) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.outline
                        },
                        animationSpec = LumaMotion.spec(reducedMotion, 240),
                        label = "downloadFocusBorder"
                    )
                    val iconScale by animateFloatAsState(
                        targetValue = if (status == DownloadStatus.COMPLETED && isHighlighted) 1.12f else 1f,
                        animationSpec = LumaMotion.orbSpring(reducedMotion),
                        label = "downloadIconScale"
                    )
                    val interaction = remember { MutableInteractionSource() }
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(if (isHighlighted) 1.6.dp else 1.dp, cardBorderColor),
                        modifier = Modifier
                            .fillMaxWidth()
                            .animateItem()
                            .pressScale(interaction, 0.985f)
                            .clickable(
                                enabled = status == DownloadStatus.COMPLETED,
                                interactionSource = interaction,
                                indication = androidx.compose.material3.ripple()
                            ) {
                                onOpenDownload(item)
                            }
                            .testTag("download_item_card_${item.id}")
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = when (status) {
                                        DownloadStatus.COMPLETED -> Icons.Rounded.DownloadDone
                                        DownloadStatus.FAILED, DownloadStatus.CANCELLED -> Icons.Rounded.ErrorOutline
                                        DownloadStatus.PAUSED -> Icons.Rounded.Pause
                                        DownloadStatus.DOWNLOADING -> Icons.Rounded.Download
                                    },
                                    contentDescription = null,
                                    tint = when (status) {
                                        DownloadStatus.COMPLETED -> MaterialTheme.colorScheme.secondary
                                        DownloadStatus.FAILED -> MaterialTheme.colorScheme.error
                                        DownloadStatus.CANCELLED -> MaterialTheme.colorScheme.onSurfaceVariant
                                        DownloadStatus.PAUSED -> MaterialTheme.colorScheme.tertiary
                                        DownloadStatus.DOWNLOADING -> MaterialTheme.colorScheme.primary
                                    },
                                    modifier = Modifier.graphicsLayer {
                                        scaleX = iconScale
                                        scaleY = iconScale
                                    }
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = item.fileName,
                                            style = MaterialTheme.typography.titleMedium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false)
                                        )
                                        if (status == DownloadStatus.DOWNLOADING) {
                                            Spacer(modifier = Modifier.width(6.dp))
                                            StarlightPulseDot(
                                                color = MaterialTheme.colorScheme.primary,
                                                reducedMotion = reducedMotion,
                                                size = 10.dp
                                            )
                                        }
                                    }
                                    val sizeLabel = if (totalNow > 0L) {
                                        "${formatBytes(bytesNow)} / ${formatBytes(totalNow)}"
                                    } else {
                                        formatBytes(bytesNow)
                                    }
                                    val subtitle = when (status) {
                                        DownloadStatus.COMPLETED -> buildList {
                                            add("Completed (${formatBytes(bytesNow)})")
                                            if (modeNote.isNotBlank()) add(modeNote)
                                        }.joinToString(" | ")
                                        DownloadStatus.PAUSED -> buildList {
                                            add("Paused ($sizeLabel)")
                                            if (modeNote.isNotBlank()) add(modeNote)
                                        }.joinToString(" | ")
                                        DownloadStatus.CANCELLED -> "Cancelled"
                                        DownloadStatus.FAILED -> item.errorMessage.ifBlank { "Failed" }
                                        DownloadStatus.DOWNLOADING -> {
                                            val parts = mutableListOf(sizeLabel)
                                            val spd = metrics?.speedBytesPerSec ?: 0L
                                            if (spd > 0L) parts.add(DownloadManagerEngine.formatSpeed(spd))
                                            val eta = metrics?.etaSeconds ?: -1L
                                            if (eta > 0L) parts.add(DownloadManagerEngine.formatEta(eta))
                                            val threads = metrics?.activeThreads ?: 1
                                            if (threads > 1) {
                                                parts.add("$threads threads")
                                            } else if (modeNote.isNotBlank()) {
                                                parts.add(modeNote)
                                            }
                                            parts.joinToString(" | ")
                                        }
                                    }
                                    Text(
                                        text = subtitle,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (status == DownloadStatus.FAILED) {
                                            MaterialTheme.colorScheme.error
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                when (status) {
                                    DownloadStatus.DOWNLOADING -> {
                                        IconButton(
                                            onClick = { onPause(item.id) },
                                            modifier = Modifier
                                                .minimumInteractiveComponentSize()
                                                .testTag("download_pause_button_${item.id}")
                                        ) {
                                            Icon(Icons.Rounded.Pause, contentDescription = "Pause download")
                                        }
                                        IconButton(
                                            onClick = { onCancel(item.id) },
                                            modifier = Modifier
                                                .minimumInteractiveComponentSize()
                                                .testTag("download_cancel_button_${item.id}")
                                        ) {
                                            Icon(Icons.Rounded.Close, contentDescription = "Cancel download")
                                        }
                                    }
                                    DownloadStatus.PAUSED -> {
                                        IconButton(
                                            onClick = { onResume(item.id) },
                                            modifier = Modifier
                                                .minimumInteractiveComponentSize()
                                                .testTag("download_resume_button_${item.id}")
                                        ) {
                                            Icon(Icons.Rounded.PlayArrow, contentDescription = "Resume download")
                                        }
                                        IconButton(
                                            onClick = { onDelete(item.id) },
                                            modifier = Modifier
                                                .minimumInteractiveComponentSize()
                                                .testTag("download_delete_button_${item.id}")
                                        ) {
                                            Icon(Icons.Rounded.Delete, contentDescription = "Remove download")
                                        }
                                    }
                                    DownloadStatus.FAILED, DownloadStatus.CANCELLED -> {
                                        IconButton(
                                            onClick = { onRetry(item.id) },
                                            modifier = Modifier
                                                .minimumInteractiveComponentSize()
                                                .testTag("download_retry_button_${item.id}")
                                        ) {
                                            Icon(Icons.Rounded.Refresh, contentDescription = "Retry download")
                                        }
                                        if (item.url.startsWith("http://", ignoreCase = true) ||
                                            item.url.startsWith("https://", ignoreCase = true)
                                        ) {
                                            IconButton(
                                                onClick = { onOpenSourceLink(item.url) },
                                                modifier = Modifier
                                                    .minimumInteractiveComponentSize()
                                                    .testTag("download_open_link_button_${item.id}")
                                            ) {
                                                Icon(Icons.Rounded.OpenInNew, contentDescription = "Open download link")
                                            }
                                        }
                                        IconButton(
                                            onClick = { onDelete(item.id) },
                                            modifier = Modifier
                                                .minimumInteractiveComponentSize()
                                                .testTag("download_delete_button_${item.id}")
                                        ) {
                                            Icon(Icons.Rounded.Delete, contentDescription = "Remove download")
                                        }
                                    }
                                    DownloadStatus.COMPLETED -> {
                                        IconButton(
                                            onClick = { onShareDownload(item) },
                                            modifier = Modifier
                                                .minimumInteractiveComponentSize()
                                                .testTag("download_share_button_${item.id}")
                                        ) {
                                            Icon(Icons.Rounded.Share, contentDescription = "Share downloaded file")
                                        }
                                        IconButton(
                                            onClick = { onDelete(item.id) },
                                            modifier = Modifier
                                                .minimumInteractiveComponentSize()
                                                .testTag("download_delete_button_${item.id}")
                                        ) {
                                            Icon(Icons.Rounded.Delete, contentDescription = "Remove download")
                                        }
                                    }
                                }
                            }
                            if (status == DownloadStatus.DOWNLOADING || status == DownloadStatus.PAUSED) {
                                Spacer(modifier = Modifier.height(8.dp))
                                if (totalNow > 0L) {
                                    val fraction = (bytesNow.toFloat() / totalNow.toFloat()).coerceIn(0f, 1f)
                                    val smoothFraction by animateFloatAsState(
                                        targetValue = fraction,
                                        animationSpec = LumaMotion.spec(reducedMotion, 180),
                                        label = "downloadProgressBar"
                                    )
                                    OrbitalProgressBar(
                                        progress = smoothFraction,
                                        reducedMotion = reducedMotion || status == DownloadStatus.PAUSED,
                                        height = 4.dp
                                    )
                                } else if (status == DownloadStatus.DOWNLOADING) {
                                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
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
fun LibraryScaffold(
    title: String,
    onBack: () -> Unit,
    trailingAction: (@Composable () -> Unit)? = null,
    content: @Composable () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.background,
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = LumaSpace.sm, vertical = LumaSpace.sm),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                }
                Text(
                    text = title,
                    style = MaterialTheme.typography.headlineSmall,
                    modifier = Modifier.weight(1f)
                )
                trailingAction?.invoke()
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.55f))
            content()
        }
    }
}

private fun formatBytes(bytes: Long): String {
    if (bytes <= 0L) return "0 B"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return String.format(Locale.US, "%.1f KB", kb)
    val mb = kb / 1024.0
    return String.format(Locale.US, "%.1f MB", mb)
}
