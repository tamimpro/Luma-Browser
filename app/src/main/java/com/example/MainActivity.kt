package com.example

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.PictureInPictureParams
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.location.LocationManager
import android.net.Uri
import android.os.Bundle
import android.speech.RecognizerIntent
import android.util.Rational
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.example.core.FullscreenEffect
import com.example.core.FullscreenStateMachine
import com.example.core.SafeUtils
import com.example.data.ShortcutEntity
import com.example.engine.AndroidPermRequest
import com.example.engine.DownloadStreamer
import com.example.engine.FileUploadRequest
import com.example.engine.GeckoEngineManager
import com.example.ui.ActivePanel
import com.example.ui.BrowserViewModel
import com.example.ui.components.FloatingAddressBar
import com.example.ui.components.GeckoSurfaceContainer
import com.example.ui.components.LumaMotion
import com.example.ui.components.rememberReducedMotion
import com.example.ui.dialogs.AddonInstallPromptDialog
import com.example.ui.dialogs.BrowserMenuSheet
import com.example.ui.dialogs.ContextMenuSheet
import com.example.ui.dialogs.FindInPageBar
import com.example.ui.dialogs.GroupEditorDialog
import com.example.ui.dialogs.ShortcutEditorDialog
import com.example.ui.dialogs.SitePermissionDialog
import com.example.ui.dialogs.SiteShieldDialog
import com.example.ui.dialogs.WebPromptDialog
import com.example.ui.screens.AboutScreen
import com.example.ui.screens.AddonsScreen
import com.example.ui.screens.BookmarksScreen
import com.example.ui.screens.DownloadsScreen
import com.example.ui.screens.HistoryScreen
import com.example.ui.screens.HomepageScreen
import com.example.ui.screens.QrScannerScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.TabSwitcherScreen
import com.example.ui.theme.LumaBrowserTheme
import java.util.Locale
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private val viewModel: BrowserViewModel by viewModels()
    private var isInPipMode by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleIncomingIntent(intent)

        lifecycleScope.launch {
            viewModel.fullscreenEffectEvents.collect { transition ->
                applyFullscreenEffect(transition.effect)
            }
        }

        setContent {
            val settings by viewModel.settings.collectAsStateWithLifecycle()
            val cluster by viewModel.clusterState.collectAsStateWithLifecycle()
            val activeTab = cluster.tabs.firstOrNull { it.id == cluster.activeTabId } ?: cluster.tabs.firstOrNull()
            val isPrivate = activeTab?.isPrivate == true

            val isSystemDark = androidx.compose.foundation.isSystemInDarkTheme()
            val useLightBars = !isPrivate && (
                settings.themeMode == com.example.core.LumaThemeMode.LUNAR_LIGHT ||
                    (settings.themeMode == com.example.core.LumaThemeMode.DYNAMIC && !isSystemDark)
                )

            // Screenshot protection in Private mode and system bar icon contrast
            LaunchedEffect(isPrivate, useLightBars) {
                SafeUtils.safeRun("WindowFlagSecure") {
                    if (isPrivate) {
                        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                    } else {
                        window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                    }
                    val controller = WindowCompat.getInsetsController(window, window.decorView)
                    controller.isAppearanceLightStatusBars = useLightBars
                    controller.isAppearanceLightNavigationBars = useLightBars
                }
            }

            LumaBrowserTheme(
                themeMode = settings.themeMode,
                isPrivateMode = isPrivate
            ) {
                LumaBrowserRoot(
                    viewModel = viewModel,
                    isInPipMode = isInPipMode,
                    onPinToHomeScreen = { title, url -> pinSiteToAndroidHomeScreen(title, url) },
                    onQueryLocation = { fetchLastKnownLocationAndUpdateAstronomy() }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIncomingIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        viewModel.onAppResumed()
    }

    override fun onStop() {
        super.onStop()
        if (!isInPictureInPictureMode) {
            viewModel.onAppBackgrounded()
        }
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        val fs = viewModel.fullscreenState.value
        val activeTabId = viewModel.clusterState.value.activeTabId
        if (fs.isFullscreen && activeTabId != null) {
            val aspect = fs.storedAspectByTab[activeTabId]
            val rational = if (aspect != null && aspect.isValid) {
                Rational(aspect.width.coerceIn(1, 4096), aspect.height.coerceIn(1, 4096))
            } else {
                Rational(16, 9)
            }
            SafeUtils.safeRun("PiP") {
                viewModel.onEnterPictureInPicture()
                enterPictureInPictureMode(
                    PictureInPictureParams.Builder()
                        .setAspectRatio(rational)
                        .build()
                )
            }
        }
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: Configuration
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        val wasInPip = isInPipMode
        isInPipMode = isInPictureInPictureMode
        if (isInPictureInPictureMode) {
            viewModel.onEnterPictureInPicture()
        } else if (wasInPip) {
            viewModel.onExitedPictureInPicture()
        }
    }

    private fun handleIncomingIntent(intent: Intent?) {
        SafeUtils.safeRun("IncomingIntent") {
            if (intent == null) return@safeRun
            if (intent.action == Intent.ACTION_VIEW) {
                val url = intent.dataString ?: return@safeRun
                viewModel.openUrlInActiveTab(url)
            }
        }
    }

    private fun applyFullscreenEffect(effect: FullscreenEffect) {
        when (effect) {
            is FullscreenEffect.ApplyFullscreen -> {
                SafeUtils.safeRun("FullscreenEffect") {
                    requestedOrientation = FullscreenStateMachine.toAndroidOrientation(effect.orientation)
                    if (effect.keepScreenOn) {
                        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    }
                    if (effect.hideSystemBars) {
                        val controller = WindowCompat.getInsetsController(window, window.decorView)
                        controller.systemBarsBehavior =
                            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                        controller.hide(WindowInsetsCompat.Type.systemBars())
                    }
                }
            }
            is FullscreenEffect.SnapPortraitThenRelease -> {
                SafeUtils.safeRun("FullscreenEffect") {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    val controller = WindowCompat.getInsetsController(window, window.decorView)
                    controller.show(WindowInsetsCompat.Type.systemBars())
                    // Snap to portrait first so watch pages never stay stretched, then release sensor rotation.
                    requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                }
                lifecycleScope.launch {
                    delay(260)
                    if (!viewModel.fullscreenState.value.isFullscreen) {
                        SafeUtils.safeRun("FullscreenEffect") {
                            requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                        }
                    }
                }
            }
            FullscreenEffect.None -> Unit
        }
    }

    @SuppressLint("MissingPermission")
    private fun fetchLastKnownLocationAndUpdateAstronomy() {
        val hasCoarse = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasCoarse) return

        SafeUtils.safeRun("AstronomyLocation") {
            val lm = getSystemService(LocationManager::class.java) ?: return@safeRun
            val providers = listOf(LocationManager.NETWORK_PROVIDER, LocationManager.GPS_PROVIDER)
            val best = providers.mapNotNull { p ->
                SafeUtils.safeCall("AstronomyLocation", null) { lm.getLastKnownLocation(p) }
            }.maxByOrNull { it.time }

            if (best != null) {
                viewModel.refreshAstronomy(
                    latitude = best.latitude,
                    longitude = best.longitude,
                    locationName = String.format(Locale.US, "Device sky (%.2f, %.2f)", best.latitude, best.longitude)
                )
            }
        }
    }

    private fun pinSiteToAndroidHomeScreen(title: String, url: String) {
        SafeUtils.safeRun("PinShortcut") {
            if (!ShortcutManagerCompat.isRequestPinShortcutSupported(this)) {
                viewModel.onShowToast("Launcher does not support pinned shortcuts.")
                return@safeRun
            }
            val launchIntent = Intent(this, MainActivity::class.java).apply {
                action = Intent.ACTION_VIEW
                data = Uri.parse(url)
            }
            val shortcut = ShortcutInfoCompat.Builder(this, "luma_${url.hashCode()}")
                .setShortLabel(title.take(24).ifBlank { "Luma Link" })
                .setLongLabel(title.ifBlank { url })
                .setIcon(IconCompat.createWithResource(this, R.mipmap.ic_launcher_round))
                .setIntent(launchIntent)
                .build()
            ShortcutManagerCompat.requestPinShortcut(this, shortcut, null)
        }
    }
}

