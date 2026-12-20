package com.example.ui.components

import androidx.compose.animation.Crossfade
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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.core.LumaThemeMode
import com.example.ui.theme.artworkDrawableRes
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

private data class StarPoint(
    val xFrac: Float,
    val yFrac: Float,
    val radiusDp: Float,
    val phaseOffset: Float,
    val isAccent: Boolean
)

@Composable
fun StarfieldBackdrop(
    themeMode: LumaThemeMode,
    isPrivateMode: Boolean,
    modifier: Modifier = Modifier
) {
    val reducedMotion = rememberReducedMotion()
    val stars = remember {
        val rng = Random(4207)
        List(44) {
            StarPoint(
                xFrac = rng.nextFloat(),
                yFrac = rng.nextFloat() * 0.78f,
                radiusDp = 0.65f + rng.nextFloat() * 0.85f,
                phaseOffset = rng.nextFloat() * (2f * PI.toFloat()),
                isAccent = rng.nextFloat() > 0.8f
            )
        }
    }

    val pulse: Float = if (reducedMotion) {
        0f
    } else {
        val transition = rememberInfiniteTransition(label = "starfield")
        val animated by transition.animateFloat(
            initialValue = 0f,
            targetValue = (2f * PI).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 9000, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "starPulse"
        )
        animated
    }

    val isLight = !isPrivateMode && themeMode == LumaThemeMode.LUNAR_LIGHT
    val primary = MaterialTheme.colorScheme.primary
    val bg = MaterialTheme.colorScheme.background
    val artworkRes = if (isPrivateMode) null else themeMode.artworkDrawableRes()

    Box(modifier = modifier.fillMaxSize().background(bg)) {
        Crossfade(
            targetState = artworkRes,
            animationSpec = LumaMotion.spec(reducedMotion, durationMillis = 320),
            label = "themeArtworkBackdrop",
            modifier = Modifier.fillMaxSize()
        ) { resId ->
            if (resId != null) {
                Box(modifier = Modifier.fillMaxSize()) {
                    Image(
                        painter = painterResource(id = resId),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                    // Balanced dark cosmic readability scrim so UI typography and tiles stay crisp over artwork
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(
                                        bg.copy(alpha = 0.56f),
                                        bg.copy(alpha = 0.28f),
                                        bg.copy(alpha = 0.44f),
                                        bg.copy(alpha = 0.78f)
                                    )
                                )
                            )
                    )
                }
            } else {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    drawRect(color = bg)
                    drawRect(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                primary.copy(alpha = if (isLight) 0.06f else 0.11f),
                                Color.Transparent
                            ),
                            center = Offset(size.width * 0.5f, size.height * 0.14f),
                            radius = size.maxDimension * 0.68f
                        )
                    )
                    if (!isLight && themeMode != LumaThemeMode.AMOLED_BLACK) {
                        drawRect(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    primary.copy(alpha = 0.09f),
                                    Color.Transparent
                                ),
                                center = Offset(size.width * 0.5f, size.height * 0.88f),
                                radius = size.maxDimension * 0.72f
                            )
                        )
                    }
                }
            }
        }

        if (!isLight && themeMode != LumaThemeMode.AMOLED_BLACK) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val starOpacityScale = if (artworkRes != null) 0.55f else 1f
                stars.forEach { star ->
                    val wave = if (reducedMotion) 0.5f else (sin(pulse + star.phaseOffset) + 1f) * 0.5f
                    val alpha = (0.09f + 0.16f * wave) * starOpacityScale
                    val color = if (star.isAccent) primary else Color.White
                    drawCircle(
                        color = color.copy(alpha = alpha),
                        radius = star.radiusDp.dp.toPx(),
                        center = Offset(size.width * star.xFrac, size.height * star.yFrac)
                    )
                }
            }
        }
    }
}

/**
 * Draws the live lunar phase accurately based on phaseFraction (0.0 = New, 0.5 = Full).
 */
@Composable
fun MoonPhaseCanvas(
    phaseFraction: Double,
    modifier: Modifier = Modifier
) {
    val reducedMotion = rememberReducedMotion()
    val animatedFraction by animateFloatAsState(
        targetValue = phaseFraction.toFloat(),
        animationSpec = LumaMotion.spec(reducedMotion, durationMillis = 360),
        label = "moonPhaseFraction"
    )
    val litColor = Color(0xFFF1F4FC)
    val darkColor = Color(0xFF172038)
    val rimColor = MaterialTheme.colorScheme.primary

    Canvas(modifier = modifier) {
        val r = size.minDimension * 0.42f
        val center = Offset(size.width / 2f, size.height / 2f)

        drawCircle(color = darkColor, radius = r, center = center)

        val p = ((animatedFraction.toDouble() % 1.0) + 1.0) % 1.0
        val waxing = p <= 0.5
        val cosAngle = cos(p * 2.0 * PI).toFloat()
        val terminatorRx = r * cosAngle

        val path = Path()
        val steps = 40
        for (i in 0..steps) {
            val theta = (-PI / 2.0) + (PI * i / steps)
            val y = center.y + r * sin(theta).toFloat()
            val limbX = if (waxing) {
                center.x + r * cos(theta).toFloat()
            } else {
                center.x - r * cos(theta).toFloat()
            }
            if (i == 0) path.moveTo(limbX, y) else path.lineTo(limbX, y)
        }
        for (i in steps downTo 0) {
            val theta = (-PI / 2.0) + (PI * i / steps)
            val y = center.y + r * sin(theta).toFloat()
            val termX = if (waxing) {
                center.x + terminatorRx * cos(theta).toFloat()
            } else {
                center.x - terminatorRx * cos(theta).toFloat()
            }
            path.lineTo(termX, y)
        }
        path.close()
        drawPath(path = path, color = litColor)
        drawCircle(
            color = rimColor.copy(alpha = 0.28f),
            radius = r,
            center = center,
            style = Stroke(width = 1.dp.toPx())
        )
    }
}

