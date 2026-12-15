package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

/**
 * Fast cold-start splash overlay (< 900ms) with deep space backdrop, star twinkle,
 * Moon/star orbit accent, and soft spring emblem entrance. Never blocks startup if
 * reduced motion is active or when returning from background.
 */
@Composable
fun LumaSplashOverlay(
    visible: Boolean,
    reducedMotion: Boolean,
    onFinished: () -> Unit,
    modifier: Modifier = Modifier
) {
    LaunchedEffect(visible, reducedMotion) {
        if (!visible) return@LaunchedEffect
        if (reducedMotion) {
            onFinished()
        } else {
            delay(680L)
            onFinished()
        }
    }

    AnimatedVisibility(
        visible = visible && !reducedMotion,
        exit = fadeOut(tween(durationMillis = 200)),
        modifier = modifier
    ) {
        val markScale = remember { Animatable(0.78f) }
        val markAlpha = remember { Animatable(0f) }
        val ringAlpha = remember { Animatable(0f) }

        LaunchedEffect(Unit) {
            launch {
                markScale.animateTo(
                    targetValue = 1f,
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioLowBouncy,
                        stiffness = Spring.StiffnessMediumLow
                    )
                )
            }
            launch {
                markAlpha.animateTo(1f, tween(durationMillis = 220))
            }
            launch {
                delay(90L)
                ringAlpha.animateTo(1f, tween(durationMillis = 260))
            }
        }

        val stars = remember {
            val rng = Random(9183)
            List(36) {
                Triple(
                    rng.nextFloat(),
                    rng.nextFloat(),
                    0.7f + rng.nextFloat() * 1.1f
                ) to (rng.nextFloat() * 2f * PI.toFloat())
            }
        }
        val twinkleTransition = rememberInfiniteTransition(label = "splashTwinkle")
        val phase by twinkleTransition.animateFloat(
            initialValue = 0f,
            targetValue = (2f * PI).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1600, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "splashStarPhase"
        )

        val deepBg = Color(0xFF060916)
        val primaryAccent = Color(0xFF8AA8FF)
        val cyanStar = Color(0xFF5EEAD4)

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(deepBg)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onFinished
                ),
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(primaryAccent.copy(alpha = 0.16f), Color.Transparent),
                        center = Offset(size.width * 0.5f, size.height * 0.44f),
                        radius = size.minDimension * 0.58f
                    )
                )
                stars.forEach { (coords, offset) ->
                    val wave = (sin(phase + offset) + 1f) * 0.5f
                    drawCircle(
                        color = Color.White.copy(alpha = 0.14f + 0.42f * wave),
                        radius = coords.third.dp.toPx(),
                        center = Offset(size.width * coords.first, size.height * coords.second)
                    )
                }
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
                modifier = Modifier.graphicsLayer {
                    scaleX = markScale.value
                    scaleY = markScale.value
                    alpha = markAlpha.value
                }
            ) {
                Box(
                    modifier = Modifier.size(116.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Canvas(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer { alpha = ringAlpha.value }
                    ) {
                        val r = size.minDimension * 0.46f
                        val c = Offset(size.width / 2f, size.height / 2f)
                        drawCircle(
                            color = primaryAccent.copy(alpha = 0.32f),
                            radius = r,
                            center = c,
                            style = Stroke(width = 1.5.dp.toPx())
                        )
                        // Crescent moon accent at top-left of orbit
                        val moonCenter = Offset(c.x - r * 0.68f, c.y - r * 0.68f)
                        drawCircle(
                            color = Color(0xFFE9EEFF),
                            radius = 6.dp.toPx(),
                            center = moonCenter
                        )
                        drawCircle(
                            color = deepBg,
                            radius = 5.dp.toPx(),
                            center = Offset(moonCenter.x + 2.6.dp.toPx(), moonCenter.y - 1.6.dp.toPx())
                        )
                        // Four-point star accent at bottom-right of orbit
                        val sc = Offset(c.x + r * 0.72f, c.y + r * 0.64f)
                        val d = 6.5.dp.toPx()
                        val inner = 2.dp.toPx()
                        val starPath = Path().apply {
                            moveTo(sc.x, sc.y - d)
                            lineTo(sc.x + inner, sc.y - inner)
                            lineTo(sc.x + d, sc.y)
                            lineTo(sc.x + inner, sc.y + inner)
                            lineTo(sc.x, sc.y + d)
                            lineTo(sc.x - inner, sc.y + inner)
                            lineTo(sc.x - d, sc.y)
                            lineTo(sc.x - inner, sc.y - inner)
                            close()
                        }
                        drawPath(starPath, color = cyanStar)
                    }

                    Image(
                        painter = painterResource(id = R.drawable.ic_luma_emblem_1797307442693),
                        contentDescription = "LumaBrowser mark",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(76.dp)
                            .clip(RoundedCornerShape(22.dp))
                            .border(
                                width = 1.dp,
                                color = primaryAccent.copy(alpha = 0.45f),
                                shape = RoundedCornerShape(22.dp)
                            )
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                Text(
                    text = "LumaBrowser",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = Color(0xFFEFF3FF)
                )
            }
        }
    }
}
