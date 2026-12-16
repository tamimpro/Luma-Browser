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
import com.example.core.AddressBarState
import com.example.core.AstronomyCalculator
import com.example.core.AstronomySnapshot
import com.example.core.BlockedPopupEntry
import com.example.core.BlockedPopupReason
import com.example.core.BrowserSettings
import com.example.core.BrowserTab
import com.example.core.DohProvider
import com.example.core.ExternalAppBlockNotice
import com.example.core.FullscreenState
import com.example.core.FullscreenStateMachine
import com.example.core.FullscreenTransition
import com.example.core.GoogleDomainPolicy
import com.example.core.GroupColor
import com.example.core.LumaThemeMode
import com.example.core.PopupBlockerPolicy
import com.example.core.PrivacyLevel
import com.example.core.SafeUtils
import com.example.core.SearchEngine
import com.example.core.SiteControlRule
import com.example.core.SiteTrackingPolicy
import com.example.core.TabClusterState
import com.example.core.TabGroup
import com.example.core.TabGroupManager
import com.example.core.UrlUtils
import com.example.crash.CrashHandler
import com.example.data.BookmarkEntity
import com.example.data.DownloadEntity
import com.example.data.HistoryEntity
import com.example.data.ShortcutEntity
import com.example.data.SitePermissionEntity
import com.example.data.SitePermissionType
import com.example.data.SiteSettingsEntity
import com.example.data.UrlSuggestion
import com.example.engine.AddonInfo
import com.example.engine.AndroidPermRequest
import com.example.engine.ContextMenuRequest
import com.example.engine.DownloadStreamer
import com.example.engine.EngineStatus
import com.example.engine.ExternalSchemeHandler
import com.example.engine.FileUploadRequest
import com.example.engine.GeckoEngineManager
import com.example.engine.PendingAddonInstall
import com.example.engine.SessionHostCallbacks
import com.example.engine.SitePermissionRequest
import com.example.engine.TabSessionManager
import com.example.engine.WebPromptRequest
import com.example.update.ApkDownloadOutcome
import com.example.update.AppUpdateState
import com.example.update.AppUpdater
import com.example.update.ReleaseAssetInfo
import com.example.update.ReleaseCheckOutcome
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
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoView
import org.mozilla.geckoview.WebResponse
import java.lang.ref.WeakReference
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean

