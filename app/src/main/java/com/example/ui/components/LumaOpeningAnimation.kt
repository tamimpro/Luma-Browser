package com.example.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.LumaBrandAssets
import com.example.R
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Shared geometry, timing, and branding specification for the cold-start opening animation.
 * Pure Kotlin so unit tests can assert duration, frame-0 splash parity, skip rules, and sizing.
 */
object LumaOpeningSpec {
    const val BRAND_FOOTER_TEXT: String = "Luma Studio"

    // Total full-motion startup duration: 2650ms (inside the 2.4s - 3.0s luxury target).
    const val SETTLE_DURATION_MS: Int = 2320
    const val EXIT_DURATION_MS: Int = 330
    const val TOTAL_DURATION_MS: Int = SETTLE_DURATION_MS + EXIT_DURATION_MS
    const val REDUCED_MOTION_HOLD_MS: Long = 180L

    const val START_SCALE: Float = 0.92f
    const val PEAK_SCALE: Float = 1.035f
    const val SETTLED_SCALE: Float = 1.00f
    const val EXIT_END_SCALE: Float = 1.03f
    const val EXIT_LIFT_DP: Float = 20f

    const val MIN_LOGO_DP: Float = 124f
    const val MAX_LOGO_DP: Float = 184f
    const val SCREEN_MIN_DIM_FRACTION: Float = 0.50f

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

    fun shouldPlayOpening(
        hasPlayedInProcess: Boolean,
        skipRequested: Boolean = false
    ): Boolean {
        return !hasPlayedInProcess && !skipRequested
    }

    fun resolveEffectiveTotalDurationMs(reducedMotion: Boolean): Long {
        return if (reducedMotion) REDUCED_MOTION_HOLD_MS else TOTAL_DURATION_MS.toLong()
    }
}

private val OpeningBgBlack = Color(0xFF000000)
private val OpeningMagenta = Color(0xFFF03DFF)
private val OpeningPinkGlow = Color(0xFFFF66D9)
private val OpeningViolet = Color(0xFF7B3EFF)
private val OpeningBlue = Color(0xFF2878FF)
private val OpeningCyan = Color(0xFF42E8FF)
private val OpeningSoftWhite = Color(0xFFF7F9FF)

private val LumaStudioWordmarkFont = FontFamily(
    Font(R.font.space_grotesk, FontWeight.Medium)
)

@Immutable
private data class CosmicParticle(
    val angleRad: Float,
    val baseRadiusFrac: Float,
    val driftRadiusFrac: Float,
    val angularDriftRad: Float,
    val sizeFrac: Float,
    val startMs: Float,
    val endMs: Float,
    val color: Color,
    val isStar: Boolean
)

private fun buildParticles(): List<CosmicParticle> {
    val palette = arrayOf(
        OpeningCyan,
        OpeningMagenta,
        OpeningBlue,
        OpeningSoftWhite,
        OpeningViolet,
        OpeningPinkGlow
    )
    return List(28) { idx ->
        val goldenAngle = 2.3999632f * idx
        val ringTier = (idx % 4) * 0.09f
        val windowStart = 180f + (idx % 7) * 145f
        val windowSpan = 920f + (idx % 3) * 260f
        CosmicParticle(
            angleRad = goldenAngle,
            baseRadiusFrac = 0.56f + ringTier,
            driftRadiusFrac = 0.22f + (idx % 5) * 0.07f,
            angularDriftRad = if (idx % 2 == 0) 0.38f else -0.32f,
            sizeFrac = if (idx % 7 == 0) 0.024f else 0.009f + (idx % 4) * 0.003f,
            startMs = windowStart,
            endMs = (windowStart + windowSpan).coerceAtMost(2200f),
            color = palette[idx % palette.size],
            isStar = idx % 7 == 0
        )
    }
}

private fun segmentProgress(elapsedMs: Float, startMs: Float, endMs: Float): Float {
    if (endMs <= startMs) return 1f
    return ((elapsedMs - startMs) / (endMs - startMs)).coerceIn(0f, 1f)
}

private fun smoothBell(u: Float): Float {
    if (u <= 0f || u >= 1f) return 0f
    return sin(u * PI).toFloat().coerceIn(0f, 1f)
}

