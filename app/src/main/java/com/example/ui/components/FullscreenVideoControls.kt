package com.example.ui.components

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.media.AudioManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Brightness6
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.FullscreenVideoState
import com.example.core.SafeUtils
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

private enum class FullscreenMenuSheet {
    NONE,
    SPEED,
    QUALITY
}

private enum class GestureHudKind {
    NONE,
    BRIGHTNESS,
    VOLUME
}

private fun Context.findActivity(): Activity? {
    var cur = this
    while (cur is ContextWrapper) {
        if (cur is Activity) return cur
        cur = cur.baseContext
    }
    return null
}

/**
 * YouTube-like native fullscreen controls overlay with smart capability detection.
 * Every control is shown only when the site and player actually support it.
 * Unsupported controls are skipped cleanly with zero fake options and zero layout gaps.
 */
@Composable
fun FullscreenVideoControlsOverlay(
    state: FullscreenVideoState,
    onTogglePlayPause: () -> Unit,
    onSeekTo: (Double) -> Unit,
    onSeekBy: (Double) -> Unit,
    onSetPlaybackRate: (Float) -> Unit,
    onSelectQuality: (String) -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onSetLocked: (Boolean) -> Unit,
    onExitFullscreen: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val audioManager = remember(context) {
        context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    }

    var controlsVisible by remember { mutableStateOf(true) }
    var interactionNonce by remember { mutableIntStateOf(0) }
    var activeMenu by remember { mutableStateOf(FullscreenMenuSheet.NONE) }

    // Double-tap seek feedback state
    var doubleTapSide by remember { mutableIntStateOf(0) } // -1 left, +1 right, 0 none
    var doubleTapBurstSec by remember { mutableIntStateOf(0) }
    var doubleTapNonce by remember { mutableIntStateOf(0) }
    val rippleProgress = remember { Animatable(0f) }

    // Brightness / Volume vertical swipe HUD
    var hudKind by remember { mutableStateOf(GestureHudKind.NONE) }
    var hudFraction by remember { mutableFloatStateOf(0.5f) }
    var hudNonce by remember { mutableIntStateOf(0) }
    var brightnessFraction by remember {
        mutableFloatStateOf(
            activity?.window?.attributes?.screenBrightness?.takeIf { it in 0.05f..1f } ?: 0.5f
        )
    }

    // Restore default window brightness when leaving fullscreen overlay
    DisposableEffect(activity) {
        onDispose {
            SafeUtils.safeRun("FullscreenControls") {
                activity?.window?.let { win ->
                    val lp = win.attributes
                    if (lp.screenBrightness >= 0f) {
                        lp.screenBrightness = -1f
                        win.attributes = lp
                    }
                }
            }
        }
    }

    // Auto-hide controls after inactivity while playing
    LaunchedEffect(controlsVisible, state.isPlaying, state.isControlsLocked, activeMenu, interactionNonce) {
        if (!controlsVisible) return@LaunchedEffect
        if (activeMenu != FullscreenMenuSheet.NONE) return@LaunchedEffect
        if (!state.isPlaying && !state.isControlsLocked) return@LaunchedEffect
        delay(if (state.isControlsLocked) 2400L else 3500L)
        controlsVisible = false
    }

    // Animate double-tap seek ripple and hide after 650ms
    LaunchedEffect(doubleTapNonce) {
        if (doubleTapNonce == 0) return@LaunchedEffect
        rippleProgress.snapTo(0f)
        rippleProgress.animateTo(1f, animationSpec = tween(420))
        delay(280L)
        doubleTapSide = 0
        doubleTapBurstSec = 0
    }

    // Auto-hide brightness/volume HUD shortly after drag ends
    LaunchedEffect(hudNonce) {
        if (hudNonce == 0) return@LaunchedEffect
        delay(900L)
        hudKind = GestureHudKind.NONE
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .testTag("fullscreen_video_controls_root")
    ) {
        val widthPx = constraints.maxWidth.coerceAtLeast(1).toFloat()
        val heightPx = constraints.maxHeight.coerceAtLeast(1).toFloat()

        // Full-surface gesture layer: single tap toggle, double-tap +/-10s, vertical swipe brightness/volume
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(state.isControlsLocked, state.showDoubleTapSeek, widthPx) {
                    detectTapGestures(
                        onTap = {
                            if (activeMenu != FullscreenMenuSheet.NONE) {
                                activeMenu = FullscreenMenuSheet.NONE
                            } else {
                                controlsVisible = !controlsVisible
                                interactionNonce++
                            }
                        },
                        onDoubleTap = { offset ->
                            if (state.isControlsLocked || !state.showDoubleTapSeek) {
                                controlsVisible = !controlsVisible
                                interactionNonce++
                                return@detectTapGestures
                            }
                            if (offset.x < widthPx * 0.42f) {
                                onSeekBy(-10.0)
                                doubleTapBurstSec = if (doubleTapSide == -1) doubleTapBurstSec + 10 else 10
                                doubleTapSide = -1
                                doubleTapNonce++
                                interactionNonce++
                            } else if (offset.x > widthPx * 0.58f) {
                                onSeekBy(10.0)
                                doubleTapBurstSec = if (doubleTapSide == 1) doubleTapBurstSec + 10 else 10
                                doubleTapSide = 1
                                doubleTapNonce++
                                interactionNonce++
                            } else {
                                onTogglePlayPause()
                                controlsVisible = true
                                interactionNonce++
                            }
                        }
                    )
                }
                .pointerInput(state.isControlsLocked, widthPx, heightPx) {
                    var activeZone = GestureHudKind.NONE
                    var startValue = 0.5f
                    var accumulatedDy = 0f
                    detectVerticalDragGestures(
                        onDragStart = { startOffset ->
                            if (state.isControlsLocked) {
                                activeZone = GestureHudKind.NONE
                                return@detectVerticalDragGestures
                            }
                            accumulatedDy = 0f
                            when {
                                startOffset.x < widthPx * 0.38f -> {
                                    activeZone = GestureHudKind.BRIGHTNESS
                                    startValue = brightnessFraction
                                }
                                startOffset.x > widthPx * 0.62f -> {
                                    activeZone = GestureHudKind.VOLUME
                                    val maxVol = audioManager?.getStreamMaxVolume(AudioManager.STREAM_MUSIC)?.coerceAtLeast(1) ?: 15
                                    val curVol = audioManager?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: 7
                                    startValue = curVol.toFloat() / maxVol.toFloat()
                                }
                                else -> activeZone = GestureHudKind.NONE
                            }
                        },
                        onVerticalDrag = { _, dragAmount ->
                            if (state.isControlsLocked || activeZone == GestureHudKind.NONE) return@detectVerticalDragGestures
                            accumulatedDy -= dragAmount
                            val deltaFraction = accumulatedDy / (heightPx * 0.65f)
                            val updated = (startValue + deltaFraction).coerceIn(0.02f, 1.0f)
                            hudKind = activeZone
                            hudFraction = updated
                            hudNonce++
                            when (activeZone) {
                                GestureHudKind.BRIGHTNESS -> {
                                    brightnessFraction = updated
                                    SafeUtils.safeRun("FullscreenControls") {
                                        activity?.window?.let { win ->
                                            val lp = win.attributes
                                            lp.screenBrightness = updated
                                            win.attributes = lp
                                        }
                                    }
                                }
                                GestureHudKind.VOLUME -> {
                                    SafeUtils.safeRun("FullscreenControls") {
                                        val am = audioManager ?: return@safeRun
                                        val maxVol = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                                        val targetVol = (updated * maxVol).roundToInt().coerceIn(0, maxVol)
                                        am.setStreamVolume(AudioManager.STREAM_MUSIC, targetVol, 0)
                                    }
                                }
                                GestureHudKind.NONE -> Unit
                            }
                        },
                        onDragEnd = {
                            activeZone = GestureHudKind.NONE
                        },
                        onDragCancel = {
                            activeZone = GestureHudKind.NONE
                        }
                    )
                }
        )

        // Double-tap -10s / +10s animated ripple indicator
        if (doubleTapSide != 0 && state.showDoubleTapSeek) {
            val isLeft = doubleTapSide < 0
            Box(
                modifier = Modifier
                    .align(if (isLeft) Alignment.CenterStart else Alignment.CenterEnd)
                    .fillMaxHeight()
                    .fillMaxWidth(0.42f),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val centerX = if (isLeft) size.width * 0.28f else size.width * 0.72f
                    val maxRadius = size.height * 0.58f
                    val radius = maxRadius * (0.28f + 0.72f * rippleProgress.value)
                    val alpha = (1f - rippleProgress.value * 0.65f) * 0.32f
                    drawCircle(
                        color = Color.White.copy(alpha = alpha),
                        radius = radius,
                        center = Offset(centerX, size.height * 0.5f)
                    )
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        imageVector = if (isLeft) Icons.Rounded.FastRewind else Icons.Rounded.FastForward,
                        contentDescription = if (isLeft) "Rewind 10 seconds" else "Forward 10 seconds",
                        tint = Color.White,
                        modifier = Modifier.size(34.dp)
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = if (isLeft) "-${doubleTapBurstSec}s" else "+${doubleTapBurstSec}s",
                        color = Color.White,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }

        // Brightness / Volume HUD pill
        AnimatedVisibility(
            visible = hudKind != GestureHudKind.NONE,
            enter = fadeIn(tween(120)),
            exit = fadeOut(tween(180)),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .displayCutoutPadding()
                .padding(top = 18.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = Color(0xCC0A0F1F),
                shadowElevation = 6.dp
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = if (hudKind == GestureHudKind.BRIGHTNESS) {
                            Icons.Rounded.Brightness6
                        } else {
                            Icons.Rounded.VolumeUp
                        },
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                    Box(
                        modifier = Modifier
                            .width(104.dp)
                            .height(5.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(Color.White.copy(alpha = 0.25f))
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxHeight()
                                .fillMaxWidth(hudFraction.coerceIn(0f, 1f))
                                .clip(RoundedCornerShape(3.dp))
                                .background(MaterialTheme.colorScheme.primary)
                        )
                    }
                    Text(
                        text = "${(hudFraction * 100f).roundToInt()}%",
                        color = Color.White,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }

        // Locked state: only show compact unlock pill on tap
        AnimatedVisibility(
            visible = controlsVisible && state.isControlsLocked,
            enter = fadeIn(tween(150)),
            exit = fadeOut(tween(180)),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .displayCutoutPadding()
                .padding(bottom = 24.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = Color(0xD90A0F1F),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(24.dp))
                    .clickable {
                        onSetLocked(false)
                        controlsVisible = true
                        interactionNonce++
                    }
                    .testTag("fullscreen_unlock_button")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Lock,
                        contentDescription = "Unlock controls",
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "Controls locked. Tap to unlock",
                        color = Color.White,
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }
        }

        // Full YouTube-like controls chrome when unlocked & visible
        AnimatedVisibility(
            visible = controlsVisible && !state.isControlsLocked,
            enter = fadeIn(tween(160)),
            exit = fadeOut(tween(200)),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colorStops = arrayOf(
                                0.0f to Color(0xB3000000),
                                0.25f to Color(0x33000000),
                                0.72f to Color(0x33000000),
                                1.0f to Color(0xCC000000)
                            )
                        )
                    )
            ) {
                // Top bar: title + lock + speed (if supported) + quality (if real levels exposed)
                Row(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .displayCutoutPadding()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        if (state.title.isNotBlank()) {
                            Text(
                                text = state.title,
                                color = Color.White,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (state.adaptiveQualityNote.isNotBlank()) {
                            Text(
                                text = state.adaptiveQualityNote,
                                color = Color.White.copy(alpha = 0.78f),
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    if (state.showSpeedControl) {
                        FullscreenControlChip(
                            icon = Icons.Rounded.Speed,
                            label = FullscreenVideoState.formatSpeed(state.playbackRate),
                            contentDescription = "Playback speed",
                            testTag = "fullscreen_speed_button",
                            onClick = {
                                activeMenu = FullscreenMenuSheet.SPEED
                                interactionNonce++
                            }
                        )
                    }

                    if (state.showQualityControl) {
                        val activeLabel = state.qualities
                            .firstOrNull { it.id == state.activeQualityId }
                            ?.label
                            ?: state.qualities.first().label
                        FullscreenControlChip(
                            icon = Icons.Rounded.HighQuality,
                            label = activeLabel,
                            contentDescription = "Video quality",
                            testTag = "fullscreen_quality_button",
                            onClick = {
                                activeMenu = FullscreenMenuSheet.QUALITY
                                interactionNonce++
                            }
                        )
                    }

                    IconButton(
                        onClick = {
                            onSetLocked(true)
                            activeMenu = FullscreenMenuSheet.NONE
                            controlsVisible = true
                            interactionNonce++
                        },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("fullscreen_lock_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.LockOpen,
                            contentDescription = "Lock controls",
                            tint = Color.White
                        )
                    }
                }

                // Center playback controls: Previous (only if supported), Play/Pause, Next (only if supported)
                Row(
                    modifier = Modifier.align(Alignment.Center),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(28.dp)
                ) {
                    if (state.showPreviousControl) {
                        Surface(
                            shape = CircleShape,
                            color = Color(0x88000000),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(CircleShape)
                                .clickable {
                                    onPrevious()
                                    interactionNonce++
                                }
                                .testTag("fullscreen_prev_button")
                        ) {
                            Box(
                                modifier = Modifier.size(52.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.SkipPrevious,
                                    contentDescription = "Previous video",
                                    tint = Color.White,
                                    modifier = Modifier.size(30.dp)
                                )
                            }
                        }
                    }

                    Surface(
                        shape = CircleShape,
                        color = Color(0x99000000),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(CircleShape)
                            .clickable {
                                onTogglePlayPause()
                                interactionNonce++
                            }
                            .testTag("fullscreen_play_pause_button")
                    ) {
                        Box(
                            modifier = Modifier.size(68.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            if (state.isBuffering) {
                                CircularProgressIndicator(
                                    color = Color.White,
                                    strokeWidth = 2.5.dp,
                                    modifier = Modifier.size(58.dp)
                                )
                            }
                            Icon(
                                imageVector = if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = if (state.isPlaying) "Pause" else "Play",
                                tint = Color.White,
                                modifier = Modifier.size(38.dp)
                            )
                        }
                    }

                    if (state.showNextControl) {
                        Surface(
                            shape = CircleShape,
                            color = Color(0x88000000),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(CircleShape)
                                .clickable {
                                    onNext()
                                    interactionNonce++
                                }
                                .testTag("fullscreen_next_button")
                        ) {
                            Box(
                                modifier = Modifier.size(52.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.SkipNext,
                                    contentDescription = "Next video",
                                    tint = Color.White,
                                    modifier = Modifier.size(30.dp)
                                )
                            }
                        }
                    }
                }

                // Bottom bar: seek bar with buffered track + times (if supported) + exit fullscreen
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .displayCutoutPadding()
                        .padding(horizontal = 16.dp, vertical = 10.dp)
                ) {
                    if (state.showSeekBar) {
                        VideoSeekBarWithBuffer(
                            currentTimeSec = state.currentTimeSec,
                            bufferedEndSec = state.bufferedEndSec,
                            durationSec = state.durationSec,
                            onSeekTo = { target ->
                                onSeekTo(target)
                                interactionNonce++
                            }
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (state.showSeekBar) {
                            Text(
                                text = "${FullscreenVideoState.formatTimestamp(state.currentTimeSec)} / ${FullscreenVideoState.formatTimestamp(state.durationSec)}",
                                color = Color.White,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.testTag("fullscreen_time_label")
                            )
                        } else if (state.isLive) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(Color(0xFFFF4D5A))
                                )
                                Text(
                                    text = "LIVE",
                                    color = Color.White,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }

                        Spacer(modifier = Modifier.weight(1f))

                        IconButton(
                            onClick = onExitFullscreen,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("exit_fullscreen_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.FullscreenExit,
                                contentDescription = "Exit fullscreen",
                                tint = Color.White
                            )
                        }
                    }
                }
            }
        }

        // In-fullscreen speed / quality picker overlay (keeps system bars & fullscreen intact)
        if (activeMenu != FullscreenMenuSheet.NONE) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0x99000000))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { activeMenu = FullscreenMenuSheet.NONE }
                    .displayCutoutPadding()
                    .navigationBarsPadding(),
                contentAlignment = Alignment.BottomCenter
            ) {
                Surface(
                    shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
                    color = Color(0xF2101628),
                    tonalElevation = 8.dp,
                    modifier = Modifier
                        .widthIn(max = 460.dp)
                        .fillMaxWidth()
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) { /* consume sheet click */ }
                        .padding(bottom = 12.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 14.dp)
                    ) {
                        Text(
                            text = if (activeMenu == FullscreenMenuSheet.SPEED) "Playback speed" else "Video quality",
                            color = Color.White,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        LazyColumn(modifier = Modifier.heightIn(max = 260.dp)) {
                            if (activeMenu == FullscreenMenuSheet.SPEED) {
                                items(FullscreenVideoState.SUPPORTED_SPEEDS) { rate ->
                                    val selected = kotlin.math.abs(state.playbackRate - rate) < 0.04f
                                    FullscreenOptionRow(
                                        label = FullscreenVideoState.formatSpeed(rate),
                                        selected = selected,
                                        onClick = {
                                            onSetPlaybackRate(rate)
                                            activeMenu = FullscreenMenuSheet.NONE
                                            interactionNonce++
                                        }
                                    )
                                }
                            } else {
                                items(state.qualities, key = { it.id }) { option ->
                                    val selected = option.id == state.activeQualityId
                                    FullscreenOptionRow(
                                        label = option.label,
                                        selected = selected,
                                        onClick = {
                                            onSelectQuality(option.id)
                                            activeMenu = FullscreenMenuSheet.NONE
                                            interactionNonce++
                                        }
                                    )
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
private fun FullscreenControlChip(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    contentDescription: String,
    testTag: String,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = Color(0x88000000),
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = Color.White,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = label,
                color = Color.White,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Medium
            )
        }
    }
}

@Composable
private fun FullscreenOptionRow(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            color = if (selected) MaterialTheme.colorScheme.primary else Color.White,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            modifier = Modifier.weight(1f)
        )
        if (selected) {
            Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = "Selected",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
private fun VideoSeekBarWithBuffer(
    currentTimeSec: Double,
    bufferedEndSec: Double,
    durationSec: Double,
    onSeekTo: (Double) -> Unit
) {
    var trackWidthPx by remember { mutableIntStateOf(1) }
    var isDragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }

    val playedFraction = if (isDragging) {
        dragFraction
    } else if (durationSec > 0.0) {
        (currentTimeSec / durationSec).toFloat().coerceIn(0f, 1f)
    } else {
        0f
    }
    val bufferedFraction = if (durationSec > 0.0) {
        (bufferedEndSec / durationSec).toFloat().coerceIn(0f, 1f)
    } else {
        0f
    }
    val primaryColor = MaterialTheme.colorScheme.primary

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(36.dp)
            .onSizeChanged { trackWidthPx = it.width.coerceAtLeast(1) }
            .pointerInput(durationSec) {
                detectTapGestures { offset ->
                    val frac = (offset.x / trackWidthPx.toFloat()).coerceIn(0f, 1f)
                    onSeekTo(frac * durationSec)
                }
            }
            .pointerInput(durationSec) {
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        isDragging = true
                        dragFraction = (offset.x / trackWidthPx.toFloat()).coerceIn(0f, 1f)
                    },
                    onHorizontalDrag = { change, _ ->
                        dragFraction = (change.position.x / trackWidthPx.toFloat()).coerceIn(0f, 1f)
                    },
                    onDragEnd = {
                        isDragging = false
                        onSeekTo(dragFraction * durationSec)
                    },
                    onDragCancel = {
                        isDragging = false
                    }
                )
            }
            .testTag("fullscreen_seek_bar"),
        contentAlignment = Alignment.Center
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(20.dp)
        ) {
            val barHeight = if (isDragging) 6.dp.toPx() else 4.dp.toPx()
            val y = (size.height - barHeight) / 2f
            val corner = CornerRadius(barHeight / 2f, barHeight / 2f)

            // Base track
            drawRoundRect(
                color = Color.White.copy(alpha = 0.28f),
                topLeft = Offset(0f, y),
                size = Size(size.width, barHeight),
                cornerRadius = corner
            )
            // Buffered portion
            if (bufferedFraction > 0f) {
                drawRoundRect(
                    color = Color.White.copy(alpha = 0.56f),
                    topLeft = Offset(0f, y),
                    size = Size(size.width * bufferedFraction, barHeight),
                    cornerRadius = corner
                )
            }
            // Played portion
            if (playedFraction > 0f) {
                drawRoundRect(
                    color = primaryColor,
                    topLeft = Offset(0f, y),
                    size = Size(size.width * playedFraction, barHeight),
                    cornerRadius = corner
                )
            }
            // Thumb
            val thumbX = (size.width * playedFraction).coerceIn(0f, size.width)
            drawCircle(
                color = primaryColor,
                radius = if (isDragging) 8.dp.toPx() else 6.dp.toPx(),
                center = Offset(thumbX, size.height / 2f)
            )
        }
    }
}
