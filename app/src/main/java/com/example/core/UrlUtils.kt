package com.example.core

import java.net.URI
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.Locale

enum class SearchEngine(
    val id: String,
    val displayName: String,
    val searchTemplate: String,
    val hostHint: String
) {
    GOOGLE(
        id = "google",
        displayName = "Google",
        searchTemplate = "https://www.google.com/search?q=%s",
        hostHint = "google.com"
    ),
    DUCKDUCKGO(
        id = "duckduckgo",
        displayName = "DuckDuckGo",
        searchTemplate = "https://duckduckgo.com/?q=%s",
        hostHint = "duckduckgo.com"
    ),
    BRAVE(
        id = "brave",
        displayName = "Brave Search",
        searchTemplate = "https://search.brave.com/search?q=%s",
        hostHint = "search.brave.com"
    ),
    STARTPAGE(
        id = "startpage",
        displayName = "Startpage",
        searchTemplate = "https://www.startpage.com/sp/search?query=%s",
        hostHint = "startpage.com"
    ),
    WIKIPEDIA(
        id = "wikipedia",
        displayName = "Wikipedia",
        searchTemplate = "https://en.wikipedia.org/wiki/Special:Search?search=%s",
        hostHint = "en.wikipedia.org"
    );

    companion object {
        fun fromId(id: String?): SearchEngine {
            return entries.firstOrNull { it.id == id } ?: GOOGLE
        }
    }
}

object UrlUtils {

    private val internalSchemes = setOf("about", "moz-extension", "resource", "data", "blob")
    private val externalSchemes = setOf("tel", "sms", "mailto", "geo", "intent", "market")
    private val trackingParams = setOf(
        "fbclid", "gclid", "dclid", "gbraid", "wbraid", "msclkid",
        "mc_cid", "mc_eid", "igshid", "yclid", "wickedid", "_hsenc", "_hsmi",
        "utm_source", "utm_medium", "utm_campaign", "utm_term", "utm_content", "utm_id",
        "si", "feature", "spm"
    )
    private val ipv4Regex = Regex("""^(\d{1,3}\.){3}\d{1,3}(:\d+)?([/?#].*)?$""")
    private val ipv6LiteralRegex = Regex("""^\[[0-9a-fA-F:]+(%[a-zA-Z0-9._-]+)?\](:\d+)?([/?#].*)?$""")
    private val domainRegex = Regex("""^([a-zA-Z0-9-]+\.)+([a-zA-Z]{2,}|xn--[a-zA-Z0-9]{2,})(:\d+)?([/?#].*)?$""")
    private val localhostRegex = Regex("""^localhost(:\d+)?([/?#].*)?$""", RegexOption.IGNORE_CASE)
    private val multiPartSecondLevelTlds = setOf("co", "com", "org", "net", "gov", "edu", "ac")

    fun resolveInput(rawInput: String, searchEngine: SearchEngine): String {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) return ""

        val lower = trimmed.lowercase(Locale.US)
        val colonIdx = lower.indexOf(':')
        if (colonIdx > 0 && !trimmed.contains(' ')) {
            val scheme = lower.substring(0, colonIdx)
            if (scheme == "http" || scheme == "https") {
                return normalizeHttpSchemeAndHost(trimmed)
            }
            if (scheme == "ftp" || scheme == "ftps") {
                return if (trimmed.contains("://")) trimmed else "$scheme://${trimmed.substring(colonIdx + 1).trimStart('/')}"
            }
            if (scheme in internalSchemes || scheme in externalSchemes) {
                return trimmed
            }
        }

        if (!trimmed.contains(' ')) {
            if (localhostRegex.matches(trimmed) || ipv4Regex.matches(trimmed) || ipv6LiteralRegex.matches(trimmed)) {
                return normalizeHttpSchemeAndHost("http://$trimmed")
            }
            if (domainRegex.matches(trimmed)) {
                val hostPart = trimmed.substringBefore('/').substringBefore('?').substringBefore(':')
                val defaultScheme = if (LocalNetworkPolicy.isPrivateOrLanHost(hostPart)) "http" else "https"
                return normalizeHttpSchemeAndHost("$defaultScheme://$trimmed")
            }
        }

