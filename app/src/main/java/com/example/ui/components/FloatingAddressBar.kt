package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
    onOpenTabSwitcher: () -> Unit,
    onOpenMenu: () -> Unit,
    onTapGroupChip: (String) -> Unit,
    onLongPressGroupChip: (TabGroup) -> Unit,
    onCycleGroupTab: () -> Unit,
    modifier: Modifier = Modifier
) {
    val focusRequester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current

    var fieldValue by remember {
        mutableStateOf(TextFieldValue(addressBarState.editingText))
    }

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

    AnimatedVisibility(
        visible = visible || addressBarState.isEditing,
        enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
        exit = slideOutVertically(targetOffsetY = { it }) + fadeOut(),
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .imePadding()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Suggestions list above the address bar when editing
            if (addressBarState.isEditing && suggestions.isNotEmpty()) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.98f),
                    tonalElevation = 8.dp,
                    shadowElevation = 10.dp,
                    modifier = Modifier
                        .widthIn(max = 600.dp)
                        .fillMaxWidth()
                        .padding(bottom = 8.dp)
                ) {
                    LazyColumn(
                        modifier = Modifier.heightIn(max = 220.dp)
                    ) {
                        items(suggestions, key = { it.url }) { item ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onSubmitUrl(item.url) }
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = if (item.isBookmark) Icons.Rounded.Bookmark else Icons.Rounded.History,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(12.dp))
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
            if (!addressBarState.isEditing && activeGroup != null) {
                val groupColor = Color(activeGroup.color.argb)
                Row(
                    modifier = Modifier
                        .padding(bottom = 6.dp)
                        .clip(RoundedCornerShape(50))
                        .background(groupColor.copy(alpha = 0.92f))
                        .combinedClickable(
                            onClick = { onTapGroupChip(activeGroup.id) },
                            onLongClick = { onLongPressGroupChip(activeGroup) }
                        )
                        .padding(start = 12.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = activeGroup.name,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = Color(0xFF060916),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(Color(0xFF060916).copy(alpha = 0.22f))
                            .padding(horizontal = 6.dp, vertical = 1.dp)
                    ) {
                        Text(
                            text = groupTabCount.toString(),
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFF060916),
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Spacer(modifier = Modifier.width(2.dp))
                    Box(
                        modifier = Modifier
                            .size(26.dp)
                            .clip(CircleShape)
                            .clickable { onCycleGroupTab() }
                            .testTag("cycle_group_tab_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                            contentDescription = "Cycle group tab",
                            tint = Color(0xFF060916),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            // Main floating address capsule
            Surface(
                shape = RoundedCornerShape(26.dp),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
                tonalElevation = 8.dp,
                shadowElevation = 12.dp,
                modifier = Modifier
                    .widthIn(max = 620.dp)
                    .fillMaxWidth()
                    .border(
                        width = 1.dp,
                        color = if (tab?.isPrivate == true) {
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)
                        } else {
                            MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
                        },
                        shape = RoundedCornerShape(26.dp)
                    )
            ) {
                Column {
                    if (tab?.isLoading == true && !addressBarState.isEditing) {
                        LinearProgressIndicator(
                            progress = { (tab.progress.coerceIn(5, 100)) / 100f },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(2.dp),
                            color = MaterialTheme.colorScheme.secondary,
                            trackColor = Color.Transparent
                        )
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 6.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (!addressBarState.isEditing && tab != null && !tab.isHomepage) {
                            IconButton(
                                onClick = onBack,
                                enabled = tab.canGoBack,
                                modifier = Modifier.size(40.dp)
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
                                modifier = Modifier.padding(start = 8.dp, end = 4.dp),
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

                        // Address text field or tappable URL pill
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(20.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f))
                                .clickable(enabled = !addressBarState.isEditing) { onTapBar() }
                                .padding(horizontal = 12.dp, vertical = 10.dp)
                                .testTag("address_bar_field"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (!addressBarState.isEditing) {
                                Icon(
                                    imageVector = when {
                                        tab == null || tab.isHomepage -> Icons.Rounded.Search
                                        tab.isSecure -> Icons.Rounded.Lock
                                        else -> Icons.Rounded.Shield
                                    },
                                    contentDescription = null,
                                    tint = if (tab?.isSecure == true) MaterialTheme.colorScheme.secondary
                                    else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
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
                                if (tab != null && !tab.isHomepage && tab.blockedTrackersCount > 0) {
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Row(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(MaterialTheme.colorScheme.secondaryContainer)
                                            .padding(horizontal = 6.dp, vertical = 2.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Shield,
                                            contentDescription = "Blocked trackers",
                                            tint = MaterialTheme.colorScheme.secondary,
                                            modifier = Modifier.size(12.dp)
                                        )
                                        Spacer(modifier = Modifier.width(3.dp))
                                        Text(
                                            text = tab.blockedTrackersCount.toString(),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSecondaryContainer
                                        )
                                    }
                                }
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
                                        Box {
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
                                            .size(24.dp)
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
                                    modifier = Modifier.size(40.dp)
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
                                modifier = Modifier.size(40.dp)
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
                                modifier = Modifier.size(40.dp)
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
                                        modifier = Modifier.size(36.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                                            contentDescription = "Forward",
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                                IconButton(
                                    onClick = onReloadOrStop,
                                    modifier = Modifier.size(38.dp)
                                ) {
                                    Icon(
                                        imageVector = if (tab.isLoading) Icons.Rounded.Close else Icons.Rounded.Refresh,
                                        contentDescription = if (tab.isLoading) "Stop" else "Reload",
                                        modifier = Modifier.size(19.dp)
                                    )
                                }
                            } else {
                                if (voiceAvailable) {
                                    IconButton(
                                        onClick = onVoiceSearch,
                                        modifier = Modifier.size(38.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Mic,
                                            contentDescription = "Voice search",
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(19.dp)
                                        )
                                    }
                                }
                            }

                            // Tab switcher pill
                            Box(
                                modifier = Modifier
                                    .padding(horizontal = 2.dp)
                                    .size(34.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .border(
                                        1.6.dp,
                                        MaterialTheme.colorScheme.onSurface,
                                        RoundedCornerShape(10.dp)
                                    )
                                    .clickable { onOpenTabSwitcher() }
                                    .testTag("tab_switcher_button"),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = tabCountInMode.coerceAtMost(99).toString(),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold
                                )
                            }

                            IconButton(
                                onClick = onOpenMenu,
                                modifier = Modifier
                                    .size(40.dp)
                                    .testTag("browser_menu_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.MoreVert,
                                    contentDescription = "Browser menu",
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
