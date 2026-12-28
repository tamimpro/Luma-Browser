package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.watchmovie.data.MovieDomainCacheEntity
import com.example.watchmovie.data.MovieHistoryEntity
import com.example.watchmovie.data.MovieMyListEntity
import com.example.watchmovie.data.MovieProgressEntity
import com.example.watchmovie.data.WatchMovieDao
import com.example.watchmovie.data.WatchMoviePreferences
import com.example.watchmovie.data.WatchMovieRepository
import com.example.watchmovie.model.DomainResolutionStatus
import com.example.watchmovie.model.StreamKind
import com.example.watchmovie.model.WatchCatalogSnapshot
import com.example.watchmovie.model.WatchCategory
import com.example.watchmovie.model.WatchEpisode
import com.example.watchmovie.model.WatchMediaDetail
import com.example.watchmovie.model.WatchMediaItem
import com.example.watchmovie.model.WatchMediaType
import com.example.watchmovie.model.WatchSeason
import com.example.watchmovie.model.WatchStreamSource
import com.example.watchmovie.source.MovieSource
import com.example.watchmovie.source.ResolvedMediaStream
import com.example.watchmovie.ui.WatchMovieRoute
import com.example.watchmovie.ui.WatchMovieViewModel
import com.example.watchmovie.ui.countTotalEpisodes
import com.example.watchmovie.ui.shouldShowEpisodeListBeforePlayback
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class WatchMovieEpisodeUxTest {

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private class FakeDao : WatchMovieDao {
        override fun observeMyList(): Flow<List<MovieMyListEntity>> = emptyFlow()
        override fun observeIsInMyList(itemId: String): Flow<Boolean> = emptyFlow()
        override suspend fun countInMyList(itemId: String): Int = 0
        override suspend fun upsertMyList(entity: MovieMyListEntity) {}
        override suspend fun deleteFromMyList(itemId: String) {}
        override fun observeContinueWatching(): Flow<List<MovieProgressEntity>> = emptyFlow()
        override fun observeRecentEpisodes(): Flow<List<MovieProgressEntity>> = emptyFlow()
        override fun observeProgressForItem(itemId: String): Flow<List<MovieProgressEntity>> = emptyFlow()
        override suspend fun findProgress(progressKey: String): MovieProgressEntity? = null
        override suspend fun upsertProgress(entity: MovieProgressEntity) {}
        override suspend fun deleteProgress(progressKey: String) {}
        override fun observeHistory(): Flow<List<MovieHistoryEntity>> = emptyFlow()
        override suspend fun deleteDuplicateHistory(itemId: String, season: Int, episode: Int) {}
        override suspend fun insertHistory(entity: MovieHistoryEntity) {}
        override suspend fun deleteHistoryItem(id: Long) {}
        override suspend fun clearHistory() {}
        override suspend fun findCachedDomain(sourceKey: String): MovieDomainCacheEntity? = null
        override suspend fun upsertCachedDomain(entity: MovieDomainCacheEntity) {}
        override fun observeOfflineVideos(): Flow<List<com.example.watchmovie.data.MovieOfflineVideoEntity>> = emptyFlow()
        override fun observeOfflineVideosForItem(itemId: String): Flow<List<com.example.watchmovie.data.MovieOfflineVideoEntity>> = emptyFlow()
        override suspend fun listOfflineVideosForItem(itemId: String): List<com.example.watchmovie.data.MovieOfflineVideoEntity> = emptyList()
        override suspend fun findOfflineVideo(offlineKey: String): com.example.watchmovie.data.MovieOfflineVideoEntity? = null
        override suspend fun listAllOfflineVideos(): List<com.example.watchmovie.data.MovieOfflineVideoEntity> = emptyList()
        override suspend fun upsertOfflineVideo(entity: com.example.watchmovie.data.MovieOfflineVideoEntity) {}
        override suspend fun deleteOfflineVideo(offlineKey: String) {}
        override suspend fun deleteOfflineVideosForItem(itemId: String) {}
        override suspend fun clearAllOfflineVideos() {}
    }

    private fun sampleEpisode(season: Int, episode: Int): WatchEpisode {
        val stream = WatchStreamSource(
            id = "s${season}e${episode}",
            label = "HD",
            url = "https://cdn.example.net/series/s${season}e${episode}.m3u8",
            kind = StreamKind.DIRECT_PLAYABLE
        )
        return WatchEpisode(
            id = "ep_s${season}e${episode}",
            seasonNumber = season,
            episodeNumber = episode,
            title = "Episode $episode",
            episodeUrl = "https://movielinkbd.tv/episode/s${season}e${episode}",
            streams = listOf(stream)
        )
    }

    private val seriesItem = WatchMediaItem(
        id = "series_1",
        title = "Sample Drama",
        detailUrl = "https://movielinkbd.tv/series/sample-drama",
        sourceHost = "movielinkbd.tv",
        mediaType = WatchMediaType.SERIES
    )

    private val multiEpisodeDetail = WatchMediaDetail(
        item = seriesItem,
        seasons = listOf(
            WatchSeason(1, "Season 1", listOf(sampleEpisode(1, 2), sampleEpisode(1, 1))),
            WatchSeason(2, "Season 2", listOf(sampleEpisode(2, 1)))
        )
    )

    private fun fakeSource(detailToReturn: WatchMediaDetail): MovieSource = object : MovieSource {
        override val sourceKey: String = "movielinkbd"
        override val entryUrl: String = "https://movielinkbd.com/"
        override suspend fun resolveDomain(forceRefresh: Boolean): DomainResolutionStatus = DomainResolutionStatus.Idle
        override suspend fun loadHomeCatalog(forceRefresh: Boolean): Result<WatchCatalogSnapshot> = Result.failure(UnsupportedOperationException())
        override suspend fun loadCategory(category: WatchCategory, page: Int): Result<List<WatchMediaItem>> = Result.success(emptyList())
        override suspend fun search(query: String, page: Int): Result<List<WatchMediaItem>> = Result.success(emptyList())
        override suspend fun fetchDetail(item: WatchMediaItem): Result<WatchMediaDetail> = Result.success(detailToReturn)
        override suspend fun resolvePlayableStream(candidates: List<WatchStreamSource>, pageReferer: String?): ResolvedMediaStream? = null
    }

    private fun newRepo(): WatchMovieRepository {
        val context = ApplicationProvider.getApplicationContext<Context>()
        return WatchMovieRepository(FakeDao(), WatchMoviePreferences(context))
    }

    @Test
    fun shouldShowEpisodeListBeforePlaybackMatchesEpisodeCountsAndResumeIntent() {
        val singleEpDetail = multiEpisodeDetail.copy(
            seasons = listOf(WatchSeason(1, "Season 1", listOf(sampleEpisode(1, 1))))
        )
        val movieDetail = WatchMediaDetail(
            item = seriesItem.copy(id = "movie_1", mediaType = WatchMediaType.MOVIE),
            seasons = emptyList()
        )
        assertEquals(3, countTotalEpisodes(multiEpisodeDetail.seasons))
        assertTrue(shouldShowEpisodeListBeforePlayback(multiEpisodeDetail))
        assertFalse(shouldShowEpisodeListBeforePlayback(multiEpisodeDetail, resumeSeasonNumber = 1, resumeEpisodeNumber = 2))
        assertFalse(shouldShowEpisodeListBeforePlayback(singleEpDetail))
        assertFalse(shouldShowEpisodeListBeforePlayback(movieDetail))
    }

    @Test
    fun selectingMultiEpisodeSeriesOpensDedicatedEpisodeListThenPlaysSelectedEpisodeAndSwitchesInPlace() = runTest {
        val vm = WatchMovieViewModel(newRepo(), fakeSource(multiEpisodeDetail))

        // 1. Selecting a multi-episode series must show the episode list (Detail) instead of auto-playing.
        vm.playFromCard(seriesItem)
        advanceUntilIdle()
        val detailRoute = vm.route.value
        assertTrue("Expected Detail route for multi-episode series, got $detailRoute", detailRoute is WatchMovieRoute.Detail)
        val storedSeasons = vm.detailState.value?.seasons.orEmpty()
        assertEquals(2, storedSeasons.size)
        // Seasons and episodes must be normalized in order.
        assertEquals(listOf(1, 2), storedSeasons[0].episodes.map { it.episodeNumber })

        // 2. Selecting Episode 2 starts playback directly with that episode.
        val s1 = storedSeasons[0]
        val ep2 = s1.episodes[1]
        vm.playItem(seriesItem, ep2.streams.first(), s1, ep2, storedSeasons)
        advanceUntilIdle()
        val playerRoute = vm.route.value as WatchMovieRoute.Player
        assertEquals(1, playerRoute.request.episode?.seasonNumber)
        assertEquals(2, playerRoute.request.episode?.episodeNumber)

        // 3. Selecting another episode in fullscreen switches directly in place.
        val s2 = storedSeasons[1]
        val s2ep1 = s2.episodes[0]
        assertTrue(vm.selectEpisodeFromPlayer(s2, s2ep1))
        advanceUntilIdle()
        val switchedRoute = vm.route.value as WatchMovieRoute.Player
        assertEquals(2, switchedRoute.request.episode?.seasonNumber)
        assertEquals(1, switchedRoute.request.episode?.episodeNumber)

        // 4. Back returns to the Episode Selection List first, then Home.
        assertTrue(vm.navigateBack())
        assertTrue(vm.route.value is WatchMovieRoute.Detail)
        assertTrue(vm.navigateBack())
        assertTrue(vm.route.value is WatchMovieRoute.Main)
    }

    @Test
    fun resumeFromProgressOpensSavedEpisodeDirectly() = runTest {
        val vm = WatchMovieViewModel(newRepo(), fakeSource(multiEpisodeDetail))
        val progress = MovieProgressEntity(
            progressKey = "series_1::s1e2",
            itemId = "series_1",
            title = "Sample Drama",
            episodeTitle = "Episode 2",
            seasonNumber = 1,
            episodeNumber = 2,
            posterUrl = "",
            episodeThumbUrl = "",
            detailUrl = seriesItem.detailUrl,
            episodeUrl = "",
            mediaType = "series",
            positionMs = 45_000L,
            durationMs = 1_200_000L,
            completed = false,
            lastStreamUrl = "",
            preferredAudioLang = "bn",
            preferredSubtitleLang = "",
            updatedAt = 1000L
        )
        vm.resumeFromProgress(progress)
        advanceUntilIdle()
        val playerRoute = vm.route.value as WatchMovieRoute.Player
        assertEquals(1, playerRoute.request.episode?.seasonNumber)
        assertEquals(2, playerRoute.request.episode?.episodeNumber)
    }

    @Test
    fun rootPlayerAndDetailMaintainContentKeyOrientationResetAndZeroEmDashes() {
        val root = generateSequence(File(".").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "app/build.gradle.kts").exists() }
            ?: error("Could not locate project root")

        val rootSrc = File(root, "app/src/main/java/com/example/watchmovie/ui/WatchMovieRoot.kt").readText()
        val playerSrc = File(root, "app/src/main/java/com/example/watchmovie/player/WatchPlayerScreen.kt").readText()
        val detailSrc = File(root, "app/src/main/java/com/example/watchmovie/ui/WatchMovieDetailScreen.kt").readText()
        val vmSrc = File(root, "app/src/main/java/com/example/watchmovie/ui/WatchMovieViewModel.kt").readText()

        assertTrue(rootSrc.contains("contentKey = { routeContentKey(it) }"))
        assertTrue(rootSrc.contains("""is WatchMovieRoute.Player -> "player""""))
        assertTrue(playerSrc.contains("watch_episode_switch_enter"))
        val loadIdx = playerSrc.indexOf("controller.load(request, autoPlay = true)")
        val orientIdx = playerSrc.indexOf("orientationHost.requestWatchMovieLandscape(\"watch_episode_switch_enter\")")
        assertTrue("Orientation reset must happen before controller.load", orientIdx in 0 until loadIdx)
        assertTrue(detailSrc.contains("!isMultiEpisodeSeries"))
        assertTrue(detailSrc.contains("Play \${firstEp.codeLabel}"))
        assertTrue(vmSrc.contains("shouldShowEpisodeListBeforePlayback"))

        assertTrue(playerSrc.contains("FLAG_KEEP_SCREEN_ON"))
        assertTrue(playerSrc.contains("clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)"))
        assertTrue(playerSrc.contains("shouldKeepScreenAwake"))
        assertTrue(playerSrc.contains("LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES"))
        assertTrue(playerSrc.contains("BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE"))
        assertTrue(playerSrc.contains("WindowInsetsCompat.Type.statusBars() or WindowInsetsCompat.Type.navigationBars()"))
        assertTrue(playerSrc.contains("OnWindowFocusChangeListener"))
        assertTrue(rootSrc.contains("if (isPlayerRoute) WindowInsets(0, 0, 0, 0)"))
        assertTrue(rootSrc.contains("if (isPlayerRoute) mod"))

        listOf(rootSrc, playerSrc, detailSrc, vmSrc).forEach { src ->
            assertFalse("Em dash found", src.contains('\u2014'))
        }
    }

    @Test
    fun keepScreenAwakeMatchesActivePlaybackStatesOnly() {
        assertTrue(com.example.watchmovie.player.shouldKeepScreenAwake(isPlaying = true, isBuffering = false, isRecovering = false, isSwitchingEpisode = false, isEnded = false, hasError = false))
        assertTrue(com.example.watchmovie.player.shouldKeepScreenAwake(isPlaying = false, isBuffering = true, isRecovering = false, isSwitchingEpisode = false, isEnded = false, hasError = false))
        assertTrue(com.example.watchmovie.player.shouldKeepScreenAwake(isPlaying = false, isBuffering = false, isRecovering = true, isSwitchingEpisode = false, isEnded = false, hasError = false))
        assertTrue(com.example.watchmovie.player.shouldKeepScreenAwake(isPlaying = false, isBuffering = false, isRecovering = false, isSwitchingEpisode = true, isEnded = false, hasError = false))

        assertFalse(com.example.watchmovie.player.shouldKeepScreenAwake(isPlaying = false, isBuffering = false, isRecovering = false, isSwitchingEpisode = false, isEnded = false, hasError = false))
        assertFalse(com.example.watchmovie.player.shouldKeepScreenAwake(isPlaying = true, isBuffering = false, isRecovering = false, isSwitchingEpisode = false, isEnded = true, hasError = false))
        assertFalse(com.example.watchmovie.player.shouldKeepScreenAwake(isPlaying = true, isBuffering = false, isRecovering = false, isSwitchingEpisode = false, isEnded = false, hasError = true))
    }
}
