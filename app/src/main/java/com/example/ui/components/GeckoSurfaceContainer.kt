package com.example.ui.components

import android.content.Context
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.core.BrowserTab
import com.example.core.FullscreenOverlayPlacement
import com.example.core.FullscreenOverlayPolicy
import com.example.core.FullscreenVideoState
import com.example.core.SafeUtils
import com.example.engine.EngineStatus
import com.example.engine.TabSessionManager
import com.example.ui.theme.LumaSpace
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoView
import kotlin.math.abs

/**
 * Keeps a single GeckoView instance mounted across web-tab switches with directional
 * switch transitions, smooth first-paint fade, pull-to-refresh, edge navigation gestures,
 * URL bar overscroll reveal, and YouTube-like fullscreen video controls.
 */
@Composable
fun GeckoSurfaceContainer(
    activeTab: BrowserTab,
    tabSwitchDirection: Int,
    isScrollAtTop: Boolean,
    addressBarVisible: Boolean = true,
    bottomInsetPx: Int = 0,
    engineStatus: EngineStatus,
    isFullscreen: Boolean,
    isInPip: Boolean,
    fullscreenVideoState: FullscreenVideoState = FullscreenVideoState(),
    enhancedVideoPlayerEnabled: Boolean = false,
    surfaceRecoveryToken: Int = 0,
    settingsReady: Boolean,
    sessionManager: TabSessionManager,
    onAttachGeckoView: (GeckoView?) -> Unit,
    onRetryEngine: () -> Unit,
    onGoHome: () -> Unit,
    onReloadTab: () -> Unit,
    onGoBack: () -> Unit,
    onGoForward: () -> Unit,
    onRevealAddressBar: () -> Unit = {},
    onToggleVideoPlayPause: () -> Unit = {},
    onSeekVideoTo: (Double) -> Unit = {},
    onSeekVideoBy: (Double) -> Unit = {},
    onSetVideoRate: (Float) -> Unit = {},
    onSelectVideoQuality: (String) -> Unit = {},
    onPreviousVideo: () -> Unit = {},
    onNextVideo: () -> Unit = {},
    onSetVideoControlsLocked: (Boolean) -> Unit = {},
    onExitFullscreen: () -> Unit,
    modifier: Modifier = Modifier
) {
    val reducedMotion = rememberReducedMotion()
    val haptic = LocalHapticFeedback.current
    var previousTabId by remember { mutableStateOf(activeTab.id) }
    val slideOffsetPx = remember { Animatable(0f) }
    val scaleAnim = remember { Animatable(1f) }
    val alphaAnim = remember { Animatable(1f) }

    var pullProgress by remember(activeTab.id) { mutableFloatStateOf(0f) }
    var edgeDir by remember(activeTab.id) { mutableIntStateOf(0) }
    var edgeProgress by remember(activeTab.id) { mutableFloatStateOf(0f) }

    LaunchedEffect(activeTab.id) {
        if (previousTabId != activeTab.id) {
            previousTabId = activeTab.id
            if (!reducedMotion) {
                val startOffset = when {
                    tabSwitchDirection > 0 -> 96f
                    tabSwitchDirection < 0 -> -96f
                    else -> 0f
                }
                slideOffsetPx.snapTo(startOffset)
                scaleAnim.snapTo(0.965f)
                alphaAnim.snapTo(0.8f)
                slideOffsetPx.animateTo(0f, LumaMotion.spec(false, 220))
                scaleAnim.animateTo(1f, LumaMotion.spec(false, 210))
                alphaAnim.animateTo(1f, LumaMotion.spec(false, 190))
            }
        }
    }

    val showLoadingSkeleton = activeTab.isLoading && !activeTab.hasFirstPaint && !isFullscreen && !isInPip
    val bgArgb = MaterialTheme.colorScheme.background.toArgb()

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        if (engineStatus is EngineStatus.Failed) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(LumaSpace.xxl),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier
                        .widthIn(max = 460.dp)
                        .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(18.dp))
                ) {
                    Column(
                        modifier = Modifier.padding(LumaSpace.xl),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ErrorOutline,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(40.dp)
                        )
                        Spacer(modifier = Modifier.height(LumaSpace.md))
                        Text(
                            text = "Browser engine failed to start",
                            style = MaterialTheme.typography.titleLarge,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(LumaSpace.sm))
                        Text(
                            text = engineStatus.reason,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(LumaSpace.lg))
                        Row(horizontalArrangement = Arrangement.spacedBy(LumaSpace.md)) {
                            OutlinedButton(
                                onClick = onGoHome,
                                modifier = Modifier.minimumInteractiveComponentSize()
                            ) {
                                Icon(Icons.Rounded.Home, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Home")
                            }
                            Button(
                                onClick = onRetryEngine,
                                modifier = Modifier.minimumInteractiveComponentSize()
                            ) {
                                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Retry Engine")
                            }
                        }
                    }
                }
            }
        } else {
            val session: GeckoSession? = remember(activeTab.id, activeTab.hasCrashed, engineStatus, settingsReady, surfaceRecoveryToken) {
                if (settingsReady) sessionManager.getOrCreateSession(activeTab) else null
            }
            var mountedGeckoView by remember { mutableStateOf<GeckoView?>(null) }

            // Cleanly rebind compositor surface after long backgrounding, screen lock, or memory pressure
            // without closing the session or losing tab history/JS state.
            LaunchedEffect(surfaceRecoveryToken) {
                if (surfaceRecoveryToken <= 0) return@LaunchedEffect
                val gv = mountedGeckoView ?: return@LaunchedEffect
                val activeSession = session ?: return@LaunchedEffect
                SafeUtils.safeRun("GeckoSurfaceRecovery") {
                    if (activeSession.isOpen) {
                        gv.coverUntilFirstPaint(bgArgb)
                        gv.releaseSession()
                        gv.setSession(activeSession)
                        activeSession.setActive(true)
                        activeSession.setPriorityHint(GeckoSession.PRIORITY_HIGH)
                        gv.invalidate()
                        gv.requestLayout()
                    }
                }
            }

            // Ensure GeckoView compositor always reflows and clears stale frames/strips on fullscreen enter and exit.
            var wasFullscreen by remember { mutableStateOf(isFullscreen) }
            LaunchedEffect(isFullscreen) {
                val gv = mountedGeckoView
                if (wasFullscreen != isFullscreen && gv != null) {
                    SafeUtils.safeRun("GeckoSurfaceReflow") {
                        gv.post {
                            gv.requestApplyInsets()
                            gv.requestLayout()
                            gv.invalidate()
                        }
                    }
                    kotlinx.coroutines.delay(220L)
                    if (wasFullscreen != isFullscreen) {
                        SafeUtils.safeRun("GeckoSurfaceReflow") {
                            gv.post {
                                gv.requestApplyInsets()
                                gv.requestLayout()
                                gv.invalidate()
                            }
                        }
                    }
                    if (!isFullscreen) {
                        kotlinx.coroutines.delay(280L)
                        if (!isFullscreen) {
                            SafeUtils.safeRun("GeckoSurfaceReflow") {
                                gv.post {
                                    gv.requestApplyInsets()
                                    gv.requestLayout()
                                    gv.invalidate()
                                }
                            }
                        }
                    }
                }
                wasFullscreen = isFullscreen
            }

            AndroidView(
                factory = { ctx ->
                    val host = LumaGeckoTouchHost(ctx).apply {
                        setBackgroundColor(bgArgb)
                    }
                    val gv = GeckoView(ctx).apply {
                        layoutParams = FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT
                        )
                        coverUntilFirstPaint(bgArgb)
                        setDynamicToolbarMaxHeight(0)
                        setVerticalClipping(0)
                    }
                    host.addView(gv)
                    mountedGeckoView = gv
                    onAttachGeckoView(gv)
                    host
                },
                update = { host ->
                    val gv = host.getChildAt(0) as? GeckoView
                    SafeUtils.safeRun("GeckoSurface") {
                        val allowPull = isScrollAtTop &&
                            !isFullscreen &&
                            !activeTab.isLoading &&
                            !com.example.core.YouTubeMusicPolicy.isYouTubeMusicUrl(activeTab.url) &&
                            !com.example.core.PullToRefreshPolicy.isShortsUrl(activeTab.url)
                        host.canPullToRefresh = allowPull
                        host.canEdgeBack = !isFullscreen && activeTab.canGoBack
                        host.canEdgeForward = !isFullscreen && activeTab.canGoForward
                        host.watchForBarReveal = !isFullscreen && !addressBarVisible
                        host.onRevealAddressBar = onRevealAddressBar
                        host.onPullProgress = { p ->
                            if (p >= 1f && pullProgress < 1f) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                            pullProgress = p
                        }
                        host.onTriggerRefresh = onReloadTab
                        host.onEdgeProgress = { dir, p ->
                            if (p >= 1f && edgeProgress < 1f) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                            edgeDir = dir
                            edgeProgress = p
                        }
                        host.onTriggerEdgeNav = { dir ->
                            if (dir < 0) onGoBack() else if (dir > 0) onGoForward()
                        }
                        if (gv != null) {
                            mountedGeckoView = gv
                            // Web viewport bounds are sized directly by Compose padding above the bottom chrome;
                            // keep GeckoView dynamic toolbar clipping at 0 so fixed bottom nav bars (e.g. YouTube)
                            // never render beneath or below the browser URL bar.
                            gv.setDynamicToolbarMaxHeight(0)
                            gv.setVerticalClipping(0)
                            onAttachGeckoView(gv)
                            if (session != null && gv.session !== session) {
                                gv.coverUntilFirstPaint(bgArgb)
                                gv.setSession(session)
                            }
                        }
                    }
                },
                modifier = Modifier
                    .fillMaxSize()
                    .let { if (!isFullscreen && !isInPip) it.statusBarsPadding() else it }
                    .graphicsLayer {
                        translationX = slideOffsetPx.value
                        scaleX = scaleAnim.value
                        scaleY = scaleAnim.value
                        alpha = alphaAnim.value
                    }
            )

            // Theme-matched astronomy loading skeleton shown only before first paint, fading cleanly when content arrives
            AnimatedVisibility(
                visible = showLoadingSkeleton,
                enter = fadeIn(LumaMotion.spec(reducedMotion, 140)),
                exit = fadeOut(LumaMotion.spec(reducedMotion, 200)),
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
            ) {
                AstronomyLoadingOverlay(
                    host = activeTab.host,
                    progress = activeTab.progress,
                    reducedMotion = reducedMotion
                )
            }

            // Custom orbital pull-to-refresh indicator
            val isYtmTab = com.example.core.YouTubeMusicPolicy.isYouTubeMusicUrl(activeTab.url)
            if (!isYtmTab && (pullProgress > 0.05f || (activeTab.isLoading && isScrollAtTop && !isFullscreen))) {
                val displayPull = if (activeTab.isLoading && pullProgress == 0f) 0.85f else pullProgress
                val offsetDp = if (activeTab.isLoading && pullProgress == 0f) 0f else (displayPull * 54f)
                if (pullProgress > 0.05f) {
                    OrbitalPullIndicator(
                        progress = displayPull,
                        reducedMotion = reducedMotion,
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .statusBarsPadding()
                            .graphicsLayer {
                                translationY = offsetDp
                                alpha = (displayPull * 1.4f).coerceIn(0f, 1f)
                            }
                    )
                }
            }

            // Edge back / forward gesture bubble
            if (edgeProgress > 0.08f && edgeDir != 0) {
                Surface(
                    shape = CircleShape,
                    color = if (edgeProgress >= 1f) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
                    shadowElevation = 6.dp,
                    modifier = Modifier
                        .align(if (edgeDir < 0) Alignment.CenterStart else Alignment.CenterEnd)
                        .padding(horizontal = 12.dp)
                        .graphicsLayer {
                            translationX = edgeDir * -1f * ((1f - edgeProgress.coerceAtMost(1f)) * 36f)
                            scaleX = 0.85f + edgeProgress.coerceAtMost(1f) * 0.25f
                            scaleY = 0.85f + edgeProgress.coerceAtMost(1f) * 0.25f
                        }
                ) {
                    Icon(
                        imageVector = if (edgeDir < 0) {
                            Icons.AutoMirrored.Rounded.ArrowBack
                        } else {
                            Icons.AutoMirrored.Rounded.ArrowForward
                        },
                        contentDescription = if (edgeDir < 0) "Back" else "Forward",
                        tint = if (edgeProgress >= 1f) {
                            MaterialTheme.colorScheme.onPrimary
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                        modifier = Modifier
                            .padding(10.dp)
                            .size(22.dp)
                    )
                }
            }

            AnimatedVisibility(
                visible = activeTab.hasCrashed,
                enter = fadeIn(LumaMotion.spec(reducedMotion, 180)) +
                    scaleIn(initialScale = 0.94f, animationSpec = LumaMotion.spec(reducedMotion, 180)),
                exit = fadeOut(LumaMotion.spec(reducedMotion, 140)) +
                    scaleOut(targetScale = 0.94f, animationSpec = LumaMotion.spec(reducedMotion, 140)),
                modifier = Modifier.align(Alignment.Center)
            ) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 6.dp,
                    modifier = Modifier
                        .padding(LumaSpace.xl)
                        .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(18.dp))
                ) {
                    Column(
                        modifier = Modifier.padding(LumaSpace.xl),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text("Tab stopped unexpectedly", style = MaterialTheme.typography.titleLarge)
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "Reload the page to restore your session.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        Button(
                            onClick = onReloadTab,
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Icon(Icons.Rounded.Refresh, contentDescription = null)
                            Spacer(modifier = Modifier.size(8.dp))
                            Text("Reload Tab")
                        }
                    }
                }
            }

            val overlayPlacement = FullscreenOverlayPolicy.resolvePlacement(
                isFullscreen = isFullscreen,
                isInPip = isInPip,
                activeTabUrl = activeTab.url,
                videoState = fullscreenVideoState,
                enhancedVideoPlayerEnabled = enhancedVideoPlayerEnabled
            )
            when (overlayPlacement) {
                FullscreenOverlayPlacement.HIDDEN -> Unit
                FullscreenOverlayPlacement.NATIVE_CONTROLS -> {
                    FullscreenVideoControlsOverlay(
                        state = fullscreenVideoState,
                        onTogglePlayPause = onToggleVideoPlayPause,
                        onSeekTo = onSeekVideoTo,
                        onSeekBy = onSeekVideoBy,
                        onSetPlaybackRate = onSetVideoRate,
                        onSelectQuality = onSelectVideoQuality,
                        onPrevious = onPreviousVideo,
                        onNext = onNextVideo,
                        onSetLocked = onSetVideoControlsLocked,
                        onExitFullscreen = onExitFullscreen,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                FullscreenOverlayPlacement.GENERIC_FALLBACK_TOP_CENTER -> {
                    AnimatedVisibility(
                        visible = true,
                        enter = fadeIn(LumaMotion.spec(reducedMotion, 200)) +
                            scaleIn(initialScale = 0.9f, animationSpec = LumaMotion.spec(reducedMotion, 200)),
                        exit = fadeOut(LumaMotion.spec(reducedMotion, 160)) +
                            scaleOut(targetScale = 0.9f, animationSpec = LumaMotion.spec(reducedMotion, 160)),
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .statusBarsPadding()
                            .displayCutoutPadding()
                            .padding(top = 10.dp)
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = Color.Black.copy(alpha = 0.45f)
                        ) {
                            IconButton(
                                onClick = onExitFullscreen,
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("exit_fullscreen_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.FullscreenExit,
                                    contentDescription = "Exit fullscreen",
                                    tint = Color.White,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OrbitalPullIndicator(
    progress: Float,
    reducedMotion: Boolean,
    modifier: Modifier = Modifier
) {
    val accent = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary
    val spin = if (reducedMotion) {
        0f
    } else {
        val transition = rememberInfiniteTransition(label = "pullOrbit")
        val value by transition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1200, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "pullSpin"
        )
        value
    }

    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 6.dp,
        modifier = modifier
            .size(42.dp)
            .border(
                width = 1.dp,
                color = if (progress >= 1f) accent else MaterialTheme.colorScheme.outline,
                shape = CircleShape
            )
    ) {
        Canvas(modifier = Modifier.fillMaxSize().padding(8.dp)) {
            val sweep = (progress.coerceIn(0.15f, 1f) * 280f)
            val start = spin + (progress * 140f)
            drawArc(
                color = accent,
                startAngle = start,
                sweepAngle = sweep,
                useCenter = false,
                style = Stroke(width = 2.6.dp.toPx(), cap = StrokeCap.Round)
            )
            if (progress >= 0.7f) {
                drawCircle(
                    color = secondary,
                    radius = 2.4.dp.toPx(),
                    center = Offset(size.width / 2f, size.height / 2f)
                )
            }
        }
    }
}

@Composable
private fun AstronomyLoadingOverlay(
    host: String,
    progress: Int,
    reducedMotion: Boolean
) {
    val shimmerAlpha = if (reducedMotion) {
        0.72f
    } else {
        val transition = rememberInfiniteTransition(label = "lumaSkeletonShimmer")
        val value by transition.animateFloat(
            initialValue = 0.48f,
            targetValue = 0.92f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 900, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "skeletonPulse"
        )
        value
    }
    val clampedProgress = progress.coerceIn(0, 100)
    val stageLabel = when {
        clampedProgress <= 0 -> "Connecting to $host…"
        clampedProgress < 65 -> "Loading $host… $clampedProgress%"
        else -> "Rendering $host… $clampedProgress%"
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = 20.dp, vertical = 22.dp)
            .testTag("astronomy_loading_skeleton"),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            StarlightPulseDot(
                color = MaterialTheme.colorScheme.primary,
                reducedMotion = reducedMotion,
                size = 9.dp
            )
            Text(
                text = stageLabel,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                modifier = Modifier.weight(1f)
            )
        }

        if (clampedProgress > 0) {
            LinearProgressIndicator(
                progress = { clampedProgress / 100f },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .testTag("loading_overlay_progress_bar"),
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.surfaceContainerHigh
            )
        } else {
            LinearProgressIndicator(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .testTag("loading_overlay_progress_indeterminate"),
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.surfaceContainerHigh
            )
        }

        // Theme-matched structural shimmer blocks (no blank black void)
        val blockColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = shimmerAlpha)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .weight(1f, fill = false)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = blockColor,
                    modifier = Modifier
                        .widthIn(max = 560.dp)
                        .height(148.dp)
                        .fillMaxSize()
                ) {}
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = blockColor,
                    modifier = Modifier
                        .width(220.dp)
                        .height(22.dp)
                ) {}
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = blockColor.copy(alpha = shimmerAlpha * 0.78f),
                    modifier = Modifier
                        .widthIn(max = 560.dp)
                        .height(14.dp)
                        .fillMaxSize()
                ) {}
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = blockColor.copy(alpha = shimmerAlpha * 0.68f),
                    modifier = Modifier
                        .width(260.dp)
                        .height(14.dp)
                ) {}
                Spacer(modifier = Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = blockColor.copy(alpha = shimmerAlpha * 0.85f),
                        modifier = Modifier
                            .weight(1f)
                            .height(92.dp)
                    ) {}
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = blockColor.copy(alpha = shimmerAlpha * 0.85f),
                        modifier = Modifier
                            .weight(1f)
                            .height(92.dp)
                    ) {}
                }
            }
        }
    }
}

