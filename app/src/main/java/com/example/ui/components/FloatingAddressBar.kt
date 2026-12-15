package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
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
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.AddressBarState
import com.example.core.BrowserTab
import com.example.core.TabGroup
import com.example.data.UrlSuggestion
import com.example.ui.theme.LumaSpace

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FloatingAddressBar(
    tab: BrowserTab?,
    activeGroup: TabGroup?,
    groupTabCount: Int,
    tabCountInMode: Int,
    addressBarState: AddressBarState,
    suggestions: List<UrlSuggestion>,
    visible: Boolean,
    voiceAvailable: Boolean,
    onTapBar: () -> Unit,
    onSelectionApplied: () -> Unit,
    onTextChange: (String) -> Unit,
    onSubmitUrl: (String) -> Unit,
    onDismissEditing: () -> Unit,
    onVoiceSearch: () -> Unit,
    onQrScan: () -> Unit,
    onBack: () -> Unit,
    onForward: () -> Unit,
    onReloadOrStop: () -> Unit,
    onTapShield: () -> Unit,
    onOpenTabSwitcher: () -> Unit,
    onOpenMenu: () -> Unit,
    onTapGroupChip: (String) -> Unit,
    onLongPressGroupChip: (TabGroup) -> Unit,
    onCycleGroupTab: () -> Unit,
    modifier: Modifier = Modifier
) {
    val reducedMotion = rememberReducedMotion()
    val focusRequester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current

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

    // Keep TextFieldValue synced with policy without resetting cursor during active typing.
    LaunchedEffect(
        addressBarState.isEditing,
        addressBarState.editingText,
        addressBarState.selectAllPending
    ) {
        if (addressBarState.selectAllPending) {
            fieldValue = TextFieldValue(
                text = addressBarState.editingText,
                selection = TextRange(0, addressBarState.editingText.length)
            )
            onSelectionApplied()
        } else if (!addressBarState.isEditing && fieldValue.text != addressBarState.displayUrl) {
            fieldValue = TextFieldValue(addressBarState.displayUrl)
        } else if (addressBarState.isEditing && addressBarState.editingText != fieldValue.text) {
            fieldValue = TextFieldValue(
                text = addressBarState.editingText,
                selection = TextRange(addressBarState.editingText.length)
            )
        }
    }

    LaunchedEffect(addressBarState.requestFocusAndKeyboard, addressBarState.isEditing) {
        if (addressBarState.isEditing && addressBarState.requestFocusAndKeyboard) {
            try {
                focusRequester.requestFocus()
                keyboard?.show()
            } catch (_: Throwable) {}
        } else if (!addressBarState.isEditing) {
            keyboard?.hide()
        }
    }

    val barExpanded = visible || addressBarState.isEditing
    val focusHorizontalInset by animateDpAsState(
        targetValue = if (addressBarState.isEditing) 0.dp else 4.dp,
        animationSpec = LumaMotion.spec(reducedMotion, durationMillis = 180),
        label = "barFocusInset"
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

    Box(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .imePadding()
            .padding(horizontal = LumaSpace.md, vertical = LumaSpace.sm)
    ) {
        // Scroll-collapsed persistent compact pill so Tab Switcher + Main Menu are ALWAYS reachable
        AnimatedVisibility(
            visible = !barExpanded,
            enter = fadeIn(LumaMotion.spec(reducedMotion, 180)) +
                scaleIn(initialScale = 0.92f, animationSpec = LumaMotion.spec(reducedMotion, 180)),
            exit = fadeOut(LumaMotion.spec(reducedMotion, 130)) +
                scaleOut(targetScale = 0.92f, animationSpec = LumaMotion.spec(reducedMotion, 130)),
            modifier = Modifier.align(Alignment.BottomEnd)
        ) {
            Surface(
                shape = RoundedCornerShape(26.dp),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
                tonalElevation = 8.dp,
                shadowElevation = 10.dp,
                modifier = Modifier.border(1.dp, capsuleBorderColor, RoundedCornerShape(26.dp))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TabCountPillButton(
                        count = tabCountInMode,
                        onClick = onOpenTabSwitcher
                    )
                    MenuChromeButton(onClick = onOpenMenu)
                }
            }
        }

        // Full Address Bar + Suggestions + Group Chip
        AnimatedVisibility(
            visible = barExpanded,
            enter = slideInVertically(
                initialOffsetY = { it / 2 },
                animationSpec = LumaMotion.spec(reducedMotion, 220)
            ) + fadeIn(LumaMotion.spec(reducedMotion, 200)),
            exit = slideOutVertically(
                targetOffsetY = { it / 2 },
                animationSpec = LumaMotion.spec(reducedMotion, 170)
            ) + fadeOut(LumaMotion.spec(reducedMotion, 150)),
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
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
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.98f),
                        tonalElevation = 8.dp,
                        shadowElevation = 10.dp,
                        modifier = Modifier
                            .widthIn(max = 600.dp)
                            .fillMaxWidth()
                            .padding(bottom = LumaSpace.sm)
                            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(18.dp))
                    ) {
                        LazyColumn(
                            modifier = Modifier.heightIn(max = 220.dp)
                        ) {
                            items(suggestions, key = { it.url }) { item ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .defaultMinSize(minHeight = 48.dp)
                                        .clickable { onSubmitUrl(item.url) }
                                        .padding(horizontal = LumaSpace.lg, vertical = 10.dp),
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
                                            text = item.title,
                                            style = MaterialTheme.typography.bodyMedium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = item.url,
                                            style = MaterialTheme.typography.bodySmall,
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

                // Group chip above address bar when active tab belongs to a group
                AnimatedVisibility(
                    visible = !addressBarState.isEditing && activeGroup != null,
                    enter = fadeIn(LumaMotion.spec(reducedMotion, 180)),
                    exit = fadeOut(LumaMotion.spec(reducedMotion, 130))
                ) {
                    activeGroup?.let { group ->
                        val groupColor = Color(group.color.argb)
                        Row(
                            modifier = Modifier
                                .padding(bottom = 6.dp)
                                .defaultMinSize(minHeight = 34.dp)
                                .clip(RoundedCornerShape(50))
                                .background(MaterialTheme.colorScheme.surface)
                                .border(1.dp, groupColor.copy(alpha = 0.75f), RoundedCornerShape(50))
                                .combinedClickable(
                                    onClick = { onTapGroupChip(group.id) },
                                    onLongClick = { onLongPressGroupChip(group) }
                                )
                                .padding(start = 10.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(9.dp)
                                    .clip(CircleShape)
                                    .background(groupColor)
                            )
                            Spacer(modifier = Modifier.width(7.dp))
                            Text(
                                text = group.name,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Box(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(groupColor.copy(alpha = 0.22f))
                                    .padding(horizontal = 6.dp, vertical = 1.dp)
                            ) {
                                Text(
                                    text = groupTabCount.toString(),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = groupColor,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .size(30.dp)
                                    .clip(CircleShape)
                                    .clickable { onCycleGroupTab() }
                                    .testTag("cycle_group_tab_button"),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                    contentDescription = "Cycle group tab",
                                    tint = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }

                // Main floating address capsule
                Surface(
                    shape = RoundedCornerShape(28.dp),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.97f),
                    tonalElevation = 8.dp,
                    shadowElevation = 12.dp,
                    modifier = Modifier
                        .widthIn(max = 620.dp)
                        .fillMaxWidth()
                        .padding(horizontal = focusHorizontalInset)
                        .border(1.dp, capsuleBorderColor, RoundedCornerShape(28.dp))
                ) {
                    Column {
                        if (tab?.isLoading == true && !addressBarState.isEditing) {
                            LinearProgressIndicator(
                                progress = { animatedProgress.coerceAtLeast(0.05f) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(2.dp),
                                color = MaterialTheme.colorScheme.primary,
                                trackColor = Color.Transparent
                            )
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 56.dp)
                                .padding(horizontal = 6.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (!addressBarState.isEditing && tab != null && !tab.isHomepage) {
                                IconButton(
                                    onClick = onBack,
                                    enabled = tab.canGoBack,
                                    modifier = Modifier
                                        .size(width = 40.dp, height = 48.dp)
                                        .minimumInteractiveComponentSize()
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                        contentDescription = "Back",
                                        tint = if (tab.canGoBack) MaterialTheme.colorScheme.onSurface
                                        else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f),
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            } else if (!addressBarState.isEditing && tab?.isPrivate == true) {
                                Box(
                                    modifier = Modifier.padding(start = 8.dp, end = 2.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.VisibilityOff,
                                        contentDescription = "Private tab",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }

                            // Shield / Security icon (48dp touch height) when on web page
                            if (!addressBarState.isEditing && tab != null && !tab.isHomepage) {
                                val shieldTint = if (tab.isSecure) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                }
                                Box(
                                    modifier = Modifier
                                        .defaultMinSize(minWidth = 36.dp, minHeight = 48.dp)
                                        .clip(CircleShape)
                                        .clickable(onClick = onTapShield)
                                        .padding(horizontal = 6.dp)
                                        .testTag("shield_button"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(
                                            imageVector = if (tab.isSecure) Icons.Rounded.Lock else Icons.Rounded.Shield,
                                            contentDescription = "Site privacy shield",
                                            tint = shieldTint,
                                            modifier = Modifier.size(17.dp)
                                        )
                                        if (tab.blockedTrackersCount > 0) {
                                            Spacer(modifier = Modifier.width(3.dp))
                                            Text(
                                                text = tab.blockedTrackersCount.coerceAtMost(99).toString(),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.primary,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    }
                                }
                            }

                            // Address text field or tappable URL pill
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .widthIn(min = 72.dp)
                                    .defaultMinSize(minHeight = 42.dp)
                                    .clip(RoundedCornerShape(21.dp))
                                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f))
                                    .clickable(enabled = !addressBarState.isEditing) { onTapBar() }
                                    .padding(horizontal = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (!addressBarState.isEditing) {
                                    if (tab == null || tab.isHomepage) {
                                        Icon(
                                            imageVector = Icons.Rounded.Search,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                    }
                                    Text(
                                        text = if (tab == null || tab.isHomepage) {
                                            "Search or enter address"
                                        } else {
                                            tab.host.ifBlank { tab.url }
                                        },
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = if (tab == null || tab.isHomepage) {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        } else {
                                            MaterialTheme.colorScheme.onSurface
                                        },
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                } else {
                                    BasicTextField(
                                        value = fieldValue,
                                        onValueChange = { updated ->
                                            fieldValue = updated
                                            onTextChange(updated.text)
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
                                                .size(32.dp)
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
                                            .size(width = 42.dp, height = 48.dp)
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
                                        .size(width = 42.dp, height = 48.dp)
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
                                        .size(width = 42.dp, height = 48.dp)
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
                                if (tab != null && !tab.isHomepage) {
                                    if (tab.canGoForward) {
                                        IconButton(
                                            onClick = onForward,
                                            modifier = Modifier
                                                .size(width = 38.dp, height = 48.dp)
                                                .minimumInteractiveComponentSize()
                                        ) {
                                            Icon(
                                                imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                                                contentDescription = "Forward",
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                    }
                                    ReloadChromeButton(
                                        isLoading = tab.isLoading,
                                        reducedMotion = reducedMotion,
                                        onClick = onReloadOrStop
                                    )
                                } else if (voiceAvailable) {
                                    IconButton(
                                        onClick = onVoiceSearch,
                                        modifier = Modifier
                                            .size(width = 40.dp, height = 48.dp)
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
        modifier = Modifier
            .size(width = 40.dp, height = 48.dp)
            .minimumInteractiveComponentSize()
    ) {
        Icon(
            imageVector = if (isLoading) Icons.Rounded.Close else Icons.Rounded.Refresh,
            contentDescription = if (isLoading) "Stop" else "Reload",
            modifier = Modifier
                .size(20.dp)
                .graphicsLayer {
                    if (!isLoading) rotationZ = rotation
                }
        )
    }
}

@Composable
private fun TabCountPillButton(
    count: Int,
    onClick: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier = Modifier
            .size(width = 44.dp, height = 48.dp)
            .pressScale(interaction, pressedScale = 0.92f)
            .clip(RoundedCornerShape(14.dp))
            .clickable(
                interactionSource = interaction,
                indication = androidx.compose.material3.ripple(bounded = false, radius = 22.dp),
                onClick = onClick
            )
            .testTag("tab_switcher_button"),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(24.dp)
                .border(
                    1.6.dp,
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
private fun MenuChromeButton(onClick: () -> Unit) {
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
            modifier = Modifier.size(20.dp)
        )
    }
}
