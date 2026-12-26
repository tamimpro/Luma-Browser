package com.example.darkweb

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.example.MainActivity
import com.example.core.SafeUtils
import com.example.darkweb.tor.LumaTorController
import com.example.darkweb.ui.DarkWebBottomToolbar
import com.example.darkweb.ui.DarkWebBridgeConfigDialog
import com.example.darkweb.ui.DarkWebConfirmEntryScreen
import com.example.darkweb.ui.DarkWebConnectingScreen
import com.example.darkweb.ui.DarkWebEntranceScreen
import com.example.darkweb.ui.DarkWebHelpFallbackView
import com.example.darkweb.ui.DarkWebHomeScreen
import com.example.darkweb.ui.DarkWebNoticeDialog
import com.example.darkweb.ui.DarkWebPalette
import com.example.darkweb.ui.DarkWebSecurityLevelDialog
import com.example.darkweb.ui.DarkWebTorControlsDialog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.mozilla.geckoview.AllowOrDeny
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoView
import org.mozilla.geckoview.WebRequestError
import org.mozilla.geckoview.WebResponse
import java.io.File
import java.util.UUID

/**
 * Isolated OS-process (:darkweb) Activity hosting LumaBrowser DarkWeb Tabs backed by embedded Tor.
 * Never writes into normal LumaDatabase (history, bookmarks, downloads, favicons, thumbnails, or
 * search suggestions). Fails closed whenever Tor is not ready for traffic.
 */
class DarkWebActivity : ComponentActivity() {

    private val _uiState = MutableStateFlow(DarkWebBrowserState())
    private val uiState = _uiState.asStateFlow()

    private val _tabs = MutableStateFlow<List<DarkWebTabRecord>>(emptyList())
    private val tabs = _tabs.asStateFlow()

    private val sessionsByTab = linkedMapOf<String, GeckoSession>()
    private val allowedOnceTargets = mutableSetOf<String>()
    private var pendingDownloadResponse: Pair<String, WebResponse>? = null

    private var lastObservedTorReady = false
    private var lastObservedFailures = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // Prevent screenshots/recents snapshots of DarkWeb content.
        SafeUtils.safeRun(TAG) {
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }

        val initialSecurity = DarkWebStore.loadSecurityLevel(this)
        val initialEngine = DarkWebStore.loadSessionEngine(this)
        val storedTabs = DarkWebStore.loadTabs(this).toMutableList()
        val storedActive = DarkWebStore.getActiveTabId(this)

        _uiState.value = _uiState.value.copy(
            securityLevel = initialSecurity,
            selectedEngine = initialEngine
        )

        if (handleActionIntent(intent, storedTabs)) {
            return
        }

        ensureActiveTab(storedTabs, storedActive, forceNew = intent?.getBooleanExtra(DarkWebStore.EXTRA_OPEN_NEW_TAB, false) == true)

        observeTorState()

