package com.example.watchmovie.source

import com.example.watchmovie.model.StreamKind
import com.example.watchmovie.model.WatchEpisode
import com.example.watchmovie.model.WatchSeason
import com.example.watchmovie.model.WatchStreamSource
import com.example.watchmovie.model.WatchSubtitleSource
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import java.security.MessageDigest
import java.util.Locale

data class Pd2ParseResult(
    val title: String = "",
    val notReady: Boolean = false,
    val movieStreams: List<WatchStreamSource> = emptyList(),
    val subtitles: List<WatchSubtitleSource> = emptyList(),
    val seasons: List<WatchSeason> = emptyList(),
    val isSeries: Boolean = false,
    val hlsPool: List<String> = emptyList()
)

/**
 * Pure-Kotlin parser for the embedded player payload (`window.__PD2 = {...}`)
 * served inside `/p/<token>` player frames.
 *
 * Uses kotlinx.serialization.json so it behaves identically on Android and JVM unit tests.
 * Validates all extracted stream and subtitle URLs as safe public HTTPS URLs.
 */
object Pd2PayloadParser {

    private val json = Json { ignoreUnknownKeys = true }

    private val PLAYER_IFRAME_REGEX = Regex(
        """<iframe[^>]+(?:src|data-src|data-litespeed-src)\s*=\s*["']([^"']*(?:/p/|/player/|/embed/)[^"']*)["']""",
        RegexOption.IGNORE_CASE
    )
    private val ANY_IFRAME_REGEX = Regex(
        """<iframe[^>]+(?:src|data-src|data-litespeed-src)\s*=\s*["']([^"']+)["']""",
        RegexOption.IGNORE_CASE
    )
    private val PD2_MARKER_REGEX = Regex("""window\.__PD2\s*=""")
    private val SEASON_EP_REGEX = Regex("""\bS(\d{1,2})[\s._:-]*E(\d{1,4})(?:\s*[-–]\s*E?(\d{1,4}))?\b""", RegexOption.IGNORE_CASE)
    private val SEASON_WORD_REGEX = Regex("""\bSeason\s*[-:#.]?\s*(\d{1,2})\b""", RegexOption.IGNORE_CASE)
    private val EPISODE_WORD_REGEX = Regex("""\b(?:Episode|Ep\.?)\s*[-:#.]?\s*(\d{1,4})(?:\s*[-–]\s*(\d{1,4}))?\b""", RegexOption.IGNORE_CASE)

    fun findPlayerIframeUrl(html: String, baseUrl: String): String? {
        PLAYER_IFRAME_REGEX.findAll(html).forEach { match ->
            val raw = SafeUrlValidator.decodeHtmlEntities(match.groupValues[1]).replace("\\/", "/").trim()
            val resolved = SafeUrlValidator.resolveAgainst(baseUrl, raw)
            if (resolved != null && SafeUrlValidator.isSafeHttpsUrl(resolved)) {
                return resolved
            }
        }
        ANY_IFRAME_REGEX.findAll(html).forEach { match ->
            val raw = SafeUrlValidator.decodeHtmlEntities(match.groupValues[1]).replace("\\/", "/").trim()
            val resolved = SafeUrlValidator.resolveAgainst(baseUrl, raw) ?: return@forEach
            val lower = resolved.lowercase(Locale.US)
            if (lower.contains("/p/") || lower.contains("player") || lower.contains("embed")) {
                return resolved
            }
        }
        return null
    }

    fun extractJsonObject(html: String): String? {
        val marker = PD2_MARKER_REGEX.find(html) ?: return null
        val startIdx = html.indexOf('{', marker.range.last + 1)
        if (startIdx < 0) return null

        var depth = 0
        var inString = false
        var escaped = false
        for (i in startIdx until html.length) {
            val c = html[i]
            if (inString) {
                if (escaped) {
                    escaped = false
                } else if (c == '\\') {
                    escaped = true
                } else if (c == '"') {
                    inString = false
                }
            } else {
                when (c) {
                    '"' -> inString = true
                    '{' -> depth++
                    '}' -> {
                        depth--
                        if (depth == 0) {
                            return html.substring(startIdx, i + 1)
                        }
                    }
                }
            }
        }
        return null
    }

