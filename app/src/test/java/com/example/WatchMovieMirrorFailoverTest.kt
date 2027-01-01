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
import com.example.watchmovie.source.HttpFetchResult
import com.example.watchmovie.source.MovieLinkBdDomainResolver
import com.example.watchmovie.source.MovieLinkBdSource
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.util.concurrent.atomic.AtomicLong

@RunWith(RobolectricTestRunner::class)
class WatchMovieMirrorFailoverTest {

    private val libraryHtml = """
        <html><body>
          <div class="movie-card">
            <a href="/movie/mKs_alpha123456"><img src="https://img.example.net/a.jpg" alt="Alpha" />Alpha (2026)</a>
          </div>
          <div class="movie-card">
            <a href="/movie/mKs_beta7890123"><img src="https://img.example.net/b.jpg" alt="Beta" />Beta (2026)</a>
          </div>
        </body></html>
    """.trimIndent()

    private class FakeWatchMovieDao : WatchMovieDao {
        var cachedDomain: MovieDomainCacheEntity? = null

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
        override suspend fun findCachedDomain(sourceKey: String): MovieDomainCacheEntity? = cachedDomain
        override suspend fun upsertCachedDomain(entity: MovieDomainCacheEntity) {
            cachedDomain = entity
        }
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

    private fun newRepository(dao: FakeWatchMovieDao = FakeWatchMovieDao()): WatchMovieRepository {
        val context = ApplicationProvider.getApplicationContext<Context>()
        return WatchMovieRepository(dao, WatchMoviePreferences(context))
    }

    @Test
    fun mirrorConstantsMatchRequestedServers() {
        assertEquals("https://swr3u5.movielinkbd.cx/", MovieLinkBdDomainResolver.PRIMARY_MIRROR_URL)
        assertEquals("https://movielinkbd.tv/", MovieLinkBdDomainResolver.SECONDARY_MIRROR_URL)
        assertEquals(
            listOf("https://swr3u5.movielinkbd.cx/", "https://movielinkbd.tv/"),
            MovieLinkBdDomainResolver.DEFAULT_MIRROR_URLS
        )
        assertEquals(MovieLinkBdDomainResolver.PRIMARY_MIRROR_URL, MovieLinkBdDomainResolver.KNOWN_ACTIVE_FALLBACK_URL)
    }

    @Test
    fun resolverPicksFastestRespondingMirrorInParallel() {
        val resolver = MovieLinkBdDomainResolver(
            fallbackCatalogUrls = MovieLinkBdDomainResolver.DEFAULT_MIRROR_URLS,
            preferFastestMirrorFirst = true,
            httpFetcher = { url ->
                when (url) {
                    MovieLinkBdDomainResolver.PRIMARY_MIRROR_URL -> {
                        Thread.sleep(280L)
                        HttpFetchResult(200, url, null, "text/html", libraryHtml)
                    }
                    MovieLinkBdDomainResolver.SECONDARY_MIRROR_URL -> {
                        Thread.sleep(20L)
                        HttpFetchResult(200, url, null, "text/html", libraryHtml)
                    }
                    else -> throw RuntimeException("Should not hit $url when fast mirror succeeded")
                }
            },
            publicAddressChecker = { true }
        )

        val resolved = resolver.resolve(nowMs = 5_000L)
        assertTrue(resolved is DomainResolutionStatus.Resolved)
        assertEquals(
            MovieLinkBdDomainResolver.SECONDARY_MIRROR_URL,
            (resolved as DomainResolutionStatus.Resolved).baseUrl
        )
        assertNotNull(resolver.lastMeasuredLatencyMs(MovieLinkBdDomainResolver.SECONDARY_MIRROR_URL))
    }

