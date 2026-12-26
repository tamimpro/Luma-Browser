package com.example.ui.screens

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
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
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DriveFileMove
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Security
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.BrowserTab
import com.example.core.SafeUtils
import com.example.core.TabClusterState
import com.example.core.TabGroup
import com.example.darkweb.DarkWebTabRecord
import com.example.darkweb.TabType
import com.example.darkweb.TorPhase
import com.example.ui.components.AstronomyEmptyState
import com.example.ui.components.EmptyIllustrationKind
import com.example.ui.components.LumaMotion
import com.example.ui.components.SiteFavicon
import com.example.ui.components.pressScale
import com.example.ui.components.rememberReducedMotion
import com.example.ui.theme.LumaSpace
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.abs

internal object ThumbnailMemoryCache {
    private const val MAX_CACHE_BYTES = 6 * 1024 * 1024 // 6 MB cap

    private val cache = object : LruCache<String, Bitmap>(MAX_CACHE_BYTES) {
        override fun sizeOf(key: String, value: Bitmap): Int {
            return if (value.isRecycled) 1 else value.allocationByteCount.coerceAtLeast(1)
        }
    }

    fun buildKey(path: String, lastModifiedMs: Long, url: String): String =
        "$path|$lastModifiedMs|$url"

    fun get(key: String): Bitmap? {
        val bmp = cache.get(key) ?: return null
        return if (bmp.isRecycled) {
            cache.remove(key)
            null
        } else {
            bmp
        }
    }

    fun put(key: String, bitmap: Bitmap) {
        if (!bitmap.isRecycled) {
            cache.put(key, bitmap)
        }
    }

