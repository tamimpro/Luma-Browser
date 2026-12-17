package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.WbTwilight
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.core.AstronomySnapshot
import com.example.core.LumaThemeMode
import com.example.data.ShortcutEntity
import com.example.ui.components.LumaMotion
import com.example.ui.components.MoonPhaseCanvas
import com.example.ui.components.SiteFavicon
import com.example.ui.components.StarfieldBackdrop
import com.example.ui.components.StarlightPulseDot
import com.example.ui.components.pressScale
import com.example.ui.components.rememberReducedMotion
import com.example.ui.theme.LumaSpace

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HomepageScreen(
    isPrivate: Boolean,
    themeMode: LumaThemeMode,
    astronomy: AstronomySnapshot,
    shortcuts: List<ShortcutEntity>,
    entranceReady: Boolean,
    playEntranceAnimation: Boolean,
    onEntranceAnimationPlayed: () -> Unit,
    onRequestLocation: () -> Unit,
    onOpenShortcut: (ShortcutEntity) -> Unit,
    onLongPressShortcut: (ShortcutEntity) -> Unit,
    onAddShortcut: () -> Unit,
    isKeyboardOrEditorOpen: Boolean = false,
    bottomChromePadding: Dp = 96.dp,
    modifier: Modifier = Modifier
) {
    val reducedMotion = rememberReducedMotion()
    val listState = rememberLazyListState()
    val parallaxOffsetPx by remember {
        derivedStateOf {
            (listState.firstVisibleItemIndex * 120f + listState.firstVisibleItemScrollOffset * 0.14f)
                .coerceIn(0f, 140f)
        }
    }
    var revealed by remember {
        mutableStateOf(reducedMotion || !playEntranceAnimation)
    }
    LaunchedEffect(entranceReady, playEntranceAnimation, reducedMotion) {
        when {
            reducedMotion -> {
                revealed = true
                if (playEntranceAnimation) onEntranceAnimationPlayed()
            }
            !playEntranceAnimation -> {
                revealed = true
            }
            entranceReady -> {
                revealed = true
                kotlinx.coroutines.delay(340L)
                onEntranceAnimationPlayed()
            }
        }
    }

    val skyCardAlpha by animateFloatAsState(
        targetValue = if (isKeyboardOrEditorOpen) 0.42f else 1f,
        animationSpec = LumaMotion.spec(reducedMotion, durationMillis = 220),
        label = "skyCardKeyboardAlpha"
    )
    val skyCardLiftDp by animateDpAsState(
        targetValue = if (isKeyboardOrEditorOpen) (-10).dp else 0.dp,
        animationSpec = LumaMotion.spec(reducedMotion, durationMillis = 240),
        label = "skyCardKeyboardLift"
    )

    Box(modifier = modifier.fillMaxSize()) {
        StarfieldBackdrop(
            themeMode = themeMode,
            isPrivateMode = isPrivate,
            modifier = Modifier.graphicsLayer {
                if (!reducedMotion) {
                    translationY = -parallaxOffsetPx
                }
            }
        )

        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding(),
            contentPadding = PaddingValues(
                start = LumaSpace.lg,
                end = LumaSpace.lg,
                top = LumaSpace.lg,
                bottom = bottomChromePadding + LumaSpace.xl
            ),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            item {
                Column(
                    modifier = Modifier
                        .widthIn(max = 580.dp)
                        .fillMaxWidth()
                ) {
                    // Clean, balanced LumaBrowser brand header (single bottom address bar & menu live below)
                    AnimatedVisibility(
                        visible = revealed,
                        enter = fadeIn(LumaMotion.spec(reducedMotion, durationMillis = 240)) +
                            slideInVertically(
                                initialOffsetY = { -it / 5 },
                                animationSpec = LumaMotion.spec(reducedMotion, durationMillis = 260)
                            )
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = LumaSpace.xs)
                                .testTag("homepage_brand_header"),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Image(
                                    painter = painterResource(id = R.drawable.ic_luma_logo),
                                    contentDescription = "LumaBrowser",
                                    modifier = Modifier
                                        .size(36.dp)
                                        .clip(CircleShape)
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Column {
                                    Text(
                                        text = "LumaBrowser",
                                        style = MaterialTheme.typography.titleLarge,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onBackground
                                    )
                                    Text(
                                        text = if (isPrivate) "Private session" else "Fast • Private • Ad-free",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }

                            androidx.compose.animation.AnimatedVisibility(
                                visible = isPrivate,
                                enter = LumaMotion.pillEnter(reducedMotion),
                                exit = LumaMotion.pillExit(reducedMotion)
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(50),
                                    color = MaterialTheme.colorScheme.primaryContainer,
                                    modifier = Modifier.border(
                                        1.dp,
                                        MaterialTheme.colorScheme.primary.copy(alpha = 0.48f),
                                        RoundedCornerShape(50)
                                    )
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        StarlightPulseDot(
                                            color = MaterialTheme.colorScheme.primary,
                                            reducedMotion = reducedMotion,
                                            size = 8.dp
                                        )
                                        Spacer(modifier = Modifier.width(5.dp))
                                        Icon(
                                            imageVector = Icons.Rounded.VisibilityOff,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Spacer(modifier = Modifier.width(5.dp))
                                        Text(
                                            text = "Private",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer
                                        )
                                    }
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(LumaSpace.lg))

                    // Shortcuts Header
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Shortcuts",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        TextButton(
                            onClick = onAddShortcut,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("add_shortcut_button")
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Add", style = MaterialTheme.typography.labelLarge)
                        }
                    }

                    Spacer(modifier = Modifier.height(LumaSpace.sm))

                    // Even 4-column shortcut grid with real favicons and 2-line readable labels
                    val rows = shortcuts.chunked(4)
                    if (rows.isEmpty()) {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surface,
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(16.dp))
                                .clip(RoundedCornerShape(16.dp))
                                .clickable { onAddShortcut() }
                        ) {
                            Text(
                                text = "No shortcuts pinned. Tap Add to pin a site.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(LumaSpace.lg)
                            )
                        }
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(LumaSpace.sm)) {
                            rows.forEachIndexed { rowIdx, rowItems ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(LumaSpace.sm)
                                ) {
                                    rowItems.forEachIndexed { colIdx, item ->
                                        val globalIdx = rowIdx * 4 + colIdx
                                        AnimatedVisibility(
                                            visible = revealed,
                                            enter = if (reducedMotion) {
                                                fadeIn(LumaMotion.spec(true))
                                            } else {
                                                fadeIn(
                                                    LumaMotion.spec(
                                                        reducedMotion = false,
                                                        durationMillis = 220,
                                                        delayMillis = (globalIdx * 18).coerceAtMost(180)
                                                    )
                                                ) + scaleIn(
                                                    initialScale = 0.9f,
                                                    animationSpec = LumaMotion.spec(
                                                        reducedMotion = false,
                                                        durationMillis = 220,
                                                        delayMillis = (globalIdx * 18).coerceAtMost(180)
                                                    )
                                                )
                                            },
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            ShortcutTile(
                                                shortcut = item,
                                                onClick = { onOpenShortcut(item) },
                                                onLongClick = { onLongPressShortcut(item) },
                                                modifier = Modifier.fillMaxWidth()
                                            )
                                        }
                                    }
                                    repeat(4 - rowItems.size) {
                                        Spacer(modifier = Modifier.weight(1f))
                                    }
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(LumaSpace.xl))

                    // Live Astronomy Widget Card with fade + gentle rise entrance
                    AnimatedVisibility(
                        visible = revealed,
                        enter = fadeIn(LumaMotion.spec(reducedMotion, durationMillis = 280, delayMillis = 60)) +
                            slideInVertically(
                                initialOffsetY = { it / 8 },
                                animationSpec = LumaMotion.spec(reducedMotion, durationMillis = 300, delayMillis = 60)
                            )
                    ) {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surface,
                            modifier = Modifier
                                .fillMaxWidth()
                                .graphicsLayer {
                                    alpha = skyCardAlpha
                                    if (!reducedMotion) {
                                        translationY = skyCardLiftDp.toPx()
                                    }
                                }
                                .border(
                                    1.dp,
                                    MaterialTheme.colorScheme.outline,
                                    RoundedCornerShape(16.dp)
                                )
                                .testTag("astronomy_card")
                        ) {
                            Column(modifier = Modifier.padding(LumaSpace.lg)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    MoonPhaseCanvas(
                                        phaseFraction = astronomy.phaseFraction,
                                        modifier = Modifier.size(52.dp)
                                    )
                                    Spacer(modifier = Modifier.width(LumaSpace.md))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "${astronomy.moonPhaseName} (${astronomy.illuminationPercent}%)",
                                            style = MaterialTheme.typography.titleMedium,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Icon(
                                                imageVector = Icons.Rounded.WbTwilight,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(14.dp)
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(
                                                text = "Sunrise ${astronomy.sunriseTime}  /  Sunset ${astronomy.sunsetTime}",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }

                                HorizontalDivider(
                                    color = MaterialTheme.colorScheme.outline.copy(alpha = 0.65f),
                                    modifier = Modifier.padding(vertical = LumaSpace.md)
                                )

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.AutoAwesome,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(LumaSpace.sm))
                                    Column(modifier = Modifier.weight(1f)) {
                                        val whenLabel = when (astronomy.nextEvent.daysAway) {
                                            0L -> "Tonight"
                                            1L -> "Tomorrow"
                                            else -> "In ${astronomy.nextEvent.daysAway} days"
                                        }
                                        Text(
                                            text = "${astronomy.nextEvent.title} ($whenLabel)",
                                            style = MaterialTheme.typography.labelLarge,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = astronomy.nextEvent.subtitle,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.height(LumaSpace.sm))

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = astronomy.locationLabel,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.weight(1f),
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    TextButton(
                                        onClick = onRequestLocation,
                                        modifier = Modifier.minimumInteractiveComponentSize()
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.MyLocation,
                                            contentDescription = null,
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Update", style = MaterialTheme.typography.labelMedium)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ShortcutTile(
    shortcut: ShortcutEntity,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interaction = remember { MutableInteractionSource() }
    Column(
        modifier = modifier
            .pressScale(interaction, pressedScale = 0.93f)
            .clip(RoundedCornerShape(14.dp))
            .combinedClickable(
                interactionSource = interaction,
                indication = androidx.compose.material3.ripple(),
                onClick = onClick,
                onLongClick = onLongClick
            )
            .padding(vertical = LumaSpace.sm, horizontal = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .border(
                    1.dp,
                    MaterialTheme.colorScheme.outline,
                    RoundedCornerShape(14.dp)
                ),
            contentAlignment = Alignment.Center
        ) {
            SiteFavicon(
                url = shortcut.url,
                title = shortcut.title,
                faviconUrlOverride = shortcut.faviconUrl,
                size = 28.dp,
                cornerRadius = 7.dp
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = shortcut.title,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 11.sp,
                lineHeight = 13.sp
            ),
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )
    }
}
