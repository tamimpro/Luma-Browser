package com.example.watchmovie.source

import com.example.watchmovie.model.WatchMediaItem
import java.util.Locale
import kotlin.math.abs

/**
 * Pure Kotlin relevance scorer and filter for Watch Movie search.
 * Eliminates unrelated sidebar/trending cards and ranks true matches strictly by relevance.
 */
object WatchSearchMatcher {

    private val NON_ALNUM_REGEX = Regex("""[^\p{L}\p{N}\s]+""")
    private val MULTI_SPACE_REGEX = Regex("""\s+""")
    private val NOISE_TITLE_TOKENS = setOf(
        "1080p", "720p", "480p", "360p", "2160p", "4k", "hd", "fhd", "uhd",
        "webdl", "web", "dl", "webrip", "bluray", "hdrip", "hdtc", "hevc", "x264", "x265",
        "free", "download", "full", "movie", "movies", "movielinkbd", "dual", "audio"
    )
    private val QUERY_STOP_WORDS = setOf("the", "a", "an", "of", "in", "on", "to", "for", "and", "or", "movie", "full", "watch", "online")

    fun normalizeForSearch(raw: String): String =
        raw.lowercase(Locale.US)
            .replace(NON_ALNUM_REGEX, " ")
            .replace(MULTI_SPACE_REGEX, " ")
            .trim()

    fun tokenize(raw: String, dropStopWords: Boolean = false): List<String> {
        val norm = normalizeForSearch(raw)
        if (norm.isBlank()) return emptyList()
        val rawTokens = norm.split(' ').filter { it.isNotBlank() }
        if (!dropStopWords) return rawTokens
        val filtered = rawTokens.filterNot { it in QUERY_STOP_WORDS }
        return if (filtered.isNotEmpty()) filtered else rawTokens
    }

    /**
     * Returns a positive relevance score if [item] genuinely matches [query], or 0 if unrelated.
     */
    fun scoreItem(item: WatchMediaItem, query: String): Int {
        val normQuery = normalizeForSearch(query)
        if (normQuery.length < 2) return 0

        val normTitle = normalizeForSearch(item.title)
        val cleanTitleTokens = tokenize(item.title).filterNot { it in NOISE_TITLE_TOKENS }
        val cleanTitle = cleanTitleTokens.joinToString(" ").ifBlank { normTitle }
        val queryTokens = tokenize(query, dropStopWords = true)
        if (queryTokens.isEmpty()) return 0

        val metaText = normalizeForSearch(
            listOf(
                item.language,
                item.ottPlatform,
                item.year,
                item.genres.joinToString(" "),
                item.synopsisPreview
            ).joinToString(" ")
        )
        val metaTokens = metaText.split(' ').filter { it.isNotBlank() }.toSet()

        var score = 0

        // 1. Strong full-title matches
        when {
            cleanTitle == normQuery || normTitle == normQuery -> score += 1000
            cleanTitle.startsWith("$normQuery ") || normTitle.startsWith("$normQuery ") -> score += 700
            cleanTitle.startsWith(normQuery) || normTitle.startsWith(normQuery) -> score += 620
            cleanTitle.contains(" $normQuery ") || cleanTitle.contains(" $normQuery") || cleanTitle.endsWith(normQuery) -> score += 500
            normTitle.contains(normQuery) -> score += 420
        }

        // 2. Per-token matching (exact, prefix, fuzzy) across title & metadata
        var titleExactHits = 0
        var titleFuzzyHits = 0
        var metaHits = 0
        val titleWordSet = cleanTitleTokens.toSet()

        for (qt in queryTokens) {
            when {
                qt in titleWordSet -> {
                    titleExactHits++
                    score += 140
                }
                cleanTitleTokens.any { it.startsWith(qt) && qt.length >= 2 } -> {
                    titleExactHits++
                    score += 95
                }
                cleanTitleTokens.any { qt.length >= 4 && isFuzzyTokenMatch(qt, it) } -> {
                    titleFuzzyHits++
                    score += 75
                }
                qt in metaTokens || (qt.length >= 4 && metaTokens.any { it.startsWith(qt) }) -> {
                    metaHits++
                    score += 45
                }
            }
        }

        val totalMatchedTokens = titleExactHits + titleFuzzyHits + metaHits
        if (totalMatchedTokens == 0 && score == 0) {
            return 0
        }

        // Require real coverage on multi-word queries so a single stray word does not dump random results.
        val tokenCoverage = totalMatchedTokens.toDouble() / queryTokens.size.toDouble()
        if (score < 420) {
            when {
                queryTokens.size == 1 -> {
                    if (titleExactHits == 0 && titleFuzzyHits == 0 && metaHits == 0) return 0
                }
                queryTokens.size == 2 -> {
                    if (totalMatchedTokens < 2 && titleExactHits == 0) return 0
                }
                else -> {
                    if (tokenCoverage < 0.5 && titleExactHits < 2) return 0
                }
            }
        }

        // Bonus for matching every query token in the title.
        if (titleExactHits + titleFuzzyHits == queryTokens.size) {
            score += 220
        } else if (totalMatchedTokens == queryTokens.size) {
            score += 120
        }

        // Small deterministic tiebreakers only when the item is already a valid match.
        if (item.isBanglaContent) score += 12
        val ratingVal = item.rating.toDoubleOrNull() ?: 0.0
        if (ratingVal > 0.0) score += ratingVal.toInt().coerceIn(0, 10)
        val yearVal = item.year.toIntOrNull() ?: 0
        if (yearVal >= 2020) score += (yearVal - 2019).coerceIn(0, 8)

        return score
    }

