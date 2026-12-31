package com.example.watchmovie.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.DownloadForOffline
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest
import com.example.watchmovie.data.MovieOfflineVideoEntity
import com.example.watchmovie.data.MovieProgressEntity
import com.example.watchmovie.data.WatchOfflineLiveProgress
import com.example.watchmovie.data.WatchOfflinePolicy
import com.example.watchmovie.data.WatchOfflineStatus
import com.example.watchmovie.data.WatchOfflineStorageSummary
import com.example.watchmovie.model.WatchLanguageUtils
import com.example.watchmovie.model.WatchMediaItem
import com.example.watchmovie.model.WatchMediaType
import java.io.File

enum class WatchMyListSubTab {
    SAVED,
    OFFLINE
}

private enum class WatchOfflineFilter(val label: String) {
    ALL("All"),
    MOVIES("Movies"),
    SERIES("Series"),
    ACTIVE("Downloading")
}

private sealed interface OfflineDeleteTarget {
    data class Single(val entity: MovieOfflineVideoEntity) : OfflineDeleteTarget
    data class Series(val itemId: String, val title: String, val count: Int) : OfflineDeleteTarget
    data object All : OfflineDeleteTarget
}

@Composable
fun WatchMovieOfflineTab(
    offlineVideos: List<MovieOfflineVideoEntity>,
    liveProgressMap: Map<String, WatchOfflineLiveProgress>,
    storageSummary: WatchOfflineStorageSummary,
    progressMap: Map<String, MovieProgressEntity>,
    onPlayOffline: (MovieOfflineVideoEntity) -> Unit,
    onOpenDetail: (WatchMediaItem) -> Unit,
    onPause: (String) -> Unit,
    onResume: (String) -> Unit,
    onRetry: (String) -> Unit,
    onDelete: (String) -> Unit,
    onDeleteSeries: (String) -> Unit,
    onPauseAll: () -> Unit,
    onResumeAll: () -> Unit,
    onClearAll: () -> Unit,
    onBrowseHome: () -> Unit,
    onOpenSearch: () -> Unit
) {
    var selectedFilter by remember { mutableStateOf(WatchOfflineFilter.ALL) }
    var deleteTarget by remember { mutableStateOf<OfflineDeleteTarget?>(null) }
    val expandedSeries = remember { mutableStateMapOf<String, Boolean>() }

    val queueItems = remember(offlineVideos) {
        offlineVideos.filter { it.status != WatchOfflineStatus.COMPLETED }
            .sortedWith(
                compareBy<MovieOfflineVideoEntity> { statusSortRank(it.status) }
                    .thenByDescending { it.updatedAt }
            )
    }
    val completedMovies = remember(offlineVideos) {
        offlineVideos.filter {
            it.status == WatchOfflineStatus.COMPLETED &&
                it.mediaType != WatchMediaType.SERIES.id &&
                it.episodeNumber <= 0
        }.sortedByDescending { it.updatedAt }
    }
    val seriesGroups = remember(offlineVideos) {
        offlineVideos.filter {
            it.mediaType == WatchMediaType.SERIES.id || it.episodeNumber > 0
        }.groupBy { it.itemId }
            .entries
            .sortedByDescending { (_, eps) -> eps.maxOfOrNull { it.updatedAt } ?: 0L }
    }
    val completedSeriesGroups = remember(seriesGroups) {
        seriesGroups.mapNotNull { (itemId, eps) ->
            val done = eps.filter { it.status == WatchOfflineStatus.COMPLETED }
                .sortedWith(compareBy({ it.seasonNumber }, { it.episodeNumber }))
            if (done.isEmpty()) null else itemId to done
        }
    }

    if (offlineVideos.isEmpty()) {
        OfflineEmptyState(
            onBrowseHome = onBrowseHome,
            onOpenSearch = onOpenSearch
        )
        return
    }

    LazyColumn(
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 112.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxSize()
            .testTag("watch_offline_tab_list")
    ) {
        item(key = "storage_header") {
            OfflineStorageHeaderCard(
                summary = storageSummary,
                onPauseAll = onPauseAll,
                onResumeAll = onResumeAll,
                onRequestClearAll = { deleteTarget = OfflineDeleteTarget.All }
            )
        }

        item(key = "filter_chips") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                WatchOfflineFilter.entries.forEach { filter ->
                    val count = when (filter) {
                        WatchOfflineFilter.ALL -> offlineVideos.size
                        WatchOfflineFilter.MOVIES -> completedMovies.size
                        WatchOfflineFilter.SERIES -> completedSeriesGroups.size
                        WatchOfflineFilter.ACTIVE -> queueItems.size
                    }
                    val label = if (count > 0 && filter != WatchOfflineFilter.ALL) "${filter.label} ($count)" else filter.label
                    FilterChip(
                        selected = selectedFilter == filter,
                        onClick = { selectedFilter = filter },
                        label = { Text(label, maxLines = 1) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = WatchColors.AccentRed,
                            selectedLabelColor = Color.White,
                            containerColor = WatchColors.SurfaceCard,
                            labelColor = WatchColors.TextSecondary
                        ),
                        border = FilterChipDefaults.filterChipBorder(
                            enabled = true,
                            selected = selectedFilter == filter,
                            borderColor = WatchColors.Outline,
                            selectedBorderColor = WatchColors.AccentRed
                        ),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("watch_offline_filter_${filter.name.lowercase()}")
                    )
                }
            }
        }

        val showQueue = (selectedFilter == WatchOfflineFilter.ALL || selectedFilter == WatchOfflineFilter.ACTIVE) &&
            queueItems.isNotEmpty()
        if (showQueue) {
            item(key = "queue_header") {
                OfflineSectionHeading(
                    title = "Downloads Queue",
                    countLabel = "${queueItems.size}",
                    accentColor = WatchColors.AccentRedGlow
                )
            }
            items(queueItems, key = { "q_${it.offlineKey}" }) { entry ->
                OfflineQueueCard(
                    entity = entry,
                    live = liveProgressMap[entry.offlineKey],
                    onPause = { onPause(entry.offlineKey) },
                    onResume = { onResume(entry.offlineKey) },
                    onRetry = { onRetry(entry.offlineKey) },
                    onCancel = { deleteTarget = OfflineDeleteTarget.Single(entry) }
                )
            }
        }

        val showMovies = (selectedFilter == WatchOfflineFilter.ALL || selectedFilter == WatchOfflineFilter.MOVIES) &&
            completedMovies.isNotEmpty()
        if (showMovies) {
            item(key = "movies_header") {
                OfflineSectionHeading(
                    title = "Offline Movies",
                    countLabel = "${completedMovies.size}",
                    accentColor = WatchColors.SuccessGreen
                )
            }
            items(completedMovies, key = { "m_${it.offlineKey}" }) { movie ->
                val watchProg = progressMap[movie.offlineKey]
                OfflineCompletedMovieCard(
                    entity = movie,
                    progress = watchProg,
                    onPlay = { onPlayOffline(movie) },
                    onOpenDetail = { onOpenDetail(WatchOfflinePolicy.buildMediaItemFromOffline(movie)) },
                    onDelete = { deleteTarget = OfflineDeleteTarget.Single(movie) }
                )
            }
        }

        val showSeries = (selectedFilter == WatchOfflineFilter.ALL || selectedFilter == WatchOfflineFilter.SERIES) &&
            completedSeriesGroups.isNotEmpty()
        if (showSeries) {
            item(key = "series_header") {
                OfflineSectionHeading(
                    title = "Offline Series",
                    countLabel = "${completedSeriesGroups.size}",
                    accentColor = WatchColors.SuccessGreen
                )
            }
            items(completedSeriesGroups, key = { (itemId, _) -> "s_$itemId" }) { (itemId, episodes) ->
                val isExpanded = expandedSeries[itemId] == true
                val allItemRows = seriesGroups.firstOrNull { it.key == itemId }?.value ?: episodes
                OfflineSeriesStackCard(
                    episodes = episodes,
                    allRowsForSeries = allItemRows,
                    progressMap = progressMap,
                    expanded = isExpanded,
                    onToggleExpand = { expandedSeries[itemId] = !isExpanded },
                    onPlayEpisode = onPlayOffline,
                    onDeleteEpisode = { deleteTarget = OfflineDeleteTarget.Single(it) },
                    onDeleteSeries = {
                        val title = episodes.firstOrNull()?.title ?: "Series"
                        deleteTarget = OfflineDeleteTarget.Series(itemId, title, allItemRows.size)
                    }
                )
            }
        }

        if (!showQueue && !showMovies && !showSeries) {
            item(key = "filter_empty") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 36.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = when (selectedFilter) {
                            WatchOfflineFilter.ACTIVE -> "No active or paused downloads right now."
                            WatchOfflineFilter.MOVIES -> "No saved offline movies yet."
                            WatchOfflineFilter.SERIES -> "No saved offline series yet."
                            WatchOfflineFilter.ALL -> "No offline videos yet."
                        },
                        color = WatchColors.TextSecondary,
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }
        }
    }

    deleteTarget?.let { target ->
        val (title, body, confirmLabel) = when (target) {
            is OfflineDeleteTarget.Single -> Triple(
                if (target.entity.status == WatchOfflineStatus.COMPLETED) "Remove Offline Video?" else "Cancel Download?",
                if (target.entity.episodeNumber > 0) {
                    "Delete ${target.entity.title} S${target.entity.seasonNumber}:E${target.entity.episodeNumber} from offline storage?"
                } else {
                    "Delete ${target.entity.title} from offline storage?"
                },
                if (target.entity.status == WatchOfflineStatus.COMPLETED) "Delete" else "Cancel"
            )
            is OfflineDeleteTarget.Series -> Triple(
                "Remove Entire Series?",
                "Delete all ${target.count} saved episodes of ${target.title} from this device?",
                "Delete All"
            )
            OfflineDeleteTarget.All -> Triple(
                "Clear All Offline Videos?",
                "Remove all saved movies, episodes, and pending downloads from this device to free ${WatchOfflinePolicy.formatBytes(storageSummary.usedBytes)}?",
                "Clear All"
            )
        }
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            containerColor = WatchColors.SurfaceElevated,
            titleContentColor = Color.White,
            textContentColor = WatchColors.TextSecondary,
            title = { Text(title, fontWeight = FontWeight.Bold) },
            text = { Text(body) },
            confirmButton = {
                TextButton(
                    onClick = {
                        when (target) {
                            is OfflineDeleteTarget.Single -> onDelete(target.entity.offlineKey)
                            is OfflineDeleteTarget.Series -> onDeleteSeries(target.itemId)
                            OfflineDeleteTarget.All -> onClearAll()
                        }
                        deleteTarget = null
                    },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text(confirmLabel, color = WatchColors.AccentRedGlow, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { deleteTarget = null },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Keep", color = Color.White)
                }
            }
        )
    }
}

