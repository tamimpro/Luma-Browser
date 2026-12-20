package com.example.watchmovie.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.LocalMovies
import androidx.compose.material.icons.rounded.OpenInBrowser
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest
import com.example.watchmovie.data.MovieProgressEntity
import com.example.watchmovie.model.DomainResolutionStatus
import com.example.watchmovie.model.WatchLanguageUtils
import com.example.watchmovie.model.WatchMediaItem
import com.example.watchmovie.model.WatchMediaType

@Composable
fun MoviePosterCard(
    item: WatchMediaItem,
    onClick: () -> Unit,
    width: Dp = 128.dp,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    Column(
        modifier = modifier
            .width(width)
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .testTag("watch_poster_${item.id}")
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .clip(RoundedCornerShape(10.dp))
                .background(WatchColors.SurfaceElevated)
                .border(0.8.dp, WatchColors.Outline, RoundedCornerShape(10.dp))
        ) {
            if (item.posterUrl.isNotBlank()) {
                SubcomposeAsyncImage(
                    model = ImageRequest.Builder(context)
                        .data(item.posterUrl)
                        .crossfade(true)
                        .build(),
                    contentDescription = item.title,
                    contentScale = ContentScale.Crop,
                    loading = { ShimmerBox(Modifier.fillMaxSize()) },
                    error = { PosterFallback(item.title) },
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                PosterFallback(item.title)
            }

            Row(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(6.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (item.quality.isNotBlank()) {
                    BadgePill(text = item.quality, containerColor = Color.Black.copy(alpha = 0.78f))
                }
                if (item.mediaType == WatchMediaType.SERIES) {
                    BadgePill(text = "SERIES", containerColor = WatchColors.AccentRed.copy(alpha = 0.9f))
                }
            }

            if (item.rating.isNotBlank()) {
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(6.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color.Black.copy(alpha = 0.78f))
                        .padding(horizontal = 5.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Icon(Icons.Rounded.Star, contentDescription = null, tint = WatchColors.Gold, modifier = Modifier.size(10.dp))
                    Text(item.rating, color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = item.title,
            color = WatchColors.TextPrimary,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Medium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        val meta = listOf(item.year, item.language).filter { it.isNotBlank() }.joinToString(" \u00B7 ")
        if (meta.isNotBlank()) {
            Text(
                text = meta,
                color = WatchColors.TextSecondary,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun ContinueWatchingCard(
    progress: MovieProgressEntity,
    onResume: () -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val frac = WatchLanguageUtils.progressFraction(progress.positionMs, progress.durationMs)
    val imageUrl = progress.episodeThumbUrl.ifBlank { progress.posterUrl }
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = WatchColors.SurfaceCard,
        modifier = modifier
            .width(196.dp)
            .border(0.8.dp, WatchColors.Outline, RoundedCornerShape(12.dp))
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onResume)
            .testTag("watch_continue_${progress.progressKey}")
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
                    .background(WatchColors.SurfaceElevated)
            ) {
                if (imageUrl.isNotBlank()) {
                    SubcomposeAsyncImage(
                        model = ImageRequest.Builder(context).data(imageUrl).crossfade(true).build(),
                        contentDescription = progress.title,
                        contentScale = ContentScale.Crop,
                        loading = { ShimmerBox(Modifier.fillMaxSize()) },
                        error = { PosterFallback(progress.title) },
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    PosterFallback(progress.title)
                }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.25f))
                )
                Box(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.65f))
                        .border(1.5.dp, Color.White, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = "Resume", tint = Color.White, modifier = Modifier.size(24.dp))
                }
                IconButton(
                    onClick = onRemove,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .size(48.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(24.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.7f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Rounded.Close, contentDescription = "Remove from Continue Watching", tint = Color.White, modifier = Modifier.size(14.dp))
                    }
                }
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
            Column(modifier = Modifier.padding(10.dp)) {
                Text(
                    text = progress.title,
                    color = WatchColors.TextPrimary,
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val sub = buildString {
                    if (progress.episodeNumber > 0) {
                        append("S${progress.seasonNumber}:E${progress.episodeNumber} \u00B7 ")
                    }
                    append(WatchLanguageUtils.formatDuration(progress.positionMs))
                    if (progress.durationMs > 0L) {
                        append(" / ")
                        append(WatchLanguageUtils.formatDuration(progress.durationMs))
                    }
                }
                Text(
                    text = sub,
                    color = WatchColors.TextSecondary,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
fun BadgePill(
    text: String,
    containerColor: Color,
    contentColor: Color = Color.White
) {
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = containerColor
    ) {
        Text(
            text = text,
            color = contentColor,
            fontSize = 9.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
        )
    }
}

@Composable
fun PosterFallback(title: String) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.linearGradient(
                    listOf(Color(0xFF1F161A), Color(0xFF111118))
                )
            )
            .padding(10.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(Icons.Rounded.LocalMovies, contentDescription = null, tint = WatchColors.AccentRed.copy(alpha = 0.65f), modifier = Modifier.size(28.dp))
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = title.take(28),
                color = WatchColors.TextSecondary,
                fontSize = 11.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun ShimmerBox(modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "watchShimmer")
    val translate by transition.animateFloat(
        initialValue = 0f,
        targetValue = 700f,
        animationSpec = infiniteRepeatable(
            animation = tween(1100, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "shimmerPos"
    )
    Box(
        modifier = modifier.background(
            Brush.linearGradient(
                colors = listOf(Color(0xFF191922), Color(0xFF282836), Color(0xFF191922)),
                start = Offset(translate - 200f, 0f),
                end = Offset(translate, 200f)
            )
        )
    )
}

@Composable
fun SourceStatusBanner(
    status: DomainResolutionStatus,
    onRetry: () -> Unit,
    onOpenInBrowser: (String) -> Unit,
    onOpenDirectUrl: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = WatchColors.SurfaceCard,
        modifier = modifier
            .fillMaxWidth()
            .border(
                1.dp,
                when (status) {
                    is DomainResolutionStatus.Resolved -> WatchColors.SuccessGreen.copy(alpha = 0.4f)
                    is DomainResolutionStatus.ChallengeRequired,
                    is DomainResolutionStatus.Unavailable -> WatchColors.AccentRed.copy(alpha = 0.55f)
                    else -> WatchColors.Outline
                },
                RoundedCornerShape(14.dp)
            )
            .testTag("watch_source_status_banner")
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = when (status) {
                        is DomainResolutionStatus.Resolved -> Icons.Rounded.Public
                        is DomainResolutionStatus.ChallengeRequired,
                        is DomainResolutionStatus.Unavailable -> Icons.Rounded.WarningAmber
                        else -> Icons.Rounded.Refresh
                    },
                    contentDescription = null,
                    tint = when (status) {
                        is DomainResolutionStatus.Resolved -> WatchColors.SuccessGreen
                        is DomainResolutionStatus.ChallengeRequired,
                        is DomainResolutionStatus.Unavailable -> WatchColors.AccentRedGlow
                        else -> WatchColors.TextSecondary
                    },
                    modifier = Modifier.size(18.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    val headline = when (status) {
                        DomainResolutionStatus.Idle,
                        DomainResolutionStatus.Resolving -> "Checking movielinkbd.com for current domain..."
                        is DomainResolutionStatus.Resolved -> "Live source: ${status.host}"
                        is DomainResolutionStatus.ChallengeRequired -> "Verification needed"
                        is DomainResolutionStatus.Unavailable -> "Source currently unreachable"
                    }
                    Text(
                        text = headline,
                        color = WatchColors.TextPrimary,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val detail = when (status) {
                        is DomainResolutionStatus.Resolved -> if (status.redirectedFromEntry) {
                            "Dynamically resolved from movielinkbd.com"
                        } else {
                            "Verified directly from movielinkbd.com"
                        }
                        is DomainResolutionStatus.ChallengeRequired -> status.reason
                        is DomainResolutionStatus.Unavailable -> status.reason
                        else -> "No temporary domains are hardcoded."
                    }
                    Text(
                        text = detail,
                        color = WatchColors.TextSecondary,
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(
                    onClick = onRetry,
                    modifier = Modifier.testTag("watch_source_refresh_button")
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = "Refresh source domain", tint = Color.White)
                }
            }
            if (status is DomainResolutionStatus.ChallengeRequired || status is DomainResolutionStatus.Unavailable) {
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val browserUrl = when (status) {
                        is DomainResolutionStatus.ChallengeRequired -> status.targetUrl
                        is DomainResolutionStatus.Unavailable -> status.cachedBaseUrl ?: status.entryUrl
                    }
                    OutlinedButton(
                        onClick = { onOpenInBrowser(browserUrl) },
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                    ) {
                        Icon(Icons.Rounded.OpenInBrowser, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Open Source", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Button(
                        onClick = onOpenDirectUrl,
                        colors = ButtonDefaults.buttonColors(containerColor = WatchColors.AccentRed),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                    ) {
                        Icon(Icons.Rounded.Link, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Play URL", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

@Composable
fun DirectStreamUrlDialog(
    onDismiss: () -> Unit,
    onPlay: (url: String, title: String) -> Unit
) {
    var url by remember { mutableStateOf("") }
    var title by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = WatchColors.SurfaceElevated,
        titleContentColor = Color.White,
        textContentColor = WatchColors.TextSecondary,
        title = { Text("Play Direct Stream URL") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "Paste any HTTPS direct media link (.m3u8, .mpd, .mp4, .webm, .mkv) to play in the native ExoPlayer with full audio, subtitle, speed, gesture, and PiP controls.",
                    style = MaterialTheme.typography.bodySmall
                )
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Title (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = { Text("HTTPS Stream URL") },
                    placeholder = { Text("https://.../playlist.m3u8") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("watch_direct_url_input")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onPlay(url, title) },
                enabled = url.trim().startsWith("https://", ignoreCase = true),
                colors = ButtonDefaults.buttonColors(containerColor = WatchColors.AccentRed),
                modifier = Modifier.testTag("watch_direct_url_play_button")
            ) {
                Text("Play")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = WatchColors.TextSecondary) }
        }
    )
}
