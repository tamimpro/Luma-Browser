package com.example.darkweb

import java.net.URI
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.Locale

/**
 * Pure, unit-testable security, routing-isolation, validation, and flow policies
 * for LumaBrowser DarkWeb Mode.
 */
object DarkWebPolicy {

    const val CONFIRM_ENTRY_QUESTION =
        "Are you sure you have advanced knowledge to dive into the Dark Web?"

    const val LUMA_DW_HELP_URL = "https://duck.ai"
    const val LUMA_DW_HELP_TITLE = "Luma DW Help"
    const val LUMA_DW_HELP_PROVIDER_LABEL = "Powered by DuckDuckGo AI"

    const val TOR_NEWNYM_COOLDOWN_MS = 10_000L
    const val REPEATED_FAILURE_THRESHOLD = 3

    private val v3OnionHostRegex = Regex("""^[a-z2-7]{56}\.onion$""", RegexOption.IGNORE_CASE)
    private val anyOnionHostRegex = Regex("""(?:^|\.)([a-z2-7]{16,56})\.onion$""", RegexOption.IGNORE_CASE)
    private val clearnetOnionProxySuffixes = listOf(
        ".onion.to", ".onion.ly", ".onion.ws", ".onion.pet", ".onion.sh",
        ".onion.link", ".onion.cab", ".onion.nu", ".onion.city", ".onion.direct",
        ".onion.dog", ".tor2web.org", ".tor2web.io", ".onion.moe"
    )
    private val ipv4Regex = Regex("""^(\d{1,3})\.(\d{1,3})\.(\d{1,3})\.(\d{1,3})$""")
    private val domainLikeRegex = Regex("""^([a-zA-Z0-9-]+\.)+([a-zA-Z]{2,}|onion)(:\d+)?([/?#].*)?$""", RegexOption.IGNORE_CASE)
    private val bootstrapProgressRegex = Regex("""PROGRESS=(\d{1,3})""")
    private val bootstrapTagRegex = Regex("""TAG=([A-Za-z0-9_]+)""")
    private val bootstrapSummaryRegex = Regex("""SUMMARY="([^"]*)"""")

    private val blockedDirectSchemes = setOf(
        "javascript", "file", "content", "intent", "market", "tel", "sms", "mailto", "geo", "android-app"
    )
    private val externalAppSchemes = setOf("intent", "market", "tel", "sms", "mailto", "geo", "android-app")

    private val dangerousDownloadExtensions = setOf(
        "apk", "apks", "xapk", "exe", "msi", "bat", "cmd", "sh", "elf",
        "dex", "jar", "so", "dll", "scr", "vbs", "ps1", "dmg", "pkg",
        "deb", "rpm", "docm", "xlsm", "pptm", "hta", "iso", "img"
    )

    private val bundledPluggableTransports = emptySet<String>()
    private val knownPluggableTransports = setOf("obfs4", "obfs3", "snowflake", "meek_lite", "webtunnel", "conjure", "scramblesuit")

    data class ParsedBootstrap(
        val percent: Int,
        val tag: String,
        val summary: String
    )

    /**
     * Parses a real Tor control-port STATUS_CLIENT BOOTSTRAP line.
     * Example: "NOTICE BOOTSTRAP PROGRESS=45 TAG=requesting_descriptors SUMMARY=\"Asking for relay descriptors\""
     * Returns null when the line is not a real bootstrap event.
     */
    fun parseBootstrapEvent(rawMessage: String?): ParsedBootstrap? {
        if (rawMessage.isNullOrBlank()) return null
        if (!rawMessage.contains("BOOTSTRAP", ignoreCase = true)) return null
        val progressMatch = bootstrapProgressRegex.find(rawMessage) ?: return null
        val percent = progressMatch.groupValues[1].toIntOrNull()?.coerceIn(0, 100) ?: return null
        val tag = bootstrapTagRegex.find(rawMessage)?.groupValues?.getOrNull(1).orEmpty()
        val summary = bootstrapSummaryRegex.find(rawMessage)?.groupValues?.getOrNull(1)
            ?.takeIf { it.isNotBlank() }
            ?: defaultSummaryForTag(tag, percent)
        return ParsedBootstrap(percent = percent, tag = tag, summary = summary)
    }

    private fun defaultSummaryForTag(tag: String, percent: Int): String = when (tag.lowercase(Locale.US)) {
        "starting" -> "Starting embedded Tor engine"
        "conn" -> "Connecting to a Tor relay"
        "conn_pt" -> "Connecting to pluggable transport"
        "conn_done" -> "Connected to Tor relay"
        "handshake" -> "Handshaking with a Tor relay"
        "handshake_done" -> "Relay handshake finished"
        "onehop_create" -> "Establishing encrypted directory connection"
        "requesting_status" -> "Requesting network status"
        "loading_status" -> "Loading network status"
        "loading_keys" -> "Loading authority certificates"
        "requesting_descriptors" -> "Fetching relay descriptors"
        "loading_descriptors" -> "Loading relay descriptors"
        "enough_dirinfo" -> "Loading relay info complete"
        "ap_conn" -> "Connecting to relays to build circuits"
        "ap_conn_done" -> "Connected to circuit entry relay"
        "ap_handshake" -> "Handshaking with entry relay"
        "ap_handshake_done" -> "Entry relay handshake complete"
        "circuit_create" -> "Establishing a Tor circuit"
        "done" -> "Connected to the Tor network"
        else -> if (percent >= 100) "Connected to the Tor network" else "Connecting to Tor ($percent%)"
    }

    fun applyBootstrapEvent(
        current: TorConnectionState,
        rawMessage: String,
        nowMs: Long = System.currentTimeMillis()
    ): TorConnectionState {
        val parsed = parseBootstrapEvent(rawMessage) ?: return current
        val nextPhase = when {
            parsed.percent >= 100 && current.circuitReady && current.socksPort in 1..65535 -> TorPhase.CONNECTED
            parsed.percent >= 100 -> TorPhase.VERIFYING_CIRCUIT
            else -> TorPhase.BOOTSTRAPPING
        }
        return current.copy(
            phase = nextPhase,
            bootstrapPercent = parsed.percent,
            bootstrapTag = parsed.tag,
            bootstrapSummary = parsed.summary,
            errorMessage = if (nextPhase == TorPhase.CONNECTED) null else current.errorMessage,
            lastUpdatedMs = nowMs
        )
    }

    fun onCircuitBuilt(
        current: TorConnectionState,
        circuitId: String,
        socksPort: Int,
        nowMs: Long = System.currentTimeMillis()
    ): TorConnectionState {
        val validPort = socksPort in 1..65535
        val readyNow = current.bootstrapPercent >= 100 && validPort
        return current.copy(
            phase = if (readyNow) TorPhase.CONNECTED else current.phase,
            socksPort = if (validPort) socksPort else current.socksPort,
            circuitReady = true,
            activeCircuitId = circuitId.ifBlank { current.activeCircuitId },
            errorMessage = if (readyNow) null else current.errorMessage,
            consecutiveFailures = if (readyNow) 0 else current.consecutiveFailures,
            lastUpdatedMs = nowMs
        )
    }

    fun onTorFailure(
        current: TorConnectionState,
        reason: String,
        nowMs: Long = System.currentTimeMillis()
    ): TorConnectionState {
        return current.copy(
            phase = TorPhase.ERROR,
            circuitReady = false,
            socksPort = 0,
            errorMessage = reason.ifBlank { "Tor connection failed." },
            consecutiveFailures = current.consecutiveFailures + 1,
            lastUpdatedMs = nowMs
        )
    }

    fun onTorDisconnected(nowMs: Long = System.currentTimeMillis()): TorConnectionState {
        return TorConnectionState(
            phase = TorPhase.DISCONNECTED,
            bootstrapPercent = 0,
            bootstrapSummary = "Tor is stopped",
            socksPort = 0,
            circuitReady = false,
            activeCircuitId = null,
            errorMessage = null,
            lastUpdatedMs = nowMs
        )
    }

    fun extractHost(urlOrHost: String): String {
        val trimmed = urlOrHost.trim()
        if (trimmed.isEmpty()) return ""
        val withScheme = if ("://" in trimmed) trimmed else "http://$trimmed"
        return try {
            val host = URI(withScheme).host?.trimStart('[')?.trimEnd(']')?.lowercase(Locale.US).orEmpty()
            if (host.isNotBlank()) host.trimEnd('.') else fallbackHost(trimmed)
        } catch (_: Throwable) {
            fallbackHost(trimmed)
        }
    }

    private fun fallbackHost(raw: String): String {
        return raw.substringAfter("://", raw)
            .substringBefore('/')
            .substringBefore('?')
            .substringBefore('#')
            .substringAfterLast('@')
            .substringBefore(':')
            .lowercase(Locale.US)
            .trimEnd('.')
    }

    fun isOnionHost(urlOrHost: String): Boolean {
        val host = extractHost(urlOrHost)
        return host.endsWith(".onion")
    }

    fun isValidV3OnionHost(urlOrHost: String): Boolean {
        val host = extractHost(urlOrHost).removePrefix("www.")
        return v3OnionHostRegex.matches(host)
    }

    fun isClearnetOnionProxy(urlOrHost: String): Boolean {
        val host = extractHost(urlOrHost)
        return clearnetOnionProxySuffixes.any { host.endsWith(it) }
    }

    fun isLocalOrPrivateHost(urlOrHost: String): Boolean {
        val host = extractHost(urlOrHost)
        if (host.isBlank()) return false
        if (host == "localhost" || host == "::1" || host.endsWith(".local")) return true
        val m = ipv4Regex.matchEntire(host) ?: return false
        val a = m.groupValues[1].toIntOrNull() ?: return false
        val b = m.groupValues[2].toIntOrNull() ?: return false
        return a == 127 || a == 10 || a == 0 ||
            (a == 192 && b == 168) ||
            (a == 172 && b in 16..31) ||
            (a == 169 && b == 254)
    }

    fun isExternalAppUri(url: String): Boolean {
        val lower = url.trim().lowercase(Locale.US)
        val colon = lower.indexOf(':')
        if (colon <= 0) return false
        return lower.substring(0, colon) in externalAppSchemes
    }

    /**
     * Detects suspicious lookalike .onion domains or clearnet onion-proxy gateways
     * mimicking verified search engines or official services.
     */
    fun detectLookalikeOnion(urlOrHost: String): String? {
        val host = extractHost(urlOrHost).removePrefix("www.")
        if (host.isBlank()) return null

        if (isClearnetOnionProxy(host)) {
            return "This address uses a clearnet onion-proxy gateway ($host) instead of Tor directly. A third-party gateway can read or modify your traffic."
        }

        if (!host.endsWith(".onion")) return null
        if (host in DarkWebSearchEngine.VERIFIED_ONION_HOSTS) return null

        // Check brand/service impersonation against verified onion addresses.
        val onionLabel = host.substringBeforeLast(".onion").substringAfterLast('.')
        if (onionLabel.length == 16 && !v3OnionHostRegex.matches(host)) {
            return "This is a legacy v2 .onion address, which is deprecated and unsafe."
        }
        for (verified in DarkWebSearchEngine.VERIFIED_ONION_HOSTS) {
            val verifiedLabel = verified.substringBeforeLast(".onion")
            val sharedPrefix = commonPrefixLength(onionLabel, verifiedLabel)
            val sharedSuffix = commonSuffixLength(onionLabel, verifiedLabel)
            if (onionLabel.length == verifiedLabel.length && sharedPrefix + sharedSuffix >= 12) {
                return "This .onion address closely resembles verified service $verified but does not match exactly."
            }
            if (sharedPrefix >= 8 || (sharedPrefix >= 6 && sharedSuffix >= 4)) {
                return "This .onion address shares unusual prefix/suffix patterns with $verified. Verify the full address before entering data."
            }
            if (hammingOrEditClose(onionLabel, verifiedLabel)) {
                return "This .onion address differs by only a few characters from verified service $verified."
            }
        }
        return null
    }

    private fun commonPrefixLength(a: String, b: String): Int {
        val n = minOf(a.length, b.length)
        var i = 0
        while (i < n && a[i] == b[i]) i++
        return i
    }

    private fun commonSuffixLength(a: String, b: String): Int {
        val n = minOf(a.length, b.length)
        var i = 0
        while (i < n && a[a.length - 1 - i] == b[b.length - 1 - i]) i++
        return i
    }

    private fun hammingOrEditClose(a: String, b: String): Boolean {
        if (a == b || kotlin.math.abs(a.length - b.length) > 3) return false
        if (a.length == b.length) {
            var diff = 0
            for (i in a.indices) {
                if (a[i] != b[i]) diff++
                if (diff > 4) return false
            }
            return diff in 1..4
        }
        return false
    }

    /**
     * Checks whether a loaded search engine URL actually matches the expected verified host.
     */
    fun isSearchEngineAddressMismatch(engine: DarkWebSearchEngine, actualUrl: String): Boolean {
        val host = extractHost(actualUrl).removePrefix("www.")
        if (host.isBlank()) return false
        val expectedOnion = engine.onionHost.lowercase(Locale.US)
        val expectedClear = engine.clearnetFallbackHost.lowercase(Locale.US)
        if (host == expectedOnion || host.endsWith(".$expectedOnion")) return false
        if (host == expectedClear || host.endsWith(".$expectedClear")) return false
        return host.contains("duckduckgo", ignoreCase = true) ||
            host.contains("ahmia", ignoreCase = true) ||
            (host.endsWith(".onion") && detectLookalikeOnion(host) != null)
    }

    /**
     * Resolves user input inside DarkWeb address bar strictly for Tor routing.
     * Supports .onion addresses (defaulting to http:// since Tor v3 onion provides E2E encryption),
     * normal domains through Tor (defaulting to https://), and search queries via the selected
     * verified DarkWeb engine.
     */
    fun resolveDarkWebInput(
        rawInput: String,
        selectedEngine: DarkWebSearchEngine?,
        securityLevel: TorSecurityLevel = TorSecurityLevel.STANDARD
    ): String {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) return ""
        val lower = trimmed.lowercase(Locale.US)

        val colonIdx = lower.indexOf(':')
        if (colonIdx > 0 && !trimmed.contains(' ')) {
            val scheme = lower.substring(0, colonIdx)
            if (scheme == "http" || scheme == "https") {
                return trimmed
            }
            if (scheme in blockedDirectSchemes) {
                return trimmed
            }
        }

        if (!trimmed.contains(' ') && domainLikeRegex.matches(trimmed)) {
            val hostOnly = extractHost(trimmed)
            val scheme = if (hostOnly.endsWith(".onion")) "http" else "https"
            return "$scheme://$trimmed"
        }

        val engine = selectedEngine ?: DarkWebSearchEngine.DUCKDUCKGO_ONION
        val encoded = try {
            URLEncoder.encode(trimmed, StandardCharsets.UTF_8.name())
        } catch (_: Throwable) {
            trimmed.replace(" ", "+")
        }
        val template = if (!securityLevel.javaScriptEnabled && !engine.onionHtmlSearchTemplate.isNullOrBlank()) {
            engine.onionHtmlSearchTemplate
        } else {
            engine.onionSearchTemplate
        }
        return template.replace("%s", encoded)
    }