    fun parseFromHtml(
        html: String,
        playerUrl: String,
        treatAsSeriesHint: Boolean = false
    ): Pd2ParseResult? {
        val jsonStr = extractJsonObject(html) ?: return null
        val root = runCatching { json.parseToJsonElement(jsonStr).jsonObject }.getOrNull() ?: return null

        val notReadyEl = root["notready"] as? JsonPrimitive
        val notReady = notReadyEl?.intOrNull == 1 || notReadyEl?.booleanOrNull == true
        val title = root.stringField("title")
        if (notReady) {
            return Pd2ParseResult(title = title, notReady = true)
        }

        val headers = buildRefererHeaders(playerUrl)
        val langHint = root.stringField("langs")
        val topSubs = parseSubtitles(root["subs"], playerUrl)
        val hlsPool = parseHlsPool(root["hlsPool"])
        val topMaster = root.stringField("master")
        val topMp4 = root.stringField("mp4")
        val topStreams = buildStreamList(
            masterUrl = topMaster,
            mp4Url = topMp4,
            langHint = langHint,
            headers = headers,
            labelPrefix = ""
        )

        val epArray = root["episodes"] as? JsonArray
        val rawEpisodes = epArray.orEmpty().mapNotNull { it as? JsonObject }

        if (rawEpisodes.isEmpty()) {
            return Pd2ParseResult(
                title = title,
                movieStreams = topStreams,
                subtitles = topSubs,
                isSeries = false,
                hlsPool = hlsPool
            )
        }

        val hasSeriesSignal = treatAsSeriesHint ||
            rawEpisodes.size > 1 ||
            rawEpisodes.any { epLooksLikeSeries(it) }

        if (!hasSeriesSignal) {
            val ep0 = rawEpisodes.first()
            val ep0Streams = buildStreamList(
                masterUrl = ep0.stringField("master").ifBlank { topMaster },
                mp4Url = ep0.stringField("mp4").ifBlank { topMp4 },
                langHint = langHint,
                headers = headers,
                labelPrefix = ""
            )
            val mergedStreams = (ep0Streams + topStreams).distinctBy { it.url }
            val mergedSubs = (parseSubtitles(ep0["subs"], playerUrl) + topSubs).distinctBy { it.url }
            return Pd2ParseResult(
                title = title,
                movieStreams = mergedStreams,
                subtitles = mergedSubs,
                isSeries = false,
                hlsPool = hlsPool
            )
        }

        val episodesBySeason = linkedMapOf<Int, LinkedHashMap<Int, WatchEpisode>>()
        rawEpisodes.forEachIndexed { idx, ep ->
            val rawLabel = ep.stringField("label").trim()
            val seasonFromField = ((ep["season"] as? JsonPrimitive)?.intOrNull ?: 0).takeIf { it > 0 }
            val epFromField = ((ep["number"] as? JsonPrimitive)?.intOrNull ?: 0).takeIf { it > 0 }
            val numEndFromField = ((ep["num_end"] as? JsonPrimitive)?.intOrNull ?: 0).takeIf { it > 0 }
            val seasonEpMatch = SEASON_EP_REGEX.find(rawLabel)
            val seasonWordMatch = SEASON_WORD_REGEX.find(rawLabel)
            val epWordMatch = EPISODE_WORD_REGEX.find(rawLabel)

            val seasonNum = seasonFromField
                ?: seasonEpMatch?.groupValues?.getOrNull(1)?.toIntOrNull()?.takeIf { it > 0 }
                ?: seasonWordMatch?.groupValues?.getOrNull(1)?.toIntOrNull()?.takeIf { it > 0 }
                ?: 1
            val epNum = epFromField
                ?: seasonEpMatch?.groupValues?.getOrNull(2)?.toIntOrNull()?.takeIf { it > 0 }
                ?: epWordMatch?.groupValues?.getOrNull(1)?.toIntOrNull()?.takeIf { it > 0 }
                ?: (idx + 1)
            val endEpNum = numEndFromField
                ?: seasonEpMatch?.groupValues?.getOrNull(3)?.toIntOrNull()?.takeIf { it > epNum }
                ?: epWordMatch?.groupValues?.getOrNull(2)?.toIntOrNull()?.takeIf { it > epNum }
            val epTitle = when {
                rawLabel.isNotBlank() -> rawLabel
                endEpNum != null && endEpNum > epNum -> "Episode $epNum-$endEpNum"
                else -> "Episode $epNum"
            }
            val epStreams = buildStreamList(
                masterUrl = ep.stringField("master").ifBlank { if (rawEpisodes.size == 1) topMaster else "" },
                mp4Url = ep.stringField("mp4").ifBlank { if (rawEpisodes.size == 1) topMp4 else "" },
                langHint = langHint,
                headers = headers,
                labelPrefix = "S${seasonNum}E${epNum}"
            )
            if (epStreams.isEmpty()) return@forEachIndexed
            val epSubs = (parseSubtitles(ep["subs"], playerUrl) + topSubs).distinctBy { it.url }
            val seasonMap = episodesBySeason.getOrPut(seasonNum) { linkedMapOf() }
            val existing = seasonMap[epNum]
            if (existing == null) {
                seasonMap[epNum] = WatchEpisode(
                    id = stableId("$playerUrl::s${seasonNum}e${epNum}"),
                    seasonNumber = seasonNum,
                    episodeNumber = epNum,
                    title = epTitle,
                    episodeUrl = playerUrl,
                    streams = epStreams.distinctBy { it.url },
                    subtitles = epSubs
                )
            } else {
                val mergedTitle = if (existing.title == "Episode $epNum" && rawLabel.isNotBlank()) {
                    rawLabel
                } else {
                    existing.title
                }
                seasonMap[epNum] = existing.copy(
                    title = mergedTitle,
                    streams = (existing.streams + epStreams).distinctBy { it.url },
                    subtitles = (existing.subtitles + epSubs).distinctBy { it.url }
                )
            }
        }

        val seasons = episodesBySeason.entries
            .sortedBy { it.key }
            .map { (seasonNum, eps) ->
                WatchSeason(
                    seasonNumber = seasonNum,
                    title = "Season $seasonNum",
                    episodes = eps.values.sortedBy { it.episodeNumber }
                )
            }

        val totalEpisodes = seasons.sumOf { it.episodes.size }
        return Pd2ParseResult(
            title = title,
            movieStreams = emptyList(),
            subtitles = topSubs,
            seasons = seasons,
            isSeries = totalEpisodes > 1 || (treatAsSeriesHint && totalEpisodes >= 1) || (hasSeriesSignal && totalEpisodes >= 1),
            hlsPool = hlsPool
        )
    }

