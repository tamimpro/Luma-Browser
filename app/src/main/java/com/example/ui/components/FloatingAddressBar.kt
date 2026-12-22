package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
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
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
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
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Search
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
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
import androidx.compose.ui.zIndex
import com.example.core.AddressBarState
import com.example.core.BrowserTab
import com.example.core.LumaThemeMode
import com.example.core.PageSecurityState
import com.example.core.TabGroup
import com.example.core.UrlUtils
import com.example.data.UrlSuggestion
import com.example.ui.theme.ChromeToolbarColors
import com.example.ui.theme.LumaSpace
import com.example.ui.theme.resolveChromeToolbarColors
import kotlin.math.abs

/**
 * Chrome Android style flat full-width bottom toolbar.
 * Reaches both display edges and extends seamlessly into the system gesture/navigation inset.
 * No floating card, no outer margins, no glowing border, no shadow, no separate group bar.
 *
 * Measured heights above system navigation/gesture inset:
 * - Group row (only when active tab belongs to a group and not editing URL): 60.dp
 * - URL row: 64.dp
 * - Total grouped: 124.dp + system nav inset
 * - Total ungrouped / editing: 64.dp + system nav inset (or flush above IME keyboard)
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
    themeMode: LumaThemeMode = LumaThemeMode.DEEP_SPACE,
    isPrivateMode: Boolean = false,
    isKeyboardVisible: Boolean = false,
    onHeightChanged: (Int) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val reducedMotion = rememberReducedMotion()
    val focusRequester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current

    val colorScheme = MaterialTheme.colorScheme
    val toolbarColors = remember(themeMode, isPrivateMode, colorScheme) {
        resolveChromeToolbarColors(themeMode, isPrivateMode, colorScheme)
    }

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

    // Keep TextFieldValue synced with policy (tapping omnibox selects all URL text)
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

    val omniboxBg by animateColorAsState(
        targetValue = if (addressBarState.isEditing) {
            toolbarColors.omniboxFocusedBg
        } else {
            toolbarColors.omniboxBg
        },
        animationSpec = LumaMotion.spec(reducedMotion, durationMillis = 160),
        label = "chromeOmniboxBg"
    )

    val swipeThresholdPx = with(density) { 64.dp.toPx() }
    var previewNeighborIndex by remember { mutableIntStateOf(-1) }
    var swipeAccumulatedPx by remember { mutableFloatStateOf(0f) }
    val activeIdxInGroup = remember(tab?.id, groupTabs) {
        groupTabs.indexOfFirst { it.id == tab?.id }
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Suggestions list floats above the flat bottom toolbar without inflating bottomChromeHeightPx.
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            AnimatedVisibility(
                visible = addressBarState.isEditing && suggestions.isNotEmpty(),
                enter = expandVertically(LumaMotion.spec(reducedMotion, 200)) +
                    fadeIn(LumaMotion.spec(reducedMotion, 180)),
                exit = shrinkVertically(LumaMotion.spec(reducedMotion, 150)) +
                    fadeOut(LumaMotion.spec(reducedMotion, 120))
            ) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = toolbarColors.toolbarBg,
                    tonalElevation = 0.dp,
                    shadowElevation = 0.dp,
                    modifier = Modifier
                        .widthIn(max = 620.dp)
                        .fillMaxWidth()
                        .padding(bottom = LumaSpace.sm)
                        .border(1.dp, toolbarColors.topHairline, RoundedCornerShape(16.dp))
                ) {
                    LazyColumn(
                        modifier = Modifier.heightIn(max = 220.dp)
                    ) {
                        itemsIndexed(suggestions, key = { _, item -> item.url }) { _, item ->
                            val highlightColor = MaterialTheme.colorScheme.primary
                            val titleColor = toolbarColors.textTint
                            val urlColor = toolbarColors.subtleIconTint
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
                                    tint = toolbarColors.subtleIconTint,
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
        }

        // Single flat full-width bottom toolbar extending edge-to-edge and down through the system nav/gesture inset.
        // Zero card, zero rounded corners, zero glowing border, zero outer margins, zero shadow.
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(toolbarColors.toolbarBg)
                .drawBehind {
                    drawLine(
                        color = toolbarColors.topHairline,
                        start = Offset(0f, 0.5f),
                        end = Offset(size.width, 0.5f),
                        strokeWidth = 1f
                    )
                }
                .windowInsetsPadding(
                    WindowInsets.ime.union(WindowInsets.navigationBars).only(WindowInsetsSides.Bottom)
                )
                .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))
                .testTag("unified_bottom_chrome_bar")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .onSizeChanged { onHeightChanged(it.height) }
            ) {
                // Group row: flat 60dp row directly above URL row, same toolbar background, no divider, no dot, no text.
                AnimatedVisibility(
                    visible = !addressBarState.isEditing && activeGroup != null && groupTabs.isNotEmpty(),
                    enter = expandVertically(LumaMotion.spec(reducedMotion, 180)) +
                        fadeIn(LumaMotion.spec(reducedMotion, 140)),
                    exit = shrinkVertically(LumaMotion.spec(reducedMotion, 150)) +
                        fadeOut(LumaMotion.spec(reducedMotion, 110))
                ) {
                    if (activeGroup != null) {
                        TabGroupChromeRow(
                            group = activeGroup,
                            groupTabs = groupTabs,
                            activeTabId = tab?.id,
                            previewIndex = previewNeighborIndex,
                            hasOtherGroups = otherGroups.isNotEmpty(),
                            toolbarColors = toolbarColors,
                            reducedMotion = reducedMotion,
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
                            onOpenGroupOverview = { onTapGroupChip(activeGroup.id) },
                            onCloseTab = onCloseTabFromStrip,
                            onRemoveFromGroup = onRemoveTabFromGroup,
                            onMoveToGroup = onMoveTabToGroup,
                            onDuplicateTab = onDuplicateTabFromStrip,
                            onReorderTab = { fromId, toId ->
                                onReorderGroupTab(activeGroup.id, fromId, toId)
                            }
                        )
                    }
                }

                // URL row: flat 64dp Chrome Android bottom toolbar arrangement:
                // Left: Home icon | Center: Omnibox pill (lock/site-settings + domain/URL) | Right: +, [count], 3-dot menu.
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(64.dp)
                        .padding(horizontal = 4.dp)
                        .then(
                            if (!addressBarState.isEditing && groupTabs.size > 1) {
                                Modifier.pointerInput(tab?.id, groupTabs.size) {
                                    detectHorizontalDragGestures(
                                        onDragStart = {
                                            swipeAccumulatedPx = 0f
                                            previewNeighborIndex = -1
                                        },
                                        onDragEnd = {
                                            if (swipeAccumulatedPx <= -swipeThresholdPx && activeIdxInGroup < groupTabs.lastIndex) {
                                                onSwipeGroupTab(1)
                                            } else if (swipeAccumulatedPx >= swipeThresholdPx && activeIdxInGroup > 0) {
                                                onSwipeGroupTab(-1)
                                            }
                                            swipeAccumulatedPx = 0f
                                            previewNeighborIndex = -1
                                        },
                                        onDragCancel = {
                                            swipeAccumulatedPx = 0f
                                            previewNeighborIndex = -1
                                        },
                                        onHorizontalDrag = { _, dragAmount ->
                                            swipeAccumulatedPx += dragAmount
                                            previewNeighborIndex = when {
                                                swipeAccumulatedPx <= -swipeThresholdPx * 0.55f &&
                                                    activeIdxInGroup < groupTabs.lastIndex -> activeIdxInGroup + 1
                                                swipeAccumulatedPx >= swipeThresholdPx * 0.55f &&
                                                    activeIdxInGroup > 0 -> activeIdxInGroup - 1
                                                else -> -1
                                            }
                                        }
                                    )
                                }
                            } else {
                                Modifier
                            }
                        )
                        .testTag("chrome_url_row"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (!addressBarState.isEditing) {
                        if (tab?.isPrivate == true && tab.isHomepage) {
                            Box(
                                modifier = Modifier.size(48.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.VisibilityOff,
                                    contentDescription = "Private tab",
                                    tint = toolbarColors.iconTint,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        } else {
                            HomeChromeButton(
                                iconTint = toolbarColors.iconTint,
                                onClick = onGoHome,
                                onLongClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    onOpenHomeInNewTab()
                                }
                            )
                        }
                    }

                    // Wide rounded omnibox pill
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .widthIn(min = 96.dp)
                            .height(44.dp)
                            .padding(horizontal = if (addressBarState.isEditing) 6.dp else 4.dp)
                            .clip(RoundedCornerShape(22.dp))
                            .background(omniboxBg)
                            .clickable(enabled = !addressBarState.isEditing) { onTapBar() }
                            .padding(
                                start = if (!addressBarState.isEditing && tab != null && !tab.isHomepage) 4.dp else 14.dp,
                                end = if (!addressBarState.isEditing) 12.dp else 8.dp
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
                                    PageSecurityState.SECURE -> toolbarColors.subtleIconTint
                                    PageSecurityState.INSECURE_WARNING -> MaterialTheme.colorScheme.error
                                    PageSecurityState.LOADING_NEUTRAL -> toolbarColors.subtleIconTint
                                }
                                val securityDesc = when (effectiveSecurity) {
                                    PageSecurityState.SECURE -> "Secure connection and site settings"
                                    PageSecurityState.INSECURE_WARNING -> "Unencrypted or warning connection info"
                                    PageSecurityState.LOADING_NEUTRAL -> "Connection status and site info"
                                }
                                Box(
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .defaultMinSize(minWidth = 36.dp, minHeight = 44.dp)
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
                                            Spacer(modifier = Modifier.width(3.dp))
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
                                        .defaultMinSize(minWidth = 32.dp, minHeight = 44.dp)
                                        .padding(horizontal = 4.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Public,
                                        contentDescription = "Loading page",
                                        tint = toolbarColors.subtleIconTint,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.Search,
                                    contentDescription = null,
                                    tint = toolbarColors.subtleIconTint,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                            }

                            if (isPendingFromBlank) {
                                Text(
                                    text = "Loading...",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = toolbarColors.subtleIconTint,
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
                                    color = toolbarColors.subtleIconTint,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                            } else {
                                val split = remember(committedUrl) {
                                    UrlUtils.splitHostForDisplay(committedUrl)
                                }
                                val hostColor = toolbarColors.textTint
                                val subColor = toolbarColors.subtleIconTint
                                val pathColor = toolbarColors.subtleIconTint.copy(alpha = 0.85f)
                                val schemeWarningColor = MaterialTheme.colorScheme.error.copy(alpha = 0.9f)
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
                                        fontWeight = FontWeight.Medium,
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
                                    color = toolbarColors.textTint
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
                                                color = toolbarColors.subtleIconTint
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
                                        tint = toolbarColors.subtleIconTint,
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
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Mic,
                                    contentDescription = "Voice search",
                                    tint = toolbarColors.iconTint,
                                    modifier = Modifier.size(21.dp)
                                )
                            }
                        }
                        IconButton(
                            onClick = onQrScan,
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.QrCodeScanner,
                                contentDescription = "Scan QR code",
                                tint = toolbarColors.iconTint,
                                modifier = Modifier.size(21.dp)
                            )
                        }
                        IconButton(
                            onClick = onDismissEditing,
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Close address input",
                                tint = toolbarColors.subtleIconTint,
                                modifier = Modifier.size(21.dp)
                            )
                        }
                    } else {
                        NewTabChromeButton(
                            iconTint = toolbarColors.iconTint,
                            onClick = onOpenHomeInNewTab
                        )
                        TabCountPillButton(
                            count = tabCountInMode,
                            iconTint = toolbarColors.iconTint,
                            onClick = onOpenTabSwitcher
                        )
                        MenuChromeButton(
                            iconTint = toolbarColors.iconTint,
                            onClick = onOpenMenu
                        )
                    }
                }
            }

            // Thin progress indicator overlaid cleanly at the very top edge so row heights never jump during load.
            if (tab?.isLoading == true && !addressBarState.isEditing) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                ) {
                    OrbitalProgressBar(
                        progress = animatedProgress.coerceAtLeast(0.06f),
                        reducedMotion = reducedMotion,
                        height = 2.dp
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TabGroupChromeRow(
    group: TabGroup,
    groupTabs: List<BrowserTab>,
    activeTabId: String?,
    previewIndex: Int,
    hasOtherGroups: Boolean,
    toolbarColors: ChromeToolbarColors,
    reducedMotion: Boolean,
    onSelectTab: (String) -> Unit,
    onAddTabInGroup: () -> Unit,
    onOpenGroupOverview: () -> Unit,
    onCloseTab: (String) -> Unit,
    onRemoveFromGroup: (String) -> Unit,
    onMoveToGroup: (String) -> Unit,
    onDuplicateTab: (String) -> Unit,
    onReorderTab: (fromTabId: String, toTabId: String) -> Unit
) {
    val groupColor = Color(group.color.argb)
    val listState = rememberLazyListState()
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val slotStepPx = with(density) { 58.dp.toPx() }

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

    // Flat 60dp Chrome Android group strip sharing exact same toolbar background as URL row.
    // Circular 46dp chips with 24dp centered favicon, 2dp group-color ring + top-right close badge on active tab,
    // plain '+' button and plain chevron-up button fixed at right. Zero text, zero dot, zero boxes.
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(60.dp)
            .padding(end = 4.dp)
            .testTag("group_chrome_row"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        LazyRow(
            state = listState,
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(start = 12.dp, end = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            itemsIndexed(groupTabs, key = { _, item -> item.id }) { idx, pillTab ->
                val isActive = pillTab.id == activeTabId
                val isPreview = idx == previewIndex && !isActive
                val isDragging = draggingTabId == pillTab.id
                var menuOpen by remember(pillTab.id) { mutableStateOf(false) }

                val circleBg by animateColorAsState(
                    targetValue = when {
                        isActive -> toolbarColors.activeChipBg
                        isPreview -> toolbarColors.activeChipBg
                        else -> toolbarColors.inactiveChipBg
                    },
                    animationSpec = LumaMotion.spec(reducedMotion, 140),
                    label = "circleChipBg"
                )
                val ringColor by animateColorAsState(
                    targetValue = when {
                        isActive || isDragging -> groupColor
                        isPreview -> groupColor.copy(alpha = 0.6f)
                        else -> Color.Transparent
                    },
                    animationSpec = LumaMotion.spec(reducedMotion, 140),
                    label = "circleChipRing"
                )
                val chipScale by animateFloatAsState(
                    targetValue = when {
                        isDragging -> 1.08f
                        else -> 1f
                    },
                    animationSpec = LumaMotion.springCard(reducedMotion),
                    label = "circleChipScale"
                )
                val accessibilityLabel = if (pillTab.isHomepage) {
                    if (isActive) "Active tab: Home" else "Home tab"
                } else {
                    val base = pillTab.title.ifBlank { pillTab.host.ifBlank { "Tab" } }
                    if (isActive) "Active tab: $base" else base
                }

                Box(
                    modifier = Modifier
                        .animateItem(placementSpec = LumaMotion.springSnappy(reducedMotion))
                        .size(width = 50.dp, height = 52.dp)
                        .graphicsLayer {
                            scaleX = chipScale
                            scaleY = chipScale
                        },
                    contentAlignment = Alignment.Center
                ) {
                    // 46dp circular favicon chip
                    Box(
                        modifier = Modifier
                            .size(46.dp)
                            .clip(CircleShape)
                            .background(circleBg)
                            .then(
                                if (isActive || isDragging || isPreview) {
                                    Modifier.border(width = 2.dp, color = ringColor, shape = CircleShape)
                                } else {
                                    Modifier
                                }
                            )
                            .clickable { onSelectTab(pillTab.id) }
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
                            .semantics {
                                contentDescription = accessibilityLabel
                            }
                            .testTag("group_strip_favicon_${pillTab.id}"),
                        contentAlignment = Alignment.Center
                    ) {
                        if (pillTab.isHomepage) {
                            Icon(
                                imageVector = Icons.Rounded.Home,
                                contentDescription = null,
                                tint = toolbarColors.iconTint,
                                modifier = Modifier.size(22.dp)
                            )
                        } else {
                            SiteFavicon(
                                url = pillTab.url,
                                title = pillTab.title,
                                size = 24.dp,
                                cornerRadius = 12.dp,
                                useNeutralGlobeFallback = true,
                                fallbackTint = toolbarColors.subtleIconTint
                            )
                        }
                    }

                    // Active tab overlapping circular close cross badge at top-right edge (Chrome style).
                    if (isActive) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .zIndex(2f)
                                .size(22.dp)
                                .clip(CircleShape)
                                .background(toolbarColors.toolbarBg)
                                .clickable { onCloseTab(pillTab.id) }
                                .semantics {
                                    contentDescription = "Close active tab"
                                }
                                .testTag("group_strip_close_active_badge"),
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(18.dp)
                                    .clip(CircleShape)
                                    .background(toolbarColors.closeBadgeBg),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = null,
                                    tint = toolbarColors.iconTint,
                                    modifier = Modifier.size(11.dp)
                                )
                            }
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

        // Fixed plain '+' icon button (no box around it) opens new tab in same group without keyboard.
        IconButton(
            onClick = onAddTabInGroup,
            modifier = Modifier
                .size(48.dp)
                .testTag("group_strip_add_button")
        ) {
            Icon(
                imageVector = Icons.Rounded.Add,
                contentDescription = "New tab in group",
                tint = toolbarColors.iconTint,
                modifier = Modifier.size(24.dp)
            )
        }

        // Fixed plain chevron-up icon button (no box around it) opens tab group overview.
        IconButton(
            onClick = onOpenGroupOverview,
            modifier = Modifier
                .size(48.dp)
                .testTag("group_strip_expand_button")
        ) {
            Icon(
                imageVector = Icons.Rounded.KeyboardArrowUp,
                contentDescription = "Open tab group overview",
                tint = toolbarColors.iconTint,
                modifier = Modifier.size(24.dp)
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun HomeChromeButton(
    iconTint: Color,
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
            tint = iconTint,
            modifier = Modifier.size(23.dp)
        )
    }
}

@Composable
private fun NewTabChromeButton(
    iconTint: Color,
    onClick: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    IconButton(
        onClick = onClick,
        interactionSource = interaction,
        modifier = Modifier
            .size(48.dp)
            .pressScale(interaction, pressedScale = 0.92f)
            .testTag("new_tab_chrome_button")
    ) {
        Icon(
            imageVector = Icons.Rounded.Add,
            contentDescription = "New tab",
            tint = iconTint,
            modifier = Modifier.size(24.dp)
        )
    }
}

@Composable
fun TabCountPillButton(
    count: Int,
    onClick: () -> Unit,
    iconTint: Color = MaterialTheme.colorScheme.onSurface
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
                .size(22.dp)
                .border(
                    1.8.dp,
                    iconTint,
                    RoundedCornerShape(6.dp)
                ),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = count.coerceAtMost(99).toString(),
                style = MaterialTheme.typography.labelSmall,
                color = iconTint,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
fun MenuChromeButton(
    onClick: () -> Unit,
    iconTint: Color = MaterialTheme.colorScheme.onSurface
) {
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
            tint = iconTint,
            modifier = Modifier.size(22.dp)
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