        setContent {
            val browser by uiState.collectAsStateWithLifecycle()
            val torState by LumaTorController.state.collectAsStateWithLifecycle()
            val tabList by tabs.collectAsStateWithLifecycle()
            val context = LocalContext.current
            val animate = remember(context) { shouldAnimateDarkWeb(context) }

            var showControlsDialog by remember { mutableStateOf(false) }
            var showSecurityDialog by remember { mutableStateOf(false) }
            var showBridgeDialog by remember { mutableStateOf(false) }

            BackHandler {
                handleBackNavigation()
            }

            DarkWebRootContent(
                animate = animate,
                torState = torState,
                browser = browser,
                tabCount = tabList.size,
                activeSessionProvider = { getOrOpenSession(browser.activeTabId, torState) },
                onHideMe = { onHideMeTapped() },
                onRetryConnect = { LumaTorController.reconnect(this) },
                onCancelDisconnect = { onDisconnectTorAndExit() },
                onConfirmEnter = { onConfirmEnterAccepted() },
                onConfirmGoBack = { onConfirmEnterGoBack() },
                onExitToNormalBrowser = { openMainBrowser(openTabSwitcher = false) },
                onSubmitQueryOrUrl = { submitInput(it) },
                onSelectEngine = { selectSearchEngine(it) },
                onOpenTorControls = { showControlsDialog = true },
                onOpenSecurityLevel = { showSecurityDialog = true },
                onOpenBridges = { showBridgeDialog = true },
                onNewCircuit = { requestNewCircuit() },
                onOpenHelp = { openLumaDwHelp() },
                onRetryHelp = { openLumaDwHelp() },
                onOpenDdgOnionSearch = {
                    selectSearchEngine(DarkWebSearchEngine.DUCKDUCKGO_ONION)
                    val url = DarkWebPolicy.buildSearchUrl(
                        query = "",
                        engine = DarkWebSearchEngine.DUCKDUCKGO_ONION,
                        securityLevel = browser.securityLevel
                    ).removeSuffix("?q=")
                    navigateOverTor(url)
                },
                onBackHome = { goHomeInActiveTab() },
                onBack = { handleBackNavigation() },
                onOpenTabSwitcher = { openMainBrowser(openTabSwitcher = true) }
            )

            val notice = browser.activeNotice
            if (notice != null) {
                DarkWebNoticeDialog(
                    notice = notice,
                    animate = animate,
                    onAction = { action -> handleNoticeAction(notice, action, onOpenSecurity = { showSecurityDialog = true }) },
                    onDismiss = { dismissNotice(notice) }
                )
            }

            if (showSecurityDialog) {
                DarkWebSecurityLevelDialog(
                    current = browser.securityLevel,
                    onSelect = { level ->
                        applySecurityLevel(level)
                        showSecurityDialog = false
                    },
                    onDismiss = { showSecurityDialog = false }
                )
            }

            if (showBridgeDialog) {
                val existingBridges = remember(showBridgeDialog) { DarkWebStore.loadBridgeConfig(this) }
                DarkWebBridgeConfigDialog(
                    initialConfig = existingBridges,
                    onSave = { cfg ->
                        val summary = LumaTorController.applyBridgeConfigLive(this, cfg)
                        showToast(summary)
                        showBridgeDialog = false
                    },
                    onDismiss = { showBridgeDialog = false }
                )
            }

            if (showControlsDialog) {
                DarkWebTorControlsDialog(
                    torState = torState,
                    securityLevel = browser.securityLevel,
                    onReconnect = { LumaTorController.reconnect(this) },
                    onNewCircuit = { requestNewCircuit() },
                    onNewIdentity = { performNewIdentity() },
                    onOpenBridges = { showBridgeDialog = true },
                    onOpenSecurityLevel = { showSecurityDialog = true },
                    onDisconnect = { onDisconnectTorAndExit() },
                    onDismiss = { showControlsDialog = false }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val currentTabs = _tabs.value.toMutableList()
        if (handleActionIntent(intent, currentTabs)) {
            return
        }
        val forceNew = intent.getBooleanExtra(DarkWebStore.EXTRA_OPEN_NEW_TAB, false)
        val targetId = intent.getStringExtra(DarkWebStore.EXTRA_TAB_ID)
        ensureActiveTab(currentTabs, targetId ?: _uiState.value.activeTabId, forceNew = forceNew)
    }

    override fun onDestroy() {
        closeAllSessions()
        super.onDestroy()
    }

    private fun handleActionIntent(intent: Intent?, storedTabs: MutableList<DarkWebTabRecord>): Boolean {
        when (intent?.action) {
            DarkWebStore.ACTION_CLOSE_DARKWEB_TAB -> {
                val tabId = intent.getStringExtra(DarkWebStore.EXTRA_TAB_ID)
                if (!tabId.isNullOrBlank()) {
                    closeTabAndMaybeStopTor(tabId, storedTabs)
                }
                if (storedTabs.isEmpty()) {
                    finish()
                    return true
                }
                return false
            }
            DarkWebStore.ACTION_DISCONNECT_TOR -> {
                closeAllSessions()
                LumaTorController.disconnect(this)
                DarkWebStore.clearAllDarkWebSessionData(this)
                _tabs.value = emptyList()
                broadcastStateChanged()
                finish()
                return true
            }
            else -> return false
        }
    }

    private fun closeTabAndMaybeStopTor(tabId: String, list: MutableList<DarkWebTabRecord>) {
        sessionsByTab.remove(tabId)?.let { session ->
            SafeUtils.safeRun(TAG) { session.close() }
        }
        list.removeAll { it.id == tabId }
        _tabs.value = list.toList()
        if (list.isEmpty()) {
            DarkWebGeckoManager.clearAllDarkWebSiteData()
            DarkWebStore.clearAllDarkWebSessionData(this)
            LumaTorController.disconnect(this)
        } else {
            val nextActive = list.first().id
            DarkWebStore.saveTabs(this, list, nextActive)
            _uiState.value = _uiState.value.copy(
                activeTabId = nextActive,
                flowStage = if (_uiState.value.acceptedWarning) DarkWebFlowStage.HOME else DarkWebFlowStage.ENTRANCE
            )
        }
        broadcastStateChanged()
    }

    private fun ensureActiveTab(
        existing: MutableList<DarkWebTabRecord>,
        requestedId: String?,
        forceNew: Boolean
    ) {
        val tab = when {
            forceNew || existing.isEmpty() -> {
                DarkWebTabRecord(
                    id = UUID.randomUUID().toString(),
                    title = "DarkWeb Tab"
                ).also { existing.add(it) }
            }
            !requestedId.isNullOrBlank() -> {
                existing.firstOrNull { it.id == requestedId } ?: existing.first()
            }
            else -> existing.first()
        }
        _tabs.value = existing.toList()
        DarkWebStore.saveTabs(this, existing, tab.id)
        val torReady = LumaTorController.state.value.isReadyForTraffic
        val nextStage = when {
            torReady && _uiState.value.acceptedWarning -> DarkWebFlowStage.HOME
            torReady -> DarkWebFlowStage.CONFIRM_ENTER
            else -> DarkWebFlowStage.ENTRANCE
        }
        _uiState.value = _uiState.value.copy(
            activeTabId = tab.id,
            flowStage = nextStage,
            currentUrl = if (nextStage == DarkWebFlowStage.HOME) "" else _uiState.value.currentUrl
        )
        broadcastStateChanged()
    }

    private fun observeTorState() {
        lifecycleScope.launch {
            LumaTorController.state.collect { torState ->
                val wasReady = lastObservedTorReady
                val readyNow = torState.isReadyForTraffic
                lastObservedTorReady = readyNow

                if (readyNow) {
                    // Ensure runtime switches to real Tor SOCKS5 port immediately.
                    DarkWebGeckoManager.applyTorProxyAndSecurityLive(
                        context = this@DarkWebActivity,
                        socksPort = torState.socksPort,
                        securityLevel = _uiState.value.securityLevel
                    )
                    if (_uiState.value.flowStage == DarkWebFlowStage.HIDING_YOU) {
                        val res = DarkWebPolicy.onTorConnected(_uiState.value.acceptedWarning)
                        _uiState.value = _uiState.value.copy(
                            flowStage = res.stage,
                            acceptedWarning = res.acceptedWarning
                        )
                    }
                    val pending = _uiState.value.pendingUrl
                    if (!pending.isNullOrBlank() && _uiState.value.acceptedWarning) {
                        _uiState.value = _uiState.value.copy(pendingUrl = null)
                        navigateOverTor(pending)
                    }
                } else {
                    // Fail closed immediately: route to closed loopback port 9 whenever Tor is not ready.
                    DarkWebGeckoManager.applyTorProxyAndSecurityLive(
                        context = this@DarkWebActivity,
                        socksPort = 9,
                        securityLevel = _uiState.value.securityLevel
                    )
                    if (wasReady && _uiState.value.flowStage in setOf(
                            DarkWebFlowStage.HOME,
                            DarkWebFlowStage.BROWSING,
                            DarkWebFlowStage.HELP
                        )
                    ) {
                        sessionsByTab[_uiState.value.activeTabId]?.let { s ->
                            SafeUtils.safeRun(TAG) { s.stop() }
                        }
                        if (torState.phase == TorPhase.DISCONNECTED || torState.phase == TorPhase.ERROR) {
                            raiseNotice(
                                DarkWebPolicy.buildNotice(
                                    kind = DarkWebIssueKind.TOR_DISCONNECTED,
                                    scope = torState.phase.name,
                                    detail = torState.errorMessage.orEmpty()
                                )
                            )
                        }
                    }
                }

                if (torState.consecutiveFailures >= DarkWebPolicy.REPEATED_FAILURE_THRESHOLD &&
                    torState.consecutiveFailures != lastObservedFailures
                ) {
                    raiseNotice(
                        DarkWebPolicy.buildNotice(
                            kind = DarkWebIssueKind.REPEATED_CONNECTION_FAILURE,
                            scope = "count_${torState.consecutiveFailures}",
                            detail = torState.errorMessage ?: "Tor failed ${torState.consecutiveFailures} times."
                        )
                    )
                }
                lastObservedFailures = torState.consecutiveFailures
                broadcastStateChanged()
            }
        }
    }

    private fun onHideMeTapped() {
        val tor = LumaTorController.state.value
        val result = DarkWebPolicy.onHideMeTapped(tor, _uiState.value.acceptedWarning)
        _uiState.value = _uiState.value.copy(
            flowStage = result.stage,
            acceptedWarning = result.acceptedWarning
        )
        if (result.shouldStartTor || result.shouldVerifyCircuit) {
            LumaTorController.startOrEnsureConnected(this)
        }
    }

    private fun onConfirmEnterAccepted() {
        val res = DarkWebPolicy.onConfirmEnterAccepted()
        _uiState.value = _uiState.value.copy(
            flowStage = res.stage,
            acceptedWarning = res.acceptedWarning
        )
    }

    private fun onConfirmEnterGoBack() {
        val res = DarkWebPolicy.onConfirmEnterGoBack()
        _uiState.value = _uiState.value.copy(
            flowStage = res.stage,
            acceptedWarning = res.acceptedWarning
        )
    }

    private fun selectSearchEngine(engine: DarkWebSearchEngine) {
        DarkWebStore.saveSessionEngine(this, engine)
        _uiState.value = _uiState.value.copy(selectedEngine = engine)
        showToast("${engine.displayName} selected for this DarkWeb session.")
    }

    private fun submitInput(rawInput: String) {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) return
        val resolved = DarkWebPolicy.resolveDarkWebInput(
            rawInput = trimmed,
            selectedEngine = _uiState.value.selectedEngine,
            securityLevel = _uiState.value.securityLevel
        )
        if (resolved.isBlank()) return

        if (DarkWebPolicy.isExternalAppUri(resolved)) {
            raiseNotice(
                DarkWebPolicy.buildNotice(
                    kind = DarkWebIssueKind.EXTERNAL_APP_REQUEST,
                    scope = resolved.substringBefore(':'),
                    detail = resolved
                )
            )
            return
        }

        if (DarkWebPolicy.isLocalOrPrivateHost(resolved)) {
            raiseNotice(
                DarkWebPolicy.buildNotice(
                    kind = DarkWebIssueKind.WEBRTC_OR_LOCAL_NETWORK,
                    scope = DarkWebPolicy.extractHost(resolved),
                    detail = resolved
                )
            )
            return
        }

        val lookalike = DarkWebPolicy.detectLookalikeOnion(resolved)
        if (lookalike != null && resolved !in allowedOnceTargets) {
            raiseNotice(
                DarkWebPolicy.buildNotice(
                    kind = DarkWebIssueKind.PHISHING_LOOKALIKE_ONION,
                    scope = DarkWebPolicy.extractHost(resolved),
                    detail = lookalike,
                    pendingTargetUrl = resolved
                )
            )
            return
        }

        navigateOverTor(resolved)
    }

    private fun navigateOverTor(url: String, isHelpStage: Boolean = false) {
        val tor = LumaTorController.state.value
        if (!DarkWebPolicy.isSafeToLoadOverTor(tor, url)) {
            _uiState.value = _uiState.value.copy(pendingUrl = url)
            raiseNotice(
                DarkWebPolicy.buildNotice(
                    kind = DarkWebIssueKind.TOR_DISCONNECTED,
                    scope = "nav_gate",
                    detail = "Navigation paused because Tor is not ready (status: ${tor.phase.label})."
                )
            )
            return
        }

        val tabId = _uiState.value.activeTabId
        val session = getOrOpenSession(tabId, tor) ?: return
        _uiState.value = _uiState.value.copy(
            flowStage = if (isHelpStage) DarkWebFlowStage.HELP else DarkWebFlowStage.BROWSING,
            currentUrl = url,
            lastAttemptedUrl = url,
            isLoading = true,
            loadProgress = 10,
            errorPageMessage = null,
            helpErrorMessage = null,
            helpLoading = isHelpStage
        )
        SafeUtils.safeRun(TAG) {
            session.loadUri(url)
        }
        updateActiveTabRecord(url = url, title = null)

        if (!isHelpStage &&
            DarkWebPolicy.isOnionHost(url) &&
            _uiState.value.securityLevel == TorSecurityLevel.STANDARD
        ) {
            raiseNotice(
                DarkWebPolicy.buildNotice(
                    kind = DarkWebIssueKind.JAVASCRIPT_SECURITY_RISK,
                    scope = "standard_onion",
                    detail = "Current level: Standard. Switching to Safer or Safest reduces script attack surface."
                )
            )
        }
    }

    private fun openLumaDwHelp() {
        navigateOverTor(DarkWebPolicy.LUMA_DW_HELP_URL, isHelpStage = true)
    }

    private fun goHomeInActiveTab() {
        sessionsByTab[_uiState.value.activeTabId]?.let { session ->
            SafeUtils.safeRun(TAG) { session.stop() }
        }
        _uiState.value = _uiState.value.copy(
            flowStage = DarkWebFlowStage.HOME,
            currentUrl = "",
            isLoading = false,
            loadProgress = 0,
            helpErrorMessage = null,
            errorPageMessage = null
        )
        updateActiveTabRecord(url = "", title = "DarkWeb Home")
    }

    private fun applySecurityLevel(level: TorSecurityLevel) {
        DarkWebStore.saveSecurityLevel(this, level)
        _uiState.value = _uiState.value.copy(securityLevel = level)
        val tor = LumaTorController.state.value
        val port = if (tor.isReadyForTraffic) tor.socksPort else 9
        DarkWebGeckoManager.applyTorProxyAndSecurityLive(this, port, level)
        showToast("Tor security level set to ${level.title}.")
    }

    private fun requestNewCircuit() {
        LumaTorController.requestNewCircuit { _, message ->
            runOnUiThread { showToast(message) }
        }
    }

    private fun performNewIdentity() {
        closeAllSessions()
        allowedOnceTargets.clear()
        pendingDownloadResponse = null
        DarkWebGeckoManager.clearAllDarkWebSiteData {
            DarkWebStore.clearAllDarkWebSessionData(this, keepBridgeAndSecurityPrefs = true)
            val freshTab = DarkWebTabRecord(id = UUID.randomUUID().toString(), title = "DarkWeb Tab")
            _tabs.value = listOf(freshTab)
            DarkWebStore.saveTabs(this, listOf(freshTab), freshTab.id)
            _uiState.value = DarkWebBrowserState(
                flowStage = if (LumaTorController.state.value.isReadyForTraffic) {
                    DarkWebFlowStage.HOME
                } else {
                    DarkWebFlowStage.ENTRANCE
                },
                acceptedWarning = LumaTorController.state.value.isReadyForTraffic,
                securityLevel = DarkWebStore.loadSecurityLevel(this),
                activeTabId = freshTab.id
            )
            LumaTorController.requestNewCircuit()
            broadcastStateChanged()
            runOnUiThread { showToast("New identity ready. DarkWeb data cleared.") }
        }
    }

    private fun onDisconnectTorAndExit() {
        closeAllSessions()
        DarkWebGeckoManager.clearAllDarkWebSiteData()
        LumaTorController.disconnect(this)
        DarkWebStore.clearAllDarkWebSessionData(this)
        _tabs.value = emptyList()
        broadcastStateChanged()
        openMainBrowser(openTabSwitcher = false)
        finish()
    }

    private fun openMainBrowser(openTabSwitcher: Boolean) {
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            if (openTabSwitcher) {
                putExtra("open_tab_switcher_darkweb", true)
            }
        }
        SafeUtils.safeRun(TAG) { startActivity(intent) }
    }

