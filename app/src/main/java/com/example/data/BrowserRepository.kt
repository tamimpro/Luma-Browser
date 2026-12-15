package com.example.data

import androidx.room.withTransaction
import com.example.core.BrowserTab
import com.example.core.GroupColor
import com.example.core.SafeUtils
import com.example.core.TabClusterState
import com.example.core.TabGroup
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

    suspend fun seedDefaultShortcutsIfNeeded() = SafeUtils.safeRun("BrowserRepository") {
        if (settingsStore.isShortcutsSeeded()) return@safeRun
        if (db.shortcutDao().count() == 0) {
            val defaults = listOf(
                ShortcutEntity(title = "YouTube", url = "https://m.youtube.com", sortOrder = 0, isAstronomy = false),
                ShortcutEntity(title = "Google", url = "https://www.google.com", sortOrder = 1, isAstronomy = false),
                ShortcutEntity(title = "Facebook", url = "https://www.facebook.com", sortOrder = 2, isAstronomy = false),
                ShortcutEntity(title = "Messenger", url = "https://www.messenger.com", sortOrder = 3, isAstronomy = false),
                ShortcutEntity(title = "Daraz", url = "https://www.daraz.com", sortOrder = 4, isAstronomy = false),
                ShortcutEntity(title = "Wikipedia", url = "https://en.wikipedia.org", sortOrder = 5, isAstronomy = false),
                ShortcutEntity(title = "Stellarium Web", url = "https://stellarium-web.org", sortOrder = 6, isAstronomy = true),
                ShortcutEntity(title = "NASA", url = "https://www.nasa.gov", sortOrder = 7, isAstronomy = true),
                ShortcutEntity(title = "Space.com", url = "https://www.space.com", sortOrder = 8, isAstronomy = true),
                ShortcutEntity(title = "Time and Date", url = "https://www.timeanddate.com/astronomy/", sortOrder = 9, isAstronomy = true),
                ShortcutEntity(title = "Heavens-Above", url = "https://www.heavens-above.com", sortOrder = 10, isAstronomy = true)
            )
            db.shortcutDao().insertAll(defaults)
        }
        settingsStore.markShortcutsSeeded()
    }

    suspend fun addShortcut(title: String, url: String, isAstronomy: Boolean = false) {
        SafeUtils.safeRun("BrowserRepository") {
            val count = db.shortcutDao().count()
            db.shortcutDao().insert(
                ShortcutEntity(
                    title = title.trim().ifBlank { url },
                    url = url.trim(),
                    sortOrder = count,
                    isAstronomy = isAstronomy
                )
            )
        }
    }

    suspend fun updateShortcut(shortcut: ShortcutEntity) {
        SafeUtils.safeRun("BrowserRepository") {
            db.shortcutDao().update(shortcut)
        }
    }

    suspend fun deleteShortcut(id: Long) {
        SafeUtils.safeRun("BrowserRepository") {
            db.shortcutDao().deleteById(id)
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
        if (isPrivate || url.isBlank() || url.startsWith("about:") || url.startsWith("moz-extension:")) return
        SafeUtils.safeRun("BrowserRepository") {
            db.historyDao().insert(
                HistoryEntity(title = title.ifBlank { url }, url = url)
            )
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
            val bm = db.bookmarkDao().search(q).map { UrlSuggestion(it.title, it.url, true) }
            val hist = db.historyDao().search(q).map { UrlSuggestion(it.title, it.url, false) }
            (bm + hist).distinctBy { it.url }.take(8)
        }
    }

    suspend fun insertDownload(download: DownloadEntity): Long {
        return SafeUtils.safeCall("BrowserRepository", -1L) {
            db.downloadDao().insert(download)
        }
    }

    suspend fun updateDownloadProgress(id: Long, bytes: Long, total: Long, status: DownloadStatus, localUri: String) {
        if (id < 0) return
        SafeUtils.safeRun("BrowserRepository") {
            db.downloadDao().updateProgress(id, bytes, total, status.name, localUri)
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
