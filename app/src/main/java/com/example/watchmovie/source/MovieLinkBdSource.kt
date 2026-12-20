package com.example.watchmovie.source

import com.example.watchmovie.data.WatchMovieRepository
import com.example.watchmovie.model.DomainResolutionStatus
import com.example.watchmovie.model.WatchCatalogSnapshot
import com.example.watchmovie.model.WatchCategory
import com.example.watchmovie.model.WatchMediaDetail
import com.example.watchmovie.model.WatchMediaItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import java.net.URLEncoder

/**
 * Reusable MovieLinkBD source implementation.
 * Always checks https://movielinkbd.com/ dynamically when Watch Movie opens, updates its Room
 * domain cache when the destination changes, and handles unreachable/challenge states gracefully
 * without ever serving fake/fabricated demo content.
 */
class MovieLinkBdSource(
    private val repository: WatchMovieRepository,
    private val resolver: MovieLinkBdDomainResolver = MovieLinkBdDomainResolver(),
    private val httpFetcher: (String) -> HttpFetchResult = MovieLinkBdDomainResolver::defaultHttpFetch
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

            val homeHtml = fetchHtmlSafe(baseUrl)
                ?: run {
                    val retryRes = resolveDomain(forceRefresh = true)
                    val retryBase = (retryRes as? DomainResolutionStatus.Resolved)?.baseUrl
                        ?: return@withContext Result.failure(
                            WatchSourceException("Could not load catalog from $baseUrl.", retryRes)
                        )
                    fetchHtmlSafe(retryBase)
                        ?: return@withContext Result.failure(
                            WatchSourceException("Source returned an empty catalog from $retryBase.", retryRes)
                        )
                }

            val homeItems = MovieLinkBdHtmlParser.parseListingItems(homeHtml, baseUrl)

            val priorityCategories = listOf(
                WatchCategory.POPULAR_BANGLA_MOVIES,
                WatchCategory.BANGLA_DUBBED,
                WatchCategory.BANGLA_SERIES,
                WatchCategory.OTT,
                WatchCategory.HINDI_MOVIES,
                WatchCategory.SOUTH_INDIAN,
                WatchCategory.KOREAN_DRAMAS,
                WatchCategory.ANIME
            )
            val extraByCategory = coroutineScope {
                priorityCategories.map { cat ->
                    async {
                        cat to loadCategoryInternal(baseUrl, cat, page = 1)
                    }
                }.awaitAll().toMap()
            }

            val mergedItems = (homeItems + extraByCategory.values.flatten()).distinctBy { it.id }
            val categorized = MovieLinkBdHtmlParser.categorizeCatalog(mergedItems, extraByCategory)
            val hero = categorized[WatchCategory.POPULAR_BANGLA_MOVIES]?.firstOrNull()
                ?: categorized[WatchCategory.BANGLA_DUBBED]?.firstOrNull()
                ?: categorized[WatchCategory.BANGLA_SERIES]?.firstOrNull()
                ?: mergedItems.firstOrNull()

            val snapshot = WatchCatalogSnapshot(
                sourceBaseUrl = baseUrl,
                sourceHost = SafeUrlValidator.extractHost(baseUrl),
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
            if (clean.isBlank()) return@withContext Result.success(emptyList())
            val baseUrl = ensureActiveBaseUrl()
                ?: return@withContext Result.failure(WatchSourceException("Source unavailable.", lastResolution))
            val encoded = URLEncoder.encode(clean, Charsets.UTF_8.name())
            val searchPath = if (page > 1) "page/$page/?s=$encoded" else "?s=$encoded"
            val url = SafeUrlValidator.resolveAgainst(baseUrl, searchPath)
                ?: return@withContext Result.failure(WatchSourceException("Invalid search URL.", lastResolution))
            val html = fetchHtmlSafe(url)
                ?: return@withContext Result.failure(WatchSourceException("Search request failed.", lastResolution))
            Result.success(MovieLinkBdHtmlParser.parseListingItems(html, baseUrl))
        }

    override suspend fun fetchDetail(item: WatchMediaItem): Result<WatchMediaDetail> =
        withContext(Dispatchers.IO) {
            val targetUrl = item.detailUrl
            if (!SafeUrlValidator.isSafeHttpsUrl(targetUrl)) {
                return@withContext Result.failure(WatchSourceException("Invalid item URL.", lastResolution))
            }
            val html = fetchHtmlSafe(targetUrl)
                ?: return@withContext Result.failure(WatchSourceException("Could not load details from source.", lastResolution))
            val baseUrl = SafeUrlValidator.extractOrigin(targetUrl) ?: targetUrl
            Result.success(MovieLinkBdHtmlParser.parseDetailPage(html, item, baseUrl))
        }

    private suspend fun ensureActiveBaseUrl(): String? {
        (lastResolution as? DomainResolutionStatus.Resolved)?.let { return it.baseUrl }
        val res = resolveDomain(forceRefresh = true)
        return (res as? DomainResolutionStatus.Resolved)?.baseUrl
    }

    private fun fetchHtmlSafe(url: String): String? {
        val host = SafeUrlValidator.extractHost(url)
        if (!SafeUrlValidator.isSafeHttpsUrl(url) || !SafeUrlValidator.resolvesToPublicAddress(host)) {
            return null
        }
        val resp = runCatching { httpFetcher(url) }.getOrNull() ?: return null
        if (resolver.isChallengePage(resp.statusCode, resp.body)) {
            lastResolution = DomainResolutionStatus.ChallengeRequired(
                targetUrl = resp.finalUrl.ifBlank { url },
                reason = "Source requested browser verification (HTTP ${resp.statusCode}).",
                cachedBaseUrl = (lastResolution as? DomainResolutionStatus.Resolved)?.baseUrl
            )
            return null
        }
        if (resp.statusCode !in 200..299 || resp.body.isBlank()) return null
        return resp.body
    }

    companion object {
        private const val CATALOG_TTL_MS = 5 * 60 * 1000L
    }
}

class WatchSourceException(
    message: String,
    val resolutionStatus: DomainResolutionStatus
) : Exception(message)