    fun buildSearchUrl(
        query: String,
        engine: DarkWebSearchEngine,
        securityLevel: TorSecurityLevel,
        useClearnetFallback: Boolean = false
    ): String {
        val encoded = try {
            URLEncoder.encode(query.trim(), StandardCharsets.UTF_8.name())
        } catch (_: Throwable) {
            query.trim().replace(" ", "+")
        }
        val template = when {
            useClearnetFallback -> engine.clearnetSearchTemplate
            !securityLevel.javaScriptEnabled && !engine.onionHtmlSearchTemplate.isNullOrBlank() ->
                engine.onionHtmlSearchTemplate
            else -> engine.onionSearchTemplate
        }
        return template.replace("%s", encoded)
    }

    /**
     * Validates an Onion-Location HTTP header value before offering or following an upgrade.
     */
    fun parseOnionLocationHeader(rawHeader: String?): String? {
        val trimmed = rawHeader?.trim().orEmpty()
        if (trimmed.isEmpty()) return null
        val lower = trimmed.lowercase(Locale.US)
        if (!lower.startsWith("http://") && !lower.startsWith("https://")) return null
        val host = extractHost(trimmed)
        if (!isValidV3OnionHost(host)) return null
        return trimmed
    }

    /**
     * Fail-closed gate: returns true ONLY when Tor is connected, has a verified built circuit,
     * exposes a valid loopback SOCKS5 port, and the target URL is a safe web protocol.
     * NEVER allows direct internet fallback.
     */
    fun isSafeToLoadOverTor(torState: TorConnectionState, url: String): Boolean {
        if (!torState.isReadyForTraffic) return false
        val trimmed = url.trim().lowercase(Locale.US)
        if (trimmed.isEmpty()) return false
        val isWeb = trimmed.startsWith("http://") || trimmed.startsWith("https://")
        if (!isWeb) return false
        if (isLocalOrPrivateHost(trimmed)) return false
        return true
    }

