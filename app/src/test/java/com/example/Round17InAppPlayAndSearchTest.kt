package com.example

import com.example.watchmovie.model.StreamKind
import com.example.watchmovie.model.WatchMediaItem
import com.example.watchmovie.model.WatchStreamSource
import com.example.watchmovie.source.MediaProbeResult
import com.example.watchmovie.source.MovieLinkBdHtmlParser
import com.example.watchmovie.source.StreamLinkResolver
import com.example.watchmovie.source.WatchSearchMatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.Base64

class Round17InAppPlayAndSearchTest {

    private fun projectRoot(): File =
        generateSequence(File(".").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "app/build.gradle.kts").exists() }
            ?: error("Could not locate project root")

    private fun item(
        id: String,
        title: String,
        year: String = "",
        language: String = "",
        rating: String = "",
        genres: List<String> = emptyList()
    ) = WatchMediaItem(
        id = id,
        title = title,
        detailUrl = "https://catalog.example.org/$id",
        sourceHost = "catalog.example.org",
        year = year,
        language = language,
        rating = rating,
        genres = genres
    )

    private fun htmlResponse(url: String, body: String, status: Int = 200) = MediaProbeResult(
        statusCode = status,
        finalUrl = url,
        locationHeader = null,
        contentType = "text/html; charset=utf-8",
        contentDisposition = "",
        body = body
    )

    @Test
    fun `stream resolver returns existing direct url with referer header`() {
        val resolver = StreamLinkResolver(
            probeFetcher = { _, _ -> error("Should not fetch for already-direct stream") },
            publicAddressChecker = { true }
        )
        val direct = WatchStreamSource(
            id = "d1",
            label = "HD",
            url = "https://cdn.example.org/videos/movie.m3u8",
            kind = StreamKind.DIRECT_PLAYABLE
        )
        val resolved = resolver.resolveBestStream(listOf(direct), pageReferer = "https://host.example.org/watch/1")
        assertNotNull(resolved)
        assertEquals("https://cdn.example.org/videos/movie.m3u8", resolved!!.stream.url)
        assertEquals("https://host.example.org/watch/1", resolved.stream.headers["Referer"])
    }

    @Test
    fun `stream resolver extracts video source and subtitle track from html`() {
        val html = """
            <html><body>
              <video controls>
                <source src="https://cdn.example.org/play/film.mp4" type="video/mp4" />
                <track kind="subtitles" srclang="en" label="English" src="/subs/film_en.vtt" />
              </video>
            </body></html>
        """.trimIndent()
        val resolver = StreamLinkResolver(
            probeFetcher = { url, _ -> htmlResponse(url, html) },
            publicAddressChecker = { true }
        )
        val candidate = WatchStreamSource("c1", "Server 1", "https://embed.example.org/watch/42", StreamKind.WEB_HOST_PAGE)
        val resolved = resolver.resolveBestStream(listOf(candidate), pageReferer = "https://catalog.example.org/film")
        assertNotNull(resolved)
        assertEquals("https://cdn.example.org/play/film.mp4", resolved!!.stream.url)
        assertEquals(StreamKind.DIRECT_PLAYABLE, resolved.stream.kind)
        assertEquals(1, resolved.subtitles.size)
        assertEquals("https://embed.example.org/subs/film_en.vtt", resolved.subtitles.first().url)
    }

    @Test
    fun `stream resolver extracts escaped json and base64 atob stream urls`() {
        val escapedHtml = """
            <script>
              var cfg = {"file":"https:\/\/stream.example.org\/hls\/master.m3u8?token=abc"};
            </script>
        """.trimIndent()
        val resolverEscaped = StreamLinkResolver(
            probeFetcher = { url, _ -> htmlResponse(url, escapedHtml) },
            publicAddressChecker = { true }
        )
        val res1 = resolverEscaped.resolveBestStream(
            listOf(WatchStreamSource("c1", "Server 1", "https://embed.example.org/e/1", StreamKind.WEB_HOST_PAGE))
        )
        assertNotNull(res1)
        assertEquals("https://stream.example.org/hls/master.m3u8?token=abc", res1!!.stream.url)

        val rawUrl = "https://media.example.org/stream/ep1.m3u8"
        val encoded = Base64.getEncoder().encodeToString(rawUrl.toByteArray(Charsets.UTF_8))
        val b64Html = """<script>var src = atob("$encoded");</script>"""
        val resolverB64 = StreamLinkResolver(
            probeFetcher = { url, _ -> htmlResponse(url, b64Html) },
            publicAddressChecker = { true }
        )
        val res2 = resolverB64.resolveBestStream(
            listOf(WatchStreamSource("c2", "Server 2", "https://embed.example.org/e/2", StreamKind.WEB_HOST_PAGE))
        )
        assertNotNull(res2)
        assertEquals(rawUrl, res2!!.stream.url)
    }

    @Test
    fun `stream resolver follows multi-hop iframe to direct hls playlist`() {
        val pages = mapOf(
            "https://catalog.example.org/watch/ep1" to """
                <html><body>
                  <iframe data-litespeed-src="https://mirror.example.org/embed/999"></iframe>
                </body></html>
            """.trimIndent(),
            "https://mirror.example.org/embed/999" to """
                <script>hls.loadSource("https://edge.example.org/ep1/index.m3u8");</script>
            """.trimIndent()
        )
        val resolver = StreamLinkResolver(
            probeFetcher = { url, _ -> htmlResponse(url, pages[url].orEmpty(), if (url in pages) 200 else 404) },
            publicAddressChecker = { true }
        )
        val resolved = resolver.resolveBestStream(
            listOf(WatchStreamSource("ep1", "Episode 1", "https://catalog.example.org/watch/ep1", StreamKind.WEB_HOST_PAGE))
        )
        assertNotNull(resolved)
        assertEquals("https://edge.example.org/ep1/index.m3u8", resolved!!.stream.url)
        assertEquals("https://mirror.example.org/embed/999", resolved.stream.headers["Referer"])
    }

    @Test
    fun `stream resolver detects extensionless video redirect response and pixeldrain shortcut`() {
        val resolver = StreamLinkResolver(
            probeFetcher = { url, _ ->
                when (url) {
                    "https://dl.example.org/get/abc" -> MediaProbeResult(
                        statusCode = 302,
                        finalUrl = url,
                        locationHeader = "https://bin.example.org/blob/98765",
                        contentType = "",
                        contentDisposition = "",
                        body = ""
                    )
                    "https://bin.example.org/blob/98765" -> MediaProbeResult(
                        statusCode = 200,
                        finalUrl = url,
                        locationHeader = null,
                        contentType = "video/mp4",
                        contentDisposition = "inline; filename=\"movie.mp4\"",
                        body = ""
                    )
                    else -> htmlResponse(url, "", 404)
                }
            },
            publicAddressChecker = { true }
        )
        val resolved = resolver.resolveBestStream(
            listOf(WatchStreamSource("dl", "Mirror", "https://dl.example.org/get/abc", StreamKind.WEB_HOST_PAGE))
        )
        assertNotNull(resolved)
        assertEquals("https://bin.example.org/blob/98765", resolved!!.stream.url)

        val pdShortcut = StreamLinkResolver(
            probeFetcher = { _, _ -> error("Should match direct media shortcut without extra fetch") },
            publicAddressChecker = { true }
        ).tryKnownHostShortcut("https://pixeldrain.com/u/AbCdEf12")
        assertEquals("https://pixeldrain.com/api/file/AbCdEf12?download", pdShortcut)
    }

    @Test
    fun `stream resolver blocks unsafe urls, private addresses, and skips challenge html`() {
        val challengeHtml = "<html><title>Just a moment...</title><body>cf-browser-verification</body></html>"
        val resolver = StreamLinkResolver(
            probeFetcher = { url, _ -> htmlResponse(url, challengeHtml, 403) },
            publicAddressChecker = { host -> host != "127.0.0.1" && host != "192.168.1.5" }
        )
        val badCandidates = listOf(
            WatchStreamSource("u1", "http", "http://insecure.example.org/v.mp4", StreamKind.DIRECT_PLAYABLE),
            WatchStreamSource("u2", "js", "javascript:alert(1)", StreamKind.WEB_HOST_PAGE),
            WatchStreamSource("u3", "loopback", "https://127.0.0.1/video.mp4", StreamKind.DIRECT_PLAYABLE),
            WatchStreamSource("u4", "private", "https://192.168.1.5/video.mp4", StreamKind.WEB_HOST_PAGE),
            WatchStreamSource("u5", "challenge", "https://guard.example.org/embed/1", StreamKind.WEB_HOST_PAGE)
        )
        assertNull(resolver.resolveBestStream(badCandidates))
    }

    @Test
    fun `html parser scopes search results to main content and drops unrelated sidebar items`() {
        val html = """
            <html><body>
              <header><article><a href="/header-promo/"><h2>Random Header Promo 2026</h2></a></article></header>
              <main id="primary">
                <article class="post">
                  <a href="/toofan-2024/"><img src="https://img.example.org/toofan.jpg" /><h2>Toofan (2024) Bangla Full Movie</h2></a>
                </article>
                <article class="post">
                  <a href="/unrelated-hit/"><img src="https://img.example.org/other.jpg" /><h2>Completely Unrelated Action Film 2025</h2></a>
                </article>
              </main>
              <aside class="sidebar">
                <article><a href="/trending-side/"><h2>Random Sidebar Trending 2026</h2></a></article>
              </aside>
            </body></html>
        """.trimIndent()

        val results = MovieLinkBdHtmlParser.parseSearchResultItems(html, "https://catalog.example.org/", "toofan")
        assertEquals(1, results.size)
        assertTrue(results.first().title.contains("Toofan"))
    }

    @Test
    fun `html parser extracts heading-grouped episodes and scrubs source branding`() {
        val html = """
            <html>
              <head><title>Midnight Series - MovieLinkBD</title></head>
              <body>
                <h1 class="entry-title">Midnight Series Season 1 MovieLinkBD</h1>
                <div class="entry-content">
                  <p>A gripping thriller streaming via movielinkbd.com mirrors.</p>
                  <h4>Episode 1</h4>
                  <a href="https://mirror.example.org/ep1">Watch Online MovieLinkBD</a>
                  <h4>Episode 2</h4>
                  <a href="https://mirror.example.org/ep2">Watch Online</a>
                </div>
              </body>
            </html>
        """.trimIndent()

        val detail = MovieLinkBdHtmlParser.parseDetailPage(
            html = html,
            baseItem = item("mid", "Midnight Series Season 1"),
            baseUrl = "https://catalog.example.org/midnight-series/"
        )
        assertFalse(detail.item.title.contains("movielinkbd", ignoreCase = true))
        assertFalse(detail.synopsis.contains("movielinkbd", ignoreCase = true))
        assertEquals(1, detail.seasons.size)
        assertEquals(2, detail.seasons.first().episodes.size)
        assertEquals("S1:E1", detail.seasons.first().episodes[0].codeLabel)
        assertEquals("S1:E2", detail.seasons.first().episodes[1].codeLabel)
        assertEquals("https://mirror.example.org/ep1", detail.seasons.first().episodes[0].episodeUrl)
    }

    @Test
    fun `search matcher ranks exact prefix fuzzy matches, drops unrelated, and deduplicates`() {
        val candidates = listOf(
            item("1", "Random Romance 2025", year = "2025", language = "Hindi"),
            item("2", "Toofan", year = "2024", language = "Bangla"),
            item("3", "Toofan (2024) 1080p HD", year = "2024", language = "Bangla"),
            item("4", "Toofan Returns", year = "2026", language = "Bangla"),
            item("5", "The Great Toofan Story", year = "2023", language = "Bangla")
        )

        val exactRanked = WatchSearchMatcher.rankAndFilter(candidates, "toofan")
        assertTrue(exactRanked.none { it.id == "1" })
        assertEquals("Toofan", exactRanked.first().title)
        assertTrue("Duplicates should be collapsed", exactRanked.size < 4)

        val fuzzyRanked = WatchSearchMatcher.rankAndFilter(candidates, "tofan")
        assertTrue(fuzzyRanked.isNotEmpty())
        assertTrue(fuzzyRanked.none { it.id == "1" })
        assertTrue(fuzzyRanked.first().title.contains("Toofan", ignoreCase = true))
    }

    @Test
    fun `watch movie ui hides source names, host page labels, and em dashes`() {
        val root = projectRoot()
        val uiFiles = listOf(
            "app/src/main/java/com/example/watchmovie/ui/WatchMovieComponents.kt",
            "app/src/main/java/com/example/watchmovie/ui/WatchMovieCatalogScreen.kt",
            "app/src/main/java/com/example/watchmovie/ui/WatchMovieDetailScreen.kt",
            "app/src/main/java/com/example/watchmovie/ui/WatchMovieSearchAndLibraryScreens.kt",
            "app/src/main/java/com/example/watchmovie/player/WatchPlayerScreen.kt"
        ).map { File(root, it) }

        val forbiddenPhrases = listOf(
            "movielinkbd",
            "Open Source",
            "Open Source Page",
            "Host Page",
            "External host page",
            "Open in browser"
        )

        for (file in uiFiles) {
            val content = file.readText()
            assertFalse("Literal em dash found in ${file.name}", content.contains("\u2014"))
            for (phrase in forbiddenPhrases) {
                assertFalse(
                    "Forbidden source phrase '$phrase' found in ${file.name}",
                    content.contains(phrase, ignoreCase = true)
                )
            }
        }

        assertEquals("com.aistudio.lumabrowser.k7m2vx", BuildConfig.APPLICATION_ID)
        assertEquals(39, BuildConfig.VERSION_CODE)
        assertEquals("1.1.37", BuildConfig.VERSION_NAME)
    }

    @Test
    fun `domain resolver ignores keyword-heavy guide page and follows live cta mirror`() {
        val guideHtml = """
            <html>
              <head><title>MovieLinkBD.com - Official Guide</title></head>
              <body>
                <p>Latest Bangla, Hindi, Dual Audio, 1080p, 720p, WEB-DL, Bollywood, Hollywood movies and series.</p>
                <a class="cta" href="https://live999.movielinkbd.cx">Visit MovieLinkBD</a>
              </body>
            </html>
        """.trimIndent()
        val liveHtml = """
            <html><body>
              <div class="movie-cards-container">
                <div class="movie-card" data-cat="movie">
                  <div class="image-container"><a href="/movie/mKs_abcdef123456"><img data-src="https://img.example.org/1.jpg" src="data:image/svg+xml,%3Csvg/%3E" alt="Movie 1" /></a></div>
                  <div class="content"><a href="/movie/mKs_abcdef123456" class="title">Movie One (2026)</a></div>
                </div>
                <div class="movie-card" data-cat="series">
                  <div class="image-container"><a href="/series/mKs_ghijkl789012"><img data-src="https://img.example.org/2.jpg" src="data:image/svg+xml,%3Csvg/%3E" alt="Series 2" /></a></div>
                  <div class="content"><a href="/series/mKs_ghijkl789012" class="title">Series Two (2026) S01</a></div>
                </div>
              </div>
            </body></html>
        """.trimIndent()

        val resolver = com.example.watchmovie.source.MovieLinkBdDomainResolver(
            entryUrl = "https://movielinkbd.com/",
            fallbackCatalogUrl = null,
            httpFetcher = { url ->
                when (url) {
                    "https://movielinkbd.com/" -> com.example.watchmovie.source.HttpFetchResult(
                        200, url, null, "text/html", guideHtml
                    )
                    "https://live999.movielinkbd.cx" -> com.example.watchmovie.source.HttpFetchResult(
                        200, url, null, "text/html", liveHtml
                    )
                    else -> error("Unexpected url $url")
                }
            },
            publicAddressChecker = { true }
        )

        val status = resolver.resolve(nowMs = 999L)
        assertTrue(status is com.example.watchmovie.model.DomainResolutionStatus.Resolved)
        val resolved = status as com.example.watchmovie.model.DomainResolutionStatus.Resolved
        assertEquals("https://live999.movielinkbd.cx/", resolved.baseUrl)
        assertTrue(resolved.redirectedFromEntry)
    }

    @Test
    fun `html parser extracts real nested movie-card blocks for movies and series`() {
        val html = """
            <div class="movie-cards-container">
              <div class="movie-card" data-pin="1" data-cat="movie">
                <div class="image-container">
                  <a href="/movie/mKs_rfekl44ta5ozekkop55i2zfkym">
                    <img class="b-lazy mlbd-img" data-src="https://img.example.org/poster1.jpg" src="data:image/svg+xml,%3Csvg/%3E" alt="Avengers: Doomsday (2026)" />
                  </a>
                  <div class="badge-group"><span class="badge pin-badge">PINNED</span></div>
                  <span class="quality">WEB-DL</span>
                  <span class="language">Dual [Hindi&ndash;English]</span>
                  <span class="type type-movie">Movie</span>
                </div>
                <div class="content">
                  <div class="upload-time">2 days ago</div>
                  <a href="/movie/mKs_rfekl44ta5ozekkop55i2zfkym" class="title">Avengers: Doomsday (2026)</a>
                </div>
              </div>
              <div class="movie-card" data-cat="series">
                <div class="image-container">
                  <a href="/series/mKs_z7pncw4uu5iwbdpdtt3pbfkwb4">
                    <img class="b-lazy mlbd-img" data-src="https://img.example.org/poster2.jpg" src="data:image/svg+xml,%3Csvg/%3E" alt="Dark (2017) S02" />
                  </a>
                  <span class="quality">1080p</span>
                  <span class="language">Bangla Dubbed</span>
                  <span class="type type-series">Series</span>
                </div>
                <div class="content">
                  <a href="/series/mKs_z7pncw4uu5iwbdpdtt3pbfkwb4" class="title">Dark (2017) S02</a>
                </div>
              </div>
            </div>
        """.trimIndent()

        val items = MovieLinkBdHtmlParser.parseListingItems(html, "https://live999.movielinkbd.cx/")
        assertEquals(2, items.size)

        val movie = items[0]
        assertEquals("Avengers: Doomsday (2026)", movie.title)
        assertEquals("https://img.example.org/poster1.jpg", movie.posterUrl)
        assertEquals("https://live999.movielinkbd.cx/movie/mKs_rfekl44ta5ozekkop55i2zfkym", movie.detailUrl)
        assertEquals("WEB-DL", movie.quality)
        assertEquals(com.example.watchmovie.model.WatchMediaType.MOVIE, movie.mediaType)

        val series = items[1]
        assertEquals("Dark (2017) S02", series.title)
        assertEquals("https://img.example.org/poster2.jpg", series.posterUrl)
        assertEquals("1080p", series.quality)
        assertEquals("Bangla Dubbed", series.language)
        assertEquals(com.example.watchmovie.model.WatchMediaType.SERIES, series.mediaType)
    }

    @Test
    fun `source catalog screen shows empty state when categories map is empty`() {
        val root = projectRoot()
        val catalogSrc = File(root, "app/src/main/java/com/example/watchmovie/ui/WatchMovieCatalogScreen.kt").readText()
        assertFalse(
            "Empty state must not be gated only on selectedCategory != null",
            catalogSrc.contains("if (!shownAny && selectedCategory != null)")
        )
        assertTrue(catalogSrc.contains("if (!shownAny)"))

        val sourceSrc = File(root, "app/src/main/java/com/example/watchmovie/source/MovieLinkBdSource.kt").readText()
        assertTrue(sourceSrc.contains("if (mergedItems.isEmpty())"))
        assertTrue(sourceSrc.contains("search?q="))
        assertTrue(sourceSrc.contains("MAX_FETCH_REDIRECTS"))
    }
}