    @Test
    fun resolverFallsBackAutomaticallyToSecondaryWhenPrimaryFailsOrChallenges() {
        val failingPrimaryResolver = MovieLinkBdDomainResolver(
            fallbackCatalogUrls = MovieLinkBdDomainResolver.DEFAULT_MIRROR_URLS,
            preferFastestMirrorFirst = true,
            httpFetcher = { url ->
                when (url) {
                    MovieLinkBdDomainResolver.PRIMARY_MIRROR_URL -> throw RuntimeException("timeout")
                    MovieLinkBdDomainResolver.SECONDARY_MIRROR_URL ->
                        HttpFetchResult(200, url, null, "text/html", libraryHtml)
                    else -> error("Unexpected url $url")
                }
            },
            publicAddressChecker = { true }
        )
        val res1 = failingPrimaryResolver.resolve(nowMs = 1_000L) as DomainResolutionStatus.Resolved
        assertEquals(MovieLinkBdDomainResolver.SECONDARY_MIRROR_URL, res1.baseUrl)

        val challengedPrimaryResolver = MovieLinkBdDomainResolver(
            fallbackCatalogUrls = MovieLinkBdDomainResolver.DEFAULT_MIRROR_URLS,
            preferFastestMirrorFirst = true,
            httpFetcher = { url ->
                when (url) {
                    MovieLinkBdDomainResolver.PRIMARY_MIRROR_URL ->
                        HttpFetchResult(403, url, null, "text/html", "<title>Just a moment...</title><div class=\"cf-chl-opt\"></div>")
                    MovieLinkBdDomainResolver.SECONDARY_MIRROR_URL ->
                        HttpFetchResult(200, url, null, "text/html", libraryHtml)
                    else -> error("Unexpected url $url")
                }
            },
            publicAddressChecker = { true }
        )
        val res2 = challengedPrimaryResolver.resolve(nowMs = 2_000L) as DomainResolutionStatus.Resolved
        assertEquals(MovieLinkBdDomainResolver.SECONDARY_MIRROR_URL, res2.baseUrl)
    }

    @Test
    fun resolverFallsBackToPrimaryWhenSecondaryFails() {
        val resolver = MovieLinkBdDomainResolver(
            fallbackCatalogUrls = MovieLinkBdDomainResolver.DEFAULT_MIRROR_URLS,
            preferFastestMirrorFirst = true,
            httpFetcher = { url ->
                when (url) {
                    MovieLinkBdDomainResolver.PRIMARY_MIRROR_URL ->
                        HttpFetchResult(200, url, null, "text/html", libraryHtml)
                    MovieLinkBdDomainResolver.SECONDARY_MIRROR_URL ->
                        HttpFetchResult(503, url, null, "text/html", "")
                    else -> error("Unexpected url $url")
                }
            },
            publicAddressChecker = { true }
        )
        val res = resolver.resolve(nowMs = 3_000L) as DomainResolutionStatus.Resolved
        assertEquals(MovieLinkBdDomainResolver.PRIMARY_MIRROR_URL, res.baseUrl)
    }