    fun isUnsafeOrExecutableDownload(
        fileName: String?,
        mimeType: String?,
        url: String?
    ): Boolean {
        val candidate = (fileName ?: "").ifBlank {
            url.orEmpty().substringBefore('?').substringBefore('#').substringAfterLast('/')
        }.lowercase(Locale.US)
        val ext = candidate.substringAfterLast('.', "")
        if (ext in dangerousDownloadExtensions) return true
        val mime = mimeType.orEmpty().lowercase(Locale.US)
        return mime.contains("vnd.android.package-archive") ||
            mime.contains("x-msdownload") ||
            mime.contains("x-executable") ||
            mime.contains("x-sh") ||
            mime.contains("java-archive") ||
            mime.contains("octet-stream")
    }

    fun isSuspiciousRedirect(fromUrl: String, toUrl: String): Boolean {
        if (fromUrl.isBlank() || toUrl.isBlank()) return false
        if (isExternalAppUri(toUrl)) return true
        val fromHost = extractHost(fromUrl)
        val toHost = extractHost(toUrl)
        if (fromHost.isBlank() || toHost.isBlank() || fromHost == toHost) return false
        // Downgrade from HTTPS to plain HTTP clearnet or from .onion to clearnet is suspicious.
        val fromOnion = fromHost.endsWith(".onion")
        val toOnion = toHost.endsWith(".onion")
        if (fromOnion && !toOnion) return true
        if (fromUrl.startsWith("https://", ignoreCase = true) &&
            toUrl.startsWith("http://", ignoreCase = true) &&
            !toOnion
        ) {
            return true
        }
        if (isClearnetOnionProxy(toHost)) return true
        return false
    }

