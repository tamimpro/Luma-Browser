package com.example.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface BookmarkDao {
    @Query("SELECT * FROM bookmarks ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<BookmarkEntity>>

    @Query("SELECT * FROM bookmarks WHERE url = :url LIMIT 1")
    suspend fun findByUrl(url: String): BookmarkEntity?

    @Query("SELECT * FROM bookmarks WHERE title LIKE '%' || :query || '%' OR url LIKE '%' || :query || '%' ORDER BY createdAt DESC LIMIT 6")
    suspend fun search(query: String): List<BookmarkEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(bookmark: BookmarkEntity): Long

    @Query("DELETE FROM bookmarks WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM bookmarks WHERE url = :url")
    suspend fun deleteByUrl(url: String)

    @Query("DELETE FROM bookmarks")
    suspend fun clearAll()
}

@Dao
interface HistoryDao {
    @Query("SELECT * FROM history ORDER BY visitedAt DESC LIMIT 300")
    fun observeAll(): Flow<List<HistoryEntity>>

    @Query(
        """
        SELECT * FROM history
        WHERE id IN (SELECT MAX(id) FROM history GROUP BY url)
          AND (title LIKE '%' || :query || '%' OR url LIKE '%' || :query || '%')
        ORDER BY visitedAt DESC
        LIMIT 8
        """
    )
    suspend fun search(query: String): List<HistoryEntity>

    @Query(
        """
        UPDATE history
        SET title = :title
        WHERE id = (SELECT id FROM history WHERE url = :url ORDER BY visitedAt DESC, id DESC LIMIT 1)
        """
    )
    suspend fun updateLatestTitleForUrl(url: String, title: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entry: HistoryEntity): Long

    @Query("DELETE FROM history WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM history")
    suspend fun clearAll()
}

@Dao
interface DownloadDao {
    @Query("SELECT * FROM downloads ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<DownloadEntity>>

    @Query("SELECT * FROM downloads WHERE id = :id LIMIT 1")
    suspend fun findById(id: Long): DownloadEntity?

    @Query("SELECT fileName FROM downloads")
    suspend fun getAllFileNames(): List<String>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(download: DownloadEntity): Long

    @Query("UPDATE downloads SET bytesDownloaded = :bytes, totalBytes = :total, status = :status, localUri = :localUri, errorMessage = :errorMessage WHERE id = :id")
    suspend fun updateProgress(
        id: Long,
        bytes: Long,
        total: Long,
        status: String,
        localUri: String,
        errorMessage: String = ""
    )

    @Query(
        """
        UPDATE downloads
        SET fileName = :fileName,
            mimeType = :mimeType,
            totalBytes = :totalBytes,
            etag = :etag,
            lastModified = :lastModified,
            supportsRange = :supportsRange
        WHERE id = :id
        """
    )
    suspend fun updateMetadata(
        id: Long,
        fileName: String,
        mimeType: String,
        totalBytes: Long,
        etag: String,
        lastModified: String,
        supportsRange: Boolean
    )

    @Query("UPDATE downloads SET connectionModeNote = :note WHERE id = :id")
    suspend fun updateConnectionModeNote(id: Long, note: String)

    @Query("UPDATE downloads SET status = :pausedStatus, errorMessage = :reason WHERE status = :downloadingStatus")
    suspend fun markInterruptedAsPaused(
        downloadingStatus: String = DownloadStatus.DOWNLOADING.name,
        pausedStatus: String = DownloadStatus.PAUSED.name,
        reason: String = "Paused after app restart. Tap Resume to continue."
    ): Int

    @Query("DELETE FROM downloads WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM downloads")
    suspend fun clearAll()
}

@Dao
interface ShortcutDao {
    @Query("SELECT * FROM shortcuts ORDER BY sortOrder ASC, id ASC")
    fun observeAll(): Flow<List<ShortcutEntity>>

    @Query("SELECT * FROM shortcuts ORDER BY sortOrder ASC, id ASC")
    suspend fun getAll(): List<ShortcutEntity>

    @Query("SELECT COUNT(*) FROM shortcuts")
    suspend fun count(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(shortcuts: List<ShortcutEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(shortcut: ShortcutEntity): Long

    @Update
    suspend fun update(shortcut: ShortcutEntity)

    @Query("DELETE FROM shortcuts WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Dao
interface TabSessionDao {
    @Query("SELECT * FROM tab_groups ORDER BY createdAt ASC")
    suspend fun getAllGroups(): List<TabGroupEntity>

    @Query("SELECT * FROM saved_tabs ORDER BY sortOrder ASC")
    suspend fun getAllTabs(): List<SavedTabEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertGroups(groups: List<TabGroupEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTabs(tabs: List<SavedTabEntity>)

    @Query("DELETE FROM tab_groups")
    suspend fun clearGroups()

    @Query("DELETE FROM saved_tabs")
    suspend fun clearTabs()
}

@Dao
interface SitePermissionDao {
    @Query("SELECT * FROM site_permissions ORDER BY host ASC, permissionType ASC")
    fun observeAll(): Flow<List<SitePermissionEntity>>

    @Query("SELECT * FROM site_permissions WHERE host = :host AND permissionType = :type LIMIT 1")
    suspend fun find(host: String, type: String): SitePermissionEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(permission: SitePermissionEntity)

    @Query("DELETE FROM site_permissions WHERE host = :host AND permissionType = :type")
    suspend fun delete(host: String, type: String)

    @Query("DELETE FROM site_permissions")
    suspend fun clearAll()
}

@Dao
interface SiteSettingsDao {
    @Query("SELECT * FROM site_settings ORDER BY CASE WHEN host = 'google.com' THEN 0 ELSE 1 END, host ASC")
    fun observeAll(): Flow<List<SiteSettingsEntity>>

    @Query("SELECT * FROM site_settings WHERE host = :host LIMIT 1")
    suspend fun find(host: String): SiteSettingsEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(setting: SiteSettingsEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIfAbsent(setting: SiteSettingsEntity)

    @Query("DELETE FROM site_settings WHERE host = :host")
    suspend fun delete(host: String)
}

