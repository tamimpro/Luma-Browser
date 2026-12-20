package com.example.watchmovie.source

import java.net.InetAddress
import java.net.URI
import java.net.URL
import java.util.Locale

/**
 * Validates remote URLs coming from external HTML pages or user input:
 * - Restricts to HTTPS (matching android:usesCleartextTraffic="false")
 * - Blocks dangerous schemes (javascript:, data:, file:, intent:, content:)
 * - Blocks loopback, private, link-local, and metadata hosts to prevent unsafe fetches
 */
object SafeUrlValidator {

    fun isSafeHttpsUrl(rawUrl: String?): Boolean {
        val trimmed = rawUrl?.trim().orEmpty()
        if (trimmed.isBlank()) return false
        val uri = runCatching { URI(trimmed) }.getOrNull() ?: return false
        val scheme = uri.scheme?.lowercase(Locale.US) ?: return false
        if (scheme != "https") return false
        val host = uri.host?.lowercase(Locale.US)?.trim().orEmpty()
        if (host.isBlank()) return false
        if (isDisallowedHost(host)) return false
        return true
    }

    fun resolveAgainst(baseUrl: String, candidate: String?): String? {
        val raw = candidate?.trim().orEmpty()
        if (raw.isBlank() || raw.startsWith("#")) return null
        val lower = raw.lowercase(Locale.US)
        if (lower.startsWith("javascript:") ||
            lower.startsWith("data:") ||
            lower.startsWith("vbscript:") ||
            lower.startsWith("file:") ||
            lower.startsWith("content:") ||
            lower.startsWith("intent:") ||
            lower.startsWith("mailto:") ||
            lower.startsWith("tel:")
        ) {
            return null
        }
        val normalized = runCatching {
            when {
                raw.startsWith("//") -> "https:$raw"
                raw.startsWith("http://", ignoreCase = true) -> "https://" + raw.substring(7)
                raw.startsWith("https://", ignoreCase = true) -> raw
                else -> URL(URL(baseUrl), raw).toString()
            }
        }.getOrNull() ?: return null
        return normalized.takeIf { isSafeHttpsUrl(it) }
    }

    fun extractOrigin(rawUrl: String): String? {
        val uri = runCatching { URI(rawUrl.trim()) }.getOrNull() ?: return null
        val scheme = uri.scheme?.lowercase(Locale.US) ?: return null
        if (scheme != "https") return null
        val host = uri.host?.lowercase(Locale.US)?.trim().orEmpty()
        if (host.isBlank() || isDisallowedHost(host)) return null
        val portPart = if (uri.port != -1 && uri.port != 443) ":${uri.port}" else ""
        return "https://$host$portPart/"
    }

    fun extractHost(rawUrl: String): String =
        runCatching { URI(rawUrl.trim()).host?.lowercase(Locale.US).orEmpty() }.getOrDefault("")

    fun isDirectMediaUrl(rawUrl: String): Boolean {
        if (!isSafeHttpsUrl(rawUrl)) return false
        val path = runCatching { URI(rawUrl).path?.lowercase(Locale.US).orEmpty() }.getOrDefault("")
        val query = runCatching { URI(rawUrl).rawQuery?.lowercase(Locale.US).orEmpty() }.getOrDefault("")
        val mediaExts = listOf(".m3u8", ".mpd", ".mp4", ".webm", ".mkv", ".mov")
        if (mediaExts.any { path.endsWith(it) || path.contains("$it?") }) return true
        if (query.contains(".m3u8") || query.contains(".mp4") || query.contains(".mpd") || query.contains("mime=video")) return true
        return false
    }

    fun isSubtitleUrl(rawUrl: String): Boolean {
        if (!isSafeHttpsUrl(rawUrl)) return false
        val path = runCatching { URI(rawUrl).path?.lowercase(Locale.US).orEmpty() }.getOrDefault("")
        return path.endsWith(".vtt") || path.endsWith(".srt") || path.endsWith(".ass") || path.endsWith(".ttml")
    }

    /** Pure syntactic host check (safe on JVM unit tests without DNS lookups). */
    fun isDisallowedHost(host: String): Boolean {
        val clean = host.trim().lowercase(Locale.US).trim('[', ']')
        if (clean.isBlank()) return true
        if (clean == "localhost" || clean.endsWith(".localhost") || clean.endsWith(".local")) return true
        if (clean == "127.0.0.1" || clean == "::1" || clean == "0.0.0.0" || clean == "169.254.169.254") return true
        if (clean.startsWith("10.") || clean.startsWith("192.168.") || clean.startsWith("169.254.") || clean.startsWith("127.")) {
            return true
        }
        val m172 = Regex("""^172\.(\d{1,3})\.""").find(clean)
        if (m172 != null) {
            val second = m172.groupValues[1].toIntOrNull() ?: -1
            if (second in 16..31) return true
        }
        if (clean.startsWith("fe80:") || clean.startsWith("fc") || clean.startsWith("fd")) {
            return true
        }
        return false
    }

    /** Resolves DNS and verifies none of the target IP addresses are private/loopback/link-local. */
    fun resolvesToPublicAddress(host: String): Boolean {
        if (isDisallowedHost(host)) return false
        return runCatching {
            val addrs = InetAddress.getAllByName(host)
            addrs.isNotEmpty() && addrs.none { addr ->
                addr.isLoopbackAddress ||
                    addr.isSiteLocalAddress ||
                    addr.isLinkLocalAddress ||
                    addr.isAnyLocalAddress ||
                    addr.isMulticastAddress
            }
        }.getOrDefault(false)
    }

    fun decodeHtmlEntities(input: String): String {
        if (!input.contains('&')) return input
        return input
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#039;", "'")
            .replace("&#39;", "'")
            .replace("&apos;", "'")
            .replace("&nbsp;", " ")
            .replace("&#8211;", "\u2013")
            .replace("&#8212;", "\u2014")
            .replace("&#8217;", "\u2019")
            .replace("&#8220;", "\u201C")
            .replace("&#8221;", "\u201D")
            .replace(Regex("""&#(\d+);""")) { m ->
                val cp = m.groupValues[1].toIntOrNull()
                if (cp != null && cp in 32..0x10FFFF) String(Character.toChars(cp)) else m.value
            }
            .replace(Regex("""&#x([0-9a-fA-F]+);""")) { m ->
                val cp = m.groupValues[1].toIntOrNull(16)
                if (cp != null && cp in 32..0x10FFFF) String(Character.toChars(cp)) else m.value
            }
    }
}
