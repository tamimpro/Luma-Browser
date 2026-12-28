package com.example.watchmovie.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface WatchMovieDao {
    @Query("SELECT * FROM watch_my_list ORDER BY addedAt DESC")
    fun observeMyList(): Flow<List<MovieMyListEntity>>

    @Query("SELECT EXISTS(SELECT 1 FROM watch_my_list WHERE itemId = :itemId)")
    fun observeIsInMyList(itemId: String): Flow<Boolean>

    @Query("SELECT COUNT(*) FROM watch_my_list WHERE itemId = :itemId")
    suspend fun countInMyList(itemId: String): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMyList(entity: MovieMyListEntity)

    @Query("DELETE FROM watch_my_list WHERE itemId = :itemId")
    suspend fun deleteFromMyList(itemId: String)

    @Query("SELECT * FROM watch_progress WHERE completed = 0 AND positionMs > 1000 ORDER BY updatedAt DESC LIMIT 20")
    fun observeContinueWatching(): Flow<List<MovieProgressEntity>>

    @Query("SELECT * FROM watch_progress WHERE mediaType = 'series' AND episodeNumber > 0 ORDER BY updatedAt DESC LIMIT 20")
    fun observeRecentEpisodes(): Flow<List<MovieProgressEntity>>

    @Query("SELECT * FROM watch_progress WHERE itemId = :itemId ORDER BY seasonNumber ASC, episodeNumber ASC")
    fun observeProgressForItem(itemId: String): Flow<List<MovieProgressEntity>>

    @Query("SELECT * FROM watch_progress WHERE progressKey = :progressKey LIMIT 1")
    suspend fun findProgress(progressKey: String): MovieProgressEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertProgress(entity: MovieProgressEntity)

    @Query("DELETE FROM watch_progress WHERE progressKey = :progressKey")
    suspend fun deleteProgress(progressKey: String)

    @Query("SELECT * FROM watch_history ORDER BY watchedAt DESC LIMIT 100")
    fun observeHistory(): Flow<List<MovieHistoryEntity>>

    @Query("DELETE FROM watch_history WHERE itemId = :itemId AND seasonNumber = :season AND episodeNumber = :episode")
    suspend fun deleteDuplicateHistory(itemId: String, season: Int, episode: Int)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertHistory(entity: MovieHistoryEntity)

    @Query("DELETE FROM watch_history WHERE id = :id")
    suspend fun deleteHistoryItem(id: Long)

    @Query("DELETE FROM watch_history")
    suspend fun clearHistory()

    @Query("SELECT * FROM watch_domain_cache WHERE sourceKey = :sourceKey LIMIT 1")
    suspend fun findCachedDomain(sourceKey: String): MovieDomainCacheEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCachedDomain(entity: MovieDomainCacheEntity)

    @Query("SELECT * FROM watch_offline_videos ORDER BY updatedAt DESC")
    fun observeOfflineVideos(): Flow<List<MovieOfflineVideoEntity>>

    @Query("SELECT * FROM watch_offline_videos WHERE itemId = :itemId ORDER BY seasonNumber ASC, episodeNumber ASC")
    fun observeOfflineVideosForItem(itemId: String): Flow<List<MovieOfflineVideoEntity>>

    @Query("SELECT * FROM watch_offline_videos WHERE itemId = :itemId ORDER BY seasonNumber ASC, episodeNumber ASC")
    suspend fun listOfflineVideosForItem(itemId: String): List<MovieOfflineVideoEntity>

    @Query("SELECT * FROM watch_offline_videos WHERE offlineKey = :offlineKey LIMIT 1")
    suspend fun findOfflineVideo(offlineKey: String): MovieOfflineVideoEntity?

    @Query("SELECT * FROM watch_offline_videos")
    suspend fun listAllOfflineVideos(): List<MovieOfflineVideoEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertOfflineVideo(entity: MovieOfflineVideoEntity)

    @Query("DELETE FROM watch_offline_videos WHERE offlineKey = :offlineKey")
    suspend fun deleteOfflineVideo(offlineKey: String)

    @Query("DELETE FROM watch_offline_videos WHERE itemId = :itemId")
    suspend fun deleteOfflineVideosForItem(itemId: String)

    @Query("DELETE FROM watch_offline_videos")
    suspend fun clearAllOfflineVideos()
}