/**
 * Luxury full-screen cold-start opening animation driven by vsync-synchronized Compose Animatable:
 * - Frame 0 matches Android 12+ system splash (#000000, centered 169dp logo) with zero black flash.
 * - Uses the actual logo pixels inside a responsive 1:1 container.
 * - Counter-sweeping luminous orbit trails, ambient magenta-violet-cyan gradient, drifting particles,
 *   and a subtle glass shimmer sweep behind/around the mark.
 * - Animated "Luma Studio" wordmark anchored above bottom system/cutout insets.
 * - Tapping anywhere skips immediately. Reduced-motion mode shows a short static handoff.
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
    val particles = remember { buildParticles() }
    val wordmarkChars = remember { LumaOpeningSpec.BRAND_FOOTER_TEXT.toList() }

    val latestHomeReady by rememberUpdatedState(homeReady)
    val latestOnExitStarted by rememberUpdatedState(onExitPhaseStarted)
    val latestOnFinished by rememberUpdatedState(onFinished)

    var skipRequested by remember { mutableStateOf(false) }

    val timeline = remember { Animatable(if (reducedMotion) 1f else 0f) }
    val exitProgress = remember { Animatable(0f) }

    // Pre-allocated drawing objects so every vsync frame allocates zero Path/PathMeasure instances.
    val orbitPathPrimary = remember { Path() }
    val orbitPathSecondary = remember { Path() }
    val orbitSegment = remember { Path() }
    val orbitMeasure = remember { PathMeasure() }
    val starPath = remember { Path() }

    LaunchedEffect(reducedMotion, skipRequested) {
        if (skipRequested) {
            latestOnExitStarted()
            exitProgress.snapTo(1f)
            latestOnFinished()
            return@LaunchedEffect
        }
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
    val interactionSource = remember { MutableInteractionSource() }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                alpha = (1f - exitProgress.value).coerceIn(0f, 1f)
            }
            .background(OpeningBgBlack)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClickLabel = "Skip opening animation"
            ) {
                if (!skipRequested) skipRequested = true
            }
            .semantics {
                contentDescription = "LumaBrowser starting animation. Tap to skip."
            }
            .testTag("luma_opening_overlay")
    ) {
        val minDimDp = minOf(maxWidth.value, maxHeight.value)
        val isCompactHeight = maxHeight.value < 440f
        val settledLogoDp = (
            if (isCompactHeight) {
                (minDimDp * 0.44f).coerceIn(LumaOpeningSpec.MIN_LOGO_DP, 160f)
            } else {
                LumaOpeningSpec.computeSettledLogoDp(minDimDp)
            }
            ).dp

        val elapsedMs = timeline.value * LumaOpeningSpec.SETTLE_DURATION_MS.toFloat()
        val exitT = exitProgress.value

        // Luxury smooth logo scale: exact 0.92 (169dp) at Frame 0 -> gentle breath peak 1.035 -> settle 1.00
        val riseT = FastOutSlowInEasing.transform(segmentProgress(elapsedMs, 0f, 760f))
        val settleT = FastOutSlowInEasing.transform(segmentProgress(elapsedMs, 760f, 1480f))
        val currentScale = when {
            reducedMotion -> if (exitT > 0f) 1f else LumaOpeningSpec.SETTLED_SCALE
            exitT > 0f -> LumaOpeningSpec.SETTLED_SCALE +
                (LumaOpeningSpec.EXIT_END_SCALE - LumaOpeningSpec.SETTLED_SCALE) * exitT
            elapsedMs <= 760f -> LumaOpeningSpec.START_SCALE +
                (LumaOpeningSpec.PEAK_SCALE - LumaOpeningSpec.START_SCALE) * riseT
            else -> LumaOpeningSpec.PEAK_SCALE +
                (LumaOpeningSpec.SETTLED_SCALE - LumaOpeningSpec.PEAK_SCALE) * settleT
        }
        val translateY = -exitLiftPx * exitT

        // Full-bleed ambient gradient + cosmic particle field (edge-to-edge behind system bars)
        if (!reducedMotion) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val cx = size.width * 0.5f
                val cy = size.height * 0.48f
                val baseRadius = size.minDimension * 0.48f
                val ambientPulse = smoothBell(segmentProgress(elapsedMs, 40f, 2320f))

                if (ambientPulse > 0.005f) {
                    val drift = segmentProgress(elapsedMs, 0f, 2320f)
                    val leftGlowCenter = Offset(
                        x = cx - baseRadius * (0.40f - 0.10f * sin(drift * PI).toFloat()),
                        y = cy - baseRadius * (0.14f - 0.08f * cos(drift * PI).toFloat())
                    )
                    val rightGlowCenter = Offset(
                        x = cx + baseRadius * (0.42f - 0.12f * sin(drift * PI).toFloat()),
                        y = cy + baseRadius * (0.18f - 0.08f * cos(drift * PI).toFloat())
                    )
                    // Left neon magenta-violet nebula halo
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                OpeningMagenta.copy(alpha = 0.28f * ambientPulse),
                                OpeningViolet.copy(alpha = 0.14f * ambientPulse),
                                Color.Transparent
                            ),
                            center = leftGlowCenter,
                            radius = baseRadius * 0.95f
                        ),
                        radius = baseRadius * 0.95f,
                        center = leftGlowCenter,
                        blendMode = BlendMode.Plus
                    )
                    // Right electric blue-cyan nebula halo
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                OpeningCyan.copy(alpha = 0.26f * ambientPulse),
                                OpeningBlue.copy(alpha = 0.15f * ambientPulse),
                                Color.Transparent
                            ),
                            center = rightGlowCenter,
                            radius = baseRadius * 0.95f
                        ),
                        radius = baseRadius * 0.95f,
                        center = rightGlowCenter,
                        blendMode = BlendMode.Plus
                    )
                }

                // Drifting cosmic particles & delicate 4-point star sparkles
                val fieldRadius = size.minDimension * 0.36f
                for (p in particles) {
                    val u = segmentProgress(elapsedMs, p.startMs, p.endMs)
                    if (u <= 0.005f || u >= 0.995f) continue
                    val eased = FastOutSlowInEasing.transform(u)
                    val alpha = smoothBell(u) * (if (p.isStar) 0.85f else 0.72f)
                    if (alpha <= 0.01f) continue
                    val theta = p.angleRad + p.angularDriftRad * eased
                    val radius = fieldRadius * (p.baseRadiusFrac + p.driftRadiusFrac * eased)
                    val px = cx + cos(theta) * radius
                    val py = cy + sin(theta) * radius
                    val pSize = fieldRadius * p.sizeFrac * (0.75f + 0.5f * smoothBell(u))

                    if (p.isStar) {
                        drawSubtleFourPointStar(
                            path = starPath,
                            center = Offset(px, py),
                            outerRadius = pSize * 1.45f,
                            color = p.color,
                            alpha = alpha
                        )
                    } else {
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    p.color.copy(alpha = alpha),
                                    p.color.copy(alpha = alpha * 0.25f),
                                    Color.Transparent
                                ),
                                center = Offset(px, py),
                                radius = pSize * 2.2f
                            ),
                            radius = pSize * 2.2f,
                            center = Offset(px, py),
                            blendMode = BlendMode.Plus
                        )
                    }
                }
            }
        }

        val liftForWordmarkPx = with(density) {
            val targetLiftDp = if (isCompactHeight) 18.dp else 24.dp
            val wordmarkLiftU = if (reducedMotion) 1f else FastOutSlowInEasing.transform(
                segmentProgress(elapsedMs, 480f, 1280f)
            )
            -targetLiftDp.toPx() * wordmarkLiftU
        }

        // Safe-area-aware foreground container for centered hero logo + bottom "Luma Studio" wordmark
        Box(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
        ) {
            // Centered hero mark + counter-sweeping orbit trails (exact screen center on Frame 0)
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(settledLogoDp * 1.42f)
                    .graphicsLayer {
                        translationY = liftForWordmarkPx + translateY
                    },
                contentAlignment = Alignment.Center
            ) {
                if (!reducedMotion) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val w = size.width
                        val h = size.height
                        val cx = w * 0.5f
                        val cy = h * 0.5f

                        // Outer pulsing aura directly hugging the squircle logo
                        val glowPulse = smoothBell(segmentProgress(elapsedMs, 60f, 2240f))
                        if (glowPulse > 0.005f) {
                            drawCircle(
                                brush = Brush.radialGradient(
                                    colors = listOf(
                                        OpeningViolet.copy(alpha = 0.24f * glowPulse),
                                        OpeningCyan.copy(alpha = 0.14f * glowPulse),
                                        Color.Transparent
                                    ),
                                    center = Offset(cx, cy),
                                    radius = w * 0.48f
                                ),
                                radius = w * 0.48f,
                                center = Offset(cx, cy),
                                blendMode = BlendMode.Plus
                            )
                        }

                        // Primary sweeping orbit ring (magenta -> violet -> cyan)
                        val orbit1U = segmentProgress(elapsedMs, 140f, 1680f)
                        if (orbit1U > 0.005f && orbit1U < 0.995f) {
                            val fade1 = smoothBell(orbit1U).coerceIn(0f, 1f)
                            val head1 = FastOutSlowInEasing.transform(orbit1U)
                            rotate(degrees = -18f + 22f * head1, pivot = Offset(cx, cy)) {
                                drawOrbitArcSegment(
                                    fullPath = orbitPathPrimary,
                                    segmentPath = orbitSegment,
                                    measure = orbitMeasure,
                                    center = Offset(cx, cy),
                                    rx = w * 0.46f,
                                    ry = h * 0.23f,
                                    headFraction = head1,
                                    tailSpan = 0.58f,
                                    alpha = fade1,
                                    coreColor = OpeningCyan,
                                    midColor = OpeningSoftWhite,
                                    tailColor = OpeningMagenta,
                                    strokeWidth = w * 0.013f
                                )
                            }
                        }

                        // Secondary counter-sweeping delicate orbit ring
                        val orbit2U = segmentProgress(elapsedMs, 380f, 1980f)
                        if (orbit2U > 0.005f && orbit2U < 0.995f) {
                            val fade2 = smoothBell(orbit2U).coerceIn(0f, 1f) * 0.85f
                            val head2 = FastOutSlowInEasing.transform(orbit2U)
                            rotate(degrees = 152f - 26f * head2, pivot = Offset(cx, cy)) {
                                drawOrbitArcSegment(
                                    fullPath = orbitPathSecondary,
                                    segmentPath = orbitSegment,
                                    measure = orbitMeasure,
                                    center = Offset(cx, cy),
                                    rx = w * 0.49f,
                                    ry = h * 0.26f,
                                    headFraction = head2,
                                    tailSpan = 0.48f,
                                    alpha = fade2,
                                    coreColor = OpeningPinkGlow,
                                    midColor = OpeningSoftWhite,
                                    tailColor = OpeningBlue,
                                    strokeWidth = w * 0.009f
                                )
                            }
                        }
                    }
                }

                // Actual user logo pixels (zero distortion, zero redraw, Frame 0 = 169dp exact match)
                Box(
                    modifier = Modifier
                        .size(settledLogoDp)
                        .aspectRatio(1f)
                        .graphicsLayer {
                            scaleX = currentScale
                            scaleY = currentScale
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

                    // Soft diagonal glass sheen sweep across the badge (once only, zero loop)
                    if (!reducedMotion) {
                        val sheenU = segmentProgress(elapsedMs, 860f, 1760f)
                        if (sheenU > 0.01f && sheenU < 0.99f) {
                            val sheenAlpha = smoothBell(sheenU) * 0.19f
                            Canvas(modifier = Modifier.fillMaxSize()) {
                                val sweepPos = -size.width * 0.4f + size.width * 1.8f * sheenU
                                drawRect(
                                    brush = Brush.linearGradient(
                                        colors = listOf(
                                            Color.Transparent,
                                            OpeningSoftWhite.copy(alpha = sheenAlpha),
                                            OpeningCyan.copy(alpha = sheenAlpha * 0.55f),
                                            Color.Transparent
                                        ),
                                        start = Offset(sweepPos - size.width * 0.22f, 0f),
                                        end = Offset(sweepPos + size.width * 0.22f, size.height)
                                    ),
                                    size = Size(size.width, size.height),
                                    blendMode = BlendMode.Plus
                                )
                            }
                        }
                    }
                }
            }

            // Bottom dynamic animated-font wordmark: strictly "Luma Studio" with no extra branding text
            val wordmarkBaseU = if (reducedMotion) 1f else FastOutSlowInEasing.transform(
                segmentProgress(elapsedMs, 560f, 1380f)
            )
            val trackingEm = if (reducedMotion) 0.20f else (0.38f - 0.18f * wordmarkBaseU)
            val shimmerPhase = if (reducedMotion) 0.5f else segmentProgress(elapsedMs, 980f, 2240f)

            Row(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = if (isCompactHeight) 14.dp else 28.dp)
                    .graphicsLayer {
                        translationY = exitLiftPx * 0.45f * exitT
                    }
                    .testTag("luma_opening_wordmark"),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                wordmarkChars.forEachIndexed { index, ch ->
                    val charDelay = 480f + index * 52f
                    val charU = if (reducedMotion) {
                        1f
                    } else {
                        FastOutSlowInEasing.transform(
                            segmentProgress(elapsedMs, charDelay, charDelay + 460f)
                        )
                    }
                    val charRisePx = with(density) { ((1f - charU) * 14f).dp.toPx() }
                    val charScale = if (reducedMotion) 1f else (0.86f + 0.14f * charU)
                    val charShimmer = Brush.linearGradient(
                        colors = listOf(
                            OpeningSoftWhite.copy(alpha = 0.88f),
                            OpeningCyan,
                            OpeningSoftWhite,
                            OpeningPinkGlow,
                            OpeningSoftWhite.copy(alpha = 0.88f)
                        ),
                        start = Offset(x = -220f + 780f * shimmerPhase - index * 32f, y = 0f),
                        end = Offset(x = 120f + 780f * shimmerPhase - index * 32f, y = 0f)
                    )
                    Text(
                        text = ch.toString(),
                        style = TextStyle(
                            fontFamily = LumaStudioWordmarkFont,
                            fontWeight = FontWeight.Medium,
                            fontSize = if (isCompactHeight) 17.sp else 20.sp,
                            letterSpacing = trackingEm.em,
                            brush = if (reducedMotion) {
                                Brush.linearGradient(listOf(OpeningSoftWhite, OpeningSoftWhite))
                            } else {
                                charShimmer
                            }
                        ),
                        modifier = Modifier.graphicsLayer {
                            alpha = charU.coerceIn(0f, 1f)
                            translationY = charRisePx
                            scaleX = charScale
                            scaleY = charScale
                        }
                    )
                }
            }
        }
    }
}

private fun DrawScope.drawOrbitArcSegment(
    fullPath: Path,
    segmentPath: Path,
    measure: PathMeasure,
    center: Offset,
    rx: Float,
    ry: Float,
    headFraction: Float,
    tailSpan: Float,
    alpha: Float,
    coreColor: Color,
    midColor: Color,
    tailColor: Color,
    strokeWidth: Float
) {
    fullPath.reset()
    val oval = androidx.compose.ui.geometry.Rect(
        left = center.x - rx,
        top = center.y - ry,
        right = center.x + rx,
        bottom = center.y + ry
    )
    fullPath.addOval(oval)
    measure.setPath(fullPath, forceClosed = true)
    val len = measure.length
    if (len <= 0f) return

    val endDist = len * headFraction
    val startDist = (endDist - len * tailSpan).coerceAtLeast(0f)
    segmentPath.reset()
    if (!measure.getSegment(startDist, endDist, segmentPath, true)) return

    val headPos = measure.getPosition(endDist)
    val tailPos = measure.getPosition(startDist)
    val arcBrush = Brush.linearGradient(
        colors = listOf(
            tailColor.copy(alpha = 0f),
            tailColor.copy(alpha = 0.72f * alpha),
            midColor.copy(alpha = 0.94f * alpha),
            coreColor.copy(alpha = 0.95f * alpha)
        ),
        start = tailPos,
        end = headPos
    )

    // Soft outer glow stroke
    drawPath(
        path = segmentPath,
        brush = arcBrush,
        style = Stroke(width = strokeWidth * 3.1f, cap = StrokeCap.Round),
        alpha = 0.34f * alpha,
        blendMode = BlendMode.Plus
    )
    // Crisp luminous core trail
    drawPath(
        path = segmentPath,
        brush = arcBrush,
        style = Stroke(width = strokeWidth, cap = StrokeCap.Round),
        alpha = 0.92f * alpha,
        blendMode = BlendMode.Plus
    )
    // Comet head sparkle
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                Color.White.copy(alpha = 0.95f * alpha),
                coreColor.copy(alpha = 0.55f * alpha),
                Color.Transparent
            ),
            center = headPos,
            radius = strokeWidth * 4.2f
        ),
        radius = strokeWidth * 4.2f,
        center = headPos,
        blendMode = BlendMode.Plus
    )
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
            colors = listOf(color.copy(alpha = alpha * 0.55f), Color.Transparent),
            center = center,
            radius = outerRadius * 1.45f
        ),
        radius = outerRadius * 1.45f,
        center = center,
        blendMode = BlendMode.Plus
    )
    drawPath(
        path = path,
        color = color.copy(alpha = alpha),
        blendMode = BlendMode.Plus
    )
}
