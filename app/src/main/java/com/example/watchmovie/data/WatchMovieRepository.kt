package com.example.watchmovie.data

import com.example.watchmovie.model.WatchCategory
import com.example.watchmovie.model.WatchLanguageUtils
import com.example.watchmovie.model.WatchMediaItem
import com.example.watchmovie.model.WatchMediaType
import com.example.watchmovie.model.WatchPlaybackRequest
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.net.URI

class WatchMovieRepository(
    private val dao: WatchMovieDao,
    val preferences: WatchMoviePreferences,
    val offlineManager: WatchMovieOfflineManager? = null
) {
    val myListFlow: Flow<List<MovieMyListEntity>> = dao.observeMyList()
    val continueWatchingFlow: Flow<List<MovieProgressEntity>> = dao.observeContinueWatching()
    val recentEpisodesFlow: Flow<List<MovieProgressEntity>> = dao.observeRecentEpisodes()
    val historyFlow: Flow<List<MovieHistoryEntity>> = dao.observeHistory()
    val offlineVideosFlow: Flow<List<MovieOfflineVideoEntity>> = dao.observeOfflineVideos()
    val offlineLiveProgressFlow: StateFlow<Map<String, WatchOfflineLiveProgress>> =
        offlineManager?.liveProgress ?: MutableStateFlow(emptyMap())

    fun observeIsInMyList(itemId: String): Flow<Boolean> = dao.observeIsInMyList(itemId)
    fun observeProgressForItem(itemId: String): Flow<List<MovieProgressEntity>> = dao.observeProgressForItem(itemId)
    fun observeOfflineVideosForItem(itemId: String): Flow<List<MovieOfflineVideoEntity>> = dao.observeOfflineVideosForItem(itemId)
    suspend fun listOfflineVideosForItem(itemId: String): List<MovieOfflineVideoEntity> = dao.listOfflineVideosForItem(itemId)
    suspend fun findOfflineVideo(offlineKey: String): MovieOfflineVideoEntity? = dao.findOfflineVideo(offlineKey)
    fun isPlayableOfflineFile(entity: MovieOfflineVideoEntity): Boolean =
        offlineManager?.isPlayableLocalFile(entity) == true
    fun computeOfflineStorageSummary(videos: List<MovieOfflineVideoEntity>): WatchOfflineStorageSummary =
        offlineManager?.computeStorageSummary(videos) ?: WatchOfflineStorageSummary()

    suspend fun toggleMyList(item: WatchMediaItem): Boolean {
        val exists = dao.countInMyList(item.id) > 0
        if (exists) {
            dao.deleteFromMyList(item.id)
            return false
        }
        dao.upsertMyList(
            MovieMyListEntity(
                itemId = item.id,
                title = item.title,
                posterUrl = item.posterUrl,
                backdropUrl = item.backdropUrl.ifBlank { item.posterUrl },
                detailUrl = item.detailUrl,
                sourceHost = item.sourceHost,
                mediaType = item.mediaType.id,
                language = item.language,
                year = item.year,
                quality = item.quality,
                rating = item.rating,
                ottPlatform = item.ottPlatform,
                categoriesCsv = item.categories.joinToString(",") { it.id },
                addedAt = System.currentTimeMillis()
            )
        )
        return true
    }

    suspend fun findProgress(progressKey: String): MovieProgressEntity? = dao.findProgress(progressKey)

    suspend fun saveProgress(
        request: WatchPlaybackRequest,
        positionMs: Long,
        durationMs: Long,
        audioLang: String,
        subtitleLang: String,
        recordHistory: Boolean = false
    ) {
        val safePos = positionMs.coerceAtLeast(0L)
        val safeDur = durationMs.coerceAtLeast(0L)
        val completed = WatchLanguageUtils.isCompleted(safePos, safeDur)
        val now = System.currentTimeMillis()
        dao.upsertProgress(
            MovieProgressEntity(
                progressKey = request.progressKey,
                itemId = request.item.id,
                title = request.item.title,
                episodeTitle = request.episode?.title.orEmpty(),
                seasonNumber = request.episode?.seasonNumber ?: 0,
                episodeNumber = request.episode?.episodeNumber ?: 0,
                posterUrl = request.item.posterUrl,
                episodeThumbUrl = request.episode?.thumbnailUrl.orEmpty(),
                detailUrl = request.item.detailUrl,
                episodeUrl = request.episode?.episodeUrl.orEmpty(),
                mediaType = request.item.mediaType.id,
                positionMs = safePos,
                durationMs = safeDur,
                completed = completed,
                lastStreamUrl = request.stream.url,
                preferredAudioLang = audioLang,
                preferredSubtitleLang = subtitleLang,
                updatedAt = now
            )
        )
        if (recordHistory) {
            dao.deleteDuplicateHistory(
                itemId = request.item.id,
                season = request.episode?.seasonNumber ?: 0,
                episode = request.episode?.episodeNumber ?: 0
            )
            dao.insertHistory(
                MovieHistoryEntity(
                    itemId = request.item.id,
                    title = request.item.title,
                    episodeTitle = request.episode?.title.orEmpty(),
                    seasonNumber = request.episode?.seasonNumber ?: 0,
                    episodeNumber = request.episode?.episodeNumber ?: 0,
                    posterUrl = request.item.posterUrl,
                    detailUrl = request.item.detailUrl,
                    mediaType = request.item.mediaType.id,
                    positionMs = safePos,
                    durationMs = safeDur,
                    watchedAt = now
                )
            )
        }
    }

    suspend fun removeContinueWatching(progressKey: String) {
        dao.deleteProgress(progressKey)
    }

    suspend fun deleteHistoryItem(id: Long) {
        dao.deleteHistoryItem(id)
    }

    suspend fun clearHistory() {
        dao.clearHistory()
    }

    suspend fun getCachedDomain(sourceKey: String): MovieDomainCacheEntity? = dao.findCachedDomain(sourceKey)

    suspend fun saveCachedDomain(sourceKey: String, baseUrl: String, verifiedAtMs: Long) {
        dao.upsertCachedDomain(
            MovieDomainCacheEntity(
                sourceKey = sourceKey,
                resolvedBaseUrl = baseUrl,
                verifiedAtMs = verifiedAtMs
            )
        )
    }
}

