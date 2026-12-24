package com.example.core

import java.util.UUID

enum class GroupColor(val id: String, val label: String, val argb: Long) {
    NEBULA_VIOLET("nebula_violet", "Nebula Violet", 0xFF9C7CF4),
    LUNAR_CYAN("lunar_cyan", "Lunar Cyan", 0xFF4DD0E1),
    SOLAR_AMBER("solar_amber", "Solar Amber", 0xFFFFB74D),
    AURORA_EMERALD("aurora_emerald", "Aurora Emerald", 0xFF5EEAD4),
    NOVA_CORAL("nova_coral", "Nova Coral", 0xFFFF7A90),
    COMET_BLUE("comet_blue", "Comet Blue", 0xFF64B5F6),
    STARDUST_GOLD("stardust_gold", "Stardust Gold", 0xFFFFD54F),
    ECLIPSE_INDIGO("eclipse_indigo", "Eclipse Indigo", 0xFF7986CB);

    companion object {
        fun fromId(id: String?): GroupColor = entries.firstOrNull { it.id == id } ?: NEBULA_VIOLET
        fun cyclingAt(index: Int): GroupColor = entries[((index % entries.size) + entries.size) % entries.size]
    }
}

data class TabGroup(
    val id: String,
    val name: String,
    val color: GroupColor,
    val isPrivate: Boolean,
    val isCollapsed: Boolean = false,
    val createdAt: Long = System.currentTimeMillis()
)

enum class PageSecurityState {
    LOADING_NEUTRAL,
    SECURE,
    INSECURE_WARNING
}

data class BrowserTab(
    val id: String,
    val url: String = "",
    val pendingUrl: String? = null,
    val navigationId: Long = 0L,
    val title: String = "New Tab",
    val isPrivate: Boolean = false,
    val groupId: String? = null,
    val isPinned: Boolean = false,
    val desktopMode: Boolean = false,
    val textZoomPercent: Int = 100,
    val isLoading: Boolean = false,
    val progress: Int = 0,
    val canGoBack: Boolean = false,
    val canGoForward: Boolean = false,
    val isSecure: Boolean = false,
    val securityState: PageSecurityState = PageSecurityState.LOADING_NEUTRAL,
    val certificateInfo: PageCertificateInfo? = null,
    val hasMixedContentWarning: Boolean = false,
    val blockedTrackersCount: Int = 0,
    val thumbnailPath: String? = null,
    val hasCrashed: Boolean = false,
    val hasFirstPaint: Boolean = false,
    val openerTabId: String? = null,
    val isPopupTab: Boolean = false,
    val hasPopupUserHistory: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val lastActiveAt: Long = createdAt
) {
    val isHomepage: Boolean get() = url.isBlank() && pendingUrl.isNullOrBlank()
    val hasCommittedPage: Boolean get() = url.isNotBlank()
    val isFtpPage: Boolean get() = LocalNetworkPolicy.isFtpUrl(url)
    val host: String get() = if (url.isBlank()) "Luma Home" else UrlUtils.extractHost(url)
}

data class TabClusterState(
    val tabs: List<BrowserTab>,
    val groups: List<TabGroup>,
    val activeTabId: String?,
    val nextColorCursor: Int = 0
)

/**
 * Pure Chrome-style tab and tab-group state transformations.
 */
object TabGroupManager {

    fun openBlankTab(
        state: TabClusterState,
        isPrivate: Boolean,
        newTabId: String = UUID.randomUUID().toString()
    ): TabClusterState {
        val tab = BrowserTab(
            id = newTabId,
            url = "",
            title = if (isPrivate) "Private Tab" else "New Tab",
            isPrivate = isPrivate
        )
        return state.copy(
            tabs = state.tabs + tab,
            activeTabId = tab.id
        )
    }

    fun openBlankTabInGroup(
        state: TabClusterState,
        groupId: String,
        newTabId: String = UUID.randomUUID().toString()
    ): TabClusterState {
        val group = state.groups.firstOrNull { it.id == groupId } ?: return state
        val lastIdx = state.tabs.indexOfLast { it.groupId == groupId }
        val newTab = BrowserTab(
            id = newTabId,
            url = "",
            title = if (group.isPrivate) "Private Tab" else "New Tab",
            isPrivate = group.isPrivate,
            groupId = groupId
        )
        val mutable = state.tabs.toMutableList()
        if (lastIdx >= 0) mutable.add(lastIdx + 1, newTab) else mutable.add(newTab)
        val updatedGroups = state.groups.map {
            if (it.id == groupId && it.isCollapsed) it.copy(isCollapsed = false) else it
        }
        return state.copy(
            tabs = mutable,
            groups = updatedGroups,
            activeTabId = newTab.id
        )
    }

