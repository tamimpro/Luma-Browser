package com.example.watchmovie.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.watchmovie.data.MovieHistoryEntity
import com.example.watchmovie.data.MovieMyListEntity
import com.example.watchmovie.data.MovieOfflineVideoEntity
import com.example.watchmovie.data.MovieProgressEntity
import com.example.watchmovie.data.WatchMoviePrefsState
import com.example.watchmovie.data.WatchMovieRepository
import com.example.watchmovie.data.WatchOfflineLiveProgress
import com.example.watchmovie.data.WatchOfflinePolicy
import com.example.watchmovie.data.WatchOfflineStatus
import com.example.watchmovie.data.WatchOfflineStorageSummary
import com.example.watchmovie.model.DomainResolutionStatus
import com.example.watchmovie.model.StreamKind
import com.example.watchmovie.model.WatchCatalogSnapshot
import com.example.watchmovie.model.WatchCategory
import com.example.watchmovie.model.WatchEpisode
import com.example.watchmovie.model.WatchMediaDetail
import com.example.watchmovie.model.WatchMediaItem
import com.example.watchmovie.model.WatchMediaType
import com.example.watchmovie.model.WatchPlaybackRequest
import com.example.watchmovie.model.WatchSeason
import com.example.watchmovie.model.WatchStreamSource
import com.example.watchmovie.source.MovieLinkBdSource
import com.example.watchmovie.source.MovieSource
import com.example.watchmovie.source.ResolvedMediaStream
import com.example.watchmovie.source.SafeUrlValidator
import com.example.watchmovie.data.toMediaItem
import com.example.watchmovie.source.WatchSearchMatcher
import com.example.watchmovie.source.WatchSourceException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File

enum class WatchMovieTab { HOME, SEARCH, MY_LIST, HISTORY }

sealed interface WatchMovieRoute {
    data class Main(val tab: WatchMovieTab = WatchMovieTab.HOME) : WatchMovieRoute
    data class Detail(val item: WatchMediaItem) : WatchMovieRoute
    data class Player(val request: WatchPlaybackRequest) : WatchMovieRoute
}

data class WatchSearchState(
    val query: String = "",
    val selectedLanguage: String = "All",
    val selectedGenre: String = "All",
    val isSearching: Boolean = false,
    val remoteResults: List<WatchMediaItem> = emptyList(),
    val suggestions: List<String> = emptyList(),
    val errorMessage: String? = null
)

data class WatchDownloadBanner(
    val id: Long,
    val title: String,
    val subtitle: String,
    val isError: Boolean = false
)

sealed interface InitialPlaybackTarget {
    data class Movie(val stream: WatchStreamSource) : InitialPlaybackTarget
    data class SeriesEpisode(
        val season: WatchSeason,
        val episode: WatchEpisode,
        val stream: WatchStreamSource,
        val allSeasons: List<WatchSeason>
    ) : InitialPlaybackTarget
    data class FallbackToDetail(val reason: String) : InitialPlaybackTarget
}

fun findFirstDirectStream(streams: List<WatchStreamSource>): WatchStreamSource? =
    streams.firstOrNull {
        it.kind == StreamKind.DIRECT_PLAYABLE && SafeUrlValidator.isSafeHttpsUrl(it.url)
    }

fun normalizeSeasons(seasons: List<WatchSeason>): List<WatchSeason> =
    seasons
        .filter { it.episodes.isNotEmpty() }
        .sortedBy { it.seasonNumber }
        .map { season ->
            season.copy(episodes = season.episodes.sortedBy { it.episodeNumber })
        }

fun countTotalEpisodes(seasons: List<WatchSeason>): Int =
    normalizeSeasons(seasons).sumOf { it.episodes.size }

fun shouldShowEpisodeListBeforePlayback(
    detail: WatchMediaDetail,
    resumeSeasonNumber: Int? = null,
    resumeEpisodeNumber: Int? = null
): Boolean {
    if (resumeSeasonNumber != null && resumeEpisodeNumber != null) return false
    return countTotalEpisodes(detail.seasons) > 1
}

fun selectInitialPlaybackTarget(detail: WatchMediaDetail): InitialPlaybackTarget {
    val orderedSeasons = normalizeSeasons(detail.seasons)
    if (orderedSeasons.isNotEmpty()) {
        val firstSeason = orderedSeasons.first()
        val firstEpisode = firstSeason.episodes.first()
        val epStream = findFirstDirectStream(firstEpisode.streams)
        return if (epStream != null) {
            InitialPlaybackTarget.SeriesEpisode(
                season = firstSeason,
                episode = firstEpisode,
                stream = epStream,
                allSeasons = orderedSeasons
            )
        } else {
            InitialPlaybackTarget.FallbackToDetail(
                "${firstEpisode.codeLabel} stream is temporarily unavailable. Please retry or pick another episode."
            )
        }
    }
    val movieStream = findFirstDirectStream(detail.directPlayableStreams)
    return if (movieStream != null) {
        InitialPlaybackTarget.Movie(movieStream)
    } else {
        InitialPlaybackTarget.FallbackToDetail(
            "Unable to start playback right now. Please try again shortly."
        )
    }
}

fun resolveAdjacentEpisode(
    allSeasons: List<WatchSeason>,
    currentEpisode: WatchEpisode?,
    offset: Int
): Pair<WatchSeason, WatchEpisode>? {
    if (currentEpisode == null || offset == 0) return null
    val flattened = normalizeSeasons(allSeasons).flatMap { s -> s.episodes.map { s to it } }
    val idx = flattened.indexOfFirst { (_, e) ->
        e.seasonNumber == currentEpisode.seasonNumber && e.episodeNumber == currentEpisode.episodeNumber
    }
    if (idx < 0) return null
    return flattened.getOrNull(idx + offset)
}

internal fun buildOfflineLocalStream(entity: MovieOfflineVideoEntity): WatchStreamSource =
    WatchStreamSource(
        id = "offline_${entity.offlineKey}",
        label = "Offline",
        url = File(entity.localFilePath).toURI().toString(),
        kind = StreamKind.LOCAL_FILE,
        qualityLabel = entity.quality,
        formatHint = entity.formatHint
    )

internal fun buildOfflineSeasonsForSeries(
    entities: List<MovieOfflineVideoEntity>,
    isPlayable: (MovieOfflineVideoEntity) -> Boolean
): List<WatchSeason> {
    val episodesBySeason = entities
        .filter { it.episodeNumber > 0 && isPlayable(it) }
        .distinctBy { it.offlineKey }
        .sortedWith(compareBy({ it.seasonNumber }, { it.episodeNumber }))
        .groupBy { it.seasonNumber }
    return episodesBySeason.entries
        .sortedBy { it.key }
        .map { (seasonNumber, items) ->
            WatchSeason(
                seasonNumber = seasonNumber,
                title = "Season $seasonNumber",
                episodes = items.map { offline ->
                    WatchEpisode(
                        id = offline.offlineKey,
                        seasonNumber = offline.seasonNumber,
                        episodeNumber = offline.episodeNumber,
                        title = offline.episodeTitle.ifBlank { "Episode ${offline.episodeNumber}" },
                        thumbnailUrl = offline.thumbnailUrl,
                        episodeUrl = offline.detailUrl,
                        durationMs = offline.durationMs,
                        streams = listOf(buildOfflineLocalStream(offline))
                    )
                }
            )
        }
}

