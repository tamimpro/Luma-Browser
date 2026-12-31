package com.example

import com.example.watchmovie.model.WatchMediaItem
import com.example.watchmovie.model.WatchMediaType
import com.example.watchmovie.source.MovieLinkBdHtmlParser
import com.example.watchmovie.source.Pd2PayloadParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Round46FixesTest {

    private fun readProjectFile(path: String): String {
        val f = File(path).takeIf { it.exists() } ?: File("../$path")
        assertTrue("Expected file to exist: $path", f.exists())
        return f.readText()
    }

    @Test
    fun versionIsBumpedTo1243Code46() {
        assertEquals(49, BuildConfig.VERSION_CODE)
        assertEquals("1.2.46", BuildConfig.VERSION_NAME)
        val gradle = readProjectFile("app/build.gradle.kts")
        assertTrue(gradle.contains("versionCode = 49"))
        assertTrue(gradle.contains("""versionName = "1.2.46""""))
        assertTrue(gradle.contains("""applicationId = "com.aistudio.lumabrowser.k7m2vx""""))
        val flm = readProjectFile("app/src/main/java/com/example/data/FilterListManager.kt")
        assertTrue(flm.contains("LumaBrowser/1.2.46"))
    }

    @Test
    fun pd2ParserMergesDuplicateSeasonEpisodeEntriesWithoutKeyCollisions() {
        val html = """
            <script>
            window.__PD2 = {
              "title": "Duplicate Ep Series (2026)",
              "episodes": [
                {
                  "season": 1,
                  "number": 1,
                  "label": "Episode 1",
                  "master": "https://cdn.example.org/s1e1/server1.m3u8",
                  "subs": [{"label": "English", "lang": "en", "url": "https://cdn.example.org/s1e1/en.vtt"}]
                },
                {
                  "season": 1,
                  "number": 1,
                  "label": "Pilot Extended",
                  "master": "https://cdn.example.org/s1e1/server2.m3u8",
                  "subs": [{"label": "Bangla", "lang": "bn", "url": "https://cdn.example.org/s1e1/bn.vtt"}]
                },
                {
                  "season": 1,
                  "number": 2,
                  "label": "Episode 2",
                  "mp4": "https://cdn.example.org/s1e2/video.mp4"
                }
              ]
            };
            </script>
        """.trimIndent()
        val parsed = Pd2PayloadParser.parseFromHtml(html, "https://player.example.org/p/series1")
        assertNotNull(parsed)
        assertTrue(parsed!!.isSeries)
        val eps = parsed.seasons.first().episodes
        assertEquals(2, eps.size)
        assertEquals("Episode IDs must be unique", eps.size, eps.map { it.id }.toSet().size)
        val ep1 = eps.first { it.episodeNumber == 1 }
        assertEquals("Pilot Extended", ep1.title)
        assertEquals(2, ep1.streams.size)
        assertEquals(2, ep1.subtitles.size)
    }

    @Test
    fun detailParserDeduplicatesRelatedItemsById() {
        val html = """
            <html>
            <body>
              <main>
                <h1>Main Feature (2026)</h1>
                <p>A compelling thriller set in a coastal city.</p>
                <a href="https://cdn.example.org/main-feature.m3u8">Play HD</a>
              </main>
              <div class="related-posts">
                <div class="movie-card">
                  <a href="https://movies.example.org/dup-item-2026/">Dup Item (2026)</a>
                </div>
                <div class="movie-card">
                  <a href="https://movies.example.org/dup-item-2026/">Dup Item (2026)</a>
                </div>
                <div class="movie-card">
                  <a href="https://movies.example.org/other-item-2026/">Other Item (2026)</a>
                </div>
              </div>
            </body>
            </html>
        """.trimIndent()
        val base = WatchMediaItem(
            id = "id_main",
            title = "Main Feature (2026)",
            detailUrl = "https://movies.example.org/main-feature-2026/",
            sourceHost = "movies.example.org",
            mediaType = WatchMediaType.MOVIE
        )
        val detail = MovieLinkBdHtmlParser.parseDetailPage(html, base, "https://movies.example.org")
        val ids = detail.relatedItems.map { it.id }
        assertEquals("Related item IDs must be unique", ids.size, ids.toSet().size)
    }

    @Test
    fun watchMovieDetailCrashAndRetryHardeningIsWired() {
        val vm = readProjectFile("app/src/main/java/com/example/watchmovie/ui/WatchMovieViewModel.kt")
        assertTrue(vm.contains("fun retryDetail(item: WatchMediaItem)"))
        assertTrue(vm.contains("private fun loadDetail(item: WatchMediaItem)"))
        assertTrue(vm.contains("catch (ce: CancellationException)"))

        val source = readProjectFile("app/src/main/java/com/example/watchmovie/source/MovieLinkBdSource.kt")
        assertTrue(source.contains("Could not parse details for this title."))
        assertTrue(source.contains("val enrichedDetail = try {"))

        val screen = readProjectFile("app/src/main/java/com/example/watchmovie/ui/WatchMovieDetailScreen.kt")
        assertTrue(screen.contains("activeSeason.episodes.distinctBy { it.id }"))
        assertTrue(screen.contains("detail.relatedItems.distinctBy { it.id }"))
        assertTrue(screen.contains("watch_detail_error_card"))
        assertTrue(screen.contains("watch_detail_retry_button"))
        assertTrue(screen.contains("onRetryDetail: () -> Unit = {}"))

        val root = readProjectFile("app/src/main/java/com/example/watchmovie/ui/WatchMovieRoot.kt")
        assertTrue(root.contains("onRetryDetail = { watchViewModel.retryDetail(current.item) }"))
    }

    @Test
    fun youtubeAndMusicAdBlockingAndSmoothnessUpgradesPreserveZeroTimerRules() {
        val bg = readProjectFile("app/src/main/assets/extensions/luma_helper/background.js")
        assertTrue(bg.contains("static.doubleclick.net"))
        assertTrue(bg.contains("stats.g.doubleclick.net"))
        assertTrue(bg.contains("ade.googlesyndication.com"))
        assertTrue(bg.contains("""\/api\/stats\/atr"""))
        assertTrue(bg.contains("""\/ad_data_204"""))
        assertTrue(bg.contains("""\/youtubei\/v1\/ad_"""))
        assertTrue(bg.contains("""\/adunit"""))
        assertTrue(bg.contains("get_queue|updated_metadata|feedback"))

        val js = readProjectFile("app/src/main/assets/extensions/luma_helper/youtube_clean.js")
        assertTrue(js.contains("ytmusic-player-bar-ad"))
        assertTrue(js.contains("ytmusic-ad-slot-renderer"))
        assertTrue(js.contains("ytmusic-you-there-renderer"))
        assertTrue(js.contains("ytd-rich-item-renderer:has(ytd-ad-slot-renderer)"))
        assertTrue(js.contains("ytm-rich-item-renderer:has(ytm-ad-slot-renderer)"))
        assertTrue(js.contains(".ytp-ad-survey"))
        assertTrue(js.contains("-webkit-tap-highlight-color: transparent;"))
        assertTrue(js.contains("scrollbar-width: none;"))
        assertTrue(js.contains("luma-ytimg-preconnect"))
        assertTrue(js.contains("luma-lh3-preconnect"))
        assertTrue(js.contains("if (!bar || !bar.querySelector || doc.hidden) return;"))
        assertTrue(js.contains("[class*='ytp-skip-ad']"))

        // Strict zero-timer / zero-observer / zero-isPremium invariants.
        assertFalse(js.contains("setTimeout"))
        assertFalse(js.contains("setInterval"))
        assertFalse(js.contains("MutationObserver"))
        assertFalse(js.contains("isPremium"))
        assertFalse(js.contains("hasPremium"))
    }

    @Test
    fun round46ModifiedFilesContainNoEmDashes() {
        val files = listOf(
            "app/src/main/java/com/example/watchmovie/source/Pd2PayloadParser.kt",
            "app/src/main/java/com/example/watchmovie/source/MovieLinkBdHtmlParser.kt",
            "app/src/main/java/com/example/watchmovie/source/MovieLinkBdSource.kt",
            "app/src/main/java/com/example/watchmovie/ui/WatchMovieViewModel.kt",
            "app/src/main/java/com/example/watchmovie/ui/WatchMovieDetailScreen.kt",
            "app/src/main/java/com/example/watchmovie/ui/WatchMovieRoot.kt",
            "app/src/main/assets/extensions/luma_helper/background.js",
            "app/src/main/assets/extensions/luma_helper/youtube_clean.js",
            "app/src/test/java/com/example/Round46FixesTest.kt"
        )
        files.forEach { path ->
            assertFalse("Unexpected em dash in $path", readProjectFile(path).contains('\u2014'))
        }
    }
}