    private fun epLooksLikeSeries(ep: JsonObject): Boolean {
        val numEnd = (ep["num_end"] as? JsonPrimitive)?.intOrNull ?: 0
        if (numEnd > 0) return true
        val label = ep.stringField("label")
        if (label.isBlank()) return false
        if (label.contains("full movie", ignoreCase = true)) return false
        return SEASON_EP_REGEX.containsMatchIn(label) ||
            EPISODE_WORD_REGEX.containsMatchIn(label) ||
            SEASON_WORD_REGEX.containsMatchIn(label)
    }

    private fun parseHlsPool(element: JsonElement?): List<String> {
        val arr = element as? JsonArray ?: return emptyList()
        return arr.mapNotNull { el ->
            val raw = (el as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
            raw.takeIf { SafeUrlValidator.isSafeHttpsUrl(it) }?.let { SafeUrlValidator.extractOrigin(it) }
        }.distinctBy { it.lowercase(Locale.US) }
    }

    private fun buildStreamList(
        masterUrl: String,
        mp4Url: String,
        langHint: String,
        headers: Map<String, String>,
        labelPrefix: String
    ): List<WatchStreamSource> {
        val list = mutableListOf<WatchStreamSource>()
        val cleanPrefix = labelPrefix.takeIf { it.isNotBlank() }?.let { "$it " }.orEmpty()

        val safeMaster = masterUrl.trim().takeIf { SafeUrlValidator.isSafeHttpsUrl(it) }
        if (safeMaster != null) {
            list.add(
                WatchStreamSource(
                    id = stableId(safeMaster),
                    label = "${cleanPrefix}Adaptive HD",
                    url = safeMaster,
                    kind = StreamKind.DIRECT_PLAYABLE,
                    qualityLabel = "Auto HD",
                    languageHint = langHint,
                    formatHint = "HLS",
                    headers = headers
                )
            )
        }

        val safeMp4 = mp4Url.trim().takeIf { SafeUrlValidator.isSafeHttpsUrl(it) }
        if (safeMp4 != null) {
            list.add(
                WatchStreamSource(
                    id = stableId(safeMp4),
                    label = "${cleanPrefix}Direct MP4",
                    url = safeMp4,
                    kind = StreamKind.DIRECT_PLAYABLE,
                    qualityLabel = "HD",
                    languageHint = langHint,
                    formatHint = "MP4",
                    headers = headers
                )
            )
        }
        return list.distinctBy { it.url }
    }

    private fun parseSubtitles(element: JsonElement?, baseUrl: String): List<WatchSubtitleSource> {
        val arr = element as? JsonArray ?: return emptyList()
        val out = LinkedHashMap<String, WatchSubtitleSource>()
        for (entry in arr) {
            when (entry) {
                is JsonPrimitive -> {
                    val raw = entry.contentOrNull?.trim().orEmpty()
                    val resolved = SafeUrlValidator.resolveAgainst(baseUrl, raw) ?: continue
                    if (!SafeUrlValidator.isSafeHttpsUrl(resolved)) continue
                    val mime = if (resolved.contains(".srt", true)) "application/x-subrip" else "text/vtt"
                    out.putIfAbsent(resolved, WatchSubtitleSource(label = "Subtitle", language = "en", url = resolved, mimeType = mime))
                }
                is JsonObject -> {
                    val castUrl = entry.stringField("cast")
                    val primaryUrl = entry.stringField("url")
                        .ifBlank { entry.stringField("src") }
                        .ifBlank { entry.stringField("file") }
                    // Live MovieLinkBD payloads obfuscate `url` with a `.jpg` suffix while `cast` holds the real `.vtt` subtitle URL.
                    val rawUrl = if (castUrl.isNotBlank() && (castUrl.contains(".vtt", true) || castUrl.contains(".srt", true))) {
                        castUrl
                    } else if (primaryUrl.isNotBlank()) {
                        primaryUrl
                    } else {
                        castUrl
                    }
                    val resolved = SafeUrlValidator.resolveAgainst(baseUrl, rawUrl) ?: continue
                    if (!SafeUrlValidator.isSafeHttpsUrl(resolved)) continue
                    val label = entry.stringField("label")
                        .ifBlank { entry.stringField("name") }
                        .ifBlank { entry.stringField("title") }
                        .ifBlank { "Subtitle" }
                    val lang = entry.stringField("lang")
                        .ifBlank { entry.stringField("language") }
                        .ifBlank { entry.stringField("srclang") }
                        .ifBlank { "en" }
                    val mime = if (resolved.contains(".srt", true)) "application/x-subrip" else "text/vtt"
                    out.putIfAbsent(resolved, WatchSubtitleSource(label = label, language = lang, url = resolved, mimeType = mime))
                }
                else -> Unit
            }
        }
        return out.values.toList()
    }

    private fun buildRefererHeaders(playerUrl: String): Map<String, String> {
        val safeRef = playerUrl.takeIf { SafeUrlValidator.isSafeHttpsUrl(it) } ?: return emptyMap()
        val origin = SafeUrlValidator.extractOrigin(safeRef)?.trimEnd('/')
        return buildMap {
            put("Referer", safeRef)
            if (!origin.isNullOrBlank()) put("Origin", origin)
        }
    }

    private fun JsonObject.stringField(key: String): String {
        val prim = this[key] as? JsonPrimitive ?: return ""
        return if (prim.isString) prim.content.trim() else prim.contentOrNull?.trim().orEmpty()
    }

    private fun stableId(raw: String): String {
        val md = MessageDigest.getInstance("SHA-1")
        return md.digest(raw.trim().toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
            .take(16)
    }
}