@Composable
private fun OfflineStorageHeaderCard(
    summary: WatchOfflineStorageSummary,
    onPauseAll: () -> Unit,
    onResumeAll: () -> Unit,
    onRequestClearAll: () -> Unit
) {
    val totalSpace = (summary.usedBytes + summary.availableBytes).coerceAtLeast(1L)
    val usedFraction by animateFloatAsState(
        targetValue = (summary.usedBytes.toFloat() / totalSpace.toFloat()).coerceIn(0f, 1f),
        label = "offlineStorageFraction"
    )
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = WatchColors.SurfaceCard,
        border = BorderStroke(1.dp, WatchColors.Outline),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("watch_offline_storage_card")
    ) {
        Box(
            modifier = Modifier.background(
                Brush.horizontalGradient(
                    listOf(WatchColors.AccentRedSoft.copy(alpha = 0.25f), Color.Transparent)
                )
            )
        ) {
            Box(
                modifier = Modifier
                    .width(4.dp)
                    .height(84.dp)
                    .align(Alignment.CenterStart)
                    .background(WatchColors.AccentRed, RoundedCornerShape(topEnd = 4.dp, bottomEnd = 4.dp))
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 14.dp, top = 14.dp, bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(WatchColors.AccentRedSoft),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Rounded.Storage,
                                contentDescription = null,
                                tint = WatchColors.AccentRedGlow,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Column {
                            Text(
                                text = "Offline Downloads",
                                color = Color.White,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "${summary.completedMovies} movies \u00B7 ${summary.completedEpisodes} episodes \u00B7 App-only",
                                color = WatchColors.TextSecondary,
                                fontSize = 11.sp
                            )
                        }
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            text = WatchOfflinePolicy.formatBytes(summary.usedBytes),
                            color = Color.White,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "${WatchOfflinePolicy.formatBytes(summary.availableBytes)} free",
                            color = WatchColors.TextSecondary,
                            fontSize = 10.sp
                        )
                    }
                }

                LinearProgressIndicator(
                    progress = { usedFraction.coerceAtLeast(if (summary.usedBytes > 0L) 0.03f else 0f) },
                    color = WatchColors.AccentRed,
                    trackColor = Color.White.copy(alpha = 0.14f),
                    strokeCap = StrokeCap.Round,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(50))
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (summary.activeCount > 0) {
                        OutlinedButton(
                            onClick = onPauseAll,
                            border = BorderStroke(1.dp, WatchColors.Outline),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("watch_offline_pause_all")
                        ) {
                            Icon(Icons.Rounded.Pause, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Pause All", fontSize = 12.sp)
                        }
                    }
                    if (summary.pausedCount > 0 || summary.failedCount > 0) {
                        Button(
                            onClick = onResumeAll,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = WatchColors.AccentRed,
                                contentColor = Color.White
                            ),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("watch_offline_resume_all")
                        ) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Resume All", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                    Spacer(modifier = Modifier.weight(1f))
                    TextButton(
                        onClick = onRequestClearAll,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("watch_offline_clear_all")
                    ) {
                        Text("Clear All", color = WatchColors.TextSecondary, fontSize = 12.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun OfflineSectionHeading(
    title: String,
    countLabel: String,
    accentColor: Color
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = title,
            color = Color.White,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold
        )
        BadgePill(
            text = countLabel,
            containerColor = accentColor.copy(alpha = 0.18f),
            contentColor = accentColor
        )
    }
}

@Composable
private fun OfflineQueueCard(
    entity: MovieOfflineVideoEntity,
    live: WatchOfflineLiveProgress?,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onRetry: () -> Unit,
    onCancel: () -> Unit
) {
    val rawProgress = WatchOfflinePolicy.progressFraction(entity)
    val animatedProgress by animateFloatAsState(targetValue = rawProgress, label = "offlineDownloadProg")
    val pct = WatchOfflinePolicy.progressPercent(entity)
    val isDownloading = entity.status == WatchOfflineStatus.DOWNLOADING
    val isQueued = entity.status == WatchOfflineStatus.QUEUED
    val isWaitingForNetwork = entity.status == WatchOfflineStatus.WAITING_FOR_NETWORK
    val isPaused = entity.status == WatchOfflineStatus.PAUSED
    val isFailed = entity.status == WatchOfflineStatus.FAILED

    val statusColor = when (entity.status) {
        WatchOfflineStatus.DOWNLOADING -> WatchColors.AccentRedGlow
        WatchOfflineStatus.WAITING_FOR_NETWORK -> WatchColors.Gold
        WatchOfflineStatus.QUEUED -> WatchColors.Gold
        WatchOfflineStatus.PAUSED -> WatchColors.TextSecondary
        WatchOfflineStatus.FAILED -> WatchColors.AccentRedGlow
        else -> WatchColors.SuccessGreen
    }
    val statusText = when (entity.status) {
        WatchOfflineStatus.DOWNLOADING -> "Downloading"
        WatchOfflineStatus.WAITING_FOR_NETWORK -> "Waiting"
        WatchOfflineStatus.QUEUED -> "Queued"
        WatchOfflineStatus.PAUSED -> "Paused"
        WatchOfflineStatus.FAILED -> "Failed"
        else -> "Saved"
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = WatchColors.SurfaceCard,
        border = BorderStroke(
            1.dp,
            when {
                isFailed -> WatchColors.AccentRed.copy(alpha = 0.45f)
                isWaitingForNetwork -> WatchColors.Gold.copy(alpha = 0.35f)
                else -> WatchColors.Outline
            }
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("watch_offline_queue_${entity.offlineKey}")
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OfflineThumbnailBox(
                    entity = entity,
                    modifier = Modifier
                        .width(116.dp)
                        .aspectRatio(16f / 9f)
                ) {
                    BadgePill(
                        text = statusText,
                        containerColor = Color.Black.copy(alpha = 0.78f),
                        contentColor = statusColor,
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(6.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = if (entity.episodeNumber > 0) {
                            "${entity.title} \u00B7 S${entity.seasonNumber}:E${entity.episodeNumber}"
                        } else {
                            entity.title
                        },
                        color = Color.White,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (entity.episodeTitle.isNotBlank()) {
                        Text(
                            text = entity.episodeTitle,
                            color = WatchColors.TextSecondary,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    val meta = buildString {
                        if (entity.totalSegments > 0) {
                            append("${entity.downloadedSegments}/${entity.totalSegments} parts")
                        } else {
                            append(WatchOfflinePolicy.formatBytes(entity.downloadedBytes))
                            if (entity.totalBytes > 0L) append(" / ${WatchOfflinePolicy.formatBytes(entity.totalBytes)}")
                        }
                        if (pct > 0) append(" \u00B7 $pct%")
                        if (isDownloading && live != null) {
                            val sp = WatchOfflinePolicy.formatSpeed(live.speedBytesPerSec)
                            val eta = WatchOfflinePolicy.formatEta(live.etaSeconds)
                            if (sp.isNotBlank()) append(" \u00B7 $sp")
                            if (eta.isNotBlank()) append(" \u00B7 $eta")
                        }
                    }
                    Text(meta, color = WatchColors.TextSecondary, fontSize = 11.sp, maxLines = 2)
                }
            }

            if (isDownloading && rawProgress <= 0f) {
                LinearProgressIndicator(
                    color = WatchColors.AccentRed,
                    trackColor = Color.White.copy(alpha = 0.14f),
                    strokeCap = StrokeCap.Round,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(RoundedCornerShape(50))
                )
            } else {
                LinearProgressIndicator(
                    progress = { animatedProgress },
                    color = when {
                        isFailed -> WatchColors.AccentRed
                        isWaitingForNetwork -> WatchColors.Gold
                        isPaused -> WatchColors.TextSecondary
                        else -> WatchColors.AccentRed
                    },
                    trackColor = Color.White.copy(alpha = 0.14f),
                    strokeCap = StrokeCap.Round,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(RoundedCornerShape(50))
                )
            }

            if (isWaitingForNetwork) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        Icons.Rounded.WifiOff,
                        contentDescription = null,
                        tint = WatchColors.Gold,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "Waiting for network. Will resume automatically when reconnected.",
                        color = WatchColors.Gold,
                        fontSize = 11.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (isFailed && entity.errorMessage.isNotBlank()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        Icons.Rounded.ErrorOutline,
                        contentDescription = null,
                        tint = WatchColors.AccentRedGlow,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = entity.errorMessage,
                        color = WatchColors.AccentRedGlow,
                        fontSize = 11.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                when {
                    isDownloading || isQueued || isWaitingForNetwork -> OutlinedButton(
                        onClick = onPause,
                        border = BorderStroke(1.dp, WatchColors.Outline),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("watch_offline_pause_${entity.offlineKey}")
                    ) {
                        Icon(Icons.Rounded.Pause, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Pause")
                    }
                    isPaused -> Button(
                        onClick = onResume,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = WatchColors.AccentRed,
                            contentColor = Color.White
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("watch_offline_resume_${entity.offlineKey}")
                    ) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Resume", fontWeight = FontWeight.Bold)
                    }
                    isFailed -> Button(
                        onClick = onRetry,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = WatchColors.AccentRed,
                            contentColor = Color.White
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("watch_offline_retry_${entity.offlineKey}")
                    ) {
                        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Retry", fontWeight = FontWeight.Bold)
                    }
                }
                IconButton(
                    onClick = onCancel,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("watch_offline_cancel_${entity.offlineKey}")
                ) {
                    Icon(Icons.Rounded.Close, contentDescription = "Cancel download", tint = WatchColors.TextSecondary)
                }
            }
        }
    }
}

@Composable
private fun OfflineCompletedMovieCard(
    entity: MovieOfflineVideoEntity,
    progress: MovieProgressEntity?,
    onPlay: () -> Unit,
    onOpenDetail: () -> Unit,
    onDelete: () -> Unit
) {
    val watchFrac = progress?.let { WatchLanguageUtils.progressFraction(it.positionMs, it.durationMs) } ?: 0f
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = WatchColors.SurfaceCard,
        border = BorderStroke(0.8.dp, WatchColors.Outline),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onPlay)
            .testTag("watch_offline_movie_${entity.offlineKey}")
    ) {
        Row(
            modifier = Modifier.padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            OfflineThumbnailBox(
                entity = entity,
                modifier = Modifier
                    .width(126.dp)
                    .aspectRatio(16f / 9f)
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .align(Alignment.Center)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.65f))
                        .border(1.dp, Color.White.copy(alpha = 0.85f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = "Play offline", tint = Color.White, modifier = Modifier.size(20.dp))
                }
                if (watchFrac > 0f) {
                    LinearProgressIndicator(
                        progress = { watchFrac },
                        color = WatchColors.AccentRed,
                        trackColor = Color.White.copy(alpha = 0.25f),
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .height(3.dp)
                    )
                }
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = entity.title,
                    color = Color.White,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.DownloadDone, contentDescription = null, tint = WatchColors.SuccessGreen, modifier = Modifier.size(14.dp))
                    Text(
                        text = buildString {
                            append(WatchOfflinePolicy.formatBytes(entity.fileSizeBytes))
                            if (entity.quality.isNotBlank()) append(" \u00B7 ${entity.quality}")
                        },
                        color = WatchColors.SuccessGreen,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
                val sub = when {
                    progress?.completed == true -> "Watched"
                    progress != null && progress.positionMs > 10_000L -> "Resume at ${WatchLanguageUtils.formatDuration(progress.positionMs)}"
                    else -> listOf(entity.year, entity.language).filter { it.isNotBlank() }.joinToString(" \u00B7 ")
                }
                if (sub.isNotBlank()) {
                    Text(
                        text = sub,
                        color = WatchColors.TextSecondary,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.clickable(onClick = onOpenDetail)
                    )
                }
            }
            IconButton(
                onClick = onDelete,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("watch_offline_delete_${entity.offlineKey}")
            ) {
                Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete offline movie", tint = WatchColors.TextSecondary)
            }
        }
    }
}

