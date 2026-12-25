package com.example.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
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
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shield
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.AstronomySnapshot
import com.example.core.BrowserTab
import com.example.core.CacheOptimizePolicy
import com.example.core.CacheOptimizeUiState
import com.example.core.LumaThemeMode
import com.example.core.UrlUtils
import com.example.data.ShortcutEntity
import com.example.ui.components.LumaMotion
import com.example.ui.components.MoonPhaseCanvas
import com.example.ui.components.OptimiseBrowserCard
import com.example.ui.components.SiteFavicon
import com.example.ui.components.StarfieldBackdrop
import com.example.ui.components.StarlightPulseDot
import com.example.ui.components.pressScale
import com.example.ui.components.rememberReducedMotion
import com.example.ui.theme.LumaSpace
import com.example.watchmovie.ui.WatchMovieHomeCard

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
    onDismissEditing: () -> Unit = {},
    openWebTabs: List<BrowserTab> = emptyList(),
    onOpenExistingTab: (String) -> Unit = {},
    onOpenWatchMovie: () -> Unit = {},
    privateSearchEngineLabel: String = "Brave (Recommended)",
    privateSelectionNonce: Int = 0,
    onOpenPrivateSearchPicker: () -> Unit = {},
    cacheOptimizeState: CacheOptimizeUiState = CacheOptimizeUiState(),
    onOptimiseBrowser: () -> Unit = {},
    onDismissOptimiseCard: () -> Unit = {},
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
            modifier = Modifier
                .graphicsLayer {
                    if (!reducedMotion) {
                        translationY = -parallaxOffsetPx
                    }
                }
                .then(
                    if (isKeyboardOrEditorOpen) {
                        Modifier.clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = onDismissEditing
                        )
                    } else {
                        Modifier
                    }
                )
        )

        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal)),
            contentPadding = PaddingValues(
                start = LumaSpace.lg,
                end = LumaSpace.lg,
                top = LumaSpace.sm,
                bottom = bottomChromePadding + LumaSpace.xl
            ),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            item {
                val hasArtworkBackdrop = !isPrivate && themeMode.hasArtwork
                val cardSurfaceColor = if (hasArtworkBackdrop) {
                    MaterialTheme.colorScheme.surface.copy(alpha = 0.86f)
                } else {
                    MaterialTheme.colorScheme.surface
                }
                Column(
                    modifier = Modifier
                        .widthIn(max = 640.dp)
                        .fillMaxWidth()
                ) {
                    if (isPrivate) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = LumaSpace.sm),
                            horizontalArrangement = Arrangement.End,
                            verticalAlignment = Alignment.CenterVertically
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

                    AnimatedContent(
                        targetState = isPrivate,
                        transitionSpec = {
                            if (reducedMotion) {
                                fadeIn(LumaMotion.spec(true)) togetherWith fadeOut(LumaMotion.spec(true))
                            } else {
                                (fadeIn(LumaMotion.spec(false, durationMillis = 260)) +
                                    scaleIn(initialScale = 0.96f, animationSpec = LumaMotion.spec(false, durationMillis = 260)))
                                    .togetherWith(fadeOut(LumaMotion.spec(false, durationMillis = 160)))
                            }
                        },
                        label = "privateHomeModeTransition"
                    ) { privateModeActive ->
                        if (privateModeActive) {
                            PrivateSessionHomeContent(
                                privateSearchEngineLabel = privateSearchEngineLabel,
                                privateSelectionNonce = privateSelectionNonce,
                                reducedMotion = reducedMotion,
                                onOpenPrivateSearchPicker = onOpenPrivateSearchPicker
                            )
                        } else {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                if (CacheOptimizePolicy.shouldShowOptimiseCard(
                                        measuredCacheBytes = cacheOptimizeState.measuredCacheBytes,
                                        dismissedForLaunch = cacheOptimizeState.dismissedForLaunch
                                    )
                                ) {
                                    OptimiseBrowserCard(
                                        measuredCacheBytes = cacheOptimizeState.measuredCacheBytes,
                                        onOptimiseClick = onOptimiseBrowser,
                                        onDismissClick = onDismissOptimiseCard,
                                        modifier = Modifier.padding(bottom = LumaSpace.lg)
                                    )
                                }

                                // Shortcuts Header (only shown in normal mode)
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
                                        color = cardSurfaceColor,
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

                                Spacer(modifier = Modifier.height(LumaSpace.lg))
                            }
                        }
                    }

                    if (!isPrivate) {
                        AnimatedVisibility(
                            visible = revealed,
                            enter = fadeIn(LumaMotion.spec(reducedMotion, durationMillis = 260, delayMillis = 40)) +
                                slideInVertically(
                                    initialOffsetY = { it / 10 },
                                    animationSpec = LumaMotion.spec(reducedMotion, durationMillis = 280, delayMillis = 40)
                                )
                        ) {
                            WatchMovieHomeCard(onClick = onOpenWatchMovie)
                        }

                        Spacer(modifier = Modifier.height(LumaSpace.lg))
                    }

                    // Live Astronomy Widget Card (only shown on normal homepage)
                    if (!isPrivate) AnimatedVisibility(
                        visible = revealed,
                        enter = fadeIn(LumaMotion.spec(reducedMotion, durationMillis = 280, delayMillis = 60)) +
                            slideInVertically(
                                initialOffsetY = { it / 8 },
                                animationSpec = LumaMotion.spec(reducedMotion, durationMillis = 300, delayMillis = 60)
                            )
                    ) {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = cardSurfaceColor,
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
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = astronomy.locationLabel,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        val metaLine = buildString {
                                            append(astronomy.sourceLabel)
                                            if (astronomy.calculatedAtLabel.isNotBlank()) {
                                                append(" · ")
                                                append(astronomy.calculatedAtLabel)
                                                append(" ")
                                                append(astronomy.timezoneId.substringAfterLast('/'))
                                            }
                                        }
                                        Text(
                                            text = metaLine,
                                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f),
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.padding(top = 2.dp)
                                        )
                                    }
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

                    if (openWebTabs.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(LumaSpace.xl))
                        Text(
                            text = "Open tabs",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onBackground,
                            modifier = Modifier.padding(bottom = LumaSpace.sm)
                        )
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(LumaSpace.sm),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("home_open_tabs_strip")
                        ) {
                            items(openWebTabs.take(10), key = { it.id }) { tab ->
                                val host = remember(tab.url) { UrlUtils.extractHost(tab.url).ifBlank { "Tab" } }
                                val title = tab.title.ifBlank { host }
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = cardSurfaceColor,
                                    modifier = Modifier
                                        .widthIn(min = 140.dp, max = 210.dp)
                                        .heightIn(min = 52.dp)
                                        .border(
                                            1.dp,
                                            MaterialTheme.colorScheme.outline.copy(alpha = 0.75f),
                                            RoundedCornerShape(14.dp)
                                        )
                                        .clip(RoundedCornerShape(14.dp))
                                        .clickable { onOpenExistingTab(tab.id) }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        SiteFavicon(
                                            url = tab.url,
                                            title = title,
                                            size = 20.dp,
                                            cornerRadius = 5.dp
                                        )
                                        Column(modifier = Modifier.weight(1f, fill = false)) {
                                            Text(
                                                text = title,
                                                style = MaterialTheme.typography.labelMedium,
                                                color = MaterialTheme.colorScheme.onSurface,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = host,
                                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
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
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.88f))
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
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun PrivateSessionHomeContent(
    privateSearchEngineLabel: String,
    privateSelectionNonce: Int,
    reducedMotion: Boolean,
    onOpenPrivateSearchPicker: () -> Unit
) {
    val primaryColor = MaterialTheme.colorScheme.primary
    var reveal by remember(privateSelectionNonce, reducedMotion) {
        mutableStateOf(reducedMotion)
    }
    LaunchedEffect(privateSelectionNonce, reducedMotion) {
        if (reducedMotion) {
            reveal = true
        } else {
            reveal = false
            kotlinx.coroutines.delay(24L)
            reveal = true
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 18.dp, bottom = LumaSpace.lg)
            .testTag("private_mode_home_view"),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        AnimatedVisibility(
            visible = reveal,
            enter = if (reducedMotion) {
                fadeIn(LumaMotion.spec(true))
            } else {
                fadeIn(LumaMotion.spec(false, durationMillis = 260)) +
                    scaleIn(initialScale = 0.88f, animationSpec = LumaMotion.spec(false, durationMillis = 280))
            }
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    modifier = Modifier
                        .size(96.dp)
                        .background(
                            Brush.radialGradient(
                                colors = listOf(
                                    primaryColor.copy(alpha = 0.30f),
                                    primaryColor.copy(alpha = 0.08f),
                                    Color.Transparent
                                )
                            ),
                            shape = CircleShape
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier
                            .size(72.dp)
                            .border(
                                1.5.dp,
                                primaryColor.copy(alpha = 0.65f),
                                CircleShape
                            )
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.Shield,
                                contentDescription = "Private browsing active",
                                tint = primaryColor,
                                modifier = Modifier.size(34.dp)
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "Private Session",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Isolated session active. Normal shortcuts stay hidden here.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 16.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        AnimatedVisibility(
            visible = reveal,
            enter = if (reducedMotion) {
                fadeIn(LumaMotion.spec(true))
            } else {
                fadeIn(LumaMotion.spec(false, durationMillis = 250, delayMillis = 60)) +
                    slideInVertically(
                        initialOffsetY = { it / 4 },
                        animationSpec = LumaMotion.spec(false, durationMillis = 260, delayMillis = 60)
                    )
            }
        ) {
            Surface(
                shape = RoundedCornerShape(50),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.85f),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .border(
                        1.dp,
                        primaryColor.copy(alpha = 0.5f),
                        RoundedCornerShape(50)
                    )
                    .clip(RoundedCornerShape(50))
                    .clickable { onOpenPrivateSearchPicker() }
                    .testTag("private_search_engine_chip")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = null,
                        tint = primaryColor,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "Search: $privateSearchEngineLabel",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Icon(
                        imageVector = Icons.Rounded.ChevronRight,
                        contentDescription = "Change private search engine",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(22.dp))

        AnimatedVisibility(
            visible = reveal,
            enter = if (reducedMotion) {
                fadeIn(LumaMotion.spec(true))
            } else {
                fadeIn(LumaMotion.spec(false, durationMillis = 260, delayMillis = 110)) +
                    slideInVertically(
                        initialOffsetY = { it / 5 },
                        animationSpec = LumaMotion.spec(false, durationMillis = 280, delayMillis = 110)
                    )
            }
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("private_protections_info_group"),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                PrivateInfoSectionCard(
                    icon = Icons.Rounded.DeleteSweep,
                    title = "Cleared when all private tabs close",
                    items = listOf(
                        "Browsing history, cookies, and site data",
                        "Temporary site permissions and private FTP logins",
                        "Private search choice and private video buffer cache"
                    )
                )
                PrivateInfoSectionCard(
                    icon = Icons.Rounded.VisibilityOff,
                    title = "Not saved on this device",
                    items = listOf(
                        "Normal shortcuts stay hidden from private tabs",
                        "Private tabs are never restored after restart",
                        "Visits are not saved to address bar suggestions"
                    )
                )
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.72f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(
                            1.dp,
                            MaterialTheme.colorScheme.outline.copy(alpha = 0.4f),
                            RoundedCornerShape(16.dp)
                        )
                        .testTag("private_honest_limits_card")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Info,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .padding(top = 1.dp)
                                .size(18.dp)
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "Good to know",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Private tabs do not hide your IP address from websites or your network. Files you download stay on your device.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PrivateInfoSectionCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    items: List<String>
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f),
        modifier = Modifier
            .fillMaxWidth()
            .border(
                1.dp,
                MaterialTheme.colorScheme.primary.copy(alpha = 0.24f),
                RoundedCornerShape(18.dp)
            )
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.size(30.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(17.dp)
                        )
                    }
                }
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                items.forEach { bullet ->
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Box(
                            modifier = Modifier
                                .padding(top = 7.dp)
                                .size(5.dp)
                                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.85f), CircleShape)
                        )
                        Text(
                            text = bullet,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

