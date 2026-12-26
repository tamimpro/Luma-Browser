package com.example.darkweb

import java.util.UUID

/**
 * Third tab type beside Normal and Private tabs across tab creation and tab switcher UI.
 */
enum class TabType(val id: String, val label: String) {
    NORMAL("normal", "Normal"),
    PRIVATE("private", "Private"),
    DARK_WEB("dark_web", "DarkWeb");

    companion object {
        fun fromId(id: String?): TabType = entries.firstOrNull { it.id == id } ?: NORMAL
    }
}

enum class TorPhase(val label: String) {
    DISCONNECTED("Disconnected"),
    STARTING("Starting Tor"),
    BOOTSTRAPPING("Bootstrapping"),
    VERIFYING_CIRCUIT("Verifying Circuit"),
    CONNECTED("Connected"),
    RECONNECTING("Reconnecting"),
    ERROR("Connection Error")
}

/**
 * Live state reported exclusively from the embedded Tor daemon and control port.
 * Bootstrap percentage is never simulated; it reflects real STATUS_CLIENT BOOTSTRAP events.
 */
data class TorConnectionState(
    val phase: TorPhase = TorPhase.DISCONNECTED,
    val bootstrapPercent: Int = 0,
    val bootstrapSummary: String = "Tor is stopped",
    val bootstrapTag: String = "",
    val socksPort: Int = 0,
    val circuitReady: Boolean = false,
    val activeCircuitId: String? = null,
    val errorMessage: String? = null,
    val consecutiveFailures: Int = 0,
    val usingBridges: Boolean = false,
    val bridgeNotice: String? = null,
    val newNymCooldownUntilMs: Long = 0L,
    val lastUpdatedMs: Long = 0L
) {
    val isReadyForTraffic: Boolean
        get() = phase == TorPhase.CONNECTED && circuitReady && socksPort in 1..65535

    val isConnecting: Boolean
        get() = phase == TorPhase.STARTING ||
            phase == TorPhase.BOOTSTRAPPING ||
            phase == TorPhase.VERIFYING_CIRCUIT ||
            phase == TorPhase.RECONNECTING
}

/**
 * Real GeckoView security levels applied strictly inside the isolated :darkweb process.
 */
enum class TorSecurityLevel(
    val id: String,
    val title: String,
    val shortLabel: String,
    val summary: String,
    val javaScriptEnabled: Boolean,
    val jitEnabled: Boolean,
    val webAssemblyEnabled: Boolean,
    val webGlEnabled: Boolean,
    val svgOpenTypeFontsEnabled: Boolean,
    val autoPlayMediaBlocked: Boolean,
    val mediaClickToPlay: Boolean
) {
    STANDARD(
        id = "standard",
        title = "Standard",
        shortLabel = "Standard",
        summary = "Full website features over Tor. WebRTC, DoH, HTTP/3, service workers, and telemetry remain disabled.",
        javaScriptEnabled = true,
        jitEnabled = true,
        webAssemblyEnabled = true,
        webGlEnabled = true,
        svgOpenTypeFontsEnabled = true,
        autoPlayMediaBlocked = true,
        mediaClickToPlay = false
    ),
    SAFER(
        id = "safer",
        title = "Safer",
        shortLabel = "Safer",
        summary = "Disables JavaScript JIT, WebAssembly, WebGL, and SVG fonts; audio and video require tap to play.",
        javaScriptEnabled = true,
        jitEnabled = false,
        webAssemblyEnabled = false,
        webGlEnabled = false,
        svgOpenTypeFontsEnabled = false,
        autoPlayMediaBlocked = true,
        mediaClickToPlay = true
    ),
    SAFEST(
        id = "safest",
        title = "Safest",
        shortLabel = "Safest",
        summary = "Disables JavaScript, JIT, WebAssembly, WebGL, SVG fonts, and auto-loaded media for maximum hardening.",
        javaScriptEnabled = false,
        jitEnabled = false,
        webAssemblyEnabled = false,
        webGlEnabled = false,
        svgOpenTypeFontsEnabled = false,
        autoPlayMediaBlocked = true,
        mediaClickToPlay = true
    );

    companion object {
        fun fromId(id: String?): TorSecurityLevel =
            entries.firstOrNull { it.id == id } ?: STANDARD
    }
}

enum class DarkWebFlowStage {
    ENTRANCE,
    HIDING_YOU,
    CONFIRM_ENTER,
    HOME,
    BROWSING,
    HELP
}

/**
 * Only independently verified official .onion search engines are included.
 * Unverified or offline-prone directories (Deepr, OnionFind, Haystak, Torch) are intentionally omitted.
 */