@Composable
private fun OfflineSeriesStackCard(
    episodes: List<MovieOfflineVideoEntity>,
    allRowsForSeries: List<MovieOfflineVideoEntity>,
    progressMap: Map<String, MovieProgressEntity>,
    expanded: Boolean,
    onToggleExpand: () -> Unit,
    onPlayEpisode: (MovieOfflineVideoEntity) -> Unit,
    onDeleteEpisode: (MovieOfflineVideoEntity) -> Unit,
    onDeleteSeries: () -> Unit
) {
    val lead = episodes.first()
    val totalBytes = allRowsForSeries.sumOf { if (it.fileSizeBytes > 0L) it.fileSizeBytes else it.downloadedBytes }
    val pendingCount = allRowsForSeries.count { it.status != WatchOfflineStatus.COMPLETED }

    Box(modifier = Modifier.fillMaxWidth()) {
        // Netflix-style subtle stacked card backing to convey grouped episodes.
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp)
                .offset(y = (-4).dp)
                .height(22.dp)
                .clip(RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp))
                .background(WatchColors.SurfaceElevated)
                .border(0.8.dp, WatchColors.Outline, RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp))
        )
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = WatchColors.SurfaceCard,
            border = BorderStroke(0.8.dp, WatchColors.Outline),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("watch_offline_series_${lead.itemId}")
        ) {
            Column {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onToggleExpand)
                        .padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OfflineThumbnailBox(
                        entity = lead,
                        modifier = Modifier
                            .width(116.dp)
                            .aspectRatio(16f / 9f)
                    ) {
                        BadgePill(
                            text = "${episodes.size} EP",
                            containerColor = Color.Black.copy(alpha = 0.78f),
                            contentColor = Color.White,
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(6.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = lead.title,
                            color = Color.White,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        val info = buildString {
                            append("${episodes.size} saved")
                            if (pendingCount > 0) append(" \u00B7 $pendingCount queued")
                            append(" \u00B7 ${WatchOfflinePolicy.formatBytes(totalBytes)}")
                        }
                        Text(info, color = WatchColors.TextSecondary, fontSize = 11.sp)
                    }
                    IconButton(
                        onClick = onDeleteSeries,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("watch_offline_delete_series_${lead.itemId}")
                    ) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete series", tint = WatchColors.TextSecondary)
                    }
                    Icon(
                        imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                        contentDescription = if (expanded) "Collapse episodes" else "Expand episodes",
                        tint = Color.White,
                        modifier = Modifier.size(24.dp)
                    )
                }

                AnimatedVisibility(
                    visible = expanded,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(WatchColors.Background.copy(alpha = 0.55f))
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        episodes.forEach { ep ->
                            val epProg = progressMap[ep.offlineKey]
                            val epFrac = epProg?.let { WatchLanguageUtils.progressFraction(it.positionMs, it.durationMs) } ?: 0f
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = WatchColors.SurfaceElevated,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { onPlayEpisode(ep) }
                                    .testTag("watch_offline_episode_${ep.offlineKey}")
                            ) {
                                Row(
                                    modifier = Modifier.padding(8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    OfflineThumbnailBox(
                                        entity = ep,
                                        modifier = Modifier
                                            .width(92.dp)
                                            .aspectRatio(16f / 9f)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(26.dp)
                                                .align(Alignment.Center)
                                                .clip(CircleShape)
                                                .background(Color.Black.copy(alpha = 0.65f)),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(Icons.Rounded.PlayArrow, contentDescription = "Play episode", tint = Color.White, modifier = Modifier.size(16.dp))
                                        }
                                        if (epFrac > 0f) {
                                            LinearProgressIndicator(
                                                progress = { epFrac },
                                                color = WatchColors.AccentRed,
                                                trackColor = Color.White.copy(alpha = 0.25f),
                                                modifier = Modifier
                                                    .align(Alignment.BottomCenter)
                                                    .fillMaxWidth()
                                                    .height(2.5.dp)
                                            )
                                        }
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "S${ep.seasonNumber}:E${ep.episodeNumber} \u00B7 ${ep.episodeTitle.ifBlank { "Episode ${ep.episodeNumber}" }}",
                                            color = Color.White,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Spacer(modifier = Modifier.height(2.dp))
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                            Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = WatchColors.SuccessGreen, modifier = Modifier.size(12.dp))
                                            Text(
                                                text = WatchOfflinePolicy.formatBytes(ep.fileSizeBytes),
                                                color = WatchColors.SuccessGreen,
                                                fontSize = 10.sp
                                            )
                                        }
                                    }
                                    IconButton(
                                        onClick = { onDeleteEpisode(ep) },
                                        modifier = Modifier.size(48.dp)
                                    ) {
                                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete episode", tint = WatchColors.TextSecondary, modifier = Modifier.size(20.dp))
                                    }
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
private fun OfflineThumbnailBox(
    entity: MovieOfflineVideoEntity,
    modifier: Modifier = Modifier,
    overlay: @Composable androidx.compose.foundation.layout.BoxScope.() -> Unit = {}
) {
    val context = LocalContext.current
    val localThumb = remember(entity.localThumbPath) {
        entity.localThumbPath.takeIf { it.isNotBlank() }?.let { File(it) }?.takeIf { it.exists() && it.length() > 0L }
    }
    val modelData: Any? = localThumb ?: entity.thumbnailUrl.ifBlank { entity.posterUrl }.takeIf { it.isNotBlank() }
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(WatchColors.SurfaceElevated)
    ) {
        if (modelData != null) {
            SubcomposeAsyncImage(
                model = ImageRequest.Builder(context).data(modelData).crossfade(true).build(),
                contentDescription = entity.title,
                contentScale = ContentScale.Crop,
                error = { PosterFallback(entity.title) },
                modifier = Modifier.fillMaxSize()
            )
        } else {
            PosterFallback(entity.title)
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0f to Color.Transparent,
                        0.6f to Color.Transparent,
                        1f to Color.Black.copy(alpha = 0.55f)
                    )
                )
        )
        overlay()
    }
}