    fun openLinkInNewTab(
        state: TabClusterState,
        sourceTabId: String?,
        url: String,
        isPrivate: Boolean,
        switchToTab: Boolean = false,
        newTabId: String = UUID.randomUUID().toString()
    ): TabClusterState {
        val sourceIndex = state.tabs.indexOfFirst { it.id == sourceTabId }
        val newTab = BrowserTab(
            id = newTabId,
            url = url,
            title = UrlUtils.extractHost(url).ifBlank { url },
            isPrivate = isPrivate,
            groupId = null
        )
        val mutable = state.tabs.toMutableList()
        if (sourceIndex >= 0) {
            mutable.add(sourceIndex + 1, newTab)
        } else {
            mutable.add(newTab)
        }
        return state.copy(
            tabs = mutable,
            activeTabId = if (switchToTab) newTab.id else state.activeTabId
        )
    }

    /**
     * Opens a popup tab (from GeckoSession onNewSession / window.open / target=_blank)
     * and remembers its openerTabId so closing it returns focus directly to the opener.
     */
    fun openPopupTab(
        state: TabClusterState,
        openerTabId: String?,
        url: String,
        isPrivate: Boolean,
        newTabId: String = UUID.randomUUID().toString(),
        nowMs: Long = System.currentTimeMillis()
    ): TabClusterState {
        val sourceIndex = state.tabs.indexOfFirst { it.id == openerTabId }
        val newTab = BrowserTab(
            id = newTabId,
            url = url,
            title = UrlUtils.extractHost(url).ifBlank { url },
            isPrivate = isPrivate,
            groupId = null,
            openerTabId = openerTabId,
            isPopupTab = true,
            hasPopupUserHistory = false,
            createdAt = nowMs,
            lastActiveAt = nowMs
        )
        val mutable = state.tabs.toMutableList()
        if (sourceIndex >= 0) {
            mutable.add(sourceIndex + 1, newTab)
        } else {
            mutable.add(newTab)
        }
        return state.copy(
            tabs = mutable,
            activeTabId = newTab.id
        )
    }

    fun markTabActive(
        state: TabClusterState,
        tabId: String,
        nowMs: Long = System.currentTimeMillis()
    ): TabClusterState {
        if (state.tabs.none { it.id == tabId }) return state
        return state.copy(
            tabs = state.tabs.map { if (it.id == tabId) it.copy(lastActiveAt = nowMs) else it },
            activeTabId = tabId
        )
    }

    /**
     * Chrome-style "Open in new tab in group":
     * Inserts the new tab right after sourceTab in the same privacy mode and group.
     * If sourceTab has no group, creates a new group named after sourceTab's host with a cycling color,
     * and both sourceTab and the new tab join that group.
     */
    fun openLinkInGroup(
        state: TabClusterState,
        sourceTabId: String,
        url: String,
        switchToTab: Boolean = false,
        newTabId: String = UUID.randomUUID().toString(),
        newGroupId: String = UUID.randomUUID().toString()
    ): TabClusterState {
        val sourceIndex = state.tabs.indexOfFirst { it.id == sourceTabId }
        if (sourceIndex < 0) {
            return openLinkInNewTab(state, null, url, isPrivate = false, switchToTab = switchToTab, newTabId = newTabId)
        }
        val sourceTab = state.tabs[sourceIndex]
        val existingGroupId = sourceTab.groupId
        val mutableTabs = state.tabs.toMutableList()
        var updatedGroups = state.groups
        var colorCursor = state.nextColorCursor

        val targetGroupId: String
        if (existingGroupId != null && state.groups.any { it.id == existingGroupId }) {
            targetGroupId = existingGroupId
            updatedGroups = updatedGroups.map {
                if (it.id == targetGroupId && it.isCollapsed) it.copy(isCollapsed = false) else it
            }
        } else {
            targetGroupId = newGroupId
            val hostName = UrlUtils.extractHost(sourceTab.url)
                .ifBlank { UrlUtils.extractHost(url) }
                .ifBlank { "Group" }
            val color = GroupColor.cyclingAt(colorCursor)
            colorCursor += 1
            val createdGroup = TabGroup(
                id = targetGroupId,
                name = hostName,
                color = color,
                isPrivate = sourceTab.isPrivate
            )
            updatedGroups = updatedGroups + createdGroup
            mutableTabs[sourceIndex] = sourceTab.copy(groupId = targetGroupId)
        }

        val newTab = BrowserTab(
            id = newTabId,
            url = url,
            title = UrlUtils.extractHost(url).ifBlank { url },
            isPrivate = sourceTab.isPrivate,
            groupId = targetGroupId
        )
        mutableTabs.add(sourceIndex + 1, newTab)

        return state.copy(
            tabs = mutableTabs,
            groups = updatedGroups,
            activeTabId = if (switchToTab) newTab.id else state.activeTabId,
            nextColorCursor = colorCursor
        )
    }

