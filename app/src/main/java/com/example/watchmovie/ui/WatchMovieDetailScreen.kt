package com.example.watchmovie.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest
import com.example.watchmovie.data.MovieOfflineVideoEntity
import com.example.watchmovie.data.MovieProgressEntity
import com.example.watchmovie.data.WatchMoviePrefsState
import com.example.watchmovie.data.WatchOfflineLiveProgress
import com.example.watchmovie.data.WatchOfflinePolicy
import com.example.watchmovie.data.WatchOfflineStatus
import com.example.watchmovie.model.StreamKind
import com.example.watchmovie.model.WatchEpisode
import com.example.watchmovie.model.WatchLanguageUtils
import com.example.watchmovie.model.WatchMediaDetail
import com.example.watchmovie.model.WatchMediaItem
import com.example.watchmovie.model.WatchPlaybackRequest
import com.example.watchmovie.model.WatchSeason
import com.example.watchmovie.model.WatchStreamSource

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WatchMovieDetailScreen(
    baseItem: WatchMediaItem,
    detail: WatchMediaDetail?,
    isLoading: Boolean,
    errorMessage: String?,
    isInMyList: Boolean,
    prefs: WatchMoviePrefsState,
    progressMap: Map<String, MovieProgressEntity>,
    offlineMap: Map<String, MovieOfflineVideoEntity> = emptyMap(),
    offlineLiveProgress: Map<String, WatchOfflineLiveProgress> = emptyMap(),
    onBack: () -> Unit,
    onToggleMyList: (WatchMediaItem) -> Unit,
    onPlayStream: (WatchMediaItem, WatchStreamSource, WatchSeason?, WatchEpisode?, List<WatchSeason>) -> Unit,
    onOpenDirectUrl: () -> Unit,
    onUpdateAutoplay: (Boolean) -> Unit,
    onOpenRelated: (WatchMediaItem) -> Unit,
    onDownloadMovie: (WatchMediaItem, WatchMediaDetail?) -> Unit = { _, _ -> },
    onDownloadEpisode: (WatchMediaItem, WatchSeason, WatchEpisode) -> Unit = { _, _, _ -> },
    onDownloadSeason: (WatchMediaItem, WatchSeason) -> Unit = { _, _ -> },
    onPauseOffline: (String) -> Unit = {},
    onResumeOffline: (String) -> Unit = {},
    onRetryOffline: (String) -> Unit = {},
    onOpenOfflineTab: () -> Unit = {},
    onRetryDetail: () -> Unit = {}
) {
    val context = LocalContext.current
    val item = detail?.item ?: baseItem
    val seasons = detail?.seasons.orEmpty()
    var selectedSeasonIdx by remember(seasons) { mutableIntStateOf(0) }
    val activeSeason = seasons.getOrNull(selectedSeasonIdx.coerceIn(0, (seasons.size - 1).coerceAtLeast(0)))

    val movieProgress = progressMap[item.id]
    val totalEpisodeCount = remember(seasons) { seasons.sumOf { it.episodes.size } }
    val isMultiEpisodeSeries = totalEpisodeCount > 1
    val resumeEpisodePair = remember(seasons, progressMap) {
        seasons.firstNotNullOfOrNull { s ->
            s.episodes.firstOrNull { ep ->
                val epKey = WatchPlaybackRequest.buildEpisodeProgressKey(item.id, ep.seasonNumber, ep.episodeNumber)
                val p = progressMap[epKey]
                p != null && !p.completed && p.positionMs > 10_000L
            }?.let { ep -> s to ep }
        }
    }
    val firstEp = activeSeason?.episodes?.firstOrNull()
    val firstPlayable = detail?.directPlayableStreams?.firstOrNull()
        ?: activeSeason?.episodes?.firstNotNullOfOrNull { ep -> ep.streams.firstOrNull { it.kind == StreamKind.DIRECT_PLAYABLE } }
    val posterUrl = item.posterUrl.ifBlank { item.backdropUrl }
    val backdropUrl = item.backdropUrl.ifBlank { item.posterUrl }
    val typeBadgeLabel = when {
        isMultiEpisodeSeries -> "SERIES"
        totalEpisodeCount == 1 -> "MOVIE \u00B7 1 EP"
        else -> "MOVIE"
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(WatchColors.Background)
            .testTag("watch_movie_detail_screen"),
        contentPadding = PaddingValues(bottom = 110.dp)
    ) {
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(236.dp)
                ) {
                    if (backdropUrl.isNotBlank()) {
                        SubcomposeAsyncImage(
                            model = ImageRequest.Builder(context).data(backdropUrl).crossfade(true).build(),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            loading = { ShimmerBox(Modifier.fillMaxSize()) },
                            error = { PosterFallback(item.title) },
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        PosterFallback(item.title)
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    0f to Color.Black.copy(alpha = 0.68f),
                                    0.38f to Color.Black.copy(alpha = 0.25f),
                                    0.82f to WatchColors.Background.copy(alpha = 0.90f),
                                    1f to WatchColors.Background
                                )
                            )
                    )
                }

                IconButton(
                    onClick = onBack,
                    modifier = Modifier
                        .statusBarsPadding()
                        .padding(12.dp)
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.58f))
                        .border(1.dp, Color.White.copy(alpha = 0.14f), CircleShape)
                        .testTag("watch_detail_back_button")
                ) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = Color.White)
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, top = 128.dp, bottom = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.Bottom
                ) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = WatchColors.SurfaceCard,
                        shadowElevation = 10.dp,
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f)),
                        modifier = Modifier
                            .width(104.dp)
                            .height(156.dp)
                            .testTag("watch_detail_poster")
                    ) {
                        if (posterUrl.isNotBlank()) {
                            SubcomposeAsyncImage(
                                model = ImageRequest.Builder(context).data(posterUrl).crossfade(true).build(),
                                contentDescription = item.title,
                                contentScale = ContentScale.Crop,
                                loading = { ShimmerBox(Modifier.fillMaxSize()) },
                                error = { PosterFallback(item.title) },
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            PosterFallback(item.title)
                        }
                    }

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            BadgePill(text = typeBadgeLabel, containerColor = WatchColors.AccentRedSoft, contentColor = WatchColors.AccentRedGlow)
                            if (item.isBanglaContent) {
                                BadgePill(text = "BANGLA", containerColor = WatchColors.AccentRed)
                            }
                        }
                        Text(
                            text = item.title,
                            color = Color.White,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Black,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            if (item.rating.isNotBlank()) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                                    modifier = Modifier.padding(end = 2.dp)
                                ) {
                                    Icon(Icons.Rounded.Star, contentDescription = null, tint = WatchColors.Gold, modifier = Modifier.size(14.dp))
                                    Text(item.rating, color = WatchColors.Gold, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                                }
                            }
                            listOf(
                                item.year,
                                detail?.runtime.orEmpty(),
                                item.quality,
                                item.language,
                                item.ottPlatform
                            ).filter { it.isNotBlank() }.forEach { tag ->
                                BadgePill(text = tag, containerColor = WatchColors.SurfaceElevated)
                            }
                        }
                        if (item.genres.isNotEmpty()) {
                            Text(
                                text = item.genres.joinToString(" \u00B7 "),
                                color = WatchColors.TextSecondary,
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }

        item {
            Column(modifier = Modifier.padding(horizontal = 16.dp)) {
                Spacer(modifier = Modifier.height(10.dp))

                Button(
                    onClick = {
                        when {
                            resumeEpisodePair != null -> {
                                val (rs, rep) = resumeEpisodePair
                                val repStream = rep.streams.firstOrNull { it.kind == StreamKind.DIRECT_PLAYABLE }
                                    ?: rep.streams.firstOrNull()
                                    ?: WatchStreamSource(
                                        id = "ep_${rep.id}",
                                        label = rep.codeLabel,
                                        url = rep.episodeUrl.ifBlank { item.detailUrl },
                                        kind = StreamKind.WEB_HOST_PAGE
                                    )
                                onPlayStream(item, repStream, rs, rep, seasons)
                            }
                            firstPlayable != null -> {
                                val ep = activeSeason?.episodes?.firstOrNull { e -> e.streams.any { it.id == firstPlayable.id } }
                                onPlayStream(item, firstPlayable, if (ep != null) activeSeason else null, ep, seasons)
                            }
                            firstEp != null -> {
                                val epStream = firstEp.streams.firstOrNull() ?: WatchStreamSource(
                                    id = "ep_${firstEp.id}",
                                    label = firstEp.codeLabel,
                                    url = firstEp.episodeUrl.ifBlank { item.detailUrl },
                                    kind = StreamKind.WEB_HOST_PAGE
                                )
                                onPlayStream(item, epStream, activeSeason, firstEp, seasons)
                            }
                            detail?.streams?.firstOrNull() != null -> {
                                onPlayStream(item, detail.streams.first(), null, null, seasons)
                            }
                            item.detailUrl.isNotBlank() -> {
                                onPlayStream(
                                    item,
                                    WatchStreamSource(
                                        id = "detail_${item.id}",
                                        label = "Play",
                                        url = item.detailUrl,
                                        kind = StreamKind.WEB_HOST_PAGE
                                    ),
                                    null,
                                    null,
                                    seasons
                                )
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = WatchColors.AccentRed, contentColor = Color.White),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 50.dp)
                        .testTag("watch_detail_play_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PlayArrow,
                        contentDescription = null
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = when {
                            resumeEpisodePair != null -> "Resume ${resumeEpisodePair.second.codeLabel}"
                            isMultiEpisodeSeries && firstEp != null -> "Play ${firstEp.codeLabel}"
                            movieProgress != null && !movieProgress.completed && movieProgress.positionMs > 10_000L ->
                                "Resume (${WatchLanguageUtils.formatDuration(movieProgress.positionMs)})"
                            else -> "Play"
                        },
                        fontWeight = FontWeight.Bold
                    )
                }

                val movieOffline = offlineMap[item.id]
                val movieLive = offlineLiveProgress[item.id]
                if (!isMultiEpisodeSeries) {
                    Spacer(modifier = Modifier.height(8.dp))
                    MovieOfflineActionButton(
                        offline = movieOffline,
                        live = movieLive,
                        onDownload = { onDownloadMovie(item, detail) },
                        onPause = { onPauseOffline(item.id) },
                        onResume = { onResumeOffline(item.id) },
                        onRetry = { onRetryOffline(item.id) },
                        onOpenOfflineTab = onOpenOfflineTab
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(
                        onClick = { onToggleMyList(item) },
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                        border = BorderStroke(1.dp, WatchColors.Outline),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("watch_detail_mylist_button")
                    ) {
                        Icon(if (isInMyList) Icons.Rounded.Check else Icons.Rounded.Add, contentDescription = null)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(if (isInMyList) "In My List" else "My List")
                    }
                    OutlinedButton(
                        onClick = onOpenDirectUrl,
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                        border = BorderStroke(1.dp, WatchColors.Outline),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                    ) {
                        Icon(Icons.Rounded.Link, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Play URL")
                    }
                }

                if (isLoading) {
                    Row(
                        modifier = Modifier.padding(vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        CircularProgressIndicator(color = WatchColors.AccentRed, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                        Text("Loading details, episodes & streams...", color = WatchColors.TextSecondary, style = MaterialTheme.typography.bodySmall)
                    }
                }

                if (errorMessage != null) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = WatchColors.AccentRedSoft,
                        border = BorderStroke(1.dp, WatchColors.AccentRed.copy(alpha = 0.5f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("watch_detail_error_card")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ErrorOutline,
                                contentDescription = null,
                                tint = WatchColors.AccentRedGlow,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = errorMessage,
                                color = Color.White,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedButton(
                                onClick = onRetryDetail,
                                border = BorderStroke(1.dp, WatchColors.AccentRedGlow.copy(alpha = 0.7f)),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("watch_detail_retry_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Retry", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }

                val synopsis = detail?.synopsis?.ifBlank { item.synopsisPreview }.orEmpty()
                if (synopsis.isNotBlank()) {
                    Spacer(modifier = Modifier.height(14.dp))
                    Text(synopsis, color = WatchColors.TextSecondary, style = MaterialTheme.typography.bodyMedium)
                }

                if (detail != null && (detail.cast.isNotEmpty() || detail.director.isNotBlank())) {
                    Spacer(modifier = Modifier.height(10.dp))
                    if (detail.director.isNotBlank()) {
                        Text("Director: ${detail.director}", color = WatchColors.TextSecondary, style = MaterialTheme.typography.labelSmall)
                    }
                    if (detail.cast.isNotEmpty()) {
                        Text("Cast: ${detail.cast.joinToString(", ")}", color = WatchColors.TextSecondary, style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }

        if (isMultiEpisodeSeries && activeSeason != null) {
            item {
                Spacer(modifier = Modifier.height(18.dp))
                HorizontalDivider(color = WatchColors.Outline)
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text("Episodes", color = Color.White, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            if (totalEpisodeCount > 0) {
                                BadgePill(text = "$totalEpisodeCount", containerColor = WatchColors.SurfaceElevated)
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Autoplay next", color = WatchColors.TextSecondary, style = MaterialTheme.typography.labelSmall)
                            Switch(checked = prefs.autoplayNextEpisode, onCheckedChange = onUpdateAutoplay)
                        }
                    }
                    Text(
                        text = "Preferred audio: ${WatchLanguageUtils.displayName(prefs.preferredAudioLanguage)} \u00B7 Subtitles: ${if (prefs.subtitlesEnabledByDefault) WatchLanguageUtils.displayName(prefs.preferredSubtitleLanguage) else "Off"}",
                        color = WatchColors.TextSecondary,
                        fontSize = 11.sp
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    val savedInSeason = activeSeason.episodes.count { ep ->
                        val k = WatchPlaybackRequest.buildEpisodeProgressKey(item.id, ep.seasonNumber, ep.episodeNumber)
                        offlineMap[k]?.status == WatchOfflineStatus.COMPLETED
                    }
                    val activeInSeason = activeSeason.episodes.filter { ep ->
                        val k = WatchPlaybackRequest.buildEpisodeProgressKey(item.id, ep.seasonNumber, ep.episodeNumber)
                        val st = offlineMap[k]?.status
                        st == WatchOfflineStatus.DOWNLOADING || st == WatchOfflineStatus.QUEUED
                    }
                    val seasonDownloading = activeInSeason.isNotEmpty()
                    val seasonAvgProgress = if (activeSeason.episodes.isNotEmpty()) {
                        activeSeason.episodes.sumOf { ep ->
                            val k = WatchPlaybackRequest.buildEpisodeProgressKey(item.id, ep.seasonNumber, ep.episodeNumber)
                            val row = offlineMap[k]
                            if (row == null) 0.0 else WatchOfflinePolicy.progressFraction(row).toDouble()
                        }.toFloat() / activeSeason.episodes.size.toFloat()
                    } else 0f
                    val allSavedInSeason = activeSeason.episodes.isNotEmpty() && savedInSeason == activeSeason.episodes.size
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            seasons.forEachIndexed { idx, s ->
                                FilterChip(
                                    selected = idx == selectedSeasonIdx,
                                    onClick = { selectedSeasonIdx = idx },
                                    label = { Text("${s.title} (${s.episodes.size})") },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = WatchColors.AccentRed,
                                        selectedLabelColor = Color.White,
                                        containerColor = WatchColors.SurfaceCard,
                                        labelColor = WatchColors.TextSecondary
                                    ),
                                    modifier = Modifier.heightIn(min = 48.dp)
                                )
                            }
                        }
                        OutlinedButton(
                            onClick = {
                                if (allSavedInSeason || seasonDownloading) onOpenOfflineTab() else onDownloadSeason(item, activeSeason)
                            },
                            border = BorderStroke(
                                1.dp,
                                when {
                                    allSavedInSeason -> WatchColors.SuccessGreen.copy(alpha = 0.65f)
                                    seasonDownloading -> WatchColors.AccentRed.copy(alpha = 0.7f)
                                    else -> WatchColors.Outline
                                }
                            ),
                            colors = ButtonDefaults.outlinedButtonColors(
                                contentColor = if (allSavedInSeason) WatchColors.SuccessGreen else Color.White
                            ),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("watch_detail_download_season_button")
                        ) {
                            if (seasonDownloading) {
                                if (seasonAvgProgress > 0.01f) {
                                    CircularProgressIndicator(
                                        progress = { seasonAvgProgress },
                                        color = WatchColors.AccentRedGlow,
                                        trackColor = Color.White.copy(alpha = 0.22f),
                                        strokeWidth = 2.dp,
                                        modifier = Modifier.size(16.dp)
                                    )
                                } else {
                                    CircularProgressIndicator(
                                        color = WatchColors.AccentRedGlow,
                                        strokeWidth = 2.dp,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            } else {
                                Icon(
                                    imageVector = if (allSavedInSeason) Icons.Rounded.DownloadDone else Icons.Rounded.Download,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = when {
                                    allSavedInSeason -> "Saved"
                                    seasonDownloading -> "Saving ${(seasonAvgProgress * 100f).toInt()}%"
                                    else -> "Save Season"
                                },
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1
                            )
                        }
                    }
                }
            }

            items(activeSeason.episodes.distinctBy { it.id }, key = { it.id }) { ep ->
                val epKey = WatchPlaybackRequest.buildEpisodeProgressKey(item.id, ep.seasonNumber, ep.episodeNumber)
                val epProgress = progressMap[epKey]
                val frac = epProgress?.let { WatchLanguageUtils.progressFraction(it.positionMs, it.durationMs) } ?: 0f
                val directEpStream = ep.streams.firstOrNull { it.kind == StreamKind.DIRECT_PLAYABLE }

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = WatchColors.SurfaceCard,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 5.dp)
                        .border(0.8.dp, WatchColors.Outline, RoundedCornerShape(12.dp))
                        .clip(RoundedCornerShape(12.dp))
                        .clickable {
                            val targetStream = directEpStream
                                ?: ep.streams.firstOrNull()
                                ?: WatchStreamSource(
                                    id = "ep_${ep.id}",
                                    label = ep.codeLabel,
                                    url = ep.episodeUrl.ifBlank { item.detailUrl },
                                    kind = StreamKind.WEB_HOST_PAGE
                                )
                            onPlayStream(item, targetStream, activeSeason, ep, seasons)
                        }
                        .testTag("watch_episode_${ep.codeLabel}")
                ) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .width(112.dp)
                                .aspectRatio(16f / 9f)
                                .clip(RoundedCornerShape(8.dp))
                                .background(WatchColors.SurfaceElevated)
                        ) {
                            if (ep.thumbnailUrl.isNotBlank()) {
                                SubcomposeAsyncImage(
                                    model = ImageRequest.Builder(context).data(ep.thumbnailUrl).crossfade(true).build(),
                                    contentDescription = ep.title,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                PosterFallback(ep.codeLabel)
                            }
                            if (frac > 0f) {
                                LinearProgressIndicator(
                                    progress = { frac },
                                    color = WatchColors.AccentRed,
                                    trackColor = Color.White.copy(alpha = 0.25f),
                                    modifier = Modifier
                                        .align(Alignment.BottomCenter)
                                        .fillMaxWidth()
                                        .height(3.dp)
                                )
                            }
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${ep.codeLabel} \u00B7 ${ep.title}",
                                color = Color.White,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(modifier = Modifier.height(3.dp))
                            Text(
                                text = when {
                                    epProgress?.completed == true -> "Watched"
                                    epProgress != null && epProgress.positionMs > 10_000L -> "Resume at ${WatchLanguageUtils.formatDuration(epProgress.positionMs)}"
                                    else -> "Ready to play"
                                },
                                color = if (epProgress?.completed == true) WatchColors.SuccessGreen else WatchColors.TextSecondary,
                                fontSize = 11.sp
                            )
                        }
                        val epOffline = offlineMap[epKey]
                        EpisodeOfflineIconButton(
                            offline = epOffline,
                            onDownload = { onDownloadEpisode(item, activeSeason, ep) },
                            onPause = { onPauseOffline(epKey) },
                            onResume = { onResumeOffline(epKey) },
                            onRetry = { onRetryOffline(epKey) },
                            onOpenOfflineTab = onOpenOfflineTab,
                            testTag = "watch_detail_download_ep_${ep.codeLabel}"
                        )
                    }
                }
            }
        }

        if (detail != null && detail.streams.isNotEmpty() && !isMultiEpisodeSeries) {
            item {
                Spacer(modifier = Modifier.height(18.dp))
                HorizontalDivider(color = WatchColors.Outline)
                Column(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("Playback Options", color = Color.White, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    detail.streams.forEach { st ->
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = WatchColors.SurfaceCard,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 52.dp)
                                .border(0.8.dp, WatchColors.Outline, RoundedCornerShape(10.dp))
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    onPlayStream(item, st, null, null, seasons)
                                }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.PlayArrow,
                                    contentDescription = null,
                                    tint = if (st.kind == StreamKind.DIRECT_PLAYABLE) WatchColors.AccentRed else WatchColors.TextSecondary,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(st.label, color = Color.White, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        text = if (st.kind == StreamKind.DIRECT_PLAYABLE) "HD Stream" else "Stream ready",
                                        color = WatchColors.TextSecondary,
                                        fontSize = 11.sp
                                    )
                                }
                                if (st.qualityLabel.isNotBlank()) {
                                    BadgePill(text = st.qualityLabel, containerColor = WatchColors.SurfaceElevated)
                                }
                            }
                        }
                    }
                }
            }
        }

        if (detail != null && detail.relatedItems.isNotEmpty()) {
            item {
                Spacer(modifier = Modifier.height(14.dp))
                Text(
                    text = "More Like This",
                    color = Color.White,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                )
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(detail.relatedItems.distinctBy { it.id }, key = { "rel_${it.id}" }) { rel ->
                        MoviePosterCard(item = rel, onClick = { onOpenRelated(rel) })
                    }
                }
            }
        }
    }
}

@Composable
private fun MovieOfflineActionButton(
    offline: MovieOfflineVideoEntity?,
    live: WatchOfflineLiveProgress?,
    onDownload: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onRetry: () -> Unit,
    onOpenOfflineTab: () -> Unit
) {
    val pct = offline?.let { WatchOfflinePolicy.progressPercent(it) } ?: 0
    val frac = offline?.let { WatchOfflinePolicy.progressFraction(it) } ?: 0f
    when (offline?.status) {
        WatchOfflineStatus.COMPLETED -> OutlinedButton(
            onClick = onOpenOfflineTab,
            border = BorderStroke(1.dp, WatchColors.SuccessGreen.copy(alpha = 0.65f)),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = WatchColors.SuccessGreen),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .testTag("watch_detail_download_movie_button")
        ) {
            Icon(Icons.Rounded.DownloadDone, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = "Downloaded (${WatchOfflinePolicy.formatBytes(offline.fileSizeBytes)}) \u00B7 View Offline",
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        WatchOfflineStatus.DOWNLOADING, WatchOfflineStatus.QUEUED -> Surface(
            shape = RoundedCornerShape(10.dp),
            color = WatchColors.SurfaceCard,
            border = BorderStroke(1.dp, WatchColors.AccentRed.copy(alpha = 0.55f)),
            onClick = onPause,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .testTag("watch_detail_download_movie_button")
        ) {
            Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.size(22.dp)) {
                            if (frac > 0f) {
                                CircularProgressIndicator(
                                    progress = { frac },
                                    color = WatchColors.AccentRedGlow,
                                    trackColor = Color.White.copy(alpha = 0.2f),
                                    strokeWidth = 2.2.dp,
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                CircularProgressIndicator(
                                    color = WatchColors.AccentRedGlow,
                                    strokeWidth = 2.2.dp,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                        }
                        val speedStr = live?.let { WatchOfflinePolicy.formatSpeed(it.speedBytesPerSec) }.orEmpty()
                        val label = buildString {
                            append(if (offline.status == WatchOfflineStatus.QUEUED) "Queued for offline" else "Downloading $pct%")
                            if (speedStr.isNotBlank()) append(" \u00B7 $speedStr")
                        }
                        Text(label, color = Color.White, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Icon(Icons.Rounded.Pause, contentDescription = "Pause download", tint = WatchColors.AccentRedGlow, modifier = Modifier.size(16.dp))
                        Text("Pause", color = WatchColors.AccentRedGlow, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
                if (frac > 0f) {
                    LinearProgressIndicator(
                        progress = { frac },
                        color = WatchColors.AccentRed,
                        trackColor = Color.White.copy(alpha = 0.16f),
                        modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(50))
                    )
                } else {
                    LinearProgressIndicator(
                        color = WatchColors.AccentRed,
                        trackColor = Color.White.copy(alpha = 0.16f),
                        modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(50))
                    )
                }
            }
        }
        WatchOfflineStatus.PAUSED -> OutlinedButton(
            onClick = onResume,
            border = BorderStroke(1.dp, WatchColors.Outline),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .testTag("watch_detail_download_movie_button")
        ) {
            Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Resume Download ($pct%)", fontWeight = FontWeight.SemiBold)
        }
        WatchOfflineStatus.FAILED -> OutlinedButton(
            onClick = onRetry,
            border = BorderStroke(1.dp, WatchColors.AccentRed.copy(alpha = 0.7f)),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = WatchColors.AccentRedGlow),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .testTag("watch_detail_download_movie_button")
        ) {
            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Retry Download", fontWeight = FontWeight.SemiBold)
        }
        else -> OutlinedButton(
            onClick = onDownload,
            border = BorderStroke(1.dp, WatchColors.Outline),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .testTag("watch_detail_download_movie_button")
        ) {
            Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Save for Offline", fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun EpisodeOfflineIconButton(
    offline: MovieOfflineVideoEntity?,
    onDownload: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onRetry: () -> Unit,
    onOpenOfflineTab: () -> Unit,
    testTag: String
) {
    when (offline?.status) {
        WatchOfflineStatus.COMPLETED -> IconButton(
            onClick = onOpenOfflineTab,
            modifier = Modifier.size(48.dp).testTag(testTag)
        ) {
            Icon(
                imageVector = Icons.Rounded.DownloadDone,
                contentDescription = "Downloaded offline",
                tint = WatchColors.SuccessGreen,
                modifier = Modifier.size(22.dp)
            )
        }
        WatchOfflineStatus.DOWNLOADING, WatchOfflineStatus.QUEUED -> {
            val frac = WatchOfflinePolicy.progressFraction(offline)
            IconButton(
                onClick = onPause,
                modifier = Modifier.size(48.dp).testTag(testTag)
            ) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.size(28.dp)) {
                    if (frac > 0f) {
                        CircularProgressIndicator(
                            progress = { frac },
                            color = WatchColors.AccentRed,
                            trackColor = Color.White.copy(alpha = 0.2f),
                            strokeWidth = 2.5.dp,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        CircularProgressIndicator(
                            color = WatchColors.AccentRed,
                            strokeWidth = 2.5.dp,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    Icon(
                        imageVector = Icons.Rounded.Pause,
                        contentDescription = "Pause episode download",
                        tint = Color.White,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }
        }
        WatchOfflineStatus.PAUSED -> IconButton(
            onClick = onResume,
            modifier = Modifier.size(48.dp).testTag(testTag)
        ) {
            Icon(
                imageVector = Icons.Rounded.PlayArrow,
                contentDescription = "Resume episode download",
                tint = WatchColors.Gold,
                modifier = Modifier.size(22.dp)
            )
        }
        WatchOfflineStatus.FAILED -> IconButton(
            onClick = onRetry,
            modifier = Modifier.size(48.dp).testTag(testTag)
        ) {
            Icon(
                imageVector = Icons.Rounded.Refresh,
                contentDescription = "Retry episode download",
                tint = WatchColors.AccentRedGlow,
                modifier = Modifier.size(22.dp)
            )
        }
        else -> IconButton(
            onClick = onDownload,
            modifier = Modifier.size(48.dp).testTag(testTag)
        ) {
            Icon(
                imageVector = Icons.Rounded.Download,
                contentDescription = "Download episode for offline",
                tint = WatchColors.TextSecondary,
                modifier = Modifier.size(22.dp)
            )
        }
    }
}
