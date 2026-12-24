package com.example.core

/**
 * Pure LRU session-pool and media-owner policy for keeping 30+ open tabs fast,
 * memory-safe, and free of wrong-tab audio leaks.
 */
object TabSessionPoolPolicy {

    /** Maximum simultaneously live GeckoSessions under normal memory conditions. */
    const val MAX_LIVE_NORMAL_SESSIONS = 6

    /** Tighter cap when Android signals moderate/critical memory pressure. */
    const val MAX_LIVE_PRESSURE_SESSIONS = 2

    /** Thumbnail decode target edge in pixels for TabSwitcherScreen preview cards. */
    const val THUMBNAIL_MAX_EDGE_PX = 420

    /**
     * Returns tab IDs eligible for safe background discard ordered least-recently-used first.
     * Never discards the active tab, pinned tabs, or tabs explicitly protected (e.g. active media).
     * Private tabs are also kept out of automatic discard so ephemeral state is not lost unexpectedly
     * unless [allowPrivateDiscard] is explicitly true (e.g. critical memory pressure).
     */
    fun selectTabsToDiscard(
        tabs: List<BrowserTab>,
        liveTabIds: Set<String>,
        activeTabId: String?,
        protectedTabIds: Set<String> = emptySet(),
        maxLive: Int = MAX_LIVE_NORMAL_SESSIONS,
        allowPrivateDiscard: Boolean = false
    ): List<String> {
        val safeMax = maxLive.coerceAtLeast(1)
        if (liveTabIds.size <= safeMax) return emptyList()

        val overflow = liveTabIds.size - safeMax
        val tabsById = tabs.associateBy { it.id }

        val candidates = liveTabIds
            .asSequence()
            .filter { id ->
                id != activeTabId && id !in protectedTabIds
            }
            .mapNotNull { id ->
                val tab = tabsById[id]
                when {
                    tab == null -> id to Long.MIN_VALUE
                    tab.isPinned -> null
                    tab.isPrivate && !allowPrivateDiscard -> null
                    else -> id to tab.lastActiveAt
                }
            }
            .sortedBy { it.second }
            .take(overflow)
            .map { it.first }
            .toList()

        return candidates
    }

    /**
     * Determines which tab should own lock-screen/notification media commands.
     * Prefers the active tab only if it has a live MediaSession, otherwise keeps
     * the currently playing tab if its MediaSession is still alive; never falls back
     * to a closed or discarded tab.
     */
    fun resolveMediaOwnerTabId(
        activeTabId: String?,
        currentBridgeTabId: String?,
        liveMediaTabIds: Set<String>,
        isBridgePlaying: Boolean
    ): String? {
        if (isBridgePlaying && !currentBridgeTabId.isNullOrBlank() && currentBridgeTabId in liveMediaTabIds) {
            return currentBridgeTabId
        }
        if (!activeTabId.isNullOrBlank() && activeTabId in liveMediaTabIds) {
            return activeTabId
        }
        if (!currentBridgeTabId.isNullOrBlank() && currentBridgeTabId in liveMediaTabIds) {
            return currentBridgeTabId
        }
        return null
    }

    /**
     * Calculates a power-of-two BitmapFactory inSampleSize so large preview images
     * never spike heap allocation when scrolling through 30+ tabs.
     */
    fun computeThumbnailSampleSize(
        rawWidth: Int,
        rawHeight: Int,
        maxEdgePx: Int = THUMBNAIL_MAX_EDGE_PX
    ): Int {
        if (rawWidth <= 0 || rawHeight <= 0 || maxEdgePx <= 0) return 1
        var sample = 1
        var w = rawWidth
        var h = rawHeight
        while ((w / 2) >= maxEdgePx || (h / 2) >= maxEdgePx) {
            w /= 2
            h /= 2
            sample *= 2
        }
        return sample.coerceAtLeast(1)
    }

    /** Returns thumbnail base IDs (filenames without .jpg) that no longer belong to any open tab. */
    fun orphanThumbnailIds(openTabIds: Set<String>, storedThumbIds: Set<String>): List<String> {
        return storedThumbIds.filter { it !in openTabIds }.sorted()
    }

    fun countNormalTabs(tabs: List<BrowserTab>): Int = tabs.count { !it.isPrivate }
    fun countPrivateTabs(tabs: List<BrowserTab>): Int = tabs.count { it.isPrivate }
}
