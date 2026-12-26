package com.example.darkweb.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlin.math.cos
import kotlin.math.sin

object DarkWebPalette {
    val Void = Color(0xFF05080D)
    val Surface = Color(0xFF0A1019)
    val Glass = Color(0xCC0D1522)
    val GlassBorder = Color(0x3300F5A0)
    val NeonGreen = Color(0xFF00F5A0)
    val ElectricCyan = Color(0xFF00D9F5)
    val Violet = Color(0xFF8B5CF6)
    val Amber = Color(0xFFFFB020)
    val Crimson = Color(0xFFFF4D6D)
    val TextPrimary = Color(0xFFEAF7F2)
    val TextSecondary = Color(0xFF8EA8A0)
    val TextDim = Color(0xFF536966)
    val GridLine = Color(0x1400F5A0)
}

/**
 * Lightweight 60fps-minded terminal background with subtle grid, encryption stream lines,
 * and scanning light beam. Falls back cleanly to a crisp static obsidian layout when
 * reduced motion or battery saver is active.
 */
@Composable
fun DarkWebTerminalBackdrop(
    animate: Boolean,
    accentColor: Color = DarkWebPalette.NeonGreen,
    modifier: Modifier = Modifier
) {
    val infinite = if (animate) rememberInfiniteTransition(label = "dwBackdrop") else null
    val scanY by if (infinite != null) {
        infinite.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 5200, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "dwScan"
        )
    } else {
        remember { mutableStateOf(0.28f) }
    }
    val streamPhase by if (infinite != null) {
        infinite.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 3600, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "dwStream"
        )
    } else {
        remember { mutableStateOf(0f) }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFF04070B),
                        DarkWebPalette.Void,
                        Color(0xFF070D17)
                    )
                )
            )
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            if (w <= 0f || h <= 0f) return@Canvas

            // Subtle ambient radial glows
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(accentColor.copy(alpha = 0.14f), Color.Transparent),
                    center = Offset(w * 0.5f, h * 0.16f),
                    radius = w * 0.8f
                ),
                center = Offset(w * 0.5f, h * 0.16f),
                radius = w * 0.8f
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(DarkWebPalette.Violet.copy(alpha = 0.11f), Color.Transparent),
                    center = Offset(w * 0.85f, h * 0.82f),
                    radius = w * 0.65f
                ),
                center = Offset(w * 0.85f, h * 0.82f),
                radius = w * 0.65f
            )

            // Precision terminal grid
            val step = 42.dp.toPx().coerceAtLeast(24f)
            var x = 0f
            while (x <= w) {
                drawLine(DarkWebPalette.GridLine, Offset(x, 0f), Offset(x, h), strokeWidth = 1f)
                x += step
            }
            var y = 0f
            while (y <= h) {
                drawLine(DarkWebPalette.GridLine, Offset(0f, y), Offset(w, y), strokeWidth = 1f)
                y += step
            }

            // Minimal vertical encryption telemetry traces
            val laneCount = 6
            for (i in 0 until laneCount) {
                val lx = (w / (laneCount + 1)) * (i + 1)
                val offset = ((streamPhase + i * 0.17f) % 1f)
                val startY = h * offset - h * 0.16f
                val endY = startY + h * 0.18f
                drawLine(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color.Transparent,
                            (if (i % 2 == 0) accentColor else DarkWebPalette.ElectricCyan).copy(alpha = 0.18f),
                            Color.Transparent
                        ),
                        startY = startY,
                        endY = endY
                    ),
                    start = Offset(lx, startY.coerceAtLeast(0f)),
                    end = Offset(lx, endY.coerceAtMost(h)),
                    strokeWidth = 2f
                )
            }

            // Scanning light bar
            val beamY = h * scanY
            drawRect(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        Color.Transparent,
                        accentColor.copy(alpha = 0.08f),
                        Color.Transparent
                    ),
                    startY = beamY - 48f,
                    endY = beamY + 48f
                ),
                topLeft = Offset(0f, beamY - 48f),
                size = androidx.compose.ui.geometry.Size(w, 96f)
            )
        }
    }
}

/**
 * Animated decryption-style text scramble resolving cleanly into readable target copy.
 */