enum class DarkWebSearchEngine(
    val id: String,
    val displayName: String,
    val onionHost: String,
    val onionSearchTemplate: String,
    val onionHtmlSearchTemplate: String?,
    val clearnetFallbackHost: String,
    val clearnetSearchTemplate: String,
    val sourceVerificationNote: String,
    val isOnionPrimary: Boolean = true
) {
    DUCKDUCKGO_ONION(
        id = "duckduckgo_onion",
        displayName = "DuckDuckGo Onion",
        onionHost = "duckduckgogg42xjoc72x3sjasowoarfbgcmvfimaftt6twagswzczad.onion",
        onionSearchTemplate = "https://duckduckgogg42xjoc72x3sjasowoarfbgcmvfimaftt6twagswzczad.onion/?q=%s",
        onionHtmlSearchTemplate = "https://duckduckgogg42xjoc72x3sjasowoarfbgcmvfimaftt6twagswzczad.onion/html/?q=%s",
        clearnetFallbackHost = "duckduckgo.com",
        clearnetSearchTemplate = "https://duckduckgo.com/html/?q=%s",
        sourceVerificationNote = "Official DuckDuckGo v3 onion service (Tor Project & DuckDuckGo docs)",
        isOnionPrimary = true
    ),
    AHMIA(
        id = "ahmia",
        displayName = "Ahmia",
        onionHost = "juhanurmihxlp77nkq76byazcldy2hlmovfu2epvl5ankdibsot4csyd.onion",
        onionSearchTemplate = "http://juhanurmihxlp77nkq76byazcldy2hlmovfu2epvl5ankdibsot4csyd.onion/search/?q=%s",
        onionHtmlSearchTemplate = "http://juhanurmihxlp77nkq76byazcldy2hlmovfu2epvl5ankdibsot4csyd.onion/search/?q=%s",
        clearnetFallbackHost = "ahmia.fi",
        clearnetSearchTemplate = "https://ahmia.fi/search/?q=%s",
        sourceVerificationNote = "Official Ahmia v3 onion service (ahmia.fi)",
        isOnionPrimary = true
    );

    val statusLabel: String
        get() = if (isOnionPrimary) "Onion service via Tor" else "Clearnet through Tor"

    companion object {
        fun fromId(id: String?): DarkWebSearchEngine? =
            entries.firstOrNull { it.id == id }

        val VERIFIED_ONION_HOSTS: Set<String> = entries.map { it.onionHost }.toSet()
    }
}

data class TorBridgeConfig(
    val enabled: Boolean = false,
    val customLines: String = ""
)

data class BridgeValidationResult(
    val isValid: Boolean,
    val vanillaLines: List<String>,
    val pluggableTransportLines: List<String>,
    val unsupportedTransports: Set<String>,
    val invalidLines: List<String>,
    val summaryMessage: String
)

data class DarkWebTabRecord(
    val id: String = UUID.randomUUID().toString(),
    val title: String = "DarkWeb Tab",
    val displayHost: String = "",
    val isOnion: Boolean = false,
    val createdAtMs: Long = System.currentTimeMillis(),
    val lastActiveAtMs: Long = createdAtMs
)

enum class DarkWebNoticeSeverity(val label: String) {
    TIP("TIP"),
    WARNING("WARNING"),
    CRITICAL("CRITICAL")
}

enum class DarkWebIssueKind {
    TOR_DISCONNECTED,
    CIRCUIT_FAILURE,
    PHISHING_LOOKALIKE_ONION,
    CERTIFICATE_ERROR,
    UNSAFE_DOWNLOAD,
    EXTERNAL_APP_REQUEST,
    PERMISSION_REQUEST,
    WEBRTC_OR_LOCAL_NETWORK,
    JAVASCRIPT_SECURITY_RISK,
    SUSPICIOUS_REDIRECT,
    MIXED_CONTENT,
    SEARCH_ENGINE_MISMATCH,
    REPEATED_CONNECTION_FAILURE
}

enum class DarkWebNoticeAction(val label: String) {
    CONTINUE("Continue"),
    GO_BACK("Go Back"),
    RECONNECT("Reconnect"),
    NEW_CIRCUIT("New Circuit"),
    CHANGE_SECURITY_LEVEL("Security Level"),
    ASK_LUMA_DW_HELP("Ask Luma DW Help"),
    DISMISS("Got It")
}

data class DarkWebNotice(
    val id: String = UUID.randomUUID().toString(),
    val issueKind: DarkWebIssueKind,
    val severity: DarkWebNoticeSeverity,
    val title: String,
    val message: String,
    val issueKey: String,
    val detail: String = "",
    val actions: List<DarkWebNoticeAction> = listOf(DarkWebNoticeAction.DISMISS),
    val pendingTargetUrl: String? = null
)

data class DarkWebBrowserState(
    val flowStage: DarkWebFlowStage = DarkWebFlowStage.ENTRANCE,
    val acceptedWarning: Boolean = false,
    val selectedEngine: DarkWebSearchEngine? = null,
    val securityLevel: TorSecurityLevel = TorSecurityLevel.STANDARD,
    val activeTabId: String = "",
    val currentUrl: String = "",
    val pendingUrl: String? = null,
    val pageTitle: String = "DarkWeb Home",
    val isLoading: Boolean = false,
    val loadProgress: Int = 0,
    val canGoBack: Boolean = false,
    val canGoForward: Boolean = false,
    val isSecureHttps: Boolean = false,
    val hasMixedContent: Boolean = false,
    val onionLocationUpgradeUrl: String? = null,
    val helpErrorMessage: String? = null,
    val helpLoading: Boolean = false,
    val activeNotice: DarkWebNotice? = null,
    val dismissedIssueKeys: Set<String> = emptySet(),
    val errorPageMessage: String? = null,
    val lastAttemptedUrl: String? = null
) {
    val isCurrentOnion: Boolean
        get() = DarkWebPolicy.isOnionHost(currentUrl)
}

data class DarkWebFlowResult(
    val stage: DarkWebFlowStage,
    val acceptedWarning: Boolean,
    val shouldStartTor: Boolean = false,
    val shouldVerifyCircuit: Boolean = false,
    val shouldCloseActivity: Boolean = false
)
