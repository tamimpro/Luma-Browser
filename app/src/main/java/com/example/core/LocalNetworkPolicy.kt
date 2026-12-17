package com.example.core

import java.net.URI
import java.net.URLDecoder
import java.util.Locale

data class ParsedFtpUrl(
    val scheme: String, // "ftp" or "ftps"
    val host: String,
    val port: Int,
    val path: String, // always starts with "/"
    val username: String? = null,
    val password: String? = null
) {
    val isFtps: Boolean get() = scheme.equals("ftps", ignoreCase = true)
    val defaultPort: Int get() = if (isFtps) 990 else 21

    /**
     * Credential-free URL safe for address bar, tab title, history, and logs.
     */
    fun toRedactedUrl(): String {
        val hostFormatted = if (':' in host && !host.startsWith("[")) "[$host]" else host
        val portSuffix = if (port != 21 && !(isFtps && port == 990)) ":$port" else ""
        val cleanPath = if (path.startsWith("/")) path else "/$path"
        return "${scheme.lowercase(Locale.US)}://$hostFormatted$portSuffix$cleanPath"
    }

    fun withPath(nextPath: String): ParsedFtpUrl {
        val normalized = LocalNetworkPolicy.normalizeFtpPath(nextPath)
        return copy(path = normalized)
    }
}

/**
 * Pure local-network (LAN) bypass rules and FTP/FTPS URL parsing + credential redaction.
 * Ensures local/private servers bypass DoH and HTTPS-Only upgrade on the first try,
 * and FTP credentials never leak into URLs, history, titles, or logs.
 */
object LocalNetworkPolicy {

    val defaultDohExcludedDomains: List<String> = listOf(
        "localhost",
        "local",
        "lan",
        "home.arpa",
        "127.0.0.1",
        "::1"
    )

    fun isFtpUrl(url: String): Boolean {
        val t = url.trim().lowercase(Locale.US)
        return t.startsWith("ftp://") || t.startsWith("ftps://")
    }

    fun isFtpsUrl(url: String): Boolean {
        return url.trim().lowercase(Locale.US).startsWith("ftps://")
    }

    fun extractRawHost(urlOrHost: String): String {
        val trimmed = urlOrHost.trim()
        if (trimmed.isEmpty()) return ""
        val host = if ("://" in trimmed) {
            try {
                URI(trimmed).host.orEmpty()
            } catch (_: Throwable) {
                trimmed.substringAfter("://")
                    .substringBefore('/')
                    .substringAfterLast('@')
                    .let { h ->
                        if (h.startsWith("[")) h.substringBefore(']') + "]"
                        else h.substringBefore(':')
                    }
            }
        } else {
            val cleaned = trimmed.substringBefore('/').substringBefore('?').substringAfterLast('@')
            if (cleaned.startsWith("[")) {
                cleaned.substringBefore(']') + "]"
            } else if (cleaned.count { it == ':' } > 1) {
                // Already a bare IPv6 literal (e.g. ::1, fe80::1, fd12:3456::1)
                cleaned
            } else {
                cleaned.substringBefore(':')
            }
        }
        return host.trim().trimStart('[').trimEnd(']').trimEnd('.').lowercase(Locale.US)
    }

    /**
     * Returns true for private IPv4/IPv6 ranges, loopback, link-local, localhost, and .local/.lan hostnames.
     */
    fun isPrivateOrLanHost(rawHost: String): Boolean {
        val host = extractRawHost(rawHost)
        if (host.isBlank()) return false

        if (host == "localhost" ||
            host.endsWith(".localhost") ||
            host.endsWith(".local") ||
            host.endsWith(".lan") ||
            host.endsWith(".home") ||
            host.endsWith(".home.arpa") ||
            host.endsWith(".internal")
        ) {
            return true
        }

        // IPv4 literal check
        val ipv4 = parseIpv4Octets(host)
        if (ipv4 != null) {
            val (a, b, _, _) = ipv4
            return when {
                a == 10 -> true // 10.0.0.0/8
                a == 127 -> true // 127.0.0.0/8 loopback
                a == 192 && b == 168 -> true // 192.168.0.0/16
                a == 172 && b in 16..31 -> true // 172.16.0.0/12
                a == 169 && b == 254 -> true // 169.254.0.0/16 link-local
                a == 100 && b in 64..127 -> true // 100.64.0.0/10 shared/CGNAT LAN
                a == 0 -> true
                else -> false
            }
        }

        // IPv6 literal check
        if (':' in host) {
            val cleanV6 = host.substringBefore('%').lowercase(Locale.US)
            if (cleanV6 == "::1" || cleanV6 == "0:0:0:0:0:0:0:1") return true
            val firstGroup = cleanV6.substringBefore(':').padStart(4, '0')
            val firstByte = firstGroup.take(2).toIntOrNull(16) ?: return false
            // fc00::/7 (Unique Local Address: fc00..fdff)
            if (firstByte == 0xFC || firstByte == 0xFD) return true
            // fe80::/10 (Link-local: fe80..febf)
            val first10 = firstGroup.take(3).toIntOrNull(16) ?: return false
            if (first10 in 0xFE8..0xFEB) return true
        }

        return false
    }

