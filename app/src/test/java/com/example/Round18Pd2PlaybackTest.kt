package com.example

import androidx.media3.common.MimeTypes
import com.example.watchmovie.model.StreamKind
import com.example.watchmovie.model.WatchStreamSource
import com.example.watchmovie.player.WatchPlayerController
import com.example.watchmovie.source.MediaProbeResult
import com.example.watchmovie.source.Pd2PayloadParser
import com.example.watchmovie.source.StreamLinkResolver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class Round18Pd2PlaybackTest {

    @Test
    fun findPlayerIframeUrl_resolvesRelativeAndRejectsInsecure() {
        val baseUrl = "https://mirror.example.org/movie/abc123"
        val html = """
            <html><body>
              <iframe src="/p/token_XYZ_123" allowfullscreen></iframe>
            </body></html>
        """.trimIndent()
        assertEquals(
            "https://mirror.example.org/p/token_XYZ_123",
            Pd2PayloadParser.findPlayerIframeUrl(html, baseUrl)
        )

        val insecureHtml = """<iframe src="javascript:alert(1)"></iframe>"""
        assertNull(Pd2PayloadParser.findPlayerIframeUrl(insecureHtml, baseUrl))
    }

    @Test
    fun parseFromHtml_movieExtractsExtensionlessHlsAndNestedMp4Fallback() {
        val playerUrl = "https://mirror.example.org/p/movie_token"
        val html = """
            <!doctype html><html><head><script>
            window.__PD2 = {
              "master": "https://cdn-hls.example.net/m/abc123token",
              "notready": 0,
              "title": "Sample \"Action\" {Cut}",
              "year": "2026",
              "langs": "Dual [Hindi-English]",
              "subs": [
                {"label": "English", "lang": "en", "url": "https://cdn-sub.example.net/en.vtt"}
              ],
              "audio": [],
              "mp4": "",
              "episodes": [
                {
                  "label": "Movie",
                  "number": 0,
                  "num_end": 0,
                  "season": 0,
                  "master": "https://cdn-hls.example.net/m/abc123token",
                  "mp4": "https://cdn-mp4.example.net/p/xyz789token",
                  "audio": [],
                  "subs": []
                }
              ]
            };
            </script></head><body></body></html>
        """.trimIndent()

        val parsed = Pd2PayloadParser.parseFromHtml(html, playerUrl)
        assertNotNull(parsed)
        parsed!!
        assertFalse(parsed.notReady)
        assertFalse(parsed.isSeries)
        assertEquals(2, parsed.movieStreams.size)

        val hls = parsed.movieStreams[0]
        val mp4 = parsed.movieStreams[1]
        assertEquals(StreamKind.DIRECT_PLAYABLE, hls.kind)
        assertEquals("HLS", hls.formatHint)
        assertEquals("https://cdn-hls.example.net/m/abc123token", hls.url)
        assertEquals(playerUrl, hls.headers["Referer"])
        assertEquals("https://mirror.example.org", hls.headers["Origin"])

        assertEquals(StreamKind.DIRECT_PLAYABLE, mp4.kind)
        assertEquals("MP4", mp4.formatHint)
        assertEquals("https://cdn-mp4.example.net/p/xyz789token", mp4.url)
        assertEquals(1, parsed.subtitles.size)
        assertEquals("en", parsed.subtitles.first().language)
    }

    @Test
    fun parseFromHtml_seriesMapsZeroSeasonToOneAndPreservesAllEpisodes() {
        val playerUrl = "https://mirror.example.org/p/series_token"
        val html = """
            <script>
            window.__PD2 = {
              "master": "https://cdn-hls.example.net/m/ep1",
              "notready": 0,
              "title": "Bangla Drama Series",
              "langs": "Bangla Dubbed",
              "subs": [],
              "mp4": "",
              "episodes": [
                {"label": "Episode 1", "number": 1, "season": 0, "master": "https://cdn-hls.example.net/m/ep1", "mp4": "https://cdn-mp4.example.net/p/ep1", "audio": [], "subs": []},
                {"label": "Episode 2", "number": 2, "season": 0, "master": "https://cdn-hls.example.net/m/ep2", "mp4": "https://cdn-mp4.example.net/p/ep2", "audio": [], "subs": []},
                {"label": "Episode 3", "number": 3, "season": 0, "master": "https://cdn-hls.example.net/m/ep3", "mp4": "https://cdn-mp4.example.net/p/ep3", "audio": [], "subs": []}
              ]
            };
            </script>
        """.trimIndent()

        val parsed = Pd2PayloadParser.parseFromHtml(html, playerUrl)
        assertNotNull(parsed)
        parsed!!
        assertTrue(parsed.isSeries)
        assertEquals(1, parsed.seasons.size)
        val s1 = parsed.seasons.first()
        assertEquals(1, s1.seasonNumber)
        assertEquals(3, s1.episodes.size)
        assertEquals("S1:E1", s1.episodes[0].codeLabel)
        assertEquals("S1:E3", s1.episodes[2].codeLabel)
        assertEquals("HLS", s1.episodes[1].streams[0].formatHint)
        assertEquals("MP4", s1.episodes[1].streams[1].formatHint)
        assertEquals("https://cdn-hls.example.net/m/ep2", s1.episodes[1].streams[0].url)
        assertEquals("https://cdn-mp4.example.net/p/ep2", s1.episodes[1].streams[1].url)
    }

    @Test
    fun parseFromHtml_respectsNotReadyFlag() {
        val html = """<script>window.__PD2 = {"notready": 1, "title": "Processing", "episodes": []};</script>"""
        val parsed = Pd2PayloadParser.parseFromHtml(html, "https://mirror.example.org/p/pending")
        assertNotNull(parsed)
        assertTrue(parsed!!.notReady)
        assertTrue(parsed.movieStreams.isEmpty())
        assertTrue(parsed.seasons.isEmpty())
    }

    @Test
    fun streamLinkResolver_detectsDisguisedImageJpegHlsAndExtractsPd2() {
        val resolver = StreamLinkResolver(
            probeFetcher = { url, _ ->
                when {
                    url.contains("/p/tok") -> MediaProbeResult(
                        statusCode = 200,
                        finalUrl = url,
                        locationHeader = null,
                        contentType = "text/html; charset=utf-8",
                        contentDisposition = "",
                        body = """
                            <script>
                            window.__PD2 = {
                              "master": "https://cdn-hls.example.net/m/live1",
                              "notready": 0,
                              "mp4": "",
                              "subs": [],
                              "episodes": [
                                {"label": "Movie", "number": 0, "season": 0, "master": "https://cdn-hls.example.net/m/live1", "mp4": "https://cdn-mp4.example.net/p/live1"}
                              ]
                            };
                            </script>
                        """.trimIndent()
                    )
                    else -> MediaProbeResult(404, url, null, "text/html", "", "")
                }
            },
            publicAddressChecker = { true }
        )

        assertTrue(
            resolver.isDirectMediaResponse(
                contentType = "image/jpeg",
                contentDisposition = "",
                url = "https://cdn-hls.example.net/m/token",
                body = "#EXTM3U\n#EXT-X-VERSION:7"
            )
        )
        assertFalse(
            resolver.isDirectMediaResponse(
                contentType = "image/jpeg",
                contentDisposition = "",
                url = "https://cdn.example.net/poster.jpg",
                body = ""
            )
        )

        val candidate = WatchStreamSource(
            id = "c1",
            label = "Player",
            url = "https://mirror.example.org/p/tok",
            kind = StreamKind.WEB_HOST_PAGE
        )
        val resolved = resolver.resolveBestStream(listOf(candidate), pageReferer = "https://mirror.example.org/movie/1")
        assertNotNull(resolved)
        resolved!!
        assertEquals("https://cdn-hls.example.net/m/live1", resolved.stream.url)
        assertEquals("HLS", resolved.stream.formatHint)
        assertEquals(1, resolved.fallbackStreams.size)
        assertEquals("https://cdn-mp4.example.net/p/live1", resolved.fallbackStreams.first().url)
        assertEquals("MP4", resolved.fallbackStreams.first().formatHint)
    }

    @Test
    fun watchPlayerController_resolveMimeTypeHandlesExtensionlessFormats() {
        assertEquals(
            MimeTypes.APPLICATION_M3U8,
            WatchPlayerController.resolveMimeType("https://cdn-hls.example.net/m/opaqueToken", "HLS")
        )
        assertEquals(
            MimeTypes.APPLICATION_MP4,
            WatchPlayerController.resolveMimeType("https://cdn-mp4.example.net/p/opaqueToken", "MP4")
        )
        assertEquals(
            MimeTypes.APPLICATION_MPD,
            WatchPlayerController.resolveMimeType("https://cdn.example.net/manifest/opaque", "DASH")
        )
        assertEquals(
            MimeTypes.APPLICATION_M3U8,
            WatchPlayerController.resolveMimeType("https://cdn.example.net/video/master.m3u8", "")
        )
    }

    @Test
    fun touchedFiles_containZeroEmDashes() {
        val paths = listOf(
            "src/main/java/com/example/watchmovie/source/Pd2PayloadParser.kt",
            "src/main/java/com/example/watchmovie/source/MovieLinkBdSource.kt",
            "src/main/java/com/example/watchmovie/source/StreamLinkResolver.kt",
            "src/main/java/com/example/watchmovie/player/WatchPlayerController.kt",
            "src/main/java/com/example/watchmovie/ui/WatchMovieViewModel.kt",
            "src/main/java/com/example/watchmovie/model/WatchMovieModels.kt"
        )
        val root = if (File("app").exists()) File("app") else File(".")
        paths.forEach { rel ->
            val f = File(root, rel)
            if (f.exists()) {
                assertFalse("Em dash found in $rel", f.readText().contains('\u2014'))
            }
        }
    }
}