    private fun handleBackNavigation() {
        val state = _uiState.value
        when (state.flowStage) {
            DarkWebFlowStage.BROWSING, DarkWebFlowStage.HELP -> {
                val session = sessionsByTab[state.activeTabId]
                if (state.canGoBack && session != null) {
                    SafeUtils.safeRun(TAG) { session.goBack() }
                } else {
                    goHomeInActiveTab()
                }
            }
            DarkWebFlowStage.CONFIRM_ENTER -> onConfirmEnterGoBack()
            DarkWebFlowStage.HIDING_YOU -> {
                LumaTorController.disconnect(this)
                _uiState.value = state.copy(flowStage = DarkWebFlowStage.ENTRANCE)
            }
            DarkWebFlowStage.HOME, DarkWebFlowStage.ENTRANCE -> {
                openMainBrowser(openTabSwitcher = false)
            }
        }
    }

    private fun getOrOpenSession(tabId: String, torState: TorConnectionState): GeckoSession? {
        if (tabId.isBlank()) return null
        val port = if (torState.isReadyForTraffic) torState.socksPort else 9
        val runtime = DarkWebGeckoManager.getOrCreateRuntime(this, port, _uiState.value.securityLevel) ?: return null
        val existing = sessionsByTab[tabId]
        if (existing != null) return existing

        val session = DarkWebGeckoManager.createIsolatedSession()
        wireDarkWebDelegates(tabId, session)
        SafeUtils.safeRun(TAG) { session.open(runtime) }
        sessionsByTab[tabId] = session
        return session
    }

