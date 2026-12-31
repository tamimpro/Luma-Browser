package com.example.watchmovie.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "watch_my_list")
data class MovieMyListEntity(
    @PrimaryKey val itemId: String,
    val title: String,
    val posterUrl: String = "",
    val backdropUrl: String = "",
    val detailUrl: String,
    val sourceHost: String = "",
    val mediaType: String = "movie",
    val language: String = "",
    val year: String = "",
    val quality: String = "",
    val rating: String = "",
    val ottPlatform: String = "",
    val categoriesCsv: String = "",
    val addedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "watch_progress")
data class MovieProgressEntity(
    @PrimaryKey val progressKey: String,
    val itemId: String,
    val title: String,
    val episodeTitle: String = "",
    val seasonNumber: Int = 0,
    val episodeNumber: Int = 0,
    val posterUrl: String = "",
    val episodeThumbUrl: String = "",
    val detailUrl: String = "",
    val episodeUrl: String = "",
    val mediaType: String = "movie",
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val completed: Boolean = false,
    val lastStreamUrl: String = "",
    val preferredAudioLang: String = "",
    val preferredSubtitleLang: String = "",
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "watch_history")
data class MovieHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val itemId: String,
    val title: String,
    val episodeTitle: String = "",
    val seasonNumber: Int = 0,
    val episodeNumber: Int = 0,
    val posterUrl: String = "",
    val detailUrl: String = "",
    val mediaType: String = "movie",
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val watchedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "watch_domain_cache")
data class MovieDomainCacheEntity(
    @PrimaryKey val sourceKey: String,
    val resolvedBaseUrl: String,
    val verifiedAtMs: Long
)

object WatchOfflineStatus {
    const val QUEUED = "QUEUED"
    const val DOWNLOADING = "DOWNLOADING"
    const val WAITING_FOR_NETWORK = "WAITING_FOR_NETWORK"
    const val PAUSED = "PAUSED"
    const val COMPLETED = "COMPLETED"
    const val FAILED = "FAILED"
}

@Entity(tableName = "watch_offline_videos")
data class MovieOfflineVideoEntity(
    @PrimaryKey val offlineKey: String,
    val itemId: String,
    val title: String,
    val episodeTitle: String = "",
    val seasonNumber: Int = 0,
    val episodeNumber: Int = 0,
    val mediaType: String = "movie",
    val posterUrl: String = "",
    val thumbnailUrl: String = "",
    val localThumbPath: String = "",
    val detailUrl: String = "",
    val sourceHost: String = "",
    val language: String = "",
    val year: String = "",
    val quality: String = "",
    val rating: String = "",
    val ottPlatform: String = "",
    val remoteUrl: String = "",
    val formatHint: String = "",
    val headersJson: String = "",
    val localFilePath: String = "",
    val fileSizeBytes: Long = 0L,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = -1L,
    val totalSegments: Int = 0,
    val downloadedSegments: Int = 0,
    val status: String = WatchOfflineStatus.QUEUED,
    val errorMessage: String = "",
    val durationMs: Long = 0L,
    val addedAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

