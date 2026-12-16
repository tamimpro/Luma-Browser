package com.example.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.example.LumaBrandAssets
import com.example.R
import com.example.ui.theme.LumaBrandNavy
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlin.math.PI
import kotlin.math.sin

/**
 * Shared geometry and timing specification for the animated cold-start logo opening.
 * Kept pure so unit tests can assert duration, start scale, and responsive sizing rules.
 */
object LumaOpeningSpec {
    const val SETTLE_DURATION_MS: Int = 820
    const val EXIT_DURATION_MS: Int = 230
    const val TOTAL_DURATION_MS: Int = SETTLE_DURATION_MS + EXIT_DURATION_MS
    const val REDUCED_MOTION_HOLD_MS: Long = 160L

    const val START_SCALE: Float = 0.92f
    const val SETTLED_SCALE: Float = 1.00f
    const val EXIT_END_SCALE: Float = 1.025f
    const val EXIT_LIFT_DP: Float = 18f

    const val MIN_LOGO_DP: Float = 136f
    const val MAX_LOGO_DP: Float = 184f
    const val SCREEN_MIN_DIM_FRACTION: Float = 0.52f

    // Matches ic_splash_logo.xml inner logo size (169dp) for zero jump from Android 12 system splash:
    // 184dp * 0.92f = 169.28dp.
    const val SYSTEM_SPLASH_LOGO_DP: Float = 169f

    fun computeSettledLogoDp(minScreenDimensionDp: Float): Float {
        if (minScreenDimensionDp <= 0f) return MIN_LOGO_DP
        return (minScreenDimensionDp * SCREEN_MIN_DIM_FRACTION).coerceIn(MIN_LOGO_DP, MAX_LOGO_DP)
    }

    fun computeStartLogoDp(minScreenDimensionDp: Float): Float {
        return computeSettledLogoDp(minScreenDimensionDp) * START_SCALE
    }
}

private val OpeningBlueGlow = Color(0xFF7FD6FF)
private val OpeningBlueMid = Color(0xFF3A9BFF)
private val OpeningOrbitWhite = Color(0xFFFFFFFF)
private val OpeningOrbitSoftPink = Color(0xFFFFCEE6)
private val OpeningOrbitPink = Color(0xFFFF5A8F)
private val OpeningRedGlow = Color(0xFFFE425F)
private val OpeningStarBlue = Color(0xFFEAF4FF)
private val OpeningStarPink = Color(0xFFF7CBE4)

private fun segmentProgress(elapsedMs: Float, startMs: Float, endMs: Float): Float {
    if (endMs <= startMs) return 1f
    return ((elapsedMs - startMs) / (endMs - startMs)).coerceIn(0f, 1f)
}

private fun smoothBell(u: Float): Float {
    if (u <= 0f || u >= 1f) return 0f
    return sin(u * PI).toFloat().coerceIn(0f, 1f)
}

/**
 * Single continuous hardware-accelerated opening motion:
 * 1. Matches Android 12+ system splash Frame 0 (#00000C background, centered 169dp logo) with zero jump.
 * 2. Globe gently scales 92% -> 100% with upper-left sky-blue rim bloom.
 * 3. Orbit comet ring sweeps smoothly from white to pink along the exact logo ring curve.
 * 4. Two subtle 4-point stars twinkle once at their logo coordinates.
 * 5. Lower-right red glow warms briefly and settles into the still logo state.
 * 6. Holds settled logo only if home is not ready yet (never loops, never shows a spinner).
 * 7. Eases upward and fades out while home rises smoothly underneath in one motion.
 */
