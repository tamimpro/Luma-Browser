package com.example.watchmovie.player

import android.app.Activity
import android.content.Context
import android.content.pm.ActivityInfo
import android.graphics.Color as AndroidColor
import android.media.AudioManager
import android.os.Build
import android.util.TypedValue
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.view.Window
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.Audiotrack
import androidx.compose.material.icons.rounded.Brightness6
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.VideoLibrary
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
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.layout.ContentScale
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.PlayerView
import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest
import com.example.ui.LocalOrientationController
import com.example.watchmovie.data.MovieProgressEntity
import com.example.watchmovie.data.WatchMoviePrefsState
import com.example.watchmovie.model.StreamKind
import com.example.watchmovie.model.WatchEpisode
import com.example.watchmovie.model.WatchLanguageUtils
import com.example.watchmovie.model.WatchPlaybackRequest
import com.example.watchmovie.model.WatchSeason
import com.example.watchmovie.source.SafeUrlValidator
import com.example.watchmovie.ui.WatchColors
import com.example.watchmovie.ui.resolveAdjacentEpisode
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.roundToInt

private enum class PlayerSheet { NONE, AUDIO_SUB, QUALITY, SPEED, EPISODES }

internal fun shouldKeepScreenAwake(
    isPlaying: Boolean,
    isBuffering: Boolean,
    isRecovering: Boolean,
    isSwitchingEpisode: Boolean,
    isEnded: Boolean,
    hasError: Boolean
): Boolean {
    if (isEnded || hasError) return false
    return isPlaying || isBuffering || isRecovering || isSwitchingEpisode
}

private fun applyImmersiveFullscreen(
    window: Window?,
    view: View,
    enabled: Boolean,
    restoreCutoutMode: Int? = null
) {
    if (window == null) return
    val insetsController = WindowCompat.getInsetsController(window, view)
    if (enabled) {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val lp = window.attributes
            if (lp.layoutInDisplayCutoutMode != WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES) {
                lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                window.attributes = lp
            }
        }
        insetsController.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        insetsController.hide(
            WindowInsetsCompat.Type.statusBars() or WindowInsetsCompat.Type.navigationBars()
        )
    } else {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && restoreCutoutMode != null) {
            val lp = window.attributes
            if (lp.layoutInDisplayCutoutMode != restoreCutoutMode) {
                lp.layoutInDisplayCutoutMode = restoreCutoutMode
                window.attributes = lp
            }
        }
        insetsController.show(
            WindowInsetsCompat.Type.statusBars() or WindowInsetsCompat.Type.navigationBars()
        )
    }
}