@Composable
private fun OfflineEmptyState(
    onBrowseHome: () -> Unit,
    onOpenSearch: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 32.dp)
            .testTag("watch_offline_empty_state"),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(76.dp)
                    .clip(CircleShape)
                    .background(WatchColors.AccentRedSoft)
                    .border(1.dp, WatchColors.AccentRed.copy(alpha = 0.5f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.DownloadForOffline,
                    contentDescription = null,
                    tint = WatchColors.AccentRedGlow,
                    modifier = Modifier.size(38.dp)
                )
            }
            Text(
                text = "Your offline vault is empty",
                color = Color.White,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            )
            Text(
                text = "Save movies, episodes, or an entire season to watch smoothly anywhere without buffering.",
                color = WatchColors.TextSecondary,
                style = MaterialTheme.typography.bodySmall,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = onBrowseHome,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = WatchColors.AccentRed,
                        contentColor = Color.White
                    ),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Browse Movies", fontWeight = FontWeight.Bold)
                }
                OutlinedButton(
                    onClick = onOpenSearch,
                    border = BorderStroke(1.dp, WatchColors.Outline),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Search")
                }
            }
        }
    }
}

private fun statusSortRank(status: String): Int = when (status) {
    WatchOfflineStatus.DOWNLOADING -> 0
    WatchOfflineStatus.QUEUED -> 1
    WatchOfflineStatus.WAITING_FOR_NETWORK -> 2
    WatchOfflineStatus.PAUSED -> 3
    WatchOfflineStatus.FAILED -> 4
    else -> 5
}
