package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.core.MiniPlayerPolicy
import com.example.media.ActiveMediaInfo
import kotlin.math.PI
import kotlin.math.sin

/**
 * Single reserved-space native mini player for YouTube Music and offline playback.
 * Renders exactly one clean horizontal row with zero overlap at 360dp+, smooth progress bar,
 * and lightweight GPU-friendly ambient VFX that pauses/simplifies when paused, backgrounded,
 * in battery saver, or under reduced motion.
 */
@Composable
fun YouTubeMusicMiniPlayerBar(
    mediaInfo: ActiveMediaInfo,
    isAppForeground: Boolean,
    isPowerSaveMode: Boolean,
    isReducedMotion: Boolean,
    onOpenPlayer: () -> Unit,
    onPrevious: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onNext: () -> Unit,
    onCloseStop: () -> Unit,
    modifier: Modifier = Modifier
) {
    val animateVfx = MiniPlayerPolicy.shouldAnimateVfx(
        isPlaying = mediaInfo.isPlaying,
        isAppForeground = isAppForeground,
        isPowerSaveMode = isPowerSaveMode,
        isReducedMotion = isReducedMotion
    )

    val rawAccent = remember(mediaInfo.title, mediaInfo.artist, mediaInfo.artwork) {
        val bmp = mediaInfo.artwork
        if (bmp != null && !bmp.isRecycled && bmp.width > 0 && bmp.height > 0) {
            runCatching {
                val px = bmp.getPixel(bmp.width / 2, bmp.height / 2)
                Color(px).copy(alpha = 1f)
            }.getOrElse {
                Color(MiniPlayerPolicy.deriveFallbackAccentArgb(mediaInfo.title, mediaInfo.artist))
            }
        } else {
            Color(MiniPlayerPolicy.deriveFallbackAccentArgb(mediaInfo.title, mediaInfo.artist))
        }
    }

    val accentColor by animateColorAsState(
        targetValue = rawAccent,
        animationSpec = tween(durationMillis = if (isReducedMotion) 0 else 480),
        label = "miniPlayerAccent"
    )

    val targetProgress = remember(mediaInfo.positionMs, mediaInfo.durationMs) {
        if (mediaInfo.durationMs > 0L && mediaInfo.positionMs >= 0L) {
            (mediaInfo.positionMs.toFloat() / mediaInfo.durationMs.toFloat()).coerceIn(0f, 1f)
        } else {
            0f
        }
    }
    val smoothProgress by animateFloatAsState(
        targetValue = targetProgress,
        animationSpec = tween(durationMillis = if (isReducedMotion) 0 else 320, easing = LinearEasing),
        label = "miniPlayerProgress"
    )

    val vfxPhase = if (animateVfx) {
        val infinite = rememberInfiniteTransition(label = "miniPlayerVfx")
        val phase by infinite.animateFloat(
            initialValue = 0f,
            targetValue = (2.0 * PI).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 4800, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "miniPlayerVfxPhase"
        )
        phase
    } else {
        0.7f
    }

    val barShape = RoundedCornerShape(18.dp)
    val baseSurface = MaterialTheme.colorScheme.surfaceContainerHigh
    val swipeUpThresholdPx = with(LocalDensity.current) { 28.dp.toPx() }

    Surface(
        shape = barShape,
        color = Color.Transparent,
        tonalElevation = 6.dp,
        shadowElevation = 8.dp,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 4.dp)
            .height(MiniPlayerPolicy.BAR_HEIGHT_DP.dp)
            .clip(barShape)
            .border(
                width = 1.dp,
                color = accentColor.copy(alpha = if (animateVfx) 0.48f else 0.24f),
                shape = barShape
            )
            .pointerInput(onOpenPlayer, swipeUpThresholdPx) {
                var dragAccum = 0f
                var triggered = false
                detectVerticalDragGestures(
                    onDragStart = {
                        dragAccum = 0f
                        triggered = false
                    },
                    onVerticalDrag = { _, dragAmount ->
                        if (triggered) return@detectVerticalDragGestures
                        dragAccum += dragAmount
                        if (dragAccum <= -swipeUpThresholdPx) {
                            triggered = true
                            onOpenPlayer()
                        }
                    },
                    onDragEnd = {
                        dragAccum = 0f
                        triggered = false
                    },
                    onDragCancel = {
                        dragAccum = 0f
                        triggered = false
                    }
                )
            }
            .testTag("ytm_native_mini_player")
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            // Lightweight full-surface ambient gradient + subtle equalizer pulse behind content
            Canvas(modifier = Modifier.fillMaxSize()) {
                drawRect(color = baseSurface)
                val driftX = if (animateVfx) (sin(vfxPhase) * size.width * 0.22f) else 0f
                val glowCenter = Offset(x = size.width * 0.28f + driftX, y = size.height * 0.5f)
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            accentColor.copy(alpha = if (animateVfx) 0.34f else 0.16f),
                            accentColor.copy(alpha = if (animateVfx) 0.10f else 0.04f),
                            Color.Transparent
                        ),
                        center = glowCenter,
                        radius = size.width * 0.72f
                    )
                )
                drawRect(
                    brush = Brush.linearGradient(
                        colors = listOf(
                            Color.Transparent,
                            accentColor.copy(alpha = if (animateVfx) 0.16f else 0.06f),
                            Color.Transparent
                        ),
                        start = Offset(size.width * (0.15f + 0.15f * sin(vfxPhase * 0.5f)), 0f),
                        end = Offset(size.width, size.height)
                    )
                )

                // Subtle ambient equalizer bars on the right side
                val eqCount = 5
                val barW = 3.dp.toPx()
                val gap = 3.dp.toPx()
                val startX = size.width - (eqCount * (barW + gap)) - 14.dp.toPx()
                val maxH = size.height * 0.32f
                for (i in 0 until eqCount) {
                    val norm = if (animateVfx) {
                        (0.32f + 0.68f * ((sin(vfxPhase * 2.0f + i * 1.15f) + 1f) * 0.5f))
                    } else {
                        0.28f + (i % 2) * 0.12f
                    }
                    val bh = maxH * norm
                    drawRoundRect(
                        color = accentColor.copy(alpha = if (animateVfx) 0.30f else 0.12f),
                        topLeft = Offset(startX + i * (barW + gap), size.height - bh - 6.dp.toPx()),
                        size = Size(barW, bh),
                        cornerRadius = CornerRadius(barW / 2f, barW / 2f)
                    )
                }

                // Crisp top progress bar with zero layout cost
                val trackH = 2.5.dp.toPx()
                drawRect(
                    color = Color.White.copy(alpha = 0.14f),
                    topLeft = Offset.Zero,
                    size = Size(size.width, trackH)
                )
                if (smoothProgress > 0f) {
                    drawRect(
                        brush = Brush.horizontalGradient(
                            colors = listOf(accentColor, Color.White.copy(alpha = 0.92f))
                        ),
                        topLeft = Offset.Zero,
                        size = Size(size.width * smoothProgress, trackH)
                    )
                }
            }

            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 8.dp)
            ) {
                val budget = remember(maxWidth) {
                    MiniPlayerPolicy.computeMiniPlayerRowBudget(maxWidth.value.toInt())
                }
                Row(
                    modifier = Modifier.fillMaxSize(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Full-height reserved album art + text tap zone to expand full player
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(12.dp))
                            .semantics { contentDescription = "Expand player" }
                            .clickable(role = Role.Button, onClick = onOpenPlayer)
                            .padding(end = 6.dp, top = 4.dp, bottom = 4.dp)
                            .testTag("mini_player_open_button"),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(MiniPlayerPolicy.THUMB_SIZE_DP.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(accentColor.copy(alpha = 0.25f)),
                            contentAlignment = Alignment.Center
                        ) {
                            val bmp = mediaInfo.artwork
                            when {
                                bmp != null && !bmp.isRecycled -> {
                                    Image(
                                        bitmap = bmp.asImageBitmap(),
                                        contentDescription = "Track artwork",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }
                                mediaInfo.artworkUrl.isNotBlank() -> {
                                    AsyncImage(
                                        model = mediaInfo.artworkUrl,
                                        contentDescription = "Track artwork",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }
                                else -> {
                                    Icon(
                                        imageVector = Icons.Rounded.MusicNote,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.width(10.dp))

                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.Center
                        ) {
                            Text(
                                text = mediaInfo.title.ifBlank { "Playing audio" },
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.testTag("mini_player_title")
                            )
                            val subtitle = when {
                                mediaInfo.isAdPlaying -> "Skipping ad..."
                                mediaInfo.artist.isNotBlank() -> mediaInfo.artist
                                mediaInfo.isOfflineLocalOwner -> "Offline Library"
                                else -> "YouTube Music"
                            }
                            Text(
                                text = subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.testTag("mini_player_artist")
                            )
                        }
                    }

                    // Reserved non-overlapping transport buttons (all >= 48dp touch targets)
                    if (budget.showPrevButton) {
                        IconButton(
                            onClick = onPrevious,
                            modifier = Modifier.testTag("mini_player_prev_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.SkipPrevious,
                                contentDescription = "Previous track",
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                    }

                    IconButton(
                        onClick = onTogglePlayPause,
                        modifier = Modifier.testTag("mini_player_play_pause_button")
                    ) {
                        Icon(
                            imageVector = if (mediaInfo.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = if (mediaInfo.isPlaying) "Pause" else "Play",
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(28.dp)
                        )
                    }

                    IconButton(
                        onClick = onNext,
                        modifier = Modifier.testTag("mini_player_next_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.SkipNext,
                            contentDescription = "Next track",
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(24.dp)
                        )
                    }

                    if (budget.showCloseButton) {
                        IconButton(
                            onClick = onCloseStop,
                            modifier = Modifier.testTag("mini_player_close_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Stop and close player",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
