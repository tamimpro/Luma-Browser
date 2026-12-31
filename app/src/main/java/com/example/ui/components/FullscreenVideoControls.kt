package com.example.ui.components

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.media.AudioManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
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
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.example.core.FullscreenOverlayPolicy
import com.example.core.FullscreenVideoState
import com.example.core.SafeUtils
import kotlinx.coroutines.delay
import kotlin.math.abs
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
    val reducedMotion = rememberReducedMotion()
    val activity = remember(context) { context.findActivity() }
    val audioManager = remember(context) {
        context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    }

    var controlsVisible by remember { mutableStateOf(true) }
    var isScrubbingSeekBar by remember { mutableStateOf(false) }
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
    val brightnessTracker = remember { com.example.core.BrightnessRestoreTracker() }
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    var brightnessFraction by remember {
        mutableFloatStateOf(
            activity?.window?.attributes?.screenBrightness?.takeIf { it in 0.05f..1f } ?: 0.5f
        )
    }

    // Closing a fullscreen settings sheet must keep fullscreen active and return focus to controls.
    BackHandler(enabled = activeMenu != FullscreenMenuSheet.NONE) {
        activeMenu = FullscreenMenuSheet.NONE
        controlsVisible = true
        interactionNonce++
    }

    // Restore exact previous/default window brightness immediately when leaving, pausing, or disposing fullscreen.
    DisposableEffect(activity, lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_PAUSE ||
                event == androidx.lifecycle.Lifecycle.Event.ON_STOP
            ) {
                com.example.core.FullscreenBrightnessHelper.restoreImmediately(activity?.window, brightnessTracker)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            com.example.core.FullscreenBrightnessHelper.restoreImmediately(activity?.window, brightnessTracker)
        }
    }

    // Auto-hide controls after inactivity while playing (never hide mid-scrub)
    LaunchedEffect(controlsVisible, state.isPlaying, state.isControlsLocked, activeMenu, isScrubbingSeekBar, interactionNonce) {
        if (!controlsVisible) return@LaunchedEffect
        if (isScrubbingSeekBar) return@LaunchedEffect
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
        val density = LocalDensity.current
        val layoutDirection = LocalLayoutDirection.current
        val cutoutInsets = WindowInsets.displayCutout
        val hasCutout = cutoutInsets.getTop(density) > 0 ||
            cutoutInsets.getBottom(density) > 0 ||
            cutoutInsets.getLeft(density, layoutDirection) > 0 ||
            cutoutInsets.getRight(density, layoutDirection) > 0
        val safeMargins = remember(widthPx > heightPx, hasCutout) {
            FullscreenOverlayPolicy.safeMargins(
                isLandscape = widthPx > heightPx,
                hasDisplayCutout = hasCutout
            )
        }

        // Full-surface gesture layer: single tap toggle, double-tap +/-10s, vertical swipe brightness/volume
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(state.isControlsLocked, state.showDoubleTapSeek, widthPx) {
                    detectTapGestures(
                        onTap = {
                            if (activeMenu != FullscreenMenuSheet.NONE) {
                                activeMenu = FullscreenMenuSheet.NONE
                                controlsVisible = true
                                interactionNonce++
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
                                val (nextSide, nextBurst) = FullscreenVideoState.accumulateDoubleTapSeek(
                                    currentSide = doubleTapSide,
                                    currentBurstSec = doubleTapBurstSec,
                                    tapSide = -1,
                                    stepSec = 10
                                )
                                onSeekBy(-10.0)
                                doubleTapSide = nextSide
                                doubleTapBurstSec = nextBurst
                                doubleTapNonce++
                                interactionNonce++
                            } else if (offset.x > widthPx * 0.58f) {
                                val (nextSide, nextBurst) = FullscreenVideoState.accumulateDoubleTapSeek(
                                    currentSide = doubleTapSide,
                                    currentBurstSec = doubleTapBurstSec,
                                    tapSide = 1,
                                    stepSec = 10
                                )
                                onSeekBy(10.0)
                                doubleTapSide = nextSide
                                doubleTapBurstSec = nextBurst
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
                                    com.example.core.FullscreenBrightnessHelper.captureAndApply(
                                        window = activity?.window,
                                        tracker = brightnessTracker,
                                        targetBrightness = updated
                                    )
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

        // Double-tap -10s / +10s astronomy orbital arc ripple indicator
        if (doubleTapSide != 0 && state.showDoubleTapSeek) {
            val isLeft = doubleTapSide < 0
            val progress = if (reducedMotion) 0.65f else rippleProgress.value
            Box(
                modifier = Modifier
                    .align(if (isLeft) Alignment.CenterStart else Alignment.CenterEnd)
                    .fillMaxHeight()
                    .fillMaxWidth(0.42f),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val centerX = if (isLeft) size.width * 0.24f else size.width * 0.76f
                    val centerY = size.height * 0.5f
                    val maxRadius = size.height * 0.56f
                    val radius = maxRadius * (0.28f + 0.72f * progress)
                    val alpha = (1f - progress * 0.68f) * 0.30f
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                LumaMotion.OrbitBlue.copy(alpha = alpha * 1.15f),
                                LumaMotion.OrbitPink.copy(alpha = alpha * 0.65f),
                                Color.Transparent
                            ),
                            center = Offset(centerX, centerY),
                            radius = radius
                        ),
                        radius = radius,
                        center = Offset(centerX, centerY)
                    )
                    val arcRadius = radius * 0.78f
                    drawArc(
                        color = LumaMotion.StarlightWhite.copy(alpha = (1f - progress) * 0.55f),
                        startAngle = if (isLeft) 110f else -70f,
                        sweepAngle = 140f,
                        useCenter = false,
                        topLeft = Offset(centerX - arcRadius, centerY - arcRadius),
                        size = Size(arcRadius * 2f, arcRadius * 2f),
                        style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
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
                .padding(top = safeMargins.topDp.dp + 8.dp)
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
                .padding(bottom = safeMargins.bottomDp.dp + 12.dp)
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
                        .padding(horizontal = safeMargins.horizontalDp.dp, vertical = safeMargins.topDp.dp),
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
                            if (state.shouldShowBufferingSpinner()) {
                                CircularProgressIndicator(
                                    color = Color.White,
                                    strokeWidth = 2.5.dp,
                                    modifier = Modifier.size(58.dp)
                                )
                            }
                            AnimatedContent(
                                targetState = state.isPlaying,
                                transitionSpec = {
                                    (fadeIn(LumaMotion.spec(reducedMotion, 140)) +
                                        scaleIn(initialScale = 0.78f, animationSpec = LumaMotion.orbSpring(reducedMotion)))
                                        .togetherWith(
                                            fadeOut(LumaMotion.spec(reducedMotion, 110)) +
                                                scaleOut(targetScale = 0.78f, animationSpec = LumaMotion.spec(reducedMotion, 110))
                                        )
                                },
                                label = "playPauseMorph"
                            ) { playing ->
                                Icon(
                                    imageVector = if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                    contentDescription = if (playing) "Pause" else "Play",
                                    tint = Color.White,
                                    modifier = Modifier.size(38.dp)
                                )
                            }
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
                        .padding(horizontal = safeMargins.horizontalDp.dp, vertical = safeMargins.bottomDp.dp)
                ) {
                    if (state.showSeekBar) {
                        VideoSeekBarWithBuffer(
                            currentTimeSec = state.currentTimeSec,
                            bufferedEndSec = state.bufferedEndSec,
                            durationSec = state.durationSec,
                            onScrubStateChanged = { scrubbing ->
                                isScrubbingSeekBar = scrubbing
                                interactionNonce++
                            },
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
    onScrubStateChanged: (Boolean) -> Unit = {},
    onSeekTo: (Double) -> Unit
) {
    val density = LocalDensity.current
    var trackWidthPx by remember { mutableIntStateOf(1) }
    var isDragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }
    var precisionScale by remember { mutableFloatStateOf(1f) }

    LaunchedEffect(durationSec) {
        if (!durationSec.isFinite() || durationSec <= 0.0) {
            isDragging = false
            onScrubStateChanged(false)
        }
    }

    val playedFraction = if (isDragging) {
        dragFraction.coerceIn(0f, 1f)
    } else if (durationSec.isFinite() && durationSec > 0.0) {
        (currentTimeSec / durationSec).toFloat().coerceIn(0f, 1f)
    } else {
        0f
    }
    val bufferedFraction = if (durationSec.isFinite() && durationSec > 0.0) {
        (bufferedEndSec / durationSec).toFloat().coerceIn(0f, 1f)
    } else {
        0f
    }
    val primaryColor = MaterialTheme.colorScheme.primary
    val previewSeconds = FullscreenVideoState.clampSeekTarget(dragFraction * durationSec, 0.0, durationSec)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(52.dp)
            .onSizeChanged { trackWidthPx = it.width.coerceAtLeast(1) }
            // Unified single pointerInput handles tap-to-jump + scrub + vertical-distance fine scrubbing cleanly
            // with zero competition with the parent overlay's single-tap/double-tap gesture layer.
            .pointerInput(durationSec) {
                val fineStep1Px = with(density) { 44.dp.toPx() }
                val fineStep2Px = with(density) { 96.dp.toPx() }
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    val width = trackWidthPx.coerceAtLeast(1).toFloat()
                    val startFrac = (down.position.x / width).coerceIn(0f, 1f)
                    isDragging = true
                    dragFraction = startFrac
                    precisionScale = 1f
                    onScrubStateChanged(true)

                    val startY = down.position.y
                    var lastFrac = startFrac
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id }
                            ?: event.changes.firstOrNull()
                            ?: break
                        if (!change.pressed) {
                            change.consume()
                            break
                        }
                        val dx = change.positionChange().x
                        val dyFromBar = abs(change.position.y - startY)
                        val scale = when {
                            dyFromBar >= fineStep2Px -> 0.25f
                            dyFromBar >= fineStep1Px -> 0.5f
                            else -> 1f
                        }
                        precisionScale = scale
                        if (abs(dx) > 0.01f) {
                            lastFrac = if (scale >= 0.99f) {
                                (change.position.x / width).coerceIn(0f, 1f)
                            } else {
                                (lastFrac + (dx / width) * scale).coerceIn(0f, 1f)
                            }
                            dragFraction = lastFrac
                            change.consume()
                        }
                    }

                    isDragging = false
                    precisionScale = 1f
                    onScrubStateChanged(false)
                    onSeekTo((lastFrac * durationSec).coerceIn(0.0, durationSec.coerceAtLeast(0.0)))
                }
            }
            .testTag("fullscreen_seek_bar"),
        contentAlignment = Alignment.BottomCenter
    ) {
        // Floating preview time pill while scrubbing (shows fine precision label when dragging vertically)
        if (isDragging) {
            val pillHalfPx = with(density) { 44.dp.toPx() }
            val thumbCenterPx = (trackWidthPx * dragFraction).coerceIn(
                pillHalfPx,
                (trackWidthPx - pillHalfPx).coerceAtLeast(pillHalfPx)
            )
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = Color(0xE60B1124),
                shadowElevation = 6.dp,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .offset {
                        IntOffset((thumbCenterPx - pillHalfPx).roundToInt(), (-10).dp.roundToPx())
                    }
                    .testTag("fullscreen_seek_preview_pill")
            ) {
                val speedHint = when {
                    precisionScale <= 0.3f -> " (0.25x)"
                    precisionScale <= 0.6f -> " (0.5x)"
                    else -> ""
                }
                Text(
                    text = FullscreenVideoState.formatTimestamp(previewSeconds) + speedHint,
                    color = Color.White,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
        }

        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(26.dp)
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
            // Played portion (astronomy gradient accent)
            if (playedFraction > 0f) {
                val playedW = size.width * playedFraction
                drawRoundRect(
                    brush = Brush.horizontalGradient(
                        colors = listOf(primaryColor, LumaMotion.OrbitPink),
                        startX = 0f,
                        endX = playedW.coerceAtLeast(1f)
                    ),
                    topLeft = Offset(0f, y),
                    size = Size(playedW, barHeight),
                    cornerRadius = corner
                )
            }
            // Thumb with subtle starlight halo while scrubbing
            val thumbX = (size.width * playedFraction).coerceIn(0f, size.width)
            val thumbY = size.height / 2f
            if (isDragging) {
                drawCircle(
                    color = LumaMotion.StarlightWhite.copy(alpha = 0.28f),
                    radius = 13.dp.toPx(),
                    center = Offset(thumbX, thumbY)
                )
            }
            drawCircle(
                color = LumaMotion.StarlightWhite,
                radius = if (isDragging) 8.5.dp.toPx() else 6.dp.toPx(),
                center = Offset(thumbX, thumbY)
            )
        }
    }
}