fun MovieMyListEntity.toMediaItem(): WatchMediaItem = WatchMediaItem(
    id = itemId,
    title = title,
    detailUrl = detailUrl,
    sourceHost = sourceHost.ifBlank { runCatching { URI(detailUrl).host.orEmpty() }.getOrDefault("") },
    posterUrl = posterUrl,
    backdropUrl = backdropUrl.ifBlank { posterUrl },
    mediaType = WatchMediaType.fromId(mediaType),
    year = year,
    quality = quality,
    language = language,
    rating = rating,
    ottPlatform = ottPlatform,
    categories = categoriesCsv.split(',').mapNotNull { WatchCategory.fromId(it) }.toSet()
)

fun MovieProgressEntity.toMediaItem(): WatchMediaItem = WatchMediaItem(
    id = itemId,
    title = title,
    detailUrl = detailUrl,
    sourceHost = runCatching { URI(detailUrl).host.orEmpty() }.getOrDefault(""),
    posterUrl = posterUrl,
    backdropUrl = episodeThumbUrl.ifBlank { posterUrl },
    mediaType = WatchMediaType.fromId(mediaType)
)

fun MovieHistoryEntity.toMediaItem(): WatchMediaItem = WatchMediaItem(
    id = itemId,
    title = title,
    detailUrl = detailUrl,
    sourceHost = runCatching { URI(detailUrl).host.orEmpty() }.getOrDefault(""),
    posterUrl = posterUrl,
    backdropUrl = posterUrl,
    mediaType = WatchMediaType.fromId(mediaType)
)
