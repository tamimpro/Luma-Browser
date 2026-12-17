package com.example.core

import java.net.URI
import java.net.URLDecoder
import java.util.Locale

/**
 * Unwraps known redirect wrapper URLs (such as google.com/url, l.facebook.com/l.php,
 * duckduckgo.com/l/, youtube.com/redirect, out.reddit.com) so navigation lands straight
 * on the intended destination without stranding on dead 302 Moved pages or polluting history.
 */
object RedirectResolver {

    private val googleUrlPathRegex = Regex("""^/url/?$""", RegexOption.IGNORE_CASE)

    /**
     * Returns true when [url] is a known redirector wrapper that should not be persisted
     * as a standalone history destination.
     */
    fun isKnownRedirectWrapperUrl(url: String): Boolean {
        if (!UrlUtils.isHttpOrHttps(url)) return false
        return try {
            val uri = URI(url.trim())
            val host = uri.host?.lowercase(Locale.US)?.removePrefix("www.")?.removePrefix("m.").orEmpty()
            val path = uri.path.orEmpty().lowercase(Locale.US)
            when {
                isGoogleDomain(host) && googleUrlPathRegex.matches(path) -> true
                (host == "l.facebook.com" || host == "lm.facebook.com" || host == "facebook.com") && path == "/l.php" -> true
                (host == "youtube.com" || host == "youtu.be") && path == "/redirect" -> true
                host == "out.reddit.com" -> true
                host == "duckduckgo.com" && (path == "/l/" || path == "/l") -> true
                host == "t.umblr.com" && path == "/redirect" -> true
                host.endsWith("safelinks.protection.outlook.com") -> true
                else -> false
            }
        } catch (_: Throwable) {
            false
        }
    }

    /**
     * Extracts the safe final http/https destination from a known redirect wrapper URL,
     * up to [maxDepth] nested wrappings. Returns null if [url] is not a supported wrapper,
     * has no valid http/https target, or the unwrapped target is a blocked ad/popunder domain.
     */
    fun unwrapKnownRedirectUrl(url: String, maxDepth: Int = 3): String? {
        var current = url.trim()
        var unwrappedAny = false
        val seen = HashSet<String>()
        for (step in 0 until maxDepth) {
            if (!seen.add(current)) break
            val next = extractSingleWrapperTarget(current) ?: break
            if (!UrlUtils.isHttpOrHttps(next)) break
            if (PopupBlockerPolicy.isBlockedAdOrPopupDomain(next)) {
                return null
            }
            current = next
            unwrappedAny = true
        }
        return if (unwrappedAny && current != url.trim()) current else null
    }

    private fun extractSingleWrapperTarget(url: String): String? {
        if (!UrlUtils.isHttpOrHttps(url)) return null
        return try {
            val uri = URI(url)
            val host = uri.host?.lowercase(Locale.US)?.removePrefix("www.")?.removePrefix("m.").orEmpty()
            val path = uri.path.orEmpty().lowercase(Locale.US)
            val params = parseQueryParams(uri.rawQuery.orEmpty())

            val candidate = when {
                isGoogleDomain(host) && googleUrlPathRegex.matches(path) -> {
                    params["url"] ?: params["q"] ?: params["u"]
                }
                (host == "l.facebook.com" || host == "lm.facebook.com" || host == "facebook.com") && path == "/l.php" -> {
                    params["u"]
                }
                (host == "youtube.com" || host == "youtu.be") && path == "/redirect" -> {
                    params["q"]
                }
                host == "out.reddit.com" -> {
                    params["url"]
                }
                host == "duckduckgo.com" && (path == "/l/" || path == "/l") -> {
                    params["uddg"]
                }
                host == "t.umblr.com" && path == "/redirect" -> {
                    params["z"]
                }
                host.endsWith("safelinks.protection.outlook.com") -> {
                    params["url"]
                }
                else -> null
            }?.trim()

            candidate?.takeIf { UrlUtils.isHttpOrHttps(it) }
        } catch (_: Throwable) {
            null
        }
    }

    private fun isGoogleDomain(host: String): Boolean {
        if (host.isBlank()) return false
        return host == "google.com" ||
            host.startsWith("google.") ||
            host.endsWith(".google.com") ||
            Regex("""^([a-z0-9-]+\.)*google\.[a-z]{2,3}(\.[a-z]{2})?$""").matches(host)
    }

    private fun parseQueryParams(rawQuery: String): Map<String, String> {
        if (rawQuery.isBlank()) return emptyMap()
        val out = LinkedHashMap<String, String>()
        rawQuery.split('&').forEach { part ->
            val eq = part.indexOf('=')
            if (eq > 0) {
                val key = decodeQueryComponent(part.substring(0, eq)).lowercase(Locale.US)
                val value = decodeQueryComponent(part.substring(eq + 1))
                if (key.isNotBlank() && value.isNotBlank() && !out.containsKey(key)) {
                    out[key] = value
                }
            }
        }
        return out
    }

    private fun decodeQueryComponent(raw: String): String {
        return try {
            URLDecoder.decode(raw, "UTF-8")
        } catch (_: Throwable) {
            raw
        }
    }

    /**
     * Validates a redirect stub fallback target extracted from a rendered 301/302/303/307/308
     * "The document has moved here" page with loop protection.
     */
    fun canFollowRedirectStubTarget(
        stubPageUrl: String,
        targetUrl: String,
        previouslyFollowedTargets: Set<String>
    ): Boolean {
        val cleanTarget = targetUrl.trim()
        if (!UrlUtils.isHttpOrHttps(cleanTarget)) return false
        if (cleanTarget.equals(stubPageUrl.trim(), ignoreCase = true)) return false
        if (previouslyFollowedTargets.size >= 3) return false
        if (cleanTarget in previouslyFollowedTargets) return false
        if (PopupBlockerPolicy.isBlockedAdOrPopupDomain(cleanTarget)) return false
        return true
    }
}
