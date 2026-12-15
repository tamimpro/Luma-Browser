package com.example.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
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
import com.example.R
import com.example.core.LumaThemeMode
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

private data class StarPoint(
    val xFrac: Float,
    val yFrac: Float,
    val radius: Float,
    val phaseOffset: Float,
    val isAccent: Boolean
)

@Composable
fun StarfieldBackdrop(
    themeMode: LumaThemeMode,
    isPrivateMode: Boolean,
    modifier: Modifier = Modifier
) {
    val stars = remember {
        val rng = Random(4207)
        List(72) {
            StarPoint(
                xFrac = rng.nextFloat(),
                yFrac = rng.nextFloat() * 0.85f,
                radius = 0.9f + rng.nextFloat() * 1.9f,
                phaseOffset = rng.nextFloat() * (2f * PI.toFloat()),
                isAccent = rng.nextFloat() > 0.78f
            )
        }
    }

    val transition = rememberInfiniteTransition(label = "starfield")
    val pulse by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 7000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "starPulse"
    )

    val isLight = !isPrivateMode && themeMode == LumaThemeMode.LUNAR_LIGHT
    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary
    val bg = MaterialTheme.colorScheme.background

    Box(modifier = modifier.fillMaxSize()) {
        if (!isLight && themeMode != LumaThemeMode.AMOLED_BLACK) {
            Image(
                painter = painterResource(id = R.drawable.img_nebula_backdrop_1797276289493),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                alpha = if (isPrivateMode) 0.35f else 0.52f,
                modifier = Modifier.fillMaxSize()
            )
        }

        Canvas(modifier = Modifier.fillMaxSize()) {
            drawRect(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        bg.copy(alpha = if (isLight) 0.95f else 0.28f),
                        bg.copy(alpha = if (isLight) 0.98f else 0.72f),
                        bg
                    )
                )
            )
            if (!isLight) {
                stars.forEach { star ->
                    val alpha = 0.25f + 0.55f * ((sin(pulse + star.phaseOffset) + 1f) * 0.5f)
                    val color = if (star.isAccent) secondary else Color.White
                    drawCircle(
                        color = color.copy(alpha = alpha),
                        radius = star.radius.dp.toPx() * 0.65f,
                        center = Offset(size.width * star.xFrac, size.height * star.yFrac)
                    )
                }
            } else {
                // Subtle orbital rings for Lunar Light
                drawCircle(
                    color = primary.copy(alpha = 0.08f),
                    radius = size.minDimension * 0.45f,
                    center = Offset(size.width * 0.85f, size.height * 0.14f),
                    style = Stroke(width = 1.5.dp.toPx())
                )
                drawCircle(
                    color = secondary.copy(alpha = 0.09f),
                    radius = size.minDimension * 0.28f,
                    center = Offset(size.width * 0.85f, size.height * 0.14f),
                    style = Stroke(width = 1.dp.toPx())
                )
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
    val litColor = Color(0xFFF3F6FF)
    val darkColor = Color(0xFF1A2342)
    val glowColor = MaterialTheme.colorScheme.primary

    Canvas(modifier = modifier) {
        val r = size.minDimension * 0.40f
        val center = Offset(size.width / 2f, size.height / 2f)

        // Subtle lunar halo
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(glowColor.copy(alpha = 0.28f), Color.Transparent),
                center = center,
                radius = r * 1.45f
            ),
            radius = r * 1.45f,
            center = center
        )

        // Dark lunar disc base
        drawCircle(color = darkColor, radius = r, center = center)

        // Terminator polygon approximation for real illumination side
        val p = ((phaseFraction % 1.0) + 1.0) % 1.0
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
            color = litColor.copy(alpha = 0.25f),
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
    subtitle: String,
    modifier: Modifier = Modifier
) {
    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary
    val tertiary = MaterialTheme.colorScheme.tertiary

    Column(
        modifier = modifier.padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Canvas(modifier = Modifier.size(120.dp)) {
            val c = Offset(size.width / 2f, size.height / 2f)
            val maxR = size.minDimension * 0.42f

            // Orbital ring
            drawCircle(
                color = primary.copy(alpha = 0.28f),
                radius = maxR,
                center = c,
                style = Stroke(width = 2.dp.toPx())
            )
            drawCircle(
                color = secondary.copy(alpha = 0.20f),
                radius = maxR * 0.65f,
                center = c,
                style = Stroke(width = 1.5.dp.toPx())
            )

            when (kind) {
                EmptyIllustrationKind.BOOKMARKS -> {
                    // Four-point Polaris star
                    val star = Path().apply {
                        moveTo(c.x, c.y - 24.dp.toPx())
                        lineTo(c.x + 7.dp.toPx(), c.y - 7.dp.toPx())
                        lineTo(c.x + 24.dp.toPx(), c.y)
                        lineTo(c.x + 7.dp.toPx(), c.y + 7.dp.toPx())
                        lineTo(c.x, c.y + 24.dp.toPx())
                        lineTo(c.x - 7.dp.toPx(), c.y + 7.dp.toPx())
                        lineTo(c.x - 24.dp.toPx(), c.y)
                        lineTo(c.x - 7.dp.toPx(), c.y - 7.dp.toPx())
                        close()
                    }
                    drawPath(star, color = primary)
                    drawCircle(secondary, radius = 4.dp.toPx(), center = Offset(c.x + maxR * 0.7f, c.y - maxR * 0.7f))
                }
                EmptyIllustrationKind.HISTORY -> {
                    // Constellation clock arc
                    drawLine(
                        color = secondary,
                        start = c,
                        end = Offset(c.x, c.y - 18.dp.toPx()),
                        strokeWidth = 3.dp.toPx()
                    )
                    drawLine(
                        color = primary,
                        start = c,
                        end = Offset(c.x + 15.dp.toPx(), c.y + 8.dp.toPx()),
                        strokeWidth = 3.dp.toPx()
                    )
                    drawCircle(tertiary, radius = 5.dp.toPx(), center = c)
                }
                EmptyIllustrationKind.DOWNLOADS -> {
                    // Falling meteor arrow into capsule
                    drawLine(
                        color = secondary,
                        start = Offset(c.x, c.y - 20.dp.toPx()),
                        end = Offset(c.x, c.y + 12.dp.toPx()),
                        strokeWidth = 3.5.dp.toPx()
                    )
                    drawLine(
                        color = secondary,
                        start = Offset(c.x - 10.dp.toPx(), c.y + 3.dp.toPx()),
                        end = Offset(c.x, c.y + 14.dp.toPx()),
                        strokeWidth = 3.5.dp.toPx()
                    )
                    drawLine(
                        color = secondary,
                        start = Offset(c.x + 10.dp.toPx(), c.y + 3.dp.toPx()),
                        end = Offset(c.x, c.y + 14.dp.toPx()),
                        strokeWidth = 3.5.dp.toPx()
                    )
                    drawCircle(primary, radius = 4.dp.toPx(), center = Offset(c.x - maxR * 0.65f, c.y - maxR * 0.55f))
                }
                EmptyIllustrationKind.TABS -> {
                    drawCircle(primary, radius = 12.dp.toPx(), center = c)
                    drawCircle(secondary, radius = 5.dp.toPx(), center = Offset(c.x + maxR, c.y))
                    drawCircle(tertiary, radius = 4.dp.toPx(), center = Offset(c.x - maxR * 0.7f, c.y - maxR * 0.7f))
                }
            }
        }
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}
