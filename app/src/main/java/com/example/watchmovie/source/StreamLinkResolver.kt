package com.example.watchmovie.source

import com.example.watchmovie.model.StreamKind
import com.example.watchmovie.model.WatchStreamSource
import com.example.watchmovie.model.WatchSubtitleSource
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLDecoder
import java.security.MessageDigest
import java.util.Base64
import java.util.Locale

data class ResolvedMediaStream(
    val stream: WatchStreamSource,
    val subtitles: List<WatchSubtitleSource> = emptyList(),
    val fallbackStreams: List<WatchStreamSource> = emptyList()
)

data class MediaProbeResult(
    val statusCode: Int,
    val finalUrl: String,
    val locationHeader: String?,
    val contentType: String,
    val contentDisposition: String,
    val body: String
)

/**
 * Multi-hop HTTPS stream link resolver.
 * Safely inspects intermediate player/embed/download pages to extract real, directly playable
 * HLS (.m3u8), DASH (.mpd), MP4, MKV, or WebM URLs for ExoPlayer (with Referer header support).
 *
 * Security rules:
 * - Public HTTPS URLs only (blocks HTTP cleartext, loopback, private, and link-local IPs).
 * - Rejects javascript:, data:, file:, content:, intent:, and vbscript: schemes.
 * - Strictly caps redirect hops, candidate probes, timeouts, and HTML body size.
 * - Never executes JavaScript or uses Android WebView.
 */
