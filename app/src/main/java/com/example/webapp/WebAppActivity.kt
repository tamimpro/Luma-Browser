package com.example.webapp

import android.Manifest
import android.app.ActivityManager
import android.app.PictureInPictureParams
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import android.util.Rational
import android.view.OrientationEventListener
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryAlert
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.OpenInBrowser
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.example.MainActivity
import com.example.core.AmbientVfxMode
import com.example.core.AodVisualPolicy
import com.example.core.BackgroundPlaybackPolicy
import com.example.core.BrowserSettings
import com.example.core.FullscreenOrientation
import com.example.core.GoogleDomainPolicy
import com.example.core.InstalledWebApp
import com.example.core.OrientationAction
import com.example.core.OrientationController
import com.example.core.OrientationOwner
import com.example.core.PreFullscreenOrientationSnapshot
import com.example.core.PullToRefreshPolicy
import com.example.core.SafeUtils
import com.example.core.ScopeNavigationDecision
import com.example.core.WebAppDisplayMode
import com.example.core.WebAppPolicy
import com.example.data.SettingsStore
import com.example.data.WebAppRegistry
import com.example.engine.GeckoEngineManager
import com.example.media.AodVisualActivity
import com.example.media.BatteryOptimizationHelper
import com.example.media.MediaPlaybackBridge
import com.example.ui.theme.LumaBrowserTheme
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.json.JSONObject
import org.mozilla.geckoview.AllowOrDeny
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoSessionSettings
import org.mozilla.geckoview.GeckoView
import org.mozilla.geckoview.MediaSession
import kotlin.math.roundToInt

/**
 * Standalone app-mode Activity for installed web apps and pinned Home screen shortcuts.
 * Reuses the warm process-wide GeckoRuntime with NO URL bar, NO tab strip, and NO bottom toolbar.
 * Gives each shortcut its own Recents task via documentLaunchMode="intoExisting".
 */
class WebAppActivity : ComponentActivity() {
    companion object {
        const val ACTION_LAUNCH_WEB_APP = "com.example.action.LAUNCH_WEB_APP"
        const val EXTRA_WEB_APP_ID = "extra_web_app_id"
        const val EXTRA_START_URL = "extra_start_url"
    }

    private val orientationController = OrientationController()
    private var portraitHoldListener: OrientationEventListener? = null
    private var orientationWatchdogJob: Job? = null
    private var videoWidth: Int = 0
    private var videoHeight: Int = 0
    private var activityResumed: Boolean = false
    private var previousVideoStateListener: ((JSONObject) -> Unit)? = null
    private var standaloneVideoStateListener: ((JSONObject) -> Unit)? = null
    private var activeApp: InstalledWebApp? = null
    private var activeBitmap: Bitmap? = null
    private var geckoSession: GeckoSession? = null
    private var geckoViewRef: GeckoView? = null
    private var activeMediaSession: MediaSession? = null
    private var screenOffReceiverRegistered = false
    private var currentUrl: String = ""
    private var canGoBack: Boolean = false
    private var isFullscreen: Boolean = false
    private var crashRecoveryAttempts: Int = 0
    private var showAppMenu = mutableStateOf(false)
    private var showRemoveConfirm = mutableStateOf(false)
    private var showSplash = mutableStateOf(true)
    private var isInPip = mutableStateOf(false)
    private var isRefreshing = mutableStateOf(false)
    private var pageAtTop = mutableStateOf(true)
    private var pageIsShorts = mutableStateOf(false)
    private var pageDraggingMedia = mutableStateOf(false)
    private var currentUrlState = mutableStateOf("")
    private var missingPermissionSummary = mutableStateOf<String?>(null)
    private var permissionBannerDismissed = mutableStateOf(false)
    private var showPermissionDialog = mutableStateOf(false)
    private var currentSettings = BrowserSettings()
    private var refreshResetJob: Job? = null
    private var splashFailsafeJob: Job? = null
    private var previousScrollMetricsListener: ((String, Int, Boolean, Boolean, Boolean) -> Unit)? = null
    private var standaloneScrollMetricsListener: ((String, Int, Boolean, Boolean, Boolean) -> Unit)? = null

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { _ ->
        refreshBackgroundPermissionStatus()
    }