    fun evictByPath(path: String) {
        val prefix = "$path|"
        val snapshot = cache.snapshot().keys
        for (key in snapshot) {
            if (key == path || key.startsWith(prefix)) {
                cache.remove(key)
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TabSwitcherScreen(
    cluster: TabClusterState,
    initialPrivate: Boolean,
    initialDarkWeb: Boolean = false,
    darkWebTabs: List<DarkWebTabRecord> = emptyList(),
    torPhase: TorPhase = TorPhase.DISCONNECTED,
    torPercent: Int = 0,
    focusGroupId: String? = null,
    onSelectTab: (String) -> Unit,
    onNewTab: (Boolean) -> Unit,
    onNewDarkWebTab: () -> Unit = {},
    onSelectDarkWebTab: (String) -> Unit = {},
    onCloseDarkWebTab: (String) -> Unit = {},
    onCloseTab: (String) -> Unit,
    onCloseOthers: (String) -> Unit,
    onDuplicateTab: (String) -> Unit,
    onTogglePin: (String) -> Unit,
    onMoveTabToGroup: (String) -> Unit,
    onToggleGroupCollapse: (String) -> Unit,
    onEditGroup: (TabGroup) -> Unit,
    onOpenSettings: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val reducedMotion = rememberReducedMotion()
    var activeSection by remember(initialPrivate, initialDarkWeb, focusGroupId) {
        mutableStateOf(
            when {
                initialDarkWeb -> TabType.DARK_WEB
                focusGroupId != null -> {
                    val isPriv = cluster.groups.firstOrNull { it.id == focusGroupId }?.isPrivate ?: initialPrivate
                    if (isPriv) TabType.PRIVATE else TabType.NORMAL
                }
                initialPrivate -> TabType.PRIVATE
                else -> TabType.NORMAL
            }
        )
    }

    Surface(
        color = MaterialTheme.colorScheme.background,
        modifier = modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))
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
                        val normalCount = com.example.core.TabSessionPoolPolicy.countNormalTabs(cluster.tabs)
                        val privateCount = com.example.core.TabSessionPoolPolicy.countPrivateTabs(cluster.tabs)
                        val darkWebCount = darkWebTabs.size
                        SegmentedButton(
                            selected = activeSection == TabType.NORMAL,
                            onClick = { activeSection = TabType.NORMAL },
                            shape = SegmentedButtonDefaults.itemShape(0, 3),
                            modifier = Modifier.testTag("tab_segment_normal")
                        ) {
                            Text(
                                text = "Tabs ($normalCount)",
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        SegmentedButton(
                            selected = activeSection == TabType.PRIVATE,
                            onClick = { activeSection = TabType.PRIVATE },
                            shape = SegmentedButtonDefaults.itemShape(1, 3),
                            modifier = Modifier.testTag("tab_segment_private")
                        ) {
                            Text(
                                text = "Priv ($privateCount)",
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        SegmentedButton(
                            selected = activeSection == TabType.DARK_WEB,
                            onClick = { activeSection = TabType.DARK_WEB },
                            shape = SegmentedButtonDefaults.itemShape(2, 3),
                            modifier = Modifier.testTag("tab_segment_darkweb")
                        ) {
                            Text(
                                text = "DW ($darkWebCount)",
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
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
                    targetState = activeSection,
                    transitionSpec = {
                        val dir = if (targetState.ordinal >= initialState.ordinal) 1 else -1
                        (slideInHorizontally(LumaMotion.spec(reducedMotion, 220)) { it * dir / 4 } +
                            fadeIn(LumaMotion.spec(reducedMotion, 200))) togetherWith
                            (slideOutHorizontally(LumaMotion.spec(reducedMotion, 180)) { -it * dir / 4 } +
                                fadeOut(LumaMotion.spec(reducedMotion, 150)))
                    },
                    label = "tabSectionTransition",
                    modifier = Modifier.weight(1f)
                ) { section ->
                    if (section == TabType.DARK_WEB) {
                        DarkWebTabSection(
                            tabs = darkWebTabs,
                            torPhase = torPhase,
                            torPercent = torPercent,
                            onNewDarkWebTab = onNewDarkWebTab,
                            onSelectDarkWebTab = onSelectDarkWebTab,
                            onCloseDarkWebTab = onCloseDarkWebTab
                        )
                    } else {
                    val isPrivateTab = section == TabType.PRIVATE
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
                                title = if (isPrivateTab) "No private tabs open" else "No tabs open",
                                subtitle = if (isPrivateTab) {
                                    "Private tabs clear cookies and history when closed."
                                } else {
                                    "Start a new tab to explore the web cleanly."
                                }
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
                        val gridState = rememberLazyGridState()
                        LaunchedEffect(focusGroupId, isPrivateTab, renderedEntries.size) {
                            if (focusGroupId != null) {
                                val targetIndex = renderedEntries.indexOfFirst {
                                    it is SwitcherGridEntry.GroupHeader && it.group.id == focusGroupId
                                }
                                if (targetIndex >= 0) {
                                    try {
                                        gridState.animateScrollToItem(targetIndex)
                                    } catch (_: Throwable) {}
                                }
                            }
                        }

                        val hasOtherGroups = modeGroups.size > 1
                        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                            val gridColumns = if (maxWidth >= 600.dp) {
                                GridCells.Adaptive(minSize = 180.dp)
                            } else {
                                GridCells.Fixed(2)
                            }
                            LazyVerticalGrid(
                                state = gridState,
                                columns = gridColumns,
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
                                                span = { GridItemSpan(maxLineSpan) }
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
                                                    canMoveToGroup = hasOtherGroups || (entry.group == null && modeGroups.isNotEmpty()),
                                                    reducedMotion = reducedMotion,
                                                    onSelect = { onSelectTab(entry.tab.id) },
                                                    onClose = { onCloseTab(entry.tab.id) },
                                                    onPin = { onTogglePin(entry.tab.id) },
                                                    onMoveToGroup = { onMoveTabToGroup(entry.tab.id) },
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
                }
            }

            val fabInteraction = remember { MutableInteractionSource() }
            FloatingActionButton(
                onClick = {
                    when (activeSection) {
                        TabType.NORMAL -> onNewTab(false)
                        TabType.PRIVATE -> onNewTab(true)
                        TabType.DARK_WEB -> onNewDarkWebTab()
                    }
                },
                interactionSource = fabInteraction,
                containerColor = if (activeSection == TabType.DARK_WEB) Color(0xFF00F5A0) else MaterialTheme.colorScheme.primary,
                contentColor = if (activeSection == TabType.DARK_WEB) Color(0xFF05080D) else MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(LumaSpace.xl)
                    .pressScale(fabInteraction, pressedScale = 0.93f)
                    .testTag("new_tab_fab")
            ) {
                Icon(
                    Icons.Rounded.Add,
                    contentDescription = when (activeSection) {
                        TabType.DARK_WEB -> "New DarkWeb tab"
                        TabType.PRIVATE -> "New private tab"
                        TabType.NORMAL -> "New tab"
                    }
                )
            }
        }
    }
}

@Composable
private fun DarkWebTabSection(
    tabs: List<DarkWebTabRecord>,
    torPhase: TorPhase,
    torPercent: Int,
    onNewDarkWebTab: () -> Unit,
    onSelectDarkWebTab: (String) -> Unit,
    onCloseDarkWebTab: (String) -> Unit
) {
    val accent = if (torPhase == TorPhase.CONNECTED) Color(0xFF00F5A0) else Color(0xFF00D9F5)
    if (tabs.isEmpty()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.Security,
                contentDescription = "DarkWeb Tor mode",
                tint = Color(0xFF00F5A0),
                modifier = Modifier.size(48.dp)
            )
            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = "No DarkWeb tabs open",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "DarkWeb tabs run in an isolated process routed strictly through embedded Tor with remote DNS and zero normal history.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center
            )
            Spacer(modifier = Modifier.height(18.dp))
            Button(
                onClick = onNewDarkWebTab,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("new_darkweb_tab_button")
            ) {
                Icon(Icons.Rounded.Security, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text("New DarkWeb Tab")
            }
        }
    } else {
        Column(modifier = Modifier.fillMaxSize()) {
            Surface(
                color = Color(0xFF0A1019),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = LumaSpace.lg, vertical = LumaSpace.xs)
                    .border(1.dp, accent.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = if (torPhase == TorPhase.CONNECTED) {
                            "Tor Connected (100%)"
                        } else {
                            "Tor: ${torPhase.label} ($torPercent%)"
                        },
                        color = accent,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "ISOLATED :darkweb",
                        color = Color(0xFF8EA8A0),
                        style = MaterialTheme.typography.labelSmall
                    )
                }
            }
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
                items(tabs.size, key = { tabs[it].id }) { index ->
                    val rec = tabs[index]
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = Color(0xFF0A1019)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(156.dp)
                            .border(
                                1.2.dp,
                                if (rec.isOnion) Color(0xFF00F5A0).copy(alpha = 0.7f) else Color(0xFF00D9F5).copy(alpha = 0.45f),
                                RoundedCornerShape(16.dp)
                            )
                            .clip(RoundedCornerShape(16.dp))
                            .clickable { onSelectDarkWebTab(rec.id) }
                            .testTag("darkweb_tab_card_${rec.id}")
                    ) {
                        Column(modifier = Modifier.fillMaxSize()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(Color(0xFF101927))
                                    .padding(start = 10.dp, end = 2.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Security,
                                    contentDescription = null,
                                    tint = if (rec.isOnion) Color(0xFF00F5A0) else Color(0xFF00D9F5),
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (rec.isOnion) "ONION" else "TOR",
                                    color = if (rec.isOnion) Color(0xFF00F5A0) else Color(0xFF00D9F5),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(
                                    onClick = { onCloseDarkWebTab(rec.id) },
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("darkweb_tab_close_${rec.id}")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = "Close DarkWeb tab",
                                        tint = Color(0xFF8EA8A0),
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(12.dp),
                                verticalArrangement = Arrangement.Center
                            ) {
                                Text(
                                    text = rec.title.ifBlank { "DarkWeb Tab" },
                                    color = Color(0xFFEAF7F2),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = rec.displayHost.ifBlank { "Ready via Tor" },
                                    color = Color(0xFF8EA8A0),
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
    canMoveToGroup: Boolean,
    reducedMotion: Boolean,
    onSelect: () -> Unit,
    onClose: () -> Unit,
    onPin: () -> Unit,
    onMoveToGroup: () -> Unit,
    onDuplicate: () -> Unit,
    onCloseOthers: () -> Unit,
    modifier: Modifier = Modifier
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val interaction = remember { MutableInteractionSource() }
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val dismissThresholdPx = with(density) { 88.dp.toPx() }
    val swipeOffsetX = remember(tab.id) { Animatable(0f) }
    var tickedThreshold by remember(tab.id) { mutableStateOf(false) }

    val borderColor = when {
        group != null -> Color(group.color.argb)
        isActive -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.outline
    }

    val thumbPath = tab.thumbnailPath
    val thumbnailBitmap by produceState<Bitmap?>(
        initialValue = null,
        key1 = thumbPath,
        key2 = tab.url,
        key3 = tab.isPrivate
    ) {
        if (tab.isPrivate || thumbPath.isNullOrBlank()) {
            value = null
        } else {
            value = withContext(Dispatchers.IO) {
                SafeUtils.safeCall("TabPreviewCard", null) {
                    val f = File(thumbPath)
                    if (!f.exists()) return@safeCall null
                    val versionedKey = ThumbnailMemoryCache.buildKey(thumbPath, f.lastModified(), tab.url)
                    ThumbnailMemoryCache.get(versionedKey)?.let { return@safeCall it }
                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeFile(f.absolutePath, bounds)
                    val sampleOpts = BitmapFactory.Options().apply {
                        inSampleSize = com.example.core.TabSessionPoolPolicy.computeThumbnailSampleSize(
                            rawWidth = bounds.outWidth,
                            rawHeight = bounds.outHeight
                        )
                    }
                    BitmapFactory.decodeFile(f.absolutePath, sampleOpts)?.takeIf { !it.isRecycled }?.also { bmp ->
                        ThumbnailMemoryCache.put(versionedKey, bmp)
                    }
                }
            }
        }
    }

    val cardAlpha = (1f - (abs(swipeOffsetX.value) / (dismissThresholdPx * 2.1f))).coerceIn(0.25f, 1f)
    val cardRotation = (swipeOffsetX.value / (dismissThresholdPx * 1.4f)).coerceIn(-1f, 1f) * 8f

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = modifier
            .fillMaxWidth()
            .height(186.dp)
            .graphicsLayer {
                translationX = swipeOffsetX.value
                rotationZ = cardRotation
                alpha = cardAlpha
            }
            .pointerInput(tab.id) {
                detectHorizontalDragGestures(
                    onDragEnd = {
                        scope.launch {
                            val dist = swipeOffsetX.value
                            if (abs(dist) >= dismissThresholdPx) {
                                val target = if (dist > 0) dismissThresholdPx * 3f else -dismissThresholdPx * 3f
                                swipeOffsetX.animateTo(target, LumaMotion.spec(reducedMotion, 160))
                                onClose()
                            } else {
                                tickedThreshold = false
                                swipeOffsetX.animateTo(0f, LumaMotion.springCard(reducedMotion))
                            }
                        }
                    },
                    onDragCancel = {
                        tickedThreshold = false
                        scope.launch {
                            swipeOffsetX.animateTo(0f, LumaMotion.springCard(reducedMotion))
                        }
                    },
                    onHorizontalDrag = { _, dragAmount ->
                        val next = swipeOffsetX.value + dragAmount
                        if (!tickedThreshold && abs(next) >= dismissThresholdPx) {
                            tickedThreshold = true
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        } else if (tickedThreshold && abs(next) < dismissThresholdPx) {
                            tickedThreshold = false
                        }
                        scope.launch { swipeOffsetX.snapTo(next) }
                    }
                )
            }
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

            // Card Header with favicon, domain/title and 48dp touch-safe close/options controls
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.75f))
                    .padding(start = 10.dp, end = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                when {
                    tab.isPinned -> Icon(
                        imageVector = Icons.Rounded.PushPin,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(15.dp)
                    )
                    tab.isPrivate -> Icon(
                        imageVector = Icons.Rounded.VisibilityOff,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(15.dp)
                    )
                    tab.isHomepage -> Icon(
                        imageVector = Icons.Rounded.Public,
                        contentDescription = null,
                        tint = if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(15.dp)
                    )
                    else -> SiteFavicon(
                        url = tab.url,
                        title = tab.title,
                        size = 18.dp,
                        cornerRadius = 5.dp
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))

                Text(
                    text = if (tab.isHomepage) "Home" else tab.host.ifBlank { tab.title.ifBlank { "New Tab" } },
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )

                IconButton(
                    onClick = onClose,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("tab_close_${tab.id}")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Close tab",
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            // Thumbnail or strong page-identity area with readable 2-line title & options trigger
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background)
            ) {
                if (thumbnailBitmap != null) {
                    Image(
                        bitmap = thumbnailBitmap!!.asImageBitmap(),
                        contentDescription = tab.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                    // Subtle readable title banner over bottom of thumbnail
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.88f))
                            .padding(start = 10.dp, end = 44.dp, top = 6.dp, bottom = 6.dp)
                    ) {
                        Text(
                            text = tab.title.ifBlank { if (tab.isHomepage) "LumaBrowser Home" else tab.host },
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                } else {
                    Column(
                        horizontalAlignment = Alignment.Start,
                        verticalArrangement = Arrangement.Center,
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                androidx.compose.ui.graphics.Brush.verticalGradient(
                                    colors = listOf(
                                        MaterialTheme.colorScheme.primary.copy(alpha = if (isActive) 0.14f else 0.08f),
                                        MaterialTheme.colorScheme.background
                                    )
                                )
                            )
                            .padding(start = 12.dp, end = 12.dp, top = 10.dp, bottom = 10.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (tab.isPrivate || tab.isHomepage) {
                                Icon(
                                    imageVector = if (tab.isPrivate) Icons.Rounded.VisibilityOff else Icons.Rounded.Public,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(24.dp)
                                )
                            } else {
                                SiteFavicon(
                                    url = tab.url,
                                    title = tab.title,
                                    size = 28.dp,
                                    cornerRadius = 7.dp
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            if (tab.isFtpPage) {
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = MaterialTheme.colorScheme.primaryContainer
                                ) {
                                    Text(
                                        text = "FTP",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = tab.title.ifBlank { if (tab.isHomepage) "LumaBrowser Home" else tab.host.ifBlank { "New Tab" } },
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(end = 28.dp)
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = if (tab.isHomepage) "Start page" else tab.host,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(end = 28.dp)
                        )
                    }
                }

                // Reachable 48dp options trigger anchored at bottom-end so header title never gets crushed
                Box(modifier = Modifier.align(Alignment.BottomEnd)) {
                    IconButton(
                        onClick = { menuExpanded = true },
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.MoreVert,
                            contentDescription = "Tab options",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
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
                        if (canMoveToGroup) {
                            DropdownMenuItem(
                                text = { Text("Move to group") },
                                leadingIcon = { Icon(Icons.AutoMirrored.Rounded.DriveFileMove, null) },
                                onClick = { menuExpanded = false; onMoveToGroup() }
                            )
                        }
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
            }
        }
    }
}
