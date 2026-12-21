package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DriveFileMove
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.TabUnselected
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.example.core.AddressBarState
import com.example.core.BrowserTab
import com.example.core.PageSecurityState
import com.example.core.TabGroup
import com.example.core.UrlUtils
import com.example.data.UrlSuggestion
import com.example.ui.theme.LumaSpace
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * Bottom one-row thumb-reachable chrome + full Chrome-style Tab Group Strip above it.
 * Placed in a root Column below the web viewport so page content ends cleanly above the bar.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FloatingAddressBar(
    tab: BrowserTab?,
    activeGroup: TabGroup?,
    groupTabs: List<BrowserTab>,
    otherGroups: List<TabGroup>,
    tabCountInMode: Int,
    addressBarState: AddressBarState,
    suggestions: List<UrlSuggestion>,
    voiceAvailable: Boolean,
    onTapBar: () -> Unit,
    onSelectionApplied: () -> Unit,
    onTextChange: (String) -> Unit,
    onSubmitUrl: (String) -> Unit,
    onDismissEditing: () -> Unit,
    onVoiceSearch: () -> Unit,
    onQrScan: () -> Unit,
    onGoHome: () -> Unit,
    onOpenHomeInNewTab: () -> Unit,
    onReloadOrStop: () -> Unit,
    onTapShield: () -> Unit,
    onOpenTabSwitcher: () -> Unit,
    onOpenMenu: () -> Unit,
    onTapGroupChip: (String) -> Unit,
    onLongPressGroupChip: (TabGroup) -> Unit,
    onSelectGroupTab: (tabId: String, directionHint: Int) -> Unit,
    onSwipeGroupTab: (delta: Int) -> Boolean,
    onNewBlankTabInGroup: (groupId: String) -> Unit,
    onCloseTabFromStrip: (tabId: String) -> Unit,
    onRemoveTabFromGroup: (tabId: String) -> Unit,
    onMoveTabToGroup: (tabId: String) -> Unit,
    onDuplicateTabFromStrip: (tabId: String) -> Unit,
    onReorderGroupTab: (groupId: String, fromTabId: String, toTabId: String) -> Unit,
    onHeightChanged: (Int) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val reducedMotion = rememberReducedMotion()
    val focusRequester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current

    var fieldValue by remember {
        mutableStateOf(TextFieldValue(addressBarState.editingText))
    }

    // Keep progress monotonic during a load so it never jumps backwards
    var smoothTargetProgress by remember(tab?.id) { mutableIntStateOf(0) }
    LaunchedEffect(tab?.id, tab?.isLoading, tab?.progress) {
        if (tab?.isLoading == true) {
            val incoming = tab.progress.coerceIn(5, 100)
            smoothTargetProgress = if (incoming < smoothTargetProgress && smoothTargetProgress < 95) {
                smoothTargetProgress
            } else {
                incoming
            }
        } else {
            smoothTargetProgress = 0
        }
    }
    val animatedProgress by animateFloatAsState(
        targetValue = (smoothTargetProgress / 100f).coerceIn(0f, 1f),
        animationSpec = LumaMotion.spec(reducedMotion, durationMillis = 180),
        label = "pageLoadProgress"
    )

    // Keep TextFieldValue synced with policy (tapping bar selects all URL text)
    LaunchedEffect(
        addressBarState.isEditing,
        addressBarState.displayUrl,
        addressBarState.editingText,
        addressBarState.selectAllPending
    ) {
        if (addressBarState.selectAllPending) {
            fieldValue = TextFieldValue(
                text = addressBarState.editingText,
                selection = TextRange(0, addressBarState.editingText.length)
            )
            onSelectionApplied()
        } else if (!addressBarState.isEditing) {
            if (fieldValue.text != addressBarState.displayUrl || fieldValue.composition != null) {
                fieldValue = TextFieldValue(addressBarState.displayUrl)
            }
        } else if (addressBarState.isEditing && addressBarState.editingText != fieldValue.text) {
            fieldValue = TextFieldValue(
                text = addressBarState.editingText,
                selection = TextRange(addressBarState.editingText.length)
            )
        }
    }

    var wasEditing by remember { mutableStateOf(false) }
    LaunchedEffect(addressBarState.requestFocusAndKeyboard, addressBarState.isEditing) {
        if (addressBarState.isEditing && addressBarState.requestFocusAndKeyboard) {
            wasEditing = true
            try {
                focusRequester.requestFocus()
                keyboard?.show()
            } catch (_: Throwable) {}
        } else if (!addressBarState.isEditing && wasEditing) {
            wasEditing = false
            try {
                focusManager.clearFocus(force = false)
                keyboard?.hide()
            } catch (_: Throwable) {}
        }
    }

    val focusHorizontalInset by animateDpAsState(
        targetValue = if (addressBarState.isEditing) 0.dp else 2.dp,
        animationSpec = LumaMotion.spec(reducedMotion, durationMillis = 190),
        label = "barFocusInset"
    )
    val capsuleCornerRadius by animateDpAsState(
        targetValue = if (addressBarState.isEditing) 20.dp else 28.dp,
        animationSpec = LumaMotion.spec(reducedMotion, durationMillis = 200),
        label = "barCornerRadius"
    )
    val capsuleBorderWidth by animateDpAsState(
        targetValue = if (addressBarState.isEditing) 1.5.dp else 1.dp,
        animationSpec = LumaMotion.spec(reducedMotion, durationMillis = 180),
        label = "barBorderWidth"
    )
    val focusScale by animateFloatAsState(
        targetValue = if (addressBarState.isEditing && !reducedMotion) 1.008f else 1f,
        animationSpec = LumaMotion.orbSpring(reducedMotion),
        label = "barFocusScale"
    )
    val capsuleBorderColor by animateColorAsState(
        targetValue = when {
            addressBarState.isEditing -> MaterialTheme.colorScheme.primary
            tab?.isPrivate == true -> MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
            else -> MaterialTheme.colorScheme.outline
        },
        animationSpec = LumaMotion.spec(reducedMotion, durationMillis = 180),
        label = "barBorderColor"
    )
    val pillBackgroundColor by animateColorAsState(
        targetValue = if (addressBarState.isEditing) {
            MaterialTheme.colorScheme.surfaceContainerHigh
        } else {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f)
        },
        animationSpec = LumaMotion.spec(reducedMotion, durationMillis = 180),
        label = "barPillBg"
    )

    // Address bar swipe state for group tab switching with boundary bounce
    val barSwipeOffset = remember { Animatable(0f) }
    val swipeThresholdPx = with(density) { 58.dp.toPx() }
    var previewNeighborIndex by remember { mutableIntStateOf(-1) }
    val activeIdxInGroup = remember(tab?.id, groupTabs) {
        groupTabs.indexOfFirst { it.id == tab?.id }
    }

    Surface(
        color = MaterialTheme.colorScheme.background,
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))
            .onSizeChanged { onHeightChanged(it.height) }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = LumaSpace.sm, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Suggestions list above the address bar when editing
            AnimatedVisibility(
                visible = addressBarState.isEditing && suggestions.isNotEmpty(),
                enter = expandVertically(LumaMotion.spec(reducedMotion, 200)) +
                    fadeIn(LumaMotion.spec(reducedMotion, 180)),
                exit = shrinkVertically(LumaMotion.spec(reducedMotion, 150)) +
                    fadeOut(LumaMotion.spec(reducedMotion, 120))
            ) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 6.dp,
                    shadowElevation = 8.dp,
                    modifier = Modifier
                        .widthIn(max = 620.dp)
                        .fillMaxWidth()
                        .padding(bottom = LumaSpace.sm)
                        .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(18.dp))
                ) {
                    LazyColumn(
                        modifier = Modifier.heightIn(max = 220.dp)
                    ) {
                        itemsIndexed(suggestions, key = { _, item -> item.url }) { _, item ->
                            val highlightColor = MaterialTheme.colorScheme.primary
                            val titleColor = MaterialTheme.colorScheme.onSurface
                            val urlColor = MaterialTheme.colorScheme.onSurfaceVariant
                            val query = addressBarState.editingText
                            val highlightedTitle = remember(item.title, query, highlightColor, titleColor) {
                                buildHighlightedSuggestionText(item.title, query, highlightColor, titleColor)
                            }
                            val highlightedUrl = remember(item.url, query, highlightColor, urlColor) {
                                buildHighlightedSuggestionText(item.url, query, highlightColor, urlColor)
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .animateItem()
                                    .defaultMinSize(minHeight = 48.dp)
                                    .clickable { onSubmitUrl(item.url) }
                                    .padding(horizontal = LumaSpace.lg, vertical = 10.dp)
                                    .testTag("suggestion_row"),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = if (item.isBookmark) Icons.Rounded.Bookmark else Icons.Rounded.History,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(LumaSpace.md))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = highlightedTitle,
                                        style = MaterialTheme.typography.bodyMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = highlightedUrl,
                                        style = MaterialTheme.typography.bodySmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Full Chrome-style Tab Group Strip above address bar when active tab belongs to a group
            AnimatedVisibility(
                visible = !addressBarState.isEditing && activeGroup != null && groupTabs.isNotEmpty(),
                enter = expandVertically(LumaMotion.spec(reducedMotion, 200)) +
                    fadeIn(LumaMotion.spec(reducedMotion, 180)),
                exit = shrinkVertically(LumaMotion.spec(reducedMotion, 160)) +
                    fadeOut(LumaMotion.spec(reducedMotion, 140))
            ) {
                if (activeGroup != null) {
                    TabGroupStrip(
                        group = activeGroup,
                        groupTabs = groupTabs,
                        activeTabId = tab?.id,
                        previewIndex = previewNeighborIndex,
                        hasOtherGroups = otherGroups.isNotEmpty(),
                        reducedMotion = reducedMotion,
                        onTapGroupChip = { onTapGroupChip(activeGroup.id) },
                        onLongPressGroupChip = { onLongPressGroupChip(activeGroup) },
                        onSelectTab = { targetId ->
                            val targetIdx = groupTabs.indexOfFirst { it.id == targetId }
                            val dir = when {
                                activeIdxInGroup >= 0 && targetIdx > activeIdxInGroup -> 1
                                activeIdxInGroup >= 0 && targetIdx < activeIdxInGroup -> -1
                                else -> 0
                            }
                            onSelectGroupTab(targetId, dir)
                        },
                        onAddTabInGroup = { onNewBlankTabInGroup(activeGroup.id) },
                        onCloseTab = onCloseTabFromStrip,
                        onRemoveFromGroup = onRemoveTabFromGroup,
                        onMoveToGroup = onMoveTabToGroup,
                        onDuplicateTab = onDuplicateTabFromStrip,
                        onReorderTab = { fromId, toId ->
                            onReorderGroupTab(activeGroup.id, fromId, toId)
                        },
                        modifier = Modifier
                            .widthIn(max = 620.dp)
                            .fillMaxWidth()
                            .padding(bottom = 6.dp)
                    )
                }
            }

            // One-Row Floating Address Capsule:
            // [Home] [Shield + Address Field + Reload/Stop] [Tab Count] [Menu]
            Surface(
                shape = RoundedCornerShape(capsuleCornerRadius),
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = if (addressBarState.isEditing) 8.dp else 6.dp,
                shadowElevation = if (addressBarState.isEditing) 10.dp else 8.dp,
                modifier = Modifier
                    .widthIn(max = 620.dp)
                    .fillMaxWidth()
                    .padding(horizontal = focusHorizontalInset)
                    .graphicsLayer {
                        translationX = barSwipeOffset.value
                        scaleX = focusScale
                        scaleY = focusScale
                    }
                    .then(
                        if (!addressBarState.isEditing && groupTabs.size > 1) {
                            Modifier.pointerInput(tab?.id, groupTabs.size) {
                                detectHorizontalDragGestures(
                                    onDragEnd = {
                                        val delta = barSwipeOffset.value
                                        scope.launch {
                                            if (delta <= -swipeThresholdPx && activeIdxInGroup < groupTabs.lastIndex) {
                                                onSwipeGroupTab(1)
                                            } else if (delta >= swipeThresholdPx && activeIdxInGroup > 0) {
                                                onSwipeGroupTab(-1)
                                            }
                                            previewNeighborIndex = -1
                                            barSwipeOffset.animateTo(
                                                0f,
                                                animationSpec = LumaMotion.springCard(reducedMotion)
                                            )
                                        }
                                    },
                                    onDragCancel = {
                                        previewNeighborIndex = -1
                                        scope.launch {
                                            barSwipeOffset.animateTo(0f, animationSpec = LumaMotion.springCard(reducedMotion))
                                        }
                                    },
                                    onHorizontalDrag = { _, dragAmount ->
                                        val nextOffset = barSwipeOffset.value + dragAmount
                                        val draggingNext = nextOffset < 0f
                                        val canMove = if (draggingNext) {
                                            activeIdxInGroup in 0 until groupTabs.lastIndex
                                        } else {
                                            activeIdxInGroup > 0
                                        }
                                        val damped = if (canMove) {
                                            nextOffset.coerceIn(-swipeThresholdPx * 1.4f, swipeThresholdPx * 1.4f)
                                        } else {
                                            // Soft rubber-band resistance at ends
                                            (barSwipeOffset.value + dragAmount * 0.22f)
                                                .coerceIn(-swipeThresholdPx * 0.4f, swipeThresholdPx * 0.4f)
                                        }
                                        previewNeighborIndex = when {
                                            !canMove -> -1
                                            damped <= -swipeThresholdPx * 0.55f -> activeIdxInGroup + 1
                                            damped >= swipeThresholdPx * 0.55f -> activeIdxInGroup - 1
                                            else -> -1
                                        }
                                        scope.launch { barSwipeOffset.snapTo(damped) }
                                    }
                                )
                            }
                        } else {
                            Modifier
                        }
                    )
                    .border(capsuleBorderWidth, capsuleBorderColor, RoundedCornerShape(capsuleCornerRadius))
            ) {
                Column {
                    if (tab?.isLoading == true && !addressBarState.isEditing) {
                        OrbitalProgressBar(
                            progress = animatedProgress.coerceAtLeast(0.06f),
                            reducedMotion = reducedMotion,
                            height = 2.5.dp
                        )
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 56.dp)
                            .padding(horizontal = 4.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (!addressBarState.isEditing && tab != null && !tab.isHomepage) {
                            // Equal 48dp Home button (tap = homepage in current tab, longPress = homepage in new tab)
                            HomeChromeButton(
                                onClick = onGoHome,
                                onLongClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    onOpenHomeInNewTab()
                                }
                            )
                        } else if (!addressBarState.isEditing && tab?.isPrivate == true) {
                            Box(
                                modifier = Modifier.size(48.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.VisibilityOff,
                                    contentDescription = "Private tab",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }

                        // Central Address Field Pill (Shield + Host/Input + Reload/Stop inside pill)
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .widthIn(min = 84.dp)
                                .defaultMinSize(minHeight = 44.dp)
                                .clip(RoundedCornerShape(22.dp))
                                .background(pillBackgroundColor)
                                .clickable(enabled = !addressBarState.isEditing) { onTapBar() }
                                .padding(
                                    start = if (!addressBarState.isEditing && tab != null && !tab.isHomepage) 2.dp else 12.dp,
                                    end = if (!addressBarState.isEditing && tab != null && !tab.isHomepage) 2.dp else 6.dp
                                ),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (!addressBarState.isEditing) {
                                val committedUrl = if (tab == null || tab.isHomepage) {
                                    ""
                                } else {
                                    UrlUtils.stripUserinfo(tab.url)
                                }
                                val isPendingFromBlank = tab != null && !tab.isHomepage &&
                                    committedUrl.isBlank() && !tab.pendingUrl.isNullOrBlank()
                                val onLoadedPage = tab != null && !tab.isHomepage && committedUrl.isNotBlank()
                                if (onLoadedPage) {
                                    val effectiveSecurity = when {
                                        tab.securityState == PageSecurityState.SECURE && !tab.hasMixedContentWarning ->
                                            PageSecurityState.SECURE
                                        tab.securityState == PageSecurityState.INSECURE_WARNING || tab.hasMixedContentWarning ->
                                            PageSecurityState.INSECURE_WARNING
                                        committedUrl.startsWith("http://", ignoreCase = true) && !tab.isLoading ->
                                            PageSecurityState.INSECURE_WARNING
                                        committedUrl.startsWith("ftp://", ignoreCase = true) && !tab.isLoading ->
                                            PageSecurityState.INSECURE_WARNING
                                        else -> PageSecurityState.LOADING_NEUTRAL
                                    }
                                    val securityIcon = when (effectiveSecurity) {
                                        PageSecurityState.SECURE -> Icons.Rounded.Lock
                                        PageSecurityState.INSECURE_WARNING -> Icons.Rounded.WarningAmber
                                        PageSecurityState.LOADING_NEUTRAL -> Icons.Rounded.Public
                                    }
                                    val securityTint = when (effectiveSecurity) {
                                        PageSecurityState.SECURE -> MaterialTheme.colorScheme.primary
                                        PageSecurityState.INSECURE_WARNING -> MaterialTheme.colorScheme.error
                                        PageSecurityState.LOADING_NEUTRAL -> MaterialTheme.colorScheme.onSurfaceVariant
                                    }
                                    val securityDesc = when (effectiveSecurity) {
                                        PageSecurityState.SECURE -> "Secure connection and certificate info"
                                        PageSecurityState.INSECURE_WARNING -> "Unencrypted or warning connection info"
                                        PageSecurityState.LOADING_NEUTRAL -> "Connection status and site info"
                                    }
                                    Box(
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .defaultMinSize(minWidth = 38.dp, minHeight = 44.dp)
                                            .clip(CircleShape)
                                            .clickable(onClick = onTapShield)
                                            .padding(horizontal = 6.dp)
                                            .testTag("shield_button"),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Icon(
                                                imageVector = securityIcon,
                                                contentDescription = securityDesc,
                                                tint = securityTint,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            if (tab.blockedTrackersCount > 0) {
                                                Spacer(modifier = Modifier.width(2.dp))
                                                Text(
                                                    text = tab.blockedTrackersCount.coerceAtMost(99).toString(),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.primary,
                                                    fontWeight = FontWeight.Bold,
                                                    modifier = Modifier.testTag("toolbar_tracker_count")
                                                )
                                            }
                                        }
                                    }
                                } else if (isPendingFromBlank) {
                                    Box(
                                        modifier = Modifier
                                            .defaultMinSize(minWidth = 36.dp, minHeight = 44.dp)
                                            .padding(horizontal = 6.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Public,
                                            contentDescription = "Loading page",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                } else {
                                    Icon(
                                        imageVector = Icons.Rounded.Search,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                }

                                if (isPendingFromBlank) {
                                    Text(
                                        text = "Loading…",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("address_bar_loading_neutral")
                                    )
                                } else if (!onLoadedPage) {
                                    Text(
                                        text = "Search or enter address",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                } else {
                                    val split = remember(committedUrl) {
                                        UrlUtils.splitHostForDisplay(committedUrl)
                                    }
                                    val hostColor = MaterialTheme.colorScheme.onSurface
                                    val subColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f)
                                    val pathColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f)
                                    val schemeWarningColor = MaterialTheme.colorScheme.error.copy(alpha = 0.85f)
                                    Row(
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("address_bar_display_url"),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        if (split.schemePrefix.isNotEmpty()) {
                                            Text(
                                                text = split.schemePrefix,
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = schemeWarningColor,
                                                maxLines = 1,
                                                softWrap = false
                                            )
                                        }
                                        if (split.subdomainPrefix.isNotEmpty()) {
                                            Text(
                                                text = split.subdomainPrefix,
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = subColor,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f, fill = false)
                                            )
                                        }
                                        Text(
                                            text = split.registrableDomain.ifBlank { split.fullHost },
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = hostColor,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            softWrap = false,
                                            modifier = Modifier.testTag("address_bar_registrable_domain")
                                        )
                                        if (split.pathAndQuery.isNotEmpty()) {
                                            Text(
                                                text = split.pathAndQuery,
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = pathColor,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f, fill = false)
                                            )
                                        }
                                    }
                                }

                                if (tab != null && !tab.isHomepage) {
                                    ReloadChromeButton(
                                        isLoading = tab.isLoading,
                                        reducedMotion = reducedMotion,
                                        onClick = onReloadOrStop
                                    )
                                } else if (voiceAvailable) {
                                    IconButton(
                                        onClick = onVoiceSearch,
                                        modifier = Modifier.size(40.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Mic,
                                            contentDescription = "Voice search",
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(19.dp)
                                        )
                                    }
                                }
                            } else {
                                BasicTextField(
                                    value = fieldValue,
                                    onValueChange = { updated ->
                                        if (!addressBarState.isEditing) return@BasicTextField
                                        val textChanged = updated.text != fieldValue.text
                                        fieldValue = updated
                                        if (textChanged) {
                                            onTextChange(updated.text)
                                        }
                                    },
                                    singleLine = true,
                                    textStyle = MaterialTheme.typography.bodyMedium.copy(
                                        color = MaterialTheme.colorScheme.onSurface
                                    ),
                                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                    keyboardOptions = KeyboardOptions(
                                        keyboardType = KeyboardType.Uri,
                                        imeAction = ImeAction.Go
                                    ),
                                    keyboardActions = KeyboardActions(
                                        onGo = { onSubmitUrl(fieldValue.text) }
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .focusRequester(focusRequester)
                                        .testTag("address_bar_input"),
                                    decorationBox = { innerTextField ->
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .defaultMinSize(minHeight = 36.dp),
                                            contentAlignment = Alignment.CenterStart
                                        ) {
                                            if (fieldValue.text.isEmpty()) {
                                                Text(
                                                    text = "Search or enter URL",
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                            innerTextField()
                                        }
                                    }
                                )
                                if (fieldValue.text.isNotEmpty()) {
                                    Box(
                                        modifier = Modifier
                                            .size(34.dp)
                                            .clip(CircleShape)
                                            .clickable {
                                                fieldValue = TextFieldValue("")
                                                onTextChange("")
                                            },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Close,
                                            contentDescription = "Clear address",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }
                        }

                        if (addressBarState.isEditing) {
                            if (voiceAvailable) {
                                IconButton(
                                    onClick = onVoiceSearch,
                                    modifier = Modifier
                                        .size(48.dp)
                                        .minimumInteractiveComponentSize()
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Mic,
                                        contentDescription = "Voice search",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                            IconButton(
                                onClick = onQrScan,
                                modifier = Modifier
                                    .size(48.dp)
                                    .minimumInteractiveComponentSize()
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.QrCodeScanner,
                                    contentDescription = "Scan QR code",
                                    tint = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            IconButton(
                                onClick = onDismissEditing,
                                modifier = Modifier
                                    .size(48.dp)
                                    .minimumInteractiveComponentSize()
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Close address input",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        } else {
                            TabCountPillButton(
                                count = tabCountInMode,
                                onClick = onOpenTabSwitcher
                            )
                            MenuChromeButton(onClick = onOpenMenu)
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TabGroupStrip(
    group: TabGroup,
    groupTabs: List<BrowserTab>,
    activeTabId: String?,
    previewIndex: Int,
    hasOtherGroups: Boolean,
    reducedMotion: Boolean,
    onTapGroupChip: () -> Unit,
    onLongPressGroupChip: () -> Unit,
    onSelectTab: (String) -> Unit,
    onAddTabInGroup: () -> Unit,
    onCloseTab: (String) -> Unit,
    onRemoveFromGroup: (String) -> Unit,
    onMoveToGroup: (String) -> Unit,
    onDuplicateTab: (String) -> Unit,
    onReorderTab: (fromTabId: String, toTabId: String) -> Unit,
    modifier: Modifier = Modifier
) {
    val groupColor = Color(group.color.argb)
    val listState = rememberLazyListState()
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val slotStepPx = with(density) { 108.dp.toPx() }

    // Brief subtle scale pulse when tab count or color changes
    val chipPulse = remember { Animatable(1f) }
    LaunchedEffect(groupTabs.size, group.color) {
        if (!reducedMotion) {
            chipPulse.animateTo(1.07f, tween(110))
            chipPulse.animateTo(1f, LumaMotion.springCard(false))
        }
    }

    // Auto-scroll strip to keep active tab visible
    LaunchedEffect(activeTabId, groupTabs.size) {
        val activeIdx = groupTabs.indexOfFirst { it.id == activeTabId }
        if (activeIdx >= 0) {
            try {
                listState.animateScrollToItem(activeIdx)
            } catch (_: Throwable) {}
        }
    }

    var draggingTabId by remember { mutableStateOf<String?>(null) }
    var dragAccumulatedPx by remember { mutableFloatStateOf(0f) }

    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 4.dp,
        shadowElevation = 4.dp,
        modifier = modifier.border(
            1.dp,
            groupColor.copy(alpha = 0.45f),
            RoundedCornerShape(22.dp)
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 44.dp)
                .padding(horizontal = 6.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Colored group chip (tap = Tab Switcher focused on group, long-press = edit/ungroup)
            Row(
                modifier = Modifier
                    .graphicsLayer {
                        scaleX = chipPulse.value
                        scaleY = chipPulse.value
                    }
                    .clip(RoundedCornerShape(16.dp))
                    .background(groupColor.copy(alpha = 0.16f))
                    .border(1.dp, groupColor.copy(alpha = 0.7f), RoundedCornerShape(16.dp))
                    .combinedClickable(
                        onClick = onTapGroupChip,
                        onLongClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onLongPressGroupChip()
                        }
                    )
                    .padding(horizontal = 10.dp, vertical = 6.dp)
                    .testTag("group_strip_chip"),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(groupColor)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = group.name,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = 84.dp)
                )
                Spacer(modifier = Modifier.width(5.dp))
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(groupColor)
                        .padding(horizontal = 5.dp, vertical = 1.dp)
                ) {
                    val onGroupColor = if (groupColor.luminance() > 0.45f) Color(0xFF070B16) else Color.White
                    Text(
                        text = groupTabs.size.toString(),
                        style = MaterialTheme.typography.labelSmall,
                        color = onGroupColor,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            Spacer(modifier = Modifier.width(6.dp))

            // Horizontal scrollable group tab pills
            LazyRow(
                state = listState,
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                itemsIndexed(groupTabs, key = { _, item -> item.id }) { idx, pillTab ->
                    val isActive = pillTab.id == activeTabId
                    val isPreview = idx == previewIndex && !isActive
                    val isDragging = draggingTabId == pillTab.id
                    var menuOpen by remember(pillTab.id) { mutableStateOf(false) }
                    var isClosing by remember(pillTab.id) { mutableStateOf(false) }
                    val pillScope = rememberCoroutineScope()

                    val bgColor by animateColorAsState(
                        targetValue = when {
                            isActive -> groupColor
                            isPreview -> groupColor.copy(alpha = 0.28f)
                            else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.75f)
                        },
                        animationSpec = LumaMotion.spec(reducedMotion, 160),
                        label = "pillBg"
                    )
                    val fgColor = if (isActive) {
                        if (groupColor.luminance() > 0.45f) Color(0xFF070B16) else Color.White
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    }
                    val liftScale by animateFloatAsState(
                        targetValue = when {
                            isClosing -> 0.82f
                            isDragging -> 1.07f
                            else -> 1f
                        },
                        animationSpec = if (isClosing) {
                            LumaMotion.spec(reducedMotion, 130)
                        } else {
                            LumaMotion.springCard(reducedMotion)
                        },
                        label = "pillLift"
                    )
                    val closingAlpha by animateFloatAsState(
                        targetValue = if (isClosing) 0f else 1f,
                        animationSpec = LumaMotion.spec(reducedMotion, 130),
                        label = "pillClosingAlpha"
                    )

                    Box {
                        Row(
                            modifier = Modifier
                                .animateItem(placementSpec = LumaMotion.springSnappy(reducedMotion))
                                .graphicsLayer {
                                    scaleX = liftScale
                                    scaleY = liftScale
                                    alpha = closingAlpha
                                }
                                .height(36.dp)
                                .widthIn(min = 76.dp, max = 140.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(bgColor)
                                .border(
                                    width = if (isActive || isDragging) 1.5.dp else 1.dp,
                                    color = if (isActive || isDragging) groupColor else MaterialTheme.colorScheme.outline.copy(alpha = 0.6f),
                                    shape = RoundedCornerShape(14.dp)
                                )
                                .clickable(enabled = !isClosing) { onSelectTab(pillTab.id) }
                                .pointerInput(pillTab.id, groupTabs) {
                                    var totalMoved = 0f
                                    detectDragGesturesAfterLongPress(
                                        onDragStart = {
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                            draggingTabId = pillTab.id
                                            dragAccumulatedPx = 0f
                                            totalMoved = 0f
                                        },
                                        onDragEnd = {
                                            val moved = abs(totalMoved)
                                            draggingTabId = null
                                            dragAccumulatedPx = 0f
                                            if (moved < with(density) { 10.dp.toPx() }) {
                                                menuOpen = true
                                            }
                                        },
                                        onDragCancel = {
                                            draggingTabId = null
                                            dragAccumulatedPx = 0f
                                        },
                                        onDrag = { _, dragAmount ->
                                            dragAccumulatedPx += dragAmount.x
                                            totalMoved += abs(dragAmount.x)
                                            val curIdx = groupTabs.indexOfFirst { it.id == pillTab.id }
                                            if (curIdx >= 0) {
                                                if (dragAccumulatedPx > slotStepPx * 0.55f && curIdx < groupTabs.lastIndex) {
                                                    val neighbor = groupTabs[curIdx + 1]
                                                    onReorderTab(pillTab.id, neighbor.id)
                                                    dragAccumulatedPx = 0f
                                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                } else if (dragAccumulatedPx < -slotStepPx * 0.55f && curIdx > 0) {
                                                    val neighbor = groupTabs[curIdx - 1]
                                                    onReorderTab(pillTab.id, neighbor.id)
                                                    dragAccumulatedPx = 0f
                                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                }
                                            }
                                        }
                                    )
                                }
                                .padding(start = 8.dp, end = 4.dp)
                                .testTag("group_strip_pill_${pillTab.id}"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            SiteFavicon(
                                url = pillTab.url,
                                title = pillTab.title,
                                size = 15.dp,
                                cornerRadius = 4.dp
                            )
                            Spacer(modifier = Modifier.width(5.dp))
                            val label = if (pillTab.isHomepage) {
                                "Home"
                            } else {
                                pillTab.title.ifBlank { pillTab.host }
                            }
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium,
                                color = fgColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            Spacer(modifier = Modifier.width(2.dp))
                            Box(
                                modifier = Modifier
                                    .size(24.dp)
                                    .clip(CircleShape)
                                    .clickable(enabled = !isClosing) {
                                        if (!isClosing) {
                                            isClosing = true
                                            pillScope.launch {
                                                if (!reducedMotion) delay(135)
                                                onCloseTab(pillTab.id)
                                            }
                                        }
                                    }
                                    .testTag("group_strip_close_${pillTab.id}"),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Close ${label}",
                                    tint = fgColor.copy(alpha = 0.82f),
                                    modifier = Modifier.size(13.dp)
                                )
                            }
                        }

                        DropdownMenu(
                            expanded = menuOpen,
                            onDismissRequest = { menuOpen = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text("Close tab") },
                                leadingIcon = { Icon(Icons.Rounded.Close, contentDescription = null) },
                                onClick = {
                                    menuOpen = false
                                    onCloseTab(pillTab.id)
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Remove from group") },
                                leadingIcon = { Icon(Icons.Rounded.TabUnselected, contentDescription = null) },
                                onClick = {
                                    menuOpen = false
                                    onRemoveFromGroup(pillTab.id)
                                }
                            )
                            if (hasOtherGroups) {
                                DropdownMenuItem(
                                    text = { Text("Move to another group") },
                                    leadingIcon = { Icon(Icons.AutoMirrored.Rounded.DriveFileMove, contentDescription = null) },
                                    onClick = {
                                        menuOpen = false
                                        onMoveToGroup(pillTab.id)
                                    }
                                )
                            }
                            DropdownMenuItem(
                                text = { Text("Duplicate") },
                                leadingIcon = { Icon(Icons.Rounded.ContentCopy, contentDescription = null) },
                                onClick = {
                                    menuOpen = false
                                    onDuplicateTab(pillTab.id)
                                }
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.width(4.dp))

            // '+' button opens blank tab inside the group without popping keyboard
            IconButton(
                onClick = onAddTabInGroup,
                modifier = Modifier
                    .size(40.dp)
                    .testTag("group_strip_add_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = "New tab in group",
                    tint = groupColor,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@Composable
private fun ShimmerProgressBar(
    progress: Float,
    reducedMotion: Boolean
) {
    val primary = MaterialTheme.colorScheme.primary
    val highlight = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.55f)
    val shimmerOffset = if (reducedMotion) {
        0f
    } else {
        val transition = rememberInfiniteTransition(label = "progressShimmer")
        val value by transition.animateFloat(
            initialValue = -0.35f,
            targetValue = 1.35f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1050, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "progressShimmerX"
        )
        value
    }

    androidx.compose.foundation.Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(2.5.dp)
    ) {
        val fillW = size.width * progress.coerceIn(0.05f, 1f)
        drawRect(
            color = primary,
            size = androidx.compose.ui.geometry.Size(fillW, size.height)
        )
        if (!reducedMotion && fillW > 12f) {
            val sweepCenter = fillW * shimmerOffset
            val sweepW = (fillW * 0.35f).coerceAtLeast(24f)
            drawRect(
                brush = Brush.linearGradient(
                    colors = listOf(Color.Transparent, highlight, Color.Transparent),
                    start = Offset(sweepCenter - sweepW, 0f),
                    end = Offset(sweepCenter + sweepW, 0f)
                ),
                size = androidx.compose.ui.geometry.Size(fillW, size.height)
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun HomeChromeButton(
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier = Modifier
            .size(48.dp)
            .pressScale(interaction, pressedScale = 0.92f)
            .clip(CircleShape)
            .combinedClickable(
                interactionSource = interaction,
                indication = androidx.compose.material3.ripple(bounded = false, radius = 24.dp),
                onClick = onClick,
                onLongClick = onLongClick
            )
            .testTag("home_chrome_button"),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = Icons.Rounded.Home,
            contentDescription = "Home (hold for new tab)",
            tint = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.size(21.dp)
        )
    }
}

@Composable
private fun ReloadChromeButton(
    isLoading: Boolean,
    reducedMotion: Boolean,
    onClick: () -> Unit
) {
    val rotation: Float = if (isLoading && !reducedMotion) {
        val transition = rememberInfiniteTransition(label = "reloadSpin")
        val anim by transition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 900, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "reloadAngle"
        )
        anim
    } else {
        0f
    }

    IconButton(
        onClick = onClick,
        modifier = Modifier.size(width = 40.dp, height = 44.dp)
    ) {
        Icon(
            imageVector = if (isLoading) Icons.Rounded.Close else Icons.Rounded.Refresh,
            contentDescription = if (isLoading) "Stop" else "Reload",
            modifier = Modifier
                .size(19.dp)
                .graphicsLayer {
                    if (isLoading && !reducedMotion) rotationZ = rotation
                }
        )
    }
}

@Composable
fun TabCountPillButton(
    count: Int,
    onClick: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier = Modifier
            .size(48.dp)
            .pressScale(interaction, pressedScale = 0.92f)
            .clip(CircleShape)
            .clickable(
                interactionSource = interaction,
                indication = androidx.compose.material3.ripple(bounded = false, radius = 24.dp),
                onClick = onClick
            )
            .testTag("tab_switcher_button"),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(24.dp)
                .border(
                    1.7.dp,
                    MaterialTheme.colorScheme.onSurface,
                    RoundedCornerShape(7.dp)
                ),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = count.coerceAtMost(99).toString(),
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
fun MenuChromeButton(onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    IconButton(
        onClick = onClick,
        interactionSource = interaction,
        modifier = Modifier
            .size(48.dp)
            .pressScale(interaction, pressedScale = 0.92f)
            .testTag("browser_menu_button")
    ) {
        Icon(
            imageVector = Icons.Rounded.MoreVert,
            contentDescription = "Browser menu",
            modifier = Modifier.size(21.dp)
        )
    }
}

private fun buildHighlightedSuggestionText(
    text: String,
    query: String,
    highlightColor: Color,
    baseColor: Color
): AnnotatedString {
    val cleanQuery = query.trim()
    if (cleanQuery.isEmpty() || text.isEmpty()) {
        return buildAnnotatedString {
            withStyle(SpanStyle(color = baseColor)) {
                append(text)
            }
        }
    }
    return buildAnnotatedString {
        var cursor = 0
        while (cursor < text.length) {
            val matchIndex = text.indexOf(cleanQuery, startIndex = cursor, ignoreCase = true)
            if (matchIndex < 0) {
                withStyle(SpanStyle(color = baseColor)) {
                    append(text.substring(cursor))
                }
                break
            }
            if (matchIndex > cursor) {
                withStyle(SpanStyle(color = baseColor)) {
                    append(text.substring(cursor, matchIndex))
                }
            }
            val matchEnd = (matchIndex + cleanQuery.length).coerceAtMost(text.length)
            withStyle(SpanStyle(color = highlightColor, fontWeight = FontWeight.Bold)) {
                append(text.substring(matchIndex, matchEnd))
            }
            cursor = matchEnd
        }
    }
}