    private val screenOffReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action != Intent.ACTION_SCREEN_OFF) return
            val app = activeApp ?: return
            val media = MediaPlaybackBridge.mediaInfo.value
            val isThisAppMedia = media.tabId == app.id
            val isYtOrMusic = app.isYouTubeOptimized ||
                GoogleDomainPolicy.isYoutubeHost(currentUrl.ifBlank { app.startUrl })
            if (!isThisAppMedia || !isYtOrMusic) return
            val pm = getSystemService(PowerManager::class.java)
            val shouldShowAod = AodVisualPolicy.shouldShowAodVisual(
                settingEnabled = currentSettings.aodAudioVisualEnabled,
                isPlaying = media.isPlaying,
                isYoutubeActive = isYtOrMusic,
                isScreenOffOrLocked = true,
                isPowerSaveActive = pm?.isPowerSaveMode == true
            )
            if (shouldShowAod) {
                AodVisualActivity.launchIfAllowed(
                    context = this@WebAppActivity,
                    mode = AmbientVfxMode.AOD,
                    settingEnabled = currentSettings.aodAudioVisualEnabled
                )
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        applyOrientationAction(orientationController.resetOnColdStart("webapp_cold_start"))
        WebAppRegistry.ensureLoaded(this)

        val resolved = resolveAppFromIntent(intent)
        if (resolved == null) {
            finish()
            return
        }
        activeApp = resolved
        currentUrl = resolved.startUrl
        currentUrlState.value = resolved.startUrl
        pageIsShorts.value = PullToRefreshPolicy.isShortsUrl(resolved.startUrl)
        WebAppRegistry.markOpened(this, resolved.id)

        val iconBmp = WebAppRegistry.loadCachedIconOrMonogram(this, resolved)
        activeBitmap = iconBmp
        applyTaskDescription(resolved, iconBmp)
        applySystemBarAppearance(resolved)
        installVideoAspectListener()
        installScrollMetricsListener()
        refreshBackgroundPermissionStatus()
        // Bounded splash failsafe guarantees the shortcut can never freeze behind the splash screen.
        splashFailsafeJob?.cancel()
        splashFailsafeJob = lifecycleScope.launch {
            delay(2500L)
            showSplash.value = false
        }
        if (!screenOffReceiverRegistered) {
            SafeUtils.safeRun("WebAppActivity") {
                ContextCompat.registerReceiver(
                    this,
                    screenOffReceiver,
                    IntentFilter(Intent.ACTION_SCREEN_OFF),
                    ContextCompat.RECEIVER_NOT_EXPORTED
                )
                screenOffReceiverRegistered = true
            }
        }

        lifecycleScope.launch {
            val loadedSettings = runCatching {
                SettingsStore(applicationContext).settingsFlow.first()
            }.getOrDefault(BrowserSettings())
            currentSettings = loadedSettings
            MediaPlaybackBridge.backgroundPlayEnabled = loadedSettings.backgroundPlayEnabled
            MediaPlaybackBridge.aodVfxEnabled = loadedSettings.aodAudioVisualEnabled
            MediaPlaybackBridge.lockScreenVfxEnabled = loadedSettings.lockScreenVfxEnabled
            refreshBackgroundPermissionStatus()
            ensureSessionReady(resolved, loadedSettings)
            setContent {
                LumaBrowserTheme(themeMode = loadedSettings.themeMode, isPrivateMode = false) {
                    WebAppStandaloneContent(
                        app = resolved,
                        iconBitmap = iconBmp,
                        showSplash = showSplash.value,
                        isFullscreen = isFullscreen,
                        isInPip = isInPip.value,
                        isRefreshing = isRefreshing.value,
                        isAtTop = pageAtTop.value,
                        isShortsPage = pageIsShorts.value,
                        isVideoOrOverlayDragging = pageDraggingMedia.value,
                        currentUrl = currentUrlState.value,
                        showAppMenu = showAppMenu.value,
                        showRemoveConfirm = showRemoveConfirm.value,
                        permissionBannerText = if (!permissionBannerDismissed.value) missingPermissionSummary.value else null,
                        showPermissionDialog = showPermissionDialog.value,
                        onAttachGeckoView = { view ->
                            geckoViewRef = view
                            geckoSession?.let { sess ->
                                if (view.session !== sess) {
                                    view.setSession(sess)
                                }
                            }
                        },
                        onBackPressed = { handleAppBack() },
                        onRevealMenu = { showAppMenu.value = true },
                        onDismissMenu = { showAppMenu.value = false },
                        onReload = {
                            showAppMenu.value = false
                            triggerReloadWithIndicator()
                        },
                        onOpenInBrowser = {
                            showAppMenu.value = false
                            openInNormalBrowser(currentUrl.ifBlank { resolved.startUrl })
                        },
                        onRequestRemove = {
                            showAppMenu.value = false
                            showRemoveConfirm.value = true
                        },
                        onDismissRemove = { showRemoveConfirm.value = false },
                        onConfirmRemove = {
                            showRemoveConfirm.value = false
                            WebAppRegistry.remove(this@WebAppActivity, resolved.id)
                            finishAndRemoveTask()
                        },
                        onDismissPermissionBanner = { permissionBannerDismissed.value = true },
                        onOpenPermissionDialog = { showPermissionDialog.value = true },
                        onDismissPermissionDialog = { showPermissionDialog.value = false },
                        onGrantBackgroundPermissions = {
                            showPermissionDialog.value = false
                            requestMissingBackgroundPermissions()
                        }
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val resolved = resolveAppFromIntent(intent) ?: return
        activeApp = resolved
        WebAppRegistry.markOpened(this, resolved.id)
        val iconBmp = WebAppRegistry.loadCachedIconOrMonogram(this, resolved)
        activeBitmap = iconBmp
        applyTaskDescription(resolved, iconBmp)
        // Warm resume: avoid reloading if the session is already alive in this task.
        if (geckoSession == null) {
            ensureSessionReady(resolved, currentSettings)
        } else {
            activeMediaSession?.let { bindStandaloneMediaCommands(it) }
        }
        refreshBackgroundPermissionStatus()
    }

    override fun onResume() {
        super.onResume()
        activityResumed = true
        activeApp?.let { GeckoEngineManager.notifyStandaloneAppMode(true, currentUrl.ifBlank { it.startUrl }) }
        refreshBackgroundPermissionStatus()
        runOrientationWatchdogOnce("webapp_on_resume")
    }

    override fun onPause() {
        activityResumed = false
        // Keep standalone app mode active during screen-off/background playback so music never drops.
        if (!isFullscreen && !isInPip.value) {
            runOrientationWatchdogOnce("webapp_on_pause")
        }
        super.onPause()
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        val pm = getSystemService(PowerManager::class.java)
        val am = getSystemService(ActivityManager::class.java)
        val thermalSevere = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            (pm?.currentThermalStatus ?: PowerManager.THERMAL_STATUS_NONE) >= PowerManager.THERMAL_STATUS_SEVERE
        } else {
            false
        }
        GeckoEngineManager.onTrimMemory(
            level = level,
            isLowRamDevice = am?.isLowRamDevice == true,
            isPowerSaveMode = pm?.isPowerSaveMode == true,
            thermalStatusSevereOrHigher = thermalSevere
        )
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (!isFullscreen && !isInPip.value) {
            runOrientationWatchdogOnce("webapp_on_config")
        }
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        isInPip.value = isInPictureInPictureMode
        if (isInPictureInPictureMode) {
            val action = orientationController.forceReleaseToDefault("webapp_enter_pip")
            applyOrientationAction(action)
        } else if (!isFullscreen) {
            runOrientationWatchdogOnce("webapp_exit_pip")
        }
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (isFullscreen && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && currentSettings.backgroundPlayEnabled) {
            SafeUtils.safeRun("WebAppActivity") {
                val aspect = if (videoWidth > 0 && videoHeight > 0) {
                    val ratio = videoWidth.toFloat() / videoHeight.toFloat()
                    if (ratio in 0.42f..2.39f) Rational(videoWidth, videoHeight) else Rational(16, 9)
                } else {
                    Rational(16, 9)
                }
                val params = PictureInPictureParams.Builder()
                    .setAspectRatio(aspect)
                    .build()
                enterPictureInPictureMode(params)
            }
        }
    }

    override fun onDestroy() {
        splashFailsafeJob?.cancel()
        splashFailsafeJob = null
        refreshResetJob?.cancel()
        refreshResetJob = null
        stopOrientationWatchdog()
        disablePortraitHoldListener()
        if (screenOffReceiverRegistered) {
            SafeUtils.safeRun("WebAppActivity") { unregisterReceiver(screenOffReceiver) }
            screenOffReceiverRegistered = false
        }
        if (GeckoEngineManager.onVideoStateListener === standaloneVideoStateListener) {
            GeckoEngineManager.onVideoStateListener = previousVideoStateListener
        }
        standaloneVideoStateListener = null
        previousVideoStateListener = null
        if (GeckoEngineManager.onStandaloneScrollMetricsListener === standaloneScrollMetricsListener) {
            GeckoEngineManager.onStandaloneScrollMetricsListener = previousScrollMetricsListener
        }
        standaloneScrollMetricsListener = null
        previousScrollMetricsListener = null
        if (isFinishing) {
            activeApp?.let { GeckoEngineManager.notifyStandaloneAppMode(false, it.startUrl) }
            val appId = activeApp?.id
            if (appId != null && MediaPlaybackBridge.mediaInfo.value.tabId == appId) {
                MediaPlaybackBridge.clearTrackTransition()
                MediaPlaybackBridge.stopService(applicationContext)
            }
            activeMediaSession = null
            val action = orientationController.forceReleaseToDefault("webapp_destroy")
            applyOrientationAction(action)
            SafeUtils.safeRun("WebAppActivity") {
                geckoViewRef?.releaseSession()
                geckoViewRef = null
                geckoSession?.close()
                geckoSession = null
            }
        }
        super.onDestroy()
    }

    private fun resolveAppFromIntent(intent: Intent?): InstalledWebApp? {
        val id = intent?.getStringExtra(EXTRA_WEB_APP_ID)?.trim().orEmpty()
        if (id.isNotBlank()) {
            WebAppRegistry.findById(this, id)?.let { return it }
        }
        val startUrl = intent?.getStringExtra(EXTRA_START_URL)?.trim()
            ?.takeIf { WebAppPolicy.isSupportedShortcutUrl(it) }
            ?: return null
        return WebAppPolicy.buildFromPage(
            pageUrl = startUrl,
            pageTitle = "",
            customName = "",
            manifest = null
        )
    }

    private fun ensureSessionReady(app: InstalledWebApp, settings: BrowserSettings) {
        if (geckoSession != null) return
        val runtime = GeckoEngineManager.getOrCreateRuntime(applicationContext, settings) ?: return
        val initialUseTp = GoogleDomainPolicy.shouldEnableTrackingProtection(
            app.startUrl,
            settings.privacyLevel,
            null
        )
        val initialDesktopUa = com.example.core.YouTubeMusicPolicy.shouldUseDesktopModeForYouTubeMusic(
            urlOrHost = app.startUrl,
            tabDesktopMode = false
        )
        val sessionSettings = GeckoSessionSettings.Builder()
            .usePrivateMode(false)
            .useTrackingProtection(initialUseTp)
            .userAgentMode(
                if (initialDesktopUa) GeckoSessionSettings.USER_AGENT_MODE_DESKTOP
                else GeckoSessionSettings.USER_AGENT_MODE_MOBILE
            )
            .build()
        val session = GeckoSession(sessionSettings)

        session.navigationDelegate = object : GeckoSession.NavigationDelegate {
            override fun onLocationChange(session: GeckoSession, url: String?, perms: List<GeckoSession.PermissionDelegate.ContentPermission>, hasUserGesture: Boolean) {
                if (!url.isNullOrBlank()) {
                    currentUrl = url
                    currentUrlState.value = url
                    pageIsShorts.value = PullToRefreshPolicy.isShortsUrl(url)
                    pageAtTop.value = true
                    val useTp = GoogleDomainPolicy.shouldEnableTrackingProtection(
                        url,
                        currentSettings.privacyLevel,
                        null
                    )
                    if (session.settings.useTrackingProtection != useTp) {
                        session.settings.useTrackingProtection = useTp
                    }
                    val targetUaMode = if (
                        com.example.core.YouTubeMusicPolicy.shouldUseDesktopModeForYouTubeMusic(url, false)
                    ) {
                        GeckoSessionSettings.USER_AGENT_MODE_DESKTOP
                    } else {
                        GeckoSessionSettings.USER_AGENT_MODE_MOBILE
                    }
                    if (session.settings.userAgentMode != targetUaMode) {
                        session.settings.userAgentMode = targetUaMode
                    }
                    if (activityResumed) {
                        GeckoEngineManager.notifyStandaloneAppMode(true, url)
                    }
                }
            }

            override fun onCanGoBack(session: GeckoSession, canGoBack: Boolean) {
                this@WebAppActivity.canGoBack = canGoBack
            }

            override fun onLoadRequest(
                session: GeckoSession,
                request: GeckoSession.NavigationDelegate.LoadRequest
            ): GeckoResult<AllowOrDeny>? {
                val target = request.uri
                if (target.startsWith("about:") || target.startsWith("blob:") || target.startsWith("data:")) {
                    return GeckoResult.fromValue(AllowOrDeny.ALLOW)
                }
                return when (WebAppPolicy.evaluateNavigation(app, target)) {
                    ScopeNavigationDecision.STAY_IN_APP_MODE,
                    ScopeNavigationDecision.ALLOW_AUTH_IN_APP_RETURN -> {
                        GeckoResult.fromValue(AllowOrDeny.ALLOW)
                    }
                    ScopeNavigationDecision.OPEN_IN_BROWSER_TAB -> {
                        openInNormalBrowser(target)
                        GeckoResult.fromValue(AllowOrDeny.DENY)
                    }
                }
            }
        }

        session.progressDelegate = object : GeckoSession.ProgressDelegate {
            override fun onPageStop(session: GeckoSession, success: Boolean) {
                finishRefreshingIndicator()
                showSplash.value = false
            }

            override fun onProgressChange(session: GeckoSession, progress: Int) {
                if (progress >= 100) {
                    finishRefreshingIndicator()
                }
            }
        }

        session.contentDelegate = object : GeckoSession.ContentDelegate {
            override fun onFirstComposite(session: GeckoSession) {
                showSplash.value = false
            }

            override fun onFirstContentfulPaint(session: GeckoSession) {
                showSplash.value = false
            }

            override fun onCrash(session: GeckoSession) {
                recoverCrashedOrKilledSession(app, session)
            }

            override fun onKill(session: GeckoSession) {
                recoverCrashedOrKilledSession(app, session)
            }

            override fun onFullScreen(session: GeckoSession, fullScreen: Boolean) {
                if (fullScreen) {
                    val snapshot = capturePreFullscreenSnapshot()
                    isFullscreen = true
                    val targetOrientation = resolveStandaloneFullscreenOrientation()
                    if (!isInMultiWindowMode) {
                        val action = orientationController.requestFullscreenOrientation(
                            owner = OrientationOwner.BROWSER_FULLSCREEN,
                            targetOrientation = targetOrientation,
                            reason = "webapp_fullscreen_enter",
                            preLockSnapshot = snapshot,
                            isInMultiWindow = isInMultiWindowMode
                        )
                        applyOrientationAction(action)
                    }
                    window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    applyDisplayCutoutMode(true)
                    applyImmersiveMode(true)
                    GeckoEngineManager.notifyFullscreenState(true)
                    GeckoEngineManager.sendVideoCommand("request_state")
                } else {
                    isFullscreen = false
                    window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    applyDisplayCutoutMode(false)
                    applyImmersiveMode(app.displayMode == WebAppDisplayMode.FULLSCREEN)
                    val action = orientationController.releaseOwner(
                        owner = OrientationOwner.BROWSER_FULLSCREEN,
                        reason = "webapp_fullscreen_exit",
                        isInMultiWindow = isInMultiWindowMode,
                        nowMs = SystemClock.elapsedRealtime(),
                        immediateDefault = isInMultiWindowMode
                    )
                    applyOrientationAction(action)
                    GeckoEngineManager.notifyFullscreenState(false)
                    window.decorView.post {
                        window.decorView.requestApplyInsets()
                        window.decorView.requestLayout()
                    }
                }
            }
        }

        session.mediaSessionDelegate = createStandaloneMediaDelegate(app)
        session.open(runtime)
        session.loadUri(app.startUrl)
        geckoSession = session
        GeckoEngineManager.notifyStandaloneAppMode(true, app.startUrl)
        if (app.displayMode == WebAppDisplayMode.FULLSCREEN) {
            applyImmersiveMode(true)
        }
    }

    private fun bindStandaloneMediaCommands(mediaSession: MediaSession) {
        activeMediaSession = mediaSession
        MediaPlaybackBridge.onPlayCommand = { SafeUtils.safeRun("WebAppActivity") { mediaSession.play() } }
        MediaPlaybackBridge.onPauseCommand = { SafeUtils.safeRun("WebAppActivity") { mediaSession.pause() } }
        MediaPlaybackBridge.onStopCommand = { SafeUtils.safeRun("WebAppActivity") { mediaSession.stop() } }
        MediaPlaybackBridge.onNextCommand = {
            MediaPlaybackBridge.beginTrackTransition()
            SafeUtils.safeRun("WebAppActivity") { mediaSession.nextTrack() }
        }
        MediaPlaybackBridge.onPreviousCommand = {
            MediaPlaybackBridge.beginTrackTransition()
            SafeUtils.safeRun("WebAppActivity") { mediaSession.previousTrack() }
        }
        MediaPlaybackBridge.onOpenPlayerCommand = {
            SafeUtils.safeRun("WebAppActivity") {
                GeckoEngineManager.sendVideoCommand("ytm_open_player")
            }
        }
        MediaPlaybackBridge.onSeekToCommand = { posSec ->
            SafeUtils.safeRun("WebAppActivity") { mediaSession.seekTo(posSec.coerceAtLeast(0.0), false) }
        }
        MediaPlaybackBridge.onDuckCommand = { factor ->
            SafeUtils.safeRun("WebAppActivity") {
                GeckoEngineManager.sendVideoCommand("set_ducked", factor.coerceIn(0.05f, 1.0f).toDouble())
            }
        }
        MediaPlaybackBridge.onUnduckCommand = {
            SafeUtils.safeRun("WebAppActivity") {
                GeckoEngineManager.sendVideoCommand("unduck", 1.0)
            }
        }
        MediaPlaybackBridge.onRecoverAudioCommand = { positionMs, wasPlaying ->
            SafeUtils.safeRun("WebAppActivity") {
                val posSec = positionMs.coerceAtLeast(0L) / 1000.0
                val sent = GeckoEngineManager.sendVideoCommand(
                    command = "recover_video",
                    value = posSec,
                    wasPlaying = wasPlaying
                )
                if (!sent && wasPlaying) {
                    mediaSession.play()
                }
            }
        }
    }

    private fun createStandaloneMediaDelegate(app: InstalledWebApp): MediaSession.Delegate {
        val ownerId = app.id
        return object : MediaSession.Delegate {
            override fun onActivated(session: GeckoSession, mediaSession: MediaSession) {
                SafeUtils.safeRun("WebAppActivity") {
                    bindStandaloneMediaCommands(mediaSession)
                    val cur = MediaPlaybackBridge.mediaInfo.value
                    val keepMeta = cur.tabId == ownerId && cur.title.isNotBlank() && cur.title != app.name
                    MediaPlaybackBridge.startOrUpdateService(
                        applicationContext,
                        cur.copy(
                            tabId = ownerId,
                            title = if (keepMeta) cur.title else app.name,
                            artist = if (keepMeta && cur.artist.isNotBlank()) cur.artist else app.name,
                            artwork = activeBitmap,
                            isActive = true,
                            isPlaying = true,
                            isStandaloneOwner = true,
                            ownerAppId = app.id,
                            ownerStartUrl = currentUrl.ifBlank { app.startUrl }
                        )
                    )
                }
            }

            override fun onDeactivated(session: GeckoSession, mediaSession: MediaSession) {
                SafeUtils.safeRun("WebAppActivity") {
                    if (activeMediaSession === mediaSession) {
                        activeMediaSession = null
                        if (MediaPlaybackBridge.mediaInfo.value.tabId == ownerId &&
                            !MediaPlaybackBridge.isTransitioningTrack
                        ) {
                            MediaPlaybackBridge.stopService(applicationContext)
                        }
                    }
                }
            }

            override fun onMetadata(session: GeckoSession, mediaSession: MediaSession, meta: MediaSession.Metadata) {
                SafeUtils.safeRun("WebAppActivity") {
                    bindStandaloneMediaCommands(mediaSession)
                    val title = com.example.core.LumaBrandPolicy.resolveMediaNotificationTitle(
                        meta.title?.takeIf { it.isNotBlank() } ?: app.name,
                        app.name
                    )
                    val artist = com.example.core.LumaBrandPolicy.resolveMediaNotificationSubtitle(
                        meta.artist?.takeIf { it.isNotBlank() } ?: app.name,
                        app.name
                    )
                    MediaPlaybackBridge.startOrUpdateService(
                        applicationContext,
                        MediaPlaybackBridge.mediaInfo.value.copy(
                            tabId = ownerId,
                            title = title,
                            artist = artist,
                            artwork = activeBitmap,
                            isActive = true,
                            isStandaloneOwner = true,
                            ownerAppId = app.id,
                            ownerStartUrl = currentUrl.ifBlank { app.startUrl }
                        )
                    )
                }
            }

            override fun onPlay(session: GeckoSession, mediaSession: MediaSession) {
                SafeUtils.safeRun("WebAppActivity") {
                    bindStandaloneMediaCommands(mediaSession)
                    refreshBackgroundPermissionStatus()
                    MediaPlaybackBridge.startOrUpdateService(
                        applicationContext,
                        MediaPlaybackBridge.mediaInfo.value.copy(
                            tabId = ownerId,
                            isPlaying = true,
                            isActive = true,
                            isStandaloneOwner = true,
                            ownerAppId = app.id,
                            ownerStartUrl = currentUrl.ifBlank { app.startUrl }
                        )
                    )
                }
            }

            override fun onPause(session: GeckoSession, mediaSession: MediaSession) {
                SafeUtils.safeRun("WebAppActivity") {
                    if (MediaPlaybackBridge.mediaInfo.value.tabId == ownerId) {
                        bindStandaloneMediaCommands(mediaSession)
                        MediaPlaybackBridge.startOrUpdateService(
                            applicationContext,
                            MediaPlaybackBridge.mediaInfo.value.copy(
                                tabId = ownerId,
                                isPlaying = false,
                                isActive = true,
                                isStandaloneOwner = true
                            )
                        )
                    }
                }
            }

            override fun onStop(session: GeckoSession, mediaSession: MediaSession) {
                SafeUtils.safeRun("WebAppActivity") {
                    if (MediaPlaybackBridge.mediaInfo.value.tabId == ownerId) {
                        MediaPlaybackBridge.stopService(applicationContext)
                    }
                }
            }

            override fun onPositionState(
                session: GeckoSession,
                mediaSession: MediaSession,
                state: MediaSession.PositionState
            ) {
                SafeUtils.safeRun("WebAppActivity") {
                    if (MediaPlaybackBridge.mediaInfo.value.tabId != ownerId) return@safeRun
                    val dur = state.duration.takeIf { it.isFinite() && it > 0.0 }
                    val pos = state.position.takeIf { it.isFinite() && it >= 0.0 }
                    val rate = state.playbackRate.toFloat().takeIf { it.isFinite() && it > 0f }
                    val cur = MediaPlaybackBridge.mediaInfo.value
                    MediaPlaybackBridge.startOrUpdateService(
                        applicationContext,
                        cur.copy(
                            positionMs = pos?.let { (it * 1000.0).toLong() } ?: cur.positionMs,
                            durationMs = dur?.let { (it * 1000.0).toLong() } ?: cur.durationMs,
                            playbackRate = rate ?: cur.playbackRate,
                            canSeek = if (dur != null) dur > 0.0 else cur.canSeek
                        )
                    )
                }
            }

            override fun onFeatures(session: GeckoSession, mediaSession: MediaSession, features: Long) {
                SafeUtils.safeRun("WebAppActivity") {
                    if (MediaPlaybackBridge.mediaInfo.value.tabId != ownerId) return@safeRun
                    val canSeek = (features and MediaSession.Feature.SEEK_TO) != 0L
                    val cur = MediaPlaybackBridge.mediaInfo.value
                    MediaPlaybackBridge.startOrUpdateService(
                        applicationContext,
                        cur.copy(canSeek = canSeek || cur.durationMs > 0L)
                    )
                }
            }
        }
    }

    private fun handleAppBack() {
        when {
            showPermissionDialog.value -> showPermissionDialog.value = false
            showAppMenu.value -> showAppMenu.value = false
            isFullscreen -> geckoSession?.exitFullScreen()
            canGoBack -> geckoSession?.goBack()
            else -> moveTaskToBack(true)
        }
    }

    private fun isNotificationsGranted(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    private fun refreshBackgroundPermissionStatus() {
        if (!currentSettings.backgroundPlayEnabled) {
            missingPermissionSummary.value = null
            return
        }
        val snapshot = BatteryOptimizationHelper.readBackgroundPermissionSnapshot(this)
        missingPermissionSummary.value = BackgroundPlaybackPolicy.buildDetailedPermissionSummary(snapshot)
    }

    private fun requestMissingBackgroundPermissions() {
        val snapshot = BatteryOptimizationHelper.readBackgroundPermissionSnapshot(this)
        if (!snapshot.runtimeNotificationGranted && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            SafeUtils.safeRun("WebAppActivity") {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
            return
        }
        if (!snapshot.appNotificationsEnabled || !snapshot.channelEnabled || !snapshot.channelLockscreenVisible) {
            BatteryOptimizationHelper.launchNotificationSettingsWithFallback(this)
            return
        }
        if (!snapshot.batteryUnrestricted) {
            BatteryOptimizationHelper.launchBatteryExemptionWithFallback(this)
        }
    }

    private fun triggerReloadWithIndicator() {
        val sess = geckoSession ?: return
        isRefreshing.value = true
        refreshResetJob?.cancel()
        refreshResetJob = lifecycleScope.launch {
            delay(PullToRefreshPolicy.REFRESH_TIMEOUT_MS)
            isRefreshing.value = false
        }
        SafeUtils.safeRun("WebAppActivity") { sess.reload() }
    }

    private fun finishRefreshingIndicator() {
        refreshResetJob?.cancel()
        refreshResetJob = null
        if (isRefreshing.value) {
            runOnUiThread { isRefreshing.value = false }
        }
    }

    private fun recoverCrashedOrKilledSession(app: InstalledWebApp, deadSession: GeckoSession) {
        if (isFinishing || crashRecoveryAttempts >= 2) {
            showSplash.value = false
            return
        }
        crashRecoveryAttempts++
        val restoreUrl = currentUrl.ifBlank { app.startUrl }
        SafeUtils.safeRun("WebAppActivity") {
            geckoViewRef?.releaseSession()
            deadSession.close()
        }
        if (geckoSession === deadSession) {
            geckoSession = null
        }
        lifecycleScope.launch {
            delay(250L)
            if (!isFinishing) {
                ensureSessionReady(app.copy(startUrl = restoreUrl), currentSettings)
                geckoViewRef?.let { view ->
                    geckoSession?.let { view.setSession(it) }
                }
            }
        }
    }

    private fun installScrollMetricsListener() {
        val prev = GeckoEngineManager.onStandaloneScrollMetricsListener
        previousScrollMetricsListener = prev
        val listener: (String, Int, Boolean, Boolean, Boolean) -> Unit = { pageUrl, _, atTop, isShorts, isDraggingMedia ->
            prev?.invoke(pageUrl, 0, atTop, isShorts, isDraggingMedia)
            if (activityResumed) {
                pageAtTop.value = atTop
                pageIsShorts.value = isShorts || PullToRefreshPolicy.isShortsUrl(pageUrl)
                pageDraggingMedia.value = isDraggingMedia
            }
        }
        standaloneScrollMetricsListener = listener
        GeckoEngineManager.onStandaloneScrollMetricsListener = listener
    }

    private fun openInNormalBrowser(url: String) {
        val intent = Intent(this, MainActivity::class.java).apply {
            action = Intent.ACTION_VIEW
            data = Uri.parse(url)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        SafeUtils.safeRun("WebAppActivity") { startActivity(intent) }
    }

    private fun applyTaskDescription(app: InstalledWebApp, icon: Bitmap) {
        val bgColor = WebAppRegistry.parseColorOrDefault(
            app.themeColorHex.ifBlank { app.backgroundColorHex },
            android.graphics.Color.parseColor("#111318")
        )
        SafeUtils.safeRun("WebAppActivity") {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                setTaskDescription(ActivityManager.TaskDescription(app.name, icon, bgColor))
            } else {
                @Suppress("DEPRECATION")
                setTaskDescription(ActivityManager.TaskDescription(app.name, icon, bgColor))
            }
        }
    }

    private fun applySystemBarAppearance(app: InstalledWebApp) {
        val bgColor = WebAppRegistry.parseColorOrDefault(
            app.themeColorHex.ifBlank { app.backgroundColorHex },
            android.graphics.Color.parseColor("#111318")
        )
        val lum = (0.299 * android.graphics.Color.red(bgColor) +
            0.587 * android.graphics.Color.green(bgColor) +
            0.114 * android.graphics.Color.blue(bgColor))
        val lightBars = lum > 175
        WindowCompat.getInsetsController(window, window.decorView)?.apply {
            isAppearanceLightStatusBars = lightBars
            isAppearanceLightNavigationBars = lightBars
        }
    }

    private fun applyImmersiveMode(enabled: Boolean) {
        val controller = WindowCompat.getInsetsController(window, window.decorView) ?: return
        if (enabled) {
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            controller.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    private fun applyDisplayCutoutMode(fullscreenActive: Boolean) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            SafeUtils.safeRun("WebAppActivity") {
                val attrs = window.attributes
                attrs.layoutInDisplayCutoutMode = if (fullscreenActive) {
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                } else {
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_DEFAULT
                }
                window.attributes = attrs
            }
        }
    }

    private fun isSystemAutoRotateEnabled(): Boolean {
        return SafeUtils.safeCall("WebAppActivity", true) {
            Settings.System.getInt(contentResolver, Settings.System.ACCELEROMETER_ROTATION, 1) == 1
        }
    }

    private fun capturePreFullscreenSnapshot(): PreFullscreenOrientationSnapshot {
        return orientationController.captureSafeSnapshot(
            currentIsLandscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE,
            currentRequestedOrientation = requestedOrientation,
            isInMultiWindow = isInMultiWindowMode
        )
    }

    private fun orientationForAspect(width: Int, height: Int): FullscreenOrientation {
        return if (com.example.core.VideoAspect(width, height).isLandscape) {
            FullscreenOrientation.LANDSCAPE
        } else {
            FullscreenOrientation.PORTRAIT
        }
    }

    private fun resolveStandaloneFullscreenOrientation(): FullscreenOrientation {
        if (videoWidth > 0 && videoHeight > 0) {
            return orientationForAspect(videoWidth, videoHeight)
        }
        val lowerUrl = currentUrl.lowercase()
        return if (lowerUrl.contains("/shorts/")) {
            FullscreenOrientation.PORTRAIT
        } else {
            FullscreenOrientation.LANDSCAPE
        }
    }

    private fun installVideoAspectListener() {
        val prev = GeckoEngineManager.onVideoStateListener
        previousVideoStateListener = prev
        val listener: (JSONObject) -> Unit = { json ->
            prev?.invoke(json)
            if (activityResumed) {
                val w = json.optInt("videoWidth", 0)
                val h = json.optInt("videoHeight", 0)
                if (w > 0 && h > 0) {
                    videoWidth = w
                    videoHeight = h
                    if (isFullscreen && !isInMultiWindowMode) {
                        val desired = orientationForAspect(w, h)
                        val snapshot = orientationController.state.preLockSnapshot ?: capturePreFullscreenSnapshot()
                        val action = orientationController.requestFullscreenOrientation(
                            owner = OrientationOwner.BROWSER_FULLSCREEN,
                            targetOrientation = desired,
                            reason = "webapp_video_aspect",
                            preLockSnapshot = snapshot,
                            isInMultiWindow = isInMultiWindowMode
                        )
                        if (action.changed) {
                            runOnUiThread { applyOrientationAction(action) }
                        }
                    }
                }
            }
        }
        standaloneVideoStateListener = listener
        GeckoEngineManager.onVideoStateListener = listener
    }

    private fun disablePortraitHoldListener() {
        SafeUtils.safeRun("WebAppActivity") {
            portraitHoldListener?.disable()
        }
        portraitHoldListener = null
    }

    private fun enablePortraitHoldListenerIfNeeded() {
        if (!orientationController.state.portraitHoldActive || portraitHoldListener != null) return
        SafeUtils.safeRun("WebAppActivity") {
            val listener = object : OrientationEventListener(this@WebAppActivity) {
                override fun onOrientationChanged(orientation: Int) {
                    if (!orientationController.state.portraitHoldActive) {
                        disablePortraitHoldListener()
                        return
                    }
                    val deg = if (orientation == ORIENTATION_UNKNOWN) null else orientation
                    val action = orientationController.evaluateWatchdog(
                        actualRequestedOrientation = requestedOrientation,
                        isBrowserFullscreenActive = isFullscreen && !isInPip.value,
                        isWatchFullscreenActive = false,
                        isInMultiWindow = isInMultiWindowMode,
                        autoRotateEnabled = isSystemAutoRotateEnabled(),
                        configIsPortrait = resources.configuration.orientation == Configuration.ORIENTATION_PORTRAIT,
                        sensorDegrees = deg,
                        nowMs = SystemClock.elapsedRealtime()
                    )
                    if (action != null) {
                        applyOrientationAction(action)
                    }
                }
            }
            if (listener.canDetectOrientation()) {
                portraitHoldListener = listener
                listener.enable()
            }
        }
    }

    private fun stopOrientationWatchdog() {
        orientationWatchdogJob?.cancel()
        orientationWatchdogJob = null
    }

    private fun ensureOrientationWatchdogRunning() {
        if (orientationWatchdogJob?.isActive == true) return
        orientationWatchdogJob = lifecycleScope.launch {
            while (true) {
                delay(OrientationController.WATCHDOG_INTERVAL_MS)
                val keepWatching = runOrientationWatchdogOnce("webapp_watchdog_tick")
                if (!keepWatching) break
            }
            orientationWatchdogJob = null
        }
    }

    private fun runOrientationWatchdogOnce(reason: String): Boolean {
        val action = orientationController.evaluateWatchdog(
            actualRequestedOrientation = requestedOrientation,
            isBrowserFullscreenActive = isFullscreen && !isInPip.value,
            isWatchFullscreenActive = false,
            isInMultiWindow = isInMultiWindowMode,
            autoRotateEnabled = isSystemAutoRotateEnabled(),
            configIsPortrait = resources.configuration.orientation == Configuration.ORIENTATION_PORTRAIT,
            sensorDegrees = null,
            nowMs = SystemClock.elapsedRealtime()
        )
        if (action != null) {
            applyOrientationAction(action)
        }
        val st = orientationController.state
        return st.owner != OrientationOwner.NONE ||
            st.portraitHoldActive ||
            OrientationController.isAnyExplicitLock(requestedOrientation)
    }

    /**
     * Single sink in WebAppActivity allowed to write Activity.requestedOrientation.
     */
    private fun applyOrientationAction(action: OrientationAction) {
        SafeUtils.safeRun("WebAppActivity") {
            if (requestedOrientation != action.requestedOrientation) {
                requestedOrientation = action.requestedOrientation
                window.decorView.post {
                    window.decorView.requestApplyInsets()
                    window.decorView.requestLayout()
                }
            }
        }
        if (orientationController.state.portraitHoldActive) {
            enablePortraitHoldListenerIfNeeded()
        } else {
            disablePortraitHoldListener()
        }
        if (action.needsWatchdog || orientationController.state.portraitHoldActive || orientationController.state.owner != OrientationOwner.NONE) {
            ensureOrientationWatchdogRunning()
        } else {
            stopOrientationWatchdog()
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun WebAppStandaloneContent(
    app: InstalledWebApp,
    iconBitmap: Bitmap,
    showSplash: Boolean,
    isFullscreen: Boolean,
    isInPip: Boolean,
    isRefreshing: Boolean,
    isAtTop: Boolean,
    isShortsPage: Boolean,
    isVideoOrOverlayDragging: Boolean,
    currentUrl: String,
    showAppMenu: Boolean,
    showRemoveConfirm: Boolean,
    permissionBannerText: String?,
    showPermissionDialog: Boolean,
    onAttachGeckoView: (GeckoView) -> Unit,
    onBackPressed: () -> Unit,
    onRevealMenu: () -> Unit,
    onDismissMenu: () -> Unit,
    onReload: () -> Unit,
    onOpenInBrowser: () -> Unit,
    onRequestRemove: () -> Unit,
    onDismissRemove: () -> Unit,
    onConfirmRemove: () -> Unit,
    onDismissPermissionBanner: () -> Unit,
    onOpenPermissionDialog: () -> Unit,
    onDismissPermissionDialog: () -> Unit,
    onGrantBackgroundPermissions: () -> Unit
) {
    BackHandler(onBack = onBackPressed)
    val bgInt = remember(app.backgroundColorHex, app.themeColorHex) {
        WebAppRegistry.parseColorOrDefault(
            app.backgroundColorHex.ifBlank { app.themeColorHex },
            android.graphics.Color.parseColor("#0F1117")
        )
    }
    val splashBg = Color(bgInt)
    var pullOffsetPx by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(isRefreshing) {
        if (!isRefreshing) pullOffsetPx = 0f
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(splashBg)
            .then(
                if (isFullscreen || isInPip) Modifier else Modifier.statusBarsPadding().navigationBarsPadding()
            )
            .pointerInput(
                isAtTop,
                isFullscreen,
                isInPip,
                isShortsPage,
                isVideoOrOverlayDragging,
                showAppMenu,
                isRefreshing,
                currentUrl
            ) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    val startX = down.position.x
                    val startY = down.position.y
                    var trackingPull = false
                    var latestOffset = 0f
                    var peakDeltaY = 0f
                    while (true) {
                        val event = awaitPointerEvent(pass = PointerEventPass.Initial)
                        val activePointers = event.changes.count { it.pressed }
                        if (activePointers == 0) {
                            if (trackingPull && PullToRefreshPolicy.shouldTriggerRefresh(latestOffset, isRefreshing = isRefreshing)) {
                                onReload()
                            }
                            pullOffsetPx = 0f
                            peakDeltaY = 0f
                            break
                        }
                        if (activePointers != 1) {
                            trackingPull = false
                            pullOffsetPx = 0f
                            peakDeltaY = 0f
                            continue
                        }
                        val change = event.changes.firstOrNull { it.id == down.id } ?: continue
                        val dx = change.position.x - startX
                        val dy = change.position.y - startY
                        if (!trackingPull) {
                            val allowed = PullToRefreshPolicy.canStartPull(
                                isAtTop = isAtTop,
                                isFullscreen = isFullscreen,
                                isInPip = isInPip,
                                isShortsPage = isShortsPage,
                                isVideoOrOverlayDragging = isVideoOrOverlayDragging,
                                isMenuOpen = showAppMenu,
                                isRefreshing = isRefreshing,
                                pointerCount = activePointers,
                                currentUrl = currentUrl
                            )
                            if (allowed && PullToRefreshPolicy.isVerticalDownwardGesture(dx, dy)) {
                                trackingPull = true
                                peakDeltaY = dy
                            }
                        }
                        if (trackingPull) {
                            if (dy > peakDeltaY) peakDeltaY = dy
                            if (PullToRefreshPolicy.shouldCancelPull(dy, peakDeltaY)) {
                                trackingPull = false
                                latestOffset = 0f
                                peakDeltaY = 0f
                                pullOffsetPx = 0f
                            } else {
                                latestOffset = PullToRefreshPolicy.computePullOffset(dy)
                                pullOffsetPx = latestOffset
                            }
                        }
                    }
                }
            }
            .testTag("webapp_standalone_root")
    ) {
        AndroidView(
            factory = { ctx ->
                GeckoView(ctx).apply {
                    isFocusable = true
                    isFocusableInTouchMode = true
                }
            },
            update = { view -> onAttachGeckoView(view) },
            modifier = Modifier
                .fillMaxSize()
                .testTag("webapp_gecko_view")
        )

        // Smooth pull-to-refresh floating pill indicator (shown only when pulling or actively refreshing).
        if (!isFullscreen && !isInPip && (pullOffsetPx > 12f || isRefreshing)) {
            val shownOffset = if (isRefreshing) 72f else pullOffsetPx.coerceAtMost(132f)
            val progress = (pullOffsetPx / PullToRefreshPolicy.DEFAULT_TRIGGER_THRESHOLD_PX).coerceIn(0f, 1f)
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                tonalElevation = 4.dp,
                shadowElevation = 6.dp,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .offset { IntOffset(0, (shownOffset * 0.6f).roundToInt()) }
                    .padding(top = 12.dp)
                    .size(40.dp)
                    .testTag("webapp_pull_to_refresh_indicator")
            ) {
                Box(contentAlignment = Alignment.Center) {
                    if (isRefreshing) {
                        CircularProgressIndicator(
                            strokeWidth = 2.5.dp,
                            modifier = Modifier.size(20.dp),
                            color = MaterialTheme.colorScheme.primary
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "Pull to refresh",
                            tint = if (progress >= 1f) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .size(22.dp)
                                .graphicsLayer { rotationZ = progress * 300f }
                        )
                    }
                }
            }
        }

        // Dismissible shortcut banner asking for missing background-play permissions when needed.
        // On YouTube Music, dock at top so bottom player tabs (Up next, Lyrics, Comments, Related) stay unobstructed.
        if (!isFullscreen && !isInPip && !showSplash && permissionBannerText != null) {
            val isYtmPage = com.example.core.YouTubeMusicPolicy.isYouTubeMusicUrl(currentUrl)
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.96f),
                tonalElevation = 4.dp,
                shadowElevation = 6.dp,
                modifier = Modifier
                    .align(if (isYtmPage) Alignment.TopCenter else Alignment.BottomCenter)
                    .then(if (isYtmPage) Modifier.statusBarsPadding() else Modifier)
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 12.dp)
                    .testTag("webapp_bg_permission_banner")
            ) {
                Row(
                    modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.BatteryAlert,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = permissionBannerText,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        onClick = onOpenPermissionDialog,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("webapp_bg_permission_fix")
                    ) {
                        Text("Allow")
                    }
                    IconButton(
                        onClick = onDismissPermissionBanner,
                        modifier = Modifier.testTag("webapp_bg_permission_dismiss")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Dismiss permission reminder",
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }

        // Discreet right-edge swipe zone to open standalone app-mode menu (hidden during normal use).
        if (!isFullscreen && !isInPip) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .width(18.dp)
                    .height(140.dp)
                    .pointerInput(Unit) {
                        detectHorizontalDragGestures { _, dragAmount ->
                            if (dragAmount < -14f) onRevealMenu()
                        }
                    }
                    .testTag("webapp_edge_menu_handle")
            )
        }

        // Single native YouTube Music mini player in standalone mode when player page is collapsed.
        val mediaInfo by com.example.media.MediaPlaybackBridge.mediaInfo.collectAsStateWithLifecycle()
        val isYtmStandalone = com.example.core.YouTubeMusicPolicy.isYouTubeMusicUrl(
            currentUrl.ifBlank { mediaInfo.pageUrl }
        )
        val showMini = !isFullscreen && !isInPip && !showSplash && com.example.core.MiniPlayerPolicy.shouldShowNativeMiniPlayer(
            currentUrl = currentUrl.ifBlank { mediaInfo.pageUrl },
            isActive = mediaInfo.isActive,
            hasTitle = mediaInfo.title.isNotBlank(),
            isPlayerPageExpanded = mediaInfo.isPlayerPageExpanded,
            isFullscreenVideo = isFullscreen,
            isOfflineLocalOwner = mediaInfo.isOfflineLocalOwner
        )
        LaunchedEffect(isYtmStandalone, showMini, currentUrl) {
            if (isYtmStandalone) {
                com.example.engine.GeckoEngineManager.forceNotifyYtmNativeMiniState(showMini)
            } else {
                com.example.engine.GeckoEngineManager.notifyYtmNativeMiniState(false)
            }
        }
        val ctx = androidx.compose.ui.platform.LocalContext.current
        val powerSave = remember(ctx) {
            (ctx.getSystemService(android.content.Context.POWER_SERVICE) as? android.os.PowerManager)?.isPowerSaveMode == true
        }
        val reducedMotion = com.example.ui.components.rememberReducedMotion()
        var cachedMiniInfo by remember { mutableStateOf(mediaInfo) }
        if (showMini && mediaInfo.isActive) {
            cachedMiniInfo = mediaInfo
        }
        val miniDisplayInfo = if (showMini) mediaInfo else cachedMiniInfo
        val miniAnimDuration = if (reducedMotion) 0 else 220
        AnimatedVisibility(
            visible = showMini,
            enter = androidx.compose.animation.slideInVertically(
                animationSpec = androidx.compose.animation.core.tween(miniAnimDuration),
                initialOffsetY = { it }
            ) + fadeIn(animationSpec = androidx.compose.animation.core.tween(miniAnimDuration)),
            exit = androidx.compose.animation.slideOutVertically(
                animationSpec = androidx.compose.animation.core.tween(miniAnimDuration),
                targetOffsetY = { it / 2 }
            ) + fadeOut(animationSpec = androidx.compose.animation.core.tween(miniAnimDuration)),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
        ) {
            com.example.ui.components.YouTubeMusicMiniPlayerBar(
                mediaInfo = miniDisplayInfo,
                isAppForeground = true,
                isPowerSaveMode = powerSave,
                isReducedMotion = reducedMotion,
                onOpenPlayer = {
                    val openCmd = com.example.media.MediaPlaybackBridge.onOpenPlayerCommand
                    if (openCmd != null) {
                        openCmd.invoke()
                    } else {
                        com.example.engine.GeckoEngineManager.sendVideoCommand("ytm_open_player")
                    }
                },
                onPrevious = { com.example.media.MediaPlaybackBridge.onPreviousCommand?.invoke() },
                onTogglePlayPause = {
                    if (miniDisplayInfo.isPlaying) {
                        com.example.media.MediaPlaybackBridge.onPauseCommand?.invoke()
                    } else {
                        com.example.media.MediaPlaybackBridge.onPlayCommand?.invoke()
                    }
                },
                onNext = { com.example.media.MediaPlaybackBridge.onNextCommand?.invoke() },
                onCloseStop = {
                    val stopCmd = com.example.media.MediaPlaybackBridge.onStopCommand
                    if (stopCmd != null) {
                        stopCmd.invoke()
                    }
                    com.example.media.MediaPlaybackBridge.stopService(ctx)
                }
            )
        }

        // Splash overlay shown until first paint using site icon, name, and manifest background color.
        AnimatedVisibility(
            visible = showSplash,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(splashBg)
                    .testTag("webapp_splash_overlay"),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Image(
                        bitmap = iconBitmap.asImageBitmap(),
                        contentDescription = app.name,
                        modifier = Modifier
                            .size(84.dp)
                            .clip(RoundedCornerShape(20.dp))
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    Text(
                        text = app.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White
                    )
                }
            }
        }

        if (showAppMenu) {
            ModalBottomSheet(
                onDismissRequest = onDismissMenu,
                contentWindowInsets = { WindowInsets(0, 0, 0, 0) }
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(bottom = 8.dp)
                    ) {
                        Image(
                            bitmap = iconBitmap.asImageBitmap(),
                            contentDescription = app.name,
                            modifier = Modifier
                                .size(36.dp)
                                .clip(RoundedCornerShape(10.dp))
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(app.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            Text(
                                text = "Standalone app mode · shared browser storage",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    WebAppMenuOption(icon = Icons.Rounded.Refresh, label = "Reload", onClick = onReload)
                    WebAppMenuOption(icon = Icons.Rounded.OpenInBrowser, label = "Open in LumaBrowser", onClick = onOpenInBrowser)
                    WebAppMenuOption(icon = Icons.Rounded.Security, label = "Manage in Settings", onClick = onOpenInBrowser)
                    WebAppMenuOption(
                        icon = Icons.Rounded.DeleteOutline,
                        label = "Remove shortcut",
                        onClick = onRequestRemove
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                }
            }
        }

        if (showRemoveConfirm) {
            AlertDialog(
                onDismissRequest = onDismissRemove,
                title = { Text("Remove ${app.name}?") },
                text = {
                    Text("Removes this shortcut entry from LumaBrowser. Cookies, logins, and site cache are shared with LumaBrowser and will stay intact. If pinned to your home screen, remove the launcher icon manually.")
                },
                confirmButton = {
                    TextButton(
                        onClick = onConfirmRemove,
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Text("Remove")
                    }
                },
                dismissButton = {
                    TextButton(
                        onClick = onDismissRemove,
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Text("Cancel")
                    }
                }
            )
        }

        if (showPermissionDialog) {
            AlertDialog(
                onDismissRequest = onDismissPermissionDialog,
                title = { Text("Keep background playback active") },
                text = {
                    Text(
                        "Android may pause music or hide controls when the screen turns off unless notifications and unrestricted battery are allowed for LumaBrowser. You can change these settings anytime."
                    )
                },
                confirmButton = {
                    TextButton(
                        onClick = onGrantBackgroundPermissions,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("webapp_bg_permission_continue")
                    ) {
                        Text("Continue")
                    }
                },
                dismissButton = {
                    TextButton(
                        onClick = onDismissPermissionDialog,
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Text("Not now")
                    }
                }
            )
        }
    }
}

@Composable
private fun WebAppMenuOption(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = Color.Transparent,
        modifier = Modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(modifier = Modifier.width(14.dp))
            Text(label, style = MaterialTheme.typography.bodyLarge)
        }
    }
}
