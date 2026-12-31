package com.example.ui

import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.BuildConfig
import com.example.ColdStartOpeningTracker
import com.example.LumaApplication
import com.example.core.AddressBarFocusPolicy
import com.example.core.AddressBarScrollPolicy
import com.example.core.AddressBarScrollState
import com.example.core.AddressBarState
import com.example.core.AodVisualPolicy
import com.example.core.AstronomyCalculator
import com.example.core.AstronomySnapshot
import com.example.core.AudioCapabilities
import com.example.core.AudioEqPreset
import com.example.core.AudioQualityPolicy
import com.example.core.BlockedPopupEntry
import com.example.core.BlockedPopupReason
import com.example.core.BrowserSettings
import com.example.core.BrowserTab
import com.example.core.CacheOptimizePhase
import com.example.core.CacheOptimizePolicy
import com.example.core.CacheOptimizeUiState
import com.example.core.CrossfadeConfig
import com.example.core.CrossfadePhase
import com.example.core.DarkWebsitePolicy
import com.example.core.DohProvider
import com.example.core.ExternalAppBlockNotice
import com.example.core.ExternalLinkPlan
import com.example.core.ExternalLinkPolicy
import com.example.core.FullscreenState
import com.example.core.FullscreenStateMachine
import com.example.core.FullscreenTransition
import com.example.core.FullscreenVideoState
import com.example.core.GoogleDomainPolicy
import com.example.core.GroupColor
import com.example.core.LocalNetworkPolicy
import com.example.core.LumaThemeMode
import com.example.core.CommittedNavigationState
import com.example.core.NavigationSecurityPolicy
import com.example.core.NoticeTimingPolicy
import com.example.core.PageSecurityState
import com.example.core.ParsedFtpUrl
import com.example.core.PermissionDefaultMode
import com.example.core.PopupBlockedBannerState
import com.example.core.PopupBlockerPolicy
import com.example.core.PrivacyLevel
import com.example.core.PrivateSessionPolicy
import com.example.core.PrivateSessionSearchState
import com.example.core.SafeUtils
import com.example.core.SearchEngine
import com.example.core.SettingsGroup
import com.example.core.SiteControlRule
import com.example.core.SiteDarkMode
import com.example.core.SiteTrackingPolicy
import com.example.core.TabClusterState
import com.example.core.TabGroup
import com.example.core.TabGroupManager
import com.example.core.TabTrackerCountState
import com.example.core.TabTrackerCounter
import com.example.core.ResumeRecoveryAction
import com.example.core.UnblockNavigationPolicy
import com.example.core.UrlUtils
import com.example.core.VideoProbeResult
import com.example.core.VideoRecoveryPolicy
import com.example.crash.CrashHandler
import com.example.data.BookmarkEntity
import com.example.data.CacheOptimizer
import com.example.data.DownloadEntity
import com.example.data.HistoryEntity
import com.example.data.ShortcutEntity
import com.example.data.SitePermissionEntity
import com.example.data.SitePermissionType
import com.example.data.SiteSettingsEntity
import com.example.data.UrlSuggestion
import com.example.core.ReaderAppearancePrefs
import com.example.core.ReaderArticle
import com.example.core.WebPageTranslator
import com.example.core.WebTranslatorState
import com.example.engine.AndroidPermRequest
import com.example.engine.ContextMenuRequest
import com.example.engine.DownloadLiveMetrics
import com.example.engine.DownloadManagerEngine
import com.example.engine.DownloadRequestMeta
import com.example.engine.DownloadStreamer
import com.example.engine.EngineStatus
import com.example.engine.ExternalSchemeHandler
import com.example.engine.FileUploadRequest
import com.example.engine.FtpClientEngine
import com.example.engine.FtpCredentials
import com.example.engine.FtpEntry
import com.example.engine.FtpErrorKind
import com.example.engine.FtpListOutcome
import com.example.engine.GeckoEngineManager
import com.example.engine.SessionHostCallbacks
import com.example.engine.SitePermissionRequest
import com.example.engine.TabSessionManager
import com.example.engine.WebPromptRequest
import com.example.ui.screens.FtpTabUiState
import com.example.update.ApkDownloadOutcome
import com.example.update.AppUpdateState
import com.example.update.AppUpdater
import com.example.update.ReleaseAssetInfo
import com.example.update.ReleaseCheckOutcome
import com.example.update.UpdateEntryPromptPolicy
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoView
import org.mozilla.geckoview.WebResponse
import java.lang.ref.WeakReference
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean

data class DownloadStartedNotice(
    val downloadId: Long,
    val fileName: String,
    val shownAtMs: Long = System.currentTimeMillis()
)

sealed interface ActivePanel {
    data object None : ActivePanel
    data class TabSwitcher(val focusGroupId: String? = null) : ActivePanel
    data object Bookmarks : ActivePanel
    data object History : ActivePanel
    data class Downloads(val focusDownloadId: Long? = null) : ActivePanel
    data object Settings : ActivePanel
    data object QrScanner : ActivePanel
    data object About : ActivePanel
    data object Tips : ActivePanel
    data object WatchMovie : ActivePanel
    data object OfflineLibrary : ActivePanel
}

data class SettingsDeepLink(
    val group: SettingsGroup? = null,
    val itemId: String? = null,
    val focusSearch: Boolean = false
)

class BrowserViewModel(application: Application) : AndroidViewModel(application), SessionHostCallbacks {

    private val app = application as LumaApplication
    private val repository = app.repository
    private val settingsStore = app.settingsStore

    private val _settings = MutableStateFlow(BrowserSettings())
    val settings: StateFlow<BrowserSettings> = _settings.asStateFlow()

    private val _settingsLoaded = MutableStateFlow(false)
    val settingsLoaded: StateFlow<Boolean> = _settingsLoaded.asStateFlow()

    private val _tabsRestored = MutableStateFlow(false)

    val homeReady: StateFlow<Boolean> = combine(_settingsLoaded, _tabsRestored) { settingsOk, tabsOk ->
        settingsOk && tabsOk
    }.stateIn(viewModelScope, SharingStarted.Eagerly, false)

    private val settingsReady = CompletableDeferred<BrowserSettings>()

    val bookmarks: StateFlow<List<BookmarkEntity>> = repository.bookmarksFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val history: StateFlow<List<HistoryEntity>> = repository.historyFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val downloads: StateFlow<List<DownloadEntity>> = repository.downloadsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val shortcuts: StateFlow<List<ShortcutEntity>> = repository.shortcutsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val sitePermissions: StateFlow<List<SitePermissionEntity>> = repository.sitePermissionsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val siteSettings: StateFlow<List<SiteSettingsEntity>> = repository.siteSettingsFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val engineStatus: StateFlow<EngineStatus> = GeckoEngineManager.engineStatus

    private val _readerArticle = MutableStateFlow<ReaderArticle?>(null)
    val readerArticle: StateFlow<ReaderArticle?> = _readerArticle.asStateFlow()

    private val _readerPrefs = MutableStateFlow(ReaderAppearancePrefs())
    val readerPrefs: StateFlow<ReaderAppearancePrefs> = _readerPrefs.asStateFlow()

    private val _translatorState = MutableStateFlow(WebTranslatorState())
    val translatorState: StateFlow<WebTranslatorState> = _translatorState.asStateFlow()
    private var translateRequestCounter: Int = 0
    private var translateJob: Job? = null

    private val _clusterState = MutableStateFlow(
        TabClusterState(
            tabs = listOf(BrowserTab(id = UUID.randomUUID().toString())),
            groups = emptyList(),
            activeTabId = null
        ).let { it.copy(activeTabId = it.tabs.first().id) }
    )
    val clusterState: StateFlow<TabClusterState> = _clusterState.asStateFlow()

    private val _addressBar = MutableStateFlow(AddressBarState())
    val addressBar: StateFlow<AddressBarState> = _addressBar.asStateFlow()

    private val _suggestions = MutableStateFlow<List<UrlSuggestion>>(emptyList())
    val suggestions: StateFlow<List<UrlSuggestion>> = _suggestions.asStateFlow()

    private val _fullscreenState = MutableStateFlow(FullscreenState())
    val fullscreenState: StateFlow<FullscreenState> = _fullscreenState.asStateFlow()

    private val _fullscreenVideoState = MutableStateFlow(FullscreenVideoState())
    val fullscreenVideoState: StateFlow<FullscreenVideoState> = _fullscreenVideoState.asStateFlow()

    private val _fullscreenEffectEvents = MutableSharedFlow<FullscreenTransition>(extraBufferCapacity = 8)
    val fullscreenEffectEvents = _fullscreenEffectEvents.asSharedFlow()

    private var addressBarScrollState = AddressBarScrollState()

    private val _addressBarVisible = MutableStateFlow(true)
    val addressBarVisible: StateFlow<Boolean> = _addressBarVisible.asStateFlow()

    private val _activePanel = MutableStateFlow<ActivePanel>(ActivePanel.None)
    val activePanel: StateFlow<ActivePanel> = _activePanel.asStateFlow()

    private val _pendingSettingsDeepLink = MutableStateFlow<SettingsDeepLink?>(null)
    val pendingSettingsDeepLink: StateFlow<SettingsDeepLink?> = _pendingSettingsDeepLink.asStateFlow()

    private val _showFindBar = MutableStateFlow(false)
    val showFindBar: StateFlow<Boolean> = _showFindBar.asStateFlow()

    private val _findQuery = MutableStateFlow("")
    val findQuery: StateFlow<String> = _findQuery.asStateFlow()

    private val _contextMenuRequest = MutableStateFlow<ContextMenuRequest?>(null)
    val contextMenuRequest: StateFlow<ContextMenuRequest?> = _contextMenuRequest.asStateFlow()

    private val _webPrompt = MutableStateFlow<WebPromptRequest?>(null)
    val webPrompt: StateFlow<WebPromptRequest?> = _webPrompt.asStateFlow()

    private val _sitePermission = MutableStateFlow<SitePermissionRequest?>(null)
    val sitePermission: StateFlow<SitePermissionRequest?> = _sitePermission.asStateFlow()

    private val _fileUploadEvents = MutableSharedFlow<FileUploadRequest>(extraBufferCapacity = 4)
    val fileUploadEvents = _fileUploadEvents.asSharedFlow()

    private val _androidPermEvents = MutableSharedFlow<AndroidPermRequest>(extraBufferCapacity = 4)
    val androidPermEvents = _androidPermEvents.asSharedFlow()

    private val _toastEvents = MutableSharedFlow<String>(extraBufferCapacity = 16)
    val toastEvents = _toastEvents.asSharedFlow()

    private val _astronomy = MutableStateFlow(AstronomyCalculator.computeDefault())
    val astronomy: StateFlow<AstronomySnapshot> = _astronomy.asStateFlow()

    private val _tabSwitchDirection = MutableStateFlow(0)
    val tabSwitchDirection: StateFlow<Int> = _tabSwitchDirection.asStateFlow()

    private val _isScrollAtTop = MutableStateFlow(true)
    val isScrollAtTop: StateFlow<Boolean> = _isScrollAtTop.asStateFlow()

    private val _openingFinished = MutableStateFlow(ColdStartOpeningTracker.hasPlayedOpening)
    val openingFinished: StateFlow<Boolean> = _openingFinished.asStateFlow()

    private val _homepageEntrancePlayed = MutableStateFlow(ColdStartOpeningTracker.hasPlayedOpening)
    val homepageEntrancePlayed: StateFlow<Boolean> = _homepageEntrancePlayed.asStateFlow()

    private val _updateState = MutableStateFlow<AppUpdateState>(AppUpdateState.Idle)
    val updateState: StateFlow<AppUpdateState> = _updateState.asStateFlow()

    private val _showUpdateDialog = MutableStateFlow(false)
    val showUpdateDialog: StateFlow<Boolean> = _showUpdateDialog.asStateFlow()

    private val _updateDialogMinimized = MutableStateFlow(false)
    val updateDialogMinimized: StateFlow<Boolean> = _updateDialogMinimized.asStateFlow()

    private val _whatsNewExpanded = MutableStateFlow(false)
    val whatsNewExpanded: StateFlow<Boolean> = _whatsNewExpanded.asStateFlow()

    private val _entryUpdatePromptRelease = MutableStateFlow<ReleaseAssetInfo?>(null)
    val entryUpdatePromptRelease: StateFlow<ReleaseAssetInfo?> = _entryUpdatePromptRelease.asStateFlow()

    private val _privateSessionSearch = MutableStateFlow(PrivateSessionSearchState())
    val privateSessionSearch: StateFlow<PrivateSessionSearchState> = _privateSessionSearch.asStateFlow()

    private val _cacheOptimizeState = MutableStateFlow(CacheOptimizeUiState())
    val cacheOptimizeState: StateFlow<CacheOptimizeUiState> = _cacheOptimizeState.asStateFlow()

    private val exitCleanupScope = kotlinx.coroutines.CoroutineScope(
        kotlinx.coroutines.SupervisorJob() + Dispatchers.IO
    )

    val audioCapabilities: StateFlow<AudioCapabilities> =
        com.example.media.AudioOutputController.capabilities

    private var entryPromptDismissedThisCycle: Boolean = false
    private var entryPromptShownThisCycle: Boolean = false
    private var wasAppBackgroundedForUpdate: Boolean = false
    private var openingExternalUpdateSettings: Boolean = false
    private var pendingEntryUpdateRelease: ReleaseAssetInfo? = null
    @Volatile
    private var fullscreenOverlayOpen: Boolean = false
    private var fullscreenOverlayOpenAtMs: Long = 0L
    private var lastSeekDispatchedAtMs: Long = 0L
    private var lastSeekDispatchedTargetSec: Double = -1.0
    @Volatile
    private var explicitFullscreenExitRequested: Boolean = false
    @Volatile
    private var fullscreenExitIntentAtMs: Long = 0L
    private var pendingThumbCaptureJob: Job? = null

    private val _blockedPopupsByTab = MutableStateFlow<Map<String, List<BlockedPopupEntry>>>(emptyMap())
    val blockedPopupsByTab: StateFlow<Map<String, List<BlockedPopupEntry>>> = _blockedPopupsByTab.asStateFlow()

    private val _popupBlockedBanner = MutableStateFlow<PopupBlockedBannerState?>(null)
    val popupBlockedBanner: StateFlow<PopupBlockedBannerState?> = _popupBlockedBanner.asStateFlow()
    private var popupBannerDismissJob: Job? = null

    private val _externalAppNotice = MutableStateFlow<ExternalAppBlockNotice?>(null)
    val externalAppNotice: StateFlow<ExternalAppBlockNotice?> = _externalAppNotice.asStateFlow()

    val downloadMetrics: StateFlow<Map<Long, DownloadLiveMetrics>> = DownloadManagerEngine.liveMetrics

    private val _downloadStartedNotice = MutableStateFlow<DownloadStartedNotice?>(null)
    val downloadStartedNotice: StateFlow<DownloadStartedNotice?> = _downloadStartedNotice.asStateFlow()
    private var downloadNoticeDismissJob: Job? = null

    private val _ftpStatesByTab = MutableStateFlow<Map<String, FtpTabUiState>>(emptyMap())
    val ftpStatesByTab: StateFlow<Map<String, FtpTabUiState>> = _ftpStatesByTab.asStateFlow()
    // Held in RAM only - NEVER written to URL bar, Room history, DataStore, or logs.
    private val ftpCredentialsByOrigin = mutableMapOf<String, Pair<FtpCredentials, Boolean>>()
    private val privateFtpOrigins = mutableSetOf<String>()
    private val ftpHistoryBackStackByTab = mutableMapOf<String, ArrayDeque<String>>()
    private val ftpLoadJobsByTab = mutableMapOf<String, Job>()
    // Single source of truth for per-tab blocked tracker/ad counts (monotonic per navigation).
    private val trackerCountersByTab = mutableMapOf<String, TabTrackerCountState>()

    private var lastReleaseAsset: ReleaseAssetInfo? = null
    private var updateDownloadJob: Job? = null
    private var updateDownloadCancelFlag: AtomicBoolean? = null

    private val _surfaceRecoveryToken = MutableStateFlow(0)
    val surfaceRecoveryToken: StateFlow<Int> = _surfaceRecoveryToken.asStateFlow()

    private var backgroundedAtMs: Long = 0L
    private var screenWasLocked: Boolean = false
    private var hadMemoryPressure: Boolean = false
    private val memoryPressureTabIds = mutableSetOf<String>()

    private var geckoViewRef: WeakReference<GeckoView>? = null
    private var suggestionJob: Job? = null

    val sessionManager = TabSessionManager(
        context = application.applicationContext,
        repository = repository,
        scope = viewModelScope,
        callbacks = this
    )

