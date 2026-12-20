package com.example.watchmovie.source

import com.example.watchmovie.data.WatchMovieRepository
import com.example.watchmovie.model.DomainResolutionStatus
import com.example.watchmovie.model.WatchCatalogSnapshot
import com.example.watchmovie.model.WatchCategory
import com.example.watchmovie.model.WatchMediaDetail
import com.example.watchmovie.model.WatchMediaItem
import com.example.watchmovie.model.WatchMediaType
import com.example.watchmovie.model.WatchStreamSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import java.net.URLEncoder

/**
 * Reusable catalog source implementation.
 * Resolves the active endpoint dynamically, caches it in Room, extracts direct playable media
 * links on demand via [StreamLinkResolver], and filters search results strictly by relevance.
 */
class MovieLinkBdSource(
    private val repository: WatchMovieRepository,
    private val resolver: MovieLinkBdDomainResolver = MovieLinkBdDomainResolver(),
    private val httpFetcher: (String) -> HttpFetchResult = MovieLinkBdDomainResolver::defaultHttpFetch,
    private val streamResolver: StreamLinkResolver = StreamLinkResolver()
) : MovieSource {

    override val sourceKey: String = MovieLinkBdDomainResolver.SOURCE_KEY
    override val entryUrl: String = MovieLinkBdDomainResolver.CANONICAL_ENTRY_URL

    @Volatile
    private var lastResolution: DomainResolutionStatus = DomainResolutionStatus.Idle

    @Volatile
    private var cachedSnapshot: WatchCatalogSnapshot? = null

    fun currentResolution(): DomainResolutionStatus = lastResolution

    override suspend fun resolveDomain(forceRefresh: Boolean): DomainResolutionStatus =
        withContext(Dispatchers.IO) {
            val cached = repository.getCachedDomain(sourceKey)?.resolvedBaseUrl
            if (!forceRefresh && lastResolution is DomainResolutionStatus.Resolved) {
                return@withContext lastResolution
            }
            val result = resolver.resolve(cachedBaseUrl = cached)
            lastResolution = result
            if (result is DomainResolutionStatus.Resolved) {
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
            val ageMs = System.currentTimeMillis() - (cachedSnapshot?.fetchedAtMs ?: 0L)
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
            var homeHtml = fetchHtmlSafe(activeBaseUrl)
            var homeItems = if (homeHtml != null) MovieLinkBdHtmlParser.parseListingItems(homeHtml, activeBaseUrl) else emptyList()

            if (homeItems.isEmpty()) {
                val fallbackUrl = MovieLinkBdDomainResolver.KNOWN_ACTIVE_FALLBACK_URL
                if (!activeBaseUrl.equals(fallbackUrl, ignoreCase = true)) {
                    val fbHtml = fetchHtmlSafe(fallbackUrl)
                    val fbItems = if (fbHtml != null) MovieLinkBdHtmlParser.parseListingItems(fbHtml, fallbackUrl) else emptyList()
                    if (fbItems.isNotEmpty()) {
                        activeBaseUrl = fallbackUrl
                        homeHtml = fbHtml
                        homeItems = fbItems
                        val verifiedOrigin = SafeUrlValidator.extractOrigin(fallbackUrl) ?: fallbackUrl
                        lastResolution = DomainResolutionStatus.Resolved(
                            baseUrl = verifiedOrigin,
                            host = SafeUrlValidator.extractHost(verifiedOrigin),
                            verifiedAtMs = System.currentTimeMillis(),
                            redirectedFromEntry = true
                        )
                        repository.saveCachedDomain(sourceKey, verifiedOrigin, System.currentTimeMillis())
                    }
                }
            }

            if (homeHtml == null) {
                val retryRes = resolveDomain(forceRefresh = true)
                val retryBase = (retryRes as? DomainResolutionStatus.Resolved)?.baseUrl
                    ?: return@withContext Result.failure(
                        WatchSourceException("Unable to load movies right now. Please try again.", retryRes)
                    )
                homeHtml = fetchHtmlSafe(retryBase)
                    ?: return@withContext Result.failure(
                        WatchSourceException("Unable to load movies right now. Please try again.", retryRes)
                    )
                activeBaseUrl = retryBase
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

            val snapshot = WatchCatalogSnapshot(
                sourceBaseUrl = activeBaseUrl,
                sourceHost = SafeUrlValidator.extractHost(activeBaseUrl),
                heroItem = hero,
                categories = categorized,
                allItems = mergedItems,
                fetchedAtMs = System.currentTimeMillis()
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

    private fun loadCategoryInternal(baseUrl: String, category: WatchCategory, page: Int): List<WatchMediaItem> {
        for (hint in category.pathHints) {
            val suffix = if (page > 1 && hint.isNotBlank()) "${hint.trimEnd('/')}/page/$page/" else hint
            val url = SafeUrlValidator.resolveAgainst(baseUrl, suffix) ?: continue
            val html = fetchHtmlSafe(url) ?: continue
            val parsed = MovieLinkBdHtmlParser.parseListingItems(html, baseUrl, defaultCategory = category)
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
                val url = SafeUrlValidator.resolveAgainst(baseUrl, path) ?: continue
                val html = fetchHtmlSafe(url) ?: continue
                anySucceeded = true
                val parsed = MovieLinkBdHtmlParser.parseSearchResultItems(html, baseUrl, clean)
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
            val targetUrl = item.detailUrl
            if (!SafeUrlValidator.isSafeHttpsUrl(targetUrl)) {
                return@withContext Result.failure(WatchSourceException("Title details are unavailable.", lastResolution))
            }
            val html = fetchHtmlSafe(targetUrl)
                ?: return@withContext Result.failure(WatchSourceException("Could not load details right now.", lastResolution))
            val baseUrl = SafeUrlValidator.extractOrigin(targetUrl) ?: targetUrl
            val detail = MovieLinkBdHtmlParser.parseDetailPage(html, item, baseUrl)

            // Fetch embedded player frame (/p/<token>) to extract direct HLS + MP4 fallback streams
            // and full episode lists (window.__PD2).
            val playerIframeUrl = Pd2PayloadParser.findPlayerIframeUrl(html, targetUrl)
            if (playerIframeUrl != null) {
                val playerPair = fetchPlayerHtmlSafe(playerIframeUrl, referer = targetUrl)
                if (playerPair != null) {
                    val (effectivePlayerUrl, playerHtml) = playerPair
                    val pd2 = Pd2PayloadParser.parseFromHtml(playerHtml, effectivePlayerUrl)
                    if (pd2 != null && !pd2.notReady) {
                        if (pd2.isSeries && pd2.seasons.isNotEmpty()) {
                            val mergedSubs = (pd2.subtitles + detail.subtitles).distinctBy { it.url }
                            val firstEpStreams = pd2.seasons.first().episodes.firstOrNull()?.streams.orEmpty()
                            val mergedStreams = (firstEpStreams + detail.streams).distinctBy { it.url }
                            return@withContext Result.success(
                                detail.copy(
                                    item = detail.item.copy(mediaType = WatchMediaType.SERIES),
                                    seasons = pd2.seasons,
                                    streams = mergedStreams,
                                    subtitles = mergedSubs
                                )
                            )
                        } else if (pd2.movieStreams.isNotEmpty()) {
                            val mergedSubs = (pd2.subtitles + detail.subtitles).distinctBy { it.url }
                            val mergedStreams = (pd2.movieStreams + detail.streams).distinctBy { it.url }
                            return@withContext Result.success(
                                detail.copy(
                                    streams = mergedStreams,
                                    subtitles = mergedSubs
                                )
                            )
                        }
                    }
                }
            }
            Result.success(detail)
        }

    override suspend fun resolvePlayableStream(
        candidates: List<WatchStreamSource>,
        pageReferer: String?
    ): ResolvedMediaStream? = withContext(Dispatchers.IO) {
        streamResolver.resolveBestStream(candidates, pageReferer)
    }

    private suspend fun ensureActiveBaseUrl(): String? {
        (lastResolution as? DomainResolutionStatus.Resolved)?.let { return it.baseUrl }
        val res = resolveDomain(forceRefresh = true)
        return (res as? DomainResolutionStatus.Resolved)?.baseUrl
    }

    private fun fetchHtmlSafe(url: String): String? {
        var currentUrl = url
        val visited = mutableSetOf<String>()
        var hops = 0
        while (hops < MAX_FETCH_REDIRECTS) {
            if (!visited.add(currentUrl)) return null
            val host = SafeUrlValidator.extractHost(currentUrl)
            if (!SafeUrlValidator.isSafeHttpsUrl(currentUrl) || !SafeUrlValidator.resolvesToPublicAddress(host)) {
                return null
            }
            val resp = runCatching { httpFetcher(currentUrl) }.getOrNull() ?: return null
            if (resp.statusCode in 300..399 && !resp.locationHeader.isNullOrBlank()) {
                val next = SafeUrlValidator.resolveAgainst(currentUrl, resp.locationHeader) ?: return null
                currentUrl = next
                hops++
                continue
            }
            if (resolver.isChallengePage(resp.statusCode, resp.body)) {
                lastResolution = DomainResolutionStatus.ChallengeRequired(
                    targetUrl = resp.finalUrl.ifBlank { currentUrl },
                    reason = "Service verification required. Please retry shortly.",
                    cachedBaseUrl = (lastResolution as? DomainResolutionStatus.Resolved)?.baseUrl
                )
                return null
            }
            if (resp.statusCode !in 200..299 || resp.body.isBlank()) return null
            return resp.body
        }
        return null
    }

    private fun fetchPlayerHtmlSafe(url: String, referer: String?): Pair<String, String>? {
        var currentUrl = url
        var currentReferer = referer
        val visited = mutableSetOf<String>()
        var hops = 0
        while (hops < MAX_FETCH_REDIRECTS) {
            if (!visited.add(currentUrl)) return null
            val host = SafeUrlValidator.extractHost(currentUrl)
            if (!SafeUrlValidator.isSafeHttpsUrl(currentUrl) || !SafeUrlValidator.resolvesToPublicAddress(host)) {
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
        private const val MAX_FETCH_REDIRECTS = 5
    }
}

class WatchSourceException(
    message: String,
    val resolutionStatus: DomainResolutionStatus
) : Exception(message)