        val encoded = try {
            URLEncoder.encode(trimmed, StandardCharsets.UTF_8.name())
        } catch (_: Throwable) {
            trimmed.replace(" ", "+")
        }
        return searchEngine.searchTemplate.replace("%s", encoded)
    }

    /**
     * Lowercases scheme and host while preserving exact path, query, and fragment verbatim.
     */
    private fun normalizeHttpSchemeAndHost(url: String): String {
        val schemeSep = url.indexOf("://")
        if (schemeSep <= 0) return url
        val scheme = url.substring(0, schemeSep).lowercase(Locale.US)
        val afterScheme = url.substring(schemeSep + 3)
        val authorityEnd = afterScheme.indexOfFirst { it == '/' || it == '?' || it == '#' }
        return if (authorityEnd < 0) {
            "$scheme://${afterScheme.lowercase(Locale.US)}"
        } else {
            val authority = afterScheme.substring(0, authorityEnd).lowercase(Locale.US)
            val rest = afterScheme.substring(authorityEnd)
            val normalizedRest = if (rest.startsWith("?") || rest.startsWith("#")) "/$rest" else rest
            "$scheme://$authority$normalizedRest"
        }
    }

    /**
     * Builds the www. / non-www. variant of an http(s) URL while keeping scheme, port, path,
     * query, and fragment identical. Returns null for non-apex subdomains, IPv4, or localhost.
     */
    fun toggleWwwVariant(url: String): String? {
        if (!isHttpOrHttps(url)) return null
        val schemeSep = url.indexOf("://")
        if (schemeSep <= 0) return null
        val scheme = url.substring(0, schemeSep).lowercase(Locale.US)
        val afterScheme = url.substring(schemeSep + 3)
        val authorityEnd = afterScheme.indexOfFirst { it == '/' || it == '?' || it == '#' }
        val authority = if (authorityEnd < 0) afterScheme else afterScheme.substring(0, authorityEnd)
        val rest = if (authorityEnd < 0) "" else afterScheme.substring(authorityEnd)

        val hostPortSplit = authority.indexOf(':')
        val host = (if (hostPortSplit < 0) authority else authority.substring(0, hostPortSplit)).lowercase(Locale.US)
        val portPart = if (hostPortSplit < 0) "" else authority.substring(hostPortSplit)

        if (host.isBlank() || host == "localhost" || ipv4Regex.matches(host)) return null
        val labels = host.split('.').filter { it.isNotBlank() }
        if (labels.size < 2) return null

        val toggledHost = if (host.startsWith("www.")) {
            host.removePrefix("www.")
        } else {
            val isApex = labels.size == 2 ||
                (labels.size == 3 && labels.last().length == 2 && labels[1] in multiPartSecondLevelTlds)
            if (!isApex) return null
            "www.$host"
        }
        return "$scheme://$toggledHost$portPart$rest"
    }

    fun extractHost(url: String): String {
        if (url.isBlank()) return ""
        val safeUrl = if (LocalNetworkPolicy.isFtpUrl(url)) LocalNetworkPolicy.redactFtpUrl(url) else url
        return try {
            val uri = URI(safeUrl)
            val host = uri.host ?: return safeUrl.take(40)
            host.removePrefix("www.").removePrefix("m.")
        } catch (_: Throwable) {
            safeUrl.removePrefix("https://")
                .removePrefix("http://")
                .removePrefix("ftps://")
                .removePrefix("ftp://")
                .substringBefore('/')
                .substringBefore('?')
                .substringAfterLast('@')
                .removePrefix("www.")
                .take(40)
        }
    }

    fun extractRawHost(url: String): String {
        val safeUrl = if (LocalNetworkPolicy.isFtpUrl(url)) LocalNetworkPolicy.redactFtpUrl(url) else url
        return try {
            URI(safeUrl).host?.trimStart('[')?.trimEnd(']')?.lowercase(Locale.US).orEmpty()
        } catch (_: Throwable) {
            LocalNetworkPolicy.extractRawHost(safeUrl)
        }
    }

    data class FormattedDisplayUrl(
        val schemePrefix: String,
        val hostPart: String,
        val restPart: String
    )

    fun formatDisplayUrl(url: String): FormattedDisplayUrl {
        val trimmed = url.trim()
        if (trimmed.isEmpty()) return FormattedDisplayUrl("", "", "")
        val safe = if (LocalNetworkPolicy.isFtpUrl(trimmed)) {
            LocalNetworkPolicy.redactFtpUrl(trimmed)
        } else {
            trimmed
        }
        val lower = safe.lowercase(Locale.US)
        val (schemePrefix, remainder) = when {
            lower.startsWith("https://") -> "" to safe.substring(8)
            lower.startsWith("http://") -> "http://" to safe.substring(7)
            lower.startsWith("ftps://") -> "ftps://" to safe.substring(7)
            lower.startsWith("ftp://") -> "ftp://" to safe.substring(6)
            else -> return FormattedDisplayUrl("", safe, "")
        }
        val splitIdx = remainder.indexOfFirst { it == '/' || it == '?' || it == '#' }
        return if (splitIdx < 0) {
            FormattedDisplayUrl(schemePrefix, remainder, "")
        } else {
            FormattedDisplayUrl(
                schemePrefix = schemePrefix,
                hostPart = remainder.substring(0, splitIdx),
                restPart = remainder.substring(splitIdx)
            )
        }
    }

    fun isExternalScheme(url: String): Boolean {
        val lower = url.trim().lowercase(Locale.US)
        val colon = lower.indexOf(':')
        if (colon <= 0) return false
        val scheme = lower.substring(0, colon)
        return scheme in externalSchemes
    }

    fun isHttpOrHttps(url: String): Boolean {
        val lower = url.trim().lowercase(Locale.US)
        return lower.startsWith("https://") || lower.startsWith("http://")
    }

    fun isFtpOrFtps(url: String): Boolean = LocalNetworkPolicy.isFtpUrl(url)

    fun isYoutubeUrl(url: String): Boolean {
        val host = extractRawHost(url)
        return host == "youtube.com" ||
            host == "www.youtube.com" ||
            host == "m.youtube.com" ||
            host == "music.youtube.com" ||
            host == "youtu.be"
    }

    fun applyYoutubeMobilePreference(url: String, isDesktopMode: Boolean): String {
        val host = extractRawHost(url)
        if (host.isEmpty()) return url
        return if (!isDesktopMode && (host == "youtube.com" || host == "www.youtube.com")) {
            url.replaceFirst("://$host", "://m.youtube.com", ignoreCase = true)
        } else if (isDesktopMode && host == "m.youtube.com") {
            url.replaceFirst("://m.youtube.com", "://www.youtube.com", ignoreCase = true)
        } else {
            url
        }
    }

    fun stripTrackingParams(url: String): String {
        if (!isHttpOrHttps(url) || !url.contains('?')) return url
        if (GoogleDomainPolicy.isGoogleServiceAllowlistedHost(url)) return url
        return try {
            val uri = URI(url)
            val rawQuery = uri.rawQuery ?: return url
            val host = uri.host?.lowercase(Locale.US).orEmpty()
            // Keep "si" and "feature" only off non-YouTube or strip generic tracking params safely.
            val kept = rawQuery.split('&').filter { part ->
                val key = part.substringBefore('=').lowercase(Locale.US)
                if (key == "v" || key == "t" || key == "list" || key == "index") {
                    true
                } else if (key == "feature" && host.contains("youtube.com")) {
                    false
                } else {
                    key !in trackingParams
                }
            }
            val base = url.substringBefore('?')
            val fragment = uri.rawFragment?.let { "#$it" }.orEmpty()
            if (kept.isEmpty()) {
                base + fragment
            } else {
                base + "?" + kept.joinToString("&") + fragment
            }
        } catch (_: Throwable) {
            url
        }
    }

    fun sanitizeFileName(rawName: String?, mimeType: String? = null): String {
        val base = (rawName ?: "")
            .substringAfterLast('/')
            .substringAfterLast('\\')
            .replace(Regex("""[\\/:*?"<>|\u0000-\u001F]+"""), "_")
            .replace(Regex("""_+\."""), ".")
            .trim()
            .trimStart('.')

        val clean = if (base.isBlank()) {
            "luma_download_${System.currentTimeMillis()}"
        } else {
            base.take(120)
        }

        if (clean.contains('.')) return clean
        val ext = when {
            mimeType == null -> ""
            mimeType.contains("pdf", ignoreCase = true) -> ".pdf"
            mimeType.contains("png", ignoreCase = true) -> ".png"
            mimeType.contains("jpeg", ignoreCase = true) || mimeType.contains("jpg", ignoreCase = true) -> ".jpg"
            mimeType.contains("webp", ignoreCase = true) -> ".webp"
            mimeType.contains("mp4", ignoreCase = true) -> ".mp4"
            mimeType.contains("webm", ignoreCase = true) -> ".webm"
            mimeType.contains("zip", ignoreCase = true) -> ".zip"
            mimeType.contains("xpinstall", ignoreCase = true) -> ".xpi"
            mimeType.contains("text/plain", ignoreCase = true) -> ".txt"
            mimeType.contains("html", ignoreCase = true) -> ".html"
            else -> ""
        }
        return clean + ext
    }

    fun buildFaviconUrl(url: String): String {
        if (!isHttpOrHttps(url)) return ""
        val host = extractRawHost(url)
        if (host.isBlank()) return ""
        val encoded = try {
            URLEncoder.encode(host, StandardCharsets.UTF_8.name())
        } catch (_: Throwable) {
            host
        }
        return "https://www.google.com/s2/favicons?domain=$encoded&sz=128"
    }

    fun buildTranslateUrl(targetUrl: String, targetLang: String = "en"): String {
        val encoded = try {
            URLEncoder.encode(targetUrl, StandardCharsets.UTF_8.name())
        } catch (_: Throwable) {
            targetUrl
        }
        return "https://translate.google.com/translate?sl=auto&tl=$targetLang&u=$encoded"
    }
}