    init {
        GeckoEngineManager.onAdBlockedListener = { pageUrl, blockedUrl, kind ->
            viewModelScope.launch {
                val pageHost = PopupBlockerPolicy.canonicalSiteHost(pageUrl)
                val targetTab = _clusterState.value.tabs.firstOrNull {
                    it.hasCommittedPage && pageHost.isNotBlank() &&
                        PopupBlockerPolicy.canonicalSiteHost(it.url) == pageHost
                } ?: activeTab()?.takeIf { it.hasCommittedPage }
                if (targetTab != null) {
                    val dedupeKey = "ext:$kind:${blockedUrl.ifBlank { pageUrl }}"
                    onTrackerOrAdBlocked(targetTab.id, dedupeKey)
                }
            }
        }
        GeckoEngineManager.setOnReaderArticleExtractedListener { ok, reason, article ->
            viewModelScope.launch {
                if (ok && article != null) {
                    _readerArticle.value = article
                } else {
                    showToast(reason.ifBlank { "No readable article found on this page." })
                }
            }
        }
        GeckoEngineManager.setOnTranslateNodesBatchListener { requestId, _, batchIndex, batchCount, totalNodes, nodes, isLast ->
            if (requestId != _translatorState.value.requestId || !_translatorState.value.isVisible) {
                return@setOnTranslateNodesBatchListener
            }
            if (totalNodes == 0 || nodes.isEmpty()) {
                if (isLast) {
                    viewModelScope.launch {
                        if (requestId == _translatorState.value.requestId) {
                            _translatorState.value = _translatorState.value.copy(
                                isTranslating = false,
                                isShowingTranslated = batchIndex > 0,
                                progressFraction = 1f,
                                errorMessage = if (totalNodes == 0) "No translatable text found on this page." else null
                            )
                        }
                    }
                }
                return@setOnTranslateNodesBatchListener
            }
            val targetLang = _translatorState.value.targetLangCode
            val previousJob = translateJob
            translateJob = viewModelScope.launch {
                previousJob?.join()
                val curCheck = _translatorState.value
                if (requestId != curCheck.requestId || !curCheck.isVisible || !curCheck.isTranslating) {
                    return@launch
                }
                val result = WebPageTranslator.translateBatch(
                    nodes = nodes,
                    targetLang = targetLang,
                    sourceLang = "auto"
                )
                if (requestId != _translatorState.value.requestId || !_translatorState.value.isVisible) {
                    return@launch
                }
                result.onSuccess { batch ->
                    GeckoEngineManager.sendApplyTranslatedNodes(requestId, batch.items)
                    val cur = _translatorState.value
                    val progress = ((batchIndex + 1).toFloat() / batchCount.coerceAtLeast(1).toFloat())
                        .coerceIn(0f, 1f)
                    _translatorState.value = cur.copy(
                        isTranslating = !isLast,
                        isShowingTranslated = true,
                        detectedSourceLangCode = batch.detectedSourceLang.ifBlank { cur.detectedSourceLangCode },
                        progressFraction = progress,
                        errorMessage = null
                    )
                }.onFailure { err ->
                    _translatorState.value = _translatorState.value.copy(
                        isTranslating = false,
                        errorMessage = err.message?.take(80) ?: "Translation failed. Check your connection."
                    )
                }
            }
        }
        GeckoEngineManager.onVideoStateListener = { json ->
            viewModelScope.launch {
                val tab = activeTab() ?: return@launch
                if (tab.isHomepage) return@launch
                val msgUrl = json.optString("pageUrl", "")
                val msgTabUrl = json.optString("tabUrl", "")
                val msgHost = PopupBlockerPolicy.canonicalSiteHost(msgUrl)
                val msgTabHost = PopupBlockerPolicy.canonicalSiteHost(msgTabUrl)
                val tabHost = PopupBlockerPolicy.canonicalSiteHost(tab.url)
                val hasVideo = json.optBoolean("hasVideo", false)
                val matchesActiveTab = when {
                    msgTabHost.isNotBlank() && tabHost.isNotBlank() -> msgTabHost == tabHost
                    msgHost.isNotBlank() && tabHost.isNotBlank() -> msgHost == tabHost || (_fullscreenState.value.isFullscreen && hasVideo)
                    else -> true
                }
                if (!matchesActiveTab) {
                    return@launch
                }
                _fullscreenVideoState.value = FullscreenVideoState.fromBridgeJson(
                    json = json,
                    tabId = tab.id,
                    fallbackTitle = tab.title,
                    previous = _fullscreenVideoState.value,
                    activeTabUrl = tab.url
                )
            }
        }
        GeckoEngineManager.onVideoCommandAckListener = { command, handled, currentTimeSec ->
            sessionManager.notifyVideoCommandAck(command, handled)
            if (handled && (command == "seek_to" || command == "seek_by") &&
                currentTimeSec.isFinite() && currentTimeSec >= 0.0
            ) {
                viewModelScope.launch {
                    val cur = _fullscreenVideoState.value
                    if (cur.hasActiveVideo) {
                        val clamped = if (cur.durationSec > 0.0) {
                            currentTimeSec.coerceIn(0.0, cur.durationSec)
                        } else {
                            currentTimeSec
                        }
                        _fullscreenVideoState.value = cur.copy(
                            currentTimeSec = clamped,
                            seekPendingUntilMs = 0L,
                            updatedAtMs = System.currentTimeMillis()
                        )
                    }
                }
            }
        }
        GeckoEngineManager.onVideoProbeListener = { json ->
            viewModelScope.launch {
                val tab = activeTab() ?: return@launch
                if (tab.isHomepage || tab.isFtpPage) return@launch
                val probe = VideoProbeResult(
                    tabId = tab.id,
                    hasVideo = json.optBoolean("hasVideo", false),
                    videoWidth = json.optInt("videoWidth", 0),
                    readyState = json.optInt("readyState", 0),
                    hasError = json.optBoolean("hasError", false),
                    currentTimeSec = json.optDouble("currentTime", 0.0).takeIf { it.isFinite() && it >= 0.0 } ?: 0.0,
                    paused = json.optBoolean("paused", true)
                )
                val snapshot = sessionManager.getVideoSnapshot(tab.id)
                val shouldReload = VideoRecoveryPolicy.shouldReloadAfterProbe(
                    snapshot = snapshot,
                    probe = probe,
                    recentAutoRestores = sessionManager.recentAutoRestores(tab.id),
                    nowMs = System.currentTimeMillis()
                )
                if (shouldReload) {
                    sessionManager.recreateAndRestoreTab(tab, snapshot)
                } else if (snapshot != null && snapshot.wasPlaying && probe.paused && probe.hasVideo) {
                    GeckoEngineManager.sendVideoCommand(
                        command = "restore_time",
                        value = snapshot.positionSec.takeIf { it > 0.5 },
                        wasPlaying = true
                    )
                }
            }
        }
        GeckoEngineManager.onRememberedDohChangedListener = { map ->
            viewModelScope.launch(Dispatchers.IO) {
                settingsStore.saveRememberedDohProviders(
                    UnblockNavigationPolicy.encodeRememberedProviderMap(map)
                )
            }
        }
        GeckoEngineManager.onPageScrollMetricsListener = { pageUrl, scrollHeight, viewportHeight, _ ->
            viewModelScope.launch {
                val tab = activeTab() ?: return@launch
                if (tab.isHomepage) return@launch
                val msgHost = PopupBlockerPolicy.canonicalSiteHost(pageUrl)
                val tabHost = PopupBlockerPolicy.canonicalSiteHost(tab.url)
                if (msgHost.isNotBlank() && tabHost.isNotBlank() && msgHost != tabHost) {
                    return@launch
                }
                applyAddressBarScrollState(
                    AddressBarScrollPolicy.onPageMetrics(
                        current = addressBarScrollState,
                        scrollHeightPx = scrollHeight,
                        viewportHeightPx = viewportHeight
                    )
                )
            }
        }
        GeckoEngineManager.onRedirectStubDetectedListener = { pageUrl, targetUrl ->
            viewModelScope.launch {
                val tab = _clusterState.value.tabs.firstOrNull {
                    !it.isHomepage && it.url.equals(pageUrl, ignoreCase = true)
                } ?: activeTab()?.takeIf { !it.isHomepage } ?: return@launch
                sessionManager.handleRedirectStubDetected(tab.id, pageUrl, targetUrl)
            }
        }
        GeckoEngineManager.onFullscreenOverlayStateListener = { _, isOpen ->
            fullscreenOverlayOpen = isOpen
            fullscreenOverlayOpenAtMs = if (isOpen) android.os.SystemClock.elapsedRealtime() else 0L
        }
        GeckoEngineManager.onFullscreenExitIntentListener = { _ ->
            fullscreenExitIntentAtMs = android.os.SystemClock.elapsedRealtime()
            fullscreenOverlayOpen = false
            fullscreenOverlayOpenAtMs = 0L
        }
        GeckoEngineManager.onDarkModeStatusListener = { report ->
            if (report.effectiveMode == "original_fallback" && report.host.isNotBlank()) {
                val cur = _settings.value
                val explicitMode = DarkWebsitePolicy.siteDarkModeForHost(
                    report.host,
                    cur.siteDarkModes,
                    cur.forceDarkDisabledHosts
                )
                if (explicitMode == SiteDarkMode.AUTO &&
                    !DarkWebsitePolicy.isLearnedFallbackHost(report.host, cur.learnedDarkFallbackHosts)
                ) {
                    val updatedLearned = DarkWebsitePolicy.withLearnedFallbackHost(
                        cur.learnedDarkFallbackHosts,
                        report.host,
                        add = true
                    )
                    val next = cur.copy(learnedDarkFallbackHosts = updatedLearned)
                    _settings.value = next
                    GeckoEngineManager.applySettingsLive(next)
                    viewModelScope.launch(Dispatchers.IO) {
                        settingsStore.setLearnedDarkFallbackHosts(updatedLearned)
                    }
                }
            }
        }
        GeckoEngineManager.onCrossfadeStateListener = { phase, _, nextUrl, nextTitle ->
            if (phase == CrossfadePhase.HANDOFF.name && nextTitle.isNotBlank()) {
                val curMedia = com.example.media.MediaPlaybackBridge.mediaInfo.value
                if (curMedia.isActive) {
                    com.example.media.MediaPlaybackBridge.updateMedia(
                        curMedia.copy(
                            title = nextTitle,
                            artist = curMedia.artist.ifBlank { "Playing next" }
                        )
                    )
                }
            } else if (phase == CrossfadePhase.CANCELLED.name || phase == CrossfadePhase.IDLE.name) {
                if (nextUrl.isBlank()) {
                    // Metadata stays synced with live MediaSession from GeckoView.
                }
            }
        }
        GeckoEngineManager.onYtmSaveOfflineRequestListener = { obj ->
            com.example.media.OfflineMediaRepository.requestSave(
                context = app,
                title = obj.optString("title", ""),
                artist = obj.optString("artist", ""),
                pageUrl = obj.optString("pageUrl", ""),
                artworkUrl = obj.optString("artworkUrl", ""),
                durationMs = obj.optLong("durationMs", -1L),
                directAudioUrl = obj.optString("directAudioUrl", ""),
                isDrm = obj.optBoolean("isDrm", false)
            )
            setActivePanel(ActivePanel.OfflineLibrary)
        }
        com.example.media.OfflineMediaRepository.ensureInitialized(app)
        DownloadManagerEngine.recoverInterruptedDownloads(repository)
        viewModelScope.launch(Dispatchers.IO) {
            PopupBlockerPolicy.loadRememberedRedirectDomains(settingsStore.getRememberedRedirectAdDomains())
            GeckoEngineManager.syncRememberedAdDomains()
            GeckoEngineManager.loadRememberedDohProviders(
                UnblockNavigationPolicy.decodeRememberedProviderMap(settingsStore.getRememberedDohProviders())
            )
            viewModelScope.launch { evaluateEntryUpdatePrompt() }
            val cachedBytes = CacheOptimizer.measureUnnecessaryCacheBytes(app)
            _cacheOptimizeState.value = _cacheOptimizeState.value.copy(measuredCacheBytes = cachedBytes)
        }
        viewModelScope.launch {
            combine(_openingFinished, homeReady, _settings) { opened, ready, latestSettings ->
                Triple(opened, ready, latestSettings.entryUpdatePromptsEnabled)
            }.collect {
                evaluateEntryUpdatePrompt()
            }
        }
        viewModelScope.launch {
            siteSettings.collect { rules ->
                val disabledHosts = rules
                    .filter {
                        SiteTrackingPolicy.fromId(it.trackingPolicy) == SiteTrackingPolicy.STANDARD &&
                            !GoogleDomainPolicy.isYoutubeHost(it.host)
                    }
                    .map { PopupBlockerPolicy.canonicalSiteHost(it.host) }
                    .filter { it.isNotBlank() }
                    .toSet()
                GeckoEngineManager.syncDisabledAdHosts(disabledHosts)
            }
        }
        viewModelScope.launch {
            settingsStore.migrateLegacyForcedDarkIfNeeded()
            settingsStore.settingsFlow.collect { latest ->
                _settings.value = latest
                if (!settingsReady.isCompleted) {
                    settingsReady.complete(latest)
                    _settingsLoaded.value = true
                }
                GeckoEngineManager.applySettingsLive(latest)
                com.example.media.AudioOutputController.applySettings(app, latest)
                com.example.media.MediaPlaybackBridge.backgroundPlayEnabled = latest.backgroundPlayEnabled
                com.example.media.MediaPlaybackBridge.aodVfxEnabled = latest.aodAudioVisualEnabled
                com.example.media.MediaPlaybackBridge.lockScreenVfxEnabled = latest.lockScreenVfxEnabled
                // Warm up primary + backup DoH endpoints early without blocking homepage rendering.
                GeckoEngineManager.warmUpSecureDnsAsync(latest)
                _clusterState.value.tabs
                    .filter { !it.isHomepage && it.url.isNotBlank() }
                    .forEach { tab ->
                        sessionManager.refreshPolicyForHost(tab.url, reloadMatching = false)
                    }
            }
        }
        viewModelScope.launch {
            try {
                repository.seedDefaultShortcutsIfNeeded()
                repository.seedDefaultSiteSettingsIfNeeded()
                if (CrashHandler.consumeClearTabsOnLaunch(app)) {
                    repository.clearPersistedTabsOnCrashReset()
                } else {
                    val restored = repository.restoreNormalTabsAndGroups()
                    if (restored != null && restored.tabs.isNotEmpty()) {
                        _clusterState.value = restored
                        val active = restored.tabs.firstOrNull { it.id == restored.activeTabId }
                        _addressBar.value = if (active == null || active.isHomepage) {
                            AddressBarFocusPolicy.onHomepageShown()
                        } else {
                            AddressBarFocusPolicy.onNavigationCommitted(AddressBarState(), active.url)
                        }
                        if (active != null && !active.isHomepage && active.url.isNotBlank()) {
                            loadUrlWhenSettingsReady(active, active.url, setActive = true)
                        }
                    }
                }
            } finally {
                _tabsRestored.value = true
            }
        }
        viewModelScope.launch(Dispatchers.IO) {
            AppUpdater.cleanupStaleUpdateFiles(app)
        }
        viewModelScope.launch {
            val loadedSettings = settingsReady.await()
            delay(1800L)
            if (
                UpdateEntryPromptPolicy.shouldCheckOnAppOpen(
                    promptsEnabled = loadedSettings.entryUpdatePromptsEnabled,
                    isUpdateFlowBusy = isUpdateFlowBusy()
                )
            ) {
                checkForUpdates(userInitiated = false)
            }
        }
    }

    fun markOpeningFinished() {
        ColdStartOpeningTracker.markPlayed()
        _openingFinished.value = true
    }

    fun markHomepageEntrancePlayed() {
        _homepageEntrancePlayed.value = true
    }

    fun attachGeckoView(view: GeckoView?) {
        geckoViewRef = if (view != null) WeakReference(view) else null
    }

    fun activeTab(): BrowserTab? {
        val state = _clusterState.value
        return state.tabs.firstOrNull { it.id == state.activeTabId } ?: state.tabs.firstOrNull()
    }

    fun refreshAstronomy(latitude: Double? = null, longitude: Double? = null, locationName: String? = null) {
        _astronomy.value = AstronomyCalculator.computeDefault(
            latitude = latitude,
            longitude = longitude,
            locationName = locationName
        )
    }

    private fun loadUrlWhenSettingsReady(tab: BrowserTab, url: String, setActive: Boolean = false) {
        if (settingsReady.isCompleted) {
            if (setActive) sessionManager.setActiveTab(tab.id)
            sessionManager.loadUrl(tab, url)
            if (setActive) sessionManager.setActiveTab(tab.id)
        } else {
            viewModelScope.launch {
                settingsReady.await()
                val latestTab = currentTab(tab.id) ?: tab
                sessionManager.loadUrl(latestTab, url)
                if (setActive && _clusterState.value.activeTabId == latestTab.id) {
                    sessionManager.setActiveTab(latestTab.id)
                }
            }
        }
    }

    fun openUrlInActiveTab(rawInput: String) {
        if (!settingsReady.isCompleted) {
            viewModelScope.launch {
                settingsReady.await()
                openUrlInActiveTabImmediate(rawInput)
            }
            return
        }
        openUrlInActiveTabImmediate(rawInput)
    }

    private fun openUrlInActiveTabImmediate(rawInput: String) {
        val tab = activeTab() ?: return
        val effectiveEngine = PrivateSessionPolicy.resolveEffectiveSearchEngine(
            isPrivateTab = tab.isPrivate,
            normalDefault = settings.value.searchEngine,
            sessionState = _privateSessionSearch.value
        )
        val resolved = UrlUtils.resolveInput(rawInput, effectiveEngine)
        if (resolved.isBlank()) return
        if (UrlUtils.isExternalScheme(resolved)) {
            ExternalSchemeHandler.openExternalUri(app, resolved) { showToast(it) }
            return
        }
        if (LocalNetworkPolicy.isFtpUrl(resolved)) {
            openFtpUrlInTab(tab.id, resolved, recordHistoryStep = false)
            return
        }
        // Leaving FTP mode cleanly if tab was previously showing FTP
        clearFtpStateForTab(tab.id)
        val prepared = UrlUtils.applyYoutubeMobilePreference(
            UrlUtils.stripTrackingParams(resolved),
            tab.desktopMode
        )
        suggestionJob?.cancel()
        _suggestions.value = emptyList()
        // Dismiss address bar editing without advancing committed host or lock before Gecko commits.
        _addressBar.value = if (tab.url.isNotBlank()) {
            AddressBarFocusPolicy.onNavigationCommitted(_addressBar.value, tab.url)
        } else {
            AddressBarFocusPolicy.onHomepageShown()
        }
        resetAddressBarScroll()
        updateTab(tab.id) {
            it.copy(
                pendingUrl = prepared,
                isLoading = true,
                progress = 0,
                hasCrashed = false
            )
        }
        loadUrlWhenSettingsReady(tab.copy(pendingUrl = prepared), prepared, setActive = true)
        persistNormalTabs()
    }

    /**
     * Opens an incoming external ACTION_VIEW link safely:
     * - Waits for settings + persisted tabs restore on cold start so restored tabs are never overwritten.
     * - Never leaks external links into private tabs and never drops existing normal or private tabs.
     * - Reuses an already-open normal tab with the exact URL or an active blank normal homepage tab;
     *   otherwise opens a new normal tab and switches to it cleanly with no address-bar/keyboard popup.
     */
    fun openExternalUrl(rawInput: String) {
        val trimmed = rawInput.trim()
        if (!ExternalLinkPolicy.isSupportedExternalScheme(trimmed)) return
        if (!_tabsRestored.value || !settingsReady.isCompleted) {
            viewModelScope.launch {
                settingsReady.await()
                _tabsRestored.first { it }
                openExternalUrlImmediate(trimmed)
            }
            return
        }
        openExternalUrlImmediate(trimmed)
    }