@Composable
fun DecryptingText(
    text: String,
    animate: Boolean,
    style: TextStyle = LocalTextStyle.current,
    color: Color = DarkWebPalette.TextPrimary,
    textAlign: TextAlign? = null,
    maxLines: Int = Int.MAX_VALUE,
    durationMs: Int = 520,
    modifier: Modifier = Modifier
) {
    val charset = remember { "01ABCDEF#@*%&/$" }
    var displayed by remember(text, animate) { mutableStateOf(if (animate) "" else text) }

    LaunchedEffect(text, animate) {
        if (!animate || text.isEmpty()) {
            displayed = text
            return@LaunchedEffect
        }
        val frames = 10
        val stepDelay = (durationMs / frames).coerceAtLeast(24).toLong()
        for (frame in 0..frames) {
            val revealCount = (text.length * frame) / frames
            val sb = StringBuilder(text.length)
            for (i in text.indices) {
                val ch = text[i]
                if (i < revealCount || ch == ' ' || ch == '\n' || ch == '.') {
                    sb.append(ch)
                } else {
                    sb.append(charset[(i * 7 + frame * 13) % charset.length])
                }
            }
            displayed = sb.toString()
            delay(stepDelay)
        }
        displayed = text
    }

    Text(
        text = displayed,
        style = style.copy(fontFamily = if (style.fontFamily == null) FontFamily.Monospace else style.fontFamily),
        color = color,
        textAlign = textAlign,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier
    )
}

/**
 * Layered onion-relay circuit progress ring visualizing real Tor bootstrap percentage.
 */
@Composable
fun TorCircuitOrb(
    progressPercent: Int,
    isConnected: Boolean,
    isError: Boolean,
    animate: Boolean,
    modifier: Modifier = Modifier
) {
    val infinite = if (animate) rememberInfiniteTransition(label = "torOrb") else null
    val angle by if (infinite != null) {
        infinite.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = if (isConnected) 7000 else 2800, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "torAngle"
        )
    } else {
        remember { mutableStateOf(0f) }
    }

    val ringColor = when {
        isError -> DarkWebPalette.Crimson
        isConnected -> DarkWebPalette.NeonGreen
        else -> DarkWebPalette.ElectricCyan
    }
    val sweep = (progressPercent.coerceIn(0, 100) / 100f) * 360f

    Canvas(modifier = modifier.size(168.dp)) {
        val radius = size.minDimension / 2f
        val center = Offset(size.width / 2f, size.height / 2f)

        // Concentric onion relay shells
        val layers = listOf(0.95f, 0.76f, 0.56f, 0.36f)
        layers.forEachIndexed { idx, frac ->
            drawCircle(
                color = ringColor.copy(alpha = 0.08f + idx * 0.06f),
                radius = radius * frac,
                center = center,
                style = Stroke(width = if (idx == 0) 2.5f else 1.8f)
            )
        }

        // Progress arc matching real Tor bootstrap %
        drawArc(
            color = ringColor,
            startAngle = -90f,
            sweepAngle = sweep.coerceAtLeast(if (isError) 360f else 8f),
            useCenter = false,
            topLeft = Offset(center.x - radius * 0.88f, center.y - radius * 0.88f),
            size = androidx.compose.ui.geometry.Size(radius * 1.76f, radius * 1.76f),
            style = Stroke(width = 6.dp.toPx(), cap = StrokeCap.Round)
        )

        // 3-hop circuit relay triangle inside the orb
        val hopPath = Path()
        val hopRadius = radius * 0.56f
        val hops = 3
        for (i in 0 until hops) {
            val rad = Math.toRadians((angle * 0.5f + i * 120f).toDouble())
            val pt = Offset(
                x = center.x + (cos(rad) * hopRadius).toFloat(),
                y = center.y + (sin(rad) * hopRadius).toFloat()
            )
            if (i == 0) hopPath.moveTo(pt.x, pt.y) else hopPath.lineTo(pt.x, pt.y)
        }
        hopPath.close()
        drawPath(
            path = hopPath,
            color = DarkWebPalette.Violet.copy(alpha = 0.45f),
            style = Stroke(width = 2.dp.toPx())
        )
        for (i in 0 until hops) {
            val rad = Math.toRadians((angle * 0.5f + i * 120f).toDouble())
            val pt = Offset(
                x = center.x + (cos(rad) * hopRadius).toFloat(),
                y = center.y + (sin(rad) * hopRadius).toFloat()
            )
            drawCircle(
                color = ringColor,
                radius = 5.dp.toPx(),
                center = pt
            )
        }

        // Core node
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(ringColor.copy(alpha = 0.6f), Color.Transparent),
                center = center,
                radius = radius * 0.34f
            ),
            radius = radius * 0.34f,
            center = center
        )
    }
}

@Composable
fun GlassTerminalCard(
    borderColor: Color = DarkWebPalette.GlassBorder,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    Box(
        modifier = modifier
            .background(DarkWebPalette.Glass, RoundedCornerShape(18.dp))
            .border(1.dp, borderColor, RoundedCornerShape(18.dp))
    ) {
        content()
    }
}

@Composable
fun TerminalTagBadge(
    text: String,
    accent: Color = DarkWebPalette.NeonGreen,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .background(accent.copy(alpha = 0.14f), RoundedCornerShape(8.dp))
            .border(1.dp, accent.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
    ) {
        Text(
            text = text,
            color = accent,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold,
            fontSize = 11.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.then(Modifier)
        )
    }
}