    /**
     * Merges, deduplicates, filters out unrelated items, and sorts strictly by relevance.
     */
    fun rankAndFilter(
        items: List<WatchMediaItem>,
        query: String,
        maxResults: Int = 60
    ): List<WatchMediaItem> {
        val cleanQuery = query.trim()
        if (cleanQuery.length < 2) return emptyList()

        val scored = items
            .distinctBy { it.id }
            .mapNotNull { item ->
                val s = scoreItem(item, cleanQuery)
                if (s > 0) item to s else null
            }
            .sortedWith(
                compareByDescending<Pair<WatchMediaItem, Int>> { it.second }
                    .thenByDescending { it.first.year.toIntOrNull() ?: 0 }
                    .thenBy { it.first.title.length }
            )

        // Deduplicate identical normalized title + year duplicates from multiple URLs (ignoring quality tags like 1080p HD).
        val seenTitleKeys = mutableSetOf<String>()
        val result = mutableListOf<WatchMediaItem>()
        for ((item, _) in scored) {
            val cleanKeyTokens = tokenize(item.title)
                .filterNot { it in NOISE_TITLE_TOKENS || (item.year.isNotBlank() && it == item.year) }
            val titleKey = cleanKeyTokens.joinToString(" ").ifBlank { normalizeForSearch(item.title) }
            val key = "$titleKey::${item.year}"
            if (seenTitleKeys.add(key)) {
                result.add(item)
                if (result.size >= maxResults) break
            }
        }
        return result
    }

    fun isFuzzyTokenMatch(queryToken: String, candidateToken: String): Boolean {
        if (queryToken == candidateToken) return true
        val maxDist = when {
            queryToken.length <= 3 -> 0
            queryToken.length <= 6 -> 1
            else -> 2
        }
        if (maxDist == 0) return false
        if (abs(queryToken.length - candidateToken.length) > maxDist) return false
        return levenshtein(queryToken, candidateToken, maxDist) <= maxDist
    }

    private fun levenshtein(a: String, b: String, maxAllowed: Int): Int {
        val n = a.length
        val m = b.length
        if (n == 0) return m
        if (m == 0) return n
        var prev = IntArray(m + 1) { it }
        var curr = IntArray(m + 1)
        for (i in 1..n) {
            curr[0] = i
            var rowMin = curr[0]
            for (j in 1..m) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                curr[j] = minOf(
                    curr[j - 1] + 1,
                    prev[j] + 1,
                    prev[j - 1] + cost
                )
                if (curr[j] < rowMin) rowMin = curr[j]
            }
            if (rowMin > maxAllowed) return maxAllowed + 1
            val tmp = prev
            prev = curr
            curr = tmp
        }
        return prev[m]
    }
}