    private fun openExternalUrlImmediate(rawUrl: String) {
        val resolved = UrlUtils.resolveInput(rawUrl, settings.value.searchEngine)
        if (!ExternalLinkPolicy.isSupportedExternalScheme(resolved)) return
        val isFtp = LocalNetworkPolicy.isFtpUrl(resolved)
        val prepared = if (isFtp) {
            resolved
        } else {
            UrlUtils.stripTrackingParams(resolved)
        }

        val currentCluster = _clusterState.value
        val plan = ExternalLinkPolicy.decide(currentCluster, prepared)
        _activePanel.value = ActivePanel.None
        suggestionJob?.cancel()
        _suggestions.value = emptyList()
        _addressBar.value = AddressBarFocusPolicy.onLinkOpenedInNewTab(_addressBar.value)
        resetAddressBarScroll()

        when (plan) {
            is ExternalLinkPlan.ReuseExistingTab -> {
                switchToTab(plan.tabId, directionHint = 1)
            }
            is ExternalLinkPlan.ReuseBlankTab -> {
                val tab = currentCluster.tabs.firstOrNull { it.id == plan.tabId } ?: return
                if (isFtp) {
                    openFtpUrlInTab(tab.id, prepared, recordHistoryStep = false)
                } else {
                    clearFtpStateForTab(tab.id)
                    val targetUrl = UrlUtils.applyYoutubeMobilePreference(prepared, tab.desktopMode)
                    updateTab(tab.id) {
                        it.copy(
                            pendingUrl = targetUrl,
                            isLoading = true,
                            progress = 0,
                            hasCrashed = false
                        )
                    }
                    loadUrlWhenSettingsReady(tab.copy(pendingUrl = targetUrl), targetUrl, setActive = true)
                    persistNormalTabs()
                }
            }
            ExternalLinkPlan.OpenNewNormalTab -> {
                val newId = UUID.randomUUID().toString()
                val sourceNormalId = currentCluster.tabs
                    .firstOrNull { it.id == currentCluster.activeTabId && !it.isPrivate }?.id
                    ?: currentCluster.tabs.lastOrNull { !it.isPrivate }?.id
                val nextState = TabGroupManager.openLinkInNewTab(
                    state = currentCluster,
                    sourceTabId = sourceNormalId,
                    url = prepared,
                    isPrivate = false,
                    switchToTab = true,
                    newTabId = newId
                )
                _clusterState.value = nextState
                _addressBar.value = AddressBarFocusPolicy.onLinkOpenedInNewTab(_addressBar.value)
                val created = nextState.tabs.firstOrNull { it.id == newId }
                if (created != null) {
                    if (isFtp) {
                        openFtpUrlInTab(created.id, prepared, recordHistoryStep = false)
                    } else {
                        val targetUrl = UrlUtils.applyYoutubeMobilePreference(prepared, created.desktopMode)
                        updateTab(created.id) {
                            it.copy(pendingUrl = targetUrl, isLoading = true, progress = 0, hasCrashed = false)
                        }
                        loadUrlWhenSettingsReady(created.copy(pendingUrl = targetUrl), targetUrl, setActive = true)
                        persistNormalTabs()
                    }
                }
                showToast("Opened link in new tab")
            }
        }
    }

    private fun ftpOriginKey(parsed: ParsedFtpUrl): String =
        "${parsed.scheme.lowercase()}://${parsed.host.lowercase()}:${parsed.port}"

    private fun clearFtpStateForTab(tabId: String) {
        ftpLoadJobsByTab.remove(tabId)?.cancel()
        ftpHistoryBackStackByTab.remove(tabId)
        if (_ftpStatesByTab.value.containsKey(tabId)) {
            _ftpStatesByTab.value = _ftpStatesByTab.value - tabId
        }
    }

    fun openFtpUrlInTab(tabId: String, rawFtpUrl: String, recordHistoryStep: Boolean = false) {
        val parsedRaw = LocalNetworkPolicy.parseFtpUrl(rawFtpUrl)
        if (parsedRaw == null) {
            showToast("Invalid FTP address.")
            return
        }
        val cleanParsed = parsedRaw.copy(username = null, password = null)
        val redactedUrl = cleanParsed.toRedactedUrl()
        val originKey = ftpOriginKey(cleanParsed)

        // Close GeckoSession so Gecko doesn't stay active underneath the FTP browser
        sessionManager.closeSession(tabId)
        exitFullscreen { FullscreenStateMachine.onPageLoadStarted(it, tabId) }

        val prevFtp = _ftpStatesByTab.value[tabId]
        if (recordHistoryStep && prevFtp != null && prevFtp.parsedUrl.toRedactedUrl() != redactedUrl) {
            val stack = ftpHistoryBackStackByTab.getOrPut(tabId) { ArrayDeque() }
            stack.addLast(prevFtp.parsedUrl.toRedactedUrl())
        } else if (!recordHistoryStep) {
            ftpHistoryBackStackByTab.remove(tabId)
        }

        // If user typed embedded credentials on plain FTP, strip them from URL and require confirmation via login dialog with unencrypted warning.
        val needsUnencryptedPrompt = !parsedRaw.username.isNullOrBlank() && !parsedRaw.isFtps
        if (!parsedRaw.username.isNullOrBlank() && parsedRaw.isFtps) {
            ftpCredentialsByOrigin[originKey] = FtpCredentials(
                username = parsedRaw.username,
                password = parsedRaw.password.orEmpty()
            ) to true
        }

        val savedCreds = ftpCredentialsByOrigin[originKey]
        val canGoBack = !ftpHistoryBackStackByTab[tabId].isNullOrEmpty() ||
            LocalNetworkPolicy.parentPath(cleanParsed.path) != null

        suggestionJob?.cancel()
        _suggestions.value = emptyList()
        if (isActiveTab(tabId)) {
            _addressBar.value = AddressBarFocusPolicy.onNavigationCommitted(_addressBar.value, redactedUrl)
            resetAddressBarScroll()
        }

        updateTab(tabId) {
            it.copy(
                url = redactedUrl,
                title = "FTP • ${cleanParsed.host}",
                isLoading = !needsUnencryptedPrompt,
                progress = if (needsUnencryptedPrompt) 100 else 30,
                canGoBack = canGoBack,
                canGoForward = false,
                isSecure = cleanParsed.isFtps,
                securityState = if (needsUnencryptedPrompt) {
                    PageSecurityState.INSECURE_WARNING
                } else {
                    PageSecurityState.LOADING_NEUTRAL
                },
                hasCrashed = false,
                hasFirstPaint = true
            )
        }

        _ftpStatesByTab.value = _ftpStatesByTab.value + (
            tabId to FtpTabUiState(
                parsedUrl = cleanParsed,
                isLoading = !needsUnencryptedPrompt,
                entries = emptyList(),
                usedTls = cleanParsed.isFtps || (savedCreds?.second == true),
                hasExplicitCredentials = savedCreds != null,
                showLoginDialog = needsUnencryptedPrompt,
                prefillUsername = parsedRaw.username.orEmpty()
            )
        )

        persistNormalTabs()
        if (!needsUnencryptedPrompt) {
            loadFtpDirectory(tabId, cleanParsed, savedCreds?.first, savedCreds?.second ?: cleanParsed.isFtps)
        }
    }

    fun navigateFtpPath(path: String) {
        val tab = activeTab() ?: return
        val cur = _ftpStatesByTab.value[tab.id] ?: return
        val nextUrl = cur.parsedUrl.withPath(path).toRedactedUrl()
        openFtpUrlInTab(tab.id, nextUrl, recordHistoryStep = true)
    }

    fun navigateFtpParent() {
        val tab = activeTab() ?: return
        val cur = _ftpStatesByTab.value[tab.id] ?: return
        val parent = LocalNetworkPolicy.parentPath(cur.parsedUrl.path) ?: return
        val nextUrl = cur.parsedUrl.withPath(parent).toRedactedUrl()
        openFtpUrlInTab(tab.id, nextUrl, recordHistoryStep = true)
    }

    fun refreshFtpTab(tabId: String? = null) {
        val targetId = tabId ?: activeTab()?.id ?: return
        val cur = _ftpStatesByTab.value[targetId] ?: return
        val saved = ftpCredentialsByOrigin[ftpOriginKey(cur.parsedUrl)]
        loadFtpDirectory(targetId, cur.parsedUrl, saved?.first, saved?.second ?: cur.parsedUrl.isFtps)
    }

    fun openFtpLoginDialog() {
        val tabId = activeTab()?.id ?: return
        val cur = _ftpStatesByTab.value[tabId] ?: return
        _ftpStatesByTab.value = _ftpStatesByTab.value + (tabId to cur.copy(showLoginDialog = true))
    }

    fun dismissFtpLoginDialog() {
        val tabId = activeTab()?.id ?: return
        val cur = _ftpStatesByTab.value[tabId] ?: return
        _ftpStatesByTab.value = _ftpStatesByTab.value + (tabId to cur.copy(showLoginDialog = false))
    }

    fun submitFtpCredentials(username: String, password: String, useFtps: Boolean) {
        val tabId = activeTab()?.id ?: return
        val cur = _ftpStatesByTab.value[tabId] ?: return
        val effectiveUrl = if (useFtps && !cur.parsedUrl.isFtps) {
            cur.parsedUrl.copy(scheme = "ftps")
        } else if (!useFtps && cur.parsedUrl.isFtps) {
            cur.parsedUrl.copy(scheme = "ftp")
        } else {
            cur.parsedUrl
        }
        val originKey = ftpOriginKey(effectiveUrl)
        val isPrivateTab = currentTab(tabId)?.isPrivate == true
        val creds = if (username.isBlank()) {
            ftpCredentialsByOrigin.remove(originKey)
            privateFtpOrigins.remove(originKey)
            null
        } else {
            FtpCredentials(username, password).also {
                ftpCredentialsByOrigin[originKey] = it to useFtps
                if (isPrivateTab) {
                    privateFtpOrigins.add(originKey)
                }
            }
        }
        val redacted = effectiveUrl.toRedactedUrl()
        updateTab(tabId) { it.copy(url = redacted) }
        if (isActiveTab(tabId)) {
            _addressBar.value = AddressBarFocusPolicy.onNavigationCommitted(_addressBar.value, redacted)
        }
        _ftpStatesByTab.value = _ftpStatesByTab.value + (
            tabId to cur.copy(
                parsedUrl = effectiveUrl,
                showLoginDialog = false,
                hasExplicitCredentials = creds != null,
                errorKind = null,
                errorMessage = "",
                isLoading = true
            )
        )
        loadFtpDirectory(tabId, effectiveUrl, creds, useFtps)
    }

    fun downloadFtpEntry(entry: FtpEntry) {
        val tabId = activeTab()?.id ?: return
        val cur = _ftpStatesByTab.value[tabId] ?: return
        if (entry.isDirectory) {
            navigateFtpPath(entry.fullPath)
            return
        }
        val fileUrl = cur.parsedUrl.withPath(entry.fullPath)
        val saved = ftpCredentialsByOrigin[ftpOriginKey(cur.parsedUrl)]
        DownloadManagerEngine.startFtpDownload(
            context = app,
            repository = repository,
            parsedUrl = fileUrl,
            fileNameHint = entry.name,
            knownSizeBytes = entry.sizeBytes,
            credentials = saved?.first,
            preferExplicitTls = saved?.second ?: cur.usedTls,
            onDownloadStarted = ::showDownloadStartedNotice,
            onStatusMessage = ::showToast
        )
    }

    private fun loadFtpDirectory(
        tabId: String,
        parsed: ParsedFtpUrl,
        credentials: FtpCredentials?,
        preferTls: Boolean
    ) {
        ftpLoadJobsByTab.remove(tabId)?.cancel()
        val prev = _ftpStatesByTab.value[tabId]
        _ftpStatesByTab.value = _ftpStatesByTab.value + (
            tabId to (prev ?: FtpTabUiState(parsedUrl = parsed)).copy(
                parsedUrl = parsed,
                isLoading = true,
                errorKind = null,
                errorMessage = ""
            )
        )
        updateTab(tabId) {
            it.copy(
                isLoading = true,
                progress = 35,
                securityState = PageSecurityState.LOADING_NEUTRAL
            )
        }
        ftpLoadJobsByTab[tabId] = viewModelScope.launch {
            when (val outcome = FtpClientEngine.listDirectory(parsed, credentials, preferTls)) {
                is FtpListOutcome.Success -> {
                    val cleanUrl = outcome.url.toRedactedUrl()
                    val canGoBack = !ftpHistoryBackStackByTab[tabId].isNullOrEmpty() ||
                        LocalNetworkPolicy.parentPath(outcome.url.path) != null
                    _ftpStatesByTab.value = _ftpStatesByTab.value + (
                        tabId to FtpTabUiState(
                            parsedUrl = outcome.url,
                            isLoading = false,
                            entries = outcome.entries,
                            usedTls = outcome.usedTls,
                            supportsRestResume = outcome.supportsRestResume,
                            serverBanner = outcome.serverBanner,
                            hasExplicitCredentials = credentials != null,
                            showLoginDialog = false
                        )
                    )
                    updateTab(tabId) {
                        it.copy(
                            url = cleanUrl,
                            title = if (outcome.url.path == "/") {
                                "FTP • ${outcome.url.host}"
                            } else {
                                "${outcome.url.path.substringAfterLast('/')} • ${outcome.url.host}"
                            },
                            isLoading = false,
                            progress = 100,
                            canGoBack = canGoBack,
                            isSecure = outcome.usedTls,
                            securityState = if (outcome.usedTls) {
                                PageSecurityState.SECURE
                            } else {
                                PageSecurityState.INSECURE_WARNING
                            },
                            hasFirstPaint = true
                        )
                    }
                    if (!currentTab(tabId)?.isPrivate.let { it == true }) {
                        viewModelScope.launch(Dispatchers.IO) {
                            repository.recordHistory("FTP • ${outcome.url.host}", cleanUrl, isPrivate = false)
                        }
                    }
                }
                is FtpListOutcome.Failure -> {
                    val autoPrompt = outcome.kind == FtpErrorKind.LOGIN_REQUIRED ||
                        outcome.kind == FtpErrorKind.LOGIN_REJECTED
                    val cur = _ftpStatesByTab.value[tabId] ?: FtpTabUiState(parsedUrl = parsed)
                    _ftpStatesByTab.value = _ftpStatesByTab.value + (
                        tabId to cur.copy(
                            isLoading = false,
                            errorKind = outcome.kind,
                            errorMessage = outcome.message,
                            canRetryWithLogin = outcome.canRetryWithLogin,
                            showLoginDialog = autoPrompt
                        )
                    )
                    updateTab(tabId) {
                        it.copy(
                            isLoading = false,
                            progress = 100,
                            isSecure = false,
                            securityState = PageSecurityState.INSECURE_WARNING,
                            hasFirstPaint = true
                        )
                    }
                }
            }
        }
    }

    fun retryEngineAndReload() {
        val tab = activeTab() ?: return
        sessionManager.closeSession(tab.id)
        val rt = GeckoEngineManager.retryInitialization(app, settings.value)
        if (rt != null && tab.url.isNotBlank()) {
            sessionManager.loadUrl(tab, tab.url)
        }
    }

    fun openHomepageInActiveTab() {
        val tab = activeTab() ?: return
        exitFullscreen { FullscreenStateMachine.onPageLoadStarted(it, tab.id) }
        clearFtpStateForTab(tab.id)
        sessionManager.closeSession(tab.id)
        updateTab(tab.id) {
            it.copy(
                url = "",
                pendingUrl = null,
                title = if (it.isPrivate) "Private Tab" else "New Tab",
                isLoading = false,
                progress = 0,
                canGoBack = false,
                canGoForward = false,
                isSecure = false,
                securityState = PageSecurityState.LOADING_NEUTRAL,
                certificateInfo = null,
                hasMixedContentWarning = false,
                hasFirstPaint = false,
                blockedTrackersCount = 0,
                isPopupTab = false,
                openerTabId = null,
                hasPopupUserHistory = false
            )
        }
        trackerCountersByTab.remove(tab.id)
        _blockedPopupsByTab.value = _blockedPopupsByTab.value - tab.id
        if (_externalAppNotice.value?.tabId == tab.id) {
            _externalAppNotice.value = null
        }
        suggestionJob?.cancel()
        _suggestions.value = emptyList()
        _addressBar.value = AddressBarFocusPolicy.onHomepageShown()
        resetAddressBarScroll()
        persistNormalTabs()
    }

    fun openHomeInNewTab() {
        captureActiveThumbnail()
        val prevFsTabId = _fullscreenState.value.fullscreenTabId
        exitFullscreen { FullscreenStateMachine.onTabSwitched(it, null) }
        if (prevFsTabId != null) {
            SafeUtils.safeRun("Fullscreen") {
                sessionManager.getExistingSession(prevFsTabId)?.exitFullScreen()
            }
        }
        val isPrivate = activeTab()?.isPrivate == true
        val newId = UUID.randomUUID().toString()
        _tabSwitchDirection.value = 1
        _clusterState.value = TabGroupManager.openBlankTab(_clusterState.value, isPrivate, newId)
        suggestionJob?.cancel()
        _suggestions.value = emptyList()
        _addressBar.value = AddressBarFocusPolicy.onHomepageShown()
        resetAddressBarScroll()
        _activePanel.value = ActivePanel.None
        sessionManager.setActiveTab(newId)
        persistNormalTabs()
    }

    fun openNewBlankTabInGroup(groupId: String) {
        captureActiveThumbnail()
        val prevFsTabId = _fullscreenState.value.fullscreenTabId
        exitFullscreen { FullscreenStateMachine.onTabSwitched(it, null) }
        if (prevFsTabId != null) {
            SafeUtils.safeRun("Fullscreen") {
                sessionManager.getExistingSession(prevFsTabId)?.exitFullScreen()
            }
        }
        val newId = UUID.randomUUID().toString()
        _tabSwitchDirection.value = 1
        _clusterState.value = TabGroupManager.openBlankTabInGroup(_clusterState.value, groupId, newId)
        // Must NEVER popup keyboard or address bar when opening a tab in group strip
        suggestionJob?.cancel()
        _suggestions.value = emptyList()
        _addressBar.value = AddressBarFocusPolicy.onHomepageShown()
        resetAddressBarScroll()
        _activePanel.value = ActivePanel.None
        sessionManager.setActiveTab(newId)
        persistNormalTabs()
    }

