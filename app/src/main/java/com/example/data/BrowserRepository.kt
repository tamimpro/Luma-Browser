package com.example.data

import androidx.room.withTransaction
import com.example.core.BrowserTab
import com.example.core.GoogleDomainPolicy
import com.example.core.GroupColor
import com.example.core.SafeUtils
import com.example.core.SiteControlRule
import com.example.core.SiteTrackingPolicy
import com.example.core.TabClusterState
import com.example.core.TabGroup
import com.example.core.UrlUtils
import kotlinx.coroutines.flow.Flow

data class UrlSuggestion(
    val title: String,
    val url: String,
    val isBookmark: Boolean
)

class BrowserRepository(
    private val db: LumaDatabase,
    private val settingsStore: SettingsStore
) {
    val bookmarksFlow: Flow<List<BookmarkEntity>> = db.bookmarkDao().observeAll()
    val historyFlow: Flow<List<HistoryEntity>> = db.historyDao().observeAll()
    val downloadsFlow: Flow<List<DownloadEntity>> = db.downloadDao().observeAll()
    val shortcutsFlow: Flow<List<ShortcutEntity>> = db.shortcutDao().observeAll()
    val sitePermissionsFlow: Flow<List<SitePermissionEntity>> = db.sitePermissionDao().observeAll()
    val siteSettingsFlow: Flow<List<SiteSettingsEntity>> = db.siteSettingsDao().observeAll()

    companion object {
        const val REMOVED_BD_RAILWAY_HOST: String = "eticket.railway.gov.bd"
        const val REPLACED_HEAVENS_ABOVE_HOST: String = "heavens-above.com"
        const val NEWSTODAY_TITLE: String = "NewsToday"
        const val NEWSTODAY_URL: String = "https://tangailtodaynews.blogspot.com/"

        val BD_TRAVEL_SHORTCUTS: List<Pair<String, String>> = listOf(
            "BD Tickets" to "https://bdtickets.com/"
        )

        fun isRemovedBangladeshRailwayShortcut(shortcut: ShortcutEntity): Boolean {
            val host = UrlUtils.extractHost(shortcut.url).lowercase().removePrefix("www.")
            return host == REMOVED_BD_RAILWAY_HOST
        }

        fun findBangladeshRailwayShortcutIds(existing: List<ShortcutEntity>): List<Long> {
            return existing.filter(::isRemovedBangladeshRailwayShortcut).map { it.id }
        }

        fun isReplacedHeavensAboveShortcut(shortcut: ShortcutEntity): Boolean {
            val host = UrlUtils.extractHost(shortcut.url).lowercase().removePrefix("www.")
            return host == REPLACED_HEAVENS_ABOVE_HOST || host.endsWith(".$REPLACED_HEAVENS_ABOVE_HOST")
        }

        fun findHeavensAboveShortcutIds(existing: List<ShortcutEntity>): List<Long> {
            return existing.filter(::isReplacedHeavensAboveShortcut).map { it.id }
        }

        fun computeNewsTodayReplacement(existing: List<ShortcutEntity>): ShortcutEntity? {
            val hasNewsToday = existing.any {
                UrlUtils.extractHost(it.url).equals("tangailtodaynews.blogspot.com", ignoreCase = true)
            }
            if (hasNewsToday) return null
            val targetOrder = existing.firstOrNull(::isReplacedHeavensAboveShortcut)?.sortOrder
                ?: ((existing.maxOfOrNull { it.sortOrder } ?: -1) + 1)
            return ShortcutEntity(
                title = NEWSTODAY_TITLE,
                url = NEWSTODAY_URL,
                sortOrder = targetOrder,
                isAstronomy = false,
                faviconUrl = UrlUtils.buildFaviconUrl(NEWSTODAY_URL)
            )
        }

        fun computeMissingBdTravelShortcuts(
            existing: List<ShortcutEntity>
        ): List<ShortcutEntity> {
            val existingHosts = existing.mapNotNull { row ->
                UrlUtils.extractHost(row.url).takeIf { it.isNotBlank() }
            }.toSet()
            var nextOrder = (existing.maxOfOrNull { it.sortOrder } ?: -1) + 1
            return BD_TRAVEL_SHORTCUTS.mapNotNull { (title, url) ->
                val host = UrlUtils.extractHost(url)
                if (host in existingHosts) return@mapNotNull null
                val entity = ShortcutEntity(
                    title = title,
                    url = url,
                    sortOrder = nextOrder,
                    isAstronomy = false,
                    faviconUrl = UrlUtils.buildFaviconUrl(url)
                )
                nextOrder += 1
                entity
            }
        }
    }

    suspend fun seedDefaultShortcutsIfNeeded() = SafeUtils.safeRun("BrowserRepository") {
        val alreadySeededBase = settingsStore.isShortcutsSeeded()
        val alreadySeededBdTravel = settingsStore.isBdTravelShortcutsSeeded()
        val alreadyRemovedRailway = settingsStore.isBdRailwayShortcutRemoved()
        val alreadyReplacedHeavens = settingsStore.isHeavensAboveReplacedWithNewsToday()
        if (!alreadySeededBase) {
            if (db.shortcutDao().count() == 0) {
                val baseDefaults = listOf(
                    ShortcutEntity(title = "YouTube", url = "https://m.youtube.com", sortOrder = 0, isAstronomy = false, faviconUrl = UrlUtils.buildFaviconUrl("https://m.youtube.com")),
                    ShortcutEntity(title = "Google", url = "https://www.google.com", sortOrder = 1, isAstronomy = false, faviconUrl = UrlUtils.buildFaviconUrl("https://www.google.com")),
                    ShortcutEntity(title = "Facebook", url = "https://www.facebook.com", sortOrder = 2, isAstronomy = false, faviconUrl = UrlUtils.buildFaviconUrl("https://www.facebook.com")),
                    ShortcutEntity(title = "Messenger", url = "https://www.messenger.com", sortOrder = 3, isAstronomy = false, faviconUrl = UrlUtils.buildFaviconUrl("https://www.messenger.com")),
                    ShortcutEntity(title = "Daraz", url = "https://www.daraz.com", sortOrder = 4, isAstronomy = false, faviconUrl = UrlUtils.buildFaviconUrl("https://www.daraz.com")),
                    ShortcutEntity(title = "Wikipedia", url = "https://en.wikipedia.org", sortOrder = 5, isAstronomy = false, faviconUrl = UrlUtils.buildFaviconUrl("https://en.wikipedia.org")),
                    ShortcutEntity(title = "Stellarium Web", url = "https://stellarium-web.org", sortOrder = 6, isAstronomy = true, faviconUrl = UrlUtils.buildFaviconUrl("https://stellarium-web.org")),
                    ShortcutEntity(title = "NASA", url = "https://www.nasa.gov", sortOrder = 7, isAstronomy = true, faviconUrl = UrlUtils.buildFaviconUrl("https://www.nasa.gov")),
                    ShortcutEntity(title = "Space.com", url = "https://www.space.com", sortOrder = 8, isAstronomy = true, faviconUrl = UrlUtils.buildFaviconUrl("https://www.space.com")),
                    ShortcutEntity(title = "Time and Date", url = "https://www.timeanddate.com/astronomy/", sortOrder = 9, isAstronomy = true, faviconUrl = UrlUtils.buildFaviconUrl("https://www.timeanddate.com")),
                    ShortcutEntity(title = NEWSTODAY_TITLE, url = NEWSTODAY_URL, sortOrder = 10, isAstronomy = false, faviconUrl = UrlUtils.buildFaviconUrl(NEWSTODAY_URL))
                )
                val allDefaults = baseDefaults + computeMissingBdTravelShortcuts(baseDefaults)
                db.shortcutDao().insertAll(allDefaults)
            }
            settingsStore.markShortcutsSeeded()
            settingsStore.markBdTravelShortcutsSeeded()
            settingsStore.markBdRailwayShortcutRemoved()
            settingsStore.markHeavensAboveReplacedWithNewsToday()
            return@safeRun
        }

        if (!alreadySeededBdTravel) {
            val existing = db.shortcutDao().getAll()
            // Respect intentionally cleared shortcut layouts on upgrade.
            if (existing.isNotEmpty()) {
                val missing = computeMissingBdTravelShortcuts(existing)
                if (missing.isNotEmpty()) {
                    db.shortcutDao().insertAll(missing)
                }
            }
            settingsStore.markBdTravelShortcutsSeeded()
        }

        if (!alreadyRemovedRailway) {
            val existing = db.shortcutDao().getAll()
            val idsToRemove = findBangladeshRailwayShortcutIds(existing)
            idsToRemove.forEach { id ->
                db.shortcutDao().deleteById(id)
            }
            settingsStore.markBdRailwayShortcutRemoved()
        }

        if (!alreadyReplacedHeavens) {
            val existing = db.shortcutDao().getAll()
            val heavensIds = findHeavensAboveShortcutIds(existing)
            if (heavensIds.isNotEmpty()) {
                val replacement = computeNewsTodayReplacement(existing)
                heavensIds.forEach { id ->
                    db.shortcutDao().deleteById(id)
                }
                if (replacement != null) {
                    db.shortcutDao().insert(replacement)
                }
            }
            settingsStore.markHeavensAboveReplacedWithNewsToday()
        }
    }

    suspend fun addShortcut(title: String, url: String, isAstronomy: Boolean = false) {
        SafeUtils.safeRun("BrowserRepository") {
            val cleanUrl = url.trim()
            val count = db.shortcutDao().count()
            db.shortcutDao().insert(
                ShortcutEntity(
                    title = title.trim().ifBlank { cleanUrl },
                    url = cleanUrl,
                    sortOrder = count,
                    isAstronomy = isAstronomy,
                    faviconUrl = UrlUtils.buildFaviconUrl(cleanUrl)
                )
            )
        }
    }

    suspend fun updateShortcut(shortcut: ShortcutEntity) {
        SafeUtils.safeRun("BrowserRepository") {
            val refreshed = shortcut.copy(
                faviconUrl = UrlUtils.buildFaviconUrl(shortcut.url)
            )
            db.shortcutDao().update(refreshed)
        }
    }

    suspend fun deleteShortcut(id: Long) {
        SafeUtils.safeRun("BrowserRepository") {
            db.shortcutDao().deleteById(id)
        }
    }

    suspend fun getSitePermission(host: String, type: SitePermissionType): Boolean? {
        if (host.isBlank()) return null
        return SafeUtils.safeCall("BrowserRepository", null) {
            db.sitePermissionDao().find(host.lowercase(), type.name)?.granted
        }
    }

    suspend fun setSitePermission(host: String, type: SitePermissionType, granted: Boolean, isPrivate: Boolean) {
        if (isPrivate || host.isBlank()) return
        SafeUtils.safeRun("BrowserRepository") {
            db.sitePermissionDao().upsert(
                SitePermissionEntity(
                    host = host.lowercase(),
                    permissionType = type.name,
                    granted = granted
                )
            )
        }
    }

    suspend fun deleteSitePermission(host: String, typeName: String) {
        SafeUtils.safeRun("BrowserRepository") {
            db.sitePermissionDao().delete(host.lowercase(), typeName)
        }
    }

    suspend fun clearAllSitePermissions() {
        SafeUtils.safeRun("BrowserRepository") {
            db.sitePermissionDao().clearAll()
        }
    }

    suspend fun seedDefaultSiteSettingsIfNeeded() = SafeUtils.safeRun("BrowserRepository") {
        if (settingsStore.isSiteSettingsSeeded()) return@safeRun
        db.siteSettingsDao().insertIfAbsent(
            SiteSettingsEntity(
                host = "google.com",
                cookiesAllowed = true,
                trackingPolicy = SiteTrackingPolicy.STANDARD.id,
                desktopMode = false
            )
        )
        settingsStore.markSiteSettingsSeeded()
    }

    suspend fun upsertSiteControl(
        rawHostOrUrl: String,
        cookiesAllowed: Boolean,
        trackingPolicy: SiteTrackingPolicy,
        desktopMode: Boolean
    ) {
        val canonical = GoogleDomainPolicy.canonicalControlHost(rawHostOrUrl)
        if (canonical.isBlank()) return
        val safePolicy = if (GoogleDomainPolicy.isYoutubeHost(canonical)) {
            SiteTrackingPolicy.STRICT
        } else {
            trackingPolicy
        }
        SafeUtils.safeRun("BrowserRepository") {
            db.siteSettingsDao().upsert(
                SiteSettingsEntity(
                    host = canonical,
                    cookiesAllowed = cookiesAllowed,
                    trackingPolicy = safePolicy.id,
                    desktopMode = desktopMode,
                    updatedAt = System.currentTimeMillis()
                )
            )
        }
    }

    suspend fun deleteSiteControl(host: String) {
        val canonical = GoogleDomainPolicy.canonicalControlHost(host)
        if (canonical.isBlank() || canonical == "google.com") return
        SafeUtils.safeRun("BrowserRepository") {
            db.siteSettingsDao().delete(canonical)
        }
    }

    suspend fun getSiteControlRule(urlOrHost: String): SiteControlRule? {
        val canonical = GoogleDomainPolicy.canonicalControlHost(urlOrHost)
        if (canonical.isBlank()) return null
        return SafeUtils.safeCall("BrowserRepository", null) {
            db.siteSettingsDao().find(canonical)?.let { entity ->
                SiteControlRule(
                    host = entity.host,
                    cookiesAllowed = entity.cookiesAllowed,
                    trackingPolicy = SiteTrackingPolicy.fromId(entity.trackingPolicy),
                    desktopMode = entity.desktopMode
                )
            }
        }
    }

    suspend fun toggleBookmark(title: String, url: String): Boolean {
        return SafeUtils.safeCall("BrowserRepository", false) {
            val existing = db.bookmarkDao().findByUrl(url)
            if (existing != null) {
                db.bookmarkDao().deleteById(existing.id)
                false
            } else {
                db.bookmarkDao().insert(
                    BookmarkEntity(title = title.ifBlank { url }, url = url)
                )
                true
            }
        }
    }

    suspend fun isBookmarked(url: String): Boolean {
        if (url.isBlank()) return false
        return SafeUtils.safeCall("BrowserRepository", false) {
            db.bookmarkDao().findByUrl(url) != null
        }
    }

    suspend fun deleteBookmark(id: Long) = SafeUtils.safeRun("BrowserRepository") {
        db.bookmarkDao().deleteById(id)
    }

    suspend fun recordHistory(title: String, url: String, isPrivate: Boolean) {
        if (isPrivate || url.isBlank() || url.startsWith("about:") || url.startsWith("moz-extension:") || url.startsWith("data:")) return
        SafeUtils.safeRun("BrowserRepository") {
            val cleanTitle = title.trim().ifBlank { UrlUtils.extractHost(url).ifBlank { url } }
            db.historyDao().insert(
                HistoryEntity(title = cleanTitle, url = url)
            )
        }
    }

    suspend fun updateLatestHistoryTitle(url: String, title: String) {
        val cleanTitle = title.trim()
        if (url.isBlank() || cleanTitle.isBlank()) return
        SafeUtils.safeRun("BrowserRepository") {
            db.historyDao().updateLatestTitleForUrl(url = url, title = cleanTitle)
        }
    }

    suspend fun deleteHistoryItem(id: Long) = SafeUtils.safeRun("BrowserRepository") {
        db.historyDao().deleteById(id)
    }

    suspend fun clearHistory() = SafeUtils.safeRun("BrowserRepository") {
        db.historyDao().clearAll()
    }

    suspend fun clearAllUserBrowsingRecords(clearBookmarks: Boolean = false) = SafeUtils.safeRun("BrowserRepository") {
        db.historyDao().clearAll()
        if (clearBookmarks) {
            db.bookmarkDao().clearAll()
        }
    }

    suspend fun searchSuggestions(query: String): List<UrlSuggestion> {
        val q = query.trim()
        if (q.isBlank()) return emptyList()
        return SafeUtils.safeCall("BrowserRepository", emptyList()) {
            val bm = db.bookmarkDao().search(q).map { row ->
                UrlSuggestion(
                    title = row.title.trim().ifBlank { UrlUtils.extractHost(row.url).ifBlank { row.url } },
                    url = row.url,
                    isBookmark = true
                )
            }
            val hist = db.historyDao().search(q).map { row ->
                UrlSuggestion(
                    title = row.title.trim().ifBlank { UrlUtils.extractHost(row.url).ifBlank { row.url } },
                    url = row.url,
                    isBookmark = false
                )
            }
            (bm + hist).distinctBy { it.url }.take(8)
        }
    }

    suspend fun insertDownload(download: DownloadEntity): Long {
        return SafeUtils.safeCall("BrowserRepository", -1L) {
            db.downloadDao().insert(download)
        }
    }

    suspend fun findDownloadById(id: Long): DownloadEntity? {
        return SafeUtils.safeCall("BrowserRepository", null) {
            db.downloadDao().findById(id)
        }
    }

    suspend fun getExistingDownloadFileNames(): Set<String> {
        return SafeUtils.safeCall("BrowserRepository", emptySet()) {
            db.downloadDao().getAllFileNames().toSet()
        }
    }

    suspend fun updateDownloadProgress(
        id: Long,
        bytes: Long,
        total: Long,
        status: DownloadStatus,
        localUri: String,
        errorMessage: String = ""
    ) {
        if (id < 0) return
        SafeUtils.safeRun("BrowserRepository") {
            db.downloadDao().updateProgress(id, bytes, total, status.name, localUri, errorMessage)
        }
    }

    suspend fun updateDownloadMetadata(
        id: Long,
        fileName: String,
        mimeType: String,
        totalBytes: Long,
        etag: String,
        lastModified: String,
        supportsRange: Boolean
    ) {
        if (id < 0) return
        SafeUtils.safeRun("BrowserRepository") {
            db.downloadDao().updateMetadata(id, fileName, mimeType, totalBytes, etag, lastModified, supportsRange)
        }
    }

    suspend fun updateDownloadConnectionModeNote(id: Long, note: String) {
        if (id < 0) return
        SafeUtils.safeRun("BrowserRepository") {
            db.downloadDao().updateConnectionModeNote(id, note)
        }
    }

    suspend fun recoverInterruptedDownloads(): Int {
        return SafeUtils.safeCall("BrowserRepository", 0) {
            db.downloadDao().markInterruptedAsPaused()
        }
    }

    suspend fun deleteDownload(id: Long) = SafeUtils.safeRun("BrowserRepository") {
        db.downloadDao().deleteById(id)
    }

    suspend fun clearDownloads() = SafeUtils.safeRun("BrowserRepository") {
        db.downloadDao().clearAll()
    }

    suspend fun persistNormalTabsAndGroups(cluster: TabClusterState) = SafeUtils.safeRun("BrowserRepository") {
        val normalTabs = cluster.tabs.filterNot { it.isPrivate }
        val normalGroups = cluster.groups.filterNot { it.isPrivate }
        db.withTransaction {
            db.tabSessionDao().clearTabs()
            db.tabSessionDao().clearGroups()
            db.tabSessionDao().insertGroups(
                normalGroups.map {
                    TabGroupEntity(
                        id = it.id,
                        name = it.name,
                        colorId = it.color.id,
                        isCollapsed = it.isCollapsed,
                        createdAt = it.createdAt
                    )
                }
            )
            db.tabSessionDao().insertTabs(
                normalTabs.mapIndexed { idx, tab ->
                    SavedTabEntity(
                        id = tab.id,
                        url = tab.url,
                        title = tab.title,
                        groupId = tab.groupId,
                        isPinned = tab.isPinned,
                        desktopMode = tab.desktopMode,
                        textZoomPercent = tab.textZoomPercent,
                        thumbnailPath = tab.thumbnailPath,
                        sortOrder = idx,
                        createdAt = tab.createdAt
                    )
                }
            )
        }
        val activeNormal = normalTabs.firstOrNull { it.id == cluster.activeTabId }?.id
            ?: normalTabs.firstOrNull()?.id
        settingsStore.saveActiveTabId(activeNormal)
    }

    suspend fun restoreNormalTabsAndGroups(): TabClusterState? {
        return SafeUtils.safeCall("BrowserRepository", null) {
            val savedTabs = db.tabSessionDao().getAllTabs()
            if (savedTabs.isEmpty()) return@safeCall null
            val savedGroups = db.tabSessionDao().getAllGroups()
            val activeId = settingsStore.getSavedActiveTabId()
            val groups = savedGroups.map {
                TabGroup(
                    id = it.id,
                    name = it.name,
                    color = GroupColor.fromId(it.colorId),
                    isPrivate = false,
                    isCollapsed = it.isCollapsed,
                    createdAt = it.createdAt
                )
            }
            val tabs = savedTabs.map {
                BrowserTab(
                    id = it.id,
                    url = it.url,
                    title = it.title,
                    isPrivate = false,
                    groupId = it.groupId,
                    isPinned = it.isPinned,
                    desktopMode = it.desktopMode,
                    textZoomPercent = it.textZoomPercent,
                    thumbnailPath = it.thumbnailPath,
                    createdAt = it.createdAt
                )
            }
            val validActive = tabs.firstOrNull { it.id == activeId }?.id ?: tabs.first().id
            TabClusterState(
                tabs = tabs,
                groups = groups,
                activeTabId = validActive,
                nextColorCursor = groups.size
            )
        }
    }

    suspend fun clearPersistedTabsOnCrashReset() = SafeUtils.safeRun("BrowserRepository") {
        db.tabSessionDao().clearTabs()
        db.tabSessionDao().clearGroups()
        settingsStore.saveActiveTabId(null)
    }
}
