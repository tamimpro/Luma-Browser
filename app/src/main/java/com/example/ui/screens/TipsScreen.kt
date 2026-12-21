package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.ExitToApp
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.BrightnessLow
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PlayCircleOutline
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.BrowserTip
import com.example.core.LumaThemeMode
import com.example.core.TipAction
import com.example.core.TipCatalog
import com.example.ui.components.LumaMotion
import com.example.ui.components.StarfieldBackdrop
import com.example.ui.components.pressScale
import com.example.ui.components.rememberReducedMotion
import com.example.ui.theme.LumaSpace
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.random.Random

private data class ParallaxStar(
    val xFrac: Float,
    val yFrac: Float,
    val radiusDp: Float,
    val depth: Float,
    val phase: Float
)

@Composable
fun TipsScreen(
    themeMode: LumaThemeMode,
    initialLastSeenIndex: Int,
    onTipPageSettled: (Int) -> Unit,
    onTryAction: (TipAction) -> Unit,
    onBack: () -> Unit
) {
    val tips = TipCatalog.tips
    val startPage = remember(initialLastSeenIndex) { TipCatalog.initialPageFor(initialLastSeenIndex) }
    val pagerState = rememberPagerState(initialPage = startPage, pageCount = { tips.size })
    val scope = rememberCoroutineScope()
    val reducedMotion = rememberReducedMotion()
    val isLight = themeMode == LumaThemeMode.LUNAR_LIGHT
    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary

    var deckEntered by remember { mutableStateOf(reducedMotion) }
    LaunchedEffect(reducedMotion) {
        if (!reducedMotion) {
            delay(40L)
            deckEntered = true
        } else {
            deckEntered = true
        }
    }

    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.settledPage }
            .distinctUntilChanged()
            .collect { settled ->
                onTipPageSettled(settled)
            }
    }

    BackHandler(onBack = onBack)

    val parallaxStars = remember {
        val rng = Random(9187)
        List(36) {
            ParallaxStar(
                xFrac = rng.nextFloat(),
                yFrac = rng.nextFloat(),
                radiusDp = 0.8f + rng.nextFloat() * 1.4f,
                depth = 0.25f + rng.nextFloat() * 0.75f,
                phase = rng.nextFloat() * (2f * PI.toFloat())
            )
        }
    }

    val breathePhase = if (reducedMotion) {
        0.5f
    } else {
        val infinite = rememberInfiniteTransition(label = "tipsGlow")
        val value by infinite.animateFloat(
            initialValue = 0f,
            targetValue = (2f * PI).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 7200, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "tipsGlowPhase"
        )
        value
    }

    val scrollPosition = pagerState.currentPage + pagerState.currentPageOffsetFraction
    val normalizedProgress = if (tips.size <= 1) 0f else (scrollPosition / (tips.size - 1).toFloat()).coerceIn(0f, 1f)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .testTag("tips_screen")
    ) {
        StarfieldBackdrop(
            themeMode = themeMode,
            isPrivateMode = false,
            modifier = Modifier.fillMaxSize()
        )

        // Theme-matched parallax nebula aura & twinkling stars driven by pager offset on GPU only.
        if (!reducedMotion || !isLight) {
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = if (isLight) 0.45f else 0.92f }
            ) {
                val shiftX = if (reducedMotion) 0f else (0.5f - normalizedProgress) * size.width * 0.35f
                val pulse = if (reducedMotion) 0.5f else (sin(breathePhase) + 1f) * 0.5f

                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            primary.copy(alpha = if (isLight) 0.14f else 0.24f + 0.08f * pulse),
                            Color.Transparent
                        ),
                        center = Offset(size.width * 0.5f + shiftX, size.height * 0.30f),
                        radius = size.minDimension * (0.72f + 0.06f * pulse)
                    ),
                    center = Offset(size.width * 0.5f + shiftX, size.height * 0.30f),
                    radius = size.minDimension * 0.78f
                )

                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            secondary.copy(alpha = if (isLight) 0.10f else 0.18f + 0.06f * (1f - pulse)),
                            Color.Transparent
                        ),
                        center = Offset(size.width * 0.5f - shiftX * 0.8f, size.height * 0.72f),
                        radius = size.minDimension * 0.62f
                    ),
                    center = Offset(size.width * 0.5f - shiftX * 0.8f, size.height * 0.72f),
                    radius = size.minDimension * 0.66f
                )

                if (!isLight && themeMode != LumaThemeMode.AMOLED_BLACK) {
                    parallaxStars.forEach { star ->
                        val rawX = star.xFrac * size.width + (if (reducedMotion) 0f else shiftX * star.depth * 0.65f)
                        val wrappedX = ((rawX % size.width) + size.width) % size.width
                        val y = star.yFrac * size.height
                        val twinkle = if (reducedMotion) 0.6f else 0.35f + 0.65f * ((sin(breathePhase * 1.4f + star.phase) + 1f) * 0.5f)
                        drawCircle(
                            color = if (star.depth > 0.75f) primary.copy(alpha = 0.5f * twinkle) else Color.White.copy(alpha = 0.42f * twinkle),
                            radius = star.radiusDp.dp.toPx(),
                            center = Offset(wrappedX, y)
                        )
                    }
                }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            // Top bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("tips_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Back",
                        tint = MaterialTheme.colorScheme.onBackground
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Tips and Highlights",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${pagerState.currentPage + 1} of ${tips.size}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.74f)
                    )
                }
                TextButton(
                    onClick = {
                        onTipPageSettled(tips.lastIndex)
                        onBack()
                    },
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("tips_skip_button")
                ) {
                    Text(
                        text = "Skip",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }

            // Pager content area adapting to portrait & landscape cleanly.
            BoxWithConstraints(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                val isCompactLandscape = maxWidth > maxHeight && maxHeight < 500.dp
                val pagePadding = if (isCompactLandscape) {
                    PaddingValues(horizontal = 36.dp, vertical = 4.dp)
                } else {
                    PaddingValues(horizontal = 24.dp, vertical = 12.dp)
                }

                val flingBehavior = PagerDefaults.flingBehavior(
                    state = pagerState,
                    snapPositionalThreshold = 0.28f,
                    snapAnimationSpec = if (reducedMotion) {
                        spring(stiffness = Spring.StiffnessHigh)
                    } else {
                        spring(dampingRatio = 0.82f, stiffness = Spring.StiffnessMediumLow)
                    }
                )

                HorizontalPager(
                    state = pagerState,
                    contentPadding = pagePadding,
                    pageSpacing = 16.dp,
                    flingBehavior = flingBehavior,
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("tips_pager")
                ) { page ->
                    val tip = tips[page]
                    val pageOffset = (pagerState.currentPage - page) + pagerState.currentPageOffsetFraction
                    val absOffset = abs(pageOffset).coerceIn(0f, 1f)
                    val cardScale = if (reducedMotion) 1f else 1f - 0.08f * absOffset
                    val cardAlpha = if (reducedMotion) 1f else 1f - 0.32f * absOffset
                    val isCurrent = page == pagerState.settledPage

                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                scaleX = cardScale
                                scaleY = cardScale
                                alpha = cardAlpha
                                if (!reducedMotion) {
                                    translationY = absOffset * 18f
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        TipHeroCard(
                            tip = tip,
                            icon = tipIconFor(tip.id),
                            accentColor = if (page % 2 == 0) primary else secondary,
                            isCurrent = isCurrent && deckEntered,
                            isLightTheme = isLight,
                            compactLandscape = isCompactLandscape,
                            reducedMotion = reducedMotion,
                            pageOffset = pageOffset,
                            pulsePhase = breathePhase,
                            onTryAction = onTryAction
                        )
                    }
                }
            }

            // Bottom progress dots & navigation controls
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = LumaSpace.lg, vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.testTag("tips_progress_dots")
                ) {
                    tips.indices.forEach { idx ->
                        val active = idx == pagerState.currentPage
                        val dotWidth by animateDpAsState(
                            targetValue = if (active) 22.dp else 6.dp,
                            animationSpec = LumaMotion.springSnappy(reducedMotion),
                            label = "tipDotWidth"
                        )
                        val dotColor by animateColorAsState(
                            targetValue = if (active) primary else MaterialTheme.colorScheme.onBackground.copy(alpha = 0.28f),
                            animationSpec = LumaMotion.spec(reducedMotion, 200),
                            label = "tipDotColor"
                        )
                        Box(
                            modifier = Modifier
                                .height(6.dp)
                                .width(dotWidth)
                                .clip(CircleShape)
                                .background(dotColor)
                        )
                    }
                }

                val isFirst = pagerState.currentPage == 0
                val isLast = pagerState.currentPage == tips.lastIndex
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 560.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(
                        enabled = !isFirst,
                        onClick = {
                            scope.launch {
                                val target = (pagerState.currentPage - 1).coerceAtLeast(0)
                                if (reducedMotion) pagerState.scrollToPage(target)
                                else pagerState.animateScrollToPage(
                                    target,
                                    animationSpec = spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow)
                                )
                            }
                        },
                        border = BorderStroke(
                            1.dp,
                            MaterialTheme.colorScheme.outline.copy(alpha = if (isFirst) 0.35f else 0.8f)
                        ),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("tips_prev_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Previous")
                    }

                    Spacer(modifier = Modifier.weight(1f))

                    Button(
                        onClick = {
                            if (isLast) {
                                onTipPageSettled(tips.lastIndex)
                                onBack()
                            } else {
                                scope.launch {
                                    val target = (pagerState.currentPage + 1).coerceAtMost(tips.lastIndex)
                                    if (reducedMotion) pagerState.scrollToPage(target)
                                    else pagerState.animateScrollToPage(
                                        target,
                                        animationSpec = spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow)
                                    )
                                }
                            }
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag(if (isLast) "tips_done_button" else "tips_next_button")
                    ) {
                        Text(if (isLast) "Done" else "Next")
                        Spacer(modifier = Modifier.width(6.dp))
                        Icon(
                            imageVector = if (isLast) Icons.Rounded.Check else Icons.AutoMirrored.Rounded.ArrowForward,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TipHeroCard(
    tip: BrowserTip,
    icon: ImageVector,
    accentColor: Color,
    isCurrent: Boolean,
    isLightTheme: Boolean,
    compactLandscape: Boolean,
    reducedMotion: Boolean,
    pageOffset: Float,
    pulsePhase: Float,
    onTryAction: (TipAction) -> Unit
) {
    val cardBg = if (isLightTheme) {
        MaterialTheme.colorScheme.surface.copy(alpha = 0.94f)
    } else {
        MaterialTheme.colorScheme.surface.copy(alpha = 0.88f)
    }
    val glowPulse = if (reducedMotion) 0.5f else (sin(pulsePhase) + 1f) * 0.5f
    val staggerScale by animateFloatAsState(
        targetValue = if (isCurrent) 1f else 0.95f,
        animationSpec = LumaMotion.springCard(reducedMotion),
        label = "tipHeroScale"
    )
    val scrollState = rememberScrollState()

    Surface(
        shape = RoundedCornerShape(28.dp),
        color = cardBg,
        border = BorderStroke(
            width = 1.dp,
            brush = Brush.linearGradient(
                colors = listOf(
                    accentColor.copy(alpha = 0.65f),
                    MaterialTheme.colorScheme.outline.copy(alpha = 0.45f),
                    accentColor.copy(alpha = 0.25f)
                )
            )
        ),
        shadowElevation = if (isLightTheme) 6.dp else 14.dp,
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = if (compactLandscape) 660.dp else 440.dp)
            .testTag("tip_card_${tip.id}")
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            // Subtle inner corner radiance
            Canvas(
                modifier = Modifier
                    .matchParentSize()
                    .graphicsLayer {
                        if (!reducedMotion) {
                            translationX = -pageOffset * 28f
                        }
                    }
            ) {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            accentColor.copy(alpha = (if (isLightTheme) 0.12f else 0.22f) + 0.05f * glowPulse),
                            Color.Transparent
                        ),
                        center = Offset(size.width * 0.5f, size.height * 0.22f),
                        radius = size.minDimension * 0.72f
                    ),
                    center = Offset(size.width * 0.5f, size.height * 0.22f),
                    radius = size.minDimension * 0.75f
                )
            }

            if (compactLandscape) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(scrollState)
                        .padding(horizontal = 24.dp, vertical = 20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(22.dp)
                ) {
                    TipIconMedallion(
                        icon = icon,
                        accentColor = accentColor,
                        glowPulse = glowPulse,
                        reducedMotion = reducedMotion,
                        modifier = Modifier.graphicsLayer {
                            scaleX = staggerScale
                            scaleY = staggerScale
                        }
                    )
                    TipTextAndActionBlock(
                        tip = tip,
                        accentColor = accentColor,
                        isCurrent = isCurrent,
                        reducedMotion = reducedMotion,
                        horizontalAlignment = Alignment.Start,
                        textAlign = TextAlign.Start,
                        onTryAction = onTryAction,
                        modifier = Modifier.weight(1f)
                    )
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(scrollState)
                        .padding(horizontal = 24.dp, vertical = 30.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    TipIconMedallion(
                        icon = icon,
                        accentColor = accentColor,
                        glowPulse = glowPulse,
                        reducedMotion = reducedMotion,
                        modifier = Modifier.graphicsLayer {
                            scaleX = staggerScale
                            scaleY = staggerScale
                        }
                    )
                    TipTextAndActionBlock(
                        tip = tip,
                        accentColor = accentColor,
                        isCurrent = isCurrent,
                        reducedMotion = reducedMotion,
                        horizontalAlignment = Alignment.CenterHorizontally,
                        textAlign = TextAlign.Center,
                        onTryAction = onTryAction,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}

@Composable
private fun TipIconMedallion(
    icon: ImageVector,
    accentColor: Color,
    glowPulse: Float,
    reducedMotion: Boolean,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier.size(104.dp),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val r = size.minDimension * 0.5f
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        accentColor.copy(alpha = if (reducedMotion) 0.24f else 0.22f + 0.16f * glowPulse),
                        Color.Transparent
                    ),
                    center = center,
                    radius = r
                ),
                radius = r
            )
        }
        Box(
            modifier = Modifier
                .size(72.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(accentColor.copy(alpha = 0.18f))
                .border(
                    width = 1.2.dp,
                    color = accentColor.copy(alpha = 0.55f),
                    shape = RoundedCornerShape(22.dp)
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = accentColor,
                modifier = Modifier.size(34.dp)
            )
        }
    }
}