    fun openExplicitNewBlankTab(isPrivate: Boolean) {
        captureActiveThumbnail()
        val prevFsTabId = _fullscreenState.value.fullscreenTabId
        exitFullscreen { FullscreenStateMachine.onTabSwitched(it, null) }
        if (prevFsTabId != null) {
            SafeUtils.safeRun("Fullscreen") {
                sessionManager.getExistingSession(prevFsTabId)?.exitFullScreen()
            }
        }
        val hadExistingPrivateTabs = _clusterState.value.tabs.any { it.isPrivate }
        val newId = UUID.randomUUID().toString()
        _tabSwitchDirection.value = 1
        _clusterState.value = TabGroupManager.openBlankTab(_clusterState.value, isPrivate, newId)
        if (isPrivate) {
            _privateSessionSearch.value = PrivateSessionPolicy.onPrivateSessionStarted(
                current = _privateSessionSearch.value,
                hadExistingPrivateTabs = hadExistingPrivateTabs,
                normalDefault = _settings.value.searchEngine
            )
        }
        suggestionJob?.cancel()
        _suggestions.value = emptyList()
        _addressBar.value = AddressBarFocusPolicy.onExplicitNewBlankTab(_addressBar.value)
        resetAddressBarScroll()
        _activePanel.value = ActivePanel.None
        sessionManager.setActiveTab(newId)
        persistNormalTabs()
    }

    fun switchToTab(tabId: String, directionHint: Int = 0) {
        if (tabId == _clusterState.value.activeTabId) {
            _activePanel.value = ActivePanel.None
            return
        }
        val departingTab = activeTab()
        if (departingTab != null && !departingTab.isHomepage && !departingTab.isFtpPage) {
            val fs = _fullscreenVideoState.value
            if (fs.tabId == departingTab.id && fs.hasActiveVideo) {
                sessionManager.saveVideoSnapshot(
                    tabId = departingTab.id,
                    url = departingTab.url,
                    positionSec = fs.currentTimeSec,
                    durationSec = fs.durationSec,
                    isPlaying = fs.isPlaying
                )
            }
        }
        captureActiveThumbnail()
        val currentIdx = _clusterState.value.tabs.indexOfFirst { it.id == _clusterState.value.activeTabId }
        val nextIdx = _clusterState.value.tabs.indexOfFirst { it.id == tabId }
        _tabSwitchDirection.value = when {
            directionHint != 0 -> directionHint
            currentIdx >= 0 && nextIdx >= 0 -> if (nextIdx > currentIdx) 1 else -1
            else -> 0
        }
        val prevFsTabId = _fullscreenState.value.fullscreenTabId
        exitFullscreen { FullscreenStateMachine.onTabSwitched(it, tabId) }
        if (prevFsTabId != null && prevFsTabId != tabId) {
            SafeUtils.safeRun("Fullscreen") {
                sessionManager.getExistingSession(prevFsTabId)?.exitFullScreen()
            }
        }
        _clusterState.value = TabGroupManager.markTabActive(_clusterState.value, tabId)
        _externalAppNotice.value = null
        val next = _clusterState.value.tabs.firstOrNull { it.id == tabId }
        suggestionJob?.cancel()
        _suggestions.value = emptyList()
        _addressBar.value = if (next == null || next.isHomepage) {
            AddressBarFocusPolicy.onHomepageShown()
        } else {
            AddressBarFocusPolicy.onNavigationCommitted(_addressBar.value, next.url)
        }
        resetAddressBarScroll()
        _fullscreenVideoState.value = FullscreenVideoState()
        _activePanel.value = ActivePanel.None
        _showFindBar.value = false
        sessionManager.setActiveTab(tabId)
        sessionManager.trimInactiveSessions(
            tabs = _clusterState.value.tabs,
            activeTabId = tabId,
            maxLive = com.example.core.TabSessionPoolPolicy.MAX_LIVE_NORMAL_SESSIONS
        )
        if (next != null && next.isFtpPage) {
            if (!_ftpStatesByTab.value.containsKey(next.id)) {
                openFtpUrlInTab(next.id, next.url, recordHistoryStep = false)
            }
        } else if (next != null && !next.isHomepage) {
            val hadPressureForTab = memoryPressureTabIds.remove(next.id)
            val snapshot = sessionManager.getVideoSnapshot(next.id)
            val recoveryAction = VideoRecoveryPolicy.decideOnTabActivated(
                sessionExists = sessionManager.getExistingSession(next.id) != null,
                sessionOpen = sessionManager.isSessionOpen(next.id),
                hasCrashedOrKilled = next.hasCrashed || sessionManager.isTabOsKilled(next.id),
                isHomepage = next.isHomepage,
                isFtpPage = next.isFtpPage,
                hadMemoryPressureSinceDeactivated = hadPressureForTab,
                hasMediaSnapshot = snapshot != null,
                recentAutoRestores = sessionManager.recentAutoRestores(next.id),
                nowMs = System.currentTimeMillis()
            )
            when (recoveryAction) {
                ResumeRecoveryAction.RECREATE_SESSION_AND_RESTORE -> {
                    if (sessionManager.getExistingSession(next.id) == null && snapshot == null) {
                        loadUrlWhenSettingsReady(next, next.url, setActive = true)
                    } else {
                        sessionManager.recreateAndRestoreTab(next, snapshot)
                        _surfaceRecoveryToken.value += 1
                    }
                }
                ResumeRecoveryAction.REBIND_SURFACE_AND_PROBE -> {
                    triggerSurfaceRebindAndProbe(next.id, snapshot)
                }
                ResumeRecoveryAction.NONE -> Unit
            }
        }
        persistNormalTabs()
    }

    fun swipeGroupTab(delta: Int): Boolean {
        val tab = activeTab() ?: return false
        val gid = tab.groupId ?: return false
        val members = _clusterState.value.tabs.filter { it.groupId == gid && it.isPrivate == tab.isPrivate }
        if (members.size <= 1) return false
        val curIdx = members.indexOfFirst { it.id == tab.id }
        val targetIdx = curIdx + delta
        if (targetIdx !in members.indices) return false
        switchToTab(members[targetIdx].id, directionHint = if (delta > 0) 1 else -1)
        return true
    }

    fun openLinkInNewTab(url: String, isPrivate: Boolean, switchTo: Boolean = false) {
        val hadExistingPrivateTabs = _clusterState.value.tabs.any { it.isPrivate }
        val sourceId = _clusterState.value.activeTabId
        val newId = UUID.randomUUID().toString()
        val nextState = TabGroupManager.openLinkInNewTab(
            state = _clusterState.value,
            sourceTabId = sourceId,
            url = url,
            isPrivate = isPrivate,
            switchToTab = switchTo,
            newTabId = newId
        )
        _clusterState.value = nextState
        if (isPrivate && switchTo) {
            _privateSessionSearch.value = PrivateSessionPolicy.onPrivateSessionStarted(
                current = _privateSessionSearch.value,
                hadExistingPrivateTabs = hadExistingPrivateTabs,
                normalDefault = _settings.value.searchEngine
            )
        }
        // Never popup address bar or keyboard when opening a link in a new tab.
        _addressBar.value = AddressBarFocusPolicy.onLinkOpenedInNewTab(_addressBar.value)
        val created = nextState.tabs.firstOrNull { it.id == newId }
        if (created != null) {
            loadUrlWhenSettingsReady(created, url, setActive = switchTo)
        }
        showToast(if (isPrivate) "Opened in private tab" else "Opened in new tab")
        persistNormalTabs()
    }

    fun openLinkInGroup(url: String) {
        val sourceId = _clusterState.value.activeTabId ?: return
        val newId = UUID.randomUUID().toString()
        val nextState = TabGroupManager.openLinkInGroup(
            state = _clusterState.value,
            sourceTabId = sourceId,
            url = url,
            switchToTab = false,
            newTabId = newId
        )
        _clusterState.value = nextState
        // Never popup address bar or keyboard when opening a link in a group tab.
        _addressBar.value = AddressBarFocusPolicy.onLinkOpenedInNewTab(_addressBar.value)
        val created = nextState.tabs.firstOrNull { it.id == newId }
        if (created != null) {
            loadUrlWhenSettingsReady(created, url, setActive = false)
        }
        showToast("Opened in group tab")
        persistNormalTabs()
    }

    fun openLinkInSpecificGroup(groupId: String, url: String) {
        val newId = UUID.randomUUID().toString()
        val nextState = TabGroupManager.openLinkInSpecificGroup(
            state = _clusterState.value,
            targetGroupId = groupId,
            url = url,
            newTabId = newId
        )
        _clusterState.value = nextState
        _addressBar.value = AddressBarFocusPolicy.onLinkOpenedInNewTab(_addressBar.value)
        val created = nextState.tabs.firstOrNull { it.id == newId }
        if (created != null) {
            loadUrlWhenSettingsReady(created, url, setActive = false)
        }
        showToast("Added to group")
        persistNormalTabs()
    }

    fun cycleCurrentGroupTab() {
        val currentId = _clusterState.value.activeTabId ?: return
        val next = TabGroupManager.cycleGroupTab(_clusterState.value, currentId)
        val nextId = next.activeTabId
        if (nextId != null && nextId != currentId) {
            switchToTab(nextId, directionHint = 1)
        }
    }

    fun removeTabFromGroup(tabId: String) {
        _clusterState.value = TabGroupManager.removeTabFromGroup(_clusterState.value, tabId)
        persistNormalTabs()
    }

    fun moveTabToGroup(tabId: String, targetGroupId: String) {
        _clusterState.value = TabGroupManager.moveTabToGroup(_clusterState.value, tabId, targetGroupId)
        persistNormalTabs()
    }

    fun reorderGroupTab(groupId: String, fromTabId: String, toTabId: String) {
        _clusterState.value = TabGroupManager.reorderTabInGroup(_clusterState.value, groupId, fromTabId, toTabId)
        persistNormalTabs()
    }

    fun renameGroup(groupId: String, newName: String) {
        _clusterState.value = TabGroupManager.renameGroup(_clusterState.value, groupId, newName)
        persistNormalTabs()
    }

    fun recolorGroup(groupId: String, color: GroupColor) {
        _clusterState.value = TabGroupManager.recolorGroup(_clusterState.value, groupId, color)
        persistNormalTabs()
    }

    fun toggleGroupCollapsed(groupId: String) {
        _clusterState.value = TabGroupManager.toggleGroupCollapsed(_clusterState.value, groupId)
        onConfigurationOrKeyboardChanged()
        persistNormalTabs()
    }

    fun ungroup(groupId: String) {
        _clusterState.value = TabGroupManager.ungroup(_clusterState.value, groupId)
        persistNormalTabs()
    }

    fun closeTab(tabId: String) {
        val prevActiveId = _clusterState.value.activeTabId
        val wasFullscreen = _fullscreenState.value.fullscreenTabId == tabId
        if (wasFullscreen) {
            explicitFullscreenExitRequested = true
            exitFullscreen { FullscreenStateMachine.onTabSwitched(it, null) }
            explicitFullscreenExitRequested = false
        }
        if (tabId == prevActiveId) {
            GeckoEngineManager.cancelCrossfade("tab_closed")
        }
        clearFtpStateForTab(tabId)
        GeckoEngineManager.clearTabVideoBufferCache(tabId)
        sessionManager.closeSession(tabId)
        trackerCountersByTab.remove(tabId)
        _blockedPopupsByTab.value = _blockedPopupsByTab.value - tabId
        if (_popupBlockedBanner.value?.tabId == tabId) {
            dismissPopupBlockedBanner()
        }
        if (_externalAppNotice.value?.tabId == tabId) {
            _externalAppNotice.value = null
        }
        var next = TabGroupManager.closeTab(_clusterState.value, tabId)
        if (next.tabs.none { it.isPrivate }) {
            cleanupAllPrivateSessionState()
        }
        if (next.tabs.isEmpty()) {
            val fresh = BrowserTab(id = UUID.randomUUID().toString())
            next = next.copy(tabs = listOf(fresh), activeTabId = fresh.id)
        }
        _clusterState.value = next
        if (next.activeTabId != prevActiveId || tabId == prevActiveId) {
            val active = next.tabs.firstOrNull { it.id == next.activeTabId }
            suggestionJob?.cancel()
            _suggestions.value = emptyList()
            _addressBar.value = if (active == null || active.isHomepage) {
                AddressBarFocusPolicy.onHomepageShown()
            } else {
                AddressBarFocusPolicy.onNavigationCommitted(_addressBar.value, active.url)
            }
            resetAddressBarScroll()
            _fullscreenVideoState.value = FullscreenVideoState()
            sessionManager.setActiveTab(next.activeTabId)
            if (active != null && !active.isHomepage && sessionManager.getExistingSession(active.id) == null) {
                loadUrlWhenSettingsReady(active, active.url, setActive = true)
            }
        }
        persistNormalTabs()
    }

    private fun cleanupAllPrivateSessionState() {
        sessionManager.clearPrivatePermissions()
        GeckoEngineManager.clearPrivateBrowsingData()
        privateFtpOrigins.forEach { origin -> ftpCredentialsByOrigin.remove(origin) }
        privateFtpOrigins.clear()
        _privateSessionSearch.value = PrivateSessionPolicy.onPrivateSessionEnded(_settings.value.searchEngine)
    }

    fun requestPrivateSearchEnginePicker() {
        _privateSessionSearch.value = PrivateSessionPolicy.onPickerRequested(_privateSessionSearch.value)
    }

    fun selectPrivateSearchEngine(engine: SearchEngine) {
        val next = PrivateSessionPolicy.onEngineSelected(_privateSessionSearch.value, engine)
        _privateSessionSearch.value = next
        showToast("Private session: ${PrivateSessionPolicy.labelFor(engine)}")
    }

    fun dismissPrivateSearchEnginePicker() {
        _privateSessionSearch.value = PrivateSessionPolicy.onPickerDismissed(_privateSessionSearch.value)
    }

    fun dismissCacheOptimiseCard() {
        _cacheOptimizeState.value = _cacheOptimizeState.value.copy(dismissedForLaunch = true)
    }

    fun dismissCacheOptimiseScreen() {
        _cacheOptimizeState.value = _cacheOptimizeState.value.copy(screenVisible = false, phase = CacheOptimizePhase.IDLE)
    }

    fun startCacheOptimise() {
        if (_cacheOptimizeState.value.phase == CacheOptimizePhase.CLEANING ||
            _cacheOptimizeState.value.phase == CacheOptimizePhase.SCANNING
        ) return
        _cacheOptimizeState.value = _cacheOptimizeState.value.copy(
            screenVisible = true,
            phase = CacheOptimizePhase.SCANNING,
            progress = 0.08f,
            statusText = "Scanning temporary cache..."
        )
        viewModelScope.launch {
            val freed = CacheOptimizer.cleanUnnecessaryCacheAnimated(app) { progress, status ->
                _cacheOptimizeState.value = _cacheOptimizeState.value.copy(
                    phase = if (progress < 0.25f) CacheOptimizePhase.SCANNING else CacheOptimizePhase.CLEANING,
                    progress = progress,
                    statusText = status
                )
            }
            val remaining = CacheOptimizer.measureUnnecessaryCacheBytes(app)
            _cacheOptimizeState.value = _cacheOptimizeState.value.copy(
                measuredCacheBytes = remaining,
                lastFreedBytes = freed,
                phase = CacheOptimizePhase.DONE,
                progress = 1f,
                statusText = "Freed ${CacheOptimizePolicy.formatBytesCompact(freed)}",
                dismissedForLaunch = true
            )
        }
    }

    fun cleanCacheOnExitNonBlocking() {
        exitCleanupScope.launch {
            CacheOptimizer.cleanUnnecessaryCacheOnExit(app)
        }
    }

    fun closeOtherTabs(keepTabId: String) {
        val keep = _clusterState.value.tabs.firstOrNull { it.id == keepTabId } ?: return
        val toClose = _clusterState.value.tabs.filter {
            it.id != keepTabId && it.isPrivate == keep.isPrivate && !it.isPinned
        }
        toClose.forEach {
            clearFtpStateForTab(it.id)
            GeckoEngineManager.clearTabVideoBufferCache(it.id)
            sessionManager.closeSession(it.id)
            trackerCountersByTab.remove(it.id)
        }
        val next = TabGroupManager.closeOtherTabs(_clusterState.value, keepTabId)
        if (next.tabs.none { it.isPrivate }) {
            cleanupAllPrivateSessionState()
        }
        val remainingIds = next.tabs.map { it.id }.toSet()
        _blockedPopupsByTab.value = _blockedPopupsByTab.value.filterKeys { it in remainingIds }
        _clusterState.value = next
        val active = next.tabs.firstOrNull { it.id == next.activeTabId }
        suggestionJob?.cancel()
        _suggestions.value = emptyList()
        _addressBar.value = if (active == null || active.isHomepage) {
            AddressBarFocusPolicy.onHomepageShown()
        } else {
            AddressBarFocusPolicy.onNavigationCommitted(_addressBar.value, active.url)
        }
        sessionManager.setActiveTab(keepTabId)
        persistNormalTabs()
    }

    fun togglePinTab(tabId: String) {
        _clusterState.value = TabGroupManager.togglePin(_clusterState.value, tabId)
        persistNormalTabs()
    }

    fun duplicateTab(tabId: String) {
        val newId = UUID.randomUUID().toString()
        val next = TabGroupManager.duplicateTab(_clusterState.value, tabId, newId)
        _clusterState.value = next
        val copy = next.tabs.firstOrNull { it.id == newId }
        suggestionJob?.cancel()
        _suggestions.value = emptyList()
        _addressBar.value = if (copy == null || copy.isHomepage) {
            AddressBarFocusPolicy.onHomepageShown()
        } else {
            AddressBarFocusPolicy.onNavigationCommitted(_addressBar.value, copy.url)
        }
        if (copy != null && !copy.isHomepage) {
            loadUrlWhenSettingsReady(copy, copy.url, setActive = true)
        } else {
            sessionManager.setActiveTab(newId)
        }
        persistNormalTabs()
    }