    fun openLinkInSpecificGroup(
        state: TabClusterState,
        targetGroupId: String,
        url: String,
        newTabId: String = UUID.randomUUID().toString()
    ): TabClusterState {
        val group = state.groups.firstOrNull { it.id == targetGroupId } ?: return state
        val lastGroupTabIdx = state.tabs.indexOfLast { it.groupId == targetGroupId }
        val newTab = BrowserTab(
            id = newTabId,
            url = url,
            title = UrlUtils.extractHost(url).ifBlank { url },
            isPrivate = group.isPrivate,
            groupId = targetGroupId
        )
        val mutableTabs = state.tabs.toMutableList()
        if (lastGroupTabIdx >= 0) {
            mutableTabs.add(lastGroupTabIdx + 1, newTab)
        } else {
            mutableTabs.add(newTab)
        }
        val updatedGroups = state.groups.map {
            if (it.id == targetGroupId && it.isCollapsed) it.copy(isCollapsed = false) else it
        }
        return state.copy(tabs = mutableTabs, groups = updatedGroups)
    }

    fun cycleGroupTab(state: TabClusterState, currentTabId: String): TabClusterState {
        val currentTab = state.tabs.firstOrNull { it.id == currentTabId } ?: return state
        val gid = currentTab.groupId ?: return state
        val members = state.tabs.filter { it.groupId == gid && it.isPrivate == currentTab.isPrivate }
        if (members.size <= 1) return state
        val idx = members.indexOfFirst { it.id == currentTabId }
        val next = members[(idx + 1) % members.size]
        return state.copy(activeTabId = next.id)
    }

    fun removeTabFromGroup(state: TabClusterState, tabId: String): TabClusterState {
        val tab = state.tabs.firstOrNull { it.id == tabId } ?: return state
        if (tab.groupId == null) return state
        val updatedTabs = state.tabs.map { if (it.id == tabId) it.copy(groupId = null) else it }
        val remainingGroupIds = updatedTabs.mapNotNull { it.groupId }.toSet()
        return state.copy(
            tabs = updatedTabs,
            groups = state.groups.filter { it.id in remainingGroupIds }
        )
    }

    fun moveTabToGroup(state: TabClusterState, tabId: String, targetGroupId: String): TabClusterState {
        val targetGroup = state.groups.firstOrNull { it.id == targetGroupId } ?: return state
        val moving = state.tabs.firstOrNull { it.id == tabId } ?: return state
        if (moving.isPrivate != targetGroup.isPrivate || moving.groupId == targetGroupId) return state
        val without = state.tabs.filterNot { it.id == tabId }.toMutableList()
        val insertIdx = without.indexOfLast { it.groupId == targetGroupId }
        val updatedTab = moving.copy(groupId = targetGroupId)
        if (insertIdx >= 0) without.add(insertIdx + 1, updatedTab) else without.add(updatedTab)
        val remainingGroupIds = without.mapNotNull { it.groupId }.toSet()
        return state.copy(
            tabs = without,
            groups = state.groups.filter { it.id in remainingGroupIds }
        )
    }

    fun reorderTabInGroup(
        state: TabClusterState,
        groupId: String,
        fromTabId: String,
        toTabId: String
    ): TabClusterState {
        if (fromTabId == toTabId) return state
        val fromIdx = state.tabs.indexOfFirst { it.id == fromTabId && it.groupId == groupId }
        val toIdx = state.tabs.indexOfFirst { it.id == toTabId && it.groupId == groupId }
        if (fromIdx < 0 || toIdx < 0) return state
        val mutable = state.tabs.toMutableList()
        val item = mutable.removeAt(fromIdx)
        mutable.add(toIdx, item)
        return state.copy(tabs = mutable)
    }

    fun renameGroup(state: TabClusterState, groupId: String, newName: String): TabClusterState {
        val clean = newName.trim().ifBlank { return state }.take(40)
        return state.copy(
            groups = state.groups.map { if (it.id == groupId) it.copy(name = clean) else it }
        )
    }

