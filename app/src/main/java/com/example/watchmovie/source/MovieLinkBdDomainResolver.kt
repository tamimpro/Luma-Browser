package com.example.watchmovie.source

import com.example.watchmovie.model.DomainResolutionStatus
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutorCompletionService
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

data class HttpFetchResult(
    val statusCode: Int,
    val finalUrl: String,
    val locationHeader: String?,
    val contentType: String,
    val body: String
)

/**
 * Dynamically discovers the currently active MovieLinkBD library domain.
 * Supports racing the configured active mirrors ([PRIMARY_MIRROR_URL] and
 * [SECONDARY_MIRROR_URL]) in parallel so Watch Movie always selects the fastest
 * healthy server and automatically fails over when one mirror is unreachable.
 */
class MovieLinkBdDomainResolver(
    private val entryUrl: String = CANONICAL_ENTRY_URL,
    private val fallbackCatalogUrl: String? = KNOWN_ACTIVE_FALLBACK_URL,
    private val httpFetcher: (String) -> HttpFetchResult = ::defaultHttpFetch,
    private val publicAddressChecker: (String) -> Boolean = SafeUrlValidator::resolvesToPublicAddress,
    private val fallbackCatalogUrls: List<String> = listOfNotNull(fallbackCatalogUrl),
    private val preferFastestMirrorFirst: Boolean = false,
    private val maxRaceDurationMs: Long = DEFAULT_RACE_TIMEOUT_MS,
    private val nanoClock: () -> Long = System::nanoTime
) {

    private val measuredLatenciesMs = ConcurrentHashMap<String, Long>()

    fun lastMeasuredLatencyMs(urlOrOrigin: String): Long? {
        val origin = SafeUrlValidator.extractOrigin(urlOrOrigin) ?: return null
        return measuredLatenciesMs[origin]
    }

    fun resolve(cachedBaseUrl: String? = null, nowMs: Long = System.currentTimeMillis()): DomainResolutionStatus {
        val mirrorCandidates = buildMirrorCandidates(cachedBaseUrl = cachedBaseUrl, includeCached = false)

        if (preferFastestMirrorFirst && mirrorCandidates.isNotEmpty()) {
            val fastest = resolveFastestMirror(mirrorCandidates, nowMs)
            if (fastest != null) {
                return fastest
            }
        }

        var currentUrl = entryUrl
        val visited = mutableSetOf<String>()
        var hops = 0
        var lastError = ""
        var lastChallengeUrl: String? = null
        var unsafeRedirectBlocked = false

        while (hops < MAX_REDIRECT_HOPS) {
            if (!visited.add(currentUrl)) break
            val host = SafeUrlValidator.extractHost(currentUrl)
            if (!SafeUrlValidator.isSafeHttpsUrl(currentUrl) || !publicAddressChecker(host)) {
                lastError = "Destination URL failed safety validation."
                unsafeRedirectBlocked = true
                break
            }

            val resp = runCatching { httpFetcher(currentUrl) }
                .getOrElse { ex ->
                    lastError = ex.message?.takeIf { it.isNotBlank() } ?: "Could not reach $host."
                    break
                }

            if (resp.statusCode in 300..399 && !resp.locationHeader.isNullOrBlank()) {
                val next = SafeUrlValidator.resolveAgainst(currentUrl, resp.locationHeader)
                if (next == null) {
                    lastError = "Redirect target was invalid or insecure."
                    unsafeRedirectBlocked = true
                    break
                }
                currentUrl = next
                hops++
                continue
            }

            val body = resp.body

            if (isChallengePage(resp.statusCode, body)) {
                lastChallengeUrl = resp.finalUrl.ifBlank { currentUrl }
                val embedded = extractNextRedirectFromHtml(lastChallengeUrl, body)
                if (embedded != null && embedded !in visited) {
                    currentUrl = embedded
                    hops++
                    continue
                }
                break
            }

            if (resp.statusCode !in 200..299 || body.isBlank()) {
                lastError = "Unable to connect right now (HTTP ${resp.statusCode})."
                break
            }

            val nextHtmlRedirect = extractNextRedirectFromHtml(currentUrl, body)
            if (nextHtmlRedirect != null &&
                nextHtmlRedirect !in visited &&
                !looksLikeMovieLibraryPage(body)
            ) {
                currentUrl = nextHtmlRedirect
                hops++
                continue
            }

            val finalOrigin = SafeUrlValidator.extractOrigin(resp.finalUrl.ifBlank { currentUrl })
            if (finalOrigin != null && looksLikeMovieLibraryPage(body)) {
                val finalHost = SafeUrlValidator.extractHost(finalOrigin)
                val entryOrigin = SafeUrlValidator.extractOrigin(entryUrl)
                return DomainResolutionStatus.Resolved(
                    baseUrl = finalOrigin,
                    host = finalHost,
                    verifiedAtMs = nowMs,
                    redirectedFromEntry = !finalOrigin.equals(entryOrigin, ignoreCase = true)
                )
            }

            if (nextHtmlRedirect != null && nextHtmlRedirect !in visited) {
                currentUrl = nextHtmlRedirect
                hops++
                continue
            }

            val anchorCount = ANCHOR_HREF_REGEX.findAll(body).count()
            val entryOrigin = SafeUrlValidator.extractOrigin(entryUrl)
            if (finalOrigin != null && !finalOrigin.equals(entryOrigin, ignoreCase = true) && anchorCount >= 8) {
                return DomainResolutionStatus.Resolved(
                    baseUrl = finalOrigin,
                    host = SafeUrlValidator.extractHost(finalOrigin),
                    verifiedAtMs = nowMs,
                    redirectedFromEntry = true
                )
            }

            lastError = "The destination page did not contain a verified movie catalog."
            break
        }

        // If the entry bridge did not yield a direct catalog (unless blocked for an unsafe redirect),
        // race the active fallback mirrors (and cached mirror) so Watch Movie picks the fastest healthy one.
        if (!unsafeRedirectBlocked) {
            val fallbackCandidates = buildMirrorCandidates(
                cachedBaseUrl = cachedBaseUrl,
                includeCached = true,
                excludeUrls = if (preferFastestMirrorFirst) mirrorCandidates.toSet() + visited else visited
            )
            if (fallbackCandidates.isNotEmpty()) {
                val fastestFallback = resolveFastestMirror(fallbackCandidates, nowMs)
                if (fastestFallback != null) {
                    return fastestFallback
                }
            }
        }

        if (lastChallengeUrl != null) {
            return DomainResolutionStatus.ChallengeRequired(
                targetUrl = lastChallengeUrl,
                reason = "Service verification required. Please retry shortly.",
                cachedBaseUrl = cachedBaseUrl?.takeIf { SafeUrlValidator.isSafeHttpsUrl(it) }
            )
        }

        return DomainResolutionStatus.Unavailable(
            entryUrl = entryUrl,
            reason = lastError.ifBlank { "Unable to load the movie library right now." },
            cachedBaseUrl = cachedBaseUrl?.takeIf { SafeUrlValidator.isSafeHttpsUrl(it) }
        )
    }

    /**
     * Probes the supplied mirror URLs in parallel and returns the first (fastest) mirror that
     * responds with a valid, non-challenge movie catalog. Falls back seamlessly to the remaining
     * mirror(s) if the fastest responder fails or returns an invalid page.
     */
    fun resolveFastestMirror(
        candidates: List<String>,
        nowMs: Long = System.currentTimeMillis()
    ): DomainResolutionStatus.Resolved? {
        val validCandidates = candidates
            .map { it.trim() }
            .filter { it.isNotBlank() && SafeUrlValidator.isSafeHttpsUrl(it) }
            .distinctBy { it.lowercase(Locale.US) }

        if (validCandidates.isEmpty()) return null

        if (validCandidates.size == 1) {
            return probeMirrorWithTiming(validCandidates.first(), nowMs)
        }

        val threadCounter = AtomicInteger(1)
        val executor = Executors.newFixedThreadPool(validCandidates.size) { runnable ->
            Thread(runnable, "watchmovie-mirror-race-${threadCounter.getAndIncrement()}").apply {
                isDaemon = true
            }
        }
        val completion = ExecutorCompletionService<DomainResolutionStatus.Resolved?>(executor)
        val futures = mutableListOf<Future<DomainResolutionStatus.Resolved?>>()
        try {
            for (candidate in validCandidates) {
                futures.add(completion.submit { probeMirrorWithTiming(candidate, nowMs) })
            }
            val deadlineNs = nanoClock() + TimeUnit.MILLISECONDS.toNanos(maxRaceDurationMs.coerceAtLeast(500L))
            var completed = 0
            while (completed < futures.size) {
                val remainingNs = deadlineNs - nanoClock()
                if (remainingNs <= 0L) break
                val next = runCatching { completion.poll(remainingNs, TimeUnit.NANOSECONDS) }.getOrNull() ?: break
                completed++
                val resolved = runCatching { next.get() }.getOrNull()
                if (resolved != null) {
                    return resolved
                }
            }
            return null
        } finally {
            futures.forEach { it.cancel(true) }
            executor.shutdownNow()
        }
    }

    private fun buildMirrorCandidates(
        cachedBaseUrl: String?,
        includeCached: Boolean,
        excludeUrls: Set<String> = emptySet()
    ): List<String> {
        val excludedLower = excludeUrls.map { it.trim().lowercase(Locale.US) }.toSet()
        val combined = buildList {
            fallbackCatalogUrls.forEach { add(it) }
            if (includeCached && !cachedBaseUrl.isNullOrBlank()) {
                add(cachedBaseUrl)
            }
        }
        return combined
            .map { it.trim() }
            .filter { it.isNotBlank() && it.lowercase(Locale.US) !in excludedLower }
            .distinctBy { it.lowercase(Locale.US) }
    }

    private fun probeMirrorWithTiming(candidateUrl: String, nowMs: Long): DomainResolutionStatus.Resolved? {
        val startedNs = nanoClock()
        val resolved = tryVerifyDirectCatalog(candidateUrl, nowMs, depth = 0, visited = mutableSetOf())
        if (resolved != null) {
            val elapsedMs = TimeUnit.NANOSECONDS.toMillis((nanoClock() - startedNs).coerceAtLeast(0L))
            val origin = SafeUrlValidator.extractOrigin(resolved.baseUrl)
            if (origin != null) {
                measuredLatenciesMs[origin] = elapsedMs
            }
            SafeUrlValidator.extractOrigin(candidateUrl)?.let { requestedOrigin ->
                measuredLatenciesMs[requestedOrigin] = elapsedMs
            }
        }
        return resolved
    }

    private fun tryVerifyDirectCatalog(
        candidateUrl: String,
        nowMs: Long,
        depth: Int,
        visited: MutableSet<String>
    ): DomainResolutionStatus.Resolved? {
        if (depth >= MAX_REDIRECT_HOPS) return null
        if (!visited.add(candidateUrl)) return null
        if (!SafeUrlValidator.isSafeHttpsUrl(candidateUrl)) return null
        val host = SafeUrlValidator.extractHost(candidateUrl)
        if (!publicAddressChecker(host)) return null
        val resp = runCatching { httpFetcher(candidateUrl) }.getOrNull() ?: return null
        if (resp.statusCode in 300..399 && !resp.locationHeader.isNullOrBlank()) {
            val next = SafeUrlValidator.resolveAgainst(candidateUrl, resp.locationHeader) ?: return null
            return tryVerifyDirectCatalog(next, nowMs, depth + 1, visited)
        }
        if (isChallengePage(resp.statusCode, resp.body)) return null
        if (resp.statusCode !in 200..299 || resp.body.isBlank()) return null
        val finalOrigin = SafeUrlValidator.extractOrigin(resp.finalUrl.ifBlank { candidateUrl }) ?: return null
        if (looksLikeMovieLibraryPage(resp.body)) {
            return DomainResolutionStatus.Resolved(
                baseUrl = finalOrigin,
                host = SafeUrlValidator.extractHost(finalOrigin),
                verifiedAtMs = nowMs,
                redirectedFromEntry = !finalOrigin.equals(SafeUrlValidator.extractOrigin(entryUrl), ignoreCase = true)
            )
        }
        val embeddedNext = extractNextRedirectFromHtml(resp.finalUrl.ifBlank { candidateUrl }, resp.body)
        if (embeddedNext != null && embeddedNext != candidateUrl) {
            return tryVerifyDirectCatalog(embeddedNext, nowMs, depth + 1, visited)
        }
        return null
    }

    fun extractNextRedirectFromHtml(baseUrl: String, html: String): String? {
        val currentHost = SafeUrlValidator.extractHost(baseUrl)

        META_REFRESH_REGEX.find(html)?.let { match ->
            val target = SafeUrlValidator.decodeHtmlEntities(match.groupValues[1].trim().trim('"', '\''))
            SafeUrlValidator.resolveAgainst(baseUrl, target)?.let { return it }
        }

        JS_LOCATION_REGEX.findAll(html).forEach { match ->
            val target = SafeUrlValidator.decodeHtmlEntities(match.groupValues[1].trim())
            val resolved = SafeUrlValidator.resolveAgainst(baseUrl, target) ?: return@forEach
            if (isLikelyMirrorUrl(resolved, currentHost)) return resolved
        }

        WINDOW_OPEN_REGEX.findAll(html).forEach { match ->
            val target = SafeUrlValidator.decodeHtmlEntities(match.groupValues[1].trim())
            val resolved = SafeUrlValidator.resolveAgainst(baseUrl, target) ?: return@forEach
            if (isLikelyMirrorUrl(resolved, currentHost)) return resolved
        }

        DATA_TARGET_REGEX.findAll(html).forEach { match ->
            val target = SafeUrlValidator.decodeHtmlEntities(match.groupValues[1].trim())
            val resolved = SafeUrlValidator.resolveAgainst(baseUrl, target) ?: return@forEach
            val candHost = SafeUrlValidator.extractHost(resolved)
            if (candHost.contains("movielink") && isLikelyMirrorUrl(resolved, currentHost)) {
                return resolved
            }
        }

        val scoredCandidates = mutableListOf<Pair<Int, String>>()
        BRIDGE_ANCHOR_REGEX.findAll(html).forEach { match ->
            val rawHref = SafeUrlValidator.decodeHtmlEntities(match.groupValues[1].trim())
            val label = match.groupValues[2].replace(TAG_STRIP_REGEX, " ").trim().lowercase(Locale.US)
            val resolved = SafeUrlValidator.resolveAgainst(baseUrl, rawHref) ?: return@forEach
            val candHost = SafeUrlValidator.extractHost(resolved)
            if (candHost.isBlank() || candHost == currentHost) return@forEach
            var score = 0
            if (candHost.contains("movielinkbd.cx") || candHost.contains("movielinkbd.tv")) score += 12
            if (candHost.contains("movielink")) score += 8
            if (label.contains("visit") || label.contains("enter") || label.contains("new domain") || label.contains("click here") || label.contains("new link") || label.contains("go to") || label.contains("latest")) {
                score += 6
            }
            if (label.contains("movie") || label.contains("movielink")) score += 4
            if (candHost.contains("telegram") || candHost.contains("t.me") || candHost.contains("facebook") || candHost.contains("twitter") || candHost.contains("instagram") || candHost.contains("google") || candHost.contains("youtube")) {
                score -= 20
            }
            if (score > 0) scoredCandidates.add(score to resolved)
        }
        return scoredCandidates.maxByOrNull { it.first }?.second
    }

    fun isChallengePage(statusCode: Int, html: String): Boolean {
        val lower = html.lowercase(Locale.US)
        if (statusCode == 403 || statusCode == 429 || statusCode == 503) {
            if (lower.contains("cloudflare") || lower.contains("cf-chl") || lower.contains("just a moment") || lower.contains("attention required") || lower.contains("turnstile")) {
                return true
            }
        }
        return lower.contains("__cf_chl_opt") ||
            lower.contains("cf-browser-verification") ||
            (lower.contains("<title>just a moment...</title>") && lower.contains("challenge-platform"))
    }

    fun looksLikeMovieLibraryPage(html: String): Boolean {
        val movieCards = MOVIE_CARD_MARKER_REGEX.findAll(html).count()
        if (movieCards >= 2) return true

        val detailLinks = DETAIL_LINK_MARKER_REGEX.findAll(html).count()
        if (detailLinks >= 3) return true

        val lower = html.lowercase(Locale.US)
        val indicators = listOf(
            "dual audio", "bangla", "1080p", "720p", "web-dl", "movie", "series", "season", "episode", "hdrip", "bollywood", "hollywood"
        )
        val hits = indicators.count { lower.contains(it) }
        val articles = ARTICLE_MARKER_REGEX.findAll(html).count()
        val images = IMG_SRC_MARKER_REGEX.findAll(html).count()
        return hits >= 2 && (articles >= 2 || (images >= 4 && detailLinks >= 2))
    }

    private fun isLikelyMirrorUrl(url: String, currentHost: String): Boolean {
        val host = SafeUrlValidator.extractHost(url)
        if (host.isBlank() || host == currentHost) return false
        if (host.contains("telegram") || host.contains("t.me") || host.contains("facebook") || host.contains("google")) {
            return false
        }
        return true
    }

    companion object {
        const val SOURCE_KEY = "movielinkbd"
        const val CANONICAL_ENTRY_URL = "https://movielinkbd.com/"
        const val PRIMARY_MIRROR_URL = "https://swr3u5.movielinkbd.cx/"
        const val SECONDARY_MIRROR_URL = "https://movielinkbd.tv/"
        val DEFAULT_MIRROR_URLS: List<String> = listOf(PRIMARY_MIRROR_URL, SECONDARY_MIRROR_URL)
        const val KNOWN_ACTIVE_FALLBACK_URL = PRIMARY_MIRROR_URL

        /**
         * Recognizes current and legacy MovieLinkBD mirror domains so saved items
         * from earlier app versions transparently rewrite and fail over to active mirrors.
         */
        fun isMovieLinkMirrorHost(hostOrUrl: String): Boolean {
            val extracted = SafeUrlValidator.extractHost(hostOrUrl)
                .ifBlank { hostOrUrl.trim().lowercase(Locale.US) }
                .trimEnd('.')
            if (extracted.isBlank()) return false
            return MIRROR_DOMAIN_SUFFIXES.any { suffix ->
                extracted == suffix || extracted.endsWith(".$suffix")
            }
        }

        private val MIRROR_DOMAIN_SUFFIXES = listOf(
            "movielinkbd.cx",
            "movielinkbd.tv",
            "movielinkbd.com",
            "movielinkbd.net",
            "movielinkbd.org",
            "movielinkbd.live",
            "movielinkbd.pro",
            "movielinkbd.top"
        )
        private const val MAX_REDIRECT_HOPS = 6
        private const val CONNECT_TIMEOUT_MS = 7_000
        private const val READ_TIMEOUT_MS = 10_000
        private const val DEFAULT_RACE_TIMEOUT_MS = 12_000L
        private const val MAX_BODY_BYTES = 2 * 1024 * 1024

        private val META_REFRESH_REGEX = Regex(
            """<meta[^>]*http-equiv\s*=\s*["']?refresh["']?[^>]*content\s*=\s*["'][^"']*url\s*=\s*([^"';>\s]+)""",
            RegexOption.IGNORE_CASE
        )
        private val JS_LOCATION_REGEX = Regex(
            """(?:window\.)?location(?:\.href|\.replace|\.assign)?\s*[=(]\s*["'](https?://[^"']+)["']""",
            RegexOption.IGNORE_CASE
        )
        private val WINDOW_OPEN_REGEX = Regex(
            """window\.open\s*\(\s*["'](https?://[^"']+)["']""",
            RegexOption.IGNORE_CASE
        )
        private val DATA_TARGET_REGEX = Regex(
            """\bdata-(?:url|href|link)\s*=\s*["'](https?://[^"']+)["']""",
            RegexOption.IGNORE_CASE
        )
        private val BRIDGE_ANCHOR_REGEX = Regex(
            """<a[^>]*href\s*=\s*["']([^"']+)["'][^>]*>([\s\S]*?)</a>""",
            RegexOption.IGNORE_CASE
        )
        private val TAG_STRIP_REGEX = Regex("""<[^>]+>""")
        private val ANCHOR_HREF_REGEX = Regex("""<a\s[^>]*href=""", RegexOption.IGNORE_CASE)
        private val MOVIE_CARD_MARKER_REGEX = Regex(
            """<div\b[^>]*class\s*=\s*["'][^"']*\b(?:movie-card|ml-item|film-item|poster-card)\b""",
            RegexOption.IGNORE_CASE
        )
        private val DETAIL_LINK_MARKER_REGEX = Regex(
            """href\s*=\s*["'][^"']*/(?:movie|series|drama|anime)/[A-Za-z0-9_-]{6,}""",
            RegexOption.IGNORE_CASE
        )
        private val ARTICLE_MARKER_REGEX = Regex("""<article\b""", RegexOption.IGNORE_CASE)
        private val IMG_SRC_MARKER_REGEX = Regex("""<img\b[^>]+(?:data-src|data-lazy-src|srcset|src)\s*=""", RegexOption.IGNORE_CASE)

        fun defaultHttpFetch(url: String): HttpFetchResult {
            val originReferer = SafeUrlValidator.extractOrigin(url) ?: CANONICAL_ENTRY_URL
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                requestMethod = "GET"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                useCaches = false
                setRequestProperty(
                    "User-Agent",
                    "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"
                )
                setRequestProperty("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                setRequestProperty("Accept-Language", "bn-BD,bn;q=0.9,en-US;q=0.8,en;q=0.7")
                setRequestProperty("Referer", originReferer)
            }
            return try {
                val code = conn.responseCode
                val location = conn.getHeaderField("Location")
                val contentType = conn.contentType.orEmpty()
                val stream = if (code >= 400) conn.errorStream else conn.inputStream
                val body = if (stream != null) {
                    BufferedInputStream(stream).use { input ->
                        val out = ByteArrayOutputStream()
                        val buf = ByteArray(8192)
                        var total = 0
                        while (total < MAX_BODY_BYTES) {
                            val n = input.read(buf, 0, minOf(buf.size, MAX_BODY_BYTES - total))
                            if (n <= 0) break
                            out.write(buf, 0, n)
                            total += n
                        }
                        out.toString(Charsets.UTF_8.name())
                    }
                } else {
                    ""
                }
                HttpFetchResult(
                    statusCode = code,
                    finalUrl = conn.url?.toString().orEmpty().ifBlank { url },
                    locationHeader = location,
                    contentType = contentType,
                    body = body
                )
            } finally {
                conn.disconnect()
            }
        }
    }
}
