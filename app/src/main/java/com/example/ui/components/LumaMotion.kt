package com.example.ui.components

import android.content.Context
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.core.SafeUtils

@Composable
fun rememberReducedMotion(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        SafeUtils.safeCall("LumaMotion", false) {
            val scale = Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f
            )
            val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
            val powerSave = pm?.isPowerSaveMode == true
            LumaMotion.shouldReduceMotion(animatorScale = scale, isPowerSaveMode = powerSave)
        }
    }
}

object LumaMotion {
    const val SHORT_MS = 160
    const val MEDIUM_MS = 230
    const val EMPHASIZED_MS = 310

    // Brand astronomy orbital accent colors matching the glowing globe + pink-white orbit ring
    val OrbitBlue = Color(0xFF4F8BFF)
    val OrbitPink = Color(0xFFFF72B6)
    val StarlightWhite = Color(0xFFF5F8FF)

    fun shouldReduceMotion(animatorScale: Float, isPowerSaveMode: Boolean): Boolean {
        return animatorScale <= 0f || isPowerSaveMode
    }

    fun <T> spec(
        reducedMotion: Boolean,
        durationMillis: Int = MEDIUM_MS,
        delayMillis: Int = 0,
        easing: Easing = FastOutSlowInEasing
    ): FiniteAnimationSpec<T> {
        return if (reducedMotion) snap() else tween(durationMillis.coerceIn(120, 350), delayMillis, easing)
    }

    fun <T> springCard(reducedMotion: Boolean): FiniteAnimationSpec<T> {
        return if (reducedMotion) {
            snap()
        } else {
            spring(
                dampingRatio = Spring.DampingRatioLowBouncy,
                stiffness = Spring.StiffnessMediumLow
            )
        }
    }

    fun <T> springSnappy(reducedMotion: Boolean): FiniteAnimationSpec<T> {
        return if (reducedMotion) {
            snap()
        } else {
            spring(
                dampingRatio = Spring.DampingRatioNoBouncy,
                stiffness = Spring.StiffnessMedium
            )
        }
    }

    fun <T> orbSpring(reducedMotion: Boolean): FiniteAnimationSpec<T> {
        return if (reducedMotion) {
            snap()
        } else {
            spring(
                dampingRatio = 0.78f,
                stiffness = 420f
            )
        }
    }

    fun pillEnter(reducedMotion: Boolean): EnterTransition {
        return fadeIn(spec(reducedMotion, SHORT_MS)) +
            scaleIn(initialScale = 0.94f, animationSpec = spec(reducedMotion, MEDIUM_MS)) +
            slideInVertically(animationSpec = spec(reducedMotion, MEDIUM_MS)) { it / 3 }
    }

    fun pillExit(reducedMotion: Boolean): ExitTransition {
        return fadeOut(spec(reducedMotion, SHORT_MS)) +
            scaleOut(targetScale = 0.95f, animationSpec = spec(reducedMotion, SHORT_MS)) +
            slideOutVertically(animationSpec = spec(reducedMotion, SHORT_MS)) { it / 3 }
    }
}

fun Modifier.pressScale(
    interactionSource: InteractionSource,
    pressedScale: Float = 0.96f
): Modifier = composed {
    val reducedMotion = rememberReducedMotion()
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) pressedScale else 1f,
        animationSpec = LumaMotion.orbSpring(reducedMotion),
        label = "pressScale"
    )
    this.graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

/**
 * Lightweight astronomy orbital page/download progress bar with a comet-star tip.
 * GPU-composited drawing only, zero layout thrash, automatically static under reduced motion.
 */
@Composable
fun OrbitalProgressBar(
    progress: Float,
    reducedMotion: Boolean,
    modifier: Modifier = Modifier,
    height: Dp = 3.dp
) {
    val primary = MaterialTheme.colorScheme.primary
    val clamped = progress.coerceIn(0.03f, 1f)
    val sweepPhase = if (reducedMotion) {
        0.5f
    } else {
        val transition = rememberInfiniteTransition(label = "orbitalProgress")
        val value by transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1250, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "orbitalSweep"
        )
        value
    }

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
    ) {
        val barH = size.height
        val radius = CornerRadius(barH / 2f, barH / 2f)
        drawRoundRect(
            color = primary.copy(alpha = 0.14f),
            size = Size(size.width, barH),
            cornerRadius = radius
        )
        val fillW = (size.width * clamped).coerceAtLeast(barH * 2f)
        val highlightX = fillW * sweepPhase
        val brush = Brush.horizontalGradient(
            colors = listOf(
                primary,
                LumaMotion.OrbitPink.copy(alpha = 0.88f),
                LumaMotion.StarlightWhite
            ),
            startX = (highlightX - fillW * 0.65f).coerceAtLeast(0f),
            endX = fillW
        )
        drawRoundRect(
            brush = brush,
            size = Size(fillW, barH),
            cornerRadius = radius
        )
        if (!reducedMotion && clamped < 0.99f) {
            drawCircle(
                color = LumaMotion.StarlightWhite.copy(alpha = 0.88f),
                radius = barH * 0.9f,
                center = Offset(fillW.coerceAtMost(size.width - barH), barH / 2f)
            )
        }
    }
}

/**
 * Subtle starlight pulse dot for active downloads, badges, and live indicators.
 */
@Composable
fun StarlightPulseDot(
    color: Color,
    reducedMotion: Boolean,
    modifier: Modifier = Modifier,
    size: Dp = 10.dp
) {
    val pulse = if (reducedMotion) {
        0.4f
    } else {
        val transition = rememberInfiniteTransition(label = "starlightPulse")
        val value by transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1400, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "starlightPulseValue"
        )
        value
    }
    Canvas(modifier = modifier.size(size)) {
        val center = Offset(this.size.width / 2f, this.size.height / 2f)
        val baseR = this.size.minDimension * 0.28f
        if (!reducedMotion) {
            drawCircle(
                color = color.copy(alpha = 0.14f + 0.24f * pulse),
                radius = baseR * (1.35f + 0.45f * pulse),
                center = center
            )
        }
        drawCircle(
            color = color,
            radius = baseR,
            center = center
        )
    }
}