@Composable
private fun TipTextAndActionBlock(
    tip: BrowserTip,
    accentColor: Color,
    isCurrent: Boolean,
    reducedMotion: Boolean,
    horizontalAlignment: Alignment.Horizontal,
    textAlign: TextAlign,
    onTryAction: (TipAction) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        horizontalAlignment = horizontalAlignment,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        AnimatedVisibility(
            visible = isCurrent || reducedMotion,
            enter = fadeIn(LumaMotion.spec(reducedMotion, 220, 40)) +
                slideInVertically(LumaMotion.spec(reducedMotion, 240, 40)) { it / 2 }
        ) {
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = accentColor.copy(alpha = 0.15f)
            ) {
                Text(
                    text = tip.eyebrow.uppercase(),
                    style = MaterialTheme.typography.labelSmall.copy(
                        letterSpacing = 1.4.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    color = accentColor,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                )
            }
        }

        AnimatedVisibility(
            visible = isCurrent || reducedMotion,
            enter = fadeIn(LumaMotion.spec(reducedMotion, 240, 80)) +
                slideInVertically(LumaMotion.spec(reducedMotion, 260, 80)) { it / 2 }
        ) {
            Text(
                text = tip.title,
                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = textAlign
            )
        }

        AnimatedVisibility(
            visible = isCurrent || reducedMotion,
            enter = fadeIn(LumaMotion.spec(reducedMotion, 260, 120)) +
                slideInVertically(LumaMotion.spec(reducedMotion, 280, 120)) { it / 3 }
        ) {
            Text(
                text = tip.description,
                style = MaterialTheme.typography.bodyLarge.copy(lineHeight = 23.sp),
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.84f),
                textAlign = textAlign
            )
        }

        val action = tip.action
        val actionLabel = tip.actionLabel
        if (action != null && !actionLabel.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(2.dp))
            AnimatedVisibility(
                visible = isCurrent || reducedMotion,
                enter = fadeIn(LumaMotion.spec(reducedMotion, 260, 160)) +
                    slideInVertically(LumaMotion.spec(reducedMotion, 260, 160)) { it / 2 }
            ) {
                val interaction = remember { MutableInteractionSource() }
                OutlinedButton(
                    onClick = { onTryAction(action) },
                    interactionSource = interaction,
                    border = BorderStroke(1.2.dp, accentColor.copy(alpha = 0.72f)),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .pressScale(interaction, 0.96f)
                        .testTag("tip_try_it_${tip.id}")
                ) {
                    Text(
                        text = actionLabel,
                        color = accentColor,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                        contentDescription = null,
                        tint = accentColor,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    }
}

private fun tipIconFor(tipId: String): ImageVector = when (tipId) {
    "tab_groups" -> Icons.Rounded.Layers
    "private_tabs" -> Icons.Rounded.VisibilityOff
    "ad_blocking" -> Icons.Rounded.Shield
    "popup_bypass" -> Icons.Rounded.Block
    "background_play" -> Icons.Rounded.PlayCircleOutline
    "fullscreen_gestures" -> Icons.Rounded.Fullscreen
    "download_manager" -> Icons.Rounded.Download
    "secure_dns" -> Icons.Rounded.Dns
    "themes" -> Icons.Rounded.Palette
    "settings_search" -> Icons.Rounded.Search
    "update_prompt" -> Icons.Rounded.SystemUpdate
    "default_browser" -> Icons.Rounded.Public
    "ftp_browser" -> Icons.Rounded.FolderOpen
    "aod_vfx" -> Icons.Rounded.BrightnessLow
    "exit_warning" -> Icons.AutoMirrored.Rounded.ExitToApp
    else -> Icons.Rounded.AutoAwesome
}
