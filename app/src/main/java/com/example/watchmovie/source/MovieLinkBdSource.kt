package com.example.watchmovie.source

import com.example.watchmovie.data.WatchMovieRepository
import com.example.watchmovie.model.DomainResolutionStatus
import com.example.watchmovie.model.WatchCatalogSnapshot
import com.example.watchmovie.model.WatchCategory
import com.example.watchmovie.model.WatchMediaDetail
import com.example.watchmovie.model.WatchMediaItem
import com.example.watchmovie.model.WatchMediaType
import com.example.watchmovie.model.WatchStreamSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import java.net.URI
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * Reusable catalog source implementation.
 * Races [MovieLinkBdDomainResolver.PRIMARY_MIRROR_URL] and
 * [MovieLinkBdDomainResolver.SECONDARY_MIRROR_URL] to select the fastest healthy server,
 * caches the active endpoint in Room, transparently fails over across mirrors on every
 * catalog/category/search/detail fetch with cooldown tracking, extracts direct playable
 * media links on demand via [StreamLinkResolver], and filters search results strictly by relevance.
 */
class MovieLinkBdSource(
    private val repository: WatchMovieRepository,
    private val resolver: MovieLinkBdDomainResolver = MovieLinkBdDomainResolver(
        fallbackCatalogUrls = MovieLinkBdDomainResolver.DEFAULT_MIRROR_URLS,
        preferFastestMirrorFirst = true
    ),
    private val httpFetcher: (String) -> HttpFetchResult = MovieLinkBdDomainResolver::defaultHttpFetch,
    private val streamResolver: StreamLinkResolver = StreamLinkResolver(),
    private val mirrorUrls: List<String> = MovieLinkBdDomainResolver.DEFAULT_MIRROR_URLS,
    private val publicAddressChecker: (String) -> Boolean = SafeUrlValidator::resolvesToPublicAddress,
    private val clockMs: () -> Long = System::currentTimeMillis
) : MovieSource {

    override val sourceKey: String = MovieLinkBdDomainResolver.SOURCE_KEY
    override val entryUrl: String = MovieLinkBdDomainResolver.CANONICAL_ENTRY_URL

    @Volatile
    private var lastResolution: DomainResolutionStatus = DomainResolutionStatus.Idle

    @Volatile
    private var cachedSnapshot: WatchCatalogSnapshot? = null

    private val mirrorFailedAtMs = ConcurrentHashMap<String, Long>()
    private val mirrorLatencyMs = ConcurrentHashMap<String, Long>()
    private val detailCache = object : LinkedHashMap<String, Pair<Long, WatchMediaDetail>>(MAX_DETAIL_CACHE_ENTRIES, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Pair<Long, WatchMediaDetail>>?): Boolean {
            return size > MAX_DETAIL_CACHE_ENTRIES
        }
    }

    private val normalizedMirrorOrigins: List<String> by lazy {
        mirrorUrls.mapNotNull { SafeUrlValidator.extractOrigin(it) }.distinctBy { it.lowercase(Locale.US) }
    }

    fun currentResolution(): DomainResolutionStatus = lastResolution

    override suspend fun resolveDomain(forceRefresh: Boolean): DomainResolutionStatus =
        withContext(Dispatchers.IO) {
            val cached = repository.getCachedDomain(sourceKey)?.resolvedBaseUrl
            val existing = lastResolution
            if (!forceRefresh && existing is DomainResolutionStatus.Resolved && !isMirrorInCooldown(existing.baseUrl)) {
                return@withContext existing
            }
            val result = resolver.resolve(cachedBaseUrl = cached, nowMs = clockMs())
            lastResolution = result
            if (result is DomainResolutionStatus.Resolved) {
                mirrorFailedAtMs.remove(normalizeOriginKey(result.baseUrl))
                resolver.lastMeasuredLatencyMs(result.baseUrl)?.let { latency ->
                    mirrorLatencyMs[normalizeOriginKey(result.baseUrl)] = latency
                }
                repository.saveCachedDomain(
                    sourceKey = sourceKey,
                    baseUrl = result.baseUrl,
                    verifiedAtMs = result.verifiedAtMs
                )
            }
            result
        }

    override suspend fun loadHomeCatalog(forceRefresh: Boolean): Result<WatchCatalogSnapshot> =
        withContext(Dispatchers.IO) {
            val ageMs = clockMs() - (cachedSnapshot?.fetchedAtMs ?: 0L)
            if (!forceRefresh && cachedSnapshot != null && ageMs < CATALOG_TTL_MS) {
                return@withContext Result.success(cachedSnapshot!!)
            }

            val resolution = resolveDomain(forceRefresh = forceRefresh || lastResolution !is DomainResolutionStatus.Resolved)
            val baseUrl = when (resolution) {
                is DomainResolutionStatus.Resolved -> resolution.baseUrl
                is DomainResolutionStatus.ChallengeRequired -> {
                    return@withContext Result.failure(WatchSourceException(resolution.reason, resolution))
                }
                is DomainResolutionStatus.Unavailable -> {
                    return@withContext Result.failure(WatchSourceException(resolution.reason, resolution))
                }
                DomainResolutionStatus.Idle,
                DomainResolutionStatus.Resolving -> {
                    return@withContext Result.failure(WatchSourceException("Source resolution in progress.", resolution))
                }
            }

            var activeBaseUrl = baseUrl
            var homeResult = fetchHtmlWithMirrorFailover(activeBaseUrl)
            var homeHtml: String? = null
            var homeItems: List<WatchMediaItem> = emptyList()

            if (homeResult != null) {
                val (effectiveUrl, body) = homeResult
                activeBaseUrl = SafeUrlValidator.extractOrigin(effectiveUrl) ?: activeBaseUrl
                homeHtml = body
                homeItems = MovieLinkBdHtmlParser.parseListingItems(body, activeBaseUrl)
            }

            if (homeItems.isEmpty()) {
                val alternateMirrors = orderedMirrors(preferredOrigin = activeBaseUrl)
                    .filterNot { it.equals(activeBaseUrl, ignoreCase = true) }
                for (candidate in alternateMirrors) {
                    val fbHtml = fetchHtmlSafe(candidate) ?: continue
                    val fbItems = MovieLinkBdHtmlParser.parseListingItems(fbHtml, candidate)
                    if (fbItems.isNotEmpty()) {
                        activeBaseUrl = candidate
                        homeHtml = fbHtml
                        homeItems = fbItems
                        promoteMirror(candidate)
                        break
                    } else {
                        markMirrorFailed(candidate)
                    }
                }
            }

            if (homeHtml == null) {
                val retryRes = resolveDomain(forceRefresh = true)
                val retryBase = (retryRes as? DomainResolutionStatus.Resolved)?.baseUrl
                    ?: return@withContext Result.failure(
                        WatchSourceException("Unable to load movies right now. Please try again.", retryRes)
                    )
                val retryFetch = fetchHtmlWithMirrorFailover(retryBase)
                    ?: return@withContext Result.failure(
                        WatchSourceException("Unable to load movies right now. Please try again.", retryRes)
                    )
                activeBaseUrl = SafeUrlValidator.extractOrigin(retryFetch.first) ?: retryBase
                homeHtml = retryFetch.second
                homeItems = MovieLinkBdHtmlParser.parseListingItems(homeHtml, activeBaseUrl)
            }

            val priorityCategories = listOf(
                WatchCategory.POPULAR_BANGLA_MOVIES,
                WatchCategory.BANGLA_DUBBED,
                WatchCategory.BANGLA_SERIES,
                WatchCategory.OTT,
                WatchCategory.HINDI_MOVIES,
                WatchCategory.SOUTH_INDIAN,
                WatchCategory.ENGLISH_MOVIES,
                WatchCategory.DUAL_AUDIO,
                WatchCategory.KOREAN_DRAMAS,
                WatchCategory.ANIME
            )
            val extraByCategory = coroutineScope {
                priorityCategories.map { cat ->
                    async {
                        cat to loadCategoryInternal(activeBaseUrl, cat, page = 1)
                    }
                }.awaitAll().toMap()
            }

            val mergedItems = (homeItems + extraByCategory.values.flatten()).distinctBy { it.id }
            if (mergedItems.isEmpty()) {
                return@withContext Result.failure(
                    WatchSourceException(
                        "Unable to load movies right now. Please retry.",
                        lastResolution
                    )
                )
            }
            val categorized = MovieLinkBdHtmlParser.categorizeCatalog(mergedItems, extraByCategory)
            val hero = categorized[WatchCategory.POPULAR_BANGLA_MOVIES]?.firstOrNull()
                ?: categorized[WatchCategory.BANGLA_DUBBED]?.firstOrNull()
                ?: categorized[WatchCategory.BANGLA_SERIES]?.firstOrNull()
                ?: mergedItems.firstOrNull()

            val effectiveOrigin = (lastResolution as? DomainResolutionStatus.Resolved)?.baseUrl ?: activeBaseUrl
            val snapshot = WatchCatalogSnapshot(
                sourceBaseUrl = effectiveOrigin,
                sourceHost = SafeUrlValidator.extractHost(effectiveOrigin),
                heroItem = hero,
                categories = categorized,
                allItems = mergedItems,
                fetchedAtMs = clockMs()
            )
            cachedSnapshot = snapshot
            Result.success(snapshot)
        }

    override suspend fun loadCategory(category: WatchCategory, page: Int): Result<List<WatchMediaItem>> =
        withContext(Dispatchers.IO) {
            val baseUrl = ensureActiveBaseUrl()
                ?: return@withContext Result.failure(WatchSourceException("Source unavailable.", lastResolution))
            Result.success(loadCategoryInternal(baseUrl, category, page))
        }

    private suspend fun loadCategoryInternal(baseUrl: String, category: WatchCategory, page: Int): List<WatchMediaItem> {
        for (hint in category.pathHints) {
            val suffix = if (page > 1 && hint.isNotBlank()) "${hint.trimEnd('/')}/page/$page/" else hint
            val url = SafeUrlValidator.resolveAgainst(baseUrl, suffix) ?: continue
            val (effectiveUrl, html) = fetchHtmlWithMirrorFailover(url) ?: continue
            val effectiveBase = SafeUrlValidator.extractOrigin(effectiveUrl) ?: baseUrl
            val parsed = MovieLinkBdHtmlParser.parseListingItems(html, effectiveBase, defaultCategory = category)
            if (parsed.isNotEmpty()) return parsed
        }
        return emptyList()
    }

    override suspend fun search(query: String, page: Int): Result<List<WatchMediaItem>> =
        withContext(Dispatchers.IO) {
            val clean = query.trim()
            if (clean.length < 2) return@withContext Result.success(emptyList())
            val baseUrl = ensureActiveBaseUrl()
                ?: return@withContext Result.failure(WatchSourceException("Search is temporarily unavailable.", lastResolution))
            val encoded = URLEncoder.encode(clean, Charsets.UTF_8.name())
            val slug = URLEncoder.encode(clean.replace(Regex("""\s+"""), "+"), Charsets.UTF_8.name())
            val searchCandidates = if (page > 1) {
                listOf("search?q=$encoded&page=$page", "page/$page/?s=$encoded", "search/$encoded/page/$page/")
            } else {
                listOf("search?q=$encoded", "?s=$encoded", "search/$encoded/", "?s=$slug")
            }.distinct()

            var anySucceeded = false
            val collected = mutableListOf<WatchMediaItem>()
            for (path in searchCandidates) {
                val activeBase = (lastResolution as? DomainResolutionStatus.Resolved)?.baseUrl ?: baseUrl
                val url = SafeUrlValidator.resolveAgainst(activeBase, path) ?: continue
                val (effectiveUrl, html) = fetchHtmlWithMirrorFailover(url) ?: continue
                anySucceeded = true
                val effectiveBase = SafeUrlValidator.extractOrigin(effectiveUrl) ?: activeBase
                val parsed = MovieLinkBdHtmlParser.parseSearchResultItems(html, effectiveBase, clean)
                if (parsed.isNotEmpty()) {
                    collected.addAll(parsed)
                    if (collected.size >= 8) break
                }
            }
            if (!anySucceeded) {
                return@withContext Result.failure(WatchSourceException("Search request failed. Please try again.", lastResolution))
            }
            Result.success(WatchSearchMatcher.rankAndFilter(collected, clean))
        }

    override suspend fun fetchDetail(item: WatchMediaItem): Result<WatchMediaDetail> =
        withContext(Dispatchers.IO) {
            val nowMs = clockMs()
            val cachedEntry = synchronized(detailCache) { detailCache[item.id] }
            if (cachedEntry != null && (nowMs - cachedEntry.first) in 0L until DETAIL_CACHE_TTL_MS) {
                return@withContext Result.success(cachedEntry.second)
            }

            val targetUrl = item.detailUrl
            if (!SafeUrlValidator.isSafeHttpsUrl(targetUrl)) {
                return@withContext Result.failure(WatchSourceException("Title details are unavailable.", lastResolution))
            }
            val (effectiveDetailUrl, html) = fetchHtmlWithMirrorFailover(targetUrl)
                ?: return@withContext Result.failure(WatchSourceException("Could not load details right now.", lastResolution))
            val baseUrl = SafeUrlValidator.extractOrigin(effectiveDetailUrl) ?: effectiveDetailUrl
            val detail = try {
                MovieLinkBdHtmlParser.parseDetailPage(html, item, baseUrl)
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                return@withContext Result.failure(WatchSourceException("Could not parse details for this title.", lastResolution))
            }

            val treatAsSeriesHint = item.mediaType == WatchMediaType.SERIES ||
                detail.item.mediaType == WatchMediaType.SERIES ||
                effectiveDetailUrl.contains("/series/", ignoreCase = true) ||
                detail.seasons.isNotEmpty()

            // Fetch embedded player frame (/p/<token>) to extract direct HLS + MP4 fallback streams
            // and full episode lists (window.__PD2).
            val enrichedDetail = try {
                val playerIframeUrl = Pd2PayloadParser.findPlayerIframeUrl(html, effectiveDetailUrl)
                if (playerIframeUrl != null) {
                    val playerPair = fetchPlayerHtmlSafe(playerIframeUrl, referer = effectiveDetailUrl)
                    if (playerPair != null) {
                        val (effectivePlayerUrl, playerHtml) = playerPair
                        val pd2 = Pd2PayloadParser.parseFromHtml(
                            html = playerHtml,
                            playerUrl = effectivePlayerUrl,
                            treatAsSeriesHint = treatAsSeriesHint
                        )
                        if (pd2 != null && !pd2.notReady) {
                            val totalPd2Episodes = pd2.seasons.sumOf { it.episodes.size }
                            when {
                                totalPd2Episodes >= 1 && (pd2.isSeries || treatAsSeriesHint) -> {
                                    val mergedSubs = (pd2.subtitles + detail.subtitles).distinctBy { it.url }
                                    val firstEpStreams = pd2.seasons.first().episodes.firstOrNull()?.streams.orEmpty()
                                    val mergedStreams = (firstEpStreams + detail.streams).distinctBy { it.url }
                                    detail.copy(
                                        item = detail.item.copy(mediaType = WatchMediaType.SERIES),
                                        seasons = pd2.seasons,
                                        streams = mergedStreams,
                                        subtitles = mergedSubs
                                    )
                                }
                                pd2.movieStreams.isNotEmpty() -> {
                                    val mergedSubs = (pd2.subtitles + detail.subtitles).distinctBy { it.url }
                                    val mergedStreams = (pd2.movieStreams + detail.streams).distinctBy { it.url }
                                    detail.copy(
                                        item = detail.item.copy(mediaType = WatchMediaType.MOVIE),
                                        seasons = detail.seasons,
                                        streams = mergedStreams,
                                        subtitles = mergedSubs
                                    )
                                }
                                totalPd2Episodes == 1 -> {
                                    val onlyEp = pd2.seasons.first().episodes.first()
                                    val mergedSubs = (onlyEp.subtitles + pd2.subtitles + detail.subtitles).distinctBy { it.url }
                                    val mergedStreams = (onlyEp.streams + detail.streams).distinctBy { it.url }
                                    detail.copy(
                                        item = detail.item.copy(mediaType = WatchMediaType.MOVIE),
                                        seasons = detail.seasons,
                                        streams = mergedStreams,
                                        subtitles = mergedSubs
                                    )
                                }
                                else -> detail
                            }
                        } else {
                            detail
                        }
                    } else {
                        detail
                    }
                } else {
                    detail
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                detail
            }

            // Preserve the caller's original item ID so My List / History / Continue Watching keys never drift.
            val stableDetail = enrichedDetail.copy(
                item = enrichedDetail.item.copy(id = item.id)
            )
            synchronized(detailCache) {
                detailCache[item.id] = clockMs() to stableDetail
            }
            Result.success(stableDetail)
        }

    override suspend fun resolvePlayableStream(
        candidates: List<WatchStreamSource>,
        pageReferer: String?
    ): ResolvedMediaStream? = withContext(Dispatchers.IO) {
        streamResolver.resolveBestStream(candidates, pageReferer)
    }

    private suspend fun ensureActiveBaseUrl(): String? {
        val current = lastResolution
        if (current is DomainResolutionStatus.Resolved && !isMirrorInCooldown(current.baseUrl)) {
            return current.baseUrl
        }
        val res = resolveDomain(forceRefresh = true)
        return (res as? DomainResolutionStatus.Resolved)?.baseUrl
    }

    internal suspend fun fetchHtmlWithMirrorFailover(url: String): Pair<String, String>? {
        val originalOrigin = SafeUrlValidator.extractOrigin(url)
        val candidates = buildFailoverUrlsFor(url)
        var lastChallenge: Pair<String, String>? = null

        for (candidateUrl in candidates) {
            val candidateOrigin = SafeUrlValidator.extractOrigin(candidateUrl)
            val startedMs = clockMs()
            val outcome = fetchHtmlOutcome(candidateUrl)
            when (outcome) {
                is FetchOutcome.Success -> {
                    val elapsedMs = (clockMs() - startedMs).coerceAtLeast(0L)
                    val respondedOrigin = SafeUrlValidator.extractOrigin(outcome.finalUrl) ?: candidateOrigin
                    if (respondedOrigin != null) {
                        mirrorFailedAtMs.remove(normalizeOriginKey(respondedOrigin))
                        mirrorLatencyMs[normalizeOriginKey(respondedOrigin)] = elapsedMs
                    }
                    if (candidateOrigin != null) {
                        mirrorFailedAtMs.remove(normalizeOriginKey(candidateOrigin))
                        mirrorLatencyMs[normalizeOriginKey(candidateOrigin)] = elapsedMs
                    }
                    if (respondedOrigin != null &&
                        originalOrigin != null &&
                        !respondedOrigin.equals(originalOrigin, ignoreCase = true) &&
                        isKnownMirrorOrigin(respondedOrigin)
                    ) {
                        promoteMirror(respondedOrigin)
                    }
                    return outcome.finalUrl to outcome.body
                }
                is FetchOutcome.Challenge -> {
                    candidateOrigin?.let { markMirrorFailed(it) }
                    lastChallenge = outcome.targetUrl to outcome.reason
                }
                FetchOutcome.Failed -> {
                    candidateOrigin?.let { markMirrorFailed(it) }
                }
            }
        }

        if (lastChallenge != null) {
            lastResolution = DomainResolutionStatus.ChallengeRequired(
                targetUrl = lastChallenge.first,
                reason = lastChallenge.second,
                cachedBaseUrl = (lastResolution as? DomainResolutionStatus.Resolved)?.baseUrl
            )
        }
        return null
    }

    internal fun buildFailoverUrlsFor(url: String): List<String> {
        val originalOrigin = SafeUrlValidator.extractOrigin(url) ?: return listOf(url)
        if (!isKnownMirrorOrigin(originalOrigin)) {
            return listOf(url)
        }
        val orderedOrigins = orderedMirrors(preferredOrigin = originalOrigin)
        val urls = orderedOrigins.mapNotNull { origin ->
            if (origin.equals(originalOrigin, ignoreCase = true)) {
                url
            } else {
                rewriteUrlToMirror(url, origin)
            }
        }.distinctBy { it.lowercase(Locale.US) }
        return urls.ifEmpty { listOf(url) }
    }

    private fun orderedMirrors(preferredOrigin: String?): List<String> {
        val pool = buildList {
            preferredOrigin?.let { SafeUrlValidator.extractOrigin(it) }?.let { add(it) }
            addAll(normalizedMirrorOrigins)
        }.distinctBy { it.lowercase(Locale.US) }

        val (healthy, coolingDown) = pool.partition { !isMirrorInCooldown(it) }
        val sortedHealthy = healthy.sortedWith(
            compareBy<String>(
                { origin -> if (preferredOrigin != null && origin.equals(preferredOrigin, ignoreCase = true)) 0 else 1 },
                { origin -> mirrorLatencyMs[normalizeOriginKey(origin)] ?: Long.MAX_VALUE }
            )
        )
        return sortedHealthy + coolingDown
    }

    private fun isKnownMirrorOrigin(origin: String): Boolean {
        val key = normalizeOriginKey(origin)
        if (normalizedMirrorOrigins.any { normalizeOriginKey(it) == key }) return true
        val resolvedOrigin = (lastResolution as? DomainResolutionStatus.Resolved)?.baseUrl
        if (resolvedOrigin != null && normalizeOriginKey(resolvedOrigin) == key) return true
        return MovieLinkBdDomainResolver.isMovieLinkMirrorHost(origin)
    }

    internal fun rewriteUrlToMirror(url: String, mirrorOrigin: String): String? {
        val targetUri = runCatching { URI(mirrorOrigin.trim()) }.getOrNull() ?: return null
        val srcUri = runCatching { URI(url.trim()) }.getOrNull() ?: return null
        val targetHost = targetUri.host?.lowercase(Locale.US)?.trim().orEmpty()
        if (targetHost.isBlank()) return null
        val portPart = if (targetUri.port != -1 && targetUri.port != 443) ":${targetUri.port}" else ""
        val path = srcUri.rawPath.orEmpty().ifEmpty { "/" }
        val query = srcUri.rawQuery?.let { "?$it" }.orEmpty()
        val fragment = srcUri.rawFragment?.let { "#$it" }.orEmpty()
        val rewritten = "https://$targetHost$portPart$path$query$fragment"
        return rewritten.takeIf { SafeUrlValidator.isSafeHttpsUrl(it) }
    }

    private fun isMirrorInCooldown(urlOrOrigin: String): Boolean {
        val failedAt = mirrorFailedAtMs[normalizeOriginKey(urlOrOrigin)] ?: return false
        val elapsed = clockMs() - failedAt
        return elapsed in 0L until MIRROR_COOLDOWN_MS
    }

    private fun markMirrorFailed(urlOrOrigin: String) {
        mirrorFailedAtMs[normalizeOriginKey(urlOrOrigin)] = clockMs()
    }

    private suspend fun promoteMirror(originUrl: String) {
        val verifiedOrigin = SafeUrlValidator.extractOrigin(originUrl) ?: return
        val now = clockMs()
        mirrorFailedAtMs.remove(normalizeOriginKey(verifiedOrigin))
        lastResolution = DomainResolutionStatus.Resolved(
            baseUrl = verifiedOrigin,
            host = SafeUrlValidator.extractHost(verifiedOrigin),
            verifiedAtMs = now,
            redirectedFromEntry = !verifiedOrigin.equals(SafeUrlValidator.extractOrigin(entryUrl), ignoreCase = true)
        )
        repository.saveCachedDomain(sourceKey, verifiedOrigin, now)
    }

    private fun normalizeOriginKey(urlOrOrigin: String): String {
        return (SafeUrlValidator.extractOrigin(urlOrOrigin) ?: urlOrOrigin.trim()).lowercase(Locale.US)
    }

    private sealed interface FetchOutcome {
        data class Success(val finalUrl: String, val body: String) : FetchOutcome
        data class Challenge(val targetUrl: String, val reason: String) : FetchOutcome
        data object Failed : FetchOutcome
    }

    private fun fetchHtmlSafe(url: String): String? {
        return (fetchHtmlOutcome(url) as? FetchOutcome.Success)?.body
    }

    private fun fetchHtmlOutcome(url: String): FetchOutcome {
        var currentUrl = url
        val visited = mutableSetOf<String>()
        var hops = 0
        while (hops < MAX_FETCH_REDIRECTS) {
            if (!visited.add(currentUrl)) return FetchOutcome.Failed
            val host = SafeUrlValidator.extractHost(currentUrl)
            if (!SafeUrlValidator.isSafeHttpsUrl(currentUrl) || !publicAddressChecker(host)) {
                return FetchOutcome.Failed
            }
            val resp = runCatching { httpFetcher(currentUrl) }.getOrNull() ?: return FetchOutcome.Failed
            if (resp.statusCode in 300..399 && !resp.locationHeader.isNullOrBlank()) {
                val next = SafeUrlValidator.resolveAgainst(currentUrl, resp.locationHeader) ?: return FetchOutcome.Failed
                currentUrl = next
                hops++
                continue
            }
            if (resolver.isChallengePage(resp.statusCode, resp.body)) {
                return FetchOutcome.Challenge(
                    targetUrl = resp.finalUrl.ifBlank { currentUrl },
                    reason = "Service verification required. Please retry shortly."
                )
            }
            if (resp.statusCode !in 200..299 || resp.body.isBlank()) return FetchOutcome.Failed
            val effectiveUrl = resp.finalUrl.ifBlank { currentUrl }
            return FetchOutcome.Success(finalUrl = effectiveUrl, body = resp.body)
        }
        return FetchOutcome.Failed
    }

    private fun fetchPlayerHtmlSafe(url: String, referer: String?): Pair<String, String>? {
        val candidates = buildFailoverUrlsFor(url)
        val refererOrigin = referer?.let { SafeUrlValidator.extractOrigin(it) }
        for (candidate in candidates) {
            val candidateOrigin = SafeUrlValidator.extractOrigin(candidate)
            val candidateReferer = when {
                referer.isNullOrBlank() -> candidateOrigin
                candidateOrigin != null && refererOrigin != null &&
                    !candidateOrigin.equals(refererOrigin, ignoreCase = true) -> {
                    rewriteUrlToMirror(referer, candidateOrigin) ?: candidateOrigin
                }
                else -> referer
            }
            val result = fetchSinglePlayerHtml(candidate, candidateReferer)
            if (result != null) {
                return result
            }
            if (candidateOrigin != null && isKnownMirrorOrigin(candidateOrigin)) {
                markMirrorFailed(candidateOrigin)
            }
        }
        return null
    }

    private fun fetchSinglePlayerHtml(url: String, referer: String?): Pair<String, String>? {
        var currentUrl = url
        var currentReferer = referer
        val visited = mutableSetOf<String>()
        var hops = 0
        while (hops < MAX_FETCH_REDIRECTS) {
            if (!visited.add(currentUrl)) return null
            val host = SafeUrlValidator.extractHost(currentUrl)
            if (!SafeUrlValidator.isSafeHttpsUrl(currentUrl) || !publicAddressChecker(host)) {
                return null
            }
            val resp = runCatching { streamResolver.fetchProbe(currentUrl, currentReferer) }.getOrNull()
                ?: return null
            if (resp.statusCode in 300..399 && !resp.locationHeader.isNullOrBlank()) {
                val next = SafeUrlValidator.resolveAgainst(currentUrl, resp.locationHeader) ?: return null
                currentReferer = currentUrl
                currentUrl = next
                hops++
                continue
            }
            val effectiveUrl = resp.finalUrl.ifBlank { currentUrl }
            if (resolver.isChallengePage(resp.statusCode, resp.body)) {
                return null
            }
            if (resp.statusCode !in 200..299 || resp.body.isBlank()) return null
            return effectiveUrl to resp.body
        }
        return null
    }

    companion object {
        private const val CATALOG_TTL_MS = 5 * 60 * 1000L
        private const val DETAIL_CACHE_TTL_MS = 2 * 60 * 1000L
        private const val MAX_DETAIL_CACHE_ENTRIES = 40
        private const val MAX_FETCH_REDIRECTS = 5
        internal const val MIRROR_COOLDOWN_MS = 90_000L
    }
}

class WatchSourceException(
    message: String,
    val resolutionStatus: DomainResolutionStatus
) : Exception(message)