    private fun wireDarkWebDelegates(tabId: String, session: GeckoSession) {
        session.navigationDelegate = object : GeckoSession.NavigationDelegate {
            override fun onLoadRequest(
                session: GeckoSession,
                request: GeckoSession.NavigationDelegate.LoadRequest
            ): GeckoResult<AllowOrDeny> {
                val uri = request.uri
                if (uri.startsWith("about:blank") || uri.startsWith("data:")) {
                    return GeckoResult.fromValue(AllowOrDeny.ALLOW)
                }
                if (DarkWebPolicy.isExternalAppUri(uri)) {
                    raiseNotice(
                        DarkWebPolicy.buildNotice(
                            kind = DarkWebIssueKind.EXTERNAL_APP_REQUEST,
                            scope = uri.substringBefore(':'),
                            detail = uri
                        )
                    )
                    return GeckoResult.fromValue(AllowOrDeny.DENY)
                }
                if (DarkWebPolicy.isLocalOrPrivateHost(uri)) {
                    raiseNotice(
                        DarkWebPolicy.buildNotice(
                            kind = DarkWebIssueKind.WEBRTC_OR_LOCAL_NETWORK,
                            scope = DarkWebPolicy.extractHost(uri),
                            detail = uri
                        )
                    )
                    return GeckoResult.fromValue(AllowOrDeny.DENY)
                }
                val tor = LumaTorController.state.value
                if (!DarkWebPolicy.isSafeToLoadOverTor(tor, uri)) {
                    raiseNotice(
                        DarkWebPolicy.buildNotice(
                            kind = DarkWebIssueKind.TOR_DISCONNECTED,
                            scope = "load_request",
                            detail = "Blocked direct request because Tor is ${tor.phase.label}."
                        )
                    )
                    return GeckoResult.fromValue(AllowOrDeny.DENY)
                }
                val prevUrl = _uiState.value.currentUrl
                if (request.isRedirect &&
                    uri !in allowedOnceTargets &&
                    DarkWebPolicy.isSuspiciousRedirect(prevUrl, uri)
                ) {
                    raiseNotice(
                        DarkWebPolicy.buildNotice(
                            kind = DarkWebIssueKind.SUSPICIOUS_REDIRECT,
                            scope = DarkWebPolicy.extractHost(uri),
                            detail = "Redirected from ${DarkWebPolicy.extractHost(prevUrl)} to ${DarkWebPolicy.extractHost(uri)}.",
                            pendingTargetUrl = uri
                        )
                    )
                    return GeckoResult.fromValue(AllowOrDeny.DENY)
                }
                val lookalike = DarkWebPolicy.detectLookalikeOnion(uri)
                if (lookalike != null && uri !in allowedOnceTargets) {
                    raiseNotice(
                        DarkWebPolicy.buildNotice(
                            kind = DarkWebIssueKind.PHISHING_LOOKALIKE_ONION,
                            scope = DarkWebPolicy.extractHost(uri),
                            detail = lookalike,
                            pendingTargetUrl = uri
                        )
                    )
                    return GeckoResult.fromValue(AllowOrDeny.DENY)
                }
                return GeckoResult.fromValue(AllowOrDeny.ALLOW)
            }

            override fun onCanGoBack(session: GeckoSession, canGoBack: Boolean) {
                if (_uiState.value.activeTabId == tabId) {
                    _uiState.value = _uiState.value.copy(canGoBack = canGoBack)
                }
            }

            override fun onCanGoForward(session: GeckoSession, canGoForward: Boolean) {
                if (_uiState.value.activeTabId == tabId) {
                    _uiState.value = _uiState.value.copy(canGoForward = canGoForward)
                }
            }

            override fun onLocationChange(
                session: GeckoSession,
                url: String?,
                perms: MutableList<GeckoSession.PermissionDelegate.ContentPermission>,
                hasUserGesture: Boolean
            ) {
                val safeUrl = url.orEmpty()
                if (safeUrl.isBlank() || safeUrl == "about:blank") return
                if (_uiState.value.activeTabId == tabId) {
                    _uiState.value = _uiState.value.copy(
                        currentUrl = safeUrl,
                        isSecureHttps = safeUrl.startsWith("https://", ignoreCase = true)
                    )
                    updateActiveTabRecord(url = safeUrl, title = null)
                    val engine = _uiState.value.selectedEngine
                    if (engine != null &&
                        _uiState.value.flowStage != DarkWebFlowStage.HELP &&
                        DarkWebPolicy.isSearchEngineAddressMismatch(engine, safeUrl)
                    ) {
                        raiseNotice(
                            DarkWebPolicy.buildNotice(
                                kind = DarkWebIssueKind.SEARCH_ENGINE_MISMATCH,
                                scope = DarkWebPolicy.extractHost(safeUrl),
                                detail = "Expected ${engine.onionHost} or ${engine.clearnetFallbackHost}."
                            )
                        )
                    }
                }
            }

            override fun onNewSession(session: GeckoSession, uri: String): GeckoResult<GeckoSession> {
                navigateOverTor(uri)
                return GeckoResult.fromValue(null)
            }

            override fun onLoadError(
                session: GeckoSession,
                uri: String?,
                error: WebRequestError
            ): GeckoResult<String> {
                val target = uri.orEmpty()
                val inHelp = _uiState.value.flowStage == DarkWebFlowStage.HELP ||
                    target.contains("duck.ai", ignoreCase = true)
                if (inHelp) {
                    _uiState.value = _uiState.value.copy(
                        isLoading = false,
                        helpLoading = false,
                        helpErrorMessage = "duck.ai could not be reached over the current Tor exit circuit (${error.category}). It may be rate-limited or blocked on this exit node."
                    )
                    return GeckoResult.fromValue("")
                }

                when (error.category) {
                    WebRequestError.ERROR_CATEGORY_SECURITY -> {
                        raiseNotice(
                            DarkWebPolicy.buildNotice(
                                kind = DarkWebIssueKind.CERTIFICATE_ERROR,
                                scope = DarkWebPolicy.extractHost(target),
                                detail = "Security error code ${error.code}"
                            )
                        )
                    }
                    else -> {
                        raiseNotice(
                            DarkWebPolicy.buildNotice(
                                kind = DarkWebIssueKind.CIRCUIT_FAILURE,
                                scope = DarkWebPolicy.extractHost(target),
                                detail = "Tor could not load ${DarkWebPolicy.extractHost(target)} (error ${error.code})."
                            )
                        )
                    }
                }
                _uiState.value = _uiState.value.copy(isLoading = false, loadProgress = 0)
                return GeckoResult.fromValue("")
            }
        }

        session.progressDelegate = object : GeckoSession.ProgressDelegate {
            override fun onProgressChange(session: GeckoSession, progress: Int) {
                if (_uiState.value.activeTabId == tabId) {
                    _uiState.value = _uiState.value.copy(
                        loadProgress = progress,
                        isLoading = progress in 1..99,
                        helpLoading = _uiState.value.flowStage == DarkWebFlowStage.HELP && progress in 1..99
                    )
                }
            }

            override fun onSecurityChange(
                session: GeckoSession,
                securityInfo: GeckoSession.ProgressDelegate.SecurityInformation
            ) {
                val mixedActive = securityInfo.mixedModeActive ==
                    GeckoSession.ProgressDelegate.SecurityInformation.CONTENT_LOADED
                val mixedDisplay = securityInfo.mixedModePassive ==
                    GeckoSession.ProgressDelegate.SecurityInformation.CONTENT_LOADED
                if (_uiState.value.activeTabId == tabId) {
                    _uiState.value = _uiState.value.copy(
                        isSecureHttps = securityInfo.isSecure,
                        hasMixedContent = mixedActive || mixedDisplay
                    )
                    if (mixedActive || mixedDisplay) {
                        raiseNotice(
                            DarkWebPolicy.buildNotice(
                                kind = DarkWebIssueKind.MIXED_CONTENT,
                                scope = DarkWebPolicy.extractHost(_uiState.value.currentUrl),
                                detail = if (mixedActive) "Active mixed content detected." else "Passive insecure media detected."
                            )
                        )
                    }
                }
            }
        }

        session.contentDelegate = object : GeckoSession.ContentDelegate {
            override fun onTitleChange(session: GeckoSession, title: String?) {
                val clean = title?.trim().orEmpty()
                if (clean.isNotEmpty() && _uiState.value.activeTabId == tabId) {
                    _uiState.value = _uiState.value.copy(pageTitle = clean)
                    updateActiveTabRecord(url = null, title = clean)
                }
            }

            override fun onExternalResponse(session: GeckoSession, response: WebResponse) {
                val fileName = response.headers["Content-Disposition"]
                    ?.substringAfter("filename=", "")
                    ?.trim('"', ' ', ';')
                    .orEmpty()
                    .ifBlank { Uri.parse(response.uri).lastPathSegment.orEmpty().ifBlank { "download.bin" } }
                val mime = response.headers["Content-Type"].orEmpty()
                if (DarkWebPolicy.isUnsafeOrExecutableDownload(fileName, mime, response.uri)) {
                    pendingDownloadResponse = fileName to response
                    raiseNotice(
                        DarkWebPolicy.buildNotice(
                            kind = DarkWebIssueKind.UNSAFE_DOWNLOAD,
                            scope = fileName,
                            detail = "File: $fileName ($mime). Saved only in isolated DarkWeb storage if you continue.",
                            pendingTargetUrl = response.uri
                        )
                    )
                } else {
                    saveIsolatedDownload(fileName, response)
                }
            }
        }

        session.permissionDelegate = object : GeckoSession.PermissionDelegate {
            override fun onAndroidPermissionsRequest(
                session: GeckoSession,
                permissions: Array<out String>?,
                callback: GeckoSession.PermissionDelegate.Callback
            ) {
                callback.reject()
                raiseNotice(
                    DarkWebPolicy.buildNotice(
                        kind = DarkWebIssueKind.PERMISSION_REQUEST,
                        scope = "android_perm",
                        detail = "Blocked device permission request."
                    )
                )
            }

            override fun onContentPermissionRequest(
                session: GeckoSession,
                perm: GeckoSession.PermissionDelegate.ContentPermission
            ): GeckoResult<Int> {
                raiseNotice(
                    DarkWebPolicy.buildNotice(
                        kind = DarkWebIssueKind.PERMISSION_REQUEST,
                        scope = "content_${perm.permission}",
                        detail = "Blocked site permission request from ${DarkWebPolicy.extractHost(perm.uri)}."
                    )
                )
                return GeckoResult.fromValue(GeckoSession.PermissionDelegate.ContentPermission.VALUE_DENY)
            }

            override fun onMediaPermissionRequest(
                session: GeckoSession,
                uri: String,
                video: Array<out GeckoSession.PermissionDelegate.MediaSource>?,
                audio: Array<out GeckoSession.PermissionDelegate.MediaSource>?,
                callback: GeckoSession.PermissionDelegate.MediaCallback
            ) {
                callback.reject()
                raiseNotice(
                    DarkWebPolicy.buildNotice(
                        kind = DarkWebIssueKind.PERMISSION_REQUEST,
                        scope = "media_${DarkWebPolicy.extractHost(uri)}",
                        detail = "Camera and microphone access are blocked in DarkWeb Mode."
                    )
                )
            }
        }
    }

