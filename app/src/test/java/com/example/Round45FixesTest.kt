package com.example

import com.example.watchmovie.data.HlsPlaylistParseResult
import com.example.watchmovie.data.WatchOfflinePolicy
import com.example.watchmovie.model.WatchMediaItem
import com.example.watchmovie.model.WatchMediaType
import com.example.watchmovie.player.WatchPlayerController
import com.example.watchmovie.source.MovieLinkBdHtmlParser
import com.example.watchmovie.source.Pd2PayloadParser
import androidx.media3.common.MimeTypes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class Round45FixesTest {

    private fun readProjectFile(path: String): String {
        val f = File(path).takeIf { it.exists() } ?: File("../$path")
        assertTrue("Expected file to exist: $path", f.exists())
        return f.readText()
    }

    @Test
    fun versionIsBumpedTo1242Code45() {
        assertEquals(46, BuildConfig.VERSION_CODE)
        assertEquals("1.2.43", BuildConfig.VERSION_NAME)
        val gradle = readProjectFile("app/build.gradle.kts")
        assertTrue(gradle.contains("versionCode = 46"))
        assertTrue(gradle.contains("""versionName = "1.2.43""""))
        val flm = readProjectFile("app/src/main/java/com/example/data/FilterListManager.kt")
        assertTrue(flm.contains("LumaBrowser/1.2.43"))
    }

    @Test
    fun mediaPlaybackServicePromotesToForegroundOutsideMetadataSafeRun() {
        val src = readProjectFile("app/src/main/java/com/example/media/MediaPlaybackService.kt")
        assertTrue("onCreate must promote immediately", src.contains("promoteToForeground(MediaPlaybackBridge.mediaInfo.value, mediaSession)"))
        assertTrue("onStartCommand must promote via helper", src.contains("promoteToForeground(initialInfo, mediaSession)"))
        assertTrue("Must guard recycled artwork bitmaps", src.contains("artwork?.takeIf { !it.isRecycled }"))
        assertTrue("Must provide minimal notification fallback", src.contains("buildMinimalNotification(info)"))
        assertTrue("Must isolate MediaSession updates from startForeground", src.contains("updateMediaSessionState(info, session)"))
    }

    @Test
    fun pd2SingleEntryMovieIsNotForcedIntoSeries() {
        val html = """
            <script>
            window.__PD2 = {
              "title": "Solo Movie (2026)",
              "master": "https://cdn.example.org/solo/master.m3u8",
              "episodes": [
                {
                  "season": 1,
                  "number": 1,
                  "label": "Full Movie",
                  "master": "https://cdn.example.org/solo/full.m3u8"
                }
              ]
            };
            </script>
        """.trimIndent()
        val parsed = Pd2PayloadParser.parseFromHtml(html, "https://player.example.org/p/abc123")
        assertTrue(parsed != null)
        assertFalse("Single-entry PD2 payload should stay a movie", parsed!!.isSeries)
        assertTrue(parsed.seasons.isEmpty())
        assertTrue(parsed.movieStreams.isNotEmpty())
    }

    @Test
    fun detailParserIgnoresSidebarAndRelatedSeriesLinksAndKeepsMovieType() {
        val html = """
            <html>
            <body>
              <main>
                <h1>Awesome Standalone Film (2026)</h1>
                <p>A gripping standalone drama about an architect discovering hidden blueprints in Dhaka city.</p>
                <a href="https://cdn.example.org/awesome-film.m3u8">Watch HD</a>
              </main>
              <div class="related-posts">
                <div class="inner"><a href="https://movies.example.org/other-show-s01e01/">Other Show S01E01</a></div>
                <a href="https://movies.example.org/other-show-s01e02/">Other Show S01E02</a>
              </div>
              <aside id="sidebar">
                <a href="https://movies.example.org/random-drama-episode-1/">Random Drama Episode 1</a>
                <a href="https://movies.example.org/random-drama-episode-2/">Random Drama Episode 2</a>
              </aside>
            </body>
            </html>
        """.trimIndent()
        val base = WatchMediaItem(
            id = "id_awesome",
            title = "Awesome Standalone Film (2026)",
            detailUrl = "https://movies.example.org/awesome-standalone-film-2026/",
            sourceHost = "movies.example.org",
            mediaType = WatchMediaType.MOVIE
        )
        val detail = MovieLinkBdHtmlParser.parseDetailPage(html, base, "https://movies.example.org")
        assertEquals(WatchMediaType.MOVIE, detail.item.mediaType)
        assertTrue("Unrelated sidebar/related episodes must not attach to movie", detail.seasons.isEmpty())
        assertTrue("Main stream must still be extracted", detail.streams.any { it.url.contains("awesome-film.m3u8") })
    }

    @Test
    fun cardParserPrefersTitleAnchorOverBadgeLink() {
        val html = """
            <div class="movie-card">
              <a href="https://movies.example.org/category/action/" class="badge">Action</a>
              <a href="https://movies.example.org/real-movie-2026/" class="poster">
                <img src="https://movies.example.org/poster.jpg" alt="Real Movie" />
              </a>
              <a href="https://movies.example.org/real-movie-2026/" class="title">Real Movie (2026)</a>
            </div>
        """.trimIndent()
        val items = MovieLinkBdHtmlParser.parseListingItems(html, "https://movies.example.org")
        assertEquals(1, items.size)
        assertEquals("https://movies.example.org/real-movie-2026/", items.first().detailUrl)
        assertEquals("Real Movie (2026)", items.first().title)
    }

    @Test
    fun hlsParserComputesTotalDurationFromExtinf() {
        val playlist = """
            #EXTM3U
            #EXT-X-VERSION:3
            #EXT-X-TARGETDURATION:6
            #EXTINF:5.5,
            https://cdn.example.org/seg0.ts
            #EXTINF:6.25,
            https://cdn.example.org/seg1.ts
            #EXTINF:4.25,
            https://cdn.example.org/seg2.ts
            #EXT-X-ENDLIST
        """.trimIndent()
        val res = WatchOfflinePolicy.parseHlsPlaylist("https://cdn.example.org/index.m3u8", playlist)
        assertTrue(res is HlsPlaylistParseResult.MediaPlaylist)
        val media = res as HlsPlaylistParseResult.MediaPlaylist
        assertEquals(3, media.segments.size)
        assertEquals(16_000L, media.totalDurationMs)
    }

    @Test
    fun playerResolvesOfflineTsAndFmp4MimeTypes() {
        assertEquals(
            MimeTypes.VIDEO_MP2T,
            WatchPlayerController.resolveMimeType("file:///data/user/0/app/files/watch_offline/a.lumaoff", "TS")
        )
        assertEquals(
            MimeTypes.APPLICATION_MP4,
            WatchPlayerController.resolveMimeType("file:///data/user/0/app/files/watch_offline/b.lumaoff", "FMP4")
        )
        assertEquals(
            MimeTypes.VIDEO_MP2T,
            WatchPlayerController.resolveMimeType("https://cdn.example.org/seg.ts", "")
        )
    }

    @Test
    fun topDownloadBannerAndOfflineSeekingHooksAreWired() {
        val root = readProjectFile("app/src/main/java/com/example/watchmovie/ui/WatchMovieRoot.kt")
        assertTrue(root.contains("watch_download_top_banner"))
        assertTrue(root.contains("Alignment.TopCenter"))
        assertTrue(root.contains("watch_download_top_banner_view"))

        val vm = readProjectFile("app/src/main/java/com/example/watchmovie/ui/WatchMovieViewModel.kt")
        assertTrue(vm.contains("formatHint = offlineCopy.formatHint"))
        assertTrue(vm.contains("formatHint = entity.formatHint"))
        assertTrue(vm.contains("loadOfflineSubtitles"))
        assertTrue(vm.contains("fallbackDurationMs = offlineCopy.durationMs"))

        val controller = readProjectFile("app/src/main/java/com/example/watchmovie/player/WatchPlayerController.kt")
        assertTrue(controller.contains("setConstantBitrateSeekingEnabled(true)"))
        assertTrue(controller.contains("setConstantBitrateSeekingAlwaysEnabled(true)"))
        assertTrue(controller.contains("setExceedAudioConstraintsIfNecessary(true)"))
        assertTrue(controller.contains("effectiveDurationMs()"))
    }
}