    // Address bar focus & editing actions
    fun onTapAddressBar() {
        val rawUrl = activeTab()?.takeIf { it.hasCommittedPage }?.url.orEmpty()
        val safeUrl = UrlUtils.stripUserinfo(rawUrl)
        _addressBar.value = AddressBarFocusPolicy.onTapAddressBar(_addressBar.value, activeTabUrl = safeUrl)
    }

    fun onAddressSelectionApplied() {
        _addressBar.value = AddressBarFocusPolicy.onSelectionApplied(_addressBar.value)
    }

    fun onAddressTextChanged(newText: String) {
        if (!_addressBar.value.isEditing) return
        _addressBar.value = AddressBarFocusPolicy.onUserTextChanged(_addressBar.value, newText)
        suggestionJob?.cancel()
        if (newText.isBlank()) {
            _suggestions.value = emptyList()
            return
        }
        suggestionJob = viewModelScope.launch {
            delay(130L)
            val results = repository.searchSuggestions(newText)
            if (_addressBar.value.isEditing && _addressBar.value.editingText == newText) {
                _suggestions.value = results
            }
        }
    }

    fun dismissAddressEditing() {
        suggestionJob?.cancel()
        _suggestions.value = emptyList()
        val tabUrl = activeTab()?.takeIf { !it.isHomepage }?.url.orEmpty()
        _addressBar.value = if (tabUrl.isBlank()) {
            AddressBarFocusPolicy.onHomepageShown()
        } else {
            AddressBarFocusPolicy.onNavigationCommitted(_addressBar.value, tabUrl)
        }
    }

    // Navigation & Page controls
    fun goBack(): Boolean {
        if (_fullscreenState.value.isFullscreen) {
            if (fullscreenOverlayOpen) {
                // Close only the in-player settings overlay/menu and stay in fullscreen.
                GeckoEngineManager.closePlayerOverlay()
                fullscreenOverlayOpen = false
                return true
            }
            explicitFullscreenExitRequested = true
            exitFullscreen { FullscreenStateMachine.onBackPressed(it) }
            sessionManager.getExistingSession(_clusterState.value.activeTabId.orEmpty())?.exitFullScreen()
            explicitFullscreenExitRequested = false
            return true
        }
        if (_showFindBar.value) {
            closeFindBar()
            return true
        }
        if (_addressBar.value.isEditing) {
            dismissAddressEditing()
            return true
        }
        when (_activePanel.value) {
            ActivePanel.None -> Unit
            ActivePanel.About, ActivePanel.Tips -> {
                _activePanel.value = ActivePanel.Settings
                return true
            }
            else -> {
                _activePanel.value = ActivePanel.None
                return true
            }
        }
        val tab = activeTab() ?: return false
        if (tab.isPopupTab) {
            if (!tab.isHomepage && tab.canGoBack && tab.hasPopupUserHistory) {
                sessionManager.goBack(tab.id)
                return true
            }
            if (_clusterState.value.tabs.size > 1) {
                closeTab(tab.id)
                return true
            }
        }
        val (afterBackScroll, consumedByBarReveal) = AddressBarScrollPolicy.onBackPressed(
            current = addressBarScrollState,
            isHomepage = tab.isHomepage,
            isFullscreen = _fullscreenState.value.isFullscreen
        )
        if (consumedByBarReveal) {
            applyAddressBarScrollState(afterBackScroll)
            return true
        }
        if (tab.isFtpPage) {
            val stack = ftpHistoryBackStackByTab[tab.id]
            val prevUrl = if (!stack.isNullOrEmpty()) stack.removeLast() else null
            if (prevUrl != null) {
                openFtpUrlInTab(tab.id, prevUrl, recordHistoryStep = false)
                return true
            }
            val curFtp = _ftpStatesByTab.value[tab.id]
            val parent = curFtp?.let { LocalNetworkPolicy.parentPath(it.parsedUrl.path) }
            if (parent != null) {
                openFtpUrlInTab(tab.id, curFtp.parsedUrl.withPath(parent).toRedactedUrl(), recordHistoryStep = false)
                return true
            }
            openHomepageInActiveTab()
            return true
        }
        if (!tab.isHomepage) {
            if (tab.canGoBack) {
                sessionManager.goBack(tab.id)
            } else {
                openHomepageInActiveTab()
            }
            return true
        }
        return false
    }

    fun goForward() {
        activeTab()?.let { if (!it.isFtpPage) sessionManager.goForward(it.id) }
    }

    fun reloadOrStop() {
        val tab = activeTab() ?: return
        if (tab.isFtpPage) {
            refreshFtpTab(tab.id)
            return
        }
        if (tab.isLoading) sessionManager.stop(tab.id) else sessionManager.reload(tab.id)
    }

    fun toggleDesktopMode() {
        val tab = activeTab() ?: return
        val next = !tab.desktopMode
        updateTab(tab.id) { it.copy(desktopMode = next) }
        sessionManager.setDesktopMode(tab, next)
        persistNormalTabs()
    }

    fun toggleBookmarkForCurrent() {
        val tab = activeTab() ?: return
        if (tab.isHomepage) return
        viewModelScope.launch {
            val added = repository.toggleBookmark(tab.title, tab.url)
            showToast(if (added) "Bookmark saved" else "Bookmark removed")
        }
    }

    fun toggleReaderMode() {
        if (_readerArticle.value != null) {
            _readerArticle.value = null
            return
        }
        val tab = activeTab()
        if (tab == null || tab.isHomepage || tab.isFtpPage) {
            showToast("Open a web page first to use Reader Mode.")
            return
        }
        val triggered = GeckoEngineManager.triggerReaderModeOnActiveSession()
        if (!triggered) {
            showToast("Reader Mode is not ready yet. Please wait for the page to load.")
        }
    }

    fun updateReaderPrefs(prefs: ReaderAppearancePrefs) {
        _readerPrefs.value = prefs.copy(fontSizeSp = prefs.fontSizeSp.coerceIn(14f, 26f))
    }

    fun closeReaderMode() {
        _readerArticle.value = null
    }

    fun openFindBar() {
        _showFindBar.value = true
    }

    fun updateFindQuery(query: String) {
        _findQuery.value = query
        activeTab()?.let { sessionManager.findInPage(it.id, query, forward = true) }
    }

    fun findNext(forward: Boolean) {
        val q = _findQuery.value
        if (q.isNotBlank()) {
            activeTab()?.let { sessionManager.findInPage(it.id, q, forward = forward) }
        }
    }

    fun closeFindBar() {
        _showFindBar.value = false
        _findQuery.value = ""
        activeTab()?.let { sessionManager.clearFindInPage(it.id) }
    }

    fun saveCurrentPageAsPdf() {
        val tab = activeTab() ?: return
        sessionManager.saveAsPdf(tab)
    }

    fun translateCurrentPage() {
        startPageTranslation(_translatorState.value.targetLangCode.ifBlank { "en" })
    }

    fun startPageTranslation(targetLang: String = _translatorState.value.targetLangCode.ifBlank { "en" }) {
        val tab = activeTab() ?: return
        if (tab.isHomepage || tab.isFtpPage) {
            showToast("Open a web page first to translate it.")
            return
        }
        translateJob?.cancel()
        val prevState = _translatorState.value
        val needsReset = prevState.isShowingTranslated && prevState.targetLangCode != targetLang
        val nextReqId = ++translateRequestCounter
        _translatorState.value = WebTranslatorState(
            isVisible = true,
            isTranslating = true,
            isShowingTranslated = false,
            targetLangCode = targetLang,
            detectedSourceLangCode = if (needsReset) prevState.detectedSourceLangCode else "",
            progressFraction = 0.08f,
            errorMessage = null,
            requestId = nextReqId
        )
        val sent = GeckoEngineManager.sendExtractTranslateNodes(nextReqId, reset = needsReset)
        if (!sent) {
            _translatorState.value = _translatorState.value.copy(
                isTranslating = false,
                errorMessage = "Page translator is not ready yet. Tap Retry."
            )
        }
    }

    fun toggleTranslationOriginal() {
        val cur = _translatorState.value
        if (!cur.isVisible) return
        if (cur.isShowingTranslated) {
            translateJob?.cancel()
            GeckoEngineManager.sendRestoreOriginalNodes()
            _translatorState.value = cur.copy(
                isTranslating = false,
                isShowingTranslated = false,
                errorMessage = null
            )
        } else {
            startPageTranslation(cur.targetLangCode)
        }
    }

    fun retryTranslation() {
        val target = _translatorState.value.targetLangCode.ifBlank { "en" }
        startPageTranslation(target)
    }

    fun closeTranslator(restoreDom: Boolean = true) {
        translateJob?.cancel()
        translateJob = null
        translateRequestCounter++
        if (restoreDom && _translatorState.value.isShowingTranslated) {
            GeckoEngineManager.sendRestoreOriginalNodes()
        }
        _translatorState.value = WebTranslatorState(
            targetLangCode = _translatorState.value.targetLangCode.ifBlank { "en" }
        )
    }

    fun copyToClipboard(text: String, label: String = "Link") {
        SafeUtils.safeRun("Clipboard") {
            val cm = app.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return@safeRun
            cm.setPrimaryClip(ClipData.newPlainText(label, text))
            showToast("$label copied")
        }
    }