class StreamLinkResolver(
    private val probeFetcher: (url: String, referer: String?) -> MediaProbeResult = ::defaultProbeFetch,
    private val publicAddressChecker: (String) -> Boolean = SafeUrlValidator::resolvesToPublicAddress
) {

    fun resolveBestStream(
        candidates: List<WatchStreamSource>,
        pageReferer: String? = null
    ): ResolvedMediaStream? {
        if (candidates.isEmpty()) return null

        // 1. Return immediately if a safe direct media URL is already present.
        val directCandidates = candidates.filter {
            it.kind == StreamKind.DIRECT_PLAYABLE && SafeUrlValidator.isSafeHttpsUrl(it.url)
        }.distinctBy { it.url }
        val existingDirect = directCandidates.firstOrNull()
        if (existingDirect != null) {
            val headers = existingDirect.headers.ifEmpty {
                buildRefererHeaders(pageReferer)
            }
            val fallbacks = directCandidates.drop(1).map { fb ->
                if (fb.headers.isEmpty()) fb.copy(headers = headers) else fb
            }
            return ResolvedMediaStream(
                stream = existingDirect.copy(headers = headers),
                fallbackStreams = fallbacks
            )
        }

        // 2. Score and probe top candidate intermediate pages (embed players, watch/download mirrors).
        val ordered = candidates
            .filter { SafeUrlValidator.isSafeHttpsUrl(it.url) }
            .distinctBy { it.url }
            .sortedByDescending { scoreCandidate(it) }
            .take(MAX_CANDIDATES_TO_PROBE)

        val globalVisited = mutableSetOf<String>()
        for (candidate in ordered) {
            val resolved = resolveSingleUrl(
                startUrl = candidate.url,
                referer = pageReferer,
                preferredLabel = candidate.label,
                preferredQuality = candidate.qualityLabel,
                preferredLang = candidate.languageHint,
                globalVisited = globalVisited
            )
            if (resolved != null) return resolved
        }
        return null
    }

    fun fetchProbe(url: String, referer: String?): MediaProbeResult = probeFetcher(url, referer)

    private fun resolveSingleUrl(
        startUrl: String,
        referer: String?,
        preferredLabel: String,
        preferredQuality: String,
        preferredLang: String,
        globalVisited: MutableSet<String>
    ): ResolvedMediaStream? {
        // Transform known direct-API hosts (e.g. PixelDrain viewer page -> direct download endpoint).
        val directShortcut = tryKnownHostShortcut(startUrl)
        val queue = ArrayDeque<Pair<String, String?>>()
        if (directShortcut != null) queue.add(directShortcut to startUrl)
        queue.add(startUrl to referer)

        var hops = 0
        while (queue.isNotEmpty() && hops < MAX_HOPS_PER_CANDIDATE) {
            val (currentUrl, currentReferer) = queue.removeFirst()
            if (!globalVisited.add(currentUrl)) continue
            if (!SafeUrlValidator.isSafeHttpsUrl(currentUrl)) continue
            val host = SafeUrlValidator.extractHost(currentUrl)
            if (!publicAddressChecker(host)) continue

            // If URL itself already looks like direct media, verify quickly or return with Referer.
            if (SafeUrlValidator.isDirectMediaUrl(currentUrl)) {
                return ResolvedMediaStream(
                    stream = buildDirectSource(
                        url = currentUrl,
                        label = preferredLabel,
                        quality = preferredQuality,
                        lang = preferredLang,
                        referer = currentReferer
                    )
                )
            }

            val resp = runCatching { probeFetcher(currentUrl, currentReferer) }.getOrNull() ?: continue
            hops++

            // Handle HTTP redirects manually (blocks unsafe targets).
            if (resp.statusCode in 300..399 && !resp.locationHeader.isNullOrBlank()) {
                val next = SafeUrlValidator.resolveAgainst(currentUrl, resp.locationHeader)
                if (next != null && next !in globalVisited) {
                    queue.addFirst(next to currentUrl)
                }
                continue
            }

            val effectiveUrl = resp.finalUrl.ifBlank { currentUrl }
            if (resp.statusCode !in 200..299 && resp.statusCode != 206) continue

            // Check if server directly returned a media binary or playlist (even without file extension or disguised Content-Type).
            if (isDirectMediaResponse(resp.contentType, resp.contentDisposition, effectiveUrl, resp.body)) {
                val effectiveCt = if (resp.body.trimStart().startsWith("#EXTM3U")) {
                    "application/vnd.apple.mpegurl"
                } else {
                    resp.contentType
                }
                return ResolvedMediaStream(
                    stream = buildDirectSource(
                        url = effectiveUrl,
                        label = preferredLabel,
                        quality = preferredQuality,
                        lang = preferredLang,
                        referer = currentReferer,
                        contentType = effectiveCt
                    )
                )
            }

            val body = resp.body
            if (body.isBlank()) continue

            // Skip Cloudflare/captcha challenge HTML safely (never attempt bypass).
            if (isChallengeHtml(resp.statusCode, body)) continue

            // Parse embedded window.__PD2 player JSON before generic regex extraction.
            val pd2 = Pd2PayloadParser.parseFromHtml(body, effectiveUrl)
            if (pd2 != null && !pd2.notReady) {
                val pd2Streams = if (pd2.isSeries) {
                    pd2.seasons.firstOrNull()?.episodes?.firstOrNull()?.streams.orEmpty()
                } else {
                    pd2.movieStreams
                }
                if (pd2Streams.isNotEmpty()) {
                    return ResolvedMediaStream(
                        stream = pd2Streams.first(),
                        subtitles = pd2.subtitles,
                        fallbackStreams = pd2Streams.drop(1)
                    )
                }
            }

            val subtitles = extractSubtitlesFromHtml(body, effectiveUrl)

            // Extract direct playable media URLs from HTML, JS player configs, base64, and JSON.
            val directUrls = extractDirectMediaUrlsFromHtml(body, effectiveUrl)
            if (directUrls.isNotEmpty()) {
                val best = directUrls.first()
                val fallbacks = directUrls.drop(1).take(3).map { fbUrl ->
                    buildDirectSource(
                        url = fbUrl,
                        label = preferredLabel,
                        quality = extractQualityFromUrl(fbUrl),
                        lang = preferredLang,
                        referer = effectiveUrl
                    )
                }
                return ResolvedMediaStream(
                    stream = buildDirectSource(
                        url = best,
                        label = preferredLabel,
                        quality = preferredQuality.ifBlank { extractQualityFromUrl(best) },
                        lang = preferredLang,
                        referer = effectiveUrl
                    ),
                    subtitles = subtitles,
                    fallbackStreams = fallbacks
                )
            }

            // Enqueue next hops: nested player iframes, meta refresh, JS redirects, and direct/watch buttons.
            val nextHops = extractNextHopUrlsFromHtml(body, effectiveUrl)
            for (next in nextHops.reversed()) {
                if (next !in globalVisited) {
                    queue.addFirst(next to effectiveUrl)
                }
            }
        }
        return null
    }

    fun extractDirectMediaUrlsFromHtml(html: String, baseUrl: String): List<String> {
        val found = LinkedHashMap<String, Int>()
        fun addCandidate(raw: String, bonus: Int = 0) {
            val cleaned = SafeUrlValidator.decodeHtmlEntities(raw)
                .replace("\\/", "/")
                .replace("\\u0026", "&")
                .replace("\\u003d", "=")
                .replace("\\u003f", "?")
                .trim()
                .trim('"', '\'', '`', ';', ',', ')')
            val resolved = SafeUrlValidator.resolveAgainst(baseUrl, cleaned) ?: return
            if (!SafeUrlValidator.isDirectMediaUrl(resolved)) return
            // Skip tiny teaser/preview/ad clips where URL clearly says preview/ad/sample.
            val lower = resolved.lowercase(Locale.US)
            if (lower.contains("preview") && lower.contains("thumb")) return
            val score = bonus + when {
                lower.contains(".m3u8") -> 50
                lower.contains(".mpd") -> 45
                lower.contains("1080") -> 40
                lower.contains("720") -> 35
                lower.contains(".mp4") -> 30
                lower.contains(".mkv") -> 25
                else -> 20
            }
            val existing = found[resolved]
            if (existing == null || score > existing) found[resolved] = score
        }

        // <video> / <source>
        MEDIA_TAG_REGEX.findAll(html).forEach { m -> addCandidate(m.groupValues[1], bonus = 60) }

        // Inline JS / JSON configs: file: "...", source: "...", src: "...", contentUrl: "..."
        JS_MEDIA_KEY_REGEX.findAll(html).forEach { m -> addCandidate(m.groupValues[1], bonus = 55) }

        // hls.loadSource("...")
        HLS_LOAD_REGEX.findAll(html).forEach { m -> addCandidate(m.groupValues[1], bonus = 60) }

        // Safe Base64 atob("...") decoding (no eval, strict HTTPS direct media check).
        ATOB_REGEX.findAll(html).forEach { m ->
            val b64 = m.groupValues[1].trim()
            if (b64.length in 16..600) {
                val decoded = runCatching {
                    String(Base64.getDecoder().decode(b64), Charsets.UTF_8)
                }.getOrNull()
                if (!decoded.isNullOrBlank()) addCandidate(decoded, bonus = 50)
            }
        }

        // Raw escaped or plain HTTPS media URLs anywhere in HTML/scripts.
        RAW_MEDIA_URL_REGEX.findAll(html).forEach { m -> addCandidate(m.groupValues[1], bonus = 15) }

        // URL-encoded embedded media links (?url=https%3A%2F%2F...mp4)
        ENCODED_MEDIA_PARAM_REGEX.findAll(html).forEach { m ->
            val decoded = runCatching { URLDecoder.decode(m.groupValues[1], Charsets.UTF_8.name()) }.getOrNull()
            if (!decoded.isNullOrBlank()) addCandidate(decoded, bonus = 25)
        }

        // <a href="..."> pointing straight to .m3u8/.mp4/.mkv/.webm/.mpd
        ANCHOR_HREF_REGEX.findAll(html).forEach { m -> addCandidate(m.groupValues[1], bonus = 30) }

        return found.entries
            .sortedByDescending { it.value }
            .map { it.key }
    }

    fun extractNextHopUrlsFromHtml(html: String, baseUrl: String): List<String> {
        val currentHost = SafeUrlValidator.extractHost(baseUrl)
        val candidates = mutableListOf<Pair<Int, String>>()

        fun push(raw: String, score: Int) {
            val cleaned = SafeUrlValidator.decodeHtmlEntities(raw).replace("\\/", "/").trim()
            val resolved = SafeUrlValidator.resolveAgainst(baseUrl, cleaned) ?: return
            val host = SafeUrlValidator.extractHost(resolved)
            if (host.isBlank() || isNoiseHost(host)) return
            candidates.add(score to resolved)
        }

        // Meta refresh
        META_REFRESH_REGEX.find(html)?.let { m -> push(m.groupValues[1], 100) }

        // JS redirects
        JS_REDIRECT_REGEX.findAll(html).forEach { m -> push(m.groupValues[1], 95) }

        // Nested player iframes
        IFRAME_REGEX.findAll(html).forEach { m -> push(m.groupValues[1], 90) }

        // Known direct-link/player action anchors
        ACTION_ANCHOR_REGEX.findAll(html).forEach { m ->
            val href = m.groupValues[1]
            val label = TAG_STRIP_REGEX.replace(m.groupValues[2], " ").trim().lowercase(Locale.US)
            val resolved = SafeUrlValidator.resolveAgainst(baseUrl, SafeUrlValidator.decodeHtmlEntities(href))
                ?: return@forEach
            val host = SafeUrlValidator.extractHost(resolved)
            if (isNoiseHost(host)) return@forEach
            var score = 0
            if (label.contains("instant") || label.contains("direct")) score += 85
            if (label.contains("watch") || label.contains("play online") || label.contains("stream")) score += 75
            if (label.contains("fast") || label.contains("cloud") || label.contains("server 1") || label.contains("fsl")) score += 65
            if (label.contains("download")) score += 55
            if (label.contains("1080p")) score += 12
            if (label.contains("720p")) score += 8
            if (host.contains("pixeldrain")) score += 70
            if (host != currentHost && score > 0) score += 10
            if (score >= 55) candidates.add(score to resolved)
        }

        // Also transform PixelDrain links directly.
        val expanded = mutableListOf<Pair<Int, String>>()
        for ((score, url) in candidates) {
            tryKnownHostShortcut(url)?.let { shortcut ->
                expanded.add((score + 20) to shortcut)
            }
            expanded.add(score to url)
        }

        return expanded
            .distinctBy { it.second }
            .sortedByDescending { it.first }
            .map { it.second }
            .take(5)
    }

    fun tryKnownHostShortcut(url: String): String? {
        val host = SafeUrlValidator.extractHost(url)
        // PixelDrain viewer page: https://pixeldrain.com/u/<id> -> direct HTTPS download stream
        if (host == "pixeldrain.com" || host.endsWith(".pixeldrain.com")) {
            val m = Regex("""/u/([A-Za-z0-9_-]{4,24})""").find(url) ?: return null
            return "https://pixeldrain.com/api/file/${m.groupValues[1]}?download"
        }
        return null
    }

    fun isDirectMediaResponse(
        contentType: String,
        contentDisposition: String,
        url: String,
        body: String = ""
    ): Boolean {
        val ct = contentType.lowercase(Locale.US)
        val cd = contentDisposition.lowercase(Locale.US)
        if (ct.startsWith("video/") ||
            ct.contains("mpegurl") ||
            ct.contains("dash+xml") ||
            ct.contains("application/x-matroska")
        ) {
            return true
        }
        if (body.trimStart().startsWith("#EXTM3U")) {
            return true
        }
        val mediaExts = listOf(".mp4", ".mkv", ".webm", ".mov", ".m3u8", ".mpd")
        if (ct.contains("octet-stream") && (mediaExts.any { cd.contains(it) } || mediaExts.any { url.lowercase(Locale.US).contains(it) })) {
            return true
        }
        return false
    }

    private fun extractSubtitlesFromHtml(html: String, baseUrl: String): List<WatchSubtitleSource> {
        val list = LinkedHashMap<String, WatchSubtitleSource>()
        TRACK_TAG_REGEX.findAll(html).forEach { m ->
            val tag = m.value
            val src = extractAttr(tag, "src")?.let { SafeUrlValidator.resolveAgainst(baseUrl, it) } ?: return@forEach
            if (!SafeUrlValidator.isSubtitleUrl(src)) return@forEach
            val label = extractAttr(tag, "label").orEmpty().ifBlank { "Subtitle" }
            val lang = extractAttr(tag, "srclang").orEmpty().ifBlank { "en" }
            val mime = if (src.endsWith(".srt", ignoreCase = true)) "application/x-subrip" else "text/vtt"
            list.putIfAbsent(src, WatchSubtitleSource(label = label, language = lang, url = src, mimeType = mime))
        }
        return list.values.take(10)
    }

    private fun buildDirectSource(
        url: String,
        label: String,
        quality: String,
        lang: String,
        referer: String?,
        contentType: String = ""
    ): WatchStreamSource {
        val format = when {
            url.contains(".m3u8", true) || contentType.contains("mpegurl", true) -> "HLS"
            url.contains(".mpd", true) || contentType.contains("dash+xml", true) -> "DASH"
            url.contains(".mkv", true) || contentType.contains("matroska", true) -> "MKV"
            url.contains(".webm", true) || contentType.contains("webm", true) -> "WEBM"
            else -> "MP4"
        }
        val cleanLabel = when {
            quality.isNotBlank() -> "$quality $format"
            label.isNotBlank() && !label.contains("http", true) && !label.contains("movielink", true) ->
                label.replace(Regex("""\s*\([^)]*\)"""), "").trim().take(32).ifBlank { "$format Stream" }
            else -> "$format Stream"
        }
        return WatchStreamSource(
            id = stableId(url),
            label = cleanLabel,
            url = url,
            kind = StreamKind.DIRECT_PLAYABLE,
            qualityLabel = quality.ifBlank { extractQualityFromUrl(url) },
            languageHint = lang,
            formatHint = format,
            headers = buildRefererHeaders(referer)
        )
    }

    private fun buildRefererHeaders(referer: String?): Map<String, String> {
        val safeRef = referer?.takeIf { SafeUrlValidator.isSafeHttpsUrl(it) } ?: return emptyMap()
        val origin = SafeUrlValidator.extractOrigin(safeRef)?.trimEnd('/')
        return buildMap {
            put("Referer", safeRef)
            if (!origin.isNullOrBlank()) put("Origin", origin)
        }
    }

    private fun scoreCandidate(source: WatchStreamSource): Int {
        val label = source.label.lowercase(Locale.US)
        val url = source.url.lowercase(Locale.US)
        var score = 0
        if (source.kind == StreamKind.DIRECT_PLAYABLE) score += 200
        if (label.contains("instant") || label.contains("direct")) score += 60
        if (label.contains("watch") || label.contains("player") || label.contains("stream") || label.contains("play")) score += 50
        if (label.contains("cloud") || label.contains("fast") || label.contains("server 1") || label.contains("fsl")) score += 35
        if (url.contains("pixeldrain") || url.contains("embed") || url.contains("player") || url.contains("stream")) score += 30
        if (source.qualityLabel.contains("1080") || label.contains("1080")) score += 16
        else if (source.qualityLabel.contains("720") || label.contains("720")) score += 12
        else if (source.qualityLabel.contains("480") || label.contains("480")) score += 6
        if (isNoiseHost(SafeUrlValidator.extractHost(url))) score -= 200
        return score
    }

    private fun isChallengeHtml(statusCode: Int, html: String): Boolean {
        val lower = html.lowercase(Locale.US)
        if (statusCode == 403 || statusCode == 429 || statusCode == 503) {
            if (lower.contains("cloudflare") || lower.contains("cf-chl") || lower.contains("just a moment") || lower.contains("turnstile")) {
                return true
            }
        }
        return lower.contains("__cf_chl_opt") || lower.contains("cf-browser-verification")
    }

    private fun isNoiseHost(host: String): Boolean {
        val h = host.lowercase(Locale.US)
        return h.contains("telegram") || h.contains("t.me") ||
            h.contains("facebook") || h.contains("instagram") ||
            h.contains("twitter") || h.contains("whatsapp") ||
            h.contains("doubleclick") || h.contains("googlesyndication") ||
            h.contains("google-analytics") || h.contains("fonts.googleapis")
    }

    private fun extractQualityFromUrl(url: String): String = when {
        url.contains("2160", true) || url.contains("4k", true) -> "4K"
        url.contains("1080", true) -> "1080p"
        url.contains("720", true) -> "720p"
        url.contains("480", true) -> "480p"
        url.contains("360", true) -> "360p"
        else -> ""
    }

    private fun extractAttr(tag: String, attrName: String): String? {
        val r = Regex("""\b${Regex.escape(attrName)}\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
        return r.find(tag)?.groupValues?.getOrNull(1)?.let { SafeUrlValidator.decodeHtmlEntities(it).trim() }
    }

    private fun stableId(url: String): String {
        val md = MessageDigest.getInstance("SHA-1")
        return md.digest(url.trim().toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
            .take(16)
    }

    companion object {
        const val USER_AGENT =
            "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"
        private const val MAX_CANDIDATES_TO_PROBE = 8
        private const val MAX_HOPS_PER_CANDIDATE = 5
        private const val TIMEOUT_MS = 8_000
        private const val MAX_HTML_BYTES = 1536 * 1024

        private val MEDIA_TAG_REGEX = Regex(
            """<(?:source|video)[^>]+src\s*=\s*["']([^"']+)["']""",
            RegexOption.IGNORE_CASE
        )
        private val JS_MEDIA_KEY_REGEX = Regex(
            """["']?(?:file|source|src|url|videoUrl|streamUrl|contentUrl|hlsUrl|mp4Url)["']?\s*[:=]\s*["'](https?:(?://|\\\/\\\/)[^"'\s<>]{8,})["']""",
            RegexOption.IGNORE_CASE
        )
        private val HLS_LOAD_REGEX = Regex(
            """loadSource\s*\(\s*["'](https?:(?://|\\\/\\\/)[^"'\s<>]+)["']""",
            RegexOption.IGNORE_CASE
        )
        private val ATOB_REGEX = Regex("""atob\s*\(\s*["']([A-Za-z0-9+/=]{16,600})["']\s*\)""")
        private val RAW_MEDIA_URL_REGEX = Regex(
            """(https?:(?://|\\\/\\\/)(?:\\\/|[^\s"'<>\\)])+?\.(?:m3u8|mpd|mp4|mkv|webm|mov)(?:\?[^\s"'<>)]*)?)""",
            RegexOption.IGNORE_CASE
        )
        private val ENCODED_MEDIA_PARAM_REGEX = Regex(
            """[?&](?:url|src|file|link|video|stream)=(https?%3A%2F%2F[^&"'<>\s]+)""",
            RegexOption.IGNORE_CASE
        )
        private val ANCHOR_HREF_REGEX = Regex("""<a[^>]+href\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
        private val ACTION_ANCHOR_REGEX = Regex("""<a[^>]+href\s*=\s*["']([^"']+)["'][^>]*>([\s\S]*?)</a>""", RegexOption.IGNORE_CASE)
        private val IFRAME_REGEX = Regex("""<iframe[^>]+(?:src|data-src|data-litespeed-src)\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
        private val META_REFRESH_REGEX = Regex(
            """<meta[^>]*http-equiv\s*=\s*["']?refresh["']?[^>]*content\s*=\s*["'][^"']*url\s*=\s*([^"';>\s]+)""",
            RegexOption.IGNORE_CASE
        )
        private val JS_REDIRECT_REGEX = Regex(
            """(?:window\.)?location(?:\.href|\.replace|\.assign)?\s*[=(]\s*["'](https?://[^"']+)["']""",
            RegexOption.IGNORE_CASE
        )
        private val TRACK_TAG_REGEX = Regex("""<track\b[^>]*>""", RegexOption.IGNORE_CASE)
        private val TAG_STRIP_REGEX = Regex("""<[^>]+>""")

        fun defaultProbeFetch(url: String, referer: String?): MediaProbeResult {
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                requestMethod = "GET"
                connectTimeout = TIMEOUT_MS
                readTimeout = TIMEOUT_MS
                useCaches = false
                setRequestProperty("User-Agent", USER_AGENT)
                setRequestProperty("Accept", "text/html,application/xhtml+xml,video/*,application/vnd.apple.mpegurl,*/*;q=0.8")
                if (!referer.isNullOrBlank() && SafeUrlValidator.isSafeHttpsUrl(referer)) {
                    setRequestProperty("Referer", referer)
                }
            }
            return try {
                val code = conn.responseCode
                val location = conn.getHeaderField("Location")
                val contentType = conn.contentType.orEmpty()
                val contentDisposition = conn.getHeaderField("Content-Disposition").orEmpty()
                val finalUrl = conn.url?.toString().orEmpty().ifBlank { url }
                val lowerCt = contentType.lowercase(Locale.US)
                // Do not read binary video bodies into memory!
                val isTextual = lowerCt.contains("text/html") ||
                    lowerCt.contains("application/xhtml") ||
                    lowerCt.contains("json") ||
                    lowerCt.contains("javascript") ||
                    lowerCt.contains("mpegurl") ||
                    lowerCt.contains("text/plain") ||
                    (lowerCt.isBlank() && !SafeUrlValidator.isDirectMediaUrl(finalUrl))
                var effectiveContentType = contentType
                val body = if (code in 200..299 && isTextual) {
                    val stream = conn.inputStream
                    if (stream != null) {
                        BufferedInputStream(stream).use { input ->
                            val out = ByteArrayOutputStream()
                            val buf = ByteArray(8192)
                            var total = 0
                            while (total < MAX_HTML_BYTES) {
                                val n = input.read(buf, 0, minOf(buf.size, MAX_HTML_BYTES - total))
                                if (n <= 0) break
                                out.write(buf, 0, n)
                                total += n
                            }
                            out.toString(Charsets.UTF_8.name())
                        }
                    } else {
                        ""
                    }
                } else if (code in 200..299 && lowerCt.startsWith("image/")) {
                    // Peek up to 64 bytes in case an HLS #EXTM3U playlist is served with an image/* Content-Type.
                    val stream = conn.inputStream
                    if (stream != null) {
                        BufferedInputStream(stream).use { input ->
                            val peek = ByteArray(64)
                            val n = input.read(peek)
                            if (n > 0) {
                                val prefix = String(peek, 0, n, Charsets.UTF_8)
                                if (prefix.trimStart().startsWith("#EXTM3U")) {
                                    effectiveContentType = "application/vnd.apple.mpegurl"
                                    prefix
                                } else {
                                    ""
                                }
                            } else {
                                ""
                            }
                        }
                    } else {
                        ""
                    }
                } else {
                    ""
                }
                MediaProbeResult(
                    statusCode = code,
                    finalUrl = finalUrl,
                    locationHeader = location,
                    contentType = effectiveContentType,
                    contentDisposition = contentDisposition,
                    body = body
                )
            } finally {
                conn.disconnect()
            }
        }
    }
}