    @Test
    fun sourceRewritesFailingMirrorRequestsPromotesHealthyMirrorAndRespectsCooldown() = runBlocking {
        val dao = FakeWatchMovieDao()
        val now = AtomicLong(10_000L)
        val calls = mutableListOf<String>()
        var primaryUp = false

        val fetcher: (String) -> HttpFetchResult = { url ->
            calls.add(url)
            when {
                url.startsWith(MovieLinkBdDomainResolver.PRIMARY_MIRROR_URL) -> {
                    if (primaryUp) {
                        HttpFetchResult(200, url, null, "text/html", libraryHtml)
                    } else {
                        HttpFetchResult(502, url, null, "text/html", "")
                    }
                }
                url.startsWith(MovieLinkBdDomainResolver.SECONDARY_MIRROR_URL) -> {
                    HttpFetchResult(200, url, null, "text/html", libraryHtml)
                }
                else -> error("Unexpected url $url")
            }
        }

        val source = MovieLinkBdSource(
            repository = newRepository(dao),
            resolver = MovieLinkBdDomainResolver(
                fallbackCatalogUrls = MovieLinkBdDomainResolver.DEFAULT_MIRROR_URLS,
                preferFastestMirrorFirst = true,
                httpFetcher = fetcher,
                publicAddressChecker = { true }
            ),
            httpFetcher = fetcher,
            mirrorUrls = MovieLinkBdDomainResolver.DEFAULT_MIRROR_URLS,
            publicAddressChecker = { true },
            clockMs = { now.get() }
        )

        // First detail fetch on primary fails and seamlessly rewrites to secondary (exact path & query).
        val firstResult = source.fetchHtmlWithMirrorFailover("https://swr3u5.movielinkbd.cx/movie/abc?lang=bn")
        assertNotNull(firstResult)
        assertEquals("https://movielinkbd.tv/movie/abc?lang=bn", firstResult!!.first)
        assertEquals(
            listOf(
                "https://swr3u5.movielinkbd.cx/movie/abc?lang=bn",
                "https://movielinkbd.tv/movie/abc?lang=bn"
            ),
            calls
        )
        assertEquals(
            MovieLinkBdDomainResolver.SECONDARY_MIRROR_URL,
            (source.currentResolution() as DomainResolutionStatus.Resolved).baseUrl
        )
        assertEquals(MovieLinkBdDomainResolver.SECONDARY_MIRROR_URL, dao.cachedDomain?.resolvedBaseUrl)

        // While primary is in cooldown, next request skips primary completely and goes straight to secondary.
        calls.clear()
        now.addAndGet(5_000L)
        val secondResult = source.fetchHtmlWithMirrorFailover("https://swr3u5.movielinkbd.cx/movie/xyz")
        assertNotNull(secondResult)
        assertEquals("https://movielinkbd.tv/movie/xyz", secondResult!!.first)
        assertEquals(listOf("https://movielinkbd.tv/movie/xyz"), calls)

        // After cooldown expires and primary recovers, requesting primary succeeds again.
        calls.clear()
        primaryUp = true
        now.addAndGet(MovieLinkBdSource.MIRROR_COOLDOWN_MS + 1_000L)
        val recoveredResult = source.fetchHtmlWithMirrorFailover("https://swr3u5.movielinkbd.cx/movie/xyz")
        assertNotNull(recoveredResult)
        assertEquals("https://swr3u5.movielinkbd.cx/movie/xyz", recoveredResult!!.first)
        assertEquals(listOf("https://swr3u5.movielinkbd.cx/movie/xyz"), calls)

        // Third-party URLs are never rewritten to MovieLinkBD mirrors.
        assertEquals(
            listOf("https://cdn.example.net/video/master.m3u8"),
            source.buildFailoverUrlsFor("https://cdn.example.net/video/master.m3u8")
        )
    }

    @Test
    fun bridgeScorerPrefersMovielinkbdTvAsWellAsCx() {
        val resolver = MovieLinkBdDomainResolver(publicAddressChecker = { true })
        val html = """
            <html><body>
              <a href="https://t.me/movielink">Join Telegram</a>
              <a href="https://movielinkbd.tv/">Visit MovieLinkBD</a>
            </body></html>
        """.trimIndent()
        assertEquals(
            "https://movielinkbd.tv/",
            resolver.extractNextRedirectFromHtml("https://movielinkbd.com/", html)
        )
    }

    @Test
    fun modifiedWatchMovieFilesHaveZeroEmDashes() {
        val root = generateSequence(File(".").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "app/build.gradle.kts").exists() }
            ?: error("Could not locate project root")
        listOf(
            "app/src/main/java/com/example/watchmovie/source/MovieLinkBdDomainResolver.kt",
            "app/src/main/java/com/example/watchmovie/source/MovieLinkBdSource.kt",
            "app/src/test/java/com/example/WatchMovieMirrorFailoverTest.kt"
        ).forEach { rel ->
            assertFalse("Em dash found in $rel", File(root, rel).readText().contains('\u2014'))
        }
    }
}