    fun shareUrl(url: String, title: String? = null) {
        SafeUtils.safeRun("Share") {
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, url)
                if (!title.isNullOrBlank()) putExtra(Intent.EXTRA_SUBJECT, title)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            val chooser = Intent.createChooser(intent, "Share link").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            app.startActivity(chooser)
        }
    }

    fun showDownloadStartedNotice(downloadId: Long, fileName: String) {
        val notice = DownloadStartedNotice(
            downloadId = downloadId,
            fileName = fileName,
            shownAtMs = System.currentTimeMillis()
        )
        _downloadStartedNotice.value = notice
        downloadNoticeDismissJob?.cancel()
        downloadNoticeDismissJob = viewModelScope.launch {
            delay(NoticeTimingPolicy.DOWNLOAD_STARTED_AUTO_DISMISS_MS)
            if (_downloadStartedNotice.value?.shownAtMs == notice.shownAtMs) {
                _downloadStartedNotice.value = null
            }
        }
    }

    fun dismissDownloadStartedNotice() {
        downloadNoticeDismissJob?.cancel()
        _downloadStartedNotice.value = null
    }

    fun dismissPopupBlockedBanner() {
        popupBannerDismissJob?.cancel()
        _popupBlockedBanner.value = null
    }

    fun openDownloadsAt(downloadId: Long? = null) {
        dismissDownloadStartedNotice()
        _activePanel.value = ActivePanel.Downloads(focusDownloadId = downloadId)
    }

    fun openDownloadSourceLink(url: String) {
        if (url.isBlank()) return
        _activePanel.value = ActivePanel.None
        openUrlInActiveTab(url)
    }

    fun downloadDirectLink(url: String) {
        val referer = activeTab()?.takeIf { !it.isHomepage }?.url.orEmpty()
        DownloadManagerEngine.startUrlDownload(
            context = app,
            repository = repository,
            request = DownloadRequestMeta(
                url = url,
                referer = referer,
                userAgent = GeckoEngineManager.getDefaultMobileUserAgent()
            ),
            onDownloadStarted = ::showDownloadStartedNotice,
            onStatusMessage = ::showToast
        )
    }

    fun pauseDownload(downloadId: Long) {
        DownloadManagerEngine.pause(app, repository, downloadId)
    }

    fun resumeDownload(downloadId: Long) {
        DownloadManagerEngine.resume(app, repository, downloadId, ::showToast)
    }

    fun cancelDownload(downloadId: Long) {
        DownloadManagerEngine.cancel(app, repository, downloadId)
    }

    fun retryDownload(downloadId: Long) {
        DownloadManagerEngine.retry(app, repository, downloadId, ::showToast)
    }

    fun deleteDownload(downloadId: Long) {
        DownloadManagerEngine.deleteAndCleanup(app, repository, downloadId)
    }

    fun clearDownloads() {
        DownloadManagerEngine.clearAllAndCleanup(app, repository)
    }

    // Panels & Shortcuts
    fun setActivePanel(panel: ActivePanel) {
        if (panel != ActivePanel.None && _fullscreenState.value.isFullscreen) {
            val prevFsTabId = _fullscreenState.value.fullscreenTabId
            explicitFullscreenExitRequested = true
            exitFullscreen { FullscreenStateMachine.onExitButton(it) }
            if (prevFsTabId != null) {
                SafeUtils.safeRun("Fullscreen") {
                    sessionManager.getExistingSession(prevFsTabId)?.exitFullScreen()
                }
            }
            explicitFullscreenExitRequested = false
        }
        if (panel is ActivePanel.TabSwitcher) {
            captureActiveThumbnail()
        }
        if (panel is ActivePanel.Downloads) {
            dismissDownloadStartedNotice()
        }
        _activePanel.value = panel
    }

    fun openSettingsDeepLink(deepLink: SettingsDeepLink) {
        _pendingSettingsDeepLink.value = deepLink
        setActivePanel(ActivePanel.Settings)
    }

    fun consumeSettingsDeepLink() {
        _pendingSettingsDeepLink.value = null
    }

    fun saveLastSeenTipIndex(index: Int) {
        viewModelScope.launch {
            settingsStore.setLastSeenTipIndex(index)
        }
    }

    fun addShortcut(title: String, url: String) {
        val resolved = UrlUtils.resolveInput(url, settings.value.searchEngine)
        if (resolved.isBlank()) return
        viewModelScope.launch { repository.addShortcut(title, resolved) }
    }

    fun updateShortcut(shortcut: ShortcutEntity) {
        viewModelScope.launch { repository.updateShortcut(shortcut) }
    }

    fun deleteShortcut(id: Long) {
        viewModelScope.launch { repository.deleteShortcut(id) }
    }

    fun setRememberedSitePermission(host: String, typeName: String, granted: Boolean) {
        val type = runCatching { SitePermissionType.valueOf(typeName) }.getOrNull() ?: return
        viewModelScope.launch(Dispatchers.IO) {
            repository.setSitePermission(host, type, granted, isPrivate = false)
        }
    }

    fun deleteRememberedSitePermission(host: String, typeName: String) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.deleteSitePermission(host, typeName)
        }
    }

    fun clearAllRememberedSitePermissions() {
        viewModelScope.launch(Dispatchers.IO) {
            repository.clearAllSitePermissions()
        }
    }

    fun upsertSiteControl(
        rawHostOrUrl: String,
        cookiesAllowed: Boolean,
        trackingPolicy: SiteTrackingPolicy,
        desktopMode: Boolean
    ) {
        val canonical = GoogleDomainPolicy.canonicalControlHost(rawHostOrUrl)
        if (canonical.isBlank()) return
        val safePolicy = if (GoogleDomainPolicy.isYoutubeHost(canonical)) {
            SiteTrackingPolicy.STRICT
        } else {
            trackingPolicy
        }
        viewModelScope.launch {
            repository.upsertSiteControl(canonical, cookiesAllowed, safePolicy, desktopMode)
            if (!cookiesAllowed) {
                GeckoEngineManager.clearCookiesForHost(canonical)
            }
            val updatedTabs = _clusterState.value.tabs.map { tab ->
                if (!tab.isHomepage && GoogleDomainPolicy.canonicalControlHost(tab.url) == canonical) {
                    tab.copy(desktopMode = desktopMode)
                } else {
                    tab
                }
            }
            _clusterState.value = _clusterState.value.copy(tabs = updatedTabs)
            delay(40L)
            sessionManager.refreshPolicyForHost(canonical, reloadMatching = true)
            persistNormalTabs()
        }
    }

    fun deleteSiteControl(host: String) {
        val canonical = GoogleDomainPolicy.canonicalControlHost(host)
        if (canonical.isBlank() || canonical == "google.com") return
        viewModelScope.launch {
            repository.deleteSiteControl(canonical)
            delay(40L)
            sessionManager.refreshPolicyForHost(canonical, reloadMatching = true)
        }
    }

    // Settings updates (optimistic state update so UI and theme respond immediately without flicker/restart)
    fun setSearchEngine(engine: SearchEngine) {
        _settings.value = _settings.value.copy(searchEngine = engine)
        viewModelScope.launch { settingsStore.setSearchEngine(engine) }
    }

    fun setPrivacyLevel(level: PrivacyLevel) {
        _settings.value = _settings.value.copy(privacyLevel = level)
        viewModelScope.launch { settingsStore.setPrivacyLevel(level) }
    }

    fun setWebRtcEnabled(enabled: Boolean) {
        _settings.value = _settings.value.copy(webRtcEnabled = enabled)
        viewModelScope.launch { settingsStore.setWebRtcEnabled(enabled) }
    }

    fun setDohProvider(provider: DohProvider, customUri: String? = null) {
        _settings.value = _settings.value.copy(
            dohProvider = provider,
            customDohUri = customUri ?: _settings.value.customDohUri
        )
        viewModelScope.launch { settingsStore.setDohProvider(provider, customUri) }
    }

    fun setHttpsOnlyEnabled(enabled: Boolean) {
        _settings.value = _settings.value.copy(httpsOnlyEnabled = enabled)
        viewModelScope.launch { settingsStore.setHttpsOnlyEnabled(enabled) }
    }

    fun setThemeMode(mode: LumaThemeMode) {
        val next = _settings.value.copy(themeMode = mode)
        _settings.value = next
        GeckoEngineManager.applySettingsLive(next)
        viewModelScope.launch { settingsStore.setThemeMode(mode) }
    }

    fun setForceDarkDisabledForSite(urlOrHost: String, disabled: Boolean) {
        setSiteDarkMode(
            urlOrHost = urlOrHost,
            mode = if (disabled) SiteDarkMode.OFF else SiteDarkMode.AUTO
        )
    }

    fun setSiteDarkMode(urlOrHost: String, mode: SiteDarkMode) {
        val host = DarkWebsitePolicy.canonicalHostKey(urlOrHost)
        if (host.isBlank()) return
        val current = _settings.value
        val updatedModes = DarkWebsitePolicy.withSiteDarkMode(current.siteDarkModes, host, mode)
        val updatedDisabled = DarkWebsitePolicy.withHostForceDarkDisabled(
            current.forceDarkDisabledHosts,
            host,
            mode == SiteDarkMode.OFF
        )
        val updatedLearned = DarkWebsitePolicy.withLearnedFallbackHost(
            current.learnedDarkFallbackHosts,
            host,
            add = false
        )
        val next = current.copy(
            siteDarkModes = updatedModes,
            forceDarkDisabledHosts = updatedDisabled,
            learnedDarkFallbackHosts = updatedLearned
        )
        _settings.value = next
        GeckoEngineManager.applySettingsLive(next)
        viewModelScope.launch { settingsStore.setSiteDarkMode(host, mode) }
        showToast("Dark mode for $host: ${mode.label}")
    }

    fun setTextZoom(percent: Int) {
        val clamped = percent.coerceIn(50, 150)
        val next = _settings.value.copy(defaultTextZoomPercent = clamped)
        _settings.value = next
        GeckoEngineManager.applySettingsLive(next)
        viewModelScope.launch { settingsStore.setDefaultTextZoom(clamped) }
    }

    fun setBlockPopupsEnabled(enabled: Boolean) {
        _settings.value = _settings.value.copy(blockPopupsEnabled = enabled)
        viewModelScope.launch { settingsStore.setBlockPopupsEnabled(enabled) }
    }

    fun setEntryUpdatePromptsEnabled(enabled: Boolean) {
        _settings.value = _settings.value.copy(entryUpdatePromptsEnabled = enabled)
        viewModelScope.launch { settingsStore.setEntryUpdatePromptsEnabled(enabled) }
        if (!enabled) {
            _entryUpdatePromptRelease.value = null
        }
    }

    fun setConfirmBeforeExit(enabled: Boolean) {
        _settings.value = _settings.value.copy(confirmBeforeExit = enabled)
        viewModelScope.launch { settingsStore.setConfirmBeforeExit(enabled) }
    }

    fun setPreferMaxAudioQuality(enabled: Boolean) {
        val next = _settings.value.copy(preferMaxAudioQuality = enabled)
        _settings.value = next
        viewModelScope.launch { settingsStore.setPreferMaxAudioQuality(enabled) }
    }

    fun setAudioEqEnabled(enabled: Boolean) {
        val next = _settings.value.copy(audioEqEnabled = enabled)
        _settings.value = next
        com.example.media.AudioOutputController.applySettings(app, next)
        viewModelScope.launch { settingsStore.setAudioEqEnabled(enabled) }
    }

    fun setAudioEqPreset(preset: AudioEqPreset) {
        val bands = if (preset == AudioEqPreset.CUSTOM) _settings.value.audioEqBandLevelsDb else preset.bandLevelsDb
        val next = _settings.value.copy(audioEqPreset = preset, audioEqBandLevelsDb = bands)
        _settings.value = next
        com.example.media.AudioOutputController.applySettings(app, next)
        viewModelScope.launch { settingsStore.setAudioEqPreset(preset) }
    }

    fun setAudioEqBandLevel(index: Int, db: Int) {
        val current = AudioQualityPolicy.normalizeBands(_settings.value.audioEqBandLevelsDb).toMutableList()
        if (index !in current.indices) return
        current[index] = AudioQualityPolicy.clampBandDb(db)
        val inferred = AudioQualityPolicy.inferPresetForBands(current)
        val next = _settings.value.copy(audioEqBandLevelsDb = current, audioEqPreset = inferred)
        _settings.value = next
        com.example.media.AudioOutputController.applySettings(app, next)
        viewModelScope.launch { settingsStore.setAudioEqBands(current) }
    }

    fun setAudioLoudnessEnabled(enabled: Boolean) {
        val next = _settings.value.copy(audioLoudnessEnabled = enabled)
        _settings.value = next
        com.example.media.AudioOutputController.applySettings(app, next)
        viewModelScope.launch { settingsStore.setAudioLoudnessEnabled(enabled) }
    }

    fun setAudioLoudnessGainMb(mb: Int) {
        val clamped = AudioQualityPolicy.clampLoudnessMb(mb)
        val next = _settings.value.copy(audioLoudnessGainMb = clamped)
        _settings.value = next
        com.example.media.AudioOutputController.applySettings(app, next)
        viewModelScope.launch { settingsStore.setAudioLoudnessGainMb(clamped) }
    }

    fun setSpatialAudioEnabled(enabled: Boolean) {
        val supported = com.example.media.AudioOutputController.capabilities.value.spatialSupported
        val effective = enabled && supported
        val next = _settings.value.copy(spatialAudioEnabled = effective)
        _settings.value = next
        viewModelScope.launch { settingsStore.setSpatialAudioEnabled(effective) }
    }

    fun setAodAudioVisualEnabled(enabled: Boolean) {
        val next = _settings.value.copy(aodAudioVisualEnabled = enabled)
        _settings.value = next
        com.example.media.MediaPlaybackBridge.aodVfxEnabled = enabled
        viewModelScope.launch { settingsStore.setAodAudioVisualEnabled(enabled) }
    }

    fun setLockScreenVfxEnabled(enabled: Boolean) {
        val next = _settings.value.copy(lockScreenVfxEnabled = enabled)
        _settings.value = next
        com.example.media.MediaPlaybackBridge.lockScreenVfxEnabled = enabled
        viewModelScope.launch { settingsStore.setLockScreenVfxEnabled(enabled) }
    }

    fun setEnhancedVideoPlayerEnabled(enabled: Boolean) {
        val next = _settings.value.copy(enhancedVideoPlayerEnabled = enabled)
        _settings.value = next
        viewModelScope.launch { settingsStore.setEnhancedVideoPlayerEnabled(enabled) }
    }

    fun resetThemeDefaults() {
        val next = _settings.value.copy(
            themeMode = LumaThemeMode.NEBULA,
            siteDarkModes = emptyMap(),
            forceDarkDisabledHosts = emptySet(),
            defaultTextZoomPercent = 100
        )
        _settings.value = next
        GeckoEngineManager.applySettingsLive(next)
        viewModelScope.launch { settingsStore.resetThemeDefaults() }
        showToast("Theme reset to Nebula")
    }

    fun setBackgroundPlayEnabled(enabled: Boolean) {
        val next = _settings.value.copy(backgroundPlayEnabled = enabled)
        _settings.value = next
        com.example.media.MediaPlaybackBridge.backgroundPlayEnabled = enabled
        GeckoEngineManager.applySettingsLive(next)
        if (!enabled) {
            GeckoEngineManager.cancelCrossfade("background_play_disabled")
        }
        viewModelScope.launch { settingsStore.setBackgroundPlayEnabled(enabled) }
    }

    fun setBackgroundCrossfadeEnabled(enabled: Boolean) {
        val next = _settings.value.copy(backgroundCrossfadeEnabled = enabled)
        _settings.value = next
        GeckoEngineManager.applySettingsLive(next)
        if (!enabled) {
            GeckoEngineManager.cancelCrossfade("crossfade_disabled")
        }
        viewModelScope.launch { settingsStore.setBackgroundCrossfadeEnabled(enabled) }
    }

    fun setBackgroundCrossfadeSeconds(seconds: Int) {
        val clamped = seconds.coerceIn(CrossfadeConfig.MIN_LEAD_SECONDS, CrossfadeConfig.MAX_LEAD_SECONDS)
        val next = _settings.value.copy(backgroundCrossfadeSeconds = clamped)
        _settings.value = next
        GeckoEngineManager.applySettingsLive(next)
        viewModelScope.launch { settingsStore.setBackgroundCrossfadeSeconds(clamped) }
    }

    fun setPermissionDefault(type: SitePermissionType, mode: PermissionDefaultMode) {
        _settings.value = when (type) {
            SitePermissionType.LOCATION -> _settings.value.copy(locationPermissionDefault = mode)
            SitePermissionType.CAMERA -> _settings.value.copy(cameraPermissionDefault = mode)
            SitePermissionType.MICROPHONE -> _settings.value.copy(microphonePermissionDefault = mode)
            SitePermissionType.NOTIFICATIONS -> _settings.value.copy(notificationsPermissionDefault = mode)
        }
        viewModelScope.launch { settingsStore.setPermissionDefault(type, mode) }
    }

    fun allowPopupsForSite(rawHostOrUrl: String) {
        val host = PopupBlockerPolicy.canonicalSiteHost(rawHostOrUrl)
        if (host.isBlank()) return
        viewModelScope.launch {
            settingsStore.allowPopupsForSite(host)
            showToast("Popups allowed for $host")
        }
    }

    fun disallowPopupsForSite(rawHostOrUrl: String) {
        val host = PopupBlockerPolicy.canonicalSiteHost(rawHostOrUrl)
        if (host.isBlank()) return
        viewModelScope.launch {
            settingsStore.disallowPopupsForSite(host)
            showToast("Popups blocked for $host")
        }
    }

    fun dismissExternalAppNotice() {
        _externalAppNotice.value = null
    }

    fun allowExternalAppOnce() {
        val notice = _externalAppNotice.value ?: return
        _externalAppNotice.value = null
        val tab = currentTab(notice.tabId) ?: activeTab() ?: return
        sessionManager.allowExternalUriOnce(tab, notice.targetUri)
    }

    fun openBlockedPopupOnce(url: String) {
        val active = activeTab() ?: return
        val clean = url.trim()
        if (clean.isBlank()) return
        if (UrlUtils.isExternalScheme(clean)) {
            sessionManager.allowExternalUriOnce(active, clean)
            return
        }
        openLinkInNewTab(clean, isPrivate = active.isPrivate, switchTo = true)
    }

    fun clearBrowsingData(
        clearHistory: Boolean,
        clearCookies: Boolean,
        clearCache: Boolean,
        clearSiteData: Boolean
    ) {
        viewModelScope.launch {
            if (clearHistory) {
                repository.clearHistory()
            }
            GeckoEngineManager.clearBrowsingData(clearCookies, clearCache, clearSiteData) { ok ->
                showToast(if (ok) "Browsing data cleared" else "Partial data clear completed")
            }
        }
    }

    // GitHub APK Updater & Installer
    fun openUpdateDialog() {
        _updateDialogMinimized.value = false
        _showUpdateDialog.value = true
        when (_updateState.value) {
            is AppUpdateState.Idle,
            is AppUpdateState.UpToDate,
            is AppUpdateState.Error -> checkForUpdates(userInitiated = true)
            else -> Unit
        }
    }

    fun dismissUpdateDialog() {
        _showUpdateDialog.value = false
        val busy = _updateState.value is AppUpdateState.Downloading ||
            _updateState.value is AppUpdateState.Verifying ||
            _updateState.value is AppUpdateState.ReadyToInstall
        if (!busy) {
            _updateDialogMinimized.value = false
        }
    }

    fun minimizeUpdateDialog() {
        _showUpdateDialog.value = false
        _updateDialogMinimized.value = true
    }

    fun reopenMinimizedUpdateDialog() {
        _updateDialogMinimized.value = false
        _showUpdateDialog.value = true
    }

    fun toggleWhatsNewExpanded() {
        _whatsNewExpanded.value = !_whatsNewExpanded.value
    }

    private fun isUpdateFlowBusy(): Boolean = when (_updateState.value) {
        is AppUpdateState.Checking,
        is AppUpdateState.Downloading,
        is AppUpdateState.Verifying,
        is AppUpdateState.ReadyToInstall -> true
        else -> _showUpdateDialog.value
    }

    fun checkForUpdates(userInitiated: Boolean) {
        if (userInitiated) {
            _updateDialogMinimized.value = false
            _showUpdateDialog.value = true
        }
        when (_updateState.value) {
            is AppUpdateState.Checking,
            is AppUpdateState.Downloading,
            is AppUpdateState.Verifying,
            is AppUpdateState.ReadyToInstall -> return
            else -> Unit
        }
        if (!userInitiated && !_settings.value.entryUpdatePromptsEnabled) return

        val prevState = _updateState.value
        _updateState.value = AppUpdateState.Checking
        viewModelScope.launch {
            val (cachedEtag, cachedJson) = settingsStore.getUpdateCache()
            when (
                val outcome = AppUpdater.checkLatestRelease(
                    context = app,
                    cachedEtag = cachedEtag,
                    cachedJson = cachedJson
                )
            ) {
                is ReleaseCheckOutcome.Success -> {
                    settingsStore.setLastUpdateCheckMs(System.currentTimeMillis())
                    settingsStore.saveUpdateCache(outcome.etag, outcome.rawJson)
                    lastReleaseAsset = outcome.release
                    if (outcome.release.isUpdateAvailable) {
                        _updateState.value = AppUpdateState.Available(outcome.release)
                        if (!userInitiated) {
                            pendingEntryUpdateRelease = outcome.release
                            evaluateEntryUpdatePrompt()
                        }
                    } else {
                        pendingEntryUpdateRelease = null
                        _entryUpdatePromptRelease.value = null
                        _updateState.value = AppUpdateState.UpToDate(System.currentTimeMillis())
                    }
                }
                is ReleaseCheckOutcome.Failure -> {
                    _updateState.value = if (userInitiated) {
                        AppUpdateState.Error(outcome.message)
                    } else {
                        // Stay silent on background/open check failure; retry next open/resume.
                        if (prevState is AppUpdateState.Available) prevState else AppUpdateState.Idle
                    }
                }
            }
        }
    }

    private fun evaluateEntryUpdatePrompt() {
        val promptsEnabled = _settings.value.entryUpdatePromptsEnabled
        if (!promptsEnabled || entryPromptDismissedThisCycle || _showUpdateDialog.value) {
            _entryUpdatePromptRelease.value = null
            return
        }
        // Keep the dialog visible if already shown for the current open/resume cycle.
        if (_entryUpdatePromptRelease.value != null) return

        val release = pendingEntryUpdateRelease
        val shouldShow = UpdateEntryPromptPolicy.shouldShowEntryPrompt(
            promptsEnabled = promptsEnabled,
            openingFinished = _openingFinished.value,
            homeReady = homeReady.value,
            release = release,
            installedVersionCode = BuildConfig.VERSION_CODE,
            dismissedThisCycle = entryPromptDismissedThisCycle,
            shownThisCycle = entryPromptShownThisCycle,
            isUpdateDialogVisible = _showUpdateDialog.value
        )
        if (shouldShow && release != null) {
            entryPromptShownThisCycle = true
            _entryUpdatePromptRelease.value = release
        }
    }

    fun onEntryUpdateDownloadNow() {
        entryPromptDismissedThisCycle = true
        entryPromptShownThisCycle = true
        val release = _entryUpdatePromptRelease.value ?: pendingEntryUpdateRelease
        _entryUpdatePromptRelease.value = null
        if (release != null) {
            lastReleaseAsset = release
            if (_updateState.value !is AppUpdateState.Downloading &&
                _updateState.value !is AppUpdateState.ReadyToInstall
            ) {
                _updateState.value = AppUpdateState.Available(release)
            }
        }
        _showUpdateDialog.value = true
        startUpdateDownload()
    }

    fun onEntryUpdateLater() {
        entryPromptDismissedThisCycle = true
        entryPromptShownThisCycle = true
        _entryUpdatePromptRelease.value = null
    }

    fun startUpdateDownload() {
        val release = when (val cur = _updateState.value) {
            is AppUpdateState.Available -> cur.release
            is AppUpdateState.UpToDate -> lastReleaseAsset
            is AppUpdateState.Error -> lastReleaseAsset
            else -> null
        }
        if (release == null) {
            checkForUpdates(userInitiated = true)
            return
        }
        if (updateDownloadJob?.isActive == true) return

        val cancelFlag = AtomicBoolean(false)
        updateDownloadCancelFlag = cancelFlag
        _updateState.value = AppUpdateState.Downloading(
            release = release,
            bytesDownloaded = 0L,
            totalBytes = release.sizeBytes
        )
        updateDownloadJob = viewModelScope.launch {
            when (
                val outcome = AppUpdater.downloadAndVerifyApk(
                    context = app,
                    release = release,
                    cancelled = cancelFlag,
                    onProgress = { bytes, total ->
                        if (!cancelFlag.get()) {
                            _updateState.value = AppUpdateState.Downloading(
                                release = release,
                                bytesDownloaded = bytes,
                                totalBytes = total
                            )
                        }
                    },
                    onVerifying = {
                        if (!cancelFlag.get()) {
                            _updateState.value = AppUpdateState.Verifying(release)
                        }
                    }
                )
            ) {
                is ApkDownloadOutcome.Success -> {
                    val needsPerm = !AppUpdater.canRequestPackageInstalls(app)
                    _updateState.value = AppUpdateState.ReadyToInstall(
                        release = release,
                        apkFile = outcome.file,
                        needsUnknownAppsPermission = needsPerm
                    )
                    if (!needsPerm) {
                        val launched = AppUpdater.launchPackageInstaller(app, outcome.file)
                        if (!launched) {
                            _updateState.value = AppUpdateState.Error(
                                "Could not open the Android installer for this APK."
                            )
                        }
                    }
                }
                ApkDownloadOutcome.Cancelled -> {
                    _updateState.value = AppUpdateState.Available(release)
                    showToast("Update download cancelled")
                }
                is ApkDownloadOutcome.Failure -> {
                    _updateState.value = AppUpdateState.Error(
                        message = outcome.message,
                        canRetry = true,
                        directDownloadUrl = outcome.directDownloadUrl
                    )
                }
            }
        }
    }

    fun openDirectUpdateDownload(url: String) {
        val clean = url.trim()
        if (!AppUpdater.isAllowedDownloadUrl(clean)) {
            showToast("Untrusted download link blocked.")
            return
        }
        _showUpdateDialog.value = false
        downloadDirectLink(clean)
    }

    fun cancelUpdateDownload() {
        updateDownloadCancelFlag?.set(true)
        updateDownloadJob?.cancel()
        updateDownloadJob = null
        viewModelScope.launch(Dispatchers.IO) {
            AppUpdater.cleanupStaleUpdateFiles(app)
        }
        val fallback = lastReleaseAsset?.takeIf { it.isUpdateAvailable }
        _updateState.value = if (fallback != null) {
            AppUpdateState.Available(fallback)
        } else {
            AppUpdateState.Idle
        }
        showToast("Update download cancelled")
    }

    fun installReadyApk() {
        val ready = _updateState.value as? AppUpdateState.ReadyToInstall ?: return
        if (!ready.apkFile.exists()) {
            _updateState.value = AppUpdateState.Available(ready.release)
            showToast("Update file missing from cache. Tap Update to download again.")
            return
        }
        if (!AppUpdater.canRequestPackageInstalls(app)) {
            _updateState.value = ready.copy(needsUnknownAppsPermission = true)
            return
        }
        val launched = AppUpdater.launchPackageInstaller(app, ready.apkFile)
        if (!launched) {
            showToast("Could not launch Android package installer.")
        }
    }

    fun openUnknownAppsPermissionSettings() {
        openingExternalUpdateSettings = true
        if (!AppUpdater.openUnknownAppsSettings(app)) {
            openingExternalUpdateSettings = false
            showToast("Open Android Settings > Apps > LumaBrowser > Install unknown apps.")
        }
    }

    fun refreshInstallPermissionOnResume() {
        val ready = _updateState.value as? AppUpdateState.ReadyToInstall ?: return
        val needsPerm = !AppUpdater.canRequestPackageInstalls(app)
        if (ready.needsUnknownAppsPermission != needsPerm) {
            _updateState.value = ready.copy(needsUnknownAppsPermission = needsPerm)
            if (ready.needsUnknownAppsPermission && !needsPerm && ready.apkFile.exists()) {
                AppUpdater.launchPackageInstaller(app, ready.apkFile)
            }
        }
    }

    // Fullscreen transitions
    fun requestExitFullscreen() {
        val tabId = _fullscreenState.value.fullscreenTabId
        explicitFullscreenExitRequested = true
        exitFullscreen { FullscreenStateMachine.onExitButton(it) }
        if (tabId != null) {
            SafeUtils.safeRun("Fullscreen") {
                sessionManager.getExistingSession(tabId)?.exitFullScreen()
            }
        }
        explicitFullscreenExitRequested = false
    }

    fun onScreenLocked() {
        screenWasLocked = true
        val prevFsTabId = _fullscreenState.value.fullscreenTabId
        if (_fullscreenState.value.isFullscreen || _fullscreenState.value.preFullscreenSnapshot != null) {
            explicitFullscreenExitRequested = true
            exitFullscreen { FullscreenStateMachine.onAppBackgrounded(it) }
            if (prevFsTabId != null) {
                SafeUtils.safeRun("Fullscreen") {
                    sessionManager.getExistingSession(prevFsTabId)?.exitFullScreen()
                }
            }
            explicitFullscreenExitRequested = false
        }
        val tab = activeTab()
        val isYoutubeActive = tab != null && !tab.isHomepage && GoogleDomainPolicy.isYoutubeHost(tab.url)
        if (tab != null && !tab.isHomepage && !tab.isFtpPage) {
            val fs = _fullscreenVideoState.value
            if (fs.tabId == tab.id && fs.hasActiveVideo) {
                sessionManager.saveVideoSnapshot(
                    tabId = tab.id,
                    url = tab.url,
                    positionSec = fs.currentTimeSec,
                    durationSec = fs.durationSec,
                    isPlaying = fs.isPlaying
                )
            }
        }
        val media = com.example.media.MediaPlaybackBridge.mediaInfo.value
        val pm = app.getSystemService(android.os.PowerManager::class.java)
        val shouldShowAod = AodVisualPolicy.shouldShowAodVisual(
            settingEnabled = _settings.value.aodAudioVisualEnabled,
            isPlaying = media.isPlaying || _fullscreenVideoState.value.isPlaying,
            isYoutubeActive = isYoutubeActive,
            isScreenOffOrLocked = true,
            isPowerSaveActive = pm?.isPowerSaveMode == true
        )
        if (shouldShowAod) {
            com.example.media.AodVisualActivity.launchIfAllowed(
                context = app,
                mode = com.example.core.AmbientVfxMode.AOD,
                settingEnabled = _settings.value.aodAudioVisualEnabled
            )
        }
    }

    fun onMemoryPressure(trimLevel: Int, thermalStatusSevereOrHigher: Boolean = false) {
        val am = app.getSystemService(android.app.ActivityManager::class.java)
        val pm = app.getSystemService(android.os.PowerManager::class.java)
        com.example.engine.GeckoEngineManager.onTrimMemory(
            level = trimLevel,
            isLowRamDevice = am?.isLowRamDevice == true,
            isPowerSaveMode = pm?.isPowerSaveMode == true,
            thermalStatusSevereOrHigher = thermalStatusSevereOrHigher
        )
        if (!VideoRecoveryPolicy.isHeavyMemoryPressure(trimLevel)) return
        hadMemoryPressure = true
        val cluster = _clusterState.value
        cluster.tabs.forEach { tab ->
            if (!tab.isHomepage && !tab.isFtpPage) {
                memoryPressureTabIds.add(tab.id)
            }
        }
        sessionManager.trimInactiveSessions(
            tabs = cluster.tabs,
            activeTabId = cluster.activeTabId,
            maxLive = com.example.core.TabSessionPoolPolicy.MAX_LIVE_PRESSURE_SESSIONS,
            allowPrivateDiscard = false
        )
        sessionManager.cleanupOrphanThumbnails(cluster.tabs.map { it.id }.toSet())
    }

    private fun triggerSurfaceRebindAndProbe(
        tabId: String,
        snapshot: com.example.core.VideoRecoverySnapshot?
    ) {
        viewModelScope.launch {
            kotlinx.coroutines.delay(120L)
            if (_clusterState.value.activeTabId != tabId) return@launch
            _surfaceRecoveryToken.value += 1
            sessionManager.setActiveTab(tabId)
            kotlinx.coroutines.delay(220L)
            if (_clusterState.value.activeTabId != tabId) return@launch
            GeckoEngineManager.sendVideoCommand(
                command = "recover_video",
                value = snapshot?.positionSec?.takeIf { it > 0.5 },
                wasPlaying = snapshot?.wasPlaying
            )
        }
    }

    fun onAppBackgrounded(isChangingConfiguration: Boolean = false) {
        backgroundedAtMs = System.currentTimeMillis()
        if (!isChangingConfiguration) {
            wasAppBackgroundedForUpdate = true
        }
        val tab = activeTab()
        if (tab != null && !tab.isHomepage && !tab.isFtpPage) {
            captureActiveThumbnail(force = true)
            val fs = _fullscreenVideoState.value
            if (fs.tabId == tab.id && fs.hasActiveVideo) {
                sessionManager.saveVideoSnapshot(
                    tabId = tab.id,
                    url = tab.url,
                    positionSec = fs.currentTimeSec,
                    durationSec = fs.durationSec,
                    isPlaying = fs.isPlaying
                )
            } else {
                sessionManager.saveVideoSnapshot(tabId = tab.id, url = tab.url)
            }
        }
        val prevFsTabId = _fullscreenState.value.fullscreenTabId
        explicitFullscreenExitRequested = true
        exitFullscreen { FullscreenStateMachine.onAppBackgrounded(it) }
        if (prevFsTabId != null) {
            SafeUtils.safeRun("Fullscreen") {
                sessionManager.getExistingSession(prevFsTabId)?.exitFullScreen()
            }
        }
        explicitFullscreenExitRequested = false
    }

    fun onEnterPictureInPicture() {
        exitFullscreen { FullscreenStateMachine.onEnterPictureInPicture(it) }
    }

    fun onExitedPictureInPicture() {
        val activeId = _clusterState.value.activeTabId
        if (activeId != null) {
            SafeUtils.safeRun("Fullscreen") {
                sessionManager.getExistingSession(activeId)?.exitFullScreen()
            }
        }
        exitFullscreen { FullscreenStateMachine.onExitedPictureInPicture(it) }
    }

    fun onAppResumed(isChangingConfiguration: Boolean = false) {
        val transition = FullscreenStateMachine.onAppResumed(_fullscreenState.value)
        _fullscreenState.value = transition.state
        _fullscreenEffectEvents.tryEmit(transition)

        val now = System.currentTimeMillis()
        val bgDurationMs = if (backgroundedAtMs > 0L) (now - backgroundedAtMs).coerceAtLeast(0L) else 0L
        val locked = screenWasLocked
        val pressured = hadMemoryPressure
        val shouldResetUpdateCycle = UpdateEntryPromptPolicy.shouldResetPromptCycleOnResume(
            wasBackgrounded = wasAppBackgroundedForUpdate,
            isChangingConfiguration = isChangingConfiguration,
            backgroundDurationMs = bgDurationMs,
            isOpeningExternalSettings = openingExternalUpdateSettings
        )
        wasAppBackgroundedForUpdate = false
        openingExternalUpdateSettings = false
        backgroundedAtMs = 0L
        screenWasLocked = false
        hadMemoryPressure = false

        if (shouldResetUpdateCycle) {
            entryPromptDismissedThisCycle = false
            entryPromptShownThisCycle = false
            if (
                UpdateEntryPromptPolicy.shouldCheckOnAppOpen(
                    promptsEnabled = _settings.value.entryUpdatePromptsEnabled,
                    isUpdateFlowBusy = isUpdateFlowBusy()
                )
            ) {
                checkForUpdates(userInitiated = false)
            }
        }

        val tab = activeTab() ?: return
        if (tab.isHomepage || tab.isFtpPage) return
        if (pressured) memoryPressureTabIds.remove(tab.id)

        val snapshot = sessionManager.getVideoSnapshot(tab.id)
        val action = VideoRecoveryPolicy.decideOnResume(
            sessionExists = sessionManager.getExistingSession(tab.id) != null,
            sessionOpen = sessionManager.isSessionOpen(tab.id),
            hasCrashedOrKilled = tab.hasCrashed || sessionManager.isTabOsKilled(tab.id),
            isHomepage = tab.isHomepage,
            isFtpPage = tab.isFtpPage,
            backgroundDurationMs = bgDurationMs,
            screenWasLocked = locked,
            hadMemoryPressure = pressured,
            hasMediaSnapshot = snapshot != null || _fullscreenVideoState.value.hasActiveVideo,
            isYoutubePage = GoogleDomainPolicy.isYoutubeHost(tab.url),
            recentAutoRestores = sessionManager.recentAutoRestores(tab.id),
            nowMs = now
        )
        when (action) {
            ResumeRecoveryAction.RECREATE_SESSION_AND_RESTORE -> {
                sessionManager.recreateAndRestoreTab(tab, snapshot)
                _surfaceRecoveryToken.value += 1
            }
            ResumeRecoveryAction.REBIND_SURFACE_AND_PROBE -> {
                triggerSurfaceRebindAndProbe(tab.id, snapshot)
            }
            ResumeRecoveryAction.NONE -> Unit
        }
    }

    // URL bar scroll & reveal controls
    private fun applyAddressBarScrollState(next: AddressBarScrollState) {
        addressBarScrollState = next
        _addressBarVisible.value = next.isVisible
        _isScrollAtTop.value = next.isScrollAtTop
    }

    fun revealAddressBar() {
        applyAddressBarScrollState(AddressBarScrollPolicy.onOverscrollOrUpwardGesture(addressBarScrollState))
    }

    fun onBottomEdgeRevealAddressBar() {
        applyAddressBarScrollState(AddressBarScrollPolicy.onBottomEdgeReveal(addressBarScrollState))
    }

    fun onConfigurationOrKeyboardChanged() {
        applyAddressBarScrollState(AddressBarScrollPolicy.revealPreservingMetrics(addressBarScrollState))
    }

    private fun resetAddressBarScroll() {
        applyAddressBarScrollState(AddressBarScrollPolicy.resetForNavigationOrTabSwitch())
    }

    // Fullscreen video controls (smart skip unsupported)
    fun toggleFullscreenVideoPlayPause() {
        val tabId = _fullscreenState.value.fullscreenTabId ?: _clusterState.value.activeTabId ?: return
        val cur = _fullscreenVideoState.value
        if (cur.isPlaying) {
            sessionManager.mediaPause(tabId)
            _fullscreenVideoState.value = cur.copy(isPlaying = false)
        } else {
            sessionManager.mediaPlay(tabId)
            _fullscreenVideoState.value = cur.copy(isPlaying = true)
        }
    }

    fun seekFullscreenVideoTo(seconds: Double) {
        val tabId = _fullscreenState.value.fullscreenTabId ?: _clusterState.value.activeTabId ?: return
        val cur = _fullscreenVideoState.value
        if (!cur.showSeekBar) return
        val clamped = com.example.core.FullscreenVideoState.clampSeekTarget(seconds, 0.0, cur.durationSec)
        val nowMs = android.os.SystemClock.elapsedRealtime()
        if (nowMs - lastSeekDispatchedAtMs < 120L &&
            kotlin.math.abs(clamped - lastSeekDispatchedTargetSec) < 0.15
        ) {
            return
        }
        lastSeekDispatchedAtMs = nowMs
        lastSeekDispatchedTargetSec = clamped
        val bufferedHit = cur.isTargetBuffered(clamped)
        sessionManager.mediaSeekTo(tabId, clamped)
        _fullscreenVideoState.value = cur.copy(
            currentTimeSec = clamped,
            isBuffering = if (bufferedHit) false else cur.isBuffering,
            seekPendingUntilMs = System.currentTimeMillis() + 650L
        )
    }

    fun seekFullscreenVideoBy(deltaSeconds: Double) {
        val tabId = _fullscreenState.value.fullscreenTabId ?: _clusterState.value.activeTabId ?: return
        val cur = _fullscreenVideoState.value
        if (!cur.showDoubleTapSeek) return
        val target = com.example.core.FullscreenVideoState.clampSeekTarget(
            cur.currentTimeSec + deltaSeconds,
            0.0,
            cur.durationSec
        )
        val nowMs = android.os.SystemClock.elapsedRealtime()
        lastSeekDispatchedAtMs = nowMs
        lastSeekDispatchedTargetSec = target
        val bufferedHit = cur.isTargetBuffered(target)
        sessionManager.mediaSeekBy(tabId, deltaSeconds, cur.currentTimeSec)
        _fullscreenVideoState.value = cur.copy(
            currentTimeSec = target,
            isBuffering = if (bufferedHit) false else cur.isBuffering,
            seekPendingUntilMs = System.currentTimeMillis() + 650L
        )
    }

    fun setFullscreenVideoRate(rate: Float) {
        val cur = _fullscreenVideoState.value
        if (!cur.showSpeedControl) return
        val clamped = rate.coerceIn(0.25f, 3.0f)
        GeckoEngineManager.sendVideoCommand("set_rate", clamped.toDouble())
        _fullscreenVideoState.value = cur.copy(playbackRate = clamped)
    }

    fun selectFullscreenVideoQuality(qualityId: String) {
        val cur = _fullscreenVideoState.value
        if (!cur.showQualityControl) return
        if (cur.qualities.none { it.id == qualityId }) return
        GeckoEngineManager.sendVideoCommand("set_quality", qualityId = qualityId)
        _fullscreenVideoState.value = cur.copy(activeQualityId = qualityId, adaptiveQualityNote = "")
    }

    fun nextFullscreenVideo() {
        val tabId = _fullscreenState.value.fullscreenTabId ?: _clusterState.value.activeTabId ?: return
        if (!_fullscreenVideoState.value.showNextControl) return
        sessionManager.mediaNextTrack(tabId)
    }

    fun previousFullscreenVideo() {
        val tabId = _fullscreenState.value.fullscreenTabId ?: _clusterState.value.activeTabId ?: return
        if (!_fullscreenVideoState.value.showPreviousControl) return
        sessionManager.mediaPreviousTrack(tabId)
    }

    fun setFullscreenVideoControlsLocked(locked: Boolean) {
        _fullscreenVideoState.value = _fullscreenVideoState.value.copy(isControlsLocked = locked)
    }

    var preFullscreenSnapshotProvider: (() -> com.example.core.PreFullscreenOrientationSnapshot)? = null

    private fun exitFullscreen(reducer: (FullscreenState) -> FullscreenTransition) {
        val wasFullscreen = _fullscreenState.value.isFullscreen
        val transition = reducer(_fullscreenState.value)
        _fullscreenState.value = transition.state
        if (!transition.state.isFullscreen) {
            fullscreenOverlayOpen = false
            fullscreenOverlayOpenAtMs = 0L
            fullscreenExitIntentAtMs = 0L
        }
        _fullscreenEffectEvents.tryEmit(transition)
        if (wasFullscreen && !transition.state.isFullscreen) {
            GeckoEngineManager.notifyFullscreenState(false)
            _fullscreenVideoState.value = _fullscreenVideoState.value.copy(isControlsLocked = false)
            onConfigurationOrKeyboardChanged()
        }
    }

    private fun captureActiveThumbnail(force: Boolean = false) {
        val tab = activeTab() ?: return
        sessionManager.captureThumbnailIfAllowed(tab, geckoViewRef?.get(), force = force)
    }

    private fun updateTab(tabId: String, transform: (BrowserTab) -> BrowserTab) {
        val state = _clusterState.value
        val updated = state.tabs.map { if (it.id == tabId) transform(it) else it }
        _clusterState.value = state.copy(tabs = updated)
    }

    private fun persistNormalTabs() {
        val snapshot = _clusterState.value
        viewModelScope.launch(Dispatchers.IO) {
            repository.persistNormalTabsAndGroups(snapshot)
        }
    }

    fun dismissContextMenu() {
        _contextMenuRequest.value = null
    }

    fun dismissWebPrompt() {
        _webPrompt.value = null
    }

    fun dismissSitePermission() {
        _sitePermission.value = null
    }

    private fun showToast(msg: String) {
        _toastEvents.tryEmit(msg)
    }

    // SessionHostCallbacks implementation
    override fun currentSettings(): BrowserSettings = settings.value

    override fun siteRuleForUrl(url: String): SiteControlRule? {
        val canonical = GoogleDomainPolicy.canonicalControlHost(url)
        if (canonical.isBlank()) return null
        val entity = siteSettings.value.firstOrNull { it.host == canonical } ?: return null
        return SiteControlRule(
            host = entity.host,
            cookiesAllowed = entity.cookiesAllowed,
            trackingPolicy = SiteTrackingPolicy.fromId(entity.trackingPolicy),
            desktopMode = entity.desktopMode
        )
    }

    override fun currentTab(tabId: String): BrowserTab? =
        _clusterState.value.tabs.firstOrNull { it.id == tabId }

    override fun isActiveTab(tabId: String): Boolean =
        _clusterState.value.activeTabId == tabId

    override fun onTabMetaUpdated(tabId: String, transform: (BrowserTab) -> BrowserTab) {
        updateTab(tabId, transform)
    }

    override fun onNavigationStarted(tabId: String, pendingUrl: String) {
        updateTab(tabId) { current ->
            val nextSec = NavigationSecurityPolicy.onNavigationStarted(
                current = CommittedNavigationState(
                    committedUrl = current.url,
                    committedHost = UrlUtils.extractRawHost(current.url),
                    pendingUrl = current.pendingUrl,
                    securityState = current.securityState,
                    certificateInfo = current.certificateInfo,
                    hasMixedContentWarning = current.hasMixedContentWarning,
                    navigationId = current.navigationId,
                    isLoading = current.isLoading
                ),
                requestedUrl = pendingUrl
            )
            current.copy(
                pendingUrl = nextSec.pendingUrl,
                isLoading = true,
                progress = 0,
                hasCrashed = false
            )
        }
    }

    override fun onPageCommitted(tabId: String, url: String) {
        val active = isActiveTab(tabId)
        val wasTab = currentTab(tabId)
        val prevHost = PopupBlockerPolicy.canonicalSiteHost(wasTab?.url.orEmpty())
        val nextHost = PopupBlockerPolicy.canonicalSiteHost(url)
        if (prevHost.isNotBlank() && nextHost.isNotBlank() && prevHost != nextHost) {
            _blockedPopupsByTab.value = _blockedPopupsByTab.value - tabId
            if (_externalAppNotice.value?.tabId == tabId) {
                _externalAppNotice.value = null
            }
        }
        if (wasTab != null && !FullscreenStateMachine.isSameDocumentForFullscreen(wasTab.url, url)) {
            if (active) {
                GeckoEngineManager.cancelCrossfade("manual_navigation")
            }
            if (_fullscreenState.value.isFullscreen && _fullscreenState.value.fullscreenTabId == tabId) {
                explicitFullscreenExitRequested = true
                exitFullscreen { FullscreenStateMachine.onPageLoadStarted(it, tabId) }
                SafeUtils.safeRun("Fullscreen") {
                    sessionManager.getExistingSession(tabId)?.exitFullScreen()
                }
                explicitFullscreenExitRequested = false
            }
        }
        val committedPreview = NavigationSecurityPolicy.onNavigationCommitted(
            current = CommittedNavigationState(
                committedUrl = wasTab?.url.orEmpty(),
                committedHost = UrlUtils.extractRawHost(wasTab?.url.orEmpty()),
                pendingUrl = wasTab?.pendingUrl,
                securityState = wasTab?.securityState ?: PageSecurityState.LOADING_NEUTRAL,
                certificateInfo = wasTab?.certificateInfo,
                hasMixedContentWarning = wasTab?.hasMixedContentWarning ?: false,
                navigationId = wasTab?.navigationId ?: 0L,
                isLoading = wasTab?.isLoading ?: false
            ),
            committedUrl = url
        )
        val nextTrackerState = TabTrackerCounter.onDocumentCommitted(
            current = trackerCountersByTab[tabId] ?: TabTrackerCountState(),
            navigationId = committedPreview.navigationId,
            committedUrl = url
        )
        trackerCountersByTab[tabId] = nextTrackerState
        updateTab(tabId) {
            val urlChanged = it.url != url
            val committed = NavigationSecurityPolicy.onNavigationCommitted(
                current = CommittedNavigationState(
                    committedUrl = it.url,
                    committedHost = UrlUtils.extractRawHost(it.url),
                    pendingUrl = it.pendingUrl,
                    securityState = it.securityState,
                    certificateInfo = it.certificateInfo,
                    hasMixedContentWarning = it.hasMixedContentWarning,
                    navigationId = it.navigationId,
                    isLoading = it.isLoading
                ),
                committedUrl = url
            )
            it.copy(
                url = committed.committedUrl,
                pendingUrl = null,
                navigationId = committed.navigationId,
                isSecure = committed.isSecure,
                securityState = committed.securityState,
                certificateInfo = committed.certificateInfo,
                hasMixedContentWarning = committed.hasMixedContentWarning,
                blockedTrackersCount = nextTrackerState.count,
                hasFirstPaint = if (urlChanged) false else it.hasFirstPaint,
                title = if (urlChanged || it.title == "New Tab" || it.title == "Private Tab" || it.title.isBlank()) {
                    UrlUtils.extractHost(url).ifBlank { url }
                } else {
                    it.title
                }
            )
        }
        if (active) {
            suggestionJob?.cancel()
            _suggestions.value = emptyList()
            _addressBar.value = AddressBarFocusPolicy.onNavigationCommitted(
                _addressBar.value,
                UrlUtils.stripUserinfo(url)
            )
            if (wasTab == null || wasTab.url != url) {
                resetAddressBarScroll()
                if (_translatorState.value.isVisible) {
                    closeTranslator(restoreDom = false)
                }
                if (_readerArticle.value != null) {
                    _readerArticle.value = null
                }
            }
        }
        persistNormalTabs()
    }

    override fun onNavigationStopped(tabId: String, success: Boolean) {
        updateTab(tabId) { current ->
            val state = CommittedNavigationState(
                committedUrl = current.url,
                committedHost = UrlUtils.extractRawHost(current.url),
                pendingUrl = current.pendingUrl,
                securityState = current.securityState,
                certificateInfo = current.certificateInfo,
                hasMixedContentWarning = current.hasMixedContentWarning,
                navigationId = current.navigationId,
                isLoading = current.isLoading
            )
            val settled = if (success) {
                NavigationSecurityPolicy.onNavigationFinished(state)
            } else {
                NavigationSecurityPolicy.onNavigationAbortedOrFailed(state)
            }
            current.copy(
                pendingUrl = settled.pendingUrl,
                isLoading = false,
                progress = 100,
                hasFirstPaint = if (current.url.isNotBlank()) true else current.hasFirstPaint
            )
        }
        if (success && isActiveTab(tabId)) {
            pendingThumbCaptureJob?.cancel()
            pendingThumbCaptureJob = viewModelScope.launch {
                kotlinx.coroutines.delay(550L)
                val tab = currentTab(tabId) ?: return@launch
                if (isActiveTab(tabId) && !tab.isHomepage && !tab.isFtpPage && !tab.isPrivate) {
                    sessionManager.captureThumbnailIfAllowed(tab, geckoViewRef?.get(), force = tab.thumbnailPath.isNullOrBlank())
                }
            }
        }
    }

    override fun onTrackerOrAdBlocked(tabId: String, dedupeKey: String) {
        val tab = currentTab(tabId) ?: return
        if (!tab.hasCommittedPage) return
        val existing = trackerCountersByTab[tabId] ?: TabTrackerCounter.onDocumentCommitted(
            current = TabTrackerCountState(),
            navigationId = tab.navigationId,
            committedUrl = tab.url
        )
        val updated = TabTrackerCounter.recordBlocked(
            current = existing,
            navigationId = tab.navigationId,
            dedupeKey = dedupeKey
        )
        trackerCountersByTab[tabId] = updated
        if (tab.blockedTrackersCount != updated.count) {
            updateTab(tabId) {
                it.copy(blockedTrackersCount = maxOf(it.blockedTrackersCount, updated.count))
            }
        }
    }

    override fun onOpenNewTabFromSession(
        sourceTabId: String,
        session: GeckoSession,
        isPrivate: Boolean,
        url: String
    ) {
        val newId = UUID.randomUUID().toString()
        val next = TabGroupManager.openPopupTab(
            state = _clusterState.value,
            openerTabId = sourceTabId,
            url = url,
            isPrivate = isPrivate,
            newTabId = newId
        )
        _clusterState.value = next
        _externalAppNotice.value = null
        suggestionJob?.cancel()
        _suggestions.value = emptyList()
        _addressBar.value = AddressBarFocusPolicy.onNavigationCommitted(_addressBar.value, url)
        resetAddressBarScroll()
        val newTab = next.tabs.firstOrNull { it.id == newId }
        if (newTab != null) {
            sessionManager.attachPrecreatedSession(newTab, session)
            sessionManager.setActiveTab(newId)
        }
        persistNormalTabs()
    }

    override fun onGeckoFullscreen(tabId: String, entered: Boolean) {
        val snapshot = if (entered) {
            preFullscreenSnapshotProvider?.invoke()
        } else {
            null
        }
        val nowElapsed = android.os.SystemClock.elapsedRealtime()
        val freshOverlayOpen = fullscreenOverlayOpen &&
            fullscreenOverlayOpenAtMs > 0L &&
            (nowElapsed - fullscreenOverlayOpenAtMs) <= 6000L
        if (fullscreenOverlayOpen && !freshOverlayOpen) {
            fullscreenOverlayOpen = false
            fullscreenOverlayOpenAtMs = 0L
        }
        val recentUserExitIntent = !entered && fullscreenExitIntentAtMs > 0L &&
            (nowElapsed - fullscreenExitIntentAtMs) <= 2500L
        val transition = FullscreenStateMachine.onGeckoFullScreenChangedGuarded(
            current = _fullscreenState.value,
            tabId = tabId,
            activeTabId = _clusterState.value.activeTabId,
            entered = entered,
            settingsOverlayWasOpen = freshOverlayOpen,
            explicitExitRequested = explicitFullscreenExitRequested || recentUserExitIntent,
            currentSnapshot = snapshot
        )
        if (!entered && transition.state.isFullscreen && transition.effect == com.example.core.FullscreenEffect.None) {
            // Stay in fullscreen only when a fresh settings overlay was dismissed, and clear the flag immediately.
            fullscreenOverlayOpen = false
            fullscreenOverlayOpenAtMs = 0L
            return
        }
        _fullscreenState.value = transition.state
        _fullscreenEffectEvents.tryEmit(transition)
        GeckoEngineManager.notifyFullscreenState(transition.state.isFullscreen)
        if (transition.state.isFullscreen) {
            fullscreenExitIntentAtMs = 0L
            val tab = currentTab(tabId)
            val url = tab?.url.orEmpty()
            val cur = _fullscreenVideoState.value
            _fullscreenVideoState.value = cur.copy(
                tabId = tabId,
                pageUrl = url,
                title = tab?.title.orEmpty().ifBlank { cur.title },
                isYoutubeHost = GoogleDomainPolicy.isYoutubeHost(url),
                isControlsLocked = false
            )
            GeckoEngineManager.sendVideoCommand("request_state")
        } else {
            fullscreenOverlayOpen = false
            fullscreenOverlayOpenAtMs = 0L
            fullscreenExitIntentAtMs = 0L
            _fullscreenVideoState.value = _fullscreenVideoState.value.copy(isControlsLocked = false)
            onConfigurationOrKeyboardChanged()
        }
    }

    override fun onVideoAspectReported(tabId: String, width: Int, height: Int) {
        val transition = FullscreenStateMachine.onVideoAspectReported(
            current = _fullscreenState.value,
            tabId = tabId,
            activeTabId = _clusterState.value.activeTabId,
            width = width,
            height = height
        )
        _fullscreenState.value = transition.state
        if (transition.effect != com.example.core.FullscreenEffect.None) {
            _fullscreenEffectEvents.tryEmit(transition)
        }
    }

    override fun onScrollDelta(tabId: String, scrollY: Int) {
        if (!isActiveTab(tabId)) return
        applyAddressBarScrollState(
            AddressBarScrollPolicy.onScroll(
                current = addressBarScrollState,
                scrollY = scrollY,
                isFullscreen = _fullscreenState.value.isFullscreen
            )
        )
    }

    override fun onMediaPlaybackUpdated(
        tabId: String,
        title: String?,
        isPlaying: Boolean?,
        durationSec: Double?,
        positionSec: Double?,
        playbackRate: Float?,
        hasNext: Boolean?,
        hasPrevious: Boolean?,
        canSeek: Boolean?,
        deactivated: Boolean
    ) {
        if (!isActiveTab(tabId) && _fullscreenState.value.fullscreenTabId != tabId) return
        val cur = _fullscreenVideoState.value
        if (deactivated) {
            if (cur.tabId == tabId) {
                _fullscreenVideoState.value = cur.copy(
                    hasActiveVideo = false,
                    isPlaying = false,
                    isControlsLocked = false
                )
            }
            return
        }
        val tab = currentTab(tabId)
        val url = tab?.url.orEmpty().ifBlank { cur.pageUrl }
        val nextDuration = durationSec?.takeIf { it.isFinite() && it > 0.0 } ?: cur.durationSec
        val nextIsLive = if (durationSec != null) (!durationSec.isFinite() || durationSec <= 0.0) else cur.isLive
        val nextCanSeek = when {
            nextIsLive || nextDuration <= 0.0 -> false
            canSeek != null -> canSeek
            else -> cur.canSeek
        }
        _fullscreenVideoState.value = cur.copy(
            tabId = tabId,
            pageUrl = url,
            title = title?.takeIf { it.isNotBlank() } ?: cur.title.ifBlank { tab?.title.orEmpty() },
            hasActiveVideo = true,
            isPlaying = isPlaying ?: cur.isPlaying,
            isLive = nextIsLive,
            durationSec = nextDuration,
            currentTimeSec = positionSec?.takeIf { it.isFinite() && it >= 0.0 } ?: cur.currentTimeSec,
            playbackRate = playbackRate?.coerceIn(0.25f, 3.0f) ?: cur.playbackRate,
            canSeek = nextCanSeek,
            hasNext = hasNext ?: cur.hasNext,
            hasPrevious = hasPrevious ?: cur.hasPrevious,
            isYoutubeHost = GoogleDomainPolicy.isYoutubeHost(url),
            updatedAtMs = System.currentTimeMillis()
        )
    }

    override fun onRememberRedirectAdDomain(sourceHost: String, redirectHost: String) {
        GeckoEngineManager.syncRememberedAdDomains()
        viewModelScope.launch(Dispatchers.IO) {
            settingsStore.saveRememberedRedirectAdDomains(
                PopupBlockerPolicy.exportRememberedRedirectDomains()
            )
        }
    }

    override fun onFtpUrlRequested(tabId: String, url: String) {
        viewModelScope.launch {
            openFtpUrlInTab(tabId, url, recordHistoryStep = false)
        }
    }

    override fun onShowContextMenu(request: ContextMenuRequest) {
        _contextMenuRequest.value = request
    }

    override fun onShowPrompt(prompt: WebPromptRequest) {
        _webPrompt.value = prompt
    }

    override fun onShowFileUpload(request: FileUploadRequest) {
        _fileUploadEvents.tryEmit(request)
    }

    override fun onShowSitePermission(request: SitePermissionRequest) {
        _sitePermission.value = request
    }

    override fun onRequestAndroidPermissions(request: AndroidPermRequest) {
        _androidPermEvents.tryEmit(request)
    }

    override fun onShowToast(message: String) {
        showToast(message)
    }

    override fun onDownloadResponse(response: WebResponse) {
        val referer = activeTab()?.takeIf { !it.isHomepage }?.url.orEmpty()
        DownloadStreamer.startResponseDownload(
            context = app,
            repository = repository,
            scope = viewModelScope,
            response = response,
            referer = referer,
            onDownloadStarted = ::showDownloadStartedNotice,
            onStatusMessage = ::showToast
        )
    }

    override fun onPopupBlocked(
        tabId: String,
        sourceHost: String,
        targetUrl: String,
        reason: BlockedPopupReason
    ) {
        val entry = BlockedPopupEntry(
            id = UUID.randomUUID().toString(),
            sourceHost = sourceHost,
            targetUrl = targetUrl,
            reason = reason
        )
        val current = _blockedPopupsByTab.value[tabId].orEmpty()
        val updated = (listOf(entry) + current).take(30)
        _blockedPopupsByTab.value = _blockedPopupsByTab.value + (tabId to updated)
        if (isActiveTab(tabId)) {
            val merged = PopupBlockedBannerState.merge(
                existing = _popupBlockedBanner.value,
                tabId = tabId,
                sourceHost = sourceHost,
                reason = reason.label,
                nowMs = System.currentTimeMillis()
            )
            _popupBlockedBanner.value = merged
            popupBannerDismissJob?.cancel()
            popupBannerDismissJob = viewModelScope.launch {
                delay(NoticeTimingPolicy.POPUP_BLOCKED_AUTO_DISMISS_MS)
                if (_popupBlockedBanner.value?.generation == merged.generation) {
                    _popupBlockedBanner.value = null
                }
            }
        }
    }

    override fun onExternalAppBlocked(
        tabId: String,
        sourceHost: String,
        targetUri: String,
        displayTarget: String
    ) {
        if (!isActiveTab(tabId)) return
        _externalAppNotice.value = ExternalAppBlockNotice(
            id = UUID.randomUUID().toString(),
            tabId = tabId,
            sourceHost = sourceHost,
            targetUri = targetUri,
            displayTarget = displayTarget
        )
    }

    override fun onCleared() {
        pendingThumbCaptureJob?.cancel()
        GeckoEngineManager.onAdBlockedListener = null
        GeckoEngineManager.onVideoStateListener = null
        GeckoEngineManager.onVideoCommandAckListener = null
        GeckoEngineManager.onVideoProbeListener = null
        GeckoEngineManager.onRememberedDohChangedListener = null
        GeckoEngineManager.onPageScrollMetricsListener = null
        GeckoEngineManager.onRedirectStubDetectedListener = null
        GeckoEngineManager.onDarkModeStatusListener = null
        GeckoEngineManager.onCrossfadeStateListener = null
        GeckoEngineManager.onFullscreenOverlayStateListener = null
        GeckoEngineManager.onFullscreenExitIntentListener = null
        GeckoEngineManager.onYtmSaveOfflineRequestListener = null
        preFullscreenSnapshotProvider = null
        cleanCacheOnExitNonBlocking()
        sessionManager.closeAllSessions()
        super.onCleared()
    }
}