class WatchMovieViewModel(
    private val repository: WatchMovieRepository,
    private val source: MovieSource = MovieLinkBdSource(repository)
) : ViewModel() {

    private val backStack = mutableListOf<WatchMovieRoute>()

    private val _route = MutableStateFlow<WatchMovieRoute>(WatchMovieRoute.Main(WatchMovieTab.HOME))
    val route: StateFlow<WatchMovieRoute> = _route.asStateFlow()

    private val _resolutionStatus = MutableStateFlow<DomainResolutionStatus>(DomainResolutionStatus.Idle)
    val resolutionStatus: StateFlow<DomainResolutionStatus> = _resolutionStatus.asStateFlow()

    private val _catalog = MutableStateFlow<WatchCatalogSnapshot?>(null)
    val catalog: StateFlow<WatchCatalogSnapshot?> = _catalog.asStateFlow()

    private val _isLoadingCatalog = MutableStateFlow(false)
    val isLoadingCatalog: StateFlow<Boolean> = _isLoadingCatalog.asStateFlow()

    private val _catalogError = MutableStateFlow<String?>(null)
    val catalogError: StateFlow<String?> = _catalogError.asStateFlow()

    private val _selectedCategoryFilter = MutableStateFlow<WatchCategory?>(null)
    val selectedCategoryFilter: StateFlow<WatchCategory?> = _selectedCategoryFilter.asStateFlow()

    private val _detailState = MutableStateFlow<WatchMediaDetail?>(null)
    val detailState: StateFlow<WatchMediaDetail?> = _detailState.asStateFlow()

    private val _isLoadingDetail = MutableStateFlow(false)
    val isLoadingDetail: StateFlow<Boolean> = _isLoadingDetail.asStateFlow()

    private val _detailError = MutableStateFlow<String?>(null)
    val detailError: StateFlow<String?> = _detailError.asStateFlow()

    private val _searchState = MutableStateFlow(WatchSearchState())
    val searchState: StateFlow<WatchSearchState> = _searchState.asStateFlow()

    private val _isVideoActivelyPlaying = MutableStateFlow(false)
    val isVideoActivelyPlaying: StateFlow<Boolean> = _isVideoActivelyPlaying.asStateFlow()

    private val _isResolvingPlayback = MutableStateFlow(false)
    val isResolvingPlayback: StateFlow<Boolean> = _isResolvingPlayback.asStateFlow()

    private val _isSwitchingEpisode = MutableStateFlow(false)
    val isSwitchingEpisode: StateFlow<Boolean> = _isSwitchingEpisode.asStateFlow()

    private val _resolvingPlaybackTitle = MutableStateFlow<String?>(null)
    val resolvingPlaybackTitle: StateFlow<String?> = _resolvingPlaybackTitle.asStateFlow()

    private val _showDirectUrlDialog = MutableStateFlow(false)
    val showDirectUrlDialog: StateFlow<Boolean> = _showDirectUrlDialog.asStateFlow()

    private val _statusToast = MutableStateFlow<String?>(null)
    val statusToast: StateFlow<String?> = _statusToast.asStateFlow()

    private val _downloadBanner = MutableStateFlow<WatchDownloadBanner?>(null)
    val downloadBanner: StateFlow<WatchDownloadBanner?> = _downloadBanner.asStateFlow()

    val prefs: StateFlow<WatchMoviePrefsState> = repository.preferences.state

    val myList: StateFlow<List<MovieMyListEntity>> = repository.myListFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val continueWatching: StateFlow<List<MovieProgressEntity>> = repository.continueWatchingFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val recentEpisodes: StateFlow<List<MovieProgressEntity>> = repository.recentEpisodesFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val history: StateFlow<List<MovieHistoryEntity>> = repository.historyFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _myListSubTab = MutableStateFlow(WatchMyListSubTab.SAVED)
    val myListSubTab: StateFlow<WatchMyListSubTab> = _myListSubTab.asStateFlow()

    val offlineVideos: StateFlow<List<MovieOfflineVideoEntity>> = repository.offlineVideosFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val offlineLiveProgress: StateFlow<Map<String, WatchOfflineLiveProgress>> =
        repository.offlineLiveProgressFlow

    val combinedProgressMap: StateFlow<Map<String, MovieProgressEntity>> = combine(
        repository.continueWatchingFlow,
        repository.recentEpisodesFlow
    ) { cw, re ->
        buildMap {
            re.forEach { put(it.progressKey, it) }
            cw.forEach { put(it.progressKey, it) }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())

    private var searchJob: Job? = null
    private var searchRequestToken: Long = 0L
    private var detailJob: Job? = null
    private var episodeSwitchJob: Job? = null
    private var preResolveJob: Job? = null
    private var resolveRequestToken: Long = 0L
    private val resolvedStreamCache = LinkedHashMap<String, ResolvedMediaStream>()
    private var currentDetailProgressFlow: MutableStateFlow<Map<String, MovieProgressEntity>> = MutableStateFlow(emptyMap())
    val detailEpisodeProgress: StateFlow<Map<String, MovieProgressEntity>> = currentDetailProgressFlow.asStateFlow()
    private var progressObserverJob: Job? = null
    private var downloadBannerJob: Job? = null
    private var downloadBannerSeq: Long = 0L

    fun onEnterWatchMovie() {
        refreshCatalog(forceRefresh = true)
    }

    fun refreshCatalog(forceRefresh: Boolean = true) {
        viewModelScope.launch {
            _isLoadingCatalog.value = true
            _catalogError.value = null
            _resolutionStatus.value = DomainResolutionStatus.Resolving
            val result = source.loadHomeCatalog(forceRefresh = forceRefresh)
            result.fold(
                onSuccess = { snapshot ->
                    _catalog.value = snapshot
                    _resolutionStatus.value = DomainResolutionStatus.Resolved(
                        baseUrl = snapshot.sourceBaseUrl,
                        host = snapshot.sourceHost,
                        verifiedAtMs = snapshot.fetchedAtMs,
                        redirectedFromEntry = !snapshot.sourceBaseUrl.equals(source.entryUrl, ignoreCase = true)
                    )
                    _catalogError.value = null
                },
                onFailure = { err ->
                    val status = (err as? WatchSourceException)?.resolutionStatus
                        ?: DomainResolutionStatus.Unavailable(
                            entryUrl = source.entryUrl,
                            reason = err.message ?: "Unable to load movies right now."
                        )
                    _resolutionStatus.value = status
                    _catalogError.value = err.message ?: "Unable to load movie library right now."
                }
            )
            _isLoadingCatalog.value = false
        }
    }

    fun selectTab(tab: WatchMovieTab) {
        backStack.clear()
        _route.value = WatchMovieRoute.Main(tab)
    }

    fun selectCategoryFilter(category: WatchCategory?) {
        _selectedCategoryFilter.value = category
    }

    fun openDetail(item: WatchMediaItem) {
        backStack.add(_route.value)
        _route.value = WatchMovieRoute.Detail(item)
        _detailState.value = null
        loadDetail(item)
    }

    fun retryDetail(item: WatchMediaItem) {
        loadDetail(item)
    }

    private fun loadDetail(item: WatchMediaItem) {
        _detailError.value = null
        _isLoadingDetail.value = true

        progressObserverJob?.cancel()
        progressObserverJob = viewModelScope.launch {
            repository.observeProgressForItem(item.id).collect { list ->
                currentDetailProgressFlow.value = list.associateBy { it.progressKey }
            }
        }

        detailJob?.cancel()
        _isResolvingPlayback.value = false
        _resolvingPlaybackTitle.value = null
        detailJob = viewModelScope.launch {
            try {
                val res = source.fetchDetail(item)
                res.fold(
                    onSuccess = { detail ->
                        if (detail.item.id != item.id) {
                            _detailError.value = "Could not match details for ${item.title}. Please retry."
                        } else {
                            _detailState.value = detail
                            _detailError.value = null
                        }
                    },
                    onFailure = { err ->
                        _detailError.value = err.message ?: "Could not load details for this title."
                    }
                )
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                _detailError.value = "Could not load details for this title. Please retry."
            }
            _isLoadingDetail.value = false
        }
    }

    /**
     * Resolves a tapped movie/series card and starts ExoPlayer immediately in fullscreen:
     * - Movies play their first direct HTTPS stream.
     * - Series play their 1st episode (S1:E1) with all seasons passed into the player Episodes drawer.
     * - If only external host pages are available, falls back cleanly to the Detail screen.
     */
    fun playFromCard(item: WatchMediaItem) {
        startResolvingPlayback(item = item, resumeSeasonNumber = null, resumeEpisodeNumber = null)
    }

    /**
     * Resumes a Continue Watching / Recently Watched card at its saved episode when available.
     */
    fun resumeFromProgress(progress: MovieProgressEntity) {
        val seasonNum = progress.seasonNumber.takeIf { it > 0 }
        val epNum = progress.episodeNumber.takeIf { it > 0 }
        startResolvingPlayback(
            item = progress.toMediaItem(),
            resumeSeasonNumber = seasonNum,
            resumeEpisodeNumber = epNum
        )
    }

    private fun startResolvingPlayback(
        item: WatchMediaItem,
        resumeSeasonNumber: Int?,
        resumeEpisodeNumber: Int?
    ) {
        observeItemProgress(item.id)
        detailJob?.cancel()
        preResolveJob?.cancel()
        val token = ++resolveRequestToken
        _isResolvingPlayback.value = true
        _resolvingPlaybackTitle.value = item.title
        _detailError.value = null

        val job = viewModelScope.launch {
            try {
                val res = source.fetchDetail(item)
                if (token != resolveRequestToken) return@launch
                res.fold(
                    onSuccess = { detail ->
                        if (detail.item.id != item.id) {
                            backStack.add(_route.value)
                            _route.value = WatchMovieRoute.Detail(item)
                            val msg = "Title mismatch detected. Please retry ${item.title}."
                            _detailError.value = msg
                            _statusToast.value = msg
                            return@fold
                        }
                        _detailState.value = detail
                        _detailError.value = null
                        val orderedSeasons = normalizeSeasons(detail.seasons)
                        if (orderedSeasons.isNotEmpty()) {
                            val normalizedDetail = detail.copy(seasons = orderedSeasons)
                            _detailState.value = normalizedDetail
                            if (shouldShowEpisodeListBeforePlayback(normalizedDetail, resumeSeasonNumber, resumeEpisodeNumber)) {
                                backStack.add(_route.value)
                                _route.value = WatchMovieRoute.Detail(normalizedDetail.item)
                                return@fold
                            }
                            val targetPair = if (resumeSeasonNumber != null && resumeEpisodeNumber != null) {
                                orderedSeasons.firstNotNullOfOrNull { s ->
                                    s.episodes.firstOrNull {
                                        it.seasonNumber == resumeSeasonNumber && it.episodeNumber == resumeEpisodeNumber
                                    }?.let { ep -> s to ep }
                                }
                            } else {
                                null
                            } ?: (orderedSeasons.first() to orderedSeasons.first().episodes.first())

                            val (targetSeason, targetEp) = targetPair
                            val resolvedEp = resolveEpisodeStream(detail.item.id, detail.item.detailUrl, targetEp)
                            if (token != resolveRequestToken) return@fold
                            if (resolvedEp != null) {
                                val resolvedList = listOf(resolvedEp.stream) + resolvedEp.fallbackStreams
                                val updatedSeasons = applyResolvedStreamsToSeason(orderedSeasons, targetEp, resolvedList)
                                _detailState.value = detail.copy(seasons = updatedSeasons)
                                val epStreams = (resolvedList + targetEp.streams).distinctBy { it.url }
                                playItem(
                                    item = detail.item,
                                    stream = resolvedEp.stream,
                                    season = updatedSeasons.firstOrNull { it.seasonNumber == targetSeason.seasonNumber } ?: targetSeason,
                                    episode = targetEp.copy(
                                        streams = epStreams,
                                        subtitles = (targetEp.subtitles + resolvedEp.subtitles).distinctBy { it.url }
                                    ),
                                    allSeasons = updatedSeasons,
                                    detail = detail.copy(seasons = updatedSeasons),
                                    explicitFallbacks = epStreams.filter { it.url != resolvedEp.stream.url }
                                )
                                return@fold
                            }
                            backStack.add(_route.value)
                            _route.value = WatchMovieRoute.Detail(detail.item)
                            _statusToast.value = "${targetEp.codeLabel} could not start right now. Try another episode or retry."
                            return@fold
                        }

                        // Movie path: use direct stream if present, otherwise resolve intermediate links automatically.
                        val directMovie = findFirstDirectStream(detail.directPlayableStreams)
                        if (directMovie != null) {
                            val fallbacks = detail.directPlayableStreams.filter { it.url != directMovie.url }
                            playItem(detail.item, directMovie, detail = detail, explicitFallbacks = fallbacks)
                            return@fold
                        }
                        val resolvedMovie = source.resolvePlayableStream(detail.streams, pageReferer = detail.item.detailUrl)
                        if (token != resolveRequestToken) return@fold
                        if (resolvedMovie != null) {
                            val resolvedList = listOf(resolvedMovie.stream) + resolvedMovie.fallbackStreams
                            val updatedDetail = detail.copy(
                                streams = (resolvedList + detail.streams).distinctBy { it.url },
                                subtitles = (detail.subtitles + resolvedMovie.subtitles).distinctBy { it.url }
                            )
                            _detailState.value = updatedDetail
                            playItem(
                                detail.item,
                                resolvedMovie.stream,
                                detail = updatedDetail,
                                explicitFallbacks = updatedDetail.directPlayableStreams.filter { it.url != resolvedMovie.stream.url }
                            )
                        } else {
                            backStack.add(_route.value)
                            _route.value = WatchMovieRoute.Detail(detail.item)
                            _statusToast.value = "Playback stream is temporarily unavailable. Please try again."
                        }
                    },
                    onFailure = { err ->
                        backStack.add(_route.value)
                        _route.value = WatchMovieRoute.Detail(item)
                        val msg = err.message ?: "Could not load this title right now."
                        _detailError.value = msg
                        _statusToast.value = msg
                    }
                )
            } catch (cancel: CancellationException) {
                throw cancel
            } finally {
                if (token == resolveRequestToken) {
                    _isResolvingPlayback.value = false
                    _resolvingPlaybackTitle.value = null
                }
            }
        }
        detailJob = job
    }

    fun cancelResolvingPlayback() {
        resolveRequestToken++
        detailJob?.cancel()
        detailJob = null
        episodeSwitchJob?.cancel()
        episodeSwitchJob = null
        _isResolvingPlayback.value = false
        _isSwitchingEpisode.value = false
        _resolvingPlaybackTitle.value = null
    }

    private suspend fun resolveEpisodeStream(
        itemId: String,
        detailReferer: String,
        episode: WatchEpisode
    ): ResolvedMediaStream? {
        val cacheKey = WatchPlaybackRequest.buildEpisodeProgressKey(itemId, episode.seasonNumber, episode.episodeNumber)
        resolvedStreamCache[cacheKey]?.let { return it }
        val direct = findFirstDirectStream(episode.streams)
        if (direct != null) {
            val fallbacks = episode.streams.filter {
                it.kind == StreamKind.DIRECT_PLAYABLE &&
                    SafeUrlValidator.isSafeHttpsUrl(it.url) &&
                    it.url != direct.url
            }
            return ResolvedMediaStream(direct, episode.subtitles, fallbacks).also { cacheResolvedStream(cacheKey, it) }
        }
        val candidates = episode.streams.ifEmpty {
            if (SafeUrlValidator.isSafeHttpsUrl(episode.episodeUrl)) {
                listOf(
                    WatchStreamSource(
                        id = episode.id,
                        label = episode.title,
                        url = episode.episodeUrl,
                        kind = StreamKind.WEB_HOST_PAGE
                    )
                )
            } else {
                emptyList()
            }
        }
        val resolved = source.resolvePlayableStream(candidates, pageReferer = detailReferer)
        if (resolved != null) cacheResolvedStream(cacheKey, resolved)
        return resolved
    }

    private fun cacheResolvedStream(key: String, resolved: ResolvedMediaStream) {
        synchronized(resolvedStreamCache) {
            if (resolvedStreamCache.size > 48) {
                val oldest = resolvedStreamCache.keys.firstOrNull()
                if (oldest != null) resolvedStreamCache.remove(oldest)
            }
            resolvedStreamCache[key] = resolved
        }
    }

    private fun applyResolvedStreamsToSeason(
        seasons: List<WatchSeason>,
        targetEp: WatchEpisode,
        streams: List<WatchStreamSource>
    ): List<WatchSeason> = seasons.map { season ->
        if (season.seasonNumber != targetEp.seasonNumber) season
        else season.copy(
            episodes = season.episodes.map { ep ->
                if (ep.episodeNumber != targetEp.episodeNumber) ep
                else ep.copy(streams = (streams + ep.streams).distinctBy { it.url })
            }
        )
    }

    private fun preResolveNextEpisode(current: WatchPlaybackRequest) {
        preResolveJob?.cancel()
        if (current.isOfflineLocal) return
        val (_, nextEp) = resolveAdjacentEpisode(current.allSeasons, current.episode, +1) ?: return
        if (nextEp.streams.any { it.kind == StreamKind.LOCAL_FILE }) return
        val cacheKey = WatchPlaybackRequest.buildEpisodeProgressKey(current.item.id, nextEp.seasonNumber, nextEp.episodeNumber)
        if (resolvedStreamCache.containsKey(cacheKey) || findFirstDirectStream(nextEp.streams) != null) return
        preResolveJob = viewModelScope.launch {
            resolveEpisodeStream(current.item.id, current.item.detailUrl, nextEp)
        }
    }

    private fun observeItemProgress(itemId: String) {
        progressObserverJob?.cancel()
        progressObserverJob = viewModelScope.launch {
            repository.observeProgressForItem(itemId).collect { list ->
                currentDetailProgressFlow.value = list.associateBy { it.progressKey }
            }
        }
    }

    fun playItem(
        item: WatchMediaItem,
        stream: WatchStreamSource,
        season: WatchSeason? = null,
        episode: WatchEpisode? = null,
        allSeasons: List<WatchSeason> = emptyList(),
        detail: WatchMediaDetail? = _detailState.value,
        explicitFallbacks: List<WatchStreamSource> = emptyList()
    ) {
        if (stream.kind != StreamKind.DIRECT_PLAYABLE || !SafeUrlValidator.isSafeHttpsUrl(stream.url)) {
            if (episode != null) {
                val cacheKey = WatchPlaybackRequest.buildEpisodeProgressKey(item.id, episode.seasonNumber, episode.episodeNumber)
                val cached = synchronized(resolvedStreamCache) { resolvedStreamCache[cacheKey] }
                if (cached != null) {
                    val resolvedList = listOf(cached.stream) + cached.fallbackStreams
                    val epStreams = (resolvedList + episode.streams).distinctBy { it.url }
                    playItem(
                        item = item,
                        stream = cached.stream,
                        season = season,
                        episode = episode.copy(
                            streams = epStreams,
                            subtitles = (episode.subtitles + cached.subtitles).distinctBy { it.url }
                        ),
                        allSeasons = allSeasons,
                        detail = detail,
                        explicitFallbacks = epStreams.filter { it.url != cached.stream.url }
                    )
                    return
                }
            }
            resolveAndPlayStream(item, stream, season, episode, allSeasons, detail)
            return
        }
        viewModelScope.launch {
            val progressKey = if (episode != null) {
                WatchPlaybackRequest.buildEpisodeProgressKey(item.id, episode.seasonNumber, episode.episodeNumber)
            } else {
                item.id
            }
            val saved = repository.findProgress(progressKey)
            val startPos = if (saved != null && !saved.completed) saved.positionMs else 0L
            val normalizedSeasons = normalizeSeasons(allSeasons.ifEmpty { detail?.seasons.orEmpty() })

            val offlineCopy = repository.findOfflineVideo(progressKey)
            if (offlineCopy != null && repository.isPlayableOfflineFile(offlineCopy)) {
                val localSubs = repository.offlineManager?.loadOfflineSubtitles(offlineCopy).orEmpty()
                val localStream = WatchStreamSource(
                    id = "offline_${offlineCopy.offlineKey}",
                    label = "Offline",
                    url = File(offlineCopy.localFilePath).toURI().toString(),
                    kind = StreamKind.LOCAL_FILE,
                    qualityLabel = offlineCopy.quality,
                    formatHint = offlineCopy.formatHint
                )
                val req = WatchPlaybackRequest(
                    item = item,
                    stream = localStream,
                    subtitles = localSubs,
                    season = season,
                    episode = episode,
                    startPositionMs = startPos,
                    skipSegments = episode?.skipSegments?.ifEmpty { detail?.skipSegments.orEmpty() } ?: detail?.skipSegments.orEmpty(),
                    allSeasons = normalizedSeasons,
                    fallbackStreams = emptyList(),
                    isOfflineLocal = true,
                    fallbackDurationMs = offlineCopy.durationMs
                )
                backStack.add(_route.value)
                _route.value = WatchMovieRoute.Player(req)
                return@launch
            }

            val fallbackPool = (explicitFallbacks + (episode?.streams ?: detail?.directPlayableStreams.orEmpty()))
                .filter { it.kind == StreamKind.DIRECT_PLAYABLE && SafeUrlValidator.isSafeHttpsUrl(it.url) && it.url != stream.url }
                .distinctBy { it.url }
            val req = WatchPlaybackRequest(
                item = item,
                stream = stream,
                subtitles = episode?.subtitles?.ifEmpty { detail?.subtitles.orEmpty() } ?: detail?.subtitles.orEmpty(),
                season = season,
                episode = episode,
                startPositionMs = startPos,
                skipSegments = episode?.skipSegments?.ifEmpty { detail?.skipSegments.orEmpty() } ?: detail?.skipSegments.orEmpty(),
                allSeasons = normalizedSeasons,
                fallbackStreams = fallbackPool
            )
            backStack.add(_route.value)
            _route.value = WatchMovieRoute.Player(req)
            if (episode != null) preResolveNextEpisode(req)
        }
    }

    private fun resolveAndPlayStream(
        item: WatchMediaItem,
        stream: WatchStreamSource,
        season: WatchSeason?,
        episode: WatchEpisode?,
        allSeasons: List<WatchSeason>,
        detail: WatchMediaDetail?
    ) {
        detailJob?.cancel()
        val token = ++resolveRequestToken
        _isResolvingPlayback.value = true
        _resolvingPlaybackTitle.value = episode?.let { "${item.title} ${it.codeLabel}" } ?: item.title
        detailJob = viewModelScope.launch {
            try {
                val candidates = if (episode != null) {
                    (listOf(stream) + episode.streams).distinctBy { it.url }
                } else {
                    (listOf(stream) + detail?.streams.orEmpty()).distinctBy { it.url }
                }
                val resolved = source.resolvePlayableStream(candidates, pageReferer = item.detailUrl)
                if (token != resolveRequestToken) return@launch
                if (resolved != null) {
                    val resolvedList = listOf(resolved.stream) + resolved.fallbackStreams
                    val updatedDetail = detail?.let { d ->
                        d.copy(
                            streams = (resolvedList + d.streams).distinctBy { it.url },
                            subtitles = (d.subtitles + resolved.subtitles).distinctBy { it.url }
                        )
                    }
                    if (updatedDetail != null) _detailState.value = updatedDetail
                    val epStreams = episode?.let { (resolvedList + it.streams).distinctBy { s -> s.url } }
                    playItem(
                        item = item,
                        stream = resolved.stream,
                        season = season,
                        episode = episode?.copy(
                            streams = epStreams.orEmpty(),
                            subtitles = (episode.subtitles + resolved.subtitles).distinctBy { it.url }
                        ),
                        allSeasons = allSeasons,
                        detail = updatedDetail,
                        explicitFallbacks = (resolved.fallbackStreams + epStreams.orEmpty() + updatedDetail?.directPlayableStreams.orEmpty())
                            .filter { it.kind == StreamKind.DIRECT_PLAYABLE && it.url != resolved.stream.url }
                            .distinctBy { it.url }
                    )
                } else {
                    _statusToast.value = "Playback stream is temporarily unavailable. Please try again."
                }
            } catch (cancel: CancellationException) {
                throw cancel
            } finally {
                if (token == resolveRequestToken) {
                    _isResolvingPlayback.value = false
                    _resolvingPlaybackTitle.value = null
                }
            }
        }
    }

    fun playDirectStreamUrl(rawUrl: String, title: String = "Direct Stream") {
        val clean = rawUrl.trim()
        if (!SafeUrlValidator.isSafeHttpsUrl(clean)) {
            _statusToast.value = "Please enter a valid HTTPS stream URL (.mp4, .m3u8, .mpd)."
            return
        }
        val item = WatchMediaItem(
            id = "direct_${clean.hashCode().toUInt()}",
            title = title.trim().ifBlank { "Direct Stream" },
            detailUrl = clean,
            sourceHost = SafeUrlValidator.extractHost(clean),
            mediaType = WatchMediaType.MOVIE
        )
        val stream = WatchStreamSource(
            id = item.id,
            label = "Direct Stream",
            url = clean,
            kind = StreamKind.DIRECT_PLAYABLE
        )
        _showDirectUrlDialog.value = false
        playItem(item, stream)
    }

    fun selectEpisodeFromPlayer(season: WatchSeason, episode: WatchEpisode): Boolean {
        val current = (_route.value as? WatchMovieRoute.Player)?.request ?: return false
        resolveAndSwitchEpisodeInPlace(current, season, episode)
        return true
    }

    fun playAdjacentEpisode(offset: Int): Boolean {
        val current = (_route.value as? WatchMovieRoute.Player)?.request ?: return false
        val (targetSeason, targetEp) = resolveAdjacentEpisode(
            allSeasons = current.allSeasons,
            currentEpisode = current.episode,
            offset = offset
        ) ?: return false
        resolveAndSwitchEpisodeInPlace(current, targetSeason, targetEp)
        return true
    }

    private fun resolveAndSwitchEpisodeInPlace(
        current: WatchPlaybackRequest,
        targetSeason: WatchSeason,
        targetEp: WatchEpisode
    ) {
        episodeSwitchJob?.cancel()
        val cacheKey = WatchPlaybackRequest.buildEpisodeProgressKey(
            current.item.id,
            targetEp.seasonNumber,
            targetEp.episodeNumber
        )
        _isSwitchingEpisode.value = true
        episodeSwitchJob = viewModelScope.launch {
            try {
                // Always prefer a verified downloaded offline copy for the target episode first.
                val offlineCopy = repository.findOfflineVideo(cacheKey)
                if (offlineCopy != null && repository.isPlayableOfflineFile(offlineCopy)) {
                    val localSubs = repository.offlineManager?.loadOfflineSubtitles(offlineCopy).orEmpty()
                    val localStream = buildOfflineLocalStream(offlineCopy)
                    switchPlayerEpisodeInPlace(
                        current = current,
                        targetSeason = targetSeason,
                        targetEp = targetEp,
                        resolved = ResolvedMediaStream(localStream, localSubs, emptyList()),
                        fallbackDurationMs = offlineCopy.durationMs
                    )
                    return@launch
                }

                // Never switch an offline playback request to an HTTPS stream while keeping isOfflineLocal = true.
                if (current.isOfflineLocal) {
                    _statusToast.value = if (offlineCopy != null) {
                        "${targetEp.codeLabel} offline file is missing. Re-download it from My List."
                    } else {
                        "${targetEp.codeLabel} is not downloaded for offline playback."
                    }
                    return@launch
                }

                val fastDirect = findFirstDirectStream(targetEp.streams)
                if (fastDirect != null) {
                    val fallbacks = targetEp.streams.filter {
                        it.kind == StreamKind.DIRECT_PLAYABLE &&
                            SafeUrlValidator.isSafeHttpsUrl(it.url) &&
                            it.url != fastDirect.url
                    }
                    switchPlayerEpisodeInPlace(
                        current = current,
                        targetSeason = targetSeason,
                        targetEp = targetEp,
                        resolved = ResolvedMediaStream(fastDirect, targetEp.subtitles, fallbacks),
                        fallbackDurationMs = 0L
                    )
                    return@launch
                }

                resolvedStreamCache[cacheKey]?.let { cached ->
                    switchPlayerEpisodeInPlace(
                        current = current,
                        targetSeason = targetSeason,
                        targetEp = targetEp,
                        resolved = cached,
                        fallbackDurationMs = 0L
                    )
                    return@launch
                }

                val resolved = resolveEpisodeStream(current.item.id, current.item.detailUrl, targetEp)
                if (resolved != null) {
                    switchPlayerEpisodeInPlace(
                        current = current,
                        targetSeason = targetSeason,
                        targetEp = targetEp,
                        resolved = resolved,
                        fallbackDurationMs = 0L
                    )
                } else {
                    _statusToast.value = "${targetEp.codeLabel} is temporarily unavailable. Please try another episode."
                }
            } catch (cancel: CancellationException) {
                throw cancel
            } finally {
                _isSwitchingEpisode.value = false
            }
        }
    }

    private fun switchPlayerEpisodeInPlace(
        current: WatchPlaybackRequest,
        targetSeason: WatchSeason,
        targetEp: WatchEpisode,
        resolved: ResolvedMediaStream,
        fallbackDurationMs: Long = 0L
    ) {
        viewModelScope.launch {
            val isLocal = resolved.stream.kind == StreamKind.LOCAL_FILE
            val key = WatchPlaybackRequest.buildEpisodeProgressKey(
                current.item.id,
                targetEp.seasonNumber,
                targetEp.episodeNumber
            )
            val saved = repository.findProgress(key)
            val resumeMs = if (saved != null && !saved.completed) saved.positionMs else 0L
            val resolvedList = listOf(resolved.stream) + resolved.fallbackStreams
            val updatedSeasons = applyResolvedStreamsToSeason(current.allSeasons, targetEp, resolvedList)
            val mergedEpStreams = (resolvedList + targetEp.streams).distinctBy { it.url }
            val nextSubs = if (isLocal) {
                resolved.subtitles
            } else {
                (targetEp.subtitles + resolved.subtitles).distinctBy { it.url }.ifEmpty { current.subtitles }
            }
            val nextReq = current.copy(
                stream = resolved.stream,
                season = updatedSeasons.firstOrNull { it.seasonNumber == targetSeason.seasonNumber } ?: targetSeason,
                episode = targetEp.copy(
                    streams = mergedEpStreams,
                    subtitles = if (isLocal) resolved.subtitles else (targetEp.subtitles + resolved.subtitles).distinctBy { it.url }
                ),
                startPositionMs = resumeMs,
                subtitles = nextSubs,
                skipSegments = targetEp.skipSegments,
                allSeasons = updatedSeasons,
                fallbackStreams = if (isLocal) {
                    emptyList()
                } else {
                    mergedEpStreams.filter {
                        it.kind == StreamKind.DIRECT_PLAYABLE && SafeUrlValidator.isSafeHttpsUrl(it.url) && it.url != resolved.stream.url
                    }
                },
                isOfflineLocal = isLocal,
                fallbackDurationMs = if (isLocal) fallbackDurationMs else 0L
            )
            _route.value = WatchMovieRoute.Player(nextReq)
            if (!isLocal) {
                preResolveNextEpisode(nextReq)
            }
        }
    }

    fun canJumpEpisode(offset: Int): Boolean {
        val current = (_route.value as? WatchMovieRoute.Player)?.request ?: return false
        return resolveAdjacentEpisode(current.allSeasons, current.episode, offset) != null
    }

    fun hasDirectPlayableNextEpisode(): Boolean {
        val current = (_route.value as? WatchMovieRoute.Player)?.request ?: return false
        val (_, nextEp) = resolveAdjacentEpisode(current.allSeasons, current.episode, +1) ?: return false
        val cacheKey = WatchPlaybackRequest.buildEpisodeProgressKey(current.item.id, nextEp.seasonNumber, nextEp.episodeNumber)
        return nextEp.streams.any { it.kind == StreamKind.LOCAL_FILE } ||
            findFirstDirectStream(nextEp.streams) != null ||
            resolvedStreamCache.containsKey(cacheKey) ||
            (!current.isOfflineLocal && (nextEp.streams.isNotEmpty() || SafeUrlValidator.isSafeHttpsUrl(nextEp.episodeUrl)))
    }

    fun onPlayerProgressTick(
        request: WatchPlaybackRequest,
        positionMs: Long,
        durationMs: Long,
        audioLang: String,
        subtitleLang: String
    ) {
        viewModelScope.launch {
            repository.saveProgress(
                request = request,
                positionMs = positionMs,
                durationMs = durationMs,
                audioLang = audioLang.ifBlank { prefs.value.preferredAudioLanguage },
                subtitleLang = subtitleLang,
                recordHistory = positionMs >= 15_000L
            )
        }
    }

    fun setVideoActivelyPlaying(playing: Boolean) {
        _isVideoActivelyPlaying.value = playing
    }

    fun openDirectUrlDialog(show: Boolean) {
        _showDirectUrlDialog.value = show
    }

    fun toggleMyList(item: WatchMediaItem) {
        viewModelScope.launch {
            val added = repository.toggleMyList(item)
            _statusToast.value = if (added) "Added to My List" else "Removed from My List"
        }
    }

    fun removeContinueWatching(progressKey: String) {
        viewModelScope.launch { repository.removeContinueWatching(progressKey) }
    }

    fun deleteHistoryItem(id: Long) {
        viewModelScope.launch { repository.deleteHistoryItem(id) }
    }

    fun clearHistory() {
        viewModelScope.launch { repository.clearHistory() }
    }

    fun selectMyListSubTab(tab: WatchMyListSubTab) {
        _myListSubTab.value = tab
    }

    fun openOfflineTab() {
        _myListSubTab.value = WatchMyListSubTab.OFFLINE
        backStack.clear()
        _route.value = WatchMovieRoute.Main(WatchMovieTab.MY_LIST)
    }

    fun computeOfflineStorageSummary(videos: List<MovieOfflineVideoEntity>): WatchOfflineStorageSummary =
        repository.computeOfflineStorageSummary(videos)

    fun downloadMovie(item: WatchMediaItem, detail: WatchMediaDetail? = _detailState.value) {
        val manager = repository.offlineManager
        if (manager == null) {
            showDownloadBanner("Download unavailable", "Offline downloads are unavailable right now.", isError = true)
            return
        }
        viewModelScope.launch {
            showDownloadBanner("Preparing download", item.title)
            val targetDetail = detail?.takeIf { it.item.id == item.id }
                ?: source.fetchDetail(item).getOrNull()
            val singleEp = targetDetail?.seasons?.flatMap { it.episodes }?.singleOrNull()
            val direct = targetDetail?.let { findFirstDirectStream(it.directPlayableStreams) }
                ?: singleEp?.let { findFirstDirectStream(it.streams) }
            val resolvedStream = direct ?: run {
                val candidates = targetDetail?.streams.orEmpty().ifEmpty { singleEp?.streams.orEmpty() }
                if (candidates.isNotEmpty()) {
                    source.resolvePlayableStream(candidates, pageReferer = item.detailUrl)?.stream
                } else if (singleEp != null) {
                    resolveEpisodeStream(item.id, item.detailUrl, singleEp)?.stream
                } else {
                    null
                }
            }
            if (resolvedStream == null) {
                showDownloadBanner("Download failed", "No downloadable stream found for ${item.title}.", isError = true)
                return@launch
            }
            val mergedSubs = (targetDetail?.subtitles.orEmpty() + singleEp?.subtitles.orEmpty()).distinctBy { it.url }
            manager.enqueueMovie(
                item = item,
                stream = resolvedStream,
                subtitles = mergedSubs
            ).fold(
                onSuccess = {
                    showDownloadBanner("Download started", item.title)
                },
                onFailure = { err ->
                    showDownloadBanner("Download failed", err.message ?: "Could not start offline download.", isError = true)
                }
            )
        }
    }

    fun downloadEpisode(item: WatchMediaItem, season: WatchSeason, episode: WatchEpisode) {
        val manager = repository.offlineManager
        if (manager == null) {
            showDownloadBanner("Download unavailable", "Offline downloads are unavailable right now.", isError = true)
            return
        }
        viewModelScope.launch {
            showDownloadBanner("Preparing download", "${item.title} ${episode.codeLabel}")
            val resolved = resolveEpisodeStream(item.id, item.detailUrl, episode)
            if (resolved == null) {
                showDownloadBanner("Download failed", "${episode.codeLabel} stream is unavailable right now.", isError = true)
                return@launch
            }
            val mergedSubs = (episode.subtitles + resolved.subtitles).distinctBy { it.url }
            manager.enqueueEpisode(item, season, episode, resolved.stream, subtitles = mergedSubs).fold(
                onSuccess = {
                    showDownloadBanner("Download started", "${item.title} ${episode.codeLabel}")
                },
                onFailure = { err ->
                    showDownloadBanner("Download failed", err.message ?: "Could not queue ${episode.codeLabel}.", isError = true)
                }
            )
        }
    }

    fun downloadSeason(item: WatchMediaItem, season: WatchSeason) {
        val manager = repository.offlineManager
        if (manager == null) {
            showDownloadBanner("Download unavailable", "Offline downloads are unavailable right now.", isError = true)
            return
        }
        if (season.episodes.isEmpty()) return
        viewModelScope.launch {
            showDownloadBanner("Queueing ${season.title}", "${season.episodes.size} episodes for ${item.title}")
            var queued = 0
            for (ep in season.episodes) {
                val key = WatchOfflinePolicy.buildOfflineKey(item.id, ep.seasonNumber, ep.episodeNumber)
                val existing = repository.findOfflineVideo(key)
                if (existing != null && (existing.status == WatchOfflineStatus.COMPLETED ||
                        existing.status == WatchOfflineStatus.DOWNLOADING ||
                        existing.status == WatchOfflineStatus.QUEUED)
                ) {
                    continue
                }
                val resolved = resolveEpisodeStream(item.id, item.detailUrl, ep) ?: continue
                val mergedSubs = (ep.subtitles + resolved.subtitles).distinctBy { it.url }
                val res = manager.enqueueEpisode(item, season, ep, resolved.stream, subtitles = mergedSubs)
                if (res.isSuccess) queued++
            }
            if (queued > 0) {
                showDownloadBanner(
                    "Download started",
                    "Queued $queued episode${if (queued == 1) "" else "s"} from ${season.title}"
                )
            } else {
                showDownloadBanner(
                    "Already saved",
                    "All episodes in ${season.title} are saved or unavailable.",
                    isError = false
                )
            }
        }
    }

    fun pauseOffline(offlineKey: String) {
        repository.offlineManager?.pause(offlineKey)
    }

    fun resumeOffline(offlineKey: String) {
        repository.offlineManager?.resume(offlineKey)
    }

    fun retryOffline(offlineKey: String) {
        repository.offlineManager?.retry(offlineKey)
    }

    fun deleteOffline(offlineKey: String) {
        repository.offlineManager?.cancelAndDelete(offlineKey)
    }

    fun deleteOfflineSeries(itemId: String) {
        repository.offlineManager?.deleteSeries(itemId)
    }

    fun pauseAllOffline() {
        repository.offlineManager?.pauseAll()
    }

    fun resumeAllOffline() {
        repository.offlineManager?.resumeAll()
    }

    fun clearAllOffline() {
        repository.offlineManager?.clearAll()
        _statusToast.value = "Offline storage cleared"
    }

    fun playOfflineVideo(entity: MovieOfflineVideoEntity) {
        viewModelScope.launch {
            if (!repository.isPlayableOfflineFile(entity)) {
                _statusToast.value = "Offline file is missing or incomplete. Tap retry."
                return@launch
            }
            val saved = repository.findProgress(entity.offlineKey)
            val startPos = if (saved != null && !saved.completed) saved.positionMs else 0L
            val item = WatchOfflinePolicy.buildMediaItemFromOffline(entity)
            val localStream = buildOfflineLocalStream(entity)
            val localSubs = repository.offlineManager?.loadOfflineSubtitles(entity).orEmpty()

            val allSeasons: List<WatchSeason>
            val activeSeason: WatchSeason?
            val activeEpisode: WatchEpisode?
            if (entity.episodeNumber > 0) {
                val seriesOffline = repository.listOfflineVideosForItem(entity.itemId)
                val builtSeasons = buildOfflineSeasonsForSeries(
                    entities = (seriesOffline + entity).distinctBy { it.offlineKey },
                    isPlayable = { repository.isPlayableOfflineFile(it) }
                )
                val matchedSeason = builtSeasons.firstOrNull { it.seasonNumber == entity.seasonNumber }
                val matchedEpisode = matchedSeason?.episodes?.firstOrNull {
                    it.seasonNumber == entity.seasonNumber && it.episodeNumber == entity.episodeNumber
                }
                if (matchedSeason != null && matchedEpisode != null) {
                    allSeasons = builtSeasons
                    activeSeason = matchedSeason
                    activeEpisode = matchedEpisode
                } else {
                    val fallbackEp = WatchEpisode(
                        id = entity.offlineKey,
                        seasonNumber = entity.seasonNumber,
                        episodeNumber = entity.episodeNumber,
                        title = entity.episodeTitle.ifBlank { "Episode ${entity.episodeNumber}" },
                        thumbnailUrl = entity.thumbnailUrl,
                        episodeUrl = entity.detailUrl,
                        durationMs = entity.durationMs,
                        streams = listOf(localStream)
                    )
                    val fallbackSeason = WatchSeason(
                        seasonNumber = entity.seasonNumber,
                        title = "Season ${entity.seasonNumber}",
                        episodes = listOf(fallbackEp)
                    )
                    allSeasons = listOf(fallbackSeason)
                    activeSeason = fallbackSeason
                    activeEpisode = fallbackEp
                }
            } else {
                allSeasons = emptyList()
                activeSeason = null
                activeEpisode = null
            }

            val req = WatchPlaybackRequest(
                item = item,
                stream = localStream,
                subtitles = localSubs,
                season = activeSeason,
                episode = activeEpisode,
                startPositionMs = startPos,
                allSeasons = allSeasons,
                isOfflineLocal = true,
                fallbackDurationMs = entity.durationMs
            )
            backStack.add(_route.value)
            _route.value = WatchMovieRoute.Player(req)
        }
    }

    fun onSearchQueryChanged(query: String) {
        val localSuggestions = buildSuggestions(query)
        val localRanked = if (query.trim().length >= 2) {
            WatchSearchMatcher.rankAndFilter(_catalog.value?.allItems.orEmpty(), query)
        } else {
            emptyList()
        }
        _searchState.value = _searchState.value.copy(
            query = query,
            suggestions = localSuggestions,
            remoteResults = localRanked,
            errorMessage = null
        )
        searchJob?.cancel()
        if (query.trim().length < 2) {
            searchRequestToken++
            _searchState.value = _searchState.value.copy(isSearching = false, remoteResults = emptyList())
            return
        }
        searchJob = viewModelScope.launch {
            delay(360L)
            executeSearch(query)
        }
    }

    fun submitSearch(query: String = _searchState.value.query) {
        val clean = query.trim()
        if (clean.length < 2) return
        repository.preferences.addRecentSearch(clean)
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            executeSearch(clean)
        }
    }

    private suspend fun executeSearch(query: String) {
        val token = ++searchRequestToken
        val localMatches = WatchSearchMatcher.rankAndFilter(_catalog.value?.allItems.orEmpty(), query)
        _searchState.value = _searchState.value.copy(
            isSearching = true,
            remoteResults = localMatches,
            errorMessage = null
        )
        val res = source.search(query)
        if (token != searchRequestToken) return
        res.fold(
            onSuccess = { remoteList ->
                val merged = WatchSearchMatcher.rankAndFilter(remoteList + localMatches, query)
                _searchState.value = _searchState.value.copy(
                    isSearching = false,
                    remoteResults = merged,
                    errorMessage = null
                )
            },
            onFailure = { err ->
                _searchState.value = _searchState.value.copy(
                    isSearching = false,
                    remoteResults = localMatches,
                    errorMessage = if (localMatches.isEmpty()) err.message ?: "Search unavailable right now." else null
                )
            }
        )
    }

    fun setSearchLanguage(language: String) {
        _searchState.value = _searchState.value.copy(selectedLanguage = language)
    }

    fun setSearchGenre(genre: String) {
        _searchState.value = _searchState.value.copy(selectedGenre = genre)
    }

    fun clearRecentSearches() {
        repository.preferences.clearRecentSearches()
    }

    fun updateAutoplay(enabled: Boolean) = repository.preferences.setAutoplayNextEpisode(enabled)
    fun updateAudioLanguage(code: String) = repository.preferences.setPreferredAudioLanguage(code)
    fun updateSubtitleLanguage(code: String, enabled: Boolean) {
        repository.preferences.setPreferredSubtitleLanguage(code)
        repository.preferences.setSubtitlesEnabledByDefault(enabled)
    }
    fun updateSubtitleStyle(fontSizeSp: Float, bgOpacity: Float, textColorArgb: Long) {
        repository.preferences.setSubtitleFontSizeSp(fontSizeSp)
        repository.preferences.setSubtitleBgOpacity(bgOpacity)
        repository.preferences.setSubtitleTextColorArgb(textColorArgb)
    }
    fun updateQualityHeight(height: Int) = repository.preferences.setPreferredQualityHeight(height)
    fun updatePlaybackSpeed(speed: Float) = repository.preferences.setRememberedPlaybackSpeed(speed)

    fun consumeToast() {
        _statusToast.value = null
    }

    private fun showDownloadBanner(title: String, subtitle: String, isError: Boolean = false) {
        val nextId = ++downloadBannerSeq
        _downloadBanner.value = WatchDownloadBanner(
            id = nextId,
            title = title,
            subtitle = subtitle,
            isError = isError
        )
        downloadBannerJob?.cancel()
        downloadBannerJob = viewModelScope.launch {
            delay(3_800L)
            if (_downloadBanner.value?.id == nextId) {
                _downloadBanner.value = null
            }
        }
    }

    fun dismissDownloadBanner() {
        downloadBannerJob?.cancel()
        _downloadBanner.value = null
    }

    fun navigateBack(): Boolean {
        return if (backStack.isNotEmpty()) {
            _isVideoActivelyPlaying.value = false
            _route.value = backStack.removeAt(backStack.lastIndex)
            true
        } else if (_route.value !is WatchMovieRoute.Main) {
            _isVideoActivelyPlaying.value = false
            _route.value = WatchMovieRoute.Main(WatchMovieTab.HOME)
            true
        } else {
            false
        }
    }

    private fun buildSuggestions(query: String): List<String> {
        val q = query.trim().lowercase()
        if (q.isBlank()) return repository.preferences.state.value.recentSearches
        val fromCatalog = _catalog.value?.allItems.orEmpty()
            .map { it.title }
            .filter { it.lowercase().contains(q) }
        val fromHistory = repository.preferences.state.value.recentSearches
            .filter { it.lowercase().contains(q) }
        return (fromHistory + fromCatalog).distinctBy { it.lowercase() }.take(8)
    }

    class Factory(
        private val repository: WatchMovieRepository
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return WatchMovieViewModel(repository) as T
        }
    }
}