    /**
     * Generates the isolated GeckoView runtime YAML config for the :darkweb OS process.
     * Guarantees SOCKS5 proxy on 127.0.0.1 with remote DNS, zero direct failover, DoH off,
     * HTTP/3 off (prevents UDP bypass), WebRTC disabled, service workers disabled, and
     * real security-level hardening flags.
     */
    fun buildDarkWebGeckoConfigYaml(
        socksPort: Int,
        securityLevel: TorSecurityLevel
    ): String {
        // When Tor is not yet ready, route to closed loopback port 9 so nothing can leak directly.
        val safePort = if (socksPort in 1..65535) socksPort else 9
        return buildString {
            appendLine("prefs:")
            appendLine("  network.proxy.type: 1")
            appendLine("  network.proxy.socks: \"127.0.0.1\"")
            appendLine("  network.proxy.socks_port: $safePort")
            appendLine("  network.proxy.socks_version: 5")
            appendLine("  network.proxy.socks_remote_dns: true")
            appendLine("  network.proxy.no_proxies_on: \"\"")
            appendLine("  network.proxy.failover_direct: false")
            appendLine("  network.proxy.allow_hijacking_localhost: true")
            appendLine("  network.trr.mode: 5")
            appendLine("  network.dns.echconfig.enabled: false")
            appendLine("  network.dns.http3_echconfig.enabled: false")
            appendLine("  network.dns.disablePrefetch: true")
            appendLine("  network.dns.disablePrefetchFromHTTPS: true")
            appendLine("  network.dns.disableIPv6: true")
            appendLine("  network.prefetch-next: false")
            appendLine("  network.http.speculative-parallel-limit: 0")
            appendLine("  network.predictor.enabled: false")
            appendLine("  network.connectivity-service.enabled: false")
            appendLine("  network.captive-portal-service.enabled: false")
            appendLine("  network.http.http3.enable: false")
            appendLine("  network.http.sendRefererHeader: 2")
            appendLine("  network.http.referer.XOriginTrimmingPolicy: 2")
            appendLine("  media.peerconnection.enabled: false")
            appendLine("  media.peerconnection.ice.default_address_only: true")
            appendLine("  media.peerconnection.ice.proxy_only: true")
            appendLine("  media.peerconnection.ice.no_host: true")
            appendLine("  privacy.resistFingerprinting: true")
            appendLine("  privacy.firstparty.isolate: true")
            appendLine("  privacy.donottrackheader.enabled: true")
            appendLine("  dom.serviceWorkers.enabled: false")
            appendLine("  dom.push.enabled: false")
            appendLine("  dom.battery.enabled: false")
            appendLine("  geo.enabled: false")
            appendLine("  browser.send_pings: false")
            appendLine("  beacon.enabled: false")
            appendLine("  security.mixed_content.block_active_content: true")
            appendLine("  security.mixed_content.block_display_content: ${securityLevel != TorSecurityLevel.STANDARD}")
            appendLine("  javascript.enabled: ${securityLevel.javaScriptEnabled}")
            appendLine("  javascript.options.ion: ${securityLevel.jitEnabled}")
            appendLine("  javascript.options.baselinejit: ${securityLevel.jitEnabled}")
            appendLine("  javascript.options.wasm: ${securityLevel.webAssemblyEnabled}")
            appendLine("  webgl.disabled: ${!securityLevel.webGlEnabled}")
            appendLine("  gfx.font_rendering.opentype_svg.enabled: ${securityLevel.svgOpenTypeFontsEnabled}")
            appendLine("  media.autoplay.default: ${if (securityLevel.autoPlayMediaBlocked) 5 else 1}")
            appendLine("  media.autoplay.blocking_policy: 2")
            appendLine("  svg.disabled: ${securityLevel == TorSecurityLevel.SAFEST}")
        }
    }