private class LumaGeckoTouchHost(context: Context) : FrameLayout(context) {
    var canPullToRefresh: Boolean = false
    var canEdgeBack: Boolean = false
    var canEdgeForward: Boolean = false
    var watchForBarReveal: Boolean = false
    var onRevealAddressBar: () -> Unit = {}
    var onPullProgress: (Float) -> Unit = {}
    var onTriggerRefresh: () -> Unit = {}
    var onEdgeProgress: (Int, Float) -> Unit = { _, _ -> }
    var onTriggerEdgeNav: (Int) -> Unit = {}

    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop.toFloat()
    private val density = context.resources.displayMetrics.density
    private val edgeZonePx = 18f * density
    private val bottomRevealZonePx = 36f * density
    private val pullThresholdPx = 128f * density
    private val pullStartSlopPx = (touchSlop * 2.5f).coerceAtLeast(28f * density)
    private val edgeThresholdPx = 64f * density

    private var downX = 0f
    private var downY = 0f
    private var peakPullDy = 0f
    private var revealTriggeredForGesture = false
    private var mode = MODE_NONE

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (watchForBarReveal) {
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = ev.x
                    downY = ev.y
                    revealTriggeredForGesture = false
                }
                MotionEvent.ACTION_MOVE -> {
                    if (!revealTriggeredForGesture && ev.pointerCount == 1) {
                        val dx = ev.x - downX
                        val dy = ev.y - downY
                        // Pull-down (scroll up / overscroll at top) OR swipe up from bottom edge reveals URL bar
                        // immediately without swallowing page touches.
                        val pulledDown = dy > touchSlop * 1.4f && dy > abs(dx) * 1.25f
                        val swipedUpFromBottomEdge = height > 0 &&
                            downY >= (height - bottomRevealZonePx) &&
                            -dy > touchSlop * 1.1f &&
                            -dy > abs(dx) * 1.2f
                        if (pulledDown || swipedUpFromBottomEdge) {
                            revealTriggeredForGesture = true
                            onRevealAddressBar()
                        }
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    revealTriggeredForGesture = false
                }
            }
        }
        return super.dispatchTouchEvent(ev)
    }

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = ev.x
                downY = ev.y
                mode = MODE_NONE
                return false
            }
            MotionEvent.ACTION_MOVE -> {
                if (ev.pointerCount > 1) return false
                val dx = ev.x - downX
                val dy = ev.y - downY
                if (downX <= edgeZonePx && canEdgeBack && dx > touchSlop && dx > abs(dy) * 1.6f) {
                    mode = MODE_EDGE_BACK
                    return true
                }
                if (width > 0 && downX >= width - edgeZonePx && canEdgeForward && -dx > touchSlop && -dx > abs(dy) * 1.6f) {
                    mode = MODE_EDGE_FORWARD
                    return true
                }
                if (canPullToRefresh && dy > pullStartSlopPx && dy > abs(dx) * 1.9f) {
                    peakPullDy = dy
                    mode = MODE_PULL
                    return true
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                mode = MODE_NONE
            }
        }
        return false
    }

    override fun onTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_MOVE -> {
                when (mode) {
                    MODE_PULL -> {
                        val dy = ev.y - downY
                        if (dy > peakPullDy) peakPullDy = dy
                        if (com.example.core.PullToRefreshPolicy.shouldCancelPull(dy, peakPullDy, touchSlop)) {
                            onPullProgress(0f)
                            peakPullDy = 0f
                            mode = MODE_NONE
                            return false
                        }
                        val p = (dy / pullThresholdPx).coerceIn(0f, 1.4f)
                        onPullProgress(p)
                        return true
                    }
                    MODE_EDGE_BACK -> {
                        val p = ((ev.x - downX) / edgeThresholdPx).coerceIn(0f, 1.3f)
                        onEdgeProgress(-1, p)
                        return true
                    }
                    MODE_EDGE_FORWARD -> {
                        val p = ((downX - ev.x) / edgeThresholdPx).coerceIn(0f, 1.3f)
                        onEdgeProgress(1, p)
                        return true
                    }
                }
            }
            MotionEvent.ACTION_UP -> {
                when (mode) {
                    MODE_PULL -> {
                        val dy = ev.y - downY
                        val p = dy / pullThresholdPx
                        onPullProgress(0f)
                        if (p >= 1f && !com.example.core.PullToRefreshPolicy.shouldCancelPull(dy, peakPullDy, touchSlop)) {
                            onTriggerRefresh()
                        }
                        peakPullDy = 0f
                    }
                    MODE_EDGE_BACK -> {
                        val p = (ev.x - downX) / edgeThresholdPx
                        onEdgeProgress(0, 0f)
                        if (p >= 1f) onTriggerEdgeNav(-1)
                    }
                    MODE_EDGE_FORWARD -> {
                        val p = (downX - ev.x) / edgeThresholdPx
                        onEdgeProgress(0, 0f)
                        if (p >= 1f) onTriggerEdgeNav(1)
                    }
                }
                mode = MODE_NONE
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                onPullProgress(0f)
                onEdgeProgress(0, 0f)
                mode = MODE_NONE
                return true
            }
        }
        return super.onTouchEvent(ev)
    }

    companion object {
        private const val MODE_NONE = 0
        private const val MODE_PULL = 1
        private const val MODE_EDGE_BACK = 2
        private const val MODE_EDGE_FORWARD = 3
    }
}