    private fun saveIsolatedDownload(fileName: String, response: WebResponse) {
        val safeName = fileName.replace(Regex("""[^a-zA-Z0-9._-]"""), "_").take(80).ifBlank { "download.bin" }
        lifecycleScope.launch(Dispatchers.IO) {
            val saved = SafeUtils.safeCall(TAG, null) {
                val dir = File(filesDir, "darkweb_downloads").apply { mkdirs() }
                val target = File(dir, safeName)
                val body = response.body ?: return@safeCall null
                body.use { input ->
                    target.outputStream().use { out ->
                        input.copyTo(out)
                    }
                }
                target
            }
            runOnUiThread {
                if (saved != null) {
                    showToast("Saved isolated DarkWeb file: ${saved.name}")
                } else {
                    showToast("Could not save download from Tor stream.")
                }
            }
        }
    }

    private fun raiseNotice(notice: DarkWebNotice) {
        val current = _uiState.value
        if (!DarkWebPolicy.shouldShowNotice(notice.issueKey, current.dismissedIssueKeys, current.activeNotice)) {
            return
        }
        _uiState.value = current.copy(activeNotice = notice)
    }

    private fun dismissNotice(notice: DarkWebNotice) {
        val current = _uiState.value
        _uiState.value = current.copy(
            activeNotice = null,
            dismissedIssueKeys = current.dismissedIssueKeys + notice.issueKey
        )
    }