    /**
     * Builds the pure Tor bridge validation report.
     * Honestly reports when pluggable transport binaries (obfs4proxy, snowflake) are NOT bundled.
     */
    fun validateBridgeLines(rawInput: String): BridgeValidationResult {
        val lines = rawInput.lines()
            .map { it.trim().removePrefix("Bridge ").removePrefix("bridge ").trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#") }

        if (lines.isEmpty()) {
            return BridgeValidationResult(
                isValid = false,
                vanillaLines = emptyList(),
                pluggableTransportLines = emptyList(),
                unsupportedTransports = emptySet(),
                invalidLines = emptyList(),
                summaryMessage = "Enter at least one Tor bridge line."
            )
        }

        val vanilla = mutableListOf<String>()
        val pt = mutableListOf<String>()
        val unsupported = linkedSetOf<String>()
        val invalid = mutableListOf<String>()

        for (line in lines) {
            val firstToken = line.substringBefore(' ').lowercase(Locale.US)
            if (firstToken in knownPluggableTransports) {
                pt.add(line)
                if (firstToken !in bundledPluggableTransports) {
                    unsupported.add(firstToken)
                }
            } else if (looksLikeVanillaBridge(line)) {
                vanilla.add(line)
            } else {
                invalid.add(line)
            }
        }

        val message = when {
            unsupported.isNotEmpty() && vanilla.isEmpty() ->
                "Pluggable transport (${unsupported.joinToString(", ")}) binary is not bundled in this build yet. Only standard (vanilla) Tor bridges can be applied directly."
            unsupported.isNotEmpty() ->
                "Saved ${vanilla.size} vanilla bridge(s). Note: ${unsupported.joinToString(", ")} transport binary is not bundled in this build."
            invalid.isNotEmpty() && vanilla.isEmpty() ->
                "No valid bridge lines found. Expected format: IP:PORT [FINGERPRINT]."
            invalid.isNotEmpty() ->
                "Accepted ${vanilla.size} vanilla bridge(s); skipped ${invalid.size} invalid line(s)."
            else ->
                "Validated ${vanilla.size} vanilla Tor bridge(s)."
        }

        return BridgeValidationResult(
            isValid = vanilla.isNotEmpty(),
            vanillaLines = vanilla,
            pluggableTransportLines = pt,
            unsupportedTransports = unsupported,
            invalidLines = invalid,
            summaryMessage = message
        )
    }

    private fun looksLikeVanillaBridge(line: String): Boolean {
        val addrPort = line.substringBefore(' ')
        val hostPart = if (addrPort.startsWith("[")) {
            addrPort.substringAfter('[').substringBefore(']')
        } else {
            addrPort.substringBeforeLast(':')
        }
        val portPart = addrPort.substringAfterLast(':').toIntOrNull() ?: return false
        if (portPart !in 1..65535) return false
        return hostPart.isNotBlank() && (ipv4Regex.matches(hostPart) || hostPart.contains(':'))
    }

    /**
     * Prevents stacking/spamming popups and remembers dismissal per exact issue key for the session.
     */
    fun shouldShowNotice(
        issueKey: String,
        dismissedIssueKeys: Set<String>,
        activeNotice: DarkWebNotice?
    ): Boolean {
        if (issueKey.isBlank()) return false
        if (issueKey in dismissedIssueKeys) return false
        if (activeNotice != null && activeNotice.issueKey == issueKey) return false
        return activeNotice == null
    }

    fun issueKeyFor(kind: DarkWebIssueKind, scope: String = ""): String {
        val normalizedScope = scope.trim().lowercase(Locale.US).take(120)
        return if (normalizedScope.isEmpty()) kind.name else "${kind.name}:$normalizedScope"
    }

    fun buildNotice(
        kind: DarkWebIssueKind,
        scope: String = "",
        detail: String = "",
        pendingTargetUrl: String? = null
    ): DarkWebNotice {
        val key = issueKeyFor(kind, scope)
        return when (kind) {
            DarkWebIssueKind.TOR_DISCONNECTED -> DarkWebNotice(
                issueKind = kind,
                severity = DarkWebNoticeSeverity.CRITICAL,
                title = "Tor Disconnected",
                message = "DarkWeb traffic is paused so nothing loads over your direct connection. Reconnect to Tor to continue.",
                issueKey = key,
                detail = detail,
                actions = listOf(DarkWebNoticeAction.RECONNECT, DarkWebNoticeAction.GO_BACK)
            )
            DarkWebIssueKind.CIRCUIT_FAILURE -> DarkWebNotice(
                issueKind = kind,
                severity = DarkWebNoticeSeverity.CRITICAL,
                title = "Tor Circuit Failed",
                message = "The encrypted circuit could not reach this site. Try a new circuit or reconnect without falling back to direct internet.",
                issueKey = key,
                detail = detail,
                actions = listOf(DarkWebNoticeAction.NEW_CIRCUIT, DarkWebNoticeAction.RECONNECT, DarkWebNoticeAction.GO_BACK)
            )
            DarkWebIssueKind.PHISHING_LOOKALIKE_ONION -> DarkWebNotice(
                issueKind = kind,
                severity = DarkWebNoticeSeverity.WARNING,
                title = "Possible Lookalike Onion",
                message = detail.ifBlank { "This .onion address looks suspicious or similar to a known service. Double-check every character." },
                issueKey = key,
                detail = scope,
                actions = listOf(DarkWebNoticeAction.GO_BACK, DarkWebNoticeAction.ASK_LUMA_DW_HELP, DarkWebNoticeAction.CONTINUE),
                pendingTargetUrl = pendingTargetUrl
            )
            DarkWebIssueKind.CERTIFICATE_ERROR -> DarkWebNotice(
                issueKind = kind,
                severity = DarkWebNoticeSeverity.WARNING,
                title = "Certificate Warning",
                message = "This site presented an invalid or untrusted TLS certificate over Tor. It may be misconfigured or intercepted at the exit node.",
                issueKey = key,
                detail = detail.ifBlank { scope },
                actions = listOf(DarkWebNoticeAction.GO_BACK, DarkWebNoticeAction.ASK_LUMA_DW_HELP, DarkWebNoticeAction.DISMISS)
            )
            DarkWebIssueKind.UNSAFE_DOWNLOAD -> DarkWebNotice(
                issueKind = kind,
                severity = DarkWebNoticeSeverity.WARNING,
                title = "Risky Download Blocked for Review",
                message = "Files downloaded from DarkWeb sites can contain malware or leak identity if opened outside Tor. Verify the file before proceeding.",
                issueKey = key,
                detail = detail.ifBlank { scope },
                actions = listOf(DarkWebNoticeAction.GO_BACK, DarkWebNoticeAction.ASK_LUMA_DW_HELP, DarkWebNoticeAction.CONTINUE),
                pendingTargetUrl = pendingTargetUrl
            )
            DarkWebIssueKind.EXTERNAL_APP_REQUEST -> DarkWebNotice(
                issueKind = kind,
                severity = DarkWebNoticeSeverity.WARNING,
                title = "External App Blocked",
                message = "This link tried to leave DarkWeb Mode and open another app. External apps bypass Tor and expose your real IP.",
                issueKey = key,
                detail = detail.ifBlank { scope },
                actions = listOf(DarkWebNoticeAction.GO_BACK, DarkWebNoticeAction.ASK_LUMA_DW_HELP)
            )
            DarkWebIssueKind.PERMISSION_REQUEST -> DarkWebNotice(
                issueKind = kind,
                severity = DarkWebNoticeSeverity.WARNING,
                title = "Permission Request Blocked",
                message = "DarkWeb sites should not access camera, microphone, location, clipboard, or notifications. Keeping permissions blocked protects anonymity.",
                issueKey = key,
                detail = detail.ifBlank { scope },
                actions = listOf(DarkWebNoticeAction.GO_BACK, DarkWebNoticeAction.DISMISS)
            )
            DarkWebIssueKind.WEBRTC_OR_LOCAL_NETWORK -> DarkWebNotice(
                issueKind = kind,
                severity = DarkWebNoticeSeverity.CRITICAL,
                title = "Local Network Attempt Blocked",
                message = "A request tried to reach a local or private network address. WebRTC and local-network probes are blocked in DarkWeb Mode.",
                issueKey = key,
                detail = detail.ifBlank { scope },
                actions = listOf(DarkWebNoticeAction.GO_BACK, DarkWebNoticeAction.DISMISS)
            )
            DarkWebIssueKind.JAVASCRIPT_SECURITY_RISK -> DarkWebNotice(
                issueKind = kind,
                severity = DarkWebNoticeSeverity.TIP,
                title = "Script Hardening Tip",
                message = "JavaScript is currently enabled in Standard mode. Switch to Safer or Safest when visiting unfamiliar .onion services.",
                issueKey = key,
                detail = detail,
                actions = listOf(DarkWebNoticeAction.CHANGE_SECURITY_LEVEL, DarkWebNoticeAction.ASK_LUMA_DW_HELP, DarkWebNoticeAction.DISMISS)
            )
            DarkWebIssueKind.SUSPICIOUS_REDIRECT -> DarkWebNotice(
                issueKind = kind,
                severity = DarkWebNoticeSeverity.WARNING,
                title = "Suspicious Redirect",
                message = detail.ifBlank { "This page redirected away from an encrypted or .onion address toward an untrusted destination." },
                issueKey = key,
                detail = scope,
                actions = listOf(DarkWebNoticeAction.GO_BACK, DarkWebNoticeAction.CONTINUE, DarkWebNoticeAction.ASK_LUMA_DW_HELP),
                pendingTargetUrl = pendingTargetUrl
            )
            DarkWebIssueKind.MIXED_CONTENT -> DarkWebNotice(
                issueKind = kind,
                severity = DarkWebNoticeSeverity.TIP,
                title = "Mixed Content Detected",
                message = "An HTTPS page attempted to load insecure HTTP resources. Active mixed content is blocked automatically.",
                issueKey = key,
                detail = detail.ifBlank { scope },
                actions = listOf(DarkWebNoticeAction.CHANGE_SECURITY_LEVEL, DarkWebNoticeAction.DISMISS)
            )
            DarkWebIssueKind.SEARCH_ENGINE_MISMATCH -> DarkWebNotice(
                issueKind = kind,
                severity = DarkWebNoticeSeverity.WARNING,
                title = "Search Address Mismatch",
                message = "The loaded host does not match the verified address for your selected DarkWeb search engine.",
                issueKey = key,
                detail = detail.ifBlank { scope },
                actions = listOf(DarkWebNoticeAction.GO_BACK, DarkWebNoticeAction.ASK_LUMA_DW_HELP, DarkWebNoticeAction.DISMISS)
            )
            DarkWebIssueKind.REPEATED_CONNECTION_FAILURE -> DarkWebNotice(
                issueKind = kind,
                severity = DarkWebNoticeSeverity.WARNING,
                title = "Repeated Tor Failures",
                message = "Tor failed multiple times on this network. Check internet access, try Reconnect, or configure a Tor bridge.",
                issueKey = key,
                detail = detail,
                actions = listOf(DarkWebNoticeAction.RECONNECT, DarkWebNoticeAction.NEW_CIRCUIT, DarkWebNoticeAction.ASK_LUMA_DW_HELP)
            )
        }
    }

    /**
     * Pure flow reducer for Entrance -> Hide Me -> Hiding You -> Decryption Confirmation -> Home.
     */
    fun onHideMeTapped(
        torState: TorConnectionState,
        acceptedWarning: Boolean
    ): DarkWebFlowResult {
        return if (torState.isReadyForTraffic) {
            DarkWebFlowResult(
                stage = if (acceptedWarning) DarkWebFlowStage.HOME else DarkWebFlowStage.CONFIRM_ENTER,
                acceptedWarning = acceptedWarning,
                shouldStartTor = false,
                shouldVerifyCircuit = true
            )
        } else {
            DarkWebFlowResult(
                stage = DarkWebFlowStage.HIDING_YOU,
                acceptedWarning = false,
                shouldStartTor = true,
                shouldVerifyCircuit = false
            )
        }
    }

    fun onTorConnected(acceptedWarning: Boolean): DarkWebFlowResult {
        return DarkWebFlowResult(
            stage = if (acceptedWarning) DarkWebFlowStage.HOME else DarkWebFlowStage.CONFIRM_ENTER,
            acceptedWarning = acceptedWarning
        )
    }

    fun onConfirmEnterAccepted(): DarkWebFlowResult {
        return DarkWebFlowResult(
            stage = DarkWebFlowStage.HOME,
            acceptedWarning = true
        )
    }

    fun onConfirmEnterGoBack(): DarkWebFlowResult {
        return DarkWebFlowResult(
            stage = DarkWebFlowStage.ENTRANCE,
            acceptedWarning = false,
            shouldCloseActivity = false
        )
    }
}