    fun isLocalOrLanUrl(url: String): Boolean {
        if (url.isBlank()) return false
        return isPrivateOrLanHost(url)
    }

    fun shouldBypassHttpsOnly(url: String): Boolean {
        if (isFtpUrl(url)) return true
        return isLocalOrLanUrl(url)
    }

    fun shouldBypassDoh(urlOrHost: String): Boolean {
        return isPrivateOrLanHost(urlOrHost)
    }

    fun parseFtpUrl(rawUrl: String): ParsedFtpUrl? {
        val trimmed = rawUrl.trim()
        if (!isFtpUrl(trimmed)) return null
        val scheme = if (trimmed.lowercase(Locale.US).startsWith("ftps://")) "ftps" else "ftp"
        return try {
            val uri = URI(trimmed)
            val rawHost = uri.host?.trimStart('[')?.trimEnd(']')?.takeIf { it.isNotBlank() }
                ?: extractRawHost(trimmed)
            if (rawHost.isBlank()) return null
            val defaultPort = if (scheme == "ftps") 990 else 21
            val port = if (uri.port in 1..65535) uri.port else defaultPort
            val rawPath = uri.rawPath?.takeIf { it.isNotBlank() } ?: "/"
            val decodedPath = runCatching { URLDecoder.decode(rawPath, "UTF-8") }.getOrDefault(rawPath)
            val userInfo = uri.rawUserInfo
            var user: String? = null
            var pass: String? = null
            if (!userInfo.isNullOrBlank()) {
                val colonIdx = userInfo.indexOf(':')
                if (colonIdx >= 0) {
                    user = runCatching { URLDecoder.decode(userInfo.substring(0, colonIdx), "UTF-8") }
                        .getOrDefault(userInfo.substring(0, colonIdx))
                    pass = runCatching { URLDecoder.decode(userInfo.substring(colonIdx + 1), "UTF-8") }
                        .getOrDefault(userInfo.substring(colonIdx + 1))
                } else {
                    user = runCatching { URLDecoder.decode(userInfo, "UTF-8") }.getOrDefault(userInfo)
                }
            }
            ParsedFtpUrl(
                scheme = scheme,
                host = rawHost,
                port = port,
                path = normalizeFtpPath(decodedPath),
                username = user,
                password = pass
            )
        } catch (_: Throwable) {
            // Fallback manual parser for unencoded spaces in paths
            val withoutScheme = trimmed.substringAfter("://")
            val authority = withoutScheme.substringBefore('/')
            val pathPart = if ('/' in withoutScheme) "/" + withoutScheme.substringAfter('/') else "/"
            val hostPort = authority.substringAfterLast('@')
            val (host, port) = if (hostPort.startsWith("[")) {
                val h = hostPort.substringAfter('[').substringBefore(']')
                val p = hostPort.substringAfter("]:", "").toIntOrNull()?.takeIf { it in 1..65535 }
                    ?: if (scheme == "ftps") 990 else 21
                h to p
            } else {
                val h = hostPort.substringBefore(':')
                val p = hostPort.substringAfter(':', "").toIntOrNull()?.takeIf { it in 1..65535 }
                    ?: if (scheme == "ftps") 990 else 21
                h to p
            }
            if (host.isBlank()) return null
            ParsedFtpUrl(
                scheme = scheme,
                host = host,
                port = port,
                path = normalizeFtpPath(pathPart)
            )
        }
    }

    /**
     * Always strips any embedded username/password from FTP/FTPS URLs before storing or displaying.
     */
    fun redactFtpUrl(rawUrl: String): String {
        val parsed = parseFtpUrl(rawUrl) ?: return rawUrl.trim()
        return parsed.toRedactedUrl()
    }

    fun normalizeFtpPath(rawPath: String): String {
        val clean = rawPath.trim().replace('\\', '/')
        if (clean.isBlank() || clean == "/") return "/"
        val parts = mutableListOf<String>()
        for (segment in clean.split('/')) {
            when (segment) {
                "", "." -> Unit
                ".." -> if (parts.isNotEmpty()) parts.removeAt(parts.lastIndex)
                else -> parts.add(segment)
            }
        }
        return if (parts.isEmpty()) "/" else "/" + parts.joinToString("/")
    }

    fun resolveChildPath(currentDir: String, childName: String): String {
        val base = normalizeFtpPath(currentDir).trimEnd('/')
        val cleanChild = childName.trim().trimStart('/')
        return normalizeFtpPath("$base/$cleanChild")
    }

    fun parentPath(currentDir: String): String? {
        val norm = normalizeFtpPath(currentDir)
        if (norm == "/") return null
        val idx = norm.lastIndexOf('/')
        return if (idx <= 0) "/" else norm.substring(0, idx)
    }

    private fun parseIpv4Octets(host: String): List<Int>? {
        val parts = host.split('.')
        if (parts.size != 4) return null
        val octets = ArrayList<Int>(4)
        for (p in parts) {
            if (p.isEmpty() || p.length > 3 || !p.all { it.isDigit() }) return null
            val v = p.toIntOrNull() ?: return null
            if (v !in 0..255) return null
            octets.add(v)
        }
        return octets
    }
}
