package com.example

import com.example.watchmovie.model.DomainResolutionStatus
import com.example.watchmovie.model.SkipSegmentType
import com.example.watchmovie.model.StreamKind
import com.example.watchmovie.model.WatchCategory
import com.example.watchmovie.model.WatchLanguageUtils
import com.example.watchmovie.model.WatchMediaItem
import com.example.watchmovie.model.WatchMediaType
import com.example.watchmovie.model.WatchPlaybackRequest
import com.example.watchmovie.model.WatchSkipSegment
import com.example.watchmovie.source.HttpFetchResult
import com.example.watchmovie.source.MovieLinkBdDomainResolver
import com.example.watchmovie.source.MovieLinkBdHtmlParser
import com.example.watchmovie.source.SafeUrlValidator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class WatchMovieTest {

    @Test
    fun safeUrlValidator_allowsOnlyPublicHttpsUrls() {
        assertTrue(SafeUrlValidator.isSafeHttpsUrl("https://movielinkbd.com/"))
        assertTrue(SafeUrlValidator.isSafeHttpsUrl("https://cdn.example.org/video/index.m3u8"))

        assertFalse(SafeUrlValidator.isSafeHttpsUrl(null))
        assertFalse(SafeUrlValidator.isSafeHttpsUrl(""))
        assertFalse(SafeUrlValidator.isSafeHttpsUrl("http://movielinkbd.com/"))
        assertFalse(SafeUrlValidator.isSafeHttpsUrl("javascript:alert(1)"))
        assertFalse(SafeUrlValidator.isSafeHttpsUrl("data:text/html,<script>alert(1)</script>"))
        assertFalse(SafeUrlValidator.isSafeHttpsUrl("file:///etc/passwd"))
        assertFalse(SafeUrlValidator.isSafeHttpsUrl("intent://example.com#Intent;end"))

        assertFalse(SafeUrlValidator.isSafeHttpsUrl("https://localhost/movie"))
        assertFalse(SafeUrlValidator.isSafeHttpsUrl("https://127.0.0.1/movie"))
        assertFalse(SafeUrlValidator.isSafeHttpsUrl("https://10.0.0.5/stream.mp4"))
        assertFalse(SafeUrlValidator.isSafeHttpsUrl("https://172.16.0.1/stream.mp4"))
        assertFalse(SafeUrlValidator.isSafeHttpsUrl("https://172.31.255.254/stream.mp4"))
        assertFalse(SafeUrlValidator.isSafeHttpsUrl("https://192.168.1.10/stream.mp4"))
        assertFalse(SafeUrlValidator.isSafeHttpsUrl("https://169.254.169.254/latest/meta-data/"))
        assertFalse(SafeUrlValidator.isSafeHttpsUrl("https://[::1]/test"))
    }

    @Test
    fun safeUrlValidator_resolvesRelativeAndRejectsDangerousSchemes() {
        val base = "https://mirror.example.net/movies/"
        assertEquals(
            "https://mirror.example.net/movies/bangla-film/",
            SafeUrlValidator.resolveAgainst(base, "bangla-film/")
        )
        assertEquals(
            "https://cdn.example.net/poster.jpg",
            SafeUrlValidator.resolveAgainst(base, "//cdn.example.net/poster.jpg")
        )
        assertEquals(
            "https://cdn.example.net/stream.mp4",
            SafeUrlValidator.resolveAgainst(base, "http://cdn.example.net/stream.mp4")
        )
        assertNull(SafeUrlValidator.resolveAgainst(base, "javascript:void(0)"))
        assertNull(SafeUrlValidator.resolveAgainst(base, "data:image/png;base64,abc"))
        assertNull(SafeUrlValidator.resolveAgainst(base, "#section"))
        assertNull(SafeUrlValidator.resolveAgainst(base, "https://127.0.0.1/secret"))
    }

    @Test
    fun safeUrlValidator_detectsDirectMediaSubtitlesAndEntities() {
        assertTrue(SafeUrlValidator.isDirectMediaUrl("https://cdn.example.net/live/master.m3u8"))
        assertTrue(SafeUrlValidator.isDirectMediaUrl("https://cdn.example.net/film.mp4?token=abc"))
        assertTrue(SafeUrlValidator.isDirectMediaUrl("https://cdn.example.net/dash/manifest.mpd"))
        assertTrue(SafeUrlValidator.isDirectMediaUrl("https://cdn.example.net/watch?mime=video/mp4"))
        assertFalse(SafeUrlValidator.isDirectMediaUrl("https://host.example.net/download/12345"))
        assertFalse(SafeUrlValidator.isDirectMediaUrl("http://cdn.example.net/film.mp4"))

        assertTrue(SafeUrlValidator.isSubtitleUrl("https://cdn.example.net/subs/bn.vtt"))
        assertTrue(SafeUrlValidator.isSubtitleUrl("https://cdn.example.net/subs/en.srt"))
        assertFalse(SafeUrlValidator.isSubtitleUrl("https://cdn.example.net/page.html"))

        assertEquals(
            "Tom & Jerry's \"Show\" \u2014 Ep 1",
            SafeUrlValidator.decodeHtmlEntities("Tom &amp; Jerry&#039;s &quot;Show&quot; &#8212; Ep 1")
        )
    }

    private val libraryHtmlSample = """
        <html><head><title>Movie Library</title></head><body>
        <article><a href="/bangla-movie-1/"><img src="https://cdn.example.net/p1.jpg" alt="P1"><h2>Bangla Movie 2025 1080p Dual Audio</h2></a></article>
        <article><a href="/bangla-series-1/"><img src="https://cdn.example.net/p2.jpg" alt="P2"><h2>Bangla Web Series Season 1 Episode 1 720p</h2></a></article>
        </body></html>
    """.trimIndent()

    @Test
    fun resolver_followsHttpRedirectChainToActiveLibrary() {
        val resolver = MovieLinkBdDomainResolver(
            entryUrl = "https://movielinkbd.com/",
            httpFetcher = { url ->
                when (url) {
                    "https://movielinkbd.com/" -> HttpFetchResult(
                        statusCode = 302,
                        finalUrl = url,
                        locationHeader = "https://active.example.org/home/",
                        contentType = "text/html",
                        body = ""
                    )
                    "https://active.example.org/home/" -> HttpFetchResult(
                        statusCode = 200,
                        finalUrl = url,
                        locationHeader = null,
                        contentType = "text/html",
                        body = libraryHtmlSample
                    )
                    else -> error("Unexpected url $url")
                }
            },
            publicAddressChecker = { !SafeUrlValidator.isDisallowedHost(it) }
        )

        val result = resolver.resolve(nowMs = 12345L)
        assertTrue(result is DomainResolutionStatus.Resolved)
        val resolved = result as DomainResolutionStatus.Resolved
        assertEquals("https://active.example.org/", resolved.baseUrl)
        assertEquals("active.example.org", resolved.host)
        assertTrue(resolved.redirectedFromEntry)
        assertEquals(12345L, resolved.verifiedAtMs)
    }

    @Test
    fun resolver_followsMetaRefreshAndJsLocationRedirects() {
        val metaResolver = MovieLinkBdDomainResolver(
            entryUrl = "https://movielinkbd.com/",
            httpFetcher = { url ->
                when (url) {
                    "https://movielinkbd.com/" -> HttpFetchResult(
                        200, url, null, "text/html",
                        """<html><head><meta http-equiv="refresh" content="0;url=https://next.example.net/"></head></html>"""
                    )
                    "https://next.example.net/" -> HttpFetchResult(
                        200, url, null, "text/html", libraryHtmlSample
                    )
                    else -> error("Unexpected $url")
                }
            },
            publicAddressChecker = { !SafeUrlValidator.isDisallowedHost(it) }
        )
        val metaRes = metaResolver.resolve()
        assertEquals("https://next.example.net/", (metaRes as DomainResolutionStatus.Resolved).baseUrl)

        val jsResolver = MovieLinkBdDomainResolver(
            entryUrl = "https://movielinkbd.com/",
            httpFetcher = { url ->
                when (url) {
                    "https://movielinkbd.com/" -> HttpFetchResult(
                        200, url, null, "text/html",
                        """<script>window.location.replace("https://mirror2.example.org/");</script>"""
                    )
                    "https://mirror2.example.org/" -> HttpFetchResult(
                        200, url, null, "text/html", libraryHtmlSample
                    )
                    else -> error("Unexpected $url")
                }
            },
            publicAddressChecker = { !SafeUrlValidator.isDisallowedHost(it) }
        )
        val jsRes = jsResolver.resolve()
        assertEquals("https://mirror2.example.org/", (jsRes as DomainResolutionStatus.Resolved).baseUrl)
    }

    @Test
    fun resolver_picksMirrorCtaIgnoringSocialLinks() {
        val bridgeHtml = """
            <html><body>
            <a href="https://t.me/somechannel">Join Telegram Movie Group</a>
            <a href="https://facebook.com/page">Visit Facebook</a>
            <a href="https://live.movielinkexample.org/">Visit New Domain MovieLinkBD</a>
            </body></html>
        """.trimIndent()
        val resolver = MovieLinkBdDomainResolver(publicAddressChecker = { true })
        assertEquals(
            "https://live.movielinkexample.org/",
            resolver.extractNextRedirectFromHtml("https://movielinkbd.com/", bridgeHtml)
        )
    }

    @Test
    fun resolver_detectsCloudflareChallengeAndHandlesUnreachableSafely() {
        val challengeResolver = MovieLinkBdDomainResolver(
            entryUrl = "https://movielinkbd.com/",
            httpFetcher = { url ->
                HttpFetchResult(
                    statusCode = 403,
                    finalUrl = url,
                    locationHeader = null,
                    contentType = "text/html",
                    body = "<html><title>Just a moment...</title><div class=\"cf-chl-opt\">Cloudflare</div></html>"
                )
            },
            publicAddressChecker = { true }
        )
        val challenge = challengeResolver.resolve(cachedBaseUrl = "https://old.example.org/")
        assertTrue(challenge is DomainResolutionStatus.ChallengeRequired)
        assertEquals("https://old.example.org/", (challenge as DomainResolutionStatus.ChallengeRequired).cachedBaseUrl)

        val downResolver = MovieLinkBdDomainResolver(
            entryUrl = "https://movielinkbd.com/",
            httpFetcher = { throw RuntimeException("Connection timed out") },
            publicAddressChecker = { true }
        )
        val unavail = downResolver.resolve(cachedBaseUrl = "https://old.example.org/")
        assertTrue(unavail is DomainResolutionStatus.Unavailable)
        assertEquals("https://old.example.org/", (unavail as DomainResolutionStatus.Unavailable).cachedBaseUrl)
    }

    @Test
    fun resolver_rejectsUnsafeLocalhostRedirect() {
        val resolver = MovieLinkBdDomainResolver(
            entryUrl = "https://movielinkbd.com/",
            httpFetcher = { url ->
                HttpFetchResult(
                    statusCode = 302,
                    finalUrl = url,
                    locationHeader = "http://127.0.0.1:8080/internal",
                    contentType = "text/html",
                    body = ""
                )
            },
            publicAddressChecker = { !SafeUrlValidator.isDisallowedHost(it) }
        )
        val res = resolver.resolve()
        assertTrue(res is DomainResolutionStatus.Unavailable)
    }

    @Test
    fun htmlParser_parsesBanglaPriorityListingAndCategories() {
        val html = """
            <article>
              <a href="/hindi-action-2025/">
                <img data-src="https://cdn.example.net/hindi.jpg" alt="Hindi Action">
                <h2>Hindi Action Blockbuster 2025 1080p Bollywood IMDb 7.5</h2>
              </a>
            </article>
            <article>
              <a href="/bangla-original-2025/">
                <img src="https://cdn.example.net/bangla.jpg" alt="Bangla Original">
                <h2>Shrabon Megher Din 2025 Bangla 1080p Chorki IMDb 8.9</h2>
              </a>
            </article>
            <article>
              <a href="/bangla-dubbed-2024/">
                <img src="https://cdn.example.net/dub.jpg" alt="Dubbed">
                <h2>Hero Quest 2024 Bangla Dubbed 720p Dual Audio IMDb 8.1</h2>
              </a>
            </article>
            <article>
              <a href="/bangla-series-2025/">
                <img src="https://cdn.example.net/series.jpg" alt="Series">
                <h2>Dhaka Noir Season 1 Episode 1 2025 Bangla Web Series Hoichoi</h2>
              </a>
            </article>
            <article>
              <a href="/korean-drama-2024/">
                <img src="https://cdn.example.net/kdrama.jpg" alt="KDrama">
                <h2>Seoul Lights Season 1 2024 Korean Drama Netflix</h2>
              </a>
            </article>
            <article>
              <a href="/anime-2024/">
                <img src="https://cdn.example.net/anime.jpg" alt="Anime">
                <h2>Star Blade 2024 Anime Japanese 1080p</h2>
              </a>
            </article>
        """.trimIndent()

        val items = MovieLinkBdHtmlParser.parseListingItems(html, "https://active.example.org/")
        assertEquals(6, items.size)

        val categorized = MovieLinkBdHtmlParser.categorizeCatalog(items)
        assertTrue(categorized[WatchCategory.POPULAR_BANGLA_MOVIES].orEmpty().isNotEmpty())
        assertTrue(categorized[WatchCategory.BANGLA_DUBBED].orEmpty().isNotEmpty())
        assertTrue(categorized[WatchCategory.BANGLA_SERIES].orEmpty().isNotEmpty())
        assertTrue(categorized[WatchCategory.OTT].orEmpty().isNotEmpty())
        assertTrue(categorized[WatchCategory.HINDI_MOVIES].orEmpty().isNotEmpty())
        assertTrue(categorized[WatchCategory.DUAL_AUDIO].orEmpty().isNotEmpty())
        assertTrue(categorized[WatchCategory.KOREAN_DRAMAS].orEmpty().isNotEmpty())
        assertTrue(categorized[WatchCategory.ANIME].orEmpty().isNotEmpty())
        assertTrue(categorized[WatchCategory.TOP_RATED].orEmpty().isNotEmpty())
        val trendingFirst = categorized[WatchCategory.TRENDING]?.firstOrNull()
        assertNotNull(trendingFirst)
        assertTrue(trendingFirst!!.isBanglaContent)
    }

    @Test
    fun htmlParser_parsesDetailPageStreamsSubtitlesEpisodesAndSkipSegments() {
        val detailHtml = """
            <html><head>
              <meta property="og:title" content="Dhaka Noir Season 1 - MovieLinkBD">
              <meta property="og:description" content="A gripping crime thriller set across Dhaka city nights with unexpected turns.">
              <meta property="og:image" content="https://cdn.example.net/dhaka-noir.jpg">
            </head><body>
              <div data-intro-start="10" data-intro-end="75" data-recap-start="0" data-recap-end="10"></div>
              <p>Director: Rahim Ahmed | Cast: Arif Rahman, Nusrat Khan, Tanvir Hasan | 120 min | IMDb: 8.6</p>
              <video>
                <source src="https://cdn.example.net/dhaka-s1e1-1080p.m3u8" />
                <track src="https://cdn.example.net/subs/dhaka-bn.vtt" srclang="bn" label="Bangla" />
              </video>
              <a href="https://cdn.example.net/dhaka-s1e1-720p.mp4">S01E01 720p Direct</a>
              <a href="https://host.example.net/countdown/991">S01E02 Watch Server 1</a>
              <a href="https://host.example.net/download/720p-mirror">Download 720p Mirror</a>
            </body></html>
        """.trimIndent()
        val baseItem = WatchMediaItem(
            id = "abc123",
            title = "Dhaka Noir",
            detailUrl = "https://active.example.org/dhaka-noir/",
            sourceHost = "active.example.org",
            mediaType = WatchMediaType.SERIES
        )

        val detail = MovieLinkBdHtmlParser.parseDetailPage(detailHtml, baseItem, "https://active.example.org/")
        assertEquals("Dhaka Noir Season 1", detail.item.title)
        assertEquals(WatchMediaType.SERIES, detail.item.mediaType)
        assertEquals("8.6", detail.item.rating)
        assertEquals("Rahim Ahmed", detail.director)
        assertTrue(detail.cast.contains("Arif Rahman"))
        assertEquals(1, detail.subtitles.size)
        assertEquals("bn", detail.subtitles.first().language)

        assertTrue(detail.directPlayableStreams.isNotEmpty())
        assertTrue(detail.externalHostLinks.isNotEmpty())
        assertEquals(StreamKind.DIRECT_PLAYABLE, detail.directPlayableStreams.first().kind)
        assertEquals(StreamKind.WEB_HOST_PAGE, detail.externalHostLinks.first().kind)

        assertEquals(1, detail.seasons.size)
        assertEquals(2, detail.seasons.first().episodes.size)
        assertEquals("S1:E1", detail.seasons.first().episodes[0].codeLabel)
        assertEquals(StreamKind.DIRECT_PLAYABLE, detail.seasons.first().episodes[0].streams.first().kind)
        assertEquals(StreamKind.WEB_HOST_PAGE, detail.seasons.first().episodes[1].streams.first().kind)

        assertEquals(2, detail.skipSegments.size)
        val intro = detail.skipSegments.firstOrNull { it.type == SkipSegmentType.INTRO }
        val recap = detail.skipSegments.firstOrNull { it.type == SkipSegmentType.RECAP }
        assertNotNull(intro)
        assertNotNull(recap)
        assertTrue(recap!!.isActiveAt(5_000L))
        assertFalse(recap.isActiveAt(15_000L))
        assertTrue(intro!!.isActiveAt(15_000L))
        assertFalse(intro.isActiveAt(80_000L))
    }

    @Test
    fun languageUtilsAndSkipSegmentWorkAccurately() {
        assertEquals("bn", WatchLanguageUtils.normalizeCode("Bengali"))
        assertEquals("bn", WatchLanguageUtils.normalizeCode("bn-BD"))
        assertEquals("bn", WatchLanguageUtils.normalizeCode("Bangla Dubbed"))
        assertEquals("hi", WatchLanguageUtils.normalizeCode("hin"))
        assertEquals("en", WatchLanguageUtils.normalizeCode("English"))
        assertEquals("Bangla", WatchLanguageUtils.displayName("ben"))

        assertEquals("0:00", WatchLanguageUtils.formatDuration(0L))
        assertEquals("4:05", WatchLanguageUtils.formatDuration(245_000L))
        assertEquals("1:02:03", WatchLanguageUtils.formatDuration(3_723_000L))

        assertEquals(0.5f, WatchLanguageUtils.progressFraction(50_000L, 100_000L), 0.001f)
        assertTrue(WatchLanguageUtils.isCompleted(93_000L, 100_000L))
        assertTrue(WatchLanguageUtils.isCompleted(90_000L, 100_000L))
        assertFalse(WatchLanguageUtils.isCompleted(50_000L, 100_000L))

        assertEquals("show1::s2e7", WatchPlaybackRequest.buildEpisodeProgressKey("show1", 2, 7))
        val seg = WatchSkipSegment(SkipSegmentType.INTRO, 5_000L, 30_000L)
        assertTrue(seg.isActiveAt(5_000L))
        assertTrue(seg.isActiveAt(29_999L))
        assertFalse(seg.isActiveAt(30_000L))
        assertFalse(seg.isActiveAt(4_999L))
    }

    @Test
    fun resolver_discoversAndFallsBackToRequestedMovieLinkBdMirror() {
        val bridgeResolver = MovieLinkBdDomainResolver(
            entryUrl = "https://movielinkbd.com/",
            httpFetcher = { url ->
                when (url) {
                    "https://movielinkbd.com/" -> HttpFetchResult(
                        200, url, null, "text/html",
                        """<html><body><a href="https://hexhb8.movielinkbd.cx/">Latest MovieLinkBD Link</a></body></html>"""
                    )
                    "https://hexhb8.movielinkbd.cx/" -> HttpFetchResult(
                        200, url, null, "text/html", libraryHtmlSample
                    )
                    else -> error("Unexpected url $url")
                }
            },
            publicAddressChecker = { !SafeUrlValidator.isDisallowedHost(it) }
        )
        val bridgeRes = bridgeResolver.resolve()
        assertEquals("https://hexhb8.movielinkbd.cx/", (bridgeRes as DomainResolutionStatus.Resolved).baseUrl)

        val fallbackResolver = MovieLinkBdDomainResolver(
            entryUrl = "https://movielinkbd.com/",
            fallbackCatalogUrl = MovieLinkBdDomainResolver.KNOWN_ACTIVE_FALLBACK_URL,
            httpFetcher = { url ->
                when (url) {
                    "https://movielinkbd.com/" -> HttpFetchResult(
                        403, url, null, "text/html",
                        "<html><title>Just a moment...</title><div class=\"cf-chl-opt\">Cloudflare</div></html>"
                    )
                    MovieLinkBdDomainResolver.KNOWN_ACTIVE_FALLBACK_URL -> HttpFetchResult(
                        200, url, null, "text/html", libraryHtmlSample
                    )
                    else -> error("Unexpected url $url")
                }
            },
            publicAddressChecker = { !SafeUrlValidator.isDisallowedHost(it) }
        )
        val fallbackRes = fallbackResolver.resolve()
        assertTrue(fallbackRes is DomainResolutionStatus.Resolved)
        assertEquals(
            MovieLinkBdDomainResolver.KNOWN_ACTIVE_FALLBACK_URL,
            (fallbackRes as DomainResolutionStatus.Resolved).baseUrl
        )
    }

    @Test
    fun htmlParser_extractsSrcsetPosterAndIframeAndDataUrlServers() {
        val html = """
            <div class="movie-card">
              <a href="/dhaka-express-2025/">
                <img srcset="https://cdn.example.net/small.jpg 300w, https://cdn.example.net/large.jpg 800w" alt="Dhaka Express">
                <h3>Dhaka Express 2025 Bangla 1080p</h3>
              </a>
            </div>
        """.trimIndent()
        val items = MovieLinkBdHtmlParser.parseListingItems(html, "https://hexhb8.movielinkbd.cx/")
        assertEquals(1, items.size)
        assertEquals("https://cdn.example.net/large.jpg", items.first().posterUrl)

        val detailHtml = """
            <html><body>
              <h1>Dhaka Express 2025</h1>
              <iframe data-src="https://player.example.org/embed/1234"></iframe>
              <button data-url="https://cdn.example.net/dhaka-express-1080p.m3u8">Play 1080p HLS</button>
            </body></html>
        """.trimIndent()
        val detail = MovieLinkBdHtmlParser.parseDetailPage(detailHtml, items.first(), "https://hexhb8.movielinkbd.cx/")
        assertEquals(1, detail.directPlayableStreams.size)
        assertEquals("https://cdn.example.net/dhaka-express-1080p.m3u8", detail.directPlayableStreams.first().url)
        assertEquals(1, detail.externalHostLinks.size)
        assertEquals("https://player.example.org/embed/1234", detail.externalHostLinks.first().url)
    }

    @Test
    fun staticGuardrails_noKyvzsmOrEmDashAndConfigPreserved() {
        val projectRoot = generateSequence(File(".").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "app/build.gradle.kts").exists() }
            ?: error("Could not locate project root")

        val watchDir = File(projectRoot, "app/src/main/java/com/example/watchmovie")
        assertTrue(watchDir.isDirectory)
        val kotlinFiles = watchDir.walkTopDown().filter { it.extension == "kt" }.toList()
        assertTrue(kotlinFiles.isNotEmpty())
        for (file in kotlinFiles) {
            val content = file.readText()
            assertFalse("Hardcoded kyvzsm found in ${file.name}", content.contains("kyvzsm", ignoreCase = true))
            assertFalse("Literal em dash found in ${file.name}", content.contains("\u2014"))
        }

        val dbSource = File(projectRoot, "app/src/main/java/com/example/data/LumaDatabase.kt").readText()
        assertTrue(dbSource.contains("version = 7"))
        assertTrue(dbSource.contains("MIGRATION_5_6"))
        assertTrue(dbSource.contains("MIGRATION_6_7"))
        assertTrue(dbSource.contains("watch_my_list"))
        assertTrue(dbSource.contains("watch_progress"))
        assertTrue(dbSource.contains("watch_history"))
        assertTrue(dbSource.contains("watch_domain_cache"))
        assertTrue(dbSource.contains("watch_offline_videos"))

        val gradle = File(projectRoot, "app/build.gradle.kts").readText()
        assertTrue(gradle.contains("""applicationId = "com.aistudio.lumabrowser.k7m2vx""""))
        assertTrue(gradle.contains("versionCode = 46"))
        assertTrue(gradle.contains("""versionName = "1.2.43""""))
    }
}