    private fun handleNoticeAction(
        notice: DarkWebNotice,
        action: DarkWebNoticeAction,
        onOpenSecurity: () -> Unit
    ) {
        dismissNotice(notice)
        when (action) {
            DarkWebNoticeAction.CONTINUE -> {
                if (notice.issueKind == DarkWebIssueKind.UNSAFE_DOWNLOAD) {
                    pendingDownloadResponse?.let { (name, resp) ->
                        saveIsolatedDownload(name, resp)
                    }
                    pendingDownloadResponse = null
                } else {
                    notice.pendingTargetUrl?.let { target ->
                        allowedOnceTargets.add(target)
                        navigateOverTor(target)
                    }
                }
            }
            DarkWebNoticeAction.GO_BACK -> {
                if (notice.issueKind == DarkWebIssueKind.UNSAFE_DOWNLOAD) {
                    pendingDownloadResponse = null
                } else {
                    handleBackNavigation()
                }
            }
            DarkWebNoticeAction.RECONNECT -> LumaTorController.reconnect(this)
            DarkWebNoticeAction.NEW_CIRCUIT -> requestNewCircuit()
            DarkWebNoticeAction.CHANGE_SECURITY_LEVEL -> onOpenSecurity()
            DarkWebNoticeAction.ASK_LUMA_DW_HELP -> openLumaDwHelp()
            DarkWebNoticeAction.DISMISS -> Unit
        }
    }