sealed interface ActivePanel {
    data object None : ActivePanel
    data class TabSwitcher(val focusGroupId: String? = null) : ActivePanel
    data object Bookmarks : ActivePanel
    data object History : ActivePanel
    data object Downloads : ActivePanel
    data object Settings : ActivePanel
    data object Addons : ActivePanel
    data object QrScanner : ActivePanel
    data object About : ActivePanel
}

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
    val addons: StateFlow<List<AddonInfo>> = GeckoEngineManager.addons
    val pendingAddonInstall: StateFlow<PendingAddonInstall?> = GeckoEngineManager.pendingInstall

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

    private val _fullscreenEffectEvents = MutableSharedFlow<FullscreenTransition>(extraBufferCapacity = 8)
    val fullscreenEffectEvents = _fullscreenEffectEvents.asSharedFlow()

    private val _addressBarVisible = MutableStateFlow(true)
    val addressBarVisible: StateFlow<Boolean> = _addressBarVisible.asStateFlow()

    private val _activePanel = MutableStateFlow<ActivePanel>(ActivePanel.None)
    val activePanel: StateFlow<ActivePanel> = _activePanel.asStateFlow()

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

    private val _astronomy = MutableStateFlow(AstronomyCalculator.compute())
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

    private val _updateAvailableEvent = MutableSharedFlow<ReleaseAssetInfo>(extraBufferCapacity = 1)
    val updateAvailableEvent = _updateAvailableEvent.asSharedFlow()

    private val _blockedPopupsByTab = MutableStateFlow<Map<String, List<BlockedPopupEntry>>>(emptyMap())
    val blockedPopupsByTab: StateFlow<Map<String, List<BlockedPopupEntry>>> = _blockedPopupsByTab.asStateFlow()

    private val _externalAppNotice = MutableStateFlow<ExternalAppBlockNotice?>(null)
    val externalAppNotice: StateFlow<ExternalAppBlockNotice?> = _externalAppNotice.asStateFlow()

    private var lastReleaseAsset: ReleaseAssetInfo? = null
    private var updateDownloadJob: Job? = null
    private var updateDownloadCancelFlag: AtomicBoolean? = null

    private var geckoViewRef: WeakReference<GeckoView>? = null
    private var lastScrollY: Int = 0
    private var suggestionJob: Job? = null

    val sessionManager = TabSessionManager(
        context = application.applicationContext,
        repository = repository,
        scope = viewModelScope,
        callbacks = this
    )

    init {
        GeckoEngineManager.onAdBlockedListener = { pageUrl, _, _ ->
            viewModelScope.launch {
                val pageHost = PopupBlockerPolicy.canonicalSiteHost(pageUrl)
                val targetTab = _clusterState.value.tabs.firstOrNull {
                    !it.isHomepage && pageHost.isNotBlank() &&
                        PopupBlockerPolicy.canonicalSiteHost(it.url) == pageHost
                } ?: activeTab()?.takeIf { !it.isHomepage }
                if (targetTab != null) {
                    updateTab(targetTab.id) {
                        it.copy(blockedTrackersCount = it.blockedTrackersCount + 1)
                    }
                }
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
            settingsStore.settingsFlow.collect { latest ->
                _settings.value = latest
                if (!settingsReady.isCompleted) {
                    settingsReady.complete(latest)
                    _settingsLoaded.value = true
                }
                GeckoEngineManager.applySettingsLive(latest)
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
            delay(2600L)
            val lastCheck = settingsStore.getLastUpdateCheckMs()
            val now = System.currentTimeMillis()
            if (now - lastCheck >= AppUpdater.AUTO_CHECK_INTERVAL_MS) {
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
        _astronomy.value = AstronomyCalculator.compute(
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
        val resolved = UrlUtils.resolveInput(rawInput, settings.value.searchEngine)
        if (resolved.isBlank()) return
        if (UrlUtils.isExternalScheme(resolved)) {
            ExternalSchemeHandler.openExternalUri(app, resolved) { showToast(it) }
            return
        }
        val tab = activeTab() ?: return
        val prepared = UrlUtils.applyYoutubeMobilePreference(
            UrlUtils.stripTrackingParams(resolved),
            tab.desktopMode
        )
        suggestionJob?.cancel()
        _suggestions.value = emptyList()
        _addressBar.value = AddressBarFocusPolicy.onNavigationCommitted(_addressBar.value, prepared)
        _addressBarVisible.value = true
        _isScrollAtTop.value = true
        updateTab(tab.id) {
            it.copy(
                url = prepared,
                title = UrlUtils.extractHost(prepared).ifBlank { prepared },
                isLoading = true,
                progress = 10,
                hasCrashed = false
            )
        }
        loadUrlWhenSettingsReady(tab.copy(url = prepared), prepared, setActive = true)
        persistNormalTabs()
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
        sessionManager.closeSession(tab.id)
        updateTab(tab.id) {
            it.copy(
                url = "",
                title = if (it.isPrivate) "Private Tab" else "New Tab",
                isLoading = false,
                progress = 0,
                canGoBack = false,
                canGoForward = false,
                hasFirstPaint = false,
                blockedTrackersCount = 0,
                isPopupTab = false,
                openerTabId = null,
                hasPopupUserHistory = false
            )
        }
        _blockedPopupsByTab.value = _blockedPopupsByTab.value - tab.id
        if (_externalAppNotice.value?.tabId == tab.id) {
            _externalAppNotice.value = null
        }
        suggestionJob?.cancel()
        _suggestions.value = emptyList()
        _addressBar.value = AddressBarFocusPolicy.onHomepageShown()
        _addressBarVisible.value = true
        _isScrollAtTop.value = true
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
        _addressBarVisible.value = true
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
        _addressBarVisible.value = true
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
        val newId = UUID.randomUUID().toString()
        _tabSwitchDirection.value = 1
        _clusterState.value = TabGroupManager.openBlankTab(_clusterState.value, isPrivate, newId)
        suggestionJob?.cancel()
        _suggestions.value = emptyList()
        _addressBar.value = AddressBarFocusPolicy.onExplicitNewBlankTab(_addressBar.value)
        _addressBarVisible.value = true
        _activePanel.value = ActivePanel.None
        sessionManager.setActiveTab(newId)
        persistNormalTabs()
    }

    fun switchToTab(tabId: String, directionHint: Int = 0) {
        if (tabId == _clusterState.value.activeTabId) {
            _activePanel.value = ActivePanel.None
            return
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
        _addressBarVisible.value = true
        _isScrollAtTop.value = true
        _activePanel.value = ActivePanel.None
        _showFindBar.value = false
        sessionManager.setActiveTab(tabId)
        if (next != null && !next.isHomepage && sessionManager.getExistingSession(next.id) == null) {
            loadUrlWhenSettingsReady(next, next.url, setActive = true)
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
            exitFullscreen { FullscreenStateMachine.onTabSwitched(it, null) }
        }
        sessionManager.closeSession(tabId)
        _blockedPopupsByTab.value = _blockedPopupsByTab.value - tabId
        if (_externalAppNotice.value?.tabId == tabId) {
            _externalAppNotice.value = null
        }
        var next = TabGroupManager.closeTab(_clusterState.value, tabId)
        if (next.tabs.none { it.isPrivate }) {
            sessionManager.clearPrivatePermissions()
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
            _addressBarVisible.value = true
            sessionManager.setActiveTab(next.activeTabId)
            if (active != null && !active.isHomepage && sessionManager.getExistingSession(active.id) == null) {
                loadUrlWhenSettingsReady(active, active.url, setActive = true)
            }
        }
        persistNormalTabs()
    }

    fun closeOtherTabs(keepTabId: String) {
        val keep = _clusterState.value.tabs.firstOrNull { it.id == keepTabId } ?: return
        val toClose = _clusterState.value.tabs.filter {
            it.id != keepTabId && it.isPrivate == keep.isPrivate && !it.isPinned
        }
        toClose.forEach { sessionManager.closeSession(it.id) }
        val next = TabGroupManager.closeOtherTabs(_clusterState.value, keepTabId)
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
        val tabUrl = activeTab()?.takeIf { !it.isHomepage }?.url.orEmpty()
        _addressBar.value = AddressBarFocusPolicy.onTapAddressBar(_addressBar.value, activeTabUrl = tabUrl)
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
            exitFullscreen { FullscreenStateMachine.onBackPressed(it) }
            sessionManager.getExistingSession(_clusterState.value.activeTabId.orEmpty())?.exitFullScreen()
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
            ActivePanel.Addons, ActivePanel.About -> {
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
        activeTab()?.let { sessionManager.goForward(it.id) }
    }

    fun reloadOrStop() {
        val tab = activeTab() ?: return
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
        val triggered = GeckoEngineManager.triggerReaderModeOnActiveSession()
        if (!triggered) {
            showToast("Open a web page first to use Reader Mode.")
        }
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
        val tab = activeTab() ?: return
        if (tab.isHomepage) return
        openUrlInActiveTab(UrlUtils.buildTranslateUrl(tab.url))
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

    fun downloadDirectLink(url: String) {
        GeckoEngineManager.fetchUrlForDownload(
            context = app,
            settings = settings.value,
            url = url,
            onResponse = { response -> onDownloadResponse(response) },
            onError = { msg -> showToast(msg) }
        )
    }

    // Panels & Shortcuts
    fun setActivePanel(panel: ActivePanel) {
        if (panel is ActivePanel.TabSwitcher) {
            captureActiveThumbnail()
        }
        _activePanel.value = panel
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

    // Settings updates
    fun setSearchEngine(engine: SearchEngine) {
        viewModelScope.launch { settingsStore.setSearchEngine(engine) }
    }

    fun setPrivacyLevel(level: PrivacyLevel) {
        viewModelScope.launch { settingsStore.setPrivacyLevel(level) }
    }

    fun setWebRtcEnabled(enabled: Boolean) {
        viewModelScope.launch { settingsStore.setWebRtcEnabled(enabled) }
    }

    fun setDohProvider(provider: DohProvider, customUri: String? = null) {
        viewModelScope.launch { settingsStore.setDohProvider(provider, customUri) }
    }

    fun setHttpsOnlyEnabled(enabled: Boolean) {
        viewModelScope.launch { settingsStore.setHttpsOnlyEnabled(enabled) }
    }

    fun setThemeMode(mode: LumaThemeMode) {
        viewModelScope.launch { settingsStore.setThemeMode(mode) }
    }

    fun setTextZoom(percent: Int) {
        viewModelScope.launch { settingsStore.setDefaultTextZoom(percent) }
    }

    fun setBlockPopupsEnabled(enabled: Boolean) {
        viewModelScope.launch { settingsStore.setBlockPopupsEnabled(enabled) }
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
    }

    fun checkForUpdates(userInitiated: Boolean) {
        if (userInitiated) {
            _showUpdateDialog.value = true
        }
        when (_updateState.value) {
            is AppUpdateState.Checking,
            is AppUpdateState.Downloading,
            is AppUpdateState.ReadyToInstall -> return
            else -> Unit
        }
        if (!userInitiated && _updateState.value is AppUpdateState.Available) return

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
                            _updateAvailableEvent.tryEmit(outcome.release)
                        }
                    } else {
                        _updateState.value = AppUpdateState.UpToDate(System.currentTimeMillis())
                    }
                }
                is ReleaseCheckOutcome.Failure -> {
                    _updateState.value = if (userInitiated) {
                        AppUpdateState.Error(outcome.message)
                    } else {
                        AppUpdateState.Idle
                    }
                }
            }
        }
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
        if (!AppUpdater.openUnknownAppsSettings(app)) {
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
        exitFullscreen { FullscreenStateMachine.onExitButton(it) }
        if (tabId != null) {
            SafeUtils.safeRun("Fullscreen") {
                sessionManager.getExistingSession(tabId)?.exitFullScreen()
            }
        }
    }

    fun onAppBackgrounded() {
        val prevFsTabId = _fullscreenState.value.fullscreenTabId
        exitFullscreen { FullscreenStateMachine.onAppBackgrounded(it) }
        if (prevFsTabId != null) {
            SafeUtils.safeRun("Fullscreen") {
                sessionManager.getExistingSession(prevFsTabId)?.exitFullScreen()
            }
        }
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
        exitFullscreen { FullscreenStateMachine.onAppResumed(it) }
    }

    fun onAppResumed() {
        val transition = FullscreenStateMachine.onAppResumed(_fullscreenState.value)
        _fullscreenState.value = transition.state
        _fullscreenEffectEvents.tryEmit(transition)
    }

    private fun exitFullscreen(reducer: (FullscreenState) -> FullscreenTransition) {
        val transition = reducer(_fullscreenState.value)
        _fullscreenState.value = transition.state
        _fullscreenEffectEvents.tryEmit(transition)
    }

    private fun captureActiveThumbnail() {
        val tab = activeTab() ?: return
        sessionManager.captureThumbnailIfAllowed(tab, geckoViewRef?.get())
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
        if (wasTab != null && wasTab.url != url) {
            if (_fullscreenState.value.isFullscreen && _fullscreenState.value.fullscreenTabId == tabId) {
                exitFullscreen { FullscreenStateMachine.onPageLoadStarted(it, tabId) }
                SafeUtils.safeRun("Fullscreen") {
                    sessionManager.getExistingSession(tabId)?.exitFullScreen()
                }
            }
        }
        updateTab(tabId) {
            val urlChanged = it.url != url
            it.copy(
                url = url,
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
            _addressBar.value = AddressBarFocusPolicy.onNavigationCommitted(_addressBar.value, url)
        }
        persistNormalTabs()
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
        val newTab = next.tabs.firstOrNull { it.id == newId }
        if (newTab != null) {
            sessionManager.attachPrecreatedSession(newTab, session)
            sessionManager.setActiveTab(newId)
        }
        persistNormalTabs()
    }

    override fun onGeckoFullscreen(tabId: String, entered: Boolean) {
        val transition = FullscreenStateMachine.onGeckoFullScreenChanged(
            current = _fullscreenState.value,
            tabId = tabId,
            activeTabId = _clusterState.value.activeTabId,
            entered = entered
        )
        _fullscreenState.value = transition.state
        _fullscreenEffectEvents.tryEmit(transition)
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
        if (_fullscreenState.value.isFullscreen) return
        _isScrollAtTop.value = scrollY <= 4
        val delta = scrollY - lastScrollY
        lastScrollY = scrollY
        if (scrollY <= 12) {
            _addressBarVisible.value = true
        } else if (delta > 18) {
            _addressBarVisible.value = false
        } else if (delta < -14) {
            _addressBarVisible.value = true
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
        DownloadStreamer.startResponseDownload(
            context = app,
            repository = repository,
            scope = viewModelScope,
            response = response,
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
        GeckoEngineManager.onAdBlockedListener = null
        sessionManager.closeAllSessions()
        super.onCleared()
    }
}
