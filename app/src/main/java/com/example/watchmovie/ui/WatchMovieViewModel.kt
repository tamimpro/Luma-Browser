package com.example.watchmovie.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.watchmovie.data.MovieHistoryEntity
import com.example.watchmovie.data.MovieMyListEntity
import com.example.watchmovie.data.MovieProgressEntity
import com.example.watchmovie.data.WatchMoviePrefsState
import com.example.watchmovie.data.WatchMovieRepository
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
import com.example.watchmovie.source.SafeUrlValidator
import com.example.watchmovie.data.toMediaItem
import com.example.watchmovie.source.WatchSourceException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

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
                "${firstEpisode.codeLabel} opens an external host page. Choose an episode or link from Details."
            )
        }
    }
    val movieStream = findFirstDirectStream(detail.directPlayableStreams)
    return if (movieStream != null) {
        InitialPlaybackTarget.Movie(movieStream)
    } else {
        InitialPlaybackTarget.FallbackToDetail(
            "No direct stream found on this page. Pick a host link below or open it in the browser."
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

    private val _resolvingPlaybackTitle = MutableStateFlow<String?>(null)
    val resolvingPlaybackTitle: StateFlow<String?> = _resolvingPlaybackTitle.asStateFlow()

    private val _showDirectUrlDialog = MutableStateFlow(false)
    val showDirectUrlDialog: StateFlow<Boolean> = _showDirectUrlDialog.asStateFlow()

    private val _statusToast = MutableStateFlow<String?>(null)
    val statusToast: StateFlow<String?> = _statusToast.asStateFlow()

    val prefs: StateFlow<WatchMoviePrefsState> = repository.preferences.state

    val myList: StateFlow<List<MovieMyListEntity>> = repository.myListFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val continueWatching: StateFlow<List<MovieProgressEntity>> = repository.continueWatchingFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val recentEpisodes: StateFlow<List<MovieProgressEntity>> = repository.recentEpisodesFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val history: StateFlow<List<MovieHistoryEntity>> = repository.historyFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private var searchJob: Job? = null
    private var detailJob: Job? = null
    private var resolveRequestToken: Long = 0L
    private var currentDetailProgressFlow: MutableStateFlow<Map<String, MovieProgressEntity>> = MutableStateFlow(emptyMap())
    val detailEpisodeProgress: StateFlow<Map<String, MovieProgressEntity>> = currentDetailProgressFlow.asStateFlow()
    private var progressObserverJob: Job? = null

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
                            reason = err.message ?: "Unable to connect to movie source."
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
            val res = source.fetchDetail(item)
            res.fold(
                onSuccess = { detail ->
                    _detailState.value = detail
                    _detailError.value = null
                },
                onFailure = { err ->
                    _detailError.value = err.message ?: "Could not load details for this title."
                }
            )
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
                        _detailState.value = detail
                        _detailError.value = null
                        val orderedSeasons = normalizeSeasons(detail.seasons)
                        if (resumeSeasonNumber != null && resumeEpisodeNumber != null && orderedSeasons.isNotEmpty()) {
                            val match = orderedSeasons.firstNotNullOfOrNull { s ->
                                s.episodes.firstOrNull {
                                    it.seasonNumber == resumeSeasonNumber && it.episodeNumber == resumeEpisodeNumber
                                }?.let { ep -> s to ep }
                            }
                            if (match != null) {
                                val epStream = findFirstDirectStream(match.second.streams)
                                if (epStream != null) {
                                    playItem(
                                        item = detail.item,
                                        stream = epStream,
                                        season = match.first,
                                        episode = match.second,
                                        allSeasons = orderedSeasons,
                                        detail = detail
                                    )
                                    return@fold
                                }
                            }
                        }
                        when (val target = selectInitialPlaybackTarget(detail)) {
                            is InitialPlaybackTarget.Movie -> {
                                playItem(detail.item, target.stream, detail = detail)
                            }
                            is InitialPlaybackTarget.SeriesEpisode -> {
                                playItem(
                                    item = detail.item,
                                    stream = target.stream,
                                    season = target.season,
                                    episode = target.episode,
                                    allSeasons = target.allSeasons,
                                    detail = detail
                                )
                            }
                            is InitialPlaybackTarget.FallbackToDetail -> {
                                backStack.add(_route.value)
                                _route.value = WatchMovieRoute.Detail(detail.item)
                                _statusToast.value = target.reason
                            }
                        }
                    },
                    onFailure = { err ->
                        backStack.add(_route.value)
                        _route.value = WatchMovieRoute.Detail(item)
                        val msg = err.message ?: "Could not load stream details for this title."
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
        _isResolvingPlayback.value = false
        _resolvingPlaybackTitle.value = null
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
        detail: WatchMediaDetail? = _detailState.value
    ) {
        if (stream.kind != StreamKind.DIRECT_PLAYABLE || !SafeUrlValidator.isSafeHttpsUrl(stream.url)) {
            _statusToast.value = "This link opens an external host page. Use Open in Browser or paste a direct stream URL."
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
            val req = WatchPlaybackRequest(
                item = item,
                stream = stream,
                subtitles = episode?.subtitles?.ifEmpty { detail?.subtitles.orEmpty() } ?: detail?.subtitles.orEmpty(),
                season = season,
                episode = episode,
                startPositionMs = startPos,
                skipSegments = episode?.skipSegments?.ifEmpty { detail?.skipSegments.orEmpty() } ?: detail?.skipSegments.orEmpty(),
                allSeasons = allSeasons.ifEmpty { detail?.seasons.orEmpty() }
            )
            backStack.add(_route.value)
            _route.value = WatchMovieRoute.Player(req)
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
        val playable = findFirstDirectStream(episode.streams) ?: run {
            _statusToast.value = "${episode.codeLabel} opens an external host page. Open it in the browser from the Episodes list."
            return false
        }
        switchPlayerEpisodeInPlace(current, season, episode, playable)
        return true
    }

    fun playAdjacentEpisode(offset: Int): Boolean {
        val current = (_route.value as? WatchMovieRoute.Player)?.request ?: return false
        val (targetSeason, targetEp) = resolveAdjacentEpisode(
            allSeasons = current.allSeasons,
            currentEpisode = current.episode,
            offset = offset
        ) ?: return false
        val playable = findFirstDirectStream(targetEp.streams)
            ?: run {
                _statusToast.value = "${targetEp.codeLabel} does not have a direct stream URL; open it from Details."
                return false
            }
        switchPlayerEpisodeInPlace(current, targetSeason, targetEp, playable)
        return true
    }

    private fun switchPlayerEpisodeInPlace(
        current: WatchPlaybackRequest,
        targetSeason: WatchSeason,
        targetEp: WatchEpisode,
        playable: WatchStreamSource
    ) {
        viewModelScope.launch {
            val key = WatchPlaybackRequest.buildEpisodeProgressKey(
                current.item.id,
                targetEp.seasonNumber,
                targetEp.episodeNumber
            )
            val saved = repository.findProgress(key)
            val resumeMs = if (saved != null && !saved.completed) saved.positionMs else 0L
            _route.value = WatchMovieRoute.Player(
                current.copy(
                    stream = playable,
                    season = targetSeason,
                    episode = targetEp,
                    startPositionMs = resumeMs,
                    subtitles = targetEp.subtitles.ifEmpty { current.subtitles },
                    skipSegments = targetEp.skipSegments
                )
            )
        }
    }

    fun canJumpEpisode(offset: Int): Boolean {
        val current = (_route.value as? WatchMovieRoute.Player)?.request ?: return false
        return resolveAdjacentEpisode(current.allSeasons, current.episode, offset) != null
    }

    fun hasDirectPlayableNextEpisode(): Boolean {
        val current = (_route.value as? WatchMovieRoute.Player)?.request ?: return false
        val (_, nextEp) = resolveAdjacentEpisode(current.allSeasons, current.episode, +1) ?: return false
        return findFirstDirectStream(nextEp.streams) != null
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

    fun onSearchQueryChanged(query: String) {
        val localSuggestions = buildSuggestions(query)
        _searchState.value = _searchState.value.copy(
            query = query,
            suggestions = localSuggestions,
            errorMessage = null
        )
        searchJob?.cancel()
        if (query.trim().length < 2) {
            _searchState.value = _searchState.value.copy(isSearching = false, remoteResults = emptyList())
            return
        }
        searchJob = viewModelScope.launch {
            delay(420L)
            executeSearch(query)
        }
    }

    fun submitSearch(query: String = _searchState.value.query) {
        val clean = query.trim()
        if (clean.isBlank()) return
        repository.preferences.addRecentSearch(clean)
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            executeSearch(clean)
        }
    }

    private suspend fun executeSearch(query: String) {
        _searchState.value = _searchState.value.copy(isSearching = true, errorMessage = null)
        val res = source.search(query)
        res.fold(
            onSuccess = { list ->
                _searchState.value = _searchState.value.copy(
                    isSearching = false,
                    remoteResults = list,
                    errorMessage = null
                )
            },
            onFailure = { err ->
                _searchState.value = _searchState.value.copy(
                    isSearching = false,
                    errorMessage = err.message ?: "Search unavailable right now."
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
