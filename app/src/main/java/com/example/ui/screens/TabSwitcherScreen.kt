package com.example.ui.screens

import android.graphics.BitmapFactory
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.BrowserTab
import com.example.core.SafeUtils
import com.example.core.TabClusterState
import com.example.core.TabGroup
import com.example.ui.components.AstronomyEmptyState
import com.example.ui.components.EmptyIllustrationKind
import com.example.ui.components.LumaMotion
import com.example.ui.components.pressScale
import com.example.ui.components.rememberReducedMotion
import com.example.ui.theme.LumaSpace
import java.io.File

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TabSwitcherScreen(
    cluster: TabClusterState,
    initialPrivate: Boolean,
    onSelectTab: (String) -> Unit,
    onNewTab: (Boolean) -> Unit,
    onCloseTab: (String) -> Unit,
    onCloseOthers: (String) -> Unit,
    onDuplicateTab: (String) -> Unit,
    onTogglePin: (String) -> Unit,
    onToggleGroupCollapse: (String) -> Unit,
    onEditGroup: (TabGroup) -> Unit,
    onOpenSettings: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val reducedMotion = rememberReducedMotion()
    var showPrivateSection by remember { mutableStateOf(initialPrivate) }

    Surface(
        color = MaterialTheme.colorScheme.background,
        modifier = modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Top bar with Tabs/Private switcher + direct Settings + Close
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = LumaSpace.lg, vertical = LumaSpace.md),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.weight(1f, fill = false)) {
                        val normalCount = cluster.tabs.count { !it.isPrivate }
                        val privateCount = cluster.tabs.count { it.isPrivate }
                        SegmentedButton(
                            selected = !showPrivateSection,
                            onClick = { showPrivateSection = false },
                            shape = SegmentedButtonDefaults.itemShape(0, 2)
                        ) {
                            Text(
                                text = "Tabs ($normalCount)",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        SegmentedButton(
                            selected = showPrivateSection,
                            onClick = { showPrivateSection = true },
                            shape = SegmentedButtonDefaults.itemShape(1, 2)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    Icons.Rounded.VisibilityOff,
                                    contentDescription = null,
                                    modifier = Modifier.size(15.dp)
                                )
                                Spacer(modifier = Modifier.width(5.dp))
                                Text(
                                    text = "Private ($privateCount)",
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = onOpenSettings,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("tab_switcher_settings_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Settings,
                                contentDescription = "Settings",
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Close tab switcher",
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }

                AnimatedContent(
                    targetState = showPrivateSection,
                    transitionSpec = {
                        val dir = if (targetState) 1 else -1
                        (slideInHorizontally(LumaMotion.spec(reducedMotion, 220)) { it * dir / 4 } +
                            fadeIn(LumaMotion.spec(reducedMotion, 200))) togetherWith
                            (slideOutHorizontally(LumaMotion.spec(reducedMotion, 180)) { -it * dir / 4 } +
                                fadeOut(LumaMotion.spec(reducedMotion, 150)))
                    },
                    label = "tabSectionTransition",
                    modifier = Modifier.weight(1f)
                ) { isPrivateTab ->
                    val modeTabs = cluster.tabs.filter { it.isPrivate == isPrivateTab }
                    val modeGroups = cluster.groups.filter { it.isPrivate == isPrivateTab }.associateBy { it.id }

                    if (modeTabs.isEmpty()) {
                        Column(
                            modifier = Modifier.fillMaxSize(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            AstronomyEmptyState(
                                kind = EmptyIllustrationKind.TABS,
                                title = if (isPrivateTab) "No private tabs open" else "No tabs open"
                            )
                            Button(
                                onClick = { onNewTab(isPrivateTab) },
                                modifier = Modifier.minimumInteractiveComponentSize()
                            ) {
                                Icon(Icons.Rounded.Add, contentDescription = null)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(if (isPrivateTab) "New Private Tab" else "New Tab")
                            }
                        }
                    } else {
                        val renderedEntries = buildGridEntries(modeTabs, modeGroups, cluster.activeTabId)
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(2),
                            contentPadding = PaddingValues(
                                start = LumaSpace.lg,
                                end = LumaSpace.lg,
                                top = LumaSpace.sm,
                                bottom = 96.dp
                            ),
                            horizontalArrangement = Arrangement.spacedBy(LumaSpace.md),
                            verticalArrangement = Arrangement.spacedBy(LumaSpace.md),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            renderedEntries.forEach { entry ->
                                when (entry) {
                                    is SwitcherGridEntry.GroupHeader -> {
                                        item(
                                            key = "group_${entry.group.id}",
                                            span = { GridItemSpan(2) }
                                        ) {
                                            GroupHeaderPill(
                                                group = entry.group,
                                                count = entry.count,
                                                isActiveGroup = entry.isActiveGroup,
                                                reducedMotion = reducedMotion,
                                                onToggleCollapse = { onToggleGroupCollapse(entry.group.id) },
                                                onLongPress = { onEditGroup(entry.group) },
                                                modifier = Modifier.animateItem(
                                                    placementSpec = LumaMotion.springSnappy(reducedMotion)
                                                )
                                            )
                                        }
                                    }
                                    is SwitcherGridEntry.TabCard -> {
                                        item(key = entry.tab.id) {
                                            TabPreviewCard(
                                                tab = entry.tab,
                                                group = entry.group,
                                                isActive = entry.tab.id == cluster.activeTabId,
                                                onSelect = { onSelectTab(entry.tab.id) },
                                                onClose = { onCloseTab(entry.tab.id) },
                                                onPin = { onTogglePin(entry.tab.id) },
                                                onDuplicate = { onDuplicateTab(entry.tab.id) },
                                                onCloseOthers = { onCloseOthers(entry.tab.id) },
                                                modifier = Modifier.animateItem(
                                                    placementSpec = LumaMotion.springSnappy(reducedMotion)
                                                )
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            val fabInteraction = remember { MutableInteractionSource() }
            FloatingActionButton(
                onClick = { onNewTab(showPrivateSection) },
                interactionSource = fabInteraction,
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(LumaSpace.xl)
                    .pressScale(fabInteraction, pressedScale = 0.93f)
                    .testTag("new_tab_fab")
            ) {
                Icon(Icons.Rounded.Add, contentDescription = "New tab")
            }
        }
    }
}

private sealed interface SwitcherGridEntry {
    data class GroupHeader(
        val group: TabGroup,
        val count: Int,
        val isActiveGroup: Boolean
    ) : SwitcherGridEntry

    data class TabCard(
        val tab: BrowserTab,
        val group: TabGroup?
    ) : SwitcherGridEntry
}

private fun buildGridEntries(
    tabs: List<BrowserTab>,
    groupsById: Map<String, TabGroup>,
    activeTabId: String?
): List<SwitcherGridEntry> {
    val entries = mutableListOf<SwitcherGridEntry>()
    val seenGroups = mutableSetOf<String>()

    for (tab in tabs) {
        val gid = tab.groupId
        val group = gid?.let { groupsById[it] }
        if (group != null) {
            if (seenGroups.add(group.id)) {
                val members = tabs.filter { it.groupId == group.id }
                val activeInGroup = members.any { it.id == activeTabId }
                entries.add(SwitcherGridEntry.GroupHeader(group, members.size, activeInGroup))
                if (!group.isCollapsed) {
                    members.forEach { member ->
                        entries.add(SwitcherGridEntry.TabCard(member, group))
                    }
                }
            }
        } else {
            entries.add(SwitcherGridEntry.TabCard(tab, null))
        }
    }
    return entries
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun GroupHeaderPill(
    group: TabGroup,
    count: Int,
    isActiveGroup: Boolean,
    reducedMotion: Boolean,
    onToggleCollapse: () -> Unit,
    onLongPress: () -> Unit,
    modifier: Modifier = Modifier
) {
    val groupColor = Color(group.color.argb)
    val chevronRotation by animateFloatAsState(
        targetValue = if (group.isCollapsed) 0f else 180f,
        animationSpec = LumaMotion.spec(reducedMotion, 200),
        label = "groupChevron"
    )

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (isActiveGroup) groupColor.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surface,
        modifier = modifier
            .fillMaxWidth()
            .border(
                width = if (isActiveGroup) 1.5.dp else 1.dp,
                color = groupColor.copy(alpha = if (isActiveGroup) 0.85f else 0.45f),
                shape = RoundedCornerShape(14.dp)
            )
            .clip(RoundedCornerShape(14.dp))
            .combinedClickable(
                onClick = onToggleCollapse,
                onLongClick = onLongPress
            )
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(groupColor)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = group.name,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (isActiveGroup) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = groupColor,
                    modifier = Modifier.padding(end = 8.dp)
                ) {
                    Text(
                        text = "Active",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFF070B16),
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                    )
                }
            }
            Surface(
                shape = CircleShape,
                color = groupColor.copy(alpha = 0.22f)
            ) {
                Text(
                    text = count.toString(),
                    style = MaterialTheme.typography.labelMedium,
                    color = groupColor,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                )
            }
            Spacer(modifier = Modifier.width(6.dp))
            Icon(
                imageVector = Icons.Rounded.ExpandMore,
                contentDescription = if (group.isCollapsed) "Expand group" else "Collapse group",
                modifier = Modifier.graphicsLayer { rotationZ = chevronRotation }
            )
        }
    }
}

@Composable
private fun TabPreviewCard(
    tab: BrowserTab,
    group: TabGroup?,
    isActive: Boolean,
    onSelect: () -> Unit,
    onClose: () -> Unit,
    onPin: () -> Unit,
    onDuplicate: () -> Unit,
    onCloseOthers: () -> Unit,
    modifier: Modifier = Modifier
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val interaction = remember { MutableInteractionSource() }
    val borderColor = when {
        group != null -> Color(group.color.argb)
        isActive -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.outline
    }

    val thumbnailBitmap = remember(tab.thumbnailPath, tab.isPrivate) {
        if (tab.isPrivate || tab.thumbnailPath.isNullOrBlank()) null
        else SafeUtils.safeCall("TabPreviewCard", null) {
            val f = File(tab.thumbnailPath)
            if (f.exists()) BitmapFactory.decodeFile(f.absolutePath) else null
        }
    }

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = modifier
            .fillMaxWidth()
            .height(186.dp)
            .pressScale(interaction, pressedScale = 0.97f)
            .border(
                width = if (isActive || group != null) 1.5.dp else 1.dp,
                color = borderColor,
                shape = RoundedCornerShape(16.dp)
            )
            .clip(RoundedCornerShape(16.dp))
            .clickable(
                interactionSource = interaction,
                indication = androidx.compose.material3.ripple(),
                onClick = onSelect
            )
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            if (group != null) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .background(Color(group.color.argb))
                )
            }

            // Card Header with guaranteed single-line title + host and reachable actions
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
                    .padding(start = 10.dp, end = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = when {
                        tab.isPinned -> Icons.Rounded.PushPin
                        tab.isPrivate -> Icons.Rounded.VisibilityOff
                        else -> Icons.Rounded.Public
                    },
                    contentDescription = null,
                    tint = if (tab.isPinned || isActive) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(14.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(vertical = 6.dp)
                ) {
                    Text(
                        text = tab.title.ifBlank { "New Tab" },
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (tab.isHomepage) "Home" else tab.host,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Box {
                    IconButton(
                        onClick = { menuExpanded = true },
                        modifier = Modifier.size(width = 32.dp, height = 44.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.MoreVert,
                            contentDescription = "Tab options",
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text(if (tab.isPinned) "Unpin tab" else "Pin tab") },
                            onClick = { menuExpanded = false; onPin() }
                        )
                        DropdownMenuItem(
                            text = { Text("Duplicate") },
                            leadingIcon = { Icon(Icons.Rounded.ContentCopy, null) },
                            onClick = { menuExpanded = false; onDuplicate() }
                        )
                        DropdownMenuItem(
                            text = { Text("Close other tabs") },
                            onClick = { menuExpanded = false; onCloseOthers() }
                        )
                    }
                }

                IconButton(
                    onClick = onClose,
                    modifier = Modifier.size(width = 34.dp, height = 44.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Close tab",
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            // Thumbnail area
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background),
                contentAlignment = Alignment.Center
            ) {
                if (thumbnailBitmap != null) {
                    Image(
                        bitmap = thumbnailBitmap.asImageBitmap(),
                        contentDescription = tab.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(12.dp)
                    ) {
                        Icon(
                            imageVector = if (tab.isPrivate) Icons.Rounded.VisibilityOff else Icons.Rounded.Public,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.outline,
                            modifier = Modifier.size(26.dp)
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = if (tab.isHomepage) "Home" else tab.host,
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
