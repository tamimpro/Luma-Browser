package com.example.watchmovie.source

import com.example.watchmovie.model.SkipSegmentType
import com.example.watchmovie.model.StreamKind
import com.example.watchmovie.model.WatchCategory
import com.example.watchmovie.model.WatchEpisode
import com.example.watchmovie.model.WatchMediaDetail
import com.example.watchmovie.model.WatchMediaItem
import com.example.watchmovie.model.WatchMediaType
import com.example.watchmovie.model.WatchSeason
import com.example.watchmovie.model.WatchSkipSegment
import com.example.watchmovie.model.WatchStreamSource
import com.example.watchmovie.model.WatchSubtitleSource
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * Pure Kotlin HTML parser for WordPress-style movie & series libraries (like MovieLinkBD).
 * Extracts only real metadata and links present in the HTML response - never fabricates entries.
 */
object MovieLinkBdHtmlParser {

    private val ARTICLE_BLOCK_REGEX = Regex("""<article\b[\s\S]*?</article>""", RegexOption.IGNORE_CASE)
    private val CARD_DIV_REGEX = Regex(
        """<div[^>]+class\s*=\s*["'][^"']*(?:ml-item|movie-item|film-item|grid-item|poster-card|movie-card|card|post|item)[^"']*["'][^>]*>([\s\S]*?)</div>\s*(?=<div|</section|</main|$)""",
        RegexOption.IGNORE_CASE
    )
    private val ANCHOR_REGEX = Regex("""<a[^>]*href\s*=\s*["']([^"']+)["'][^>]*>([\s\S]*?)</a>""", RegexOption.IGNORE_CASE)
    private val IMG_REGEX = Regex("""<img\b[^>]*>""", RegexOption.IGNORE_CASE)
    private val BG_IMAGE_REGEX = Regex("""background-image\s*:\s*url\(\s*["']?([^"')]+)["']?\s*\)""", RegexOption.IGNORE_CASE)
    private val IFRAME_SRC_REGEX = Regex("""<iframe[^>]+(?:src|data-src|data-litespeed-src)\s*=\s*["']([^"']+)["'][^>]*>""", RegexOption.IGNORE_CASE)
    private val DATA_LINK_BTN_REGEX = Regex("""<(?:button|a|div)[^>]+data-(?:url|link|embed)\s*=\s*["']([^"']+)["'][^>]*>([\s\S]*?)</(?:button|a|div)>""", RegexOption.IGNORE_CASE)
    private val MOVIE_CARD_OPEN_REGEX = Regex(
        """<div\b[^>]*class\s*=\s*["'][^"']*\bmovie-card\b[^"']*["'][^>]*>""",
        RegexOption.IGNORE_CASE
    )
    private val CARD_TITLE_ANCHOR_REGEX = Regex(
        """<a\b[^>]*class\s*=\s*["'][^"']*\btitle\b[^"']*["'][^>]*>([\s\S]*?)</a>""",
        RegexOption.IGNORE_CASE
    )
    private val CARD_SPAN_CLASS_REGEX = Regex(
        """<span\b[^>]*class\s*=\s*["'][^"']*\b(quality|language|type)\b[^"']*["'][^>]*>([\s\S]*?)</span>""",
        RegexOption.IGNORE_CASE
    )
    private val ATTR_REGEX_MAP = ConcurrentHashMap<String, Regex>()
    private val TAG_STRIP_REGEX = Regex("""<[^>]+>""")
    private val WHITESPACE_REGEX = Regex("""\s+""")
    private val YEAR_REGEX = Regex("""\b(19\d{2}|20\d{2})\b""")
    private val RATING_REGEX = Regex("""(?:\bIMDb\s*:?\s*|rating\s*:?\s*|\u2605\s*)([0-9](?:\.[0-9])?)\b""", RegexOption.IGNORE_CASE)
    private val QUALITY_REGEX = Regex("""\b(2160p|4K|1080p|720p|480p|360p|WEB-DL|WEBRip|BluRay|HDRip|HDTC|HEVC)\b""", RegexOption.IGNORE_CASE)
    private val RUNTIME_REGEX = Regex("""\b(\d{1,2}h\s*\d{1,2}m|\d{2,3}\s*min(?:utes)?)\b""", RegexOption.IGNORE_CASE)
    private val SEASON_EP_REGEX = Regex(
        """(?:S(?:eason)?\s*(\d{1,2})[\s._:-]*E(?:p(?:isode)?)?\s*(\d{1,3}))|(?:(?:Episode|Ep\.?)\s*[-:#]?\s*(\d{1,3}))|(?:\bE(\d{2,3})\b)""",
        RegexOption.IGNORE_CASE
    )
    private val MEDIA_SRC_REGEX = Regex("""<(?:source|video)[^>]*src\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
    private val TRACK_SRC_REGEX = Regex("""<track\b[^>]*>""", RegexOption.IGNORE_CASE)
    private val SKIP_DATA_REGEX = Regex("""data-(intro|recap)-start\s*=\s*["']?(\d+(?:\.\d+)?)["']?[^>]*data-\1-end\s*=\s*["']?(\d+(?:\.\d+)?)["']?""", RegexOption.IGNORE_CASE)
    private val STRIP_NOISE_SECTIONS_REGEX = Regex(
        """<(?:aside|footer|nav|header|noscript|script|style)\b[\s\S]*?</(?:aside|footer|nav|header|noscript|script|style)>""",
        RegexOption.IGNORE_CASE
    )
    private val NOISE_CONTAINER_OPEN_REGEX = Regex(
        """<(div|section)\b[^>]*\b(?:id|class)\s*=\s*["'][^"']*(?:related[-_\s]?(?:posts?|movies?|series|items?|videos?)|you[-_\s]?may[-_\s]?also[-_\s]?like|comments?(?:[-_\s]?area)?|sidebar|widget[-_\s]?area|secondary)[^"']*["'][^>]*>""",
        RegexOption.IGNORE_CASE
    )
    private val CARD_TITLE_ANCHOR_FULL_REGEX = Regex(
        """<a\b[^>]*href\s*=\s*["']([^"']+)["'][^>]*class\s*=\s*["'][^"']*\btitle\b[^"']*["'][^>]*>([\s\S]*?)</a>|<a\b[^>]*class\s*=\s*["'][^"']*\btitle\b[^"']*["'][^>]*href\s*=\s*["']([^"']+)["'][^>]*>([\s\S]*?)</a>""",
        RegexOption.IGNORE_CASE
    )
    private val MAIN_SECTION_REGEX = Regex(
        """<(?:main\b[^>]*|div[^>]+(?:role\s*=\s*["']main["']|id\s*=\s*["'](?:primary|main|content)["'])[^>]*)>([\s\S]*?)</(?:main|div)>""",
        RegexOption.IGNORE_CASE
    )
    private val HEADING_EP_BLOCK_REGEX = Regex(
        """<(?:h[2-5]|strong|b|p)\b[^>]*>([^<]{2,80})</(?:h[2-5]|strong|b|p)>([\s\S]{0,1600}?)(?=<(?:h[2-5]|strong|b)\b|</section|</article|</main|$)""",
        RegexOption.IGNORE_CASE
    )

    fun parseListingItems(
        html: String,
        baseUrl: String,
        defaultCategory: WatchCategory? = null
    ): List<WatchMediaItem> {
        if (html.isBlank()) return emptyList()
        val sourceHost = SafeUrlValidator.extractHost(baseUrl)
        val movieCardBlocks = extractMovieCardBlocks(html)
        val blocks = movieCardBlocks
            .ifEmpty { ARTICLE_BLOCK_REGEX.findAll(html).map { it.value }.toList() }
            .ifEmpty { CARD_DIV_REGEX.findAll(html).map { it.value }.toList() }

        val results = LinkedHashMap<String, WatchMediaItem>()
        if (blocks.isNotEmpty()) {
            for (block in blocks) {
                parseCardBlock(block, baseUrl, sourceHost, defaultCategory)?.let { item ->
                    results.putIfAbsent(item.detailUrl, item)
                }
            }
        }

        if (results.isEmpty()) {
            for (match in ANCHOR_REGEX.findAll(html)) {
                val rawHref = SafeUrlValidator.decodeHtmlEntities(match.groupValues[1])
                val inner = match.groupValues[2]
                if (!IMG_REGEX.containsMatchIn(inner)) continue
                val detailUrl = SafeUrlValidator.resolveAgainst(baseUrl, rawHref) ?: continue
                if (!isLikelyDetailPageUrl(detailUrl, sourceHost)) continue
                val title = extractTitleFromAnchor(match.value, inner)
                if (title.length < 2) continue
                val poster = extractBestImageUrl(inner, baseUrl).orEmpty()
                val item = buildItem(
                    title = title,
                    detailUrl = detailUrl,
                    sourceHost = sourceHost,
                    posterUrl = poster,
                    rawMetaText = cleanText(inner),
                    defaultCategory = defaultCategory
                )
                results.putIfAbsent(item.detailUrl, item)
            }
        }
        return results.values.toList()
    }

    /**
     * Parses a search-results HTML page while stripping sidebars, navs, headers, and footers
     * so unrelated Trending/Recent widgets never pollute results, then ranks strictly by query match.
     */
    fun parseSearchResultItems(
        html: String,
        baseUrl: String,
        query: String
    ): List<WatchMediaItem> {
        if (html.isBlank() || query.trim().length < 2) return emptyList()
        val cleaned = html.replace(STRIP_NOISE_SECTIONS_REGEX, " ")
        val scoped = MAIN_SECTION_REGEX.find(cleaned)?.groupValues?.getOrNull(1)
            ?.takeIf { it.length >= 80 }
            ?: cleaned
        val candidates = parseListingItems(scoped, baseUrl)
        val ranked = WatchSearchMatcher.rankAndFilter(candidates, query)
        if (ranked.isNotEmpty()) return ranked
        // Fallback check on the full cleaned HTML only if <main> regex clipped short, still strictly filtered.
        if (scoped !== cleaned) {
            val allCandidates = parseListingItems(cleaned, baseUrl)
            return WatchSearchMatcher.rankAndFilter(allCandidates, query)
        }
        return emptyList()
    }

    fun parseDetailPage(
        html: String,
        baseItem: WatchMediaItem,
        baseUrl: String
    ): WatchMediaDetail {
        val cleanTitle = (extractMetaContent(html, "og:title")
            ?: extractTagText(html, "h1")
            ?: baseItem.title)
            .let(::scrubSourceBranding)
        val cleanSynopsis = (extractMetaContent(html, "og:description")
            ?: extractMetaContent(html, "description")
            ?: extractSynopsisParagraph(html)
            ?: baseItem.synopsisPreview)
            .let(::scrubSourceBranding)
        val poster = extractMetaContent(html, "og:image")
            ?.let { SafeUrlValidator.resolveAgainst(baseUrl, it) }
            ?: baseItem.posterUrl
        val backdrop = poster.ifBlank { baseItem.backdropUrl }

        val fullText = cleanText(html.replace(Regex("""<script[\s\S]*?</script>|<style[\s\S]*?</style>""", RegexOption.IGNORE_CASE), " "))
        val year = baseItem.year.ifBlank { YEAR_REGEX.find(cleanTitle)?.value ?: YEAR_REGEX.find(fullText.take(600))?.value.orEmpty() }
        val rating = baseItem.rating.ifBlank { RATING_REGEX.find(fullText)?.groupValues?.getOrNull(1).orEmpty() }
        val runtime = RUNTIME_REGEX.find(fullText)?.value.orEmpty()
        val quality = baseItem.quality.ifBlank { extractQualityBadge(cleanTitle + " " + fullText.take(800)) }
        val language = baseItem.language.ifBlank { detectLanguageLabel(cleanTitle + " " + fullText.take(1200)) }
        val ott = baseItem.ottPlatform.ifBlank { detectOttPlatform(cleanTitle + " " + fullText.take(1200)) }
        val genres = if (baseItem.genres.isNotEmpty()) baseItem.genres else detectGenres(fullText.take(2500))
        val cast = extractLabeledList(fullText, listOf("cast", "starring", "actors"))
        val director = extractLabeledValue(fullText, listOf("director", "directed by"))

        val categories = classifyCategories(
            title = cleanTitle,
            language = language,
            ott = ott,
            rawText = fullText.take(1500),
            existing = baseItem.categories
        )

        val detailScopeHtml = stripNoiseForDetail(html)
        val (streams, subtitles) = extractStreamsAndSubtitles(detailScopeHtml, baseUrl)
        val skipSegments = extractSkipSegments(detailScopeHtml)
        val seasons = extractSeasonsAndEpisodes(detailScopeHtml, baseItem.detailUrl, poster, streams, subtitles, skipSegments)
        val totalEpisodes = seasons.sumOf { it.episodes.size }
        val mediaType = when {
            totalEpisodes > 1 -> WatchMediaType.SERIES
            totalEpisodes == 1 -> if (looksLikeSeries(cleanTitle, "")) baseItem.mediaType else WatchMediaType.MOVIE
            looksLikeSeries(cleanTitle, "") -> WatchMediaType.SERIES
            else -> baseItem.mediaType
        }

        val updatedItem = baseItem.copy(
            title = normalizeTitle(cleanTitle),
            posterUrl = poster,
            backdropUrl = backdrop,
            mediaType = mediaType,
            year = year,
            quality = quality,
            language = language,
            rating = rating,
            ottPlatform = ott,
            genres = genres,
            categories = categories,
            synopsisPreview = cleanSynopsis.take(260)
        )

        val related = parseListingItems(html, baseUrl)
            .filterNot { it.detailUrl == baseItem.detailUrl }
            .distinctBy { it.id }
            .take(12)

        return WatchMediaDetail(
            item = updatedItem,
            synopsis = cleanSynopsis.trim(),
            runtime = runtime,
            cast = cast,
            director = director,
            releaseDate = year,
            streams = streams,
            subtitles = subtitles,
            seasons = seasons,
            skipSegments = skipSegments,
            relatedItems = related
        )
    }

    fun categorizeCatalog(
        items: List<WatchMediaItem>,
        explicitByCategory: Map<WatchCategory, List<WatchMediaItem>> = emptyMap()
    ): Map<WatchCategory, List<WatchMediaItem>> {
        val map = LinkedHashMap<WatchCategory, MutableList<WatchMediaItem>>()
        WatchCategory.entries.forEach { cat ->
            val seeded = explicitByCategory[cat].orEmpty().distinctBy { it.id }.toMutableList()
            map[cat] = seeded
        }
        val prioritized = items.sortedByDescending { if (it.isBanglaContent) 1 else 0 }
        for (item in prioritized) {
            val cats = item.categories.ifEmpty { setOf(WatchCategory.RECENTLY_ADDED) }
            for (c in cats) {
                val list = map.getOrPut(c) { mutableListOf() }
                if (list.none { it.id == item.id }) list.add(item)
            }
            val recent = map.getOrPut(WatchCategory.RECENTLY_ADDED) { mutableListOf() }
            if (recent.none { it.id == item.id }) recent.add(item)
        }
        val topRated = map.getOrPut(WatchCategory.TOP_RATED) { mutableListOf() }
        if (topRated.isEmpty()) {
            topRated.addAll(
                items.filter { it.rating.toDoubleOrNull() != null }
                    .sortedByDescending { it.rating.toDoubleOrNull() ?: 0.0 }
                    .take(20)
            )
        }
        val trending = map.getOrPut(WatchCategory.TRENDING) { mutableListOf() }
        if (trending.isEmpty()) {
            trending.addAll(prioritized.take(20))
        }
        return map.filterValues { it.isNotEmpty() }
    }

    fun extractSkipSegments(html: String): List<WatchSkipSegment> {
        val segments = mutableListOf<WatchSkipSegment>()
        SKIP_DATA_REGEX.findAll(html).forEach { m ->
            val type = if (m.groupValues[1].equals("recap", ignoreCase = true)) {
                SkipSegmentType.RECAP
            } else {
                SkipSegmentType.INTRO
            }
            val startMs = ((m.groupValues[2].toDoubleOrNull() ?: 0.0) * 1000.0).toLong()
            val endMs = ((m.groupValues[3].toDoubleOrNull() ?: 0.0) * 1000.0).toLong()
            if (endMs > startMs && endMs < 15 * 60_000L) {
                segments.add(WatchSkipSegment(type = type, startMs = startMs, endMs = endMs))
            }
        }
        return segments
    }

    private fun extractMovieCardBlocks(html: String): List<String> {
        val matches = MOVIE_CARD_OPEN_REGEX.findAll(html).toList()
        if (matches.isEmpty()) return emptyList()
        val blocks = ArrayList<String>(matches.size)
        for (i in matches.indices) {
            val start = matches[i].range.first
            val rawEnd = if (i + 1 < matches.size) matches[i + 1].range.first else minOf(html.length, start + 4000)
            val slice = html.substring(start, minOf(rawEnd, start + 4000))
            // Cut off before closing scripts/footers if last card in container.
            val endCutoff = listOf("</section", "</main", "</footer", "<script")
                .map { marker -> slice.indexOf(marker, startIndex = 1, ignoreCase = true) }
                .filter { it > 0 }
                .minOrNull() ?: slice.length
            val trimmed = slice.substring(0, endCutoff)
            if (trimmed.length >= 40) blocks.add(trimmed)
        }
        return blocks
    }

    private fun parseCardBlock(
        block: String,
        baseUrl: String,
        sourceHost: String,
        defaultCategory: WatchCategory?
    ): WatchMediaItem? {
        val titleAnchorMatch = CARD_TITLE_ANCHOR_FULL_REGEX.find(block)
        val titleAnchorHref = titleAnchorMatch?.let { m ->
            m.groupValues[1].ifBlank { m.groupValues[3] }
        }?.takeIf { it.isNotBlank() }
        val titleAnchorText = titleAnchorMatch?.let { m ->
            cleanText(m.groupValues[2].ifBlank { m.groupValues[4] })
        }?.takeIf { it.length >= 2 }

        val allAnchors = ANCHOR_REGEX.findAll(block).toList()
        val posterAnchor = allAnchors.firstOrNull { m ->
            IMG_REGEX.containsMatchIn(m.groupValues[2]) &&
                SafeUrlValidator.resolveAgainst(baseUrl, SafeUrlValidator.decodeHtmlEntities(m.groupValues[1]))
                    ?.let { isLikelyDetailPageUrl(it, sourceHost) } == true
        }
        val firstValidAnchor = allAnchors.firstOrNull { m ->
            SafeUrlValidator.resolveAgainst(baseUrl, SafeUrlValidator.decodeHtmlEntities(m.groupValues[1]))
                ?.let { isLikelyDetailPageUrl(it, sourceHost) } == true
        }

        val resolvedFromTitle = titleAnchorHref?.let {
            SafeUrlValidator.resolveAgainst(baseUrl, SafeUrlValidator.decodeHtmlEntities(it))
        }?.takeIf { isLikelyDetailPageUrl(it, sourceHost) }
        val chosenAnchor = posterAnchor ?: firstValidAnchor
        val detailUrl = resolvedFromTitle
            ?: chosenAnchor?.let {
                SafeUrlValidator.resolveAgainst(baseUrl, SafeUrlValidator.decodeHtmlEntities(it.groupValues[1]))
            }
            ?: return null
        if (!isLikelyDetailPageUrl(detailUrl, sourceHost)) return null

        val poster = extractBestImageUrl(block, baseUrl).orEmpty()
        val cardTitleAnchor = titleAnchorText
            ?: CARD_TITLE_ANCHOR_REGEX.find(block)?.groupValues?.getOrNull(1)?.let(::cleanText)
        val rawTitle = cardTitleAnchor?.takeIf { it.length >= 2 }
            ?: extractTagText(block, "h2")
            ?: extractTagText(block, "h3")
            ?: chosenAnchor?.let { extractTitleFromAnchor(it.value, it.groupValues[2]) }.orEmpty()
        if (rawTitle.length < 2) return null

        val spanHints = mutableMapOf<String, String>()
        CARD_SPAN_CLASS_REGEX.findAll(block).forEach { m ->
            val cls = m.groupValues[1].lowercase(Locale.US)
            val txt = cleanText(m.groupValues[2])
            if (txt.isNotBlank()) spanHints.putIfAbsent(cls, txt)
        }
        val extraMeta = buildString {
            append(cleanText(block))
            spanHints["quality"]?.let { append(' ').append(it) }
            spanHints["language"]?.let { append(' ').append(it) }
            spanHints["type"]?.let { append(' ').append(it) }
            if (block.contains("data-cat=\"series\"", ignoreCase = true) ||
                block.contains("type-series", ignoreCase = true) ||
                detailUrl.contains("/series/", ignoreCase = true)
            ) {
                append(" series")
            }
        }

        val item = buildItem(
            title = rawTitle,
            detailUrl = detailUrl,
            sourceHost = sourceHost,
            posterUrl = poster,
            rawMetaText = extraMeta,
            defaultCategory = defaultCategory
        )
        val resolvedQuality = item.quality.ifBlank { spanHints["quality"].orEmpty().take(18) }
        val resolvedLanguage = item.language.ifBlank { spanHints["language"].orEmpty().take(28) }
        val resolvedType = if (
            block.contains("data-cat=\"series\"", ignoreCase = true) ||
            block.contains("type-series", ignoreCase = true) ||
            detailUrl.contains("/series/", ignoreCase = true) ||
            spanHints["type"]?.contains("series", ignoreCase = true) == true
        ) {
            WatchMediaType.SERIES
        } else {
            item.mediaType
        }
        return item.copy(
            quality = resolvedQuality,
            language = resolvedLanguage,
            mediaType = resolvedType
        )
    }

    private fun buildItem(
        title: String,
        detailUrl: String,
        sourceHost: String,
        posterUrl: String,
        rawMetaText: String,
        defaultCategory: WatchCategory?
    ): WatchMediaItem {
        val cleanTitle = normalizeTitle(title)
        val combined = "$cleanTitle $rawMetaText"
        val year = YEAR_REGEX.find(combined)?.value.orEmpty()
        val rating = RATING_REGEX.find(combined)?.groupValues?.getOrNull(1).orEmpty()
        val quality = extractQualityBadge(combined)
        val language = detectLanguageLabel(combined)
        val ott = detectOttPlatform(combined)
        val genres = detectGenres(combined)
        val mediaType = if (looksLikeSeries(cleanTitle, rawMetaText)) WatchMediaType.SERIES else WatchMediaType.MOVIE
        val categories = classifyCategories(
            title = cleanTitle,
            language = language,
            ott = ott,
            rawText = combined,
            existing = if (defaultCategory != null) setOf(defaultCategory) else emptySet()
        )
        return WatchMediaItem(
            id = stableId(detailUrl),
            title = cleanTitle,
            detailUrl = detailUrl,
            sourceHost = sourceHost,
            posterUrl = posterUrl,
            backdropUrl = posterUrl,
            mediaType = mediaType,
            year = year,
            quality = quality,
            language = language,
            rating = rating,
            ottPlatform = ott,
            genres = genres,
            categories = categories
        )
    }

    private fun extractStreamsAndSubtitles(
        html: String,
        baseUrl: String
    ): Pair<List<WatchStreamSource>, List<WatchSubtitleSource>> {
        val streams = LinkedHashMap<String, WatchStreamSource>()
        val subtitles = LinkedHashMap<String, WatchSubtitleSource>()

        MEDIA_SRC_REGEX.findAll(html).forEach { m ->
            val url = SafeUrlValidator.resolveAgainst(baseUrl, SafeUrlValidator.decodeHtmlEntities(m.groupValues[1]))
                ?: return@forEach
            if (SafeUrlValidator.isDirectMediaUrl(url)) {
                val quality = extractQualityBadge(m.value)
                streams.putIfAbsent(
                    url,
                    WatchStreamSource(
                        id = stableId(url),
                        label = if (quality.isNotBlank()) "Direct Stream ($quality)" else "Direct Stream",
                        url = url,
                        kind = StreamKind.DIRECT_PLAYABLE,
                        qualityLabel = quality,
                        formatHint = url.substringAfterLast('.').substringBefore('?').uppercase(Locale.US)
                    )
                )
            }
        }

        // Extract direct media URLs from inline JS configs, HLS loaders, escaped JSON, and Base64 atob().
        val inlineDirectUrls = StreamLinkResolver(publicAddressChecker = { true })
            .extractDirectMediaUrlsFromHtml(html, baseUrl)
        inlineDirectUrls.forEachIndexed { idx, url ->
            val quality = extractQualityBadge(url)
            val format = url.substringAfterLast('.').substringBefore('?').uppercase(Locale.US).take(5)
            streams.putIfAbsent(
                url,
                WatchStreamSource(
                    id = stableId(url),
                    label = when {
                        quality.isNotBlank() -> "$quality Stream"
                        format.isNotBlank() -> "$format Stream ${idx + 1}"
                        else -> "HD Stream ${idx + 1}"
                    },
                    url = url,
                    kind = StreamKind.DIRECT_PLAYABLE,
                    qualityLabel = quality,
                    formatHint = format
                )
            )
        }

        IFRAME_SRC_REGEX.findAll(html).forEachIndexed { idx, m ->
            val url = SafeUrlValidator.resolveAgainst(baseUrl, SafeUrlValidator.decodeHtmlEntities(m.groupValues[1]))
                ?: return@forEachIndexed
            val host = SafeUrlValidator.extractHost(url)
            if (host.contains("google") || host.contains("facebook") || host.contains("doubleclick")) return@forEachIndexed
            val kind = if (SafeUrlValidator.isDirectMediaUrl(url)) StreamKind.DIRECT_PLAYABLE else StreamKind.WEB_HOST_PAGE
            streams.putIfAbsent(
                url,
                WatchStreamSource(
                    id = stableId(url),
                    label = if (kind == StreamKind.DIRECT_PLAYABLE) "HD Stream" else "Server ${idx + 1}",
                    url = url,
                    kind = kind,
                    qualityLabel = extractQualityBadge(url)
                )
            )
        }

        DATA_LINK_BTN_REGEX.findAll(html).forEach { m ->
            val url = SafeUrlValidator.resolveAgainst(baseUrl, SafeUrlValidator.decodeHtmlEntities(m.groupValues[1]))
                ?: return@forEach
            val label = cleanText(m.groupValues[2]).ifBlank { "Watch Server" }
            val kind = if (SafeUrlValidator.isDirectMediaUrl(url)) StreamKind.DIRECT_PLAYABLE else StreamKind.WEB_HOST_PAGE
            streams.putIfAbsent(
                url,
                WatchStreamSource(
                    id = stableId(url),
                    label = label.take(48),
                    url = url,
                    kind = kind,
                    qualityLabel = extractQualityBadge(label),
                    languageHint = detectLanguageLabel(label)
                )
            )
        }

        TRACK_SRC_REGEX.findAll(html).forEach { m ->
            val tag = m.value
            val src = extractAttr(tag, "src")?.let { SafeUrlValidator.resolveAgainst(baseUrl, it) } ?: return@forEach
            val label = extractAttr(tag, "label").orEmpty().ifBlank { "Subtitle" }
            val lang = extractAttr(tag, "srclang").orEmpty().ifBlank { detectLanguageLabel(label) }
            val mime = if (src.lowercase(Locale.US).endsWith(".srt")) "application/x-subrip" else "text/vtt"
            subtitles.putIfAbsent(src, WatchSubtitleSource(label = label, language = lang, url = src, mimeType = mime))
        }

        val pageHost = SafeUrlValidator.extractHost(baseUrl)
        ANCHOR_REGEX.findAll(html).forEach { m ->
            val rawHref = SafeUrlValidator.decodeHtmlEntities(m.groupValues[1])
            val resolved = SafeUrlValidator.resolveAgainst(baseUrl, rawHref) ?: return@forEach
            val label = cleanText(m.groupValues[2]).ifBlank { "Link" }
            val lowerLabel = label.lowercase(Locale.US)

            if (SafeUrlValidator.isSubtitleUrl(resolved)) {
                val mime = if (resolved.lowercase(Locale.US).endsWith(".srt")) "application/x-subrip" else "text/vtt"
                subtitles.putIfAbsent(
                    resolved,
                    WatchSubtitleSource(
                        label = label.take(36),
                        language = detectLanguageLabel(label),
                        url = resolved,
                        mimeType = mime
                    )
                )
                return@forEach
            }

            if (SafeUrlValidator.isDirectMediaUrl(resolved)) {
                val q = extractQualityBadge("$label $resolved")
                streams.putIfAbsent(
                    resolved,
                    WatchStreamSource(
                        id = stableId(resolved),
                        label = label.take(44),
                        url = resolved,
                        kind = StreamKind.DIRECT_PLAYABLE,
                        qualityLabel = q,
                        languageHint = detectLanguageLabel(label),
                        formatHint = resolved.substringAfterLast('.').substringBefore('?').uppercase(Locale.US)
                    )
                )
                return@forEach
            }

            val candHost = SafeUrlValidator.extractHost(resolved)
            val isActionLink = lowerLabel.contains("download") ||
                lowerLabel.contains("watch") ||
                lowerLabel.contains("server") ||
                lowerLabel.contains("play") ||
                lowerLabel.contains("1080p") ||
                lowerLabel.contains("720p") ||
                lowerLabel.contains("480p") ||
                lowerLabel.contains("stream") ||
                lowerLabel.contains("mirror")
            val isNoiseHost = candHost.contains("telegram") ||
                candHost.contains("t.me") ||
                candHost.contains("facebook") ||
                candHost.contains("instagram") ||
                candHost.contains("twitter") ||
                candHost.contains("whatsapp")
            if (isActionLink && !isNoiseHost && (candHost != pageHost || resolved.contains("download", true) || resolved.contains("watch", true))) {
                val q = extractQualityBadge(label)
                streams.putIfAbsent(
                    resolved,
                    WatchStreamSource(
                        id = stableId(resolved),
                        label = label.take(48),
                        url = resolved,
                        kind = StreamKind.WEB_HOST_PAGE,
                        qualityLabel = q,
                        languageHint = detectLanguageLabel(label)
                    )
                )
            }
        }

        val orderedStreams = streams.values
            .sortedBy { if (it.kind == StreamKind.DIRECT_PLAYABLE) 0 else 1 }
            .take(20)
        return orderedStreams to subtitles.values.take(10)
    }

    private fun extractSeasonsAndEpisodes(
        html: String,
        baseUrl: String,
        fallbackThumb: String,
        pageStreams: List<WatchStreamSource>,
        pageSubtitles: List<WatchSubtitleSource>,
        pageSkipSegments: List<WatchSkipSegment>
    ): List<WatchSeason> {
        val episodesBySeason = sortedMapOf<Int, MutableMap<Int, WatchEpisode>>()
        val detailHost = SafeUrlValidator.extractHost(baseUrl)
        val detailTokens = extractSlugTokens(baseUrl)

        ANCHOR_REGEX.findAll(html).forEach { m ->
            val label = scrubSourceBranding(cleanText(m.groupValues[2]))
            val epMatch = SEASON_EP_REGEX.find(label) ?: return@forEach
            val seasonNum = epMatch.groupValues[1].toIntOrNull() ?: 1
            val epNum = epMatch.groupValues[2].toIntOrNull()
                ?: epMatch.groupValues[3].toIntOrNull()
                ?: epMatch.groupValues[4].toIntOrNull()
                ?: return@forEach
            val resolved = SafeUrlValidator.resolveAgainst(baseUrl, SafeUrlValidator.decodeHtmlEntities(m.groupValues[1]))
                ?: return@forEach
            if (!isEpisodeLinkForCurrentTitle(resolved, baseUrl, detailHost, detailTokens)) return@forEach
            val isDirect = SafeUrlValidator.isDirectMediaUrl(resolved)
            val stream = WatchStreamSource(
                id = stableId(resolved),
                label = label.take(48).ifBlank { "S${seasonNum}E${epNum}" },
                url = resolved,
                kind = if (isDirect) StreamKind.DIRECT_PLAYABLE else StreamKind.WEB_HOST_PAGE,
                qualityLabel = extractQualityBadge(label),
                languageHint = detectLanguageLabel(label)
            )
            val epMap = episodesBySeason.getOrPut(seasonNum) { sortedMapOf() }
            val existing = epMap[epNum]
            if (existing == null) {
                val thumb = extractBestImageUrl(m.groupValues[2], baseUrl) ?: fallbackThumb
                epMap[epNum] = WatchEpisode(
                    id = stableId("$baseUrl::s${seasonNum}e${epNum}"),
                    seasonNumber = seasonNum,
                    episodeNumber = epNum,
                    title = label.ifBlank { "Episode $epNum" },
                    thumbnailUrl = thumb,
                    episodeUrl = resolved,
                    streams = listOf(stream),
                    subtitles = pageSubtitles,
                    skipSegments = pageSkipSegments
                )
            } else {
                epMap[epNum] = existing.copy(
                    streams = (existing.streams + stream)
                        .distinctBy { it.url }
                        .sortedBy { if (it.kind == StreamKind.DIRECT_PLAYABLE) 0 else 1 }
                )
            }
        }

        // Also handle WordPress heading-grouped episodes (e.g. <h4>Episode 1</h4><a href="...">Watch Online</a>).
        val pageHost = SafeUrlValidator.extractHost(baseUrl)
        HEADING_EP_BLOCK_REGEX.findAll(html).forEach { blockMatch ->
            val headingText = scrubSourceBranding(cleanText(blockMatch.groupValues[1]))
            val epMatch = SEASON_EP_REGEX.find(headingText) ?: return@forEach
            val seasonNum = epMatch.groupValues[1].toIntOrNull() ?: 1
            val epNum = epMatch.groupValues[2].toIntOrNull()
                ?: epMatch.groupValues[3].toIntOrNull()
                ?: epMatch.groupValues[4].toIntOrNull()
                ?: return@forEach
            val blockBody = blockMatch.groupValues[2]
            val blockStreams = mutableListOf<WatchStreamSource>()
            ANCHOR_REGEX.findAll(blockBody).forEach { am ->
                val rawHref = SafeUrlValidator.decodeHtmlEntities(am.groupValues[1])
                val resolved = SafeUrlValidator.resolveAgainst(baseUrl, rawHref) ?: return@forEach
                val candHost = SafeUrlValidator.extractHost(resolved)
                if (candHost.contains("telegram") || candHost.contains("t.me") || candHost.contains("facebook") || candHost.contains("instagram") || candHost.contains("whatsapp")) {
                    return@forEach
                }
                val linkLabel = scrubSourceBranding(cleanText(am.groupValues[2])).ifBlank { "Server" }
                val lowerLabel = linkLabel.lowercase(Locale.US)
                val isDirect = SafeUrlValidator.isDirectMediaUrl(resolved)
                val isPlayAction = isDirect ||
                    candHost != pageHost ||
                    lowerLabel.contains("watch") ||
                    lowerLabel.contains("play") ||
                    lowerLabel.contains("download") ||
                    lowerLabel.contains("server") ||
                    lowerLabel.contains("stream") ||
                    lowerLabel.contains("direct")
                if (!isPlayAction) return@forEach
                blockStreams.add(
                    WatchStreamSource(
                        id = stableId(resolved),
                        label = linkLabel.take(44),
                        url = resolved,
                        kind = if (isDirect) StreamKind.DIRECT_PLAYABLE else StreamKind.WEB_HOST_PAGE,
                        qualityLabel = extractQualityBadge("$headingText $linkLabel"),
                        languageHint = detectLanguageLabel("$headingText $linkLabel")
                    )
                )
            }
            if (blockStreams.isNotEmpty()) {
                val epMap = episodesBySeason.getOrPut(seasonNum) { sortedMapOf() }
                val existing = epMap[epNum]
                if (existing == null) {
                    val ordered = blockStreams.distinctBy { it.url }
                        .sortedBy { if (it.kind == StreamKind.DIRECT_PLAYABLE) 0 else 1 }
                    epMap[epNum] = WatchEpisode(
                        id = stableId("$baseUrl::s${seasonNum}e${epNum}"),
                        seasonNumber = seasonNum,
                        episodeNumber = epNum,
                        title = headingText.ifBlank { "Episode $epNum" },
                        thumbnailUrl = extractBestImageUrl(blockBody, baseUrl) ?: fallbackThumb,
                        episodeUrl = ordered.first().url,
                        streams = ordered,
                        subtitles = pageSubtitles,
                        skipSegments = pageSkipSegments
                    )
                } else {
                    epMap[epNum] = existing.copy(
                        streams = (existing.streams + blockStreams)
                            .distinctBy { it.url }
                            .sortedBy { if (it.kind == StreamKind.DIRECT_PLAYABLE) 0 else 1 }
                    )
                }
            }
        }

        pageStreams.forEach { st ->
            val epMatch = SEASON_EP_REGEX.find(st.label) ?: return@forEach
            val seasonNum = epMatch.groupValues[1].toIntOrNull() ?: 1
            val epNum = epMatch.groupValues[2].toIntOrNull()
                ?: epMatch.groupValues[3].toIntOrNull()
                ?: epMatch.groupValues[4].toIntOrNull()
                ?: return@forEach
            val epMap = episodesBySeason.getOrPut(seasonNum) { sortedMapOf() }
            val existing = epMap[epNum]
            if (existing != null && existing.streams.none { it.url == st.url }) {
                epMap[epNum] = existing.copy(streams = (listOf(st) + existing.streams).distinctBy { it.url })
            }
        }

        return episodesBySeason.entries.map { (seasonNum, epMap) ->
            WatchSeason(
                seasonNumber = seasonNum,
                title = "Season $seasonNum",
                episodes = epMap.values.toList()
            )
        }
    }

    private fun isLikelyDetailPageUrl(url: String, sourceHost: String): Boolean {
        val host = SafeUrlValidator.extractHost(url)
        if (host.isBlank() || host != sourceHost) return false
        val lower = url.lowercase(Locale.US)
        val skipPaths = listOf(
            "/category/", "/tag/", "/author/", "/page/", "/genre/",
            "/language/", "/type/", "/ott/", "/search", "/adult18plus",
            "/wp-content/", "/wp-admin/", "/wp-login", "/feed", "#",
            "/privacy-policy", "/dmca", "/contact", "/about", "/terms"
        )
        if (skipPaths.any { lower.contains(it) }) return false
        val path = lower.substringAfter(host).trim('/')
        if (path in setOf("new", "ongoing", "drama", "anime", "ott", "southindian", "movies", "series")) return false
        return path.length >= 2
    }

    private fun stripNoiseForDetail(html: String): String {
        val noSemanticNoise = html.replace(STRIP_NOISE_SECTIONS_REGEX, " ")
        val out = StringBuilder(noSemanticNoise.length)
        var cursor = 0
        while (cursor < noSemanticNoise.length) {
            val match = NOISE_CONTAINER_OPEN_REGEX.find(noSemanticNoise, cursor) ?: break
            out.append(noSemanticNoise, cursor, match.range.first)
            val tagName = match.groupValues[1].lowercase(Locale.US)
            val endIdx = findMatchingCloseTagEnd(noSemanticNoise, tagName, match.range.last + 1)
            if (endIdx > match.range.last) {
                out.append(' ')
                cursor = endIdx
            } else {
                // Unbalanced tag in malformed HTML: skip only the opening tag.
                cursor = match.range.last + 1
            }
        }
        out.append(noSemanticNoise, cursor, noSemanticNoise.length)
        return out.toString()
    }

    private fun findMatchingCloseTagEnd(html: String, tagName: String, startIndex: Int): Int {
        val openToken = "<$tagName"
        val closeToken = "</$tagName"
        var depth = 1
        var idx = startIndex
        while (idx < html.length && depth > 0) {
            val nextOpen = html.indexOf(openToken, idx, ignoreCase = true)
            val nextClose = html.indexOf(closeToken, idx, ignoreCase = true)
            if (nextClose < 0) return -1
            if (nextOpen in 0 until nextClose) {
                val afterOpen = html.getOrNull(nextOpen + openToken.length)
                if (afterOpen == null || afterOpen.isWhitespace() || afterOpen == '>' || afterOpen == '/') {
                    depth++
                }
                idx = nextOpen + openToken.length
            } else {
                val gt = html.indexOf('>', nextClose + closeToken.length)
                if (gt < 0) return -1
                depth--
                idx = gt + 1
            }
        }
        return if (depth == 0) idx else -1
    }

    private fun extractSlugTokens(url: String): Set<String> {
        val stopWords = setOf(
            "the", "and", "for", "with", "from", "movie", "movies", "series", "season",
            "episode", "bangla", "bengali", "hindi", "english", "dual", "audio", "dubbed",
            "download", "free", "full", "web", "hd", "1080p", "720p", "480p", "4k", "watch", "online"
        )
        val path = url.substringAfter("://", url).substringAfter('/', "").substringBefore('?').substringBefore('#')
        return path.lowercase(Locale.US)
            .split(Regex("""[^a-z0-9]+"""))
            .filter { it.length >= 3 && it !in stopWords && !it.all(Char::isDigit) }
            .toSet()
    }

    private fun isEpisodeLinkForCurrentTitle(
        resolvedUrl: String,
        baseDetailUrl: String,
        detailHost: String,
        detailTokens: Set<String>
    ): Boolean {
        if (SafeUrlValidator.isDirectMediaUrl(resolvedUrl)) return true
        val candHost = SafeUrlValidator.extractHost(resolvedUrl)
        if (candHost.isBlank()) return false
        if (candHost.contains("telegram") || candHost.contains("t.me") ||
            candHost.contains("facebook") || candHost.contains("instagram") ||
            candHost.contains("twitter") || candHost.contains("whatsapp")
        ) {
            return false
        }
        if (candHost != detailHost) return true
        val lower = resolvedUrl.lowercase(Locale.US)
        if (lower.contains("/p/") || lower.contains("/player/") || lower.contains("/embed/") ||
            lower.contains("watch") || lower.contains("download") || lower.contains("stream")
        ) {
            return true
        }
        val cleanResolved = resolvedUrl.substringBefore('?').substringBefore('#').trimEnd('/')
        val cleanBase = baseDetailUrl.substringBefore('?').substringBefore('#').trimEnd('/')
        if (cleanResolved.equals(cleanBase, ignoreCase = true)) return true
        if (detailTokens.isEmpty()) return true
        val candTokens = extractSlugTokens(resolvedUrl)
        return candTokens.any { it in detailTokens }
    }

    private fun extractBestImageUrl(fragment: String, baseUrl: String): String? {
        IMG_REGEX.findAll(fragment).forEach { m ->
            val tag = m.value
            for (attr in listOf("data-lazy-src", "data-src", "data-original", "src")) {
                val raw = extractAttr(tag, attr) ?: continue
                if (raw.startsWith("data:", ignoreCase = true)) continue
                SafeUrlValidator.resolveAgainst(baseUrl, raw)?.let { return it }
            }
            val srcset = extractAttr(tag, "srcset") ?: extractAttr(tag, "data-srcset")
            if (!srcset.isNullOrBlank()) {
                val best = srcset.split(',')
                    .map { it.trim().substringBefore(' ') }
                    .lastOrNull { it.isNotBlank() && !it.startsWith("data:", ignoreCase = true) }
                if (best != null) {
                    SafeUrlValidator.resolveAgainst(baseUrl, best)?.let { return it }
                }
            }
        }
        BG_IMAGE_REGEX.find(fragment)?.groupValues?.getOrNull(1)?.let { raw ->
            if (!raw.startsWith("data:", ignoreCase = true)) {
                SafeUrlValidator.resolveAgainst(baseUrl, SafeUrlValidator.decodeHtmlEntities(raw))?.let { return it }
            }
        }
        return null
    }

    private fun extractTitleFromAnchor(anchorTag: String, innerHtml: String): String {
        extractAttr(anchorTag, "title")?.let { if (it.isNotBlank()) return cleanText(it) }
        IMG_REGEX.find(innerHtml)?.value?.let { img ->
            extractAttr(img, "alt")?.let { if (it.isNotBlank()) return cleanText(it) }
        }
        return cleanText(innerHtml)
    }

    private fun extractMetaContent(html: String, nameOrProperty: String): String? {
        val r = Regex(
            """<meta[^>]+(?:property|name)\s*=\s*["']${Regex.escape(nameOrProperty)}["'][^>]+content\s*=\s*["']([^"']+)["']""",
            RegexOption.IGNORE_CASE
        )
        val rAlt = Regex(
            """<meta[^>]+content\s*=\s*["']([^"']+)["'][^>]+(?:property|name)\s*=\s*["']${Regex.escape(nameOrProperty)}["']""",
            RegexOption.IGNORE_CASE
        )
        val raw = r.find(html)?.groupValues?.getOrNull(1) ?: rAlt.find(html)?.groupValues?.getOrNull(1)
        return raw?.let { cleanText(it) }?.takeIf { it.isNotBlank() }
    }

    private fun extractTagText(html: String, tagName: String): String? {
        val r = Regex("""<$tagName\b[^>]*>([\s\S]*?)</$tagName>""", RegexOption.IGNORE_CASE)
        return r.find(html)?.groupValues?.getOrNull(1)?.let { cleanText(it) }?.takeIf { it.isNotBlank() }
    }

    private fun extractSynopsisParagraph(html: String): String? {
        val r = Regex("""<p\b[^>]*>([\s\S]{40,800}?)</p>""", RegexOption.IGNORE_CASE)
        return r.findAll(html)
            .map { cleanText(it.groupValues[1]) }
            .firstOrNull { p ->
                p.length >= 40 &&
                    !p.contains("copyright", ignoreCase = true) &&
                    !p.contains("vpn", ignoreCase = true) &&
                    !p.contains("telegram", ignoreCase = true)
            }
    }

    private fun extractAttr(tag: String, attrName: String): String? {
        val regex = ATTR_REGEX_MAP.getOrPut(attrName) {
            Regex("""\b${Regex.escape(attrName)}\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
        }
        return regex.find(tag)?.groupValues?.getOrNull(1)?.let { SafeUrlValidator.decodeHtmlEntities(it).trim() }
    }

    private fun extractQualityBadge(text: String): String {
        val found = QUALITY_REGEX.findAll(text).map { it.value.uppercase(Locale.US) }.distinct().toList()
        return when {
            found.contains("2160P") || found.contains("4K") -> "4K"
            found.contains("1080P") -> "1080p"
            found.contains("720P") -> "720p"
            found.contains("480P") -> "480p"
            found.contains("360P") -> "360p"
            else -> found.firstOrNull().orEmpty()
        }
    }

    private fun detectLanguageLabel(text: String): String {
        val l = text.lowercase(Locale.US)
        return when {
            l.contains("bangla dubbed") || l.contains("bengali dubbed") || l.contains("bn dubbed") -> "Bangla Dubbed"
            l.contains("dual audio") -> if (l.contains("bangla") || l.contains("bengali")) "Dual Audio (Bangla)" else "Dual Audio"
            l.contains("bangla") || l.contains("bengali") -> "Bangla"
            l.contains("korean") || l.contains("k-drama") -> "Korean"
            l.contains("japanese") || l.contains("anime") -> "Japanese"
            l.contains("south indian") || l.contains("tamil") || l.contains("telugu") || l.contains("malayalam") -> "South Indian"
            l.contains("hindi") || l.contains("bollywood") -> "Hindi"
            l.contains("english") || l.contains("hollywood") -> "English"
            else -> ""
        }
    }

    private fun detectOttPlatform(text: String): String {
        val l = text.lowercase(Locale.US)
        return when {
            l.contains("chorki") -> "Chorki"
            l.contains("hoichoi") -> "Hoichoi"
            l.contains("bongo") -> "Bongo"
            l.contains("netflix") -> "Netflix"
            l.contains("prime video") || l.contains("amazon prime") -> "Prime Video"
            l.contains("disney+") || l.contains("hotstar") -> "Hotstar"
            l.contains("zee5") -> "ZEE5"
            l.contains("sonyliv") -> "SonyLIV"
            else -> ""
        }
    }

    private fun detectGenres(text: String): List<String> {
        val l = text.lowercase(Locale.US)
        val known = listOf(
            "Action", "Thriller", "Drama", "Romance", "Comedy",
            "Horror", "Sci-Fi", "Crime", "Mystery", "Fantasy", "Adventure", "Animation"
        )
        return known.filter { l.contains(it.lowercase(Locale.US)) }.take(4)
    }

    private fun looksLikeSeries(title: String, meta: String): Boolean {
        val c = "$title $meta".lowercase(Locale.US)
        return c.contains("season") || c.contains("episode") || c.contains("web series") ||
            c.contains("k-drama") || c.contains("natok") || SEASON_EP_REGEX.containsMatchIn(c)
    }

    private fun classifyCategories(
        title: String,
        language: String,
        ott: String,
        rawText: String,
        existing: Set<WatchCategory>
    ): Set<WatchCategory> {
        val c = "$title $language $ott $rawText".lowercase(Locale.US)
        val set = existing.toMutableSet()
        val isSeries = looksLikeSeries(title, rawText)
        if (c.contains("bangla dubbed") || c.contains("bengali dubbed") || c.contains("bn dubbed")) {
            set.add(WatchCategory.BANGLA_DUBBED)
        }
        if (c.contains("bangla") || c.contains("bengali") || c.contains("chorki") || c.contains("hoichoi") || c.contains("bongo")) {
            if (isSeries) set.add(WatchCategory.BANGLA_SERIES) else set.add(WatchCategory.POPULAR_BANGLA_MOVIES)
        }
        if (ott.isNotBlank() || c.contains("web series") || c.contains("ott")) {
            set.add(WatchCategory.OTT)
        }
        if (c.contains("hindi") || c.contains("bollywood")) set.add(WatchCategory.HINDI_MOVIES)
        if (c.contains("south indian") || c.contains("tamil") || c.contains("telugu") || c.contains("malayalam")) {
            set.add(WatchCategory.SOUTH_INDIAN)
        }
        if (c.contains("english") || c.contains("hollywood")) set.add(WatchCategory.ENGLISH_MOVIES)
        if (c.contains("dual audio")) set.add(WatchCategory.DUAL_AUDIO)
        if (c.contains("korean") || c.contains("k-drama")) set.add(WatchCategory.KOREAN_DRAMAS)
        if (c.contains("anime")) set.add(WatchCategory.ANIME)
        return set
    }

    private fun extractLabeledValue(text: String, labels: List<String>): String {
        for (lbl in labels) {
            val r = Regex("""${Regex.escape(lbl)}\s*:\s*([^|\n]{2,80})""", RegexOption.IGNORE_CASE)
            r.find(text)?.groupValues?.getOrNull(1)?.trim()?.takeIf { it.isNotBlank() }?.let { return it }
        }
        return ""
    }

    private fun extractLabeledList(text: String, labels: List<String>): List<String> {
        val raw = extractLabeledValue(text, labels)
        if (raw.isBlank()) return emptyList()
        return raw.split(',').map { it.trim() }.filter { it.length in 2..40 }.take(8)
    }

    private fun normalizeTitle(raw: String): String =
        scrubSourceBranding(cleanText(raw))
            .replace(Regex("""\s*Free\s+Download.*$""", RegexOption.IGNORE_CASE), "")
            .trim()
            .take(120)

    private fun scrubSourceBranding(raw: String): String =
        raw.replace(Regex("""\s*[-|\u2013]\s*MovieLinkBD.*$""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""\b(?:https?://)?[a-z0-9.-]*movielinkbd[a-z0-9.-]*(?:/[^\s]*)?""", RegexOption.IGNORE_CASE), "")
            .replace(WHITESPACE_REGEX, " ")
            .trim()

    fun cleanText(raw: String): String =
        SafeUrlValidator.decodeHtmlEntities(raw.replace(TAG_STRIP_REGEX, " "))
            .replace(WHITESPACE_REGEX, " ")
            .trim()

    fun stableId(url: String): String {
        val md = MessageDigest.getInstance("SHA-1")
        val bytes = md.digest(url.trim().toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }.take(16)
    }
}