@Composable
private fun LumaBrowserRoot(
    viewModel: BrowserViewModel,
    isInPipMode: Boolean,
    onPinToHomeScreen: (String, String) -> Unit,
    onQueryLocation: () -> Unit
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val cluster by viewModel.clusterState.collectAsStateWithLifecycle()
    val addressBar by viewModel.addressBar.collectAsStateWithLifecycle()
    val suggestions by viewModel.suggestions.collectAsStateWithLifecycle()
    val fullscreenState by viewModel.fullscreenState.collectAsStateWithLifecycle()
    val addressBarVisible by viewModel.addressBarVisible.collectAsStateWithLifecycle()
    val activePanel by viewModel.activePanel.collectAsStateWithLifecycle()
    val showFindBar by viewModel.showFindBar.collectAsStateWithLifecycle()
    val findQuery by viewModel.findQuery.collectAsStateWithLifecycle()
    val engineStatus by viewModel.engineStatus.collectAsStateWithLifecycle()
    val astronomy by viewModel.astronomy.collectAsStateWithLifecycle()

    val bookmarks by viewModel.bookmarks.collectAsStateWithLifecycle()
    val history by viewModel.history.collectAsStateWithLifecycle()
    val downloads by viewModel.downloads.collectAsStateWithLifecycle()
    val shortcuts by viewModel.shortcuts.collectAsStateWithLifecycle()
    val addons by viewModel.addons.collectAsStateWithLifecycle()
    val pendingAddonInstall by viewModel.pendingAddonInstall.collectAsStateWithLifecycle()

    val contextMenuRequest by viewModel.contextMenuRequest.collectAsStateWithLifecycle()
    val webPrompt by viewModel.webPrompt.collectAsStateWithLifecycle()
    val sitePermission by viewModel.sitePermission.collectAsStateWithLifecycle()

    val reducedMotion = rememberReducedMotion()
    var showMenuSheet by remember { mutableStateOf(false) }
    var showShieldDialog by remember { mutableStateOf(false) }
    var editingGroup by remember { mutableStateOf<com.example.core.TabGroup?>(null) }
    var showShortcutDialog by remember { mutableStateOf(false) }
    var editingShortcut by remember { mutableStateOf<ShortcutEntity?>(null) }
    var pendingFileRequest by remember { mutableStateOf<FileUploadRequest?>(null) }
    var pendingAndroidPermRequest by remember { mutableStateOf<AndroidPermRequest?>(null) }

    val activeTab = cluster.tabs.firstOrNull { it.id == cluster.activeTabId } ?: cluster.tabs.firstOrNull()
    val activeGroup = activeTab?.groupId?.let { gid -> cluster.groups.firstOrNull { it.id == gid } }
    val groupTabCount = activeGroup?.let { g -> cluster.tabs.count { it.groupId == g.id } } ?: 0
    val tabCountInMode = cluster.tabs.count { it.isPrivate == (activeTab?.isPrivate == true) }
    val isCurrentBookmarked = activeTab != null && !activeTab.isHomepage &&
        bookmarks.any { it.url == activeTab.url }

    val voiceAvailable = remember {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
        intent.resolveActivity(context.packageManager) != null
    }

    val voiceLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val spoken = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
            if (!spoken.isNullOrBlank()) {
                viewModel.openUrlInActiveTab(spoken)
            }
        }
    }

    val singleFileLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        val req = pendingFileRequest
        pendingFileRequest = null
        if (uri != null) req?.onFilesChosen(listOf(uri)) else req?.onCancelled()
    }

    val multiFileLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        val req = pendingFileRequest
        pendingFileRequest = null
        if (uris.isNotEmpty()) req?.onFilesChosen(uris) else req?.onCancelled()
    }

    val androidPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        val req = pendingAndroidPermRequest
        pendingAndroidPermRequest = null
        val allGranted = results.values.all { it }
        req?.onResult(allGranted)
    }

    val locationPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            onQueryLocation()
        } else {
            scope.launch { snackbarHostState.showSnackbar("Location permission declined. Using default sky coordinates.") }
        }
    }

    LaunchedEffect(Unit) {
        launch {
            viewModel.toastEvents.collect { msg ->
                snackbarHostState.showSnackbar(msg)
            }
        }
        launch {
            viewModel.fileUploadEvents.collect { req ->
                pendingFileRequest = req
                if (req.allowMultiple) multiFileLauncher.launch(req.mimeTypes)
                else singleFileLauncher.launch(req.mimeTypes)
            }
        }
        launch {
            viewModel.androidPermEvents.collect { req ->
                pendingAndroidPermRequest = req
                androidPermLauncher.launch(req.permissions)
            }
        }
    }

    BackHandler(
        enabled = fullscreenState.isFullscreen ||
            showMenuSheet ||
            showShieldDialog ||
            contextMenuRequest != null ||
            editingGroup != null ||
            showShortcutDialog ||
            showFindBar ||
            addressBar.isEditing ||
            activePanel != ActivePanel.None ||
            (activeTab != null && !activeTab.isHomepage)
    ) {
        when {
            fullscreenState.isFullscreen -> viewModel.goBack()
            showMenuSheet -> showMenuSheet = false
            showShieldDialog -> showShieldDialog = false
            contextMenuRequest != null -> viewModel.dismissContextMenu()
            editingGroup != null -> editingGroup = null
            showShortcutDialog -> showShortcutDialog = false
            else -> viewModel.goBack()
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) }
    ) { _ ->
        Box(modifier = Modifier.fillMaxSize()) {
            // Main Browser Viewport or Homepage
            if (activeTab == null || activeTab.isHomepage) {
                HomepageScreen(
                    isPrivate = activeTab?.isPrivate == true,
                    themeMode = settings.themeMode,
                    astronomy = astronomy,
                    shortcuts = shortcuts,
                    onTapSearch = { viewModel.onTapAddressBar() },
                    onQrScan = { viewModel.setActivePanel(ActivePanel.QrScanner) },
                    onRequestLocation = {
                        val granted = ContextCompat.checkSelfPermission(
                            context,
                            Manifest.permission.ACCESS_COARSE_LOCATION
                        ) == PackageManager.PERMISSION_GRANTED
                        if (granted) onQueryLocation()
                        else locationPermLauncher.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
                    },
                    onOpenShortcut = { viewModel.openUrlInActiveTab(it.url) },
                    onLongPressShortcut = {
                        editingShortcut = it
                        showShortcutDialog = true
                    },
                    onAddShortcut = {
                        editingShortcut = null
                        showShortcutDialog = true
                    }
                )
            } else {
                GeckoSurfaceContainer(
                    activeTab = activeTab,
                    engineStatus = engineStatus,
                    isFullscreen = fullscreenState.isFullscreen,
                    isInPip = isInPipMode,
                    sessionManager = viewModel.sessionManager,
                    onAttachGeckoView = { viewModel.attachGeckoView(it) },
                    onRetryEngine = { viewModel.retryEngineAndReload() },
                    onGoHome = { viewModel.openHomepageInActiveTab() },
                    onReloadTab = { viewModel.reloadOrStop() },
                    onExitFullscreen = { viewModel.requestExitFullscreen() }
                )
            }

            AnimatedVisibility(
                visible = showFindBar && !fullscreenState.isFullscreen && !isInPipMode,
                enter = fadeIn(LumaMotion.spec(reducedMotion, 180)) +
                    slideInVertically(LumaMotion.spec(reducedMotion, 200)) { -it / 2 },
                exit = fadeOut(LumaMotion.spec(reducedMotion, 150)) +
                    slideOutVertically(LumaMotion.spec(reducedMotion, 160)) { -it / 2 },
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
            ) {
                FindInPageBar(
                    query = findQuery,
                    onQueryChange = { viewModel.updateFindQuery(it) },
                    onNext = { forward -> viewModel.findNext(forward) },
                    onClose = { viewModel.closeFindBar() }
                )
            }

            // Bottom Floating Address Bar (hidden only in fullscreen, PiP, or secondary panels;
            // when scrolled down, FloatingAddressBar itself keeps the Tab + Menu pill visible).
            AnimatedVisibility(
                visible = !fullscreenState.isFullscreen && !isInPipMode && activePanel == ActivePanel.None,
                enter = fadeIn(LumaMotion.spec(reducedMotion, 180)) +
                    slideInVertically(LumaMotion.spec(reducedMotion, 200)) { it / 2 },
                exit = fadeOut(LumaMotion.spec(reducedMotion, 150)) +
                    slideOutVertically(LumaMotion.spec(reducedMotion, 160)) { it / 2 },
                modifier = Modifier.align(Alignment.BottomCenter)
            ) {
                FloatingAddressBar(
                    tab = activeTab,
                    activeGroup = activeGroup,
                    groupTabCount = groupTabCount,
                    tabCountInMode = tabCountInMode,
                    addressBarState = addressBar,
                    suggestions = suggestions,
                    visible = addressBarVisible || (activeTab?.isHomepage == true),
                    voiceAvailable = voiceAvailable,
                    onTapBar = { viewModel.onTapAddressBar() },
                    onSelectionApplied = { viewModel.onAddressSelectionApplied() },
                    onTextChange = { viewModel.onAddressTextChanged(it) },
                    onSubmitUrl = { viewModel.openUrlInActiveTab(it) },
                    onDismissEditing = { viewModel.dismissAddressEditing() },
                    onVoiceSearch = {
                        SafeUtils.safeRun("VoiceSearch") {
                            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                                putExtra(
                                    RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                                    RecognizerIntent.LANGUAGE_MODEL_WEB_SEARCH
                                )
                            }
                            voiceLauncher.launch(intent)
                        }
                    },
                    onQrScan = { viewModel.setActivePanel(ActivePanel.QrScanner) },
                    onBack = { viewModel.goBack() },
                    onForward = { viewModel.goForward() },
                    onReloadOrStop = { viewModel.reloadOrStop() },
                    onTapShield = { showShieldDialog = true },
                    onOpenTabSwitcher = {
                        viewModel.setActivePanel(ActivePanel.TabSwitcher())
                    },
                    onOpenMenu = { showMenuSheet = true },
                    onTapGroupChip = { gid ->
                        viewModel.setActivePanel(ActivePanel.TabSwitcher(focusGroupId = gid))
                    },
                    onLongPressGroupChip = { group -> editingGroup = group },
                    onCycleGroupTab = { viewModel.cycleCurrentGroupTab() }
                )
            }

            // Secondary Full-Screen Panels with smooth fade + vertical motion
            AnimatedContent(
                targetState = activePanel,
                transitionSpec = {
                    (fadeIn(LumaMotion.spec(reducedMotion, 210)) +
                        slideInVertically(LumaMotion.spec(reducedMotion, 220)) { it / 14 })
                        .togetherWith(
                            fadeOut(LumaMotion.spec(reducedMotion, 160)) +
                                slideOutVertically(LumaMotion.spec(reducedMotion, 160)) { it / 18 }
                        )
                },
                label = "activePanel"
            ) { panel ->
                when (panel) {
                    ActivePanel.None -> Unit
                    is ActivePanel.TabSwitcher -> {
                        TabSwitcherScreen(
                            cluster = cluster,
                            initialPrivate = activeTab?.isPrivate == true,
                            onSelectTab = { viewModel.switchToTab(it) },
                            onNewTab = { priv -> viewModel.openExplicitNewBlankTab(priv) },
                            onCloseTab = { viewModel.closeTab(it) },
                            onCloseOthers = { viewModel.closeOtherTabs(it) },
                            onDuplicateTab = { viewModel.duplicateTab(it) },
                            onTogglePin = { viewModel.togglePinTab(it) },
                            onToggleGroupCollapse = { viewModel.toggleGroupCollapsed(it) },
                            onEditGroup = { editingGroup = it },
                            onOpenSettings = { viewModel.setActivePanel(ActivePanel.Settings) },
                            onDismiss = { viewModel.setActivePanel(ActivePanel.None) }
                        )
                    }
                    ActivePanel.Bookmarks -> {
                        BookmarksScreen(
                            bookmarks = bookmarks,
                            onOpenUrl = {
                                viewModel.setActivePanel(ActivePanel.None)
                                viewModel.openUrlInActiveTab(it)
                            },
                            onDelete = { id ->
                                scope.launch { (context.applicationContext as LumaApplication).repository.deleteBookmark(id) }
                            },
                            onBack = { viewModel.setActivePanel(ActivePanel.None) }
                        )
                    }
                    ActivePanel.History -> {
                        HistoryScreen(
                            history = history,
                            onOpenUrl = {
                                viewModel.setActivePanel(ActivePanel.None)
                                viewModel.openUrlInActiveTab(it)
                            },
                            onDelete = { id ->
                                scope.launch { (context.applicationContext as LumaApplication).repository.deleteHistoryItem(id) }
                            },
                            onClearAll = {
                                scope.launch { (context.applicationContext as LumaApplication).repository.clearHistory() }
                            },
                            onBack = { viewModel.setActivePanel(ActivePanel.None) }
                        )
                    }
                    ActivePanel.Downloads -> {
                        DownloadsScreen(
                            downloads = downloads,
                            onOpenDownload = { item ->
                                DownloadStreamer.openDownloadedFile(context, item.localUri, item.mimeType) { msg ->
                                    scope.launch { snackbarHostState.showSnackbar(msg) }
                                }
                            },
                            onDelete = { id ->
                                scope.launch { (context.applicationContext as LumaApplication).repository.deleteDownload(id) }
                            },
                            onClearAll = {
                                scope.launch { (context.applicationContext as LumaApplication).repository.clearDownloads() }
                            },
                            onBack = { viewModel.setActivePanel(ActivePanel.None) }
                        )
                    }
                    ActivePanel.Settings -> {
                        SettingsScreen(
                            settings = settings,
                            onSelectSearchEngine = { viewModel.setSearchEngine(it) },
                            onSelectPrivacyLevel = { viewModel.setPrivacyLevel(it) },
                            onSetWebRtc = { viewModel.setWebRtcEnabled(it) },
                            onSelectDoh = { provider, custom -> viewModel.setDohProvider(provider, custom) },
                            onSetHttpsOnly = { viewModel.setHttpsOnlyEnabled(it) },
                            onSelectTheme = { viewModel.setThemeMode(it) },
                            onSetTextZoom = { viewModel.setTextZoom(it) },
                            onClearData = { h, c, ca, s -> viewModel.clearBrowsingData(h, c, ca, s) },
                            onOpenAddons = { viewModel.setActivePanel(ActivePanel.Addons) },
                            onOpenAbout = { viewModel.setActivePanel(ActivePanel.About) },
                            onBack = { viewModel.setActivePanel(ActivePanel.None) }
                        )
                    }
                    ActivePanel.Addons -> {
                        LaunchedEffect(Unit) {
                            GeckoEngineManager.refreshExtensions()
                        }
                        AddonsScreen(
                            addons = addons,
                            onInstallUrl = { url ->
                                GeckoEngineManager.installExtensionFromUrl(context, settings, url) { _, msg ->
                                    scope.launch { snackbarHostState.showSnackbar(msg) }
                                }
                            },
                            onInstallUblock = {
                                GeckoEngineManager.installExtensionFromUrl(
                                    context,
                                    settings,
                                    GeckoEngineManager.UBLOCK_ORIGIN_XPI_URL
                                ) { _, msg ->
                                    scope.launch { snackbarHostState.showSnackbar(msg) }
                                }
                            },
                            onToggleAddon = { info, enable ->
                                GeckoEngineManager.setExtensionEnabled(info, enable) { }
                            },
                            onUninstallAddon = { info ->
                                GeckoEngineManager.uninstallExtension(info) { }
                            },
                            onOpenOptions = { optUrl ->
                                viewModel.setActivePanel(ActivePanel.None)
                                viewModel.openLinkInNewTab(optUrl, isPrivate = false, switchTo = true)
                            },
                            onBack = { viewModel.setActivePanel(ActivePanel.Settings) }
                        )
                    }
                    ActivePanel.QrScanner -> {
                        QrScannerScreen(
                            onCodeScanned = { code ->
                                viewModel.setActivePanel(ActivePanel.None)
                                viewModel.openUrlInActiveTab(code)
                            },
                            onBack = { viewModel.setActivePanel(ActivePanel.None) }
                        )
                    }
                    ActivePanel.About -> {
                        AboutScreen(onBack = { viewModel.setActivePanel(ActivePanel.Settings) })
                    }
                }
            }
        }
    }

    // Sheets & Dialogs
    if (showShieldDialog) {
        SiteShieldDialog(
            tab = activeTab,
            settings = settings,
            onDismiss = { showShieldDialog = false },
            onOpenSettings = { viewModel.setActivePanel(ActivePanel.Settings) }
        )
    }

    if (showMenuSheet) {
        BrowserMenuSheet(
            tab = activeTab,
            isBookmarked = isCurrentBookmarked,
            onDismiss = { showMenuSheet = false },
            onNewTab = { viewModel.openExplicitNewBlankTab(false) },
            onNewPrivateTab = { viewModel.openExplicitNewBlankTab(true) },
            onGoHome = { viewModel.openHomepageInActiveTab() },
            onToggleBookmark = { viewModel.toggleBookmarkForCurrent() },
            onOpenBookmarks = { viewModel.setActivePanel(ActivePanel.Bookmarks) },
            onOpenHistory = { viewModel.setActivePanel(ActivePanel.History) },
            onOpenDownloads = { viewModel.setActivePanel(ActivePanel.Downloads) },
            onOpenAddons = { viewModel.setActivePanel(ActivePanel.Addons) },
            onOpenQr = { viewModel.setActivePanel(ActivePanel.QrScanner) },
            onFindInPage = { viewModel.openFindBar() },
            onToggleDesktopMode = { viewModel.toggleDesktopMode() },
            onToggleReaderMode = { viewModel.toggleReaderMode() },
            onTranslatePage = { viewModel.translateCurrentPage() },
            onSaveAsPdf = { viewModel.saveCurrentPageAsPdf() },
            onPinToHomeScreen = {
                if (activeTab != null && !activeTab.isHomepage) {
                    onPinToHomeScreen(activeTab.title, activeTab.url)
                }
            },
            onShare = {
                if (activeTab != null && !activeTab.isHomepage) {
                    viewModel.shareUrl(activeTab.url, activeTab.title)
                }
            },
            onCopyLink = {
                if (activeTab != null && !activeTab.isHomepage) {
                    viewModel.copyToClipboard(activeTab.url)
                }
            },
            onOpenSettings = { viewModel.setActivePanel(ActivePanel.Settings) }
        )
    }

    contextMenuRequest?.let { req ->
        val isPriv = activeTab?.isPrivate == true
        val otherGroups = cluster.groups.filter {
            it.isPrivate == isPriv && it.id != activeTab?.groupId
        }
        ContextMenuSheet(
            request = req,
            availableGroups = otherGroups,
            onDismiss = { viewModel.dismissContextMenu() },
            onOpenNewTab = { url -> viewModel.openLinkInNewTab(url, isPrivate = isPriv, switchTo = false) },
            onOpenInGroup = { url -> viewModel.openLinkInGroup(url) },
            onOpenInSpecificGroup = { gid, url -> viewModel.openLinkInSpecificGroup(gid, url) },
            onOpenPrivateTab = { url -> viewModel.openLinkInNewTab(url, isPrivate = true, switchTo = false) },
            onCopyLink = { url -> viewModel.copyToClipboard(url) },
            onShare = { url -> viewModel.shareUrl(url) },
            onDownload = { url -> viewModel.downloadDirectLink(url) }
        )
    }

    webPrompt?.let { prompt ->
        WebPromptDialog(prompt = prompt, onDismiss = { viewModel.dismissWebPrompt() })
    }

    sitePermission?.let { req ->
        SitePermissionDialog(request = req, onDismiss = { viewModel.dismissSitePermission() })
    }

    pendingAddonInstall?.let { req ->
        AddonInstallPromptDialog(
            request = req,
            onDecision = { allow -> GeckoEngineManager.dismissPendingInstall(allow) }
        )
    }

    editingGroup?.let { group ->
        GroupEditorDialog(
            group = group,
            onDismiss = { editingGroup = null },
            onRename = { newName -> viewModel.renameGroup(group.id, newName) },
            onRecolor = { color -> viewModel.recolorGroup(group.id, color) },
            onUngroup = { viewModel.ungroup(group.id) }
        )
    }

    if (showShortcutDialog) {
        ShortcutEditorDialog(
            existing = editingShortcut,
            onDismiss = { showShortcutDialog = false },
            onSave = { title, url ->
                val cur = editingShortcut
                if (cur == null) {
                    viewModel.addShortcut(title, url)
                } else {
                    viewModel.updateShortcut(cur.copy(title = title, url = url))
                }
            },
            onDelete = editingShortcut?.let { cur ->
                { viewModel.deleteShortcut(cur.id) }
            }
        )
    }
}