@Composable
fun LumaOpeningAnimation(
    visible: Boolean,
    homeReady: Boolean,
    reducedMotion: Boolean,
    onExitPhaseStarted: () -> Unit,
    onFinished: () -> Unit
) {
    if (!visible) return

    val context = LocalContext.current
    val logoBitmap = remember(context) { LumaBrandAssets.getOrDecodeLogo(context) }

    val latestHomeReady by rememberUpdatedState(homeReady)
    val latestOnExitStarted by rememberUpdatedState(onExitPhaseStarted)
    val latestOnFinished by rememberUpdatedState(onFinished)

    val timeline = remember { Animatable(if (reducedMotion) 1f else 0f) }
    val exitProgress = remember { Animatable(0f) }

    // Pre-allocated Path and PathMeasure so the 60fps Canvas draws allocate zero objects per frame.
    val orbitFullPath = remember { Path() }
    val orbitSegmentPath = remember { Path() }
    val orbitMeasure = remember { PathMeasure() }
    val starPath = remember { Path() }

    LaunchedEffect(reducedMotion) {
        if (reducedMotion) {
            timeline.snapTo(1f)
            delay(LumaOpeningSpec.REDUCED_MOTION_HOLD_MS)
            if (!latestHomeReady) {
                snapshotFlow { latestHomeReady }.first { it }
            }
            latestOnExitStarted()
            exitProgress.snapTo(1f)
            latestOnFinished()
        } else {
            timeline.snapTo(0f)
            exitProgress.snapTo(0f)
            timeline.animateTo(
                targetValue = 1f,
                animationSpec = tween(
                    durationMillis = LumaOpeningSpec.SETTLE_DURATION_MS,
                    easing = LinearEasing
                )
            )
            // If home data is still loading, hold the settled still logo gracefully (never loop, never spin).
            if (!latestHomeReady) {
                snapshotFlow { latestHomeReady }.first { it }
            }
            latestOnExitStarted()
            exitProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(
                    durationMillis = LumaOpeningSpec.EXIT_DURATION_MS,
                    easing = FastOutSlowInEasing
                )
            )
            latestOnFinished()
        }
    }

    val density = LocalDensity.current
    val exitLiftPx = with(density) { LumaOpeningSpec.EXIT_LIFT_DP.dp.toPx() }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                alpha = (1f - exitProgress.value).coerceIn(0f, 1f)
            }
            .background(LumaBrandNavy)
            .testTag("luma_opening_overlay"),
        contentAlignment = Alignment.Center
    ) {
        val minDimDp = minOf(maxWidth.value, maxHeight.value)
        val settledLogoDp = LumaOpeningSpec.computeSettledLogoDp(minDimDp).dp

        val elapsedMs = timeline.value * LumaOpeningSpec.SETTLE_DURATION_MS.toFloat()
        val entryT = FastOutSlowInEasing.transform(segmentProgress(elapsedMs, 0f, 340f))
        val exitT = exitProgress.value

        val currentScale = if (exitT > 0f) {
            LumaOpeningSpec.SETTLED_SCALE +
                (LumaOpeningSpec.EXIT_END_SCALE - LumaOpeningSpec.SETTLED_SCALE) * exitT
        } else {
            LumaOpeningSpec.START_SCALE +
                (LumaOpeningSpec.SETTLED_SCALE - LumaOpeningSpec.START_SCALE) * entryT
        }
        val logoAlpha = (0.92f + 0.08f * entryT) * (1f - exitT)
        val translateY = -exitLiftPx * exitT

        Box(
            modifier = Modifier
                .size(settledLogoDp)
                .aspectRatio(1f)
                .graphicsLayer {
                    scaleX = currentScale
                    scaleY = currentScale
                    translationY = translateY
                    alpha = logoAlpha.coerceIn(0f, 1f)
                },
            contentAlignment = Alignment.Center
        ) {
            if (logoBitmap != null) {
                Image(
                    bitmap = logoBitmap,
                    contentDescription = "LumaBrowser logo",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Image(
                    painter = painterResource(id = R.drawable.ic_luma_logo),
                    contentDescription = "LumaBrowser logo",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize()
                )
            }

            if (!reducedMotion && timeline.value < 1f) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val w = size.width
                    val h = size.height

                    // Step 1: Upper-left sky-blue rim bloom around the Earth limb
                    val blueBloomRaw = segmentProgress(elapsedMs, 0f, 440f)
                    val blueBloomAlpha = smoothBell(blueBloomRaw) * 0.34f
                    if (blueBloomAlpha > 0.005f) {
                        val blueCenter = Offset(w * 0.255f, h * 0.42f)
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    OpeningBlueGlow.copy(alpha = blueBloomAlpha),
                                    OpeningBlueMid.copy(alpha = blueBloomAlpha * 0.45f),
                                    Color.Transparent
                                ),
                                center = blueCenter,
                                radius = w * 0.28f
                            ),
                            radius = w * 0.28f,
                            center = blueCenter,
                            blendMode = BlendMode.Plus
                        )
                    }

                    // Step 2: Comet-trail orbit sweep (white to pink) matching the exact logo ring curve
                    val sweepRaw = segmentProgress(elapsedMs, 140f, 640f)
                    if (sweepRaw > 0.001f && sweepRaw < 0.999f) {
                        val sweepHead = FastOutSlowInEasing.transform(sweepRaw)
                        val sweepFade = (1f - segmentProgress(elapsedMs, 520f, 640f)).coerceIn(0f, 1f)

                        orbitFullPath.reset()
                        orbitFullPath.moveTo(w * 0.142f, h * 0.618f)
                        orbitFullPath.cubicTo(
                            w * 0.310f, h * 0.652f,
                            w * 0.595f, h * 0.520f,
                            w * 0.822f, h * 0.335f
                        )
                        orbitFullPath.cubicTo(
                            w * 0.892f, h * 0.275f,
                            w * 0.825f, h * 0.205f,
                            w * 0.650f, h * 0.220f
                        )

                        orbitMeasure.setPath(orbitFullPath, forceClosed = false)
                        val totalLen = orbitMeasure.length
                        if (totalLen > 0f) {
                            val tailFrac = (sweepHead - 0.52f).coerceAtLeast(0f)
                            val startDist = totalLen * tailFrac
                            val endDist = totalLen * sweepHead

                            orbitSegmentPath.reset()
                            if (orbitMeasure.getSegment(startDist, endDist, orbitSegmentPath, true)) {
                                val ringBrush = Brush.linearGradient(
                                    colors = listOf(
                                        OpeningOrbitWhite.copy(alpha = 0.05f * sweepFade),
                                        OpeningOrbitWhite.copy(alpha = 0.88f * sweepFade),
                                        OpeningOrbitSoftPink.copy(alpha = 0.92f * sweepFade),
                                        OpeningOrbitPink.copy(alpha = 0.85f * sweepFade)
                                    ),
                                    start = Offset(w * 0.15f, h * 0.62f),
                                    end = Offset(w * 0.84f, h * 0.24f)
                                )
                                // Soft outer aura for the comet trail
                                drawPath(
                                    path = orbitSegmentPath,
                                    brush = ringBrush,
                                    style = Stroke(width = w * 0.044f, cap = StrokeCap.Round),
                                    alpha = 0.38f * sweepFade,
                                    blendMode = BlendMode.Plus
                                )
                                // Crisp luminous core arc
                                drawPath(
                                    path = orbitSegmentPath,
                                    brush = ringBrush,
                                    style = Stroke(width = w * 0.017f, cap = StrokeCap.Round),
                                    alpha = 0.88f * sweepFade,
                                    blendMode = BlendMode.Plus
                                )
                                // Subtle comet head sparkle
                                val headPos = orbitMeasure.getPosition(endDist)
                                drawCircle(
                                    brush = Brush.radialGradient(
                                        colors = listOf(
                                            OpeningOrbitWhite.copy(alpha = 0.92f * sweepFade),
                                            OpeningOrbitSoftPink.copy(alpha = 0.45f * sweepFade),
                                            Color.Transparent
                                        ),
                                        center = headPos,
                                        radius = w * 0.062f
                                    ),
                                    radius = w * 0.062f,
                                    center = headPos,
                                    blendMode = BlendMode.Plus
                                )
                            }
                        }
                    }

                    // Step 3: Two small stars twinkle once at their exact logo coordinates
                    val star1Pulse = smoothBell(segmentProgress(elapsedMs, 460f, 700f))
                    if (star1Pulse > 0.01f) {
                        drawSubtleFourPointStar(
                            path = starPath,
                            center = Offset(w * 0.285f, h * 0.232f),
                            outerRadius = w * (0.022f + 0.014f * star1Pulse),
                            color = OpeningStarBlue,
                            alpha = 0.72f * star1Pulse
                        )
                    }
                    val star2Pulse = smoothBell(segmentProgress(elapsedMs, 520f, 760f))
                    if (star2Pulse > 0.01f) {
                        drawSubtleFourPointStar(
                            path = starPath,
                            center = Offset(w * 0.772f, h * 0.636f),
                            outerRadius = w * (0.018f + 0.012f * star2Pulse),
                            color = OpeningStarPink,
                            alpha = 0.68f * star2Pulse
                        )
                    }

                    // Step 4: Lower-right red glow warms briefly then settles to the still logo state
                    val redPulse = smoothBell(segmentProgress(elapsedMs, 540f, 820f))
                    if (redPulse > 0.005f) {
                        val redCenter = Offset(w * 0.70f, h * 0.57f)
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    OpeningRedGlow.copy(alpha = 0.34f * redPulse),
                                    OpeningRedGlow.copy(alpha = 0.14f * redPulse),
                                    Color.Transparent
                                ),
                                center = redCenter,
                                radius = w * 0.27f
                            ),
                            radius = w * 0.27f,
                            center = redCenter,
                            blendMode = BlendMode.Plus
                        )
                    }
                }
            }
        }
    }
}

private fun DrawScope.drawSubtleFourPointStar(
    path: Path,
    center: Offset,
    outerRadius: Float,
    color: Color,
    alpha: Float
) {
    val inner = outerRadius * 0.22f
    path.reset()
    path.moveTo(center.x, center.y - outerRadius)
    path.quadraticTo(center.x + inner * 0.4f, center.y - inner * 0.4f, center.x + outerRadius, center.y)
    path.quadraticTo(center.x + inner * 0.4f, center.y + inner * 0.4f, center.x, center.y + outerRadius)
    path.quadraticTo(center.x - inner * 0.4f, center.y + inner * 0.4f, center.x - outerRadius, center.y)
    path.quadraticTo(center.x - inner * 0.4f, center.y - inner * 0.4f, center.x, center.y - outerRadius)
    path.close()

    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(color.copy(alpha = alpha * 0.6f), Color.Transparent),
            center = center,
            radius = outerRadius * 1.35f
        ),
        radius = outerRadius * 1.35f,
        center = center,
        blendMode = BlendMode.Plus
    )
    drawPath(
        path = path,
        color = color.copy(alpha = alpha),
        blendMode = BlendMode.Plus
    )
}