enum class EmptyIllustrationKind {
    BOOKMARKS,
    HISTORY,
    DOWNLOADS,
    TABS
}

@Composable
fun AstronomyEmptyState(
    kind: EmptyIllustrationKind,
    title: String,
    subtitle: String = "",
    modifier: Modifier = Modifier
) {
    val reducedMotion = rememberReducedMotion()
    val accent = MaterialTheme.colorScheme.primary
    val ringColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.42f)
    val surfaceContainer = MaterialTheme.colorScheme.surfaceVariant
    val borderOutline = MaterialTheme.colorScheme.outline
    val orbitAngle = if (reducedMotion) {
        0.6f
    } else {
        val transition = rememberInfiniteTransition(label = "emptyStateOrbit")
        val value by transition.animateFloat(
            initialValue = 0f,
            targetValue = (2f * PI).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 7200, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "emptyOrbitAngle"
        )
        value
    }

    Column(
        modifier = modifier.padding(horizontal = 32.dp, vertical = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Canvas(modifier = Modifier.size(72.dp)) {
            val c = Offset(size.width / 2f, size.height / 2f)
            val bgR = size.minDimension * 0.46f
            val r = size.minDimension * 0.36f
            drawCircle(
                color = surfaceContainer,
                radius = bgR,
                center = c
            )
            drawCircle(
                color = borderOutline,
                radius = bgR,
                center = c,
                style = Stroke(width = 1.2.dp.toPx())
            )
            drawCircle(
                color = ringColor,
                radius = r,
                center = c,
                style = Stroke(width = 1.6.dp.toPx())
            )
            // Subtle orbiting starlight accent along the outer ring
            val satX = c.x + r * cos(orbitAngle)
            val satY = c.y + r * sin(orbitAngle)
            drawCircle(
                color = LumaMotion.OrbitPink.copy(alpha = 0.45f),
                radius = 4.5.dp.toPx(),
                center = Offset(satX, satY)
            )
            drawCircle(
                color = accent,
                radius = 2.4.dp.toPx(),
                center = Offset(satX, satY)
            )
            when (kind) {
                EmptyIllustrationKind.BOOKMARKS -> {
                    val d = 11.dp.toPx()
                    val inner = 3.4.dp.toPx()
                    val star = Path().apply {
                        moveTo(c.x, c.y - d)
                        lineTo(c.x + inner, c.y - inner)
                        lineTo(c.x + d, c.y)
                        lineTo(c.x + inner, c.y + inner)
                        lineTo(c.x, c.y + d)
                        lineTo(c.x - inner, c.y + inner)
                        lineTo(c.x - d, c.y)
                        lineTo(c.x - inner, c.y - inner)
                        close()
                    }
                    drawPath(star, color = accent)
                }
                EmptyIllustrationKind.HISTORY -> {
                    drawLine(
                        color = accent,
                        start = c,
                        end = Offset(c.x, c.y - 10.dp.toPx()),
                        strokeWidth = 2.4.dp.toPx()
                    )
                    drawLine(
                        color = accent,
                        start = c,
                        end = Offset(c.x + 8.dp.toPx(), c.y + 4.dp.toPx()),
                        strokeWidth = 2.4.dp.toPx()
                    )
                }
                EmptyIllustrationKind.DOWNLOADS -> {
                    drawLine(
                        color = accent,
                        start = Offset(c.x, c.y - 11.dp.toPx()),
                        end = Offset(c.x, c.y + 7.dp.toPx()),
                        strokeWidth = 2.5.dp.toPx()
                    )
                    drawLine(
                        color = accent,
                        start = Offset(c.x - 7.dp.toPx(), c.y + 1.dp.toPx()),
                        end = Offset(c.x, c.y + 8.dp.toPx()),
                        strokeWidth = 2.5.dp.toPx()
                    )
                    drawLine(
                        color = accent,
                        start = Offset(c.x + 7.dp.toPx(), c.y + 1.dp.toPx()),
                        end = Offset(c.x, c.y + 8.dp.toPx()),
                        strokeWidth = 2.5.dp.toPx()
                    )
                    drawLine(
                        color = accent,
                        start = Offset(c.x - 9.dp.toPx(), c.y + 12.dp.toPx()),
                        end = Offset(c.x + 9.dp.toPx(), c.y + 12.dp.toPx()),
                        strokeWidth = 2.2.dp.toPx()
                    )
                }
                EmptyIllustrationKind.TABS -> {
                    drawCircle(color = accent, radius = 6.dp.toPx(), center = c)
                }
            }
        }
        Spacer(modifier = Modifier.height(14.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center
        )
        if (subtitle.isNotBlank()) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
    }
}
