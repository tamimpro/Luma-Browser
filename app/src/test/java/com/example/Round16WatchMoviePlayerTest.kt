package com.example

import com.example.watchmovie.data.WatchMoviePrefsState
import com.example.watchmovie.model.StreamKind
import com.example.watchmovie.model.WatchEpisode
import com.example.watchmovie.model.WatchMediaDetail
import com.example.watchmovie.model.WatchMediaItem
import com.example.watchmovie.model.WatchMediaType
import com.example.watchmovie.model.WatchSeason
import com.example.watchmovie.model.WatchStreamSource
import com.example.watchmovie.ui.InitialPlaybackTarget
import com.example.watchmovie.ui.findFirstDirectStream
import com.example.watchmovie.ui.resolveAdjacentEpisode
import com.example.watchmovie.ui.selectInitialPlaybackTarget
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Round16WatchMoviePlayerTest {

    private fun projectRoot(): File {
        var dir = File(".").absoluteFile
        repeat(4) {
            if (File(dir, "app/build.gradle.kts").exists()) return dir
            dir = dir.parentFile ?: return dir
        }
        return File(".").absoluteFile
    }

    private fun sampleMovieItem() = WatchMediaItem(
        id = "mv_1",
        title = "Test Movie",
        detailUrl = "https://movielinkbd.com/test-movie/",
        sourceHost = "movielinkbd.com",
        mediaType = WatchMediaType.MOVIE
    )

    private fun sampleSeriesItem() = WatchMediaItem(
        id = "sr_1",
        title = "Test Series",
        detailUrl = "https://movielinkbd.com/test-series/",
        sourceHost = "movielinkbd.com",
        mediaType = WatchMediaType.SERIES
    )

    @Test
    fun `movie card tap selects first safe HTTPS direct stream`() {
        val hostLink = WatchStreamSource(
            id = "h1",
            label = "Host Page",
            url = "https://example.org/watch/1",
            kind = StreamKind.WEB_HOST_PAGE
        )
        val unsafeStream = WatchStreamSource(
            id = "u1",
            label = "HTTP Stream",
            url = "http://cdn.example.org/movie.mp4",
            kind = StreamKind.DIRECT_PLAYABLE
        )
        val loopbackStream = WatchStreamSource(
            id = "l1",
            label = "Loopback Stream",
            url = "https://127.0.0.1/movie.mp4",
            kind = StreamKind.DIRECT_PLAYABLE
        )
        val directStream = WatchStreamSource(
            id = "d1",
            label = "1080p HLS",
            url = "https://cdn.example.org/movie/master.m3u8",
            kind = StreamKind.DIRECT_PLAYABLE
        )
        val detail = WatchMediaDetail(
            item = sampleMovieItem(),
            streams = listOf(hostLink, unsafeStream, loopbackStream, directStream)
        )

        val target = selectInitialPlaybackTarget(detail)
        assertTrue(target is InitialPlaybackTarget.Movie)
        assertEquals(directStream, (target as InitialPlaybackTarget.Movie).stream)
    }

    @Test
    fun `series card tap selects 1st episode even when seasons and episodes are unsorted`() {
        val ep2 = WatchEpisode(
            id = "ep_s1_e2",
            seasonNumber = 1,
            episodeNumber = 2,
            title = "Second",
            streams = listOf(
                WatchStreamSource("s1e2", "HLS", "https://cdn.example.org/s1e2.m3u8", StreamKind.DIRECT_PLAYABLE)
            )
        )
        val ep1 = WatchEpisode(
            id = "ep_s1_e1",
            seasonNumber = 1,
            episodeNumber = 1,
            title = "Pilot",
            streams = listOf(
                WatchStreamSource("s1e1", "HLS", "https://cdn.example.org/s1e1.m3u8", StreamKind.DIRECT_PLAYABLE)
            )
        )
        val s2ep1 = WatchEpisode(
            id = "ep_s2_e1",
            seasonNumber = 2,
            episodeNumber = 1,
            title = "Premiere",
            streams = listOf(
                WatchStreamSource("s2e1", "HLS", "https://cdn.example.org/s2e1.m3u8", StreamKind.DIRECT_PLAYABLE)
            )
        )
        val detail = WatchMediaDetail(
            item = sampleSeriesItem(),
            seasons = listOf(
                WatchSeason(seasonNumber = 2, episodes = listOf(s2ep1)),
                WatchSeason(seasonNumber = 1, episodes = listOf(ep2, ep1))
            )
        )

        val target = selectInitialPlaybackTarget(detail)
        assertTrue(target is InitialPlaybackTarget.SeriesEpisode)
        val chosen = target as InitialPlaybackTarget.SeriesEpisode
        assertEquals(1, chosen.season.seasonNumber)
        assertEquals(1, chosen.episode.episodeNumber)
        assertEquals("https://cdn.example.org/s1e1.m3u8", chosen.stream.url)
        assertEquals(2, chosen.allSeasons.size)
        assertEquals(listOf(1, 2), chosen.allSeasons[0].episodes.map { it.episodeNumber })
        assertEquals(listOf(2), chosen.allSeasons.drop(1).map { it.seasonNumber })
    }

    @Test
    fun `movie or series with only external host links falls back to detail honestly`() {
        val movieDetail = WatchMediaDetail(
            item = sampleMovieItem(),
            streams = listOf(
                WatchStreamSource("h1", "Download Host", "https://example.org/file/123", StreamKind.WEB_HOST_PAGE)
            )
        )
        assertTrue(selectInitialPlaybackTarget(movieDetail) is InitialPlaybackTarget.FallbackToDetail)

        val seriesDetail = WatchMediaDetail(
            item = sampleSeriesItem(),
            seasons = listOf(
                WatchSeason(
                    seasonNumber = 1,
                    episodes = listOf(
                        WatchEpisode(
                            id = "ep1",
                            seasonNumber = 1,
                            episodeNumber = 1,
                            title = "Ep 1",
                            streams = listOf(
                                WatchStreamSource("eh1", "Host", "https://example.org/ep1", StreamKind.WEB_HOST_PAGE)
                            )
                        )
                    )
                )
            )
        )
        val seriesTarget = selectInitialPlaybackTarget(seriesDetail)
        assertTrue(seriesTarget is InitialPlaybackTarget.FallbackToDetail)
        assertTrue((seriesTarget as InitialPlaybackTarget.FallbackToDetail).reason.contains("S1:E1"))
    }

    @Test
    fun `resolveAdjacentEpisode navigates seamlessly across episodes and seasons`() {
        val s1e1 = WatchEpisode("s1e1", 1, 1, "E1")
        val s1e2 = WatchEpisode("s1e2", 1, 2, "E2")
        val s2e1 = WatchEpisode("s2e1", 2, 1, "S2E1")
        val seasons = listOf(
            WatchSeason(2, episodes = listOf(s2e1)),
            WatchSeason(1, episodes = listOf(s1e2, s1e1))
        )

        val nextFromE1 = resolveAdjacentEpisode(seasons, s1e1, +1)
        assertNotNull(nextFromE1)
        assertEquals(s1e2, nextFromE1!!.second)

        val nextFromS1E2 = resolveAdjacentEpisode(seasons, s1e2, +1)
        assertNotNull(nextFromS1E2)
        assertEquals(2, nextFromS1E2!!.first.seasonNumber)
        assertEquals(s2e1, nextFromS1E2.second)

        val prevFromS2E1 = resolveAdjacentEpisode(seasons, s2e1, -1)
        assertNotNull(prevFromS2E1)
        assertEquals(1, prevFromS2E1!!.first.seasonNumber)
        assertEquals(s1e2, prevFromS2E1.second)

        assertNull(resolveAdjacentEpisode(seasons, s1e1, -1))
        assertNull(resolveAdjacentEpisode(seasons, s2e1, +1))
    }

    @Test
    fun `findFirstDirectStream rejects javascript data file and intent urls`() {
        val bad = listOf(
            WatchStreamSource("1", "js", "javascript:alert(1)", StreamKind.DIRECT_PLAYABLE),
            WatchStreamSource("2", "data", "data:video/mp4;base64,AAAA", StreamKind.DIRECT_PLAYABLE),
            WatchStreamSource("3", "file", "file:///sdcard/movie.mp4", StreamKind.DIRECT_PLAYABLE),
            WatchStreamSource("4", "intent", "intent://example.org/v.mp4", StreamKind.DIRECT_PLAYABLE)
        )
        assertNull(findFirstDirectStream(bad))
    }

    @Test
    fun `autoplay next episode is enabled by default`() {
        assertTrue(WatchMoviePrefsState().autoplayNextEpisode)
    }

    @Test
    fun `watch movie screens wire instant play, episodes drawer, no em dashes, and version 1_1_16`() {
        val root = projectRoot()
        val playerSource = File(root, "app/src/main/java/com/example/watchmovie/player/WatchPlayerScreen.kt").readText()
        val controllerSource = File(root, "app/src/main/java/com/example/watchmovie/player/WatchPlayerController.kt").readText()
        val rootSource = File(root, "app/src/main/java/com/example/watchmovie/ui/WatchMovieRoot.kt").readText()
        val catalogSource = File(root, "app/src/main/java/com/example/watchmovie/ui/WatchMovieCatalogScreen.kt").readText()
        val vmSource = File(root, "app/src/main/java/com/example/watchmovie/ui/WatchMovieViewModel.kt").readText()

        assertTrue(playerSource.contains("PlayerSheet.EPISODES"))
        assertTrue(playerSource.contains("watch_player_episodes_button"))
        assertTrue(playerSource.contains("PlayerEpisodesSheetContent"))
        assertTrue(playerSource.contains("watch_player_autoplay_switch"))
        assertTrue(playerSource.contains("Audio (\$multiAudioCount)"))

        assertTrue(controllerSource.contains("setPreferredAudioLanguages"))
        assertTrue(controllerSource.contains("selectAudioTrack"))

        assertTrue(rootSource.contains("watchViewModel.playFromCard"))
        assertTrue(rootSource.contains("watchViewModel.resumeFromProgress"))
        assertTrue(rootSource.contains("watchViewModel.selectEpisodeFromPlayer"))
        assertTrue(rootSource.contains("watch_resolving_playback_overlay"))

        assertTrue(catalogSource.contains("onOpenDetail(movie)"))
        assertTrue(catalogSource.contains("onResumeProgress(entry)"))

        listOf(playerSource, controllerSource, rootSource, catalogSource, vmSource).forEach { src ->
            assertFalse("Unexpected em dash found in source", src.contains("\u2014"))
        }

        assertEquals("com.aistudio.lumabrowser.k7m2vx", BuildConfig.APPLICATION_ID)
        assertEquals(47, BuildConfig.VERSION_CODE)
        assertEquals("1.2.44", BuildConfig.VERSION_NAME)
    }
}