    fun recolorGroup(state: TabClusterState, groupId: String, color: GroupColor): TabClusterState {
        return state.copy(
            groups = state.groups.map { if (it.id == groupId) it.copy(color = color) else it }
        )
    }

    fun toggleGroupCollapsed(state: TabClusterState, groupId: String): TabClusterState {
        return state.copy(
            groups = state.groups.map { if (it.id == groupId) it.copy(isCollapsed = !it.isCollapsed) else it }
        )
    }

    fun ungroup(state: TabClusterState, groupId: String): TabClusterState {
        return state.copy(
            tabs = state.tabs.map { if (it.groupId == groupId) it.copy(groupId = null) else it },
            groups = state.groups.filterNot { it.id == groupId }
        )
    }

    fun closeTab(state: TabClusterState, tabId: String): TabClusterState {
        val idx = state.tabs.indexOfFirst { it.id == tabId }
        if (idx < 0) return state
        val closedTab = state.tabs[idx]
        val closedGroupId = closedTab.groupId
        val remaining = state.tabs.filterNot { it.id == tabId }
        val remainingGroupIds = remaining.mapNotNull { it.groupId }.toSet()
        val prunedGroups = state.groups.filter { it.id in remainingGroupIds }

        val nextActiveId = if (state.activeTabId == tabId) {
            if (remaining.isEmpty()) {
                null
            } else if (closedTab.isPopupTab) {
                val openerStillOpen = closedTab.openerTabId?.let { openerId ->
                    remaining.firstOrNull { it.id == openerId }?.id
                }
                openerStillOpen
                    ?: remaining
                        .filter { it.isPrivate == closedTab.isPrivate }
                        .maxByOrNull { it.lastActiveAt }
                        ?.id
                    ?: remaining.maxByOrNull { it.lastActiveAt }?.id
            } else if (closedGroupId != null) {
                val oldMembers = state.tabs.filter { it.groupId == closedGroupId }
                val posInGroup = oldMembers.indexOfFirst { it.id == tabId }
                val remainingMembers = oldMembers.filterNot { it.id == tabId }
                if (remainingMembers.isNotEmpty()) {
                    val nearestIdx = posInGroup.coerceIn(0, remainingMembers.lastIndex)
                    remainingMembers[nearestIdx].id
                } else {
                    val sameMode = remaining.filter { it.isPrivate == closedTab.isPrivate }
                    val pool = sameMode.ifEmpty { remaining }
                    pool.maxByOrNull { it.lastActiveAt }?.id
                }
            } else {
                val sameMode = remaining.filter { it.isPrivate == closedTab.isPrivate }
                val pool = sameMode.ifEmpty { remaining }
                if (sameMode.isNotEmpty()) {
                    val posInMode = state.tabs.filter { it.isPrivate == closedTab.isPrivate }.indexOfFirst { it.id == tabId }
                    if (posInMode >= 0 && posInMode < sameMode.size) sameMode[posInMode].id else sameMode.last().id
                } else {
                    if (idx < pool.size) pool[idx].id else pool.last().id
                }
            }
        } else {
            state.activeTabId
        }
        return state.copy(tabs = remaining, groups = prunedGroups, activeTabId = nextActiveId)
    }

    fun closeOtherTabs(state: TabClusterState, keepTabId: String): TabClusterState {
        val kept = state.tabs.firstOrNull { it.id == keepTabId } ?: return state
        val remaining = state.tabs.filter { it.id == keepTabId || it.isPrivate != kept.isPrivate || it.isPinned }
        val remainingGroupIds = remaining.mapNotNull { it.groupId }.toSet()
        return state.copy(
            tabs = remaining,
            groups = state.groups.filter { it.id in remainingGroupIds },
            activeTabId = keepTabId
        )
    }

    fun togglePin(state: TabClusterState, tabId: String): TabClusterState {
        return state.copy(
            tabs = state.tabs.map { if (it.id == tabId) it.copy(isPinned = !it.isPinned) else it }
        )
    }

    fun duplicateTab(
        state: TabClusterState,
        tabId: String,
        newTabId: String = UUID.randomUUID().toString()
    ): TabClusterState {
        val idx = state.tabs.indexOfFirst { it.id == tabId }
        if (idx < 0) return state
        val source = state.tabs[idx]
        val copy = source.copy(
            id = newTabId,
            isPinned = false,
            hasFirstPaint = false,
            createdAt = System.currentTimeMillis()
        )
        val mutable = state.tabs.toMutableList()
        mutable.add(idx + 1, copy)
        return state.copy(tabs = mutable, activeTabId = copy.id)
    }
}
