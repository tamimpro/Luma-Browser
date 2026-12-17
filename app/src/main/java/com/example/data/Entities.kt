package com.example.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "bookmarks")
data class BookmarkEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val url: String,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "history")
data class HistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val url: String,
    val visitedAt: Long = System.currentTimeMillis()
)

enum class DownloadStatus {
    DOWNLOADING,
    PAUSED,
    COMPLETED,
    FAILED,
    CANCELLED
}

@Entity(tableName = "downloads")
data class DownloadEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val fileName: String,
    val url: String,
    val mimeType: String,
    val bytesDownloaded: Long = 0L,
    val totalBytes: Long = -1L,
    val status: String = DownloadStatus.DOWNLOADING.name,
    val localUri: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val etag: String = "",
    val lastModified: String = "",
    val referer: String = "",
    val errorMessage: String = "",
    val supportsRange: Boolean = false,
    val connectionModeNote: String = ""
)

@Entity(tableName = "shortcuts")
data class ShortcutEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val url: String,
    val sortOrder: Int = 0,
    val isAstronomy: Boolean = false,
    val faviconUrl: String = ""
)

enum class SitePermissionType(val label: String) {
    LOCATION("Location"),
    CAMERA("Camera"),
    MICROPHONE("Microphone"),
    NOTIFICATIONS("Notifications")
}

@Entity(
    tableName = "site_permissions",
    primaryKeys = ["host", "permissionType"]
)
data class SitePermissionEntity(
    val host: String,
    val permissionType: String,
    val granted: Boolean,
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "tab_groups")
data class TabGroupEntity(
    @PrimaryKey val id: String,
    val name: String,
    val colorId: String,
    val isCollapsed: Boolean,
    val createdAt: Long
)

@Entity(tableName = "saved_tabs")
data class SavedTabEntity(
    @PrimaryKey val id: String,
    val url: String,
    val title: String,
    val groupId: String?,
    val isPinned: Boolean,
    val desktopMode: Boolean,
    val textZoomPercent: Int,
    val thumbnailPath: String?,
    val sortOrder: Int,
    val createdAt: Long
)

@Entity(tableName = "site_settings")
data class SiteSettingsEntity(
    @PrimaryKey val host: String,
    val cookiesAllowed: Boolean = true,
    val trackingPolicy: String = "default",
    val desktopMode: Boolean = false,
    val updatedAt: Long = System.currentTimeMillis()
)