private fun applyHdrWindowColorMode(window: Window?, view: View, enabled: Boolean, restoreColorMode: Int? = null) {
    if (window == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
    runCatching {
        if (enabled) {
            val isHdrDisplay = view.display?.isHdr == true
            if (isHdrDisplay && window.colorMode != ActivityInfo.COLOR_MODE_HDR) {
                window.colorMode = ActivityInfo.COLOR_MODE_HDR
            }
        } else if (restoreColorMode != null && window.colorMode != restoreColorMode) {
            window.colorMode = restoreColorMode
        }
    }
}

@OptIn(UnstableApi::class)
@Composable
fun WatchPlayerScreen(
    request: WatchPlaybackRequest,
    prefs: WatchMoviePrefsState,
    hasPreviousEpisode: Boolean,
    hasNextEpisode: Boolean,
    hasPlayableNextEpisode: Boolean = hasNextEpisode,
    isSwitchingEpisode: Boolean = false,
    episodeProgressMap: Map<String, MovieProgressEntity> = emptyMap(),
    onPreviousEpisode: () -> Unit,
    onNextEpisode: () -> Unit,
    onSelectEpisode: (WatchSeason, WatchEpisode) -> Unit = { _, _ -> },
    onOpenExternalUrl: (String) -> Unit = {},
    onOpenDetails: (() -> Unit)? = null,
    onProgressTick: (WatchPlaybackRequest, Long, Long, String, String) -> Unit,
    onUpdateAutoplay: (Boolean) -> Unit,
    onUpdateAudioLang: (String) -> Unit,
    onUpdateSubtitleLang: (String, Boolean) -> Unit,
    onUpdateSubtitleStyle: (fontSizeSp: Float, bgOpacity: Float, textColorArgb: Long) -> Unit,
    onUpdateQualityHeight: (Int) -> Unit,
    onUpdateSpeed: (Float) -> Unit,
    onPlayingChanged: (Boolean) -> Unit,
    onRequestPip: () -> Unit,
    onExit: () -> Unit
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val view = LocalView.current
    val audioManager = remember(context) { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }

    var nextEpisodeCountdown by remember(request.progressKey) { mutableStateOf<Int?>(null) }
    val latestPrefs by rememberUpdatedState(prefs)
    val latestHasPlayableNextEpisode by rememberUpdatedState(hasPlayableNextEpisode)
    val availableSeasons = remember(request.allSeasons) {
        request.allSeasons.filter { it.episodes.isNotEmpty() }.sortedBy { it.seasonNumber }
    }
    val hasEpisodesList = availableSeasons.isNotEmpty()
    val nextEpisodePair = remember(request.allSeasons, request.episode) {
        resolveAdjacentEpisode(request.allSeasons, request.episode, +1)
    }
    val brightnessTracker = remember { com.example.core.BrightnessRestoreTracker() }

    val controller = remember(context) {
        WatchPlayerController(
            context = context,
            prefsProvider = { latestPrefs },
            onProgressTick = onProgressTick,
            onPlaybackCompleted = {
                if (latestPrefs.autoplayNextEpisode && latestHasPlayableNextEpisode) {
                    nextEpisodeCountdown = 5
                }
            }
        )
    }
    val uiState by controller.uiState.collectAsStateWithLifecycle()

    val orientationHost = LocalOrientationController.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var forcedLandscape by remember { mutableStateOf(true) }

    LaunchedEffect(request.progressKey, request.stream.url) {
        nextEpisodeCountdown = null
        forcedLandscape = true
        orientationHost.onWatchPlayerActiveChanged(true)
        if (!orientationHost.isInPipModeNow()) {
            orientationHost.requestWatchMovieLandscape("watch_episode_switch_enter")
            applyImmersiveFullscreen(activity?.window, view, enabled = true)
        }
        controller.load(request, autoPlay = true)
    }

    LaunchedEffect(uiState.isPlaying) {
        onPlayingChanged(uiState.isPlaying)
    }

    LaunchedEffect(nextEpisodeCountdown) {
        val sec = nextEpisodeCountdown ?: return@LaunchedEffect
        if (sec <= 0) {
            nextEpisodeCountdown = null
            onNextEpisode()
        } else {
            delay(1000L)
            nextEpisodeCountdown = sec - 1
        }
    }

    LaunchedEffect(uiState.isEnded, nextEpisodeCountdown) {
        if (uiState.isEnded && nextEpisodeCountdown == null) {
            com.example.core.FullscreenBrightnessHelper.restoreImmediately(activity?.window, brightnessTracker)
            forcedLandscape = false
            orientationHost.releaseWatchMovieOrientation(
                reason = "watch_video_ended",
                immediateDefault = false
            )
        }
    }

    val keepScreenAwake = shouldKeepScreenAwake(
        isPlaying = uiState.isPlaying,
        isBuffering = uiState.isBuffering,
        isRecovering = uiState.isRecovering,
        isSwitchingEpisode = isSwitchingEpisode,
        isEnded = uiState.isEnded,
        hasError = uiState.errorMessage != null
    )
    val latestKeepScreenAwake by rememberUpdatedState(keepScreenAwake)

    LaunchedEffect(keepScreenAwake, activity, view) {
        view.keepScreenOn = keepScreenAwake
        val win = activity?.window
        if (keepScreenAwake) {
            win?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            win?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    DisposableEffect(activity, lifecycleOwner, orientationHost) {
        val window = activity?.window
        val previousCutoutMode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window?.attributes?.layoutInDisplayCutoutMode
        } else {
            null
        }
        val previousColorMode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            window?.colorMode
        } else {
            null
        }
        applyHdrWindowColorMode(window, view, enabled = true)
        if (!orientationHost.isInPipModeNow()) {
            applyImmersiveFullscreen(window, view, enabled = true)
        }
        orientationHost.onWatchPlayerActiveChanged(true)
        if (forcedLandscape && !orientationHost.isInPipModeNow()) {
            orientationHost.requestWatchMovieLandscape("watch_player_enter")
        }

        val focusListener = ViewTreeObserver.OnWindowFocusChangeListener { hasFocus ->
            if (hasFocus && !orientationHost.isInPipModeNow()) {
                applyImmersiveFullscreen(window, view, enabled = true)
                applyHdrWindowColorMode(window, view, enabled = true)
            }
        }
        view.viewTreeObserver.addOnWindowFocusChangeListener(focusListener)

        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> {
                    com.example.core.FullscreenBrightnessHelper.restoreImmediately(activity?.window, brightnessTracker)
                    applyHdrWindowColorMode(window, view, enabled = false, restoreColorMode = previousColorMode)
                    view.keepScreenOn = false
                    activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    orientationHost.releaseWatchMovieOrientation(
                        reason = "watch_lifecycle_${event.name.lowercase()}",
                        immediateDefault = true
                    )
                }
                Lifecycle.Event.ON_RESUME -> {
                    val awake = latestKeepScreenAwake
                    view.keepScreenOn = awake
                    if (awake) {
                        activity?.window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    } else {
                        activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    }
                    applyHdrWindowColorMode(window, view, enabled = true)
                    if (!orientationHost.isInPipModeNow()) {
                        applyImmersiveFullscreen(window, view, enabled = true)
                    }
                    orientationHost.onWatchPlayerActiveChanged(true)
                    if (forcedLandscape && !orientationHost.isInPipModeNow()) {
                        orientationHost.requestWatchMovieLandscape("watch_lifecycle_resume")
                    } else {
                        orientationHost.releaseWatchMovieOrientation(
                            reason = "watch_lifecycle_resume_unlocked",
                            immediateDefault = true
                        )
                    }
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)

        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            if (view.viewTreeObserver.isAlive) {
                view.viewTreeObserver.removeOnWindowFocusChangeListener(focusListener)
            }
            com.example.core.FullscreenBrightnessHelper.restoreImmediately(window, brightnessTracker)
            applyHdrWindowColorMode(window, view, enabled = false, restoreColorMode = previousColorMode)
            view.keepScreenOn = false
            activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            applyImmersiveFullscreen(
                window = window,
                view = view,
                enabled = false,
                restoreCutoutMode = previousCutoutMode
            )
            orientationHost.onWatchPlayerActiveChanged(false)
            onPlayingChanged(false)
            controller.release()
        }
    }

    var controlsVisible by remember { mutableStateOf(true) }
    var controlsLocked by remember { mutableStateOf(false) }
    var activeSheet by remember { mutableStateOf(PlayerSheet.NONE) }
    var zoomMode by remember { mutableStateOf(false) }
    var gestureHud by remember { mutableStateOf<Pair<String, Float>?>(null) }
    var seekPulseText by remember { mutableStateOf<String?>(null) }
    var isScrubbing by remember { mutableStateOf(false) }
    var scrubPositionMs by remember { mutableFloatStateOf(0f) }
    var brightnessFraction by remember {
        mutableFloatStateOf(
            activity?.window?.attributes?.screenBrightness?.takeIf { it > 0f } ?: 0.55f
        )
    }
    var autoHideTick by remember { mutableIntStateOf(0) }

    LaunchedEffect(controlsVisible, uiState.isPlaying, activeSheet, isScrubbing, autoHideTick) {
        if (controlsVisible && uiState.isPlaying && activeSheet == PlayerSheet.NONE && !isScrubbing) {
            delay(4000L)
            controlsVisible = false
        }
    }
    LaunchedEffect(gestureHud) {
        if (gestureHud != null) {
            delay(900L)
            gestureHud = null
        }
    }
    LaunchedEffect(seekPulseText) {
        if (seekPulseText != null) {
            delay(700L)
            seekPulseText = null
        }
    }

    BackHandler {
        when {
            activeSheet != PlayerSheet.NONE -> activeSheet = PlayerSheet.NONE
            controlsLocked -> controlsLocked = false
            else -> {
                com.example.core.FullscreenBrightnessHelper.restoreImmediately(activity?.window, brightnessTracker)
                orientationHost.onWatchPlayerActiveChanged(false)
                onExit()
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .testTag("watch_player_root")
    ) {
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    player = controller.exoPlayer
                    useController = false
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                    resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                    setKeepContentOnPlayerReset(true)
                }
            },
            update = { pv ->
                pv.resizeMode = if (zoomMode) {
                    AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                } else {
                    AspectRatioFrameLayout.RESIZE_MODE_FIT
                }
                pv.subtitleView?.let { subView ->
                    val bgAlpha = (prefs.subtitleBgOpacity * 255).roundToInt().coerceIn(0, 255)
                    val bgColor = AndroidColor.argb(bgAlpha, 0, 0, 0)
                    subView.setStyle(
                        CaptionStyleCompat(
                            prefs.subtitleTextColorArgb.toInt(),
                            bgColor,
                            AndroidColor.TRANSPARENT,
                            CaptionStyleCompat.EDGE_TYPE_OUTLINE,
                            AndroidColor.BLACK,
                            null
                        )
                    )
                    subView.setFixedTextSize(TypedValue.COMPLEX_UNIT_SP, prefs.subtitleFontSizeSp)
                }
            },
            modifier = Modifier.fillMaxSize()
        )

        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(controlsLocked) {
                    detectTapGestures(
                        onTap = {
                            controlsVisible = !controlsVisible
                            autoHideTick++
                        },
                        onDoubleTap = { offset ->
                            if (controlsLocked) return@detectTapGestures
                            val isLeft = offset.x < size.width / 2f
                            if (isLeft) {
                                controller.seekBy(-WatchPlayerController.SEEK_STEP_MS)
                                seekPulseText = "-10s"
                            } else {
                                controller.seekBy(WatchPlayerController.SEEK_STEP_MS)
                                seekPulseText = "+10s"
                            }
                            autoHideTick++
                        }
                    )
                }
                .pointerInput(controlsLocked) {
                    var isLeftSide = true
                    var startVolFraction = 0.5f
                    var dragAccum = 0f
                    detectVerticalDragGestures(
                        onDragStart = { offset ->
                            if (controlsLocked) return@detectVerticalDragGestures
                            isLeftSide = offset.x < size.width / 2f
                            dragAccum = 0f
                            val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                            startVolFraction = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / maxVol
                        },
                        onVerticalDrag = { _, dragAmount ->
                            if (controlsLocked) return@detectVerticalDragGestures
                            dragAccum -= dragAmount / size.height.coerceAtLeast(1)
                            if (isLeftSide) {
                                val next = (brightnessFraction + (-dragAmount / size.height.coerceAtLeast(1)) * 1.4f)
                                    .coerceIn(0.05f, 1f)
                                brightnessFraction = next
                                com.example.core.FullscreenBrightnessHelper.captureAndApply(
                                    window = activity?.window,
                                    tracker = brightnessTracker,
                                    targetBrightness = next
                                )
                                gestureHud = "Brightness" to next
                            } else {
                                val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                                val next = (startVolFraction + dragAccum * 1.4f).coerceIn(0f, 1f)
                                audioManager.setStreamVolume(
                                    AudioManager.STREAM_MUSIC,
                                    (next * maxVol).roundToInt(),
                                    0
                                )
                                gestureHud = "Volume" to next
                            }
                        }
                    )
                }
        )

        if (isSwitchingEpisode || uiState.isBuffering || uiState.isRecovering) {
            Column(
                modifier = Modifier.align(Alignment.Center),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                CircularProgressIndicator(
                    color = WatchColors.AccentRed,
                    strokeWidth = 3.dp,
                    modifier = Modifier.size(44.dp)
                )
                if (isSwitchingEpisode) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Loading episode...",
                        color = Color.White,
                        style = MaterialTheme.typography.labelMedium
                    )
                } else if (uiState.isRecovering) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Recovering stream (${uiState.recoveryAttempt}/3)...",
                        color = Color.White,
                        style = MaterialTheme.typography.labelMedium
                    )
                }
            }
        }

        uiState.errorMessage?.let { msg ->
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = WatchColors.SurfaceElevated.copy(alpha = 0.94f),
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(horizontal = 32.dp)
                    .border(1.dp, WatchColors.AccentRed.copy(alpha = 0.6f), RoundedCornerShape(16.dp))
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text("Playback error", color = Color.White, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(msg, color = WatchColors.TextSecondary, style = MaterialTheme.typography.bodySmall)
                    Spacer(modifier = Modifier.height(14.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedButton(onClick = onExit) { Text("Back", color = Color.White) }
                        Button(
                            onClick = { controller.retryFromCurrentPosition() },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = WatchColors.AccentRed,
                                contentColor = Color.White
                            )
                        ) {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Retry")
                        }
                    }
                }
            }
        }

        gestureHud?.let { (label, fraction) ->
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = Color.Black.copy(alpha = 0.72f),
                modifier = Modifier.align(Alignment.Center)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = if (label == "Brightness") Icons.Rounded.Brightness6 else Icons.AutoMirrored.Rounded.VolumeUp,
                        contentDescription = label,
                        tint = Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                    LinearProgressIndicator(
                        progress = { fraction },
                        color = WatchColors.AccentRed,
                        trackColor = Color.White.copy(alpha = 0.25f),
                        modifier = Modifier
                            .width(120.dp)
                            .height(5.dp)
                            .clip(RoundedCornerShape(3.dp))
                    )
                    Text("${(fraction * 100).roundToInt()}%", color = Color.White, style = MaterialTheme.typography.labelMedium)
                }
            }
        }

        seekPulseText?.let { text ->
            Surface(
                shape = RoundedCornerShape(50),
                color = Color.Black.copy(alpha = 0.72f),
                modifier = Modifier
                    .align(if (text.startsWith("-")) Alignment.CenterStart else Alignment.CenterEnd)
                    .padding(horizontal = 42.dp)
            ) {
                Text(
                    text = text,
                    color = Color.White,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp)
                )
            }
        }

        val activeSkip = uiState.activeSkipSegment
        AnimatedVisibility(
            visible = activeSkip != null && !controlsLocked,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .navigationBarsPadding()
                .padding(end = 24.dp, bottom = if (controlsVisible) 118.dp else 32.dp)
        ) {
            if (activeSkip != null) {
                OutlinedButton(
                    onClick = { controller.skipActiveSegment() },
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = Color.Black.copy(alpha = 0.78f),
                        contentColor = Color.White
                    ),
                    border = BorderStroke(1.5.dp, Color.White),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("watch_skip_segment_button")
                ) {
                    Text(activeSkip.type.buttonLabel, fontWeight = FontWeight.Bold)
                }
            }
        }

        val showLast60NextBtn = shouldShowNextEpisodeButton(
            positionMs = uiState.positionMs,
            durationMs = uiState.durationMs,
            hasNextEpisode = hasNextEpisode && nextEpisodePair != null,
            isEnded = uiState.isEnded,
            controlsLocked = controlsLocked
        )
        val nextBottomOffset = when {
            controlsVisible && activeSkip != null -> 174.dp
            controlsVisible -> 118.dp
            activeSkip != null -> 88.dp
            else -> 28.dp
        }
        val triggerNextEpisodeFromOverlay = {
            nextEpisodeCountdown = null
            activeSheet = PlayerSheet.NONE
            val pair = nextEpisodePair
            if (pair != null) {
                onSelectEpisode(pair.first, pair.second)
            } else {
                onNextEpisode()
            }
        }

        AnimatedVisibility(
            visible = nextEpisodeCountdown != null || showLast60NextBtn,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .navigationBarsPadding()
                .displayCutoutPadding()
                .padding(end = 24.dp, bottom = nextBottomOffset)
        ) {
            val countdownSecs = nextEpisodeCountdown
            if (countdownSecs != null) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = WatchColors.SurfaceElevated.copy(alpha = 0.95f),
                    border = BorderStroke(1.dp, WatchColors.Outline),
                    modifier = Modifier.testTag("watch_next_episode_countdown")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Column(modifier = Modifier.widthIn(max = 190.dp)) {
                            Text(
                                text = nextEpisodePair?.second?.let { "Up next: ${it.codeLabel} in ${countdownSecs}s" }
                                    ?: "Next episode in ${countdownSecs}s",
                                color = Color.White,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = nextEpisodePair?.second?.title?.ifBlank { "Tap Play now or Cancel" }
                                    ?: "Tap Play now or Cancel",
                                color = WatchColors.TextSecondary,
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        OutlinedButton(
                            onClick = { nextEpisodeCountdown = null },
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Text("Cancel", color = Color.White)
                        }
                        Button(
                            onClick = triggerNextEpisodeFromOverlay,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color.White,
                                contentColor = Color.Black
                            ),
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Next Ep", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            } else if (nextEpisodePair != null) {
                Surface(
                    onClick = triggerNextEpisodeFromOverlay,
                    shape = RoundedCornerShape(10.dp),
                    color = Color.White,
                    shadowElevation = 6.dp,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("watch_netflix_next_episode_button")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.SkipNext,
                            contentDescription = "Next Episode",
                            tint = Color.Black,
                            modifier = Modifier.size(22.dp)
                        )
                        Column(modifier = Modifier.widthIn(max = 180.dp)) {
                            Text(
                                text = "Next Episode",
                                color = Color.Black,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.ExtraBold,
                                maxLines = 1
                            )
                            Text(
                                text = buildString {
                                    append(nextEpisodePair.second.codeLabel)
                                    if (nextEpisodePair.second.title.isNotBlank()) {
                                        append(" \u00B7 ")
                                        append(nextEpisodePair.second.title)
                                    }
                                },
                                color = Color.Black.copy(alpha = 0.72f),
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = controlsVisible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0f to Color.Black.copy(alpha = 0.72f),
                            0.35f to Color.Black.copy(alpha = 0.25f),
                            0.65f to Color.Black.copy(alpha = 0.25f),
                            1f to Color.Black.copy(alpha = 0.85f)
                        )
                    )
            ) {
                if (controlsLocked) {
                    IconButton(
                        onClick = { controlsLocked = false },
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .statusBarsPadding()
                            .padding(16.dp)
                            .size(52.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.65f))
                            .testTag("watch_unlock_controls_button")
                    ) {
                        Icon(Icons.Rounded.LockOpen, contentDescription = "Unlock controls", tint = Color.White)
                    }
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .align(Alignment.TopCenter)
                            .statusBarsPadding()
                            .displayCutoutPadding()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = {
                                com.example.core.FullscreenBrightnessHelper.restoreImmediately(activity?.window, brightnessTracker)
                                onExit()
                            },
                            modifier = Modifier.testTag("watch_player_back_button")
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = Color.White)
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = request.item.title,
                                color = Color.White,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            val subLine = buildList {
                                if (request.isOfflineLocal) add("Offline")
                                request.episode?.let { add("${it.codeLabel} \u00B7 ${it.title}") } ?: run {
                                    if (request.stream.qualityLabel.isNotBlank()) add(request.stream.qualityLabel)
                                    if (request.item.language.isNotBlank()) add(request.item.language)
                                }
                            }.joinToString(" \u00B7 ")
                            if (subLine.isNotBlank()) {
                                Text(
                                    text = subLine,
                                    color = WatchColors.TextSecondary,
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        if (onOpenDetails != null) {
                            IconButton(
                                onClick = {
                                    orientationHost.onWatchPlayerActiveChanged(false)
                                    onOpenDetails()
                                },
                                modifier = Modifier.testTag("watch_player_details_button")
                            ) {
                                Icon(Icons.Rounded.Info, contentDescription = "Details", tint = Color.White)
                            }
                        }
                        IconButton(
                            onClick = {
                                forcedLandscape = !forcedLandscape
                                if (forcedLandscape) {
                                    orientationHost.requestWatchMovieLandscape("user_toggle_landscape")
                                } else {
                                    orientationHost.releaseWatchMovieOrientation(
                                        reason = "user_toggle_portrait",
                                        immediateDefault = false
                                    )
                                }
                            },
                            modifier = Modifier.testTag("watch_player_orientation_button")
                        ) {
                            Icon(Icons.Rounded.ScreenRotation, contentDescription = "Toggle orientation", tint = Color.White)
                        }
                        IconButton(
                            onClick = {
                                com.example.core.FullscreenBrightnessHelper.restoreImmediately(activity?.window, brightnessTracker)
                                orientationHost.releaseWatchMovieOrientation(
                                    reason = "user_pip_button",
                                    immediateDefault = true
                                )
                                onRequestPip()
                            },
                            modifier = Modifier.testTag("watch_player_pip_button")
                        ) {
                            Icon(Icons.Rounded.PictureInPictureAlt, contentDescription = "Picture in picture", tint = Color.White)
                        }
                        IconButton(
                            onClick = { controlsLocked = true },
                            modifier = Modifier.testTag("watch_lock_controls_button")
                        ) {
                            Icon(Icons.Rounded.Lock, contentDescription = "Lock controls", tint = Color.White)
                        }
                    }

                    Row(
                        modifier = Modifier.align(Alignment.Center),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(32.dp)
                    ) {
                        IconButton(
                            onClick = {
                                controller.seekBy(-WatchPlayerController.SEEK_STEP_MS)
                                autoHideTick++
                            },
                            modifier = Modifier
                                .size(56.dp)
                                .testTag("watch_player_rew_10")
                        ) {
                            Icon(Icons.Rounded.Replay10, contentDescription = "Rewind 10 seconds", tint = Color.White, modifier = Modifier.size(36.dp))
                        }

                        Surface(
                            onClick = {
                                controller.togglePlayPause()
                                autoHideTick++
                            },
                            shape = CircleShape,
                            color = WatchColors.AccentRed.copy(alpha = 0.92f),
                            modifier = Modifier
                                .size(68.dp)
                                .testTag("watch_player_play_pause")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = if (uiState.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                    contentDescription = if (uiState.isPlaying) "Pause" else "Play",
                                    tint = Color.White,
                                    modifier = Modifier.size(40.dp)
                                )
                            }
                        }

                        IconButton(
                            onClick = {
                                controller.seekBy(WatchPlayerController.SEEK_STEP_MS)
                                autoHideTick++
                            },
                            modifier = Modifier
                                .size(56.dp)
                                .testTag("watch_player_fwd_10")
                        ) {
                            Icon(Icons.Rounded.Forward10, contentDescription = "Forward 10 seconds", tint = Color.White, modifier = Modifier.size(36.dp))
                        }
                    }

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .align(Alignment.BottomCenter)
                            .navigationBarsPadding()
                            .displayCutoutPadding()
                            .padding(horizontal = 16.dp, vertical = 10.dp)
                    ) {
                        val displayPos = if (isScrubbing) scrubPositionMs.toLong() else uiState.positionMs
                        val dur = uiState.durationMs.coerceAtLeast(1L)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = WatchLanguageUtils.formatDuration(displayPos),
                                color = Color.White,
                                style = MaterialTheme.typography.labelSmall
                            )
                            Slider(
                                value = displayPos.toFloat().coerceIn(0f, dur.toFloat()),
                                onValueChange = {
                                    isScrubbing = true
                                    scrubPositionMs = it
                                },
                                onValueChangeFinished = {
                                    controller.seekTo(scrubPositionMs.toLong())
                                    isScrubbing = false
                                    autoHideTick++
                                },
                                valueRange = 0f..dur.toFloat(),
                                colors = SliderDefaults.colors(
                                    thumbColor = WatchColors.AccentRed,
                                    activeTrackColor = WatchColors.AccentRed,
                                    inactiveTrackColor = Color.White.copy(alpha = 0.28f)
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(horizontal = 8.dp)
                                    .testTag("watch_player_seek_slider")
                            )
                            Text(
                                text = WatchLanguageUtils.formatDuration(uiState.durationMs),
                                color = WatchColors.TextSecondary,
                                style = MaterialTheme.typography.labelSmall
                            )
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (hasEpisodesList) {
                                    PlayerActionChip(
                                        icon = Icons.Rounded.VideoLibrary,
                                        label = "Episodes",
                                        onClick = { activeSheet = PlayerSheet.EPISODES },
                                        testTag = "watch_player_episodes_button"
                                    )
                                }
                                if (hasPreviousEpisode) {
                                    PlayerActionChip(
                                        icon = Icons.Rounded.SkipPrevious,
                                        label = "Prev",
                                        onClick = onPreviousEpisode,
                                        testTag = "watch_player_prev_episode_button"
                                    )
                                }
                                if (hasNextEpisode) {
                                    PlayerActionChip(
                                        icon = Icons.Rounded.SkipNext,
                                        label = "Next",
                                        onClick = onNextEpisode,
                                        testTag = "watch_player_next_episode_button"
                                    )
                                }
                                if (hasEpisodesList) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.padding(start = 6.dp)
                                    ) {
                                        Text("Autoplay", color = WatchColors.TextSecondary, style = MaterialTheme.typography.labelSmall)
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Switch(
                                            checked = prefs.autoplayNextEpisode,
                                            onCheckedChange = onUpdateAutoplay,
                                            modifier = Modifier.testTag("watch_player_autoplay_switch")
                                        )
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.width(12.dp))

                            Row(
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                PlayerActionChip(
                                    icon = Icons.Rounded.Speed,
                                    label = "${uiState.playbackSpeed}x",
                                    onClick = { activeSheet = PlayerSheet.SPEED },
                                    testTag = "watch_player_speed_button"
                                )
                                val qualityChipLabel = when {
                                    uiState.selectedQualityHeight > 0 && uiState.activeVideoLabel.isNotBlank() -> uiState.activeVideoLabel
                                    uiState.selectedQualityHeight > 0 -> "${uiState.selectedQualityHeight}p"
                                    uiState.isHdrActive && uiState.activeVideoLabel.isNotBlank() -> uiState.activeVideoLabel
                                    else -> "Original"
                                }
                                PlayerActionChip(
                                    icon = Icons.Rounded.HighQuality,
                                    label = qualityChipLabel,
                                    onClick = { activeSheet = PlayerSheet.QUALITY },
                                    testTag = "watch_player_quality_button"
                                )
                                val multiAudioCount = uiState.audioTracks.size
                                PlayerActionChip(
                                    icon = if (multiAudioCount > 1) Icons.Rounded.Audiotrack else Icons.Rounded.Subtitles,
                                    label = if (multiAudioCount > 1) "Audio ($multiAudioCount)" else "Audio/Subs",
                                    onClick = { activeSheet = PlayerSheet.AUDIO_SUB },
                                    testTag = "watch_player_audio_sub_button"
                                )
                                PlayerActionChip(
                                    icon = Icons.Rounded.AspectRatio,
                                    label = if (zoomMode) "Fill" else "Fit",
                                    onClick = { zoomMode = !zoomMode },
                                    testTag = "watch_player_aspect_button"
                                )
                            }
                        }
                    }
                }
            }
        }

        if (activeSheet != PlayerSheet.NONE) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.62f))
                    .clickable { activeSheet = PlayerSheet.NONE }
            ) {
                Surface(
                    shape = RoundedCornerShape(topStart = 20.dp, bottomStart = 20.dp),
                    color = WatchColors.SurfaceElevated,
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .fillMaxHeight()
                        .fillMaxWidth(0.92f)
                        .widthIn(max = if (activeSheet == PlayerSheet.EPISODES) 400.dp else 340.dp)
                        .clickable(enabled = false) {}
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(18.dp)
                            .navigationBarsPadding()
                            .statusBarsPadding()
                            .displayCutoutPadding()
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = when (activeSheet) {
                                    PlayerSheet.AUDIO_SUB -> "Audio & Subtitles"
                                    PlayerSheet.QUALITY -> "Video Quality"
                                    PlayerSheet.SPEED -> "Playback Speed"
                                    PlayerSheet.EPISODES -> "Episodes"
                                    PlayerSheet.NONE -> ""
                                },
                                color = Color.White,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            IconButton(onClick = { activeSheet = PlayerSheet.NONE }) {
                                Icon(Icons.Rounded.Close, contentDescription = "Close", tint = Color.White)
                            }
                        }
                        HorizontalDivider(color = WatchColors.Outline)
                        Spacer(modifier = Modifier.height(10.dp))

                        when (activeSheet) {
                            PlayerSheet.QUALITY -> {
                                SheetSelectableRow(
                                    title = "Original / Best (Auto)",
                                    subtitle = if (uiState.isHdrActive && uiState.activeVideoLabel.isNotBlank()) {
                                        "Playing ${uiState.activeVideoLabel} with HDR"
                                    } else {
                                        "Highest available resolution, bitrate, and HDR"
                                    },
                                    selected = uiState.selectedQualityHeight == 0 && uiState.selectedQualityKey.isBlank(),
                                    onClick = {
                                        controller.selectVideoQualityOption(null)
                                        onUpdateQualityHeight(0)
                                        activeSheet = PlayerSheet.NONE
                                    }
                                )
                                if (uiState.videoQualities.isEmpty()) {
                                    Text(
                                        "No alternate video tracks reported by this stream.",
                                        color = WatchColors.TextSecondary,
                                        style = MaterialTheme.typography.bodySmall,
                                        modifier = Modifier.padding(top = 8.dp)
                                    )
                                } else {
                                    uiState.videoQualities.forEach { q ->
                                        val isRowSelected = if (uiState.selectedQualityKey.isNotBlank()) {
                                            uiState.selectedQualityKey == q.optionKey
                                        } else {
                                            uiState.selectedQualityHeight == q.heightPx && q.isSelected
                                        }
                                        SheetSelectableRow(
                                            title = q.label,
                                            subtitle = q.detail,
                                            selected = isRowSelected,
                                            onClick = {
                                                controller.selectVideoQualityOption(q)
                                                onUpdateQualityHeight(q.heightPx)
                                                activeSheet = PlayerSheet.NONE
                                            }
                                        )
                                    }
                                }
                            }
                            PlayerSheet.SPEED -> {
                                listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f).forEach { spd ->
                                    SheetSelectableRow(
                                        title = if (spd == 1.0f) "1.0x (Normal)" else "${spd}x",
                                        subtitle = "",
                                        selected = abs(uiState.playbackSpeed - spd) < 0.01f,
                                        onClick = {
                                            controller.setPlaybackSpeed(spd)
                                            onUpdateSpeed(spd)
                                            activeSheet = PlayerSheet.NONE
                                        }
                                    )
                                }
                            }
                            PlayerSheet.AUDIO_SUB -> {
                                val audioHeader = if (uiState.audioTracks.size > 1) {
                                    "Audio Tracks (${uiState.audioTracks.size})"
                                } else {
                                    "Audio Tracks"
                                }
                                Text(audioHeader, color = WatchColors.AccentRed, style = MaterialTheme.typography.labelLarge)
                                Spacer(modifier = Modifier.height(6.dp))
                                if (uiState.audioTracks.isEmpty()) {
                                    Text(
                                        "Default stream audio track is active.",
                                        color = WatchColors.TextSecondary,
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                } else {
                                    uiState.audioTracks.forEach { track ->
                                        SheetSelectableRow(
                                            title = track.label,
                                            subtitle = track.detail,
                                            selected = track.isSelected,
                                            onClick = {
                                                controller.selectAudioTrack(track)
                                                if (track.languageCode.isNotBlank()) {
                                                    onUpdateAudioLang(track.languageCode)
                                                }
                                            }
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.height(14.dp))
                                HorizontalDivider(color = WatchColors.Outline)
                                Spacer(modifier = Modifier.height(10.dp))

                                Text("Subtitles", color = WatchColors.AccentRed, style = MaterialTheme.typography.labelLarge)
                                Spacer(modifier = Modifier.height(6.dp))
                                SheetSelectableRow(
                                    title = "Off",
                                    subtitle = "Hide captions",
                                    selected = uiState.subtitlesDisabled,
                                    onClick = {
                                        controller.selectSubtitleTrack(null)
                                        onUpdateSubtitleLang("", false)
                                    }
                                )
                                uiState.subtitleTracks.forEach { sub ->
                                    SheetSelectableRow(
                                        title = sub.label,
                                        subtitle = WatchLanguageUtils.displayName(sub.languageCode),
                                        selected = !uiState.subtitlesDisabled && sub.isSelected,
                                        onClick = {
                                            controller.selectSubtitleTrack(sub)
                                            onUpdateSubtitleLang(sub.languageCode, true)
                                        }
                                    )
                                }

                                Spacer(modifier = Modifier.height(14.dp))
                                HorizontalDivider(color = WatchColors.Outline)
                                Spacer(modifier = Modifier.height(10.dp))

                                Text("Subtitle Style", color = WatchColors.AccentRed, style = MaterialTheme.typography.labelLarge)
                                Spacer(modifier = Modifier.height(6.dp))
                                Text("Size: ${prefs.subtitleFontSizeSp.roundToInt()}sp", color = Color.White, style = MaterialTheme.typography.labelSmall)
                                Slider(
                                    value = prefs.subtitleFontSizeSp,
                                    onValueChange = { onUpdateSubtitleStyle(it, prefs.subtitleBgOpacity, prefs.subtitleTextColorArgb) },
                                    valueRange = 12f..28f,
                                    colors = SliderDefaults.colors(thumbColor = WatchColors.AccentRed, activeTrackColor = WatchColors.AccentRed)
                                )
                                Text("Background opacity: ${(prefs.subtitleBgOpacity * 100).roundToInt()}%", color = Color.White, style = MaterialTheme.typography.labelSmall)
                                Slider(
                                    value = prefs.subtitleBgOpacity,
                                    onValueChange = { onUpdateSubtitleStyle(prefs.subtitleFontSizeSp, it, prefs.subtitleTextColorArgb) },
                                    valueRange = 0f..1f,
                                    colors = SliderDefaults.colors(thumbColor = WatchColors.AccentRed, activeTrackColor = WatchColors.AccentRed)
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    listOf(
                                        "White" to 0xFFFFFFFFL,
                                        "Yellow" to 0xFFFFEB3BL,
                                        "Cyan" to 0xFF80DEEAL
                                    ).forEach { (label, argb) ->
                                        FilterChip(
                                            selected = prefs.subtitleTextColorArgb == argb,
                                            onClick = { onUpdateSubtitleStyle(prefs.subtitleFontSizeSp, prefs.subtitleBgOpacity, argb) },
                                            label = { Text(label) },
                                            colors = FilterChipDefaults.filterChipColors(
                                                selectedContainerColor = WatchColors.AccentRed,
                                                selectedLabelColor = Color.White
                                            ),
                                            modifier = Modifier.heightIn(min = 48.dp)
                                        )
                                    }
                                }
                            }
                            PlayerSheet.EPISODES -> {
                                PlayerEpisodesSheetContent(
                                    itemId = request.item.id,
                                    fallbackPosterUrl = request.item.posterUrl,
                                    seasons = availableSeasons,
                                    currentEpisode = request.episode,
                                    progressMap = episodeProgressMap,
                                    onSelectEpisode = { season, episode ->
                                        onSelectEpisode(season, episode)
                                        activeSheet = PlayerSheet.NONE
                                    }
                                )
                            }
                            PlayerSheet.NONE -> Unit
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PlayerEpisodesSheetContent(
    itemId: String,
    fallbackPosterUrl: String,
    seasons: List<WatchSeason>,
    currentEpisode: WatchEpisode?,
    progressMap: Map<String, MovieProgressEntity>,
    onSelectEpisode: (WatchSeason, WatchEpisode) -> Unit
) {
    val context = LocalContext.current
    var selectedSeasonNumber by remember(seasons, currentEpisode?.seasonNumber) {
        mutableIntStateOf(
            currentEpisode?.seasonNumber?.takeIf { sn -> seasons.any { it.seasonNumber == sn } }
                ?: seasons.firstOrNull()?.seasonNumber
                ?: 1
        )
    }
    val activeSeason = seasons.firstOrNull { it.seasonNumber == selectedSeasonNumber } ?: seasons.firstOrNull()

    if (seasons.size > 1) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(bottom = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            seasons.forEach { season ->
                val isSelected = season.seasonNumber == selectedSeasonNumber
                FilterChip(
                    selected = isSelected,
                    onClick = { selectedSeasonNumber = season.seasonNumber },
                    label = { Text(season.title.ifBlank { "Season ${season.seasonNumber}" }) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = WatchColors.AccentRed,
                        selectedLabelColor = Color.White,
                        containerColor = WatchColors.SurfaceCard,
                        labelColor = WatchColors.TextSecondary
                    ),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("watch_player_season_chip_${season.seasonNumber}")
                )
            }
        }
    }

    if (activeSeason == null || activeSeason.episodes.isEmpty()) {
        Text(
            text = "No episodes available for this season.",
            color = WatchColors.TextSecondary,
            style = MaterialTheme.typography.bodySmall
        )
        return
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        activeSeason.episodes.forEach { ep ->
            val isPlayingNow = currentEpisode != null &&
                currentEpisode.seasonNumber == ep.seasonNumber &&
                currentEpisode.episodeNumber == ep.episodeNumber
            val hasDirectStream = ep.streams.any {
                it.kind == StreamKind.DIRECT_PLAYABLE && SafeUrlValidator.isSafeHttpsUrl(it.url)
            }
            val hasAnyCandidate = hasDirectStream ||
                ep.streams.any { SafeUrlValidator.isSafeHttpsUrl(it.url) } ||
                SafeUrlValidator.isSafeHttpsUrl(ep.episodeUrl)
            val progressKey = WatchPlaybackRequest.buildEpisodeProgressKey(itemId, ep.seasonNumber, ep.episodeNumber)
            val progress = progressMap[progressKey]
            val fraction = if (progress != null && progress.durationMs > 0L) {
                WatchLanguageUtils.progressFraction(progress.positionMs, progress.durationMs)
            } else {
                0f
            }
            val thumbUrl = ep.thumbnailUrl.ifBlank { fallbackPosterUrl }

            Surface(
                shape = RoundedCornerShape(12.dp),
                color = if (isPlayingNow) WatchColors.AccentRed.copy(alpha = 0.16f) else WatchColors.SurfaceCard,
                border = BorderStroke(
                    width = if (isPlayingNow) 1.2.dp else 0.8.dp,
                    color = if (isPlayingNow) WatchColors.AccentRed else WatchColors.Outline
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 68.dp)
                    .clickable(enabled = hasAnyCandidate) {
                        onSelectEpisode(activeSeason, ep)
                    }
                    .testTag("watch_player_episode_row_s${ep.seasonNumber}e${ep.episodeNumber}")
            ) {
                Column(modifier = Modifier.padding(8.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .width(92.dp)
                                .height(54.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color.Black),
                            contentAlignment = Alignment.Center
                        ) {
                            if (thumbUrl.isNotBlank()) {
                                SubcomposeAsyncImage(
                                    model = ImageRequest.Builder(context).data(thumbUrl).crossfade(true).build(),
                                    contentDescription = ep.title,
                                    contentScale = ContentScale.Crop,
                                    error = {
                                        Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = Color.White.copy(alpha = 0.7f))
                                    },
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = Color.White.copy(alpha = 0.7f))
                            }
                            if (isPlayingNow) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(Color.Black.copy(alpha = 0.45f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "PLAYING",
                                        color = WatchColors.AccentRedGlow,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Black
                                    )
                                }
                            }
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = ep.codeLabel,
                                    color = if (isPlayingNow) WatchColors.AccentRedGlow else WatchColors.TextSecondary,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                val statusLabel = when {
                                    isPlayingNow -> "Now Playing"
                                    progress?.completed == true -> "Watched"
                                    progress != null && progress.positionMs > 10_000L -> "Resume"
                                    else -> "Ready"
                                }
                                Text(
                                    text = statusLabel,
                                    color = when {
                                        isPlayingNow -> WatchColors.AccentRedGlow
                                        progress?.completed == true -> Color(0xFF7EE787)
                                        else -> WatchColors.TextSecondary
                                    },
                                    style = MaterialTheme.typography.labelSmall
                                )
                                if (ep.durationMs > 0L) {
                                    Text(
                                        text = WatchLanguageUtils.formatDuration(ep.durationMs),
                                        color = WatchColors.TextSecondary,
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                }
                            }
                            Text(
                                text = ep.title.ifBlank { "Episode ${ep.episodeNumber}" },
                                color = Color.White,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = if (isPlayingNow) FontWeight.Bold else FontWeight.Medium,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (hasAnyCandidate) {
                            Icon(
                                imageVector = if (isPlayingNow) Icons.Rounded.Check else Icons.Rounded.PlayArrow,
                                contentDescription = if (isPlayingNow) "Currently playing" else "Play episode",
                                tint = if (isPlayingNow) WatchColors.AccentRed else Color.White,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                    if (fraction > 0.01f) {
                        Spacer(modifier = Modifier.height(6.dp))
                        LinearProgressIndicator(
                            progress = { fraction },
                            color = WatchColors.AccentRed,
                            trackColor = Color.White.copy(alpha = 0.16f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(3.dp)
                                .clip(RoundedCornerShape(2.dp))
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PlayerActionChip(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit,
    testTag: String? = null
) {
    Row(
        modifier = Modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp)
            .let { mod -> if (testTag != null) mod.testTag(testTag) else mod },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Icon(icon, contentDescription = label, tint = Color.White, modifier = Modifier.size(18.dp))
        Text(label, color = Color.White, style = MaterialTheme.typography.labelMedium, maxLines = 1)
    }
}

@Composable
private fun SheetSelectableRow(
    title: String,
    subtitle: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) WatchColors.AccentRed.copy(alpha = 0.16f) else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = if (selected) WatchColors.AccentRed else Color.White,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
            )
            if (subtitle.isNotBlank()) {
                Text(subtitle, color = WatchColors.TextSecondary, style = MaterialTheme.typography.labelSmall)
            }
        }
        if (selected) {
            Icon(Icons.Rounded.Check, contentDescription = "Selected", tint = WatchColors.AccentRed, modifier = Modifier.size(18.dp))
        }
    }
}

internal const val NEXT_EPISODE_WINDOW_MS = 60_000L

internal fun shouldShowNextEpisodeButton(
    positionMs: Long,
    durationMs: Long,
    hasNextEpisode: Boolean,
    isEnded: Boolean,
    controlsLocked: Boolean
): Boolean {
    if (!hasNextEpisode || controlsLocked) return false
    if (isEnded) return true
    if (durationMs <= 0L) return false
    val remainingMs = durationMs - positionMs
    return remainingMs in 0L..NEXT_EPISODE_WINDOW_MS
}
