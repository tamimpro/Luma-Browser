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

    /**
     * Strips any userinfo (`user[:pass]@`) segment from the authority of a URL so
     * phishing/spoof URLs like `https://trusted.example@evil.example/` never display
     * `trusted.example` as the host.
     */
    fun stripUserinfo(url: String): String {
        val trimmed = url.trim()
        if (trimmed.isEmpty()) return ""
        val schemeSep = trimmed.indexOf("://")
        if (schemeSep <= 0) return trimmed
        val scheme = trimmed.substring(0, schemeSep)
        val afterScheme = trimmed.substring(schemeSep + 3)
        val authorityEnd = afterScheme.indexOfFirst { it == '/' || it == '?' || it == '#' }
        val authority = if (authorityEnd < 0) afterScheme else afterScheme.substring(0, authorityEnd)
        val rest = if (authorityEnd < 0) "" else afterScheme.substring(authorityEnd)
        val atIdx = authority.lastIndexOf('@')
        if (atIdx < 0) return trimmed
        val cleanAuthority = authority.substring(atIdx + 1)
        return if (cleanAuthority.isBlank()) trimmed else "$scheme://$cleanAuthority$rest"
    }

    fun extractHost(url: String): String {
        if (url.isBlank()) return ""
        val safeUrl = stripUserinfo(
            if (LocalNetworkPolicy.isFtpUrl(url)) LocalNetworkPolicy.redactFtpUrl(url) else url
        )
        return try {
            val uri = URI(safeUrl)
            val host = uri.host ?: return fallbackExtractHost(safeUrl)
            host.trimStart('[').trimEnd(']').lowercase(Locale.US)
                .removePrefix("www.")
                .removePrefix("m.")
        } catch (_: Throwable) {
            fallbackExtractHost(safeUrl)
        }
    }

    private fun fallbackExtractHost(safeUrl: String): String {
        val withoutScheme = safeUrl
            .substringAfter("://", safeUrl)
            .substringBefore('/')
            .substringBefore('?')
            .substringBefore('#')
            .substringAfterLast('@')
        val hostOnly = if (withoutScheme.startsWith("[")) {
            withoutScheme.substringBefore(']').trimStart('[')
        } else {
            withoutScheme.substringBefore(':')
        }
        return hostOnly.lowercase(Locale.US)
            .removePrefix("www.")
            .removePrefix("m.")
    }

    fun extractRawHost(url: String): String {
        if (url.isBlank()) return ""
        val safeUrl = stripUserinfo(
            if (LocalNetworkPolicy.isFtpUrl(url)) LocalNetworkPolicy.redactFtpUrl(url) else url
        )
        return try {
            URI(safeUrl).host?.trimStart('[')?.trimEnd(']')?.lowercase(Locale.US)
                ?: LocalNetworkPolicy.extractRawHost(safeUrl)
        } catch (_: Throwable) {
            LocalNetworkPolicy.extractRawHost(safeUrl)
        }
    }

    /**
     * Extracts the registrable domain (eTLD+1) for a URL or host, always stripping any userinfo@.
     * Returns IP literals and localhost verbatim.
     */
    fun extractRegistrableDomain(urlOrHost: String): String {
        val host = extractRawHost(urlOrHost).trimEnd('.')
        if (host.isBlank()) return ""
        if (host == "localhost" || ipv4Regex.matches(host) || host.contains(':')) return host
        val labels = host.split('.').filter { it.isNotBlank() }
        if (labels.size <= 2) return host
        val secondLast = labels[labels.size - 2]
        val last = labels.last()
        val isMultiPartPublicSuffix = last.length == 2 && secondLast in multiPartSecondLevelTlds
        return if (isMultiPartPublicSuffix && labels.size >= 3) {
            labels.takeLast(3).joinToString(".")
        } else {
            labels.takeLast(2).joinToString(".")
        }
    }

    data class SplitDisplayHost(
        val schemePrefix: String = "",
        val subdomainPrefix: String,
        val registrableDomain: String,
        val portSuffix: String,
        val pathAndQuery: String = ""
    ) {
        val fullHost: String
            get() = buildString {
                append(subdomainPrefix)
                append(registrableDomain)
            }

        val fullHostWithPort: String
            get() = buildString {
                append(subdomainPrefix)
                append(registrableDomain)
                append(portSuffix)
            }
    }

    /**
     * Splits a URL's real host (with userinfo stripped) into scheme + subdomain prefix + registrable domain + port + path,
     * so UI renderers can keep the full registrable domain always visible and never truncated away.
     */
    fun splitHostForDisplay(url: String): SplitDisplayHost {
        val formatted = formatDisplayUrl(url)
        val rawAuthority = formatted.hostPart
        if (rawAuthority.isBlank()) {
            return SplitDisplayHost(
                schemePrefix = formatted.schemePrefix,
                subdomainPrefix = "",
                registrableDomain = "",
                portSuffix = "",
                pathAndQuery = formatted.restPart
            )
        }

        val (hostNoPort, portSuffix) = if (rawAuthority.startsWith("[")) {
            val closeBracket = rawAuthority.indexOf(']')
            if (closeBracket > 0 && closeBracket < rawAuthority.lastIndex && rawAuthority[closeBracket + 1] == ':') {
                rawAuthority.substring(0, closeBracket + 1) to rawAuthority.substring(closeBracket + 1)
            } else {
                rawAuthority to ""
            }
        } else {
            val colon = rawAuthority.lastIndexOf(':')
            if (colon > 0 && rawAuthority.substring(colon + 1).all { it.isDigit() }) {
                rawAuthority.substring(0, colon) to rawAuthority.substring(colon)
            } else {
                rawAuthority to ""
            }
        }

        val cleanHost = hostNoPort.lowercase(Locale.US).trimEnd('.')
        val registrable = extractRegistrableDomain(cleanHost)
        if (registrable.isBlank() || cleanHost == registrable || !cleanHost.endsWith(".$registrable")) {
            return SplitDisplayHost(
                schemePrefix = formatted.schemePrefix,
                subdomainPrefix = "",
                registrableDomain = cleanHost,
                portSuffix = portSuffix,
                pathAndQuery = formatted.restPart
            )
        }
        val sub = cleanHost.removeSuffix(registrable) // includes trailing '.'
        return SplitDisplayHost(
            schemePrefix = formatted.schemePrefix,
            subdomainPrefix = sub,
            registrableDomain = registrable,
            portSuffix = portSuffix,
            pathAndQuery = formatted.restPart
        )
    }

    data class FormattedDisplayUrl(
        val schemePrefix: String,
        val hostPart: String,
        val restPart: String
    )

    fun formatDisplayUrl(url: String): FormattedDisplayUrl {
        val trimmed = url.trim()
        if (trimmed.isEmpty()) return FormattedDisplayUrl("", "", "")
        val safe = stripUserinfo(
            if (LocalNetworkPolicy.isFtpUrl(trimmed)) {
                LocalNetworkPolicy.redactFtpUrl(trimmed)
            } else {
                trimmed
            }
        )
        val lower = safe.lowercase(Locale.US)
        val (schemePrefix, remainder) = when {
            lower.startsWith("https://") -> "" to safe.substring(8)
            lower.startsWith("http://") -> "http://" to safe.substring(7)
            lower.startsWith("ftps://") -> "ftps://" to safe.substring(7)
            lower.startsWith("ftp://") -> "ftp://" to safe.substring(6)
            else -> return FormattedDisplayUrl("", safe, "")
        }
        val splitIdx = remainder.indexOfFirst { it == '/' || it == '?' || it == '#' }
        val rawAuthority = if (splitIdx < 0) remainder else remainder.substring(0, splitIdx)
        val cleanAuthority = rawAuthority.substringAfterLast('@')
        return if (splitIdx < 0) {
            FormattedDisplayUrl(schemePrefix, cleanAuthority, "")
        } else {
            FormattedDisplayUrl(
                schemePrefix = schemePrefix,
                hostPart = cleanAuthority,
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