    private fun updateActiveTabRecord(url: String?, title: String?) {
        val id = _uiState.value.activeTabId
        if (id.isBlank()) return
        val next = _tabs.value.map { rec ->
            if (rec.id != id) rec
            else {
                val host = url?.let { DarkWebPolicy.extractHost(it) } ?: rec.displayHost
                val cleanTitle = when {
                    !title.isNullOrBlank() -> title
                    url == "" -> "DarkWeb Home"
                    host.isNotBlank() -> host
                    else -> rec.title
                }
                rec.copy(
                    title = cleanTitle,
                    displayHost = host,
                    isOnion = host.endsWith(".onion"),
                    lastActiveAtMs = System.currentTimeMillis()
                )
            }
        }
        _tabs.value = next
        DarkWebStore.saveTabs(this, next, id)
        broadcastStateChanged()
    }

    private fun closeAllSessions() {
        sessionsByTab.values.forEach { session ->
            SafeUtils.safeRun(TAG) { session.close() }
        }
        sessionsByTab.clear()
    }

    private fun broadcastStateChanged() {
        SafeUtils.safeRun(TAG) {
            sendBroadcast(
                Intent(DarkWebStore.ACTION_DARKWEB_STATE_CHANGED).apply {
                    setPackage(packageName)
                }
            )
        }
    }

    private fun showToast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }

    companion object {
        private const val TAG = "DarkWebActivity"

        fun createLaunchIntent(
            context: Context,
            openNewTab: Boolean = false,
            tabId: String? = null
        ): Intent {
            return Intent(context, DarkWebActivity::class.java).apply {
                putExtra(DarkWebStore.EXTRA_OPEN_NEW_TAB, openNewTab)
                if (!tabId.isNullOrBlank()) {
                    putExtra(DarkWebStore.EXTRA_TAB_ID, tabId)
                }
            }
        }
    }
}

private fun shouldAnimateDarkWeb(context: Context): Boolean {
    val scale = SafeUtils.safeCall("DarkWebAnim", 1f) {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
    }
    val powerSave = SafeUtils.safeCall("DarkWebAnim", false) {
        context.getSystemService(PowerManager::class.java)?.isPowerSaveMode == true
    }
    return scale > 0f && !powerSave
}

@Composable
private fun DarkWebRootContent(
    animate: Boolean,
    torState: TorConnectionState,
    browser: DarkWebBrowserState,
    tabCount: Int,
    activeSessionProvider: () -> GeckoSession?,
    onHideMe: () -> Unit,
    onRetryConnect: () -> Unit,
    onCancelDisconnect: () -> Unit,
    onConfirmEnter: () -> Unit,
    onConfirmGoBack: () -> Unit,
    onExitToNormalBrowser: () -> Unit,
    onSubmitQueryOrUrl: (String) -> Unit,
    onSelectEngine: (DarkWebSearchEngine) -> Unit,
    onOpenTorControls: () -> Unit,
    onOpenSecurityLevel: () -> Unit,
    onOpenBridges: () -> Unit,
    onNewCircuit: () -> Unit,
    onOpenHelp: () -> Unit,
    onRetryHelp: () -> Unit,
    onOpenDdgOnionSearch: () -> Unit,
    onBackHome: () -> Unit,
    onBack: () -> Unit,
    onOpenTabSwitcher: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(DarkWebPalette.Void)
    ) {
        AnimatedContent(
            targetState = browser.flowStage,
            transitionSpec = { fadeIn() togetherWith fadeOut() },
            label = "darkWebFlowStage"
        ) { stage ->
            when (stage) {
                DarkWebFlowStage.ENTRANCE -> {
                    DarkWebEntranceScreen(
                        animate = animate,
                        torState = torState,
                        onHideMe = onHideMe,
                        onExitToNormalBrowser = onExitToNormalBrowser
                    )
                }
                DarkWebFlowStage.HIDING_YOU -> {
                    DarkWebConnectingScreen(
                        animate = animate,
                        torState = torState,
                        onRetry = onRetryConnect,
                        onCancelDisconnect = onCancelDisconnect
                    )
                }
                DarkWebFlowStage.CONFIRM_ENTER -> {
                    DarkWebConfirmEntryScreen(
                        animate = animate,
                        torState = torState,
                        onEnter = onConfirmEnter,
                        onGoBack = onConfirmGoBack
                    )
                }
                DarkWebFlowStage.HOME -> {
                    Column(modifier = Modifier.fillMaxSize()) {
                        DarkWebHomeScreen(
                            animate = animate,
                            torState = torState,
                            browserState = browser,
                            onSubmitQueryOrUrl = onSubmitQueryOrUrl,
                            onSelectEngine = onSelectEngine,
                            onOpenTorControls = onOpenTorControls,
                            onOpenSecurityLevel = onOpenSecurityLevel,
                            onOpenBridges = onOpenBridges,
                            onNewCircuit = onNewCircuit,
                            onOpenHelp = onOpenHelp,
                            modifier = Modifier.weight(1f)
                        )
                        DarkWebBottomToolbar(
                            torState = torState,
                            browserState = browser,
                            tabCount = tabCount,
                            onSubmitUrl = onSubmitQueryOrUrl,
                            onBack = onBack,
                            onHome = onBackHome,
                            onOpenControls = onOpenTorControls,
                            onOpenSecurityLevel = onOpenSecurityLevel,
                            onOpenTabSwitcher = onOpenTabSwitcher
                        )
                    }
                }
                DarkWebFlowStage.BROWSING, DarkWebFlowStage.HELP -> {
                    Column(modifier = Modifier.fillMaxSize()) {
                        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                            when {
                                stage == DarkWebFlowStage.HELP && !browser.helpErrorMessage.isNullOrBlank() -> {
                                    DarkWebHelpFallbackView(
                                        errorMessage = browser.helpErrorMessage,
                                        onRetry = onRetryHelp,
                                        onOpenDdgOnionSearch = onOpenDdgOnionSearch,
                                        onBackHome = onBackHome
                                    )
                                }
                                torState.isReadyForTraffic -> {
                                    val session = remember(browser.activeTabId, torState.socksPort) {
                                        activeSessionProvider()
                                    }
                                    if (session != null) {
                                        AndroidView(
                                            factory = { ctx ->
                                                GeckoView(ctx).apply {
                                                    setSession(session)
                                                }
                                            },
                                            update = { view ->
                                                if (view.session !== session) {
                                                    view.setSession(session)
                                                }
                                            },
                                            modifier = Modifier.fillMaxSize()
                                        )
                                        DisposableEffect(session) {
                                            onDispose { }
                                        }
                                    }
                                }
                                else -> {
                                    DarkWebConnectingScreen(
                                        animate = animate,
                                        torState = torState,
                                        onRetry = onRetryConnect,
                                        onCancelDisconnect = onCancelDisconnect
                                    )
                                }
                            }
                        }
                        DarkWebBottomToolbar(
                            torState = torState,
                            browserState = browser,
                            tabCount = tabCount,
                            onSubmitUrl = onSubmitQueryOrUrl,
                            onBack = onBack,
                            onHome = onBackHome,
                            onOpenControls = onOpenTorControls,
                            onOpenSecurityLevel = onOpenSecurityLevel,
                            onOpenTabSwitcher = onOpenTabSwitcher
                        )
                    }
                }
            }
        }
    }
}
