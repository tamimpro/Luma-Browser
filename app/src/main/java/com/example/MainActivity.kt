package com.example

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.ActivityManager
import android.app.PictureInPictureParams
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.location.Geocoder
import android.location.Location
import android.location.LocationManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import android.speech.RecognizerIntent
import android.util.Rational
import android.view.OrientationEventListener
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
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToDownIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.roundToInt
import androidx.core.content.ContextCompat
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.example.core.BackPressAction
import com.example.core.BackPressContext
import com.example.core.DisplayRefreshRateController
import com.example.core.ExitProtectionPolicy
import com.example.core.FullscreenEffect
import com.example.core.FullscreenOrientation
import com.example.core.OrientationAction
import com.example.core.OrientationController
import com.example.core.OrientationOwner
import com.example.core.PageSecurityState
import com.example.core.PopupBlockerPolicy
import com.example.core.PreFullscreenOrientationSnapshot
import com.example.core.SafeUtils
import com.example.core.UrlUtils
import com.example.core.WebAppPolicy
import com.example.data.PinShortcutResult
import com.example.data.ShortcutEntity
import com.example.data.WebAppRegistry
import com.example.engine.AndroidPermRequest
import com.example.engine.DownloadNotificationHelper
import com.example.engine.DownloadStreamer
import com.example.engine.FileUploadRequest
import com.example.engine.GeckoEngineManager
import com.example.ui.ActivePanel
import com.example.ui.BrowserViewModel
import com.example.ui.LocalOrientationController
import com.example.ui.OrientationHost
import com.example.watchmovie.ui.WatchMovieRoot
import com.example.ui.components.FloatingAddressBar
import com.example.ui.components.GeckoSurfaceContainer
import com.example.ui.components.LumaMotion
import com.example.ui.components.LumaOpeningAnimation
import com.example.ui.components.MenuChromeButton
import com.example.ui.components.StarlightPulseDot
import com.example.ui.components.TabCountPillButton
import com.example.ui.components.rememberReducedMotion
import com.example.ui.dialogs.AddonInstallPromptDialog
import com.example.ui.dialogs.AppUpdateDialog
import com.example.ui.dialogs.BlockedPopupsDialog
import com.example.ui.dialogs.BrowserMenuSheet
import com.example.ui.dialogs.ContextMenuSheet
import com.example.ui.dialogs.EntryUpdatePromptDialog
import com.example.ui.dialogs.ExitConfirmationDialog
import com.example.ui.dialogs.FindInPageBar
import com.example.ui.dialogs.GroupEditorDialog
import com.example.ui.dialogs.InstallWebAppDialog
import com.example.ui.dialogs.InstalledWebAppsDialog
import com.example.ui.dialogs.MoveToGroupDialog
import com.example.ui.dialogs.ShortcutActionsDialog
import com.example.ui.dialogs.ShortcutEditorDialog
import com.example.ui.dialogs.SitePermissionDialog
import com.example.ui.dialogs.SiteShieldDialog
import com.example.ui.dialogs.WebPromptDialog
import com.example.ui.screens.AboutScreen
import com.example.ui.screens.AddonsScreen
import com.example.ui.screens.BookmarksScreen
import com.example.ui.screens.DownloadsScreen
import com.example.ui.screens.FtpBrowserScreen
import com.example.ui.screens.FtpTabUiState
import com.example.ui.screens.HistoryScreen
import com.example.ui.screens.HomepageScreen
import com.example.ui.screens.QrScannerScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.TabSwitcherScreen
import com.example.ui.theme.LumaBrowserTheme
import com.example.update.AppUpdateState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

class MainActivity : ComponentActivity() {

    private val viewModel: BrowserViewModel by viewModels()
    private var isInPipMode by mutableStateOf(false)
    private var openTabSwitcherOnDarkWeb by mutableStateOf(false)
    private var openWatchOfflineNonce by mutableStateOf(0)
    private var powerSaveReceiverRegistered = false
    private var screenOffReceiverRegistered = false
    private var thermalStatusListener: Any? = null
    private val orientationController = OrientationController()
    private var orientationWatchdogJob: Job? = null
    private var portraitHoldListener: OrientationEventListener? = null
    private var watchPlayerActive: Boolean = false
    private var lastKnownOrientation: Int = Configuration.ORIENTATION_UNDEFINED

    private val orientationHost = object : OrientationHost {
        override fun requestWatchMovieLandscape(reason: String) {
            if (isInPipMode || isInMultiWindowMode) return
            val snapshot = capturePreFullscreenSnapshot()
            val action = orientationController.requestFullscreenOrientation(
                owner = OrientationOwner.WATCH_MOVIE_FULLSCREEN,
                targetOrientation = FullscreenOrientation.LANDSCAPE,
                reason = reason,
                preLockSnapshot = snapshot,
                isInMultiWindow = isInMultiWindowMode
            )
            applyOrientationAction(action)
        }

        override fun releaseWatchMovieOrientation(reason: String, immediateDefault: Boolean) {
            val action = orientationController.releaseOwner(
                owner = OrientationOwner.WATCH_MOVIE_FULLSCREEN,
                reason = reason,
                isInMultiWindow = isInMultiWindowMode,
                nowMs = SystemClock.elapsedRealtime(),
                immediateDefault = immediateDefault
            )
            applyOrientationAction(action)
        }

        override fun isWatchMovieOrientationLocked(): Boolean {
            return orientationController.state.owner == OrientationOwner.WATCH_MOVIE_FULLSCREEN &&
                OrientationController.isLandscapeLock(orientationController.state.appliedRequestedOrientation)
        }

        override fun onWatchPlayerActiveChanged(active: Boolean) {
            watchPlayerActive = active
            if (!active) {
                val action = orientationController.releaseOwner(
                    owner = OrientationOwner.WATCH_MOVIE_FULLSCREEN,
                    reason = "watch_player_inactive",
                    isInMultiWindow = isInMultiWindowMode,
                    nowMs = SystemClock.elapsedRealtime(),
                    immediateDefault = false
                )
                applyOrientationAction(action)
                runOrientationWatchdogOnce("watch_player_inactive")
            }
        }

        override fun isInPipModeNow(): Boolean = isInPipMode
    }

    private val powerSaveReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == PowerManager.ACTION_POWER_SAVE_MODE_CHANGED) {
                DisplayRefreshRateController.applyOptimalRefreshRate(this@MainActivity)
            }
        }
    }

    private val screenOffReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == Intent.ACTION_SCREEN_OFF) {
                applyOrientationAction(
                    orientationController.forceReleaseToDefault(reason = "screen_off")
                )
                viewModel.onScreenLocked()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        lastKnownOrientation = resources.configuration.orientation
        // Guarantee cold start / recreation / crash recovery always begins in default sensor mode.
        applyOrientationAction(orientationController.resetOnColdStart("onCreate"))
        SafeUtils.safeRun("OrientationColdStart") {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            WindowCompat.getInsetsController(window, window.decorView)
                .show(WindowInsetsCompat.Type.systemBars())
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            // Instant handoff from the Android 12+ system splash Frame 0 to our Compose animation
            // at the exact same #00000C background and 169dp centered logo with zero jump or flash.
            SafeUtils.safeRun("SplashHandoff") {
                splashScreen.setOnExitAnimationListener { splashView ->
                    splashView.remove()
                }
            }
        }
        enableEdgeToEdge()
        DisplayRefreshRateController.applyOptimalRefreshRate(this)
        registerRefreshRateEnvironmentListeners()
        com.example.media.AudioOutputController.ensureInitialized(this)
        viewModel.preFullscreenSnapshotProvider = { capturePreFullscreenSnapshot() }
        applyBrandTaskDescription()
        handleIncomingIntent(intent, isConfigurationRecreation = savedInstanceState != null)

        lifecycleScope.launch {
            viewModel.fullscreenEffectEvents.collect { transition ->
                applyFullscreenEffect(transition.effect)
            }
        }

        setContent {
            val settings by viewModel.settings.collectAsStateWithLifecycle()
            val cluster by viewModel.clusterState.collectAsStateWithLifecycle()
            val openingFinished by viewModel.openingFinished.collectAsStateWithLifecycle()
            val activeTab = cluster.tabs.firstOrNull { it.id == cluster.activeTabId } ?: cluster.tabs.firstOrNull()
            val isPrivate = activeTab?.isPrivate == true

            val isSystemDark = androidx.compose.foundation.isSystemInDarkTheme()
            LaunchedEffect(isSystemDark, settings.themeMode) {
                GeckoEngineManager.setSystemDarkTheme(isSystemDark)
                if (settings.themeMode == com.example.core.LumaThemeMode.DYNAMIC) {
                    GeckoEngineManager.applySettingsLive(settings)
                }
            }
            val useLightBars = openingFinished && !isPrivate && (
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

            CompositionLocalProvider(LocalOrientationController provides orientationHost) {
                LumaBrowserTheme(
                    themeMode = settings.themeMode,
                    isPrivateMode = isPrivate
                ) {
                    LumaBrowserRoot(
                        viewModel = viewModel,
                        isInPipMode = isInPipMode,
                        initialDarkWebSwitcher = openTabSwitcherOnDarkWeb,
                        onDarkWebSwitcherConsumed = { openTabSwitcherOnDarkWeb = false },
                        openWatchOfflineNonce = openWatchOfflineNonce,
                        onPinToHomeScreen = { title, url -> pinSiteToAndroidHomeScreen(title, url) },
                        onQueryLocation = { fetchLastKnownLocationAndUpdateAstronomy() },
                        onExitApp = {
                            viewModel.cleanCacheOnExitNonBlocking()
                            if (!isFinishing && !isDestroyed) {
                                finish()
                            }
                        }
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent, isConfigurationRecreation = false)
    }

    override fun onResume() {
        super.onResume()
        DisplayRefreshRateController.applyOptimalRefreshRate(this)
        viewModel.onAppResumed(isChangingConfigurations)
        runOrientationWatchdogOnce("onResume")
        viewModel.refreshInstallPermissionOnResume()
    }

    override fun onPause() {
        if (!isInPictureInPictureMode && watchPlayerActive) {
            applyOrientationAction(
                orientationController.forceReleaseToDefault("onPause_watch_player")
            )
        }
        super.onPause()
    }

    override fun onDestroy() {
        stopOrientationWatchdog()
        disablePortraitHoldListener()
        unregisterRefreshRateEnvironmentListeners()
        viewModel.preFullscreenSnapshotProvider = null
        super.onDestroy()
    }

    private fun registerRefreshRateEnvironmentListeners() {
        SafeUtils.safeRun("DisplayRefreshRate") {
            if (!powerSaveReceiverRegistered) {
                ContextCompat.registerReceiver(
                    this,
                    powerSaveReceiver,
                    IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED),
                    ContextCompat.RECEIVER_NOT_EXPORTED
                )
                powerSaveReceiverRegistered = true
            }
            if (!screenOffReceiverRegistered) {
                ContextCompat.registerReceiver(
                    this,
                    screenOffReceiver,
                    IntentFilter(Intent.ACTION_SCREEN_OFF),
                    ContextCompat.RECEIVER_NOT_EXPORTED
                )
                screenOffReceiverRegistered = true
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && thermalStatusListener == null) {
                val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
                if (pm != null) {
                    val listener = PowerManager.OnThermalStatusChangedListener {
                        runOnUiThread {
                            DisplayRefreshRateController.applyOptimalRefreshRate(this@MainActivity)
                        }
                    }
                    pm.addThermalStatusListener(listener)
                    thermalStatusListener = listener
                }
            }
        }
    }

    private fun unregisterRefreshRateEnvironmentListeners() {
        SafeUtils.safeRun("DisplayRefreshRate") {
            if (powerSaveReceiverRegistered) {
                unregisterReceiver(powerSaveReceiver)
                powerSaveReceiverRegistered = false
            }
            if (screenOffReceiverRegistered) {
                unregisterReceiver(screenOffReceiver)
                screenOffReceiverRegistered = false
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val listener = thermalStatusListener as? PowerManager.OnThermalStatusChangedListener
                if (listener != null) {
                    val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
                    pm?.removeThermalStatusListener(listener)
                    thermalStatusListener = null
                }
            }
        }
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        val thermalSevere = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
            (pm?.currentThermalStatus ?: PowerManager.THERMAL_STATUS_NONE) >= PowerManager.THERMAL_STATUS_SEVERE
        } else {
            false
        }
        viewModel.onMemoryPressure(level, thermalStatusSevereOrHigher = thermalSevere)
    }

    override fun onStop() {
        super.onStop()
        if (!isInPictureInPictureMode) {
            applyOrientationAction(orientationController.forceReleaseToDefault("onStop_background"))
            viewModel.onAppBackgrounded(isChangingConfigurations)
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
                applyOrientationAction(orientationController.forceReleaseToDefault("pip_enter_browser"))
                viewModel.onEnterPictureInPicture()
                enterPictureInPictureMode(
                    PictureInPictureParams.Builder()
                        .setAspectRatio(rational)
                        .build()
                )
            }
        } else if (watchPlayerActive) {
            applyOrientationAction(orientationController.forceReleaseToDefault("pip_leave_watch"))
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        val orientationChanged = lastKnownOrientation != newConfig.orientation
        lastKnownOrientation = newConfig.orientation
        DisplayRefreshRateController.applyOptimalRefreshRate(this)
        if (orientationChanged && !viewModel.fullscreenState.value.isFullscreen && !watchPlayerActive) {
            SafeUtils.safeRun("FullscreenReflow") {
                window.decorView.post {
                    window.decorView.requestApplyInsets()
                    window.decorView.requestLayout()
                }
            }
        }
        runOrientationWatchdogOnce("onConfigurationChanged")
        viewModel.onConfigurationOrKeyboardChanged()
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: Configuration
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        val wasInPip = isInPipMode
        isInPipMode = isInPictureInPictureMode
        if (isInPictureInPictureMode) {
            applyOrientationAction(orientationController.forceReleaseToDefault("pip_entered"))
            viewModel.onEnterPictureInPicture()
        } else if (wasInPip) {
            applyOrientationAction(orientationController.forceReleaseToDefault("pip_exited"))
            viewModel.onExitedPictureInPicture()
            SafeUtils.safeRun("PipExitReflow") {
                window.decorView.post {
                    window.decorView.requestApplyInsets()
                    window.decorView.requestLayout()
                }
            }
        }
    }

    private fun handleIncomingIntent(intent: Intent?, isConfigurationRecreation: Boolean = false) {
        SafeUtils.safeRun("IncomingIntent") {
            if (intent == null) return@safeRun
            val shortcutDecision = com.example.core.LauncherShortcutPolicy.resolveDispatch(
                intentAction = intent.action,
                alreadyConsumed = intent.getBooleanExtra(
                    com.example.core.LauncherShortcutAction.EXTRA_SHORTCUT_CONSUMED,
                    false
                ),
                isFromRecentsHistory = (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) != 0,
                isConfigurationRecreation = isConfigurationRecreation
            )
            if (shortcutDecision.shouldConsumeIntent) {
                intent.putExtra(com.example.core.LauncherShortcutAction.EXTRA_SHORTCUT_CONSUMED, true)
                intent.action = null
            }
            if (shortcutDecision.shouldOpenTab) {
                viewModel.markOpeningFinished()
                viewModel.markHomepageEntrancePlayed()
                viewModel.setActivePanel(ActivePanel.None)
                viewModel.openExplicitNewBlankTab(isPrivate = shortcutDecision.openPrivateSessionFlow)
                return@safeRun
            }
            if (intent.getBooleanExtra(DownloadNotificationHelper.EXTRA_OPEN_DOWNLOADS, false)) {
                val focusId = intent.getLongExtra(DownloadNotificationHelper.EXTRA_DOWNLOAD_ID, -1L)
                    .takeIf { it > 0L }
                viewModel.markOpeningFinished()
                viewModel.markHomepageEntrancePlayed()
                viewModel.openDownloadsAt(focusId)
                return@safeRun
            }
            if (intent.getBooleanExtra(com.example.watchmovie.data.WatchOfflineNotificationHelper.EXTRA_OPEN_WATCH_OFFLINE, false)) {
                intent.removeExtra(com.example.watchmovie.data.WatchOfflineNotificationHelper.EXTRA_OPEN_WATCH_OFFLINE)
                viewModel.markOpeningFinished()
                viewModel.markHomepageEntrancePlayed()
                openWatchOfflineNonce += 1
                viewModel.setActivePanel(ActivePanel.WatchMovie)
                return@safeRun
            }
            if (intent.getBooleanExtra("open_tab_switcher_darkweb", false)) {
                intent.removeExtra("open_tab_switcher_darkweb")
                viewModel.markOpeningFinished()
                viewModel.markHomepageEntrancePlayed()
                openTabSwitcherOnDarkWeb = true
                viewModel.setActivePanel(ActivePanel.TabSwitcher())
                return@safeRun
            }
            if (intent.action == Intent.ACTION_VIEW) {
                val url = intent.dataString ?: return@safeRun
                viewModel.markOpeningFinished()
                viewModel.markHomepageEntrancePlayed()
                viewModel.openExternalUrl(url)
            }
        }
    }

    private fun applyBrandTaskDescription() {
        SafeUtils.safeRun("TaskDescription") {
            val label = getString(R.string.app_name)
            val brandColor = 0xFF000000.toInt()
            when {
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> {
                    setTaskDescription(
                        ActivityManager.TaskDescription.Builder()
                            .setLabel(label)
                            .setIcon(R.mipmap.ic_launcher)
                            .setPrimaryColor(brandColor)
                            .build()
                    )
                }
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.P -> {
                    @Suppress("DEPRECATION")
                    setTaskDescription(
                        ActivityManager.TaskDescription(label, R.mipmap.ic_launcher, brandColor)
                    )
                }
                else -> {
                    @Suppress("DEPRECATION")
                    setTaskDescription(
                        ActivityManager.TaskDescription(label, null, brandColor)
                    )
                }
            }
        }
    }

    private fun isSystemAutoRotateEnabled(): Boolean {
        return SafeUtils.safeCall("FullscreenOrientation", true) {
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

    private fun disablePortraitHoldListener() {
        SafeUtils.safeRun("OrientationController") {
            portraitHoldListener?.disable()
        }
        portraitHoldListener = null
    }

    private fun enablePortraitHoldListenerIfNeeded() {
        if (!orientationController.state.portraitHoldActive || portraitHoldListener != null) return
        SafeUtils.safeRun("OrientationController") {
            val listener = object : OrientationEventListener(this@MainActivity) {
                override fun onOrientationChanged(orientation: Int) {
                    if (!orientationController.state.portraitHoldActive) {
                        disablePortraitHoldListener()
                        return
                    }
                    val deg = if (orientation == ORIENTATION_UNKNOWN) null else orientation
                    val action = orientationController.evaluateWatchdog(
                        actualRequestedOrientation = requestedOrientation,
                        isBrowserFullscreenActive = viewModel.fullscreenState.value.isFullscreen,
                        isWatchFullscreenActive = watchPlayerActive && !isInPipMode,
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
                val shouldKeepWatching = runOrientationWatchdogOnce("watchdog_tick")
                if (!shouldKeepWatching) break
            }
            orientationWatchdogJob = null
        }
    }

    /**
     * Evaluates the OrientationController watchdog immediately and applies any recovery action.
     * Returns true if the watchdog loop should keep running.
     */
    private fun runOrientationWatchdogOnce(reason: String): Boolean {
        val action = orientationController.evaluateWatchdog(
            actualRequestedOrientation = requestedOrientation,
            isBrowserFullscreenActive = viewModel.fullscreenState.value.isFullscreen,
            isWatchFullscreenActive = watchPlayerActive && !isInPipMode,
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
     * The SINGLE sink in the entire application allowed to write Activity.requestedOrientation.
     */
    private fun applyOrientationAction(action: OrientationAction) {
        SafeUtils.safeRun("OrientationController") {
            val currentReq = requestedOrientation
            if (currentReq != action.requestedOrientation) {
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

    private fun applyFullscreenEffect(effect: FullscreenEffect) {
        when (effect) {
            is FullscreenEffect.ApplyFullscreen -> {
                SafeUtils.safeRun("FullscreenEffect") {
                    if (!effect.skipOrientationLock && !isInMultiWindowMode) {
                        val snapshot = viewModel.fullscreenState.value.preFullscreenSnapshot
                            ?: capturePreFullscreenSnapshot()
                        val action = orientationController.requestFullscreenOrientation(
                            owner = OrientationOwner.BROWSER_FULLSCREEN,
                            targetOrientation = effect.orientation,
                            reason = "gecko_fullscreen_enter",
                            preLockSnapshot = snapshot,
                            isInMultiWindow = isInMultiWindowMode
                        )
                        applyOrientationAction(action)
                    }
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
            is FullscreenEffect.RestoreOrientation -> {
                SafeUtils.safeRun("FullscreenEffect") {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    val controller = WindowCompat.getInsetsController(window, window.decorView)
                    controller.show(WindowInsetsCompat.Type.systemBars())
                    window.decorView.post {
                        window.decorView.requestApplyInsets()
                        window.decorView.requestLayout()
                    }
                }
                val action = orientationController.releaseOwner(
                    owner = OrientationOwner.BROWSER_FULLSCREEN,
                    reason = "gecko_fullscreen_exit",
                    isInMultiWindow = effect.skipOrientationLock || isInMultiWindowMode,
                    nowMs = SystemClock.elapsedRealtime(),
                    immediateDefault = effect.skipOrientationLock || !effect.holdTargetUntilUprightOrSettle
                )
                applyOrientationAction(action)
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
                applyLocationToAstronomy(best)
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val activeProvider = providers.firstOrNull { p ->
                    SafeUtils.safeCall("AstronomyLocation", false) { lm.isProviderEnabled(p) }
                } ?: LocationManager.GPS_PROVIDER
                SafeUtils.safeRun("AstronomyLocation") {
                    lm.getCurrentLocation(activeProvider, null, ContextCompat.getMainExecutor(this)) { loc ->
                        if (loc != null) {
                            applyLocationToAstronomy(loc)
                        } else {
                            viewModel.onShowToast("Location unavailable right now. Using timezone sky estimate.")
                        }
                    }
                }
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun applyLocationToAstronomy(location: Location) {
        lifecycleScope.launch {
            val placeName = withContext(Dispatchers.IO) {
                SafeUtils.safeCall("AstronomyLocation", "") {
                    val geocoder = Geocoder(this@MainActivity, Locale.getDefault())
                    val list = geocoder.getFromLocation(location.latitude, location.longitude, 1)
                    val addr = list?.firstOrNull()
                    listOfNotNull(
                        addr?.locality ?: addr?.subAdminArea,
                        addr?.adminArea ?: addr?.countryName
                    ).distinct().joinToString(", ")
                }
            }
            val label = if (placeName.isNotBlank()) {
                placeName
            } else {
                String.format(Locale.US, "Approximate location (%.2f, %.2f)", location.latitude, location.longitude)
            }
            viewModel.refreshAstronomy(
                latitude = location.latitude,
                longitude = location.longitude,
                locationName = label
            )
        }
    }

    private fun pinSiteToAndroidHomeScreen(title: String, url: String) {
        SafeUtils.safeRun("PinShortcut") {
            if (!WebAppPolicy.isSupportedShortcutUrl(url)) {
                viewModel.onShowToast("Only http and https websites can be added as Home screen apps.")
                return@safeRun
            }
            val manifest = GeckoEngineManager.manifestForUrl(url)
            val app = WebAppPolicy.buildFromPage(
                pageUrl = url,
                pageTitle = title,
                customName = title,
                manifest = manifest
            )
            val icon = WebAppRegistry.renderMonogramIconBitmap(app.name, app.themeColorHex)
            when (val result = WebAppRegistry.pinShortcutToLauncher(this, app, icon)) {
                is PinShortcutResult.Pinned -> {
                    viewModel.onShowToast("Added ${app.name} to Home screen.")
                }
                is PinShortcutResult.SavedRegistryOnly -> {
                    viewModel.onShowToast(result.reason)
                }
                is PinShortcutResult.Failed -> {
                    viewModel.onShowToast(result.reason)
                }
            }
        }
    }
}

@Composable
private fun LumaBrowserRoot(
    viewModel: BrowserViewModel,
    isInPipMode: Boolean,
    initialDarkWebSwitcher: Boolean = false,
    onDarkWebSwitcherConsumed: () -> Unit = {},
    openWatchOfflineNonce: Int = 0,
    onPinToHomeScreen: (String, String) -> Unit,
    onQueryLocation: () -> Unit,
    onExitApp: () -> Unit
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    var darkWebTabs by remember {
        mutableStateOf(com.example.darkweb.DarkWebStore.loadTabs(context))
    }
    var darkWebTorSnapshot by remember {
        mutableStateOf(com.example.darkweb.DarkWebStore.loadTorStatusSnapshot(context))
    }
    DisposableEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                darkWebTabs = com.example.darkweb.DarkWebStore.loadTabs(context)
                darkWebTorSnapshot = com.example.darkweb.DarkWebStore.loadTorStatusSnapshot(context)
            }
        }
        SafeUtils.safeRun("DarkWebSync") {
            ContextCompat.registerReceiver(
                context,
                receiver,
                IntentFilter(com.example.darkweb.DarkWebStore.ACTION_DARKWEB_STATE_CHANGED),
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
        }
        onDispose {
            SafeUtils.safeRun("DarkWebSync") { context.unregisterReceiver(receiver) }
        }
    }

    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val settingsLoaded by viewModel.settingsLoaded.collectAsStateWithLifecycle()
    val cluster by viewModel.clusterState.collectAsStateWithLifecycle()
    val addressBar by viewModel.addressBar.collectAsStateWithLifecycle()
    val suggestions by viewModel.suggestions.collectAsStateWithLifecycle()
    val fullscreenState by viewModel.fullscreenState.collectAsStateWithLifecycle()
    val fullscreenVideoState by viewModel.fullscreenVideoState.collectAsStateWithLifecycle()
    val surfaceRecoveryToken by viewModel.surfaceRecoveryToken.collectAsStateWithLifecycle()
    val addressBarVisible by viewModel.addressBarVisible.collectAsStateWithLifecycle()
    val activePanel by viewModel.activePanel.collectAsStateWithLifecycle()
    val showFindBar by viewModel.showFindBar.collectAsStateWithLifecycle()
    val findQuery by viewModel.findQuery.collectAsStateWithLifecycle()
    val engineStatus by viewModel.engineStatus.collectAsStateWithLifecycle()
    val astronomy by viewModel.astronomy.collectAsStateWithLifecycle()
    val privateSessionSearch by viewModel.privateSessionSearch.collectAsStateWithLifecycle()
    val cacheOptimizeState by viewModel.cacheOptimizeState.collectAsStateWithLifecycle()
    val tabSwitchDirection by viewModel.tabSwitchDirection.collectAsStateWithLifecycle()
    val isScrollAtTop by viewModel.isScrollAtTop.collectAsStateWithLifecycle()
    val openingFinished by viewModel.openingFinished.collectAsStateWithLifecycle()
    val homeReady by viewModel.homeReady.collectAsStateWithLifecycle()
    val homepageEntrancePlayed by viewModel.homepageEntrancePlayed.collectAsStateWithLifecycle()
    var openingExitStarted by remember { mutableStateOf(openingFinished) }
    LaunchedEffect(openingFinished) {
        if (openingFinished) openingExitStarted = true
    }
    val updateState by viewModel.updateState.collectAsStateWithLifecycle()
    val showUpdateDialog by viewModel.showUpdateDialog.collectAsStateWithLifecycle()
    val updateDialogMinimized by viewModel.updateDialogMinimized.collectAsStateWithLifecycle()
    val whatsNewExpanded by viewModel.whatsNewExpanded.collectAsStateWithLifecycle()
    val entryUpdatePromptRelease by viewModel.entryUpdatePromptRelease.collectAsStateWithLifecycle()
    val activeMediaInfo by com.example.media.MediaPlaybackBridge.mediaInfo.collectAsStateWithLifecycle()
    val offlineTracks by com.example.media.OfflineMediaRepository.savedTracks.collectAsStateWithLifecycle()
    val offlineSaveState by com.example.media.OfflineMediaRepository.activeSaveState.collectAsStateWithLifecycle()
    val offlineTotalBytes by com.example.media.OfflineMediaRepository.totalStorageBytes.collectAsStateWithLifecycle()
    val offlinePlayingId by com.example.media.OfflineMediaRepository.playingOfflineTrackId.collectAsStateWithLifecycle()
    val isPowerSaveMode = remember(context) {
        (context.getSystemService(Context.POWER_SERVICE) as? PowerManager)?.isPowerSaveMode == true
    }

    val density = LocalDensity.current
    val imeVisible = WindowInsets.ime.getBottom(density) > 0
    var lastImeVisible by remember { mutableStateOf(imeVisible) }
    // Keep webpage viewport rock-steady (zero jump, flash, or reflow) while the keyboard opens
    // OR closes from tapping the URL bar, while still allowing webpage <input> fields to lift cleanly.
    var suppressWebImePadding by remember { mutableStateOf(false) }
    LaunchedEffect(addressBar.isEditing, imeVisible) {
        if (addressBar.isEditing) {
            suppressWebImePadding = true
        } else if (!imeVisible) {
            suppressWebImePadding = false
        }
    }
    LaunchedEffect(imeVisible) {
        if (imeVisible != lastImeVisible) {
            lastImeVisible = imeVisible
            viewModel.onConfigurationOrKeyboardChanged()
        }
    }

    val bookmarks by viewModel.bookmarks.collectAsStateWithLifecycle()
    val history by viewModel.history.collectAsStateWithLifecycle()
    val downloads by viewModel.downloads.collectAsStateWithLifecycle()
    val downloadMetrics by viewModel.downloadMetrics.collectAsStateWithLifecycle()
    val shortcuts by viewModel.shortcuts.collectAsStateWithLifecycle()
    val pendingSettingsDeepLink by viewModel.pendingSettingsDeepLink.collectAsStateWithLifecycle()
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    val keyboardController = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    val sitePermissions by viewModel.sitePermissions.collectAsStateWithLifecycle()
    val siteSettings by viewModel.siteSettings.collectAsStateWithLifecycle()
    val audioCapabilities by viewModel.audioCapabilities.collectAsStateWithLifecycle()
    val addons by viewModel.addons.collectAsStateWithLifecycle()
    val pendingAddonInstall by viewModel.pendingAddonInstall.collectAsStateWithLifecycle()

    val contextMenuRequest by viewModel.contextMenuRequest.collectAsStateWithLifecycle()
    val webPrompt by viewModel.webPrompt.collectAsStateWithLifecycle()
    val sitePermission by viewModel.sitePermission.collectAsStateWithLifecycle()
    val blockedPopupsByTab by viewModel.blockedPopupsByTab.collectAsStateWithLifecycle()
    val popupBlockedBanner by viewModel.popupBlockedBanner.collectAsStateWithLifecycle()
    val externalAppNotice by viewModel.externalAppNotice.collectAsStateWithLifecycle()
    val downloadStartedNotice by viewModel.downloadStartedNotice.collectAsStateWithLifecycle()
    val ftpStatesByTab by viewModel.ftpStatesByTab.collectAsStateWithLifecycle()
    var bottomChromeHeightPx by remember { mutableIntStateOf(0) }

    val reducedMotion = rememberReducedMotion()
    var showMenuSheet by remember { mutableStateOf(false) }
    var showShieldDialog by remember { mutableStateOf(false) }
    var showBlockedPopupsDialog by remember { mutableStateOf(false) }
    var showInstallWebAppDialog by remember { mutableStateOf(false) }
    var showInstalledWebAppsDialog by remember { mutableStateOf(false) }
    LaunchedEffect(context) { WebAppRegistry.ensureLoaded(context) }
    val installedWebApps by WebAppRegistry.apps.collectAsStateWithLifecycle()
    val detectedManifests by GeckoEngineManager.detectedManifestByHost.collectAsStateWithLifecycle()
    var editingGroup by remember { mutableStateOf<com.example.core.TabGroup?>(null) }
    var movingTabId by remember { mutableStateOf<String?>(null) }
    var shortcutActionsTarget by remember { mutableStateOf<ShortcutEntity?>(null) }
    var showShortcutDialog by remember { mutableStateOf(false) }
    var editingShortcut by remember { mutableStateOf<ShortcutEntity?>(null) }
    var pendingFileRequest by remember { mutableStateOf<FileUploadRequest?>(null) }
    var pendingAndroidPermRequest by remember { mutableStateOf<AndroidPermRequest?>(null) }
    var showExitDialog by remember { mutableStateOf(false) }
    var isExiting by remember { mutableStateOf(false) }

    val activeTab = cluster.tabs.firstOrNull { it.id == cluster.activeTabId } ?: cluster.tabs.firstOrNull()
    val activeTabBlockedPopups = remember(blockedPopupsByTab, activeTab?.id) {
        activeTab?.let { blockedPopupsByTab[it.id].orEmpty() }.orEmpty()
    }
    val activeSiteCanonicalHost = remember(activeTab?.url) {
        PopupBlockerPolicy.canonicalSiteHost(activeTab?.url.orEmpty())
    }
    val activeGroup = activeTab?.groupId?.let { gid -> cluster.groups.firstOrNull { it.id == gid } }
    val groupTabs = remember(cluster.tabs, activeGroup?.id, activeTab?.isPrivate) {
        if (activeGroup == null) emptyList()
        else cluster.tabs.filter { it.groupId == activeGroup.id && it.isPrivate == activeGroup.isPrivate }
    }
    val otherGroups = remember(cluster.groups, activeGroup?.id, activeTab?.isPrivate) {
        val isPriv = activeTab?.isPrivate == true
        cluster.groups.filter { it.isPrivate == isPriv && it.id != activeGroup?.id }
    }
    val tabCountInMode = cluster.tabs.count { it.isPrivate == (activeTab?.isPrivate == true) }
    val isCurrentBookmarked = activeTab != null && !activeTab.isHomepage &&
        bookmarks.any { it.url == activeTab.url }
    val activeTabManifest = remember(detectedManifests, activeTab?.url) {
        val url = activeTab?.url.orEmpty()
        if (url.isBlank() || activeTab?.isHomepage == true) null
        else detectedManifests[com.example.core.DarkWebsitePolicy.canonicalHostKey(url)]
    }
    val isCurrentTabInstallablePwa = remember(activeTab?.url, activeTabManifest) {
        val url = activeTab?.url.orEmpty()
        if (url.isBlank() || activeTab?.isHomepage == true) false
        else WebAppPolicy.isYoutubeAppHost(url) || (activeTabManifest != null && WebAppPolicy.isInstallablePwa(activeTabManifest))
    }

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
            scope.launch { snackbarHostState.showSnackbar("Location permission declined. Using timezone sky estimate.") }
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

    val mediaSnapshot by com.example.media.MediaPlaybackBridge.mediaInfo.collectAsStateWithLifecycle()
    var bgPermPromptDismissed by remember { mutableStateOf(false) }
    var showBgPermDialog by remember { mutableStateOf(false) }
    var bgPermPromptText by remember { mutableStateOf<String?>(null) }
    var startupNotifAskedThisOpen by remember { mutableStateOf(false) }
    var startupNotifInFlight by remember { mutableStateOf(false) }
    var showStartupNotifSettingsDialog by remember { mutableStateOf(false) }
    val startupNotifPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { _ ->
        startupNotifInFlight = false
    }
    LaunchedEffect(openingExitStarted, openingFinished, isExiting) {
        val startupReady = openingExitStarted || openingFinished
        if (!startupReady || isExiting || startupNotifAskedThisOpen) return@LaunchedEffect
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            startupNotifAskedThisOpen = true
            return@LaunchedEffect
        }
        val granted = com.example.media.BatteryOptimizationHelper.hasNotificationPermission(context)
        if (granted) {
            startupNotifAskedThisOpen = true
            return@LaunchedEffect
        }
        startupNotifAskedThisOpen = true
        val prefs = context.getSharedPreferences("luma_notif_prefs", Context.MODE_PRIVATE)
        val requestedOnce = prefs.getBoolean("notif_perm_requested_once", false)
        val act = context as? ComponentActivity
        val shouldShowRationale = act != null && androidx.core.app.ActivityCompat
            .shouldShowRequestPermissionRationale(act, Manifest.permission.POST_NOTIFICATIONS)
        if (!requestedOnce || shouldShowRationale) {
            prefs.edit().putBoolean("notif_perm_requested_once", true).apply()
            startupNotifInFlight = true
            SafeUtils.safeRun("StartupNotifPerm") {
                startupNotifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        } else {
            showStartupNotifSettingsDialog = true
        }
    }
    val bgNotifPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        // Do not surprise-chain battery settings if the user just declined notifications.
        if (granted && !com.example.media.BatteryOptimizationHelper.isIgnoringBatteryOptimizations(context)) {
            com.example.media.BatteryOptimizationHelper.launchBatteryExemptionWithFallback(context)
        }
    }
    LaunchedEffect(mediaSnapshot.isPlaying, settings.backgroundPlayEnabled, startupNotifInFlight, showStartupNotifSettingsDialog) {
        if (!mediaSnapshot.isPlaying || !settings.backgroundPlayEnabled || bgPermPromptDismissed) return@LaunchedEffect
        if (startupNotifInFlight || showStartupNotifSettingsDialog) return@LaunchedEffect
        val snap = com.example.media.BatteryOptimizationHelper.readBackgroundPermissionSnapshot(context)
        val summary = com.example.core.BackgroundPlaybackPolicy.buildDetailedPermissionSummary(snap)
        if (summary != null) {
            bgPermPromptText = summary
            showBgPermDialog = true
        }
    }

    val backPressContext = BackPressContext(
        confirmBeforeExit = settings.confirmBeforeExit,
        isExitDialogVisible = showExitDialog,
        isExiting = isExiting,
        isFullscreen = fullscreenState.isFullscreen,
        showMenuSheet = showMenuSheet,
        showShieldDialog = showShieldDialog,
        showBlockedPopupsDialog = showBlockedPopupsDialog,
        showUpdateDialog = showUpdateDialog,
        hasEntryUpdatePrompt = entryUpdatePromptRelease != null,
        hasContextMenu = contextMenuRequest != null,
        hasEditingGroup = editingGroup != null,
        hasMovingTabDialog = movingTabId != null,
        hasShortcutActions = shortcutActionsTarget != null,
        showShortcutDialog = showShortcutDialog,
        hasWebPrompt = webPrompt != null,
        hasSitePermissionPrompt = sitePermission != null,
        hasAddonInstallPrompt = pendingAddonInstall != null,
        showFindBar = showFindBar,
        isAddressBarEditing = addressBar.isEditing,
        hasOpenPanel = activePanel != ActivePanel.None,
        hasActiveTab = activeTab != null,
        isActiveTabHomepage = activeTab?.isHomepage ?: true,
        isActiveTabPopup = activeTab?.isPopupTab == true,
        canActiveTabGoBack = activeTab?.canGoBack == true,
        isActiveTabFtp = activeTab?.isFtpPage == true,
        totalTabCount = cluster.tabs.size
    )

    BackHandler(enabled = ExitProtectionPolicy.shouldInterceptBack(backPressContext)) {
        when (ExitProtectionPolicy.resolveBackAction(backPressContext)) {
            BackPressAction.DISMISS_EXIT_DIALOG -> showExitDialog = false
            BackPressAction.FULLSCREEN_BACK -> viewModel.goBack()
            BackPressAction.DISMISS_MENU_SHEET -> showMenuSheet = false
            BackPressAction.DISMISS_SHIELD_DIALOG -> showShieldDialog = false
            BackPressAction.DISMISS_BLOCKED_POPUPS_DIALOG -> showBlockedPopupsDialog = false
            BackPressAction.DISMISS_UPDATE_DIALOG -> viewModel.dismissUpdateDialog()
            BackPressAction.DISMISS_ENTRY_UPDATE_PROMPT -> viewModel.onEntryUpdateLater()
            BackPressAction.DISMISS_CONTEXT_MENU -> viewModel.dismissContextMenu()
            BackPressAction.DISMISS_GROUP_EDITOR -> editingGroup = null
            BackPressAction.DISMISS_MOVE_TAB_DIALOG -> movingTabId = null
            BackPressAction.DISMISS_SHORTCUT_ACTIONS -> shortcutActionsTarget = null
            BackPressAction.DISMISS_SHORTCUT_DIALOG -> showShortcutDialog = false
            BackPressAction.DISMISS_WEB_PROMPT -> viewModel.dismissWebPrompt()
            BackPressAction.DISMISS_SITE_PERMISSION -> viewModel.dismissSitePermission()
            BackPressAction.DISMISS_ADDON_INSTALL -> GeckoEngineManager.dismissPendingInstall(false)
            BackPressAction.CLOSE_FIND_BAR,
            BackPressAction.DISMISS_ADDRESS_EDITING,
            BackPressAction.CLOSE_PANEL,
            BackPressAction.HANDLE_TAB_BACK -> {
                val handled = viewModel.goBack()
                if (!handled && !isExiting) {
                    if (settings.confirmBeforeExit) {
                        showExitDialog = true
                    } else {
                        isExiting = true
                        onExitApp()
                    }
                }
            }
            BackPressAction.PROMPT_EXIT_CONFIRMATION -> {
                if (!isExiting) showExitDialog = true
            }
            BackPressAction.EXIT_IMMEDIATELY -> {
                if (!isExiting) {
                    isExiting = true
                    onExitApp()
                }
            }
        }
    }

    val homeRevealed = openingExitStarted || openingFinished
    val typingInWebPageInput = !addressBar.isEditing &&
        imeVisible &&
        !suppressWebImePadding &&
        activeTab != null &&
        !activeTab.isHomepage
    val showBottomChrome = homeRevealed &&
        !fullscreenState.isFullscreen &&
        !isInPipMode &&
        activePanel == ActivePanel.None &&
        !typingInWebPageInput &&
        (addressBarVisible || addressBar.isEditing || (activeTab?.isHomepage == true))

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0)
    ) { _ ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
        ) {
            // Layer 1: Web/home/FTP viewport.
            // On web tabs, reserves exact bottom padding above the unified bottom chrome (plus system nav inset)
            // so website fixed bottom navigation bars (e.g. YouTube Home/Shorts/You) never render below the URL bar.
            val applyWebImePadding = !suppressWebImePadding &&
                !addressBar.isEditing &&
                !fullscreenState.isFullscreen &&
                !isInPipMode &&
                activeTab != null &&
                !activeTab.isHomepage
            val navBottomPx = WindowInsets.navigationBars.getBottom(density)
            val navBottomDp = with(density) { navBottomPx.toDp() }
            val fallbackChromeDp = if (activeGroup != null && groupTabs.isNotEmpty() && !addressBar.isEditing) 124.dp else 64.dp
            val effectiveChromeDp = if (bottomChromeHeightPx > 0) {
                with(density) { bottomChromeHeightPx.toDp() }
            } else {
                fallbackChromeDp
            }
            val totalBottomChromePx = with(density) { effectiveChromeDp.roundToPx() } + navBottomPx
            val bottomChromePaddingDp = effectiveChromeDp + navBottomDp
            val onWebTabNow = activeTab != null && !activeTab.isHomepage && !activeTab.isFtpPage
            val webTargetBottomPaddingDp = when {
                !onWebTabNow || fullscreenState.isFullscreen || isInPipMode || activePanel != ActivePanel.None -> 0.dp
                typingInWebPageInput -> 0.dp
                showBottomChrome -> effectiveChromeDp + navBottomDp
                else -> navBottomDp
            }
            val webBottomPaddingDp by androidx.compose.animation.core.animateDpAsState(
                targetValue = webTargetBottomPaddingDp,
                animationSpec = LumaMotion.spec(reducedMotion, 180),
                label = "webViewportBottomPadding"
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .then(
                        if (applyWebImePadding && typingInWebPageInput) {
                            Modifier.imePadding()
                        } else if (onWebTabNow) {
                            Modifier.padding(bottom = webBottomPaddingDp)
                        } else {
                            Modifier
                        }
                    )
            ) {
                if (activeTab == null || activeTab.isHomepage) {
                    HomepageScreen(
                        isPrivate = activeTab?.isPrivate == true,
                        themeMode = settings.themeMode,
                        astronomy = astronomy,
                        shortcuts = shortcuts,
                        entranceReady = homeRevealed,
                        playEntranceAnimation = !homepageEntrancePlayed,
                        onEntranceAnimationPlayed = { viewModel.markHomepageEntrancePlayed() },
                        onRequestLocation = {
                            val granted = ContextCompat.checkSelfPermission(
                                context,
                                Manifest.permission.ACCESS_COARSE_LOCATION
                            ) == PackageManager.PERMISSION_GRANTED
                            if (granted) onQueryLocation()
                            else locationPermLauncher.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
                        },
                        onOpenShortcut = { shortcut ->
                            focusManager.clearFocus(force = true)
                            keyboardController?.hide()
                            viewModel.dismissAddressEditing()
                            viewModel.openUrlInActiveTab(shortcut.url)
                        },
                        onLongPressShortcut = { shortcutActionsTarget = it },
                        onAddShortcut = {
                            editingShortcut = null
                            showShortcutDialog = true
                        },
                        isKeyboardOrEditorOpen = addressBar.isEditing || imeVisible,
                        bottomChromePadding = bottomChromePaddingDp,
                        onDismissEditing = { viewModel.dismissAddressEditing() },
                        openWebTabs = cluster.tabs.filter { !it.isHomepage && it.isPrivate == (activeTab?.isPrivate == true) },
                        onOpenExistingTab = { tabId ->
                            viewModel.dismissAddressEditing()
                            viewModel.switchToTab(tabId)
                        },
                        onOpenWatchMovie = {
                            viewModel.dismissAddressEditing()
                            viewModel.setActivePanel(ActivePanel.WatchMovie)
                        },
                        privateSearchEngineLabel = com.example.core.PrivateSessionPolicy.labelFor(
                            privateSessionSearch.selectedEngine
                        ),
                        privateSelectionNonce = privateSessionSearch.selectionRevealNonce,
                        onOpenPrivateSearchPicker = { viewModel.requestPrivateSearchEnginePicker() },
                        cacheOptimizeState = cacheOptimizeState,
                        onOptimiseBrowser = { viewModel.startCacheOptimise() },
                        onDismissOptimiseCard = { viewModel.dismissCacheOptimiseCard() }
                    )
                } else if (activeTab.isFtpPage) {
                    val ftpState = ftpStatesByTab[activeTab.id]
                        ?: com.example.core.LocalNetworkPolicy.parseFtpUrl(activeTab.url)?.let { FtpTabUiState(parsedUrl = it) }
                    if (ftpState != null) {
                        FtpBrowserScreen(
                            state = ftpState,
                            bottomPadding = bottomChromePaddingDp,
                            onNavigateToPath = { path -> viewModel.navigateFtpPath(path) },
                            onNavigateParent = { viewModel.navigateFtpParent() },
                            onRefresh = { viewModel.refreshFtpTab(activeTab.id) },
                            onDownloadFile = { entry -> viewModel.downloadFtpEntry(entry) },
                            onOpenLoginDialog = { viewModel.openFtpLoginDialog() },
                            onDismissLoginDialog = { viewModel.dismissFtpLoginDialog() },
                            onSubmitCredentials = { user, pass, useFtps ->
                                viewModel.submitFtpCredentials(user, pass, useFtps)
                            },
                            modifier = Modifier
                                .fillMaxSize()
                                .statusBarsPadding()
                        )
                    }
                } else {
                    GeckoSurfaceContainer(
                        activeTab = activeTab,
                        tabSwitchDirection = tabSwitchDirection,
                        isScrollAtTop = isScrollAtTop,
                        addressBarVisible = addressBarVisible,
                        bottomInsetPx = if (showBottomChrome && !addressBar.isEditing) totalBottomChromePx else navBottomPx,
                        engineStatus = engineStatus,
                        isFullscreen = fullscreenState.isFullscreen,
                        isInPip = isInPipMode,
                        fullscreenVideoState = fullscreenVideoState,
                        enhancedVideoPlayerEnabled = settings.enhancedVideoPlayerEnabled,
                        surfaceRecoveryToken = surfaceRecoveryToken,
                        settingsReady = settingsLoaded,
                        sessionManager = viewModel.sessionManager,
                        onAttachGeckoView = { viewModel.attachGeckoView(it) },
                        onRetryEngine = { viewModel.retryEngineAndReload() },
                        onGoHome = { viewModel.openHomepageInActiveTab() },
                        onReloadTab = { viewModel.reloadOrStop() },
                        onGoBack = { viewModel.goBack() },
                        onGoForward = { viewModel.goForward() },
                        onRevealAddressBar = { viewModel.revealAddressBar() },
                        onToggleVideoPlayPause = { viewModel.toggleFullscreenVideoPlayPause() },
                        onSeekVideoTo = { viewModel.seekFullscreenVideoTo(it) },
                        onSeekVideoBy = { viewModel.seekFullscreenVideoBy(it) },
                        onSetVideoRate = { viewModel.setFullscreenVideoRate(it) },
                        onSelectVideoQuality = { viewModel.selectFullscreenVideoQuality(it) },
                        onPreviousVideo = { viewModel.previousFullscreenVideo() },
                        onNextVideo = { viewModel.nextFullscreenVideo() },
                        onSetVideoControlsLocked = { viewModel.setFullscreenVideoControlsLocked(it) },
                        onExitFullscreen = { viewModel.requestExitFullscreen() }
                    )
                }

                    androidx.compose.animation.AnimatedVisibility(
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

                    // Full chrome hides cleanly off-screen on scroll down (zero partial strip, tab, or menu remnants).
                    // Reveal via scrolling up, bottom-edge swipe up, or first-step Back press.
                    val onHomepageNow = activeTab == null || activeTab.isHomepage
                    if (addressBar.isEditing && !onHomepageNow && !fullscreenState.isFullscreen && !isInPipMode && activePanel == ActivePanel.None) {
                        // Dismiss immediately on touch-down on web pages only; Homepage handles first-tap directly
                        // so tapping YouTube or any shortcut immediately navigates on the first tap.
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .pointerInput(Unit) {
                                    awaitPointerEventScope {
                                        while (true) {
                                            val event = awaitPointerEvent(PointerEventPass.Initial)
                                            if (event.changes.any { it.changedToDownIgnoreConsumed() }) {
                                                event.changes.forEach { it.consume() }
                                                viewModel.dismissAddressEditing()
                                            }
                                        }
                                    }
                                }
                                .testTag("address_bar_outside_scrim")
                        )
                    }
                }

                // Snackbar positioned cleanly ABOVE the bottom address bar using a single union bottom inset
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .windowInsetsPadding(WindowInsets.ime.union(WindowInsets.navigationBars).only(WindowInsetsSides.Bottom))
                        .padding(
                            bottom = if (showBottomChrome) {
                                effectiveChromeDp + 6.dp
                            } else {
                                12.dp
                            }
                        )
                        .padding(horizontal = 12.dp)
                ) {
                    SnackbarHost(
                        hostState = snackbarHostState,
                        modifier = Modifier.testTag("luma_snackbar_host")
                    )
                }

                // Layer 2: GPU-composited bottom chrome overlay using a single union IME + navigation bar inset.
                // Sits just above gesture/nav inset when closed and flush directly above the keyboard with zero gap when editing.
                AnimatedVisibility(
                    visible = showBottomChrome,
                    enter = slideInVertically(
                        animationSpec = LumaMotion.springSnappy(reducedMotion),
                        initialOffsetY = { it }
                    ) + fadeIn(LumaMotion.spec(reducedMotion, 160)),
                    exit = slideOutVertically(
                        animationSpec = LumaMotion.springSnappy(reducedMotion),
                        targetOffsetY = { it }
                    ) + fadeOut(LumaMotion.spec(reducedMotion, 140)),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        AnimatedVisibility(
                            visible = !addressBar.isEditing && downloadStartedNotice != null,
                            enter = LumaMotion.pillEnter(reducedMotion),
                            exit = LumaMotion.pillExit(reducedMotion)
                        ) {
                            val notice = downloadStartedNotice
                            if (notice != null) {
                                var dragOffsetX by remember(notice.shownAtMs) { mutableFloatStateOf(0f) }
                                val metrics = downloadMetrics[notice.downloadId]
                                val bytesNow = metrics?.bytesDownloaded ?: 0L
                                val totalNow = metrics?.totalBytes ?: -1L
                                val progressText = when {
                                    totalNow > 0L -> {
                                        val pct = ((bytesNow * 100L) / totalNow).toInt().coerceIn(0, 100)
                                        "${formatNoticeBytes(bytesNow)} / ${formatNoticeBytes(totalNow)} ($pct%)"
                                    }
                                    bytesNow > 0L -> "${formatNoticeBytes(bytesNow)} downloaded"
                                    else -> "Tap to view in Downloads"
                                }
                                Surface(
                                    shape = RoundedCornerShape(16.dp),
                                    color = MaterialTheme.colorScheme.surface,
                                    tonalElevation = 6.dp,
                                    shadowElevation = 6.dp,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 4.dp)
                                        .offset { IntOffset(dragOffsetX.roundToInt(), 0) }
                                        .pointerInput(notice.shownAtMs) {
                                            detectHorizontalDragGestures(
                                                onDragEnd = {
                                                    if (abs(dragOffsetX) > 120f) {
                                                        viewModel.dismissDownloadStartedNotice()
                                                    } else {
                                                        dragOffsetX = 0f
                                                    }
                                                },
                                                onDragCancel = { dragOffsetX = 0f },
                                                onHorizontalDrag = { change, dragAmount ->
                                                    change.consume()
                                                    dragOffsetX += dragAmount
                                                }
                                            )
                                        }
                                        .clip(RoundedCornerShape(16.dp))
                                        .border(
                                            1.dp,
                                            MaterialTheme.colorScheme.primary.copy(alpha = 0.55f),
                                            RoundedCornerShape(16.dp)
                                        )
                                        .clickable { viewModel.openDownloadsAt(notice.downloadId) }
                                        .testTag("download_started_notice")
                                ) {
                                    Column(modifier = Modifier.fillMaxWidth()) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .heightIn(min = 52.dp)
                                                .padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 4.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Download,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(20.dp)
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            StarlightPulseDot(
                                                color = MaterialTheme.colorScheme.primary,
                                                reducedMotion = reducedMotion,
                                                size = 8.dp
                                            )
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = "Downloading ${notice.fileName}",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    fontWeight = FontWeight.Medium,
                                                    color = MaterialTheme.colorScheme.onSurface,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    text = progressText,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            TextButton(
                                                onClick = { viewModel.openDownloadsAt(notice.downloadId) },
                                                modifier = Modifier
                                                    .minimumInteractiveComponentSize()
                                                    .testTag("download_started_details_button")
                                            ) {
                                                Text("View")
                                            }
                                            IconButton(
                                                onClick = { viewModel.dismissDownloadStartedNotice() },
                                                modifier = Modifier
                                                    .minimumInteractiveComponentSize()
                                                    .testTag("download_started_dismiss_button")
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Close,
                                                    contentDescription = "Dismiss download notice",
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                        }
                                        if (totalNow > 0L) {
                                            LinearProgressIndicator(
                                                progress = { (bytesNow.toFloat() / totalNow.toFloat()).coerceIn(0f, 1f) },
                                                modifier = Modifier.fillMaxWidth()
                                            )
                                        } else {
                                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                                        }
                                    }
                                }
                            }
                        }

                        val activeExtNotice = externalAppNotice?.takeIf { it.tabId == activeTab?.id }
                        if (!addressBar.isEditing && activeExtNotice != null) {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                tonalElevation = 4.dp,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 4.dp)
                                    .border(
                                        1.dp,
                                        MaterialTheme.colorScheme.outline.copy(alpha = 0.65f),
                                        RoundedCornerShape(14.dp)
                                    )
                                    .testTag("external_app_blocked_notice")
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .padding(start = 12.dp, end = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Block,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "Blocked opening ${activeExtNotice.displayTarget}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    TextButton(
                                        onClick = { viewModel.allowExternalAppOnce() },
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .testTag("external_app_allow_once_button")
                                    ) {
                                        Text("Allow once")
                                    }
                                    IconButton(
                                        onClick = { viewModel.dismissExternalAppNotice() },
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .testTag("external_app_dismiss_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Close,
                                            contentDescription = "Dismiss external app notice",
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }

                        val activePopupBanner = popupBlockedBanner?.takeIf { it.tabId == activeTab?.id }
                        AnimatedVisibility(
                            visible = !addressBar.isEditing && activeTab != null && !activeTab.isHomepage && activePopupBanner != null,
                            enter = fadeIn(LumaMotion.spec(reducedMotion, 160)) + slideInVertically(
                                animationSpec = LumaMotion.springSnappy(reducedMotion),
                                initialOffsetY = { it / 2 }
                            ),
                            exit = fadeOut(LumaMotion.spec(reducedMotion, 180)) + slideOutVertically(
                                animationSpec = LumaMotion.spec(reducedMotion, 180),
                                targetOffsetY = { it / 2 }
                            )
                        ) {
                            val banner = activePopupBanner
                            if (banner != null) {
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
                                    tonalElevation = 3.dp,
                                    modifier = Modifier
                                        .padding(horizontal = 12.dp, vertical = 3.dp)
                                        .heightIn(min = 48.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .border(
                                            1.dp,
                                            MaterialTheme.colorScheme.outline.copy(alpha = 0.65f),
                                            RoundedCornerShape(14.dp)
                                        )
                                        .clickable {
                                            viewModel.dismissPopupBlockedBanner()
                                            showBlockedPopupsDialog = true
                                        }
                                        .testTag("blocked_popups_indicator")
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Block,
                                            contentDescription = "Blocked popups",
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = banner.label,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Text(
                                            text = "Details",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                            }
                        }

                        val showMinimizedUpdatePill = !showUpdateDialog && updateDialogMinimized && (
                            updateState is AppUpdateState.Downloading ||
                                updateState is AppUpdateState.Verifying ||
                                updateState is AppUpdateState.ReadyToInstall
                            )
                        AnimatedVisibility(visible = showMinimizedUpdatePill) {
                            val pillLabel = when (val st = updateState) {
                                is AppUpdateState.Downloading -> {
                                    val pct = if (st.totalBytes > 0L) "${((st.bytesDownloaded * 100L) / st.totalBytes).coerceIn(0L, 100L)}%" else ""
                                    "Updating v${st.release.versionName} $pct".trim()
                                }
                                is AppUpdateState.Verifying -> "Verifying v${st.release.versionName}..."
                                is AppUpdateState.ReadyToInstall -> "Update v${st.release.versionName} ready - Tap to install"
                                else -> "Update in progress"
                            }
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.primaryContainer,
                                tonalElevation = 4.dp,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 3.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable { viewModel.reopenMinimizedUpdateDialog() }
                                    .testTag("update_minimized_pill")
                            ) {
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 48.dp)
                                            .padding(horizontal = 12.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Download,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = pillLabel,
                                            style = MaterialTheme.typography.bodySmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Text(
                                            text = "Open",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                    if (updateState is AppUpdateState.Downloading) {
                                        val dl = updateState as AppUpdateState.Downloading
                                        if (dl.totalBytes > 0L) {
                                            androidx.compose.material3.LinearProgressIndicator(
                                                progress = { (dl.bytesDownloaded.toFloat() / dl.totalBytes.toFloat()).coerceIn(0f, 1f) },
                                                modifier = Modifier.fillMaxWidth()
                                            )
                                        } else {
                                            androidx.compose.material3.LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                                        }
                                    }
                                }
                            }
                        }

                        val showNativeMiniPlayer = !addressBar.isEditing && com.example.core.MiniPlayerPolicy.shouldShowNativeMiniPlayer(
                            currentUrl = activeTab?.url.orEmpty().ifBlank { activeMediaInfo.pageUrl },
                            isActive = activeMediaInfo.isActive,
                            hasTitle = activeMediaInfo.title.isNotBlank(),
                            isPlayerPageExpanded = activeMediaInfo.isPlayerPageExpanded,
                            isFullscreenVideo = fullscreenState.isFullscreen,
                            isOfflineLocalOwner = activeMediaInfo.isOfflineLocalOwner
                        )
                        val isYtmActiveTab = com.example.core.YouTubeMusicPolicy.isYouTubeMusicUrl(
                            activeTab?.url.orEmpty()
                        )
                        LaunchedEffect(isYtmActiveTab, showNativeMiniPlayer, activeTab?.url) {
                            if (isYtmActiveTab) {
                                com.example.engine.GeckoEngineManager.forceNotifyYtmNativeMiniState(
                                    showNativeMiniPlayer
                                )
                            } else {
                                com.example.engine.GeckoEngineManager.notifyYtmNativeMiniState(false)
                            }
                        }
                        var cachedMiniInfo by remember { mutableStateOf(activeMediaInfo) }
                        if (showNativeMiniPlayer && activeMediaInfo.isActive) {
                            cachedMiniInfo = activeMediaInfo
                        }
                        val miniDisplayInfo = if (showNativeMiniPlayer) activeMediaInfo else cachedMiniInfo
                        val miniAnimDuration = if (reducedMotion) 0 else 220
                        androidx.compose.animation.AnimatedVisibility(
                            visible = showNativeMiniPlayer,
                            enter = androidx.compose.animation.slideInVertically(
                                animationSpec = androidx.compose.animation.core.tween(miniAnimDuration),
                                initialOffsetY = { it }
                            ) + androidx.compose.animation.fadeIn(
                                animationSpec = androidx.compose.animation.core.tween(miniAnimDuration)
                            ),
                            exit = androidx.compose.animation.slideOutVertically(
                                animationSpec = androidx.compose.animation.core.tween(miniAnimDuration),
                                targetOffsetY = { it / 2 }
                            ) + androidx.compose.animation.fadeOut(
                                animationSpec = androidx.compose.animation.core.tween(miniAnimDuration)
                            )
                        ) {
                            com.example.ui.components.YouTubeMusicMiniPlayerBar(
                                mediaInfo = miniDisplayInfo,
                                isAppForeground = true,
                                isPowerSaveMode = isPowerSaveMode,
                                isReducedMotion = reducedMotion,
                                onOpenPlayer = {
                                    if (miniDisplayInfo.isOfflineLocalOwner) {
                                        viewModel.setActivePanel(ActivePanel.OfflineLibrary)
                                    } else {
                                        val openCmd = com.example.media.MediaPlaybackBridge.onOpenPlayerCommand
                                        if (openCmd != null) {
                                            openCmd.invoke()
                                        } else {
                                            com.example.engine.GeckoEngineManager.sendVideoCommand("ytm_open_player")
                                        }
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
                                    if (miniDisplayInfo.isOfflineLocalOwner) {
                                        com.example.media.OfflineMediaRepository.stopOfflinePlayback(context)
                                    } else {
                                        val stopCmd = com.example.media.MediaPlaybackBridge.onStopCommand
                                        if (stopCmd != null) {
                                            stopCmd.invoke()
                                        }
                                        com.example.media.MediaPlaybackBridge.stopService(context)
                                    }
                                }
                            )
                        }

                        FloatingAddressBar(
                            tab = activeTab,
                            activeGroup = activeGroup,
                            groupTabs = groupTabs,
                            otherGroups = otherGroups,
                            tabCountInMode = tabCountInMode,
                            addressBarState = addressBar,
                            suggestions = suggestions,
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
                        onGoHome = { viewModel.openHomepageInActiveTab() },
                        onOpenHomeInNewTab = { viewModel.openHomeInNewTab() },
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
                        onSelectGroupTab = { tid, dir ->
                            viewModel.switchToTab(tid, directionHint = dir)
                        },
                        onSwipeGroupTab = { delta -> viewModel.swipeGroupTab(delta) },
                        onNewBlankTabInGroup = { gid -> viewModel.openNewBlankTabInGroup(gid) },
                        onCloseTabFromStrip = { tid -> viewModel.closeTab(tid) },
                        onRemoveTabFromGroup = { tid -> viewModel.removeTabFromGroup(tid) },
                        onMoveTabToGroup = { tid -> movingTabId = tid },
                        onDuplicateTabFromStrip = { tid -> viewModel.duplicateTab(tid) },
                            onReorderGroupTab = { gid, fromId, toId ->
                                viewModel.reorderGroupTab(gid, fromId, toId)
                            },
                            themeMode = settings.themeMode,
                            isPrivateMode = activeTab?.isPrivate == true,
                            isKeyboardVisible = imeVisible,
                            onHeightChanged = { h -> bottomChromeHeightPx = h }
                        )
                    }
                }

            // Secondary Full-Screen Panels (TabSwitcher originates from tab button)
            AnimatedContent(
                targetState = activePanel,
                transitionSpec = {
                    val tabSwitcherIn = targetState is ActivePanel.TabSwitcher
                    val tabSwitcherOut = initialState is ActivePanel.TabSwitcher
                    when {
                        tabSwitcherIn -> {
                            (scaleIn(
                                initialScale = 0.92f,
                                transformOrigin = TransformOrigin(0.84f, 0.93f),
                                animationSpec = LumaMotion.spec(reducedMotion, 230)
                            ) + fadeIn(LumaMotion.spec(reducedMotion, 200)))
                                .togetherWith(fadeOut(LumaMotion.spec(reducedMotion, 150)))
                        }
                        tabSwitcherOut -> {
                            fadeIn(LumaMotion.spec(reducedMotion, 180))
                                .togetherWith(
                                    scaleOut(
                                        targetScale = 0.92f,
                                        transformOrigin = TransformOrigin(0.84f, 0.93f),
                                        animationSpec = LumaMotion.spec(reducedMotion, 190)
                                    ) + fadeOut(LumaMotion.spec(reducedMotion, 160))
                                )
                        }
                        else -> {
                            (fadeIn(LumaMotion.spec(reducedMotion, 210)) +
                                slideInVertically(LumaMotion.spec(reducedMotion, 220)) { it / 14 })
                                .togetherWith(
                                    fadeOut(LumaMotion.spec(reducedMotion, 160)) +
                                        slideOutVertically(LumaMotion.spec(reducedMotion, 160)) { it / 18 }
                                )
                        }
                    }
                },
                label = "activePanel"
            ) { panel ->
                when (panel) {
                    ActivePanel.None -> Unit
                    is ActivePanel.TabSwitcher -> {
                        LaunchedEffect(Unit) {
                            darkWebTabs = com.example.darkweb.DarkWebStore.loadTabs(context)
                            darkWebTorSnapshot = com.example.darkweb.DarkWebStore.loadTorStatusSnapshot(context)
                        }
                        TabSwitcherScreen(
                            cluster = cluster,
                            initialPrivate = activeTab?.isPrivate == true,
                            initialDarkWeb = initialDarkWebSwitcher,
                            darkWebTabs = darkWebTabs,
                            torPhase = darkWebTorSnapshot.first,
                            torPercent = darkWebTorSnapshot.second,
                            focusGroupId = panel.focusGroupId,
                            onSelectTab = {
                                onDarkWebSwitcherConsumed()
                                viewModel.switchToTab(it)
                            },
                            onNewTab = { priv ->
                                onDarkWebSwitcherConsumed()
                                viewModel.openExplicitNewBlankTab(priv)
                            },
                            onNewDarkWebTab = {
                                onDarkWebSwitcherConsumed()
                                viewModel.setActivePanel(ActivePanel.None)
                                SafeUtils.safeRun("DarkWebLaunch") {
                                    context.startActivity(
                                        com.example.darkweb.DarkWebActivity.createLaunchIntent(
                                            context = context,
                                            openNewTab = true
                                        )
                                    )
                                }
                            },
                            onSelectDarkWebTab = { dwId ->
                                onDarkWebSwitcherConsumed()
                                viewModel.setActivePanel(ActivePanel.None)
                                SafeUtils.safeRun("DarkWebLaunch") {
                                    context.startActivity(
                                        com.example.darkweb.DarkWebActivity.createLaunchIntent(
                                            context = context,
                                            openNewTab = false,
                                            tabId = dwId
                                        )
                                    )
                                }
                            },
                            onCloseDarkWebTab = { dwId ->
                                val remaining = darkWebTabs.filterNot { it.id == dwId }
                                darkWebTabs = remaining
                                if (remaining.isEmpty()) {
                                    com.example.darkweb.DarkWebStore.clearAllDarkWebSessionData(context)
                                    darkWebTorSnapshot = com.example.darkweb.TorPhase.DISCONNECTED to 0
                                    SafeUtils.safeRun("DarkWebClose") {
                                        context.startService(
                                            Intent(context, com.example.darkweb.tor.LumaTorForegroundService::class.java).apply {
                                                action = com.example.darkweb.DarkWebStore.ACTION_DISCONNECT_TOR
                                            }
                                        )
                                    }
                                } else {
                                    com.example.darkweb.DarkWebStore.saveTabs(context, remaining, remaining.first().id)
                                    SafeUtils.safeRun("DarkWebClose") {
                                        context.sendBroadcast(
                                            Intent(com.example.darkweb.DarkWebStore.ACTION_DARKWEB_STATE_CHANGED).apply {
                                                setPackage(context.packageName)
                                            }
                                        )
                                    }
                                }
                            },
                            onCloseTab = { viewModel.closeTab(it) },
                            onCloseOthers = { viewModel.closeOtherTabs(it) },
                            onDuplicateTab = { viewModel.duplicateTab(it) },
                            onTogglePin = { viewModel.togglePinTab(it) },
                            onMoveTabToGroup = { tid -> movingTabId = tid },
                            onToggleGroupCollapse = { viewModel.toggleGroupCollapsed(it) },
                            onEditGroup = { editingGroup = it },
                            onOpenSettings = {
                                onDarkWebSwitcherConsumed()
                                viewModel.setActivePanel(ActivePanel.Settings)
                            },
                            onDismiss = {
                                onDarkWebSwitcherConsumed()
                                viewModel.setActivePanel(ActivePanel.None)
                            }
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
                    is ActivePanel.Downloads -> {
                        DownloadsScreen(
                            downloads = downloads,
                            liveMetrics = downloadMetrics,
                            focusDownloadId = panel.focusDownloadId,
                            onOpenDownload = { item ->
                                DownloadStreamer.openDownloadedFile(context, item.localUri, item.mimeType) { msg ->
                                    scope.launch { snackbarHostState.showSnackbar(msg) }
                                }
                            },
                            onShareDownload = { item ->
                                DownloadStreamer.shareDownloadedFile(
                                    context = context,
                                    localUri = item.localUri,
                                    mimeType = item.mimeType,
                                    fileName = item.fileName
                                ) { msg ->
                                    scope.launch { snackbarHostState.showSnackbar(msg) }
                                }
                            },
                            onPause = { id -> viewModel.pauseDownload(id) },
                            onResume = { id -> viewModel.resumeDownload(id) },
                            onCancel = { id -> viewModel.cancelDownload(id) },
                            onRetry = { id -> viewModel.retryDownload(id) },
                            onOpenSourceLink = { url -> viewModel.openDownloadSourceLink(url) },
                            onDelete = { id -> viewModel.deleteDownload(id) },
                            onClearAll = { viewModel.clearDownloads() },
                            onBack = { viewModel.setActivePanel(ActivePanel.None) }
                        )
                    }
                    ActivePanel.Settings -> {
                        SettingsScreen(
                            settings = settings,
                            sitePermissions = sitePermissions,
                            siteSettings = siteSettings,
                            currentSiteHost = activeTab?.takeIf { !it.isHomepage }?.url.orEmpty(),
                            updateState = updateState,
                            onSelectSearchEngine = { viewModel.setSearchEngine(it) },
                            onSelectPrivacyLevel = { viewModel.setPrivacyLevel(it) },
                            onSetWebRtc = { viewModel.setWebRtcEnabled(it) },
                            onSelectDoh = { provider, custom -> viewModel.setDohProvider(provider, custom) },
                            onSetHttpsOnly = { viewModel.setHttpsOnlyEnabled(it) },
                            onSelectTheme = { viewModel.setThemeMode(it) },
                            onSetSiteDarkMode = { host, mode ->
                                viewModel.setSiteDarkMode(host, mode)
                            },
                            onSetTextZoom = { viewModel.setTextZoom(it) },
                            onSetPermissionDefault = { type, mode ->
                                viewModel.setPermissionDefault(type, mode)
                            },
                            onToggleSitePermission = { host, type, granted ->
                                viewModel.setRememberedSitePermission(host, type, granted)
                            },
                            onDeleteSitePermission = { host, type ->
                                viewModel.deleteRememberedSitePermission(host, type)
                            },
                            onClearSitePermissions = { viewModel.clearAllRememberedSitePermissions() },
                            onUpsertSiteControl = { host, cookies, tracking, desktop ->
                                viewModel.upsertSiteControl(host, cookies, tracking, desktop)
                            },
                            onDeleteSiteControl = { host ->
                                viewModel.deleteSiteControl(host)
                            },
                            onSetBlockPopups = { enabled -> viewModel.setBlockPopupsEnabled(enabled) },
                            onAllowPopupsForSite = { host -> viewModel.allowPopupsForSite(host) },
                            onDisallowPopupsForSite = { host -> viewModel.disallowPopupsForSite(host) },
                            onSetEntryUpdatePrompts = { enabled -> viewModel.setEntryUpdatePromptsEnabled(enabled) },
                            onSetConfirmBeforeExit = { enabled -> viewModel.setConfirmBeforeExit(enabled) },
                            onSetBackgroundPlay = { enabled -> viewModel.setBackgroundPlayEnabled(enabled) },
                            onSetBackgroundCrossfade = { enabled -> viewModel.setBackgroundCrossfadeEnabled(enabled) },
                            onSetBackgroundCrossfadeSeconds = { sec -> viewModel.setBackgroundCrossfadeSeconds(sec) },
                            audioCapabilities = audioCapabilities,
                            onSetPreferMaxAudioQuality = { enabled -> viewModel.setPreferMaxAudioQuality(enabled) },
                            onSetAudioEqEnabled = { enabled -> viewModel.setAudioEqEnabled(enabled) },
                            onSelectAudioEqPreset = { preset -> viewModel.setAudioEqPreset(preset) },
                            onSetAudioEqBand = { idx, db -> viewModel.setAudioEqBandLevel(idx, db) },
                            onSetAudioLoudnessEnabled = { enabled -> viewModel.setAudioLoudnessEnabled(enabled) },
                            onSetAudioLoudnessGainMb = { mb -> viewModel.setAudioLoudnessGainMb(mb) },
                            onSetSpatialAudioEnabled = { enabled -> viewModel.setSpatialAudioEnabled(enabled) },
                            onSetAodAudioVisualEnabled = { enabled -> viewModel.setAodAudioVisualEnabled(enabled) },
                            onSetLockScreenVfxEnabled = { enabled -> viewModel.setLockScreenVfxEnabled(enabled) },
                            onSetEnhancedVideoPlayerEnabled = { enabled -> viewModel.setEnhancedVideoPlayerEnabled(enabled) },
                            onResetThemeDefaults = { viewModel.resetThemeDefaults() },
                            onClearData = { h, c, ca, s -> viewModel.clearBrowsingData(h, c, ca, s) },
                            onCheckForUpdates = { viewModel.openUpdateDialog() },
                            onOpenDownloads = { viewModel.setActivePanel(ActivePanel.Downloads()) },
                            onOpenAddons = { viewModel.setActivePanel(ActivePanel.Addons) },
                            installedWebAppsCount = installedWebApps.size,
                            onOpenInstalledWebApps = { showInstalledWebAppsDialog = true },
                            onOpenTips = { viewModel.setActivePanel(ActivePanel.Tips) },
                            onOpenAbout = { viewModel.setActivePanel(ActivePanel.About) },
                            initialDeepLink = pendingSettingsDeepLink,
                            onConsumeDeepLink = { viewModel.consumeSettingsDeepLink() },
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
                    ActivePanel.OfflineLibrary -> {
                        com.example.ui.screens.OfflineLibraryScreen(
                            tracks = offlineTracks,
                            saveState = offlineSaveState,
                            totalStorageBytes = offlineTotalBytes,
                            playingTrackId = offlinePlayingId,
                            isPlaying = activeMediaInfo.isOfflineLocalOwner && activeMediaInfo.isPlaying,
                            onPlayTrack = { item ->
                                com.example.media.OfflineMediaRepository.playOfflineTrack(context, item)
                            },
                            onTogglePause = {
                                if (activeMediaInfo.isPlaying) {
                                    com.example.media.MediaPlaybackBridge.onPauseCommand?.invoke()
                                } else {
                                    com.example.media.MediaPlaybackBridge.onPlayCommand?.invoke()
                                }
                            },
                            onDeleteTrack = { id ->
                                com.example.media.OfflineMediaRepository.deleteTrack(context, id)
                            },
                            onCancelSave = {
                                com.example.media.OfflineMediaRepository.cancelActiveSave()
                            },
                            onRetrySave = {
                                com.example.media.OfflineMediaRepository.retryLastSave(context)
                            },
                            onDismissSaveStatus = {
                                com.example.media.OfflineMediaRepository.clearSaveStatus()
                            },
                            onBack = { viewModel.setActivePanel(ActivePanel.None) }
                        )
                    }
                    ActivePanel.Tips -> {
                        com.example.ui.screens.TipsScreen(
                            themeMode = settings.themeMode,
                            initialLastSeenIndex = settings.lastSeenTipIndex,
                            onTipPageSettled = { page -> viewModel.saveLastSeenTipIndex(page) },
                            onTryAction = { action ->
                                when (action) {
                                    com.example.core.TipAction.OpenTabSwitcher -> {
                                        viewModel.setActivePanel(ActivePanel.TabSwitcher())
                                    }
                                    com.example.core.TipAction.OpenPrivateTab -> {
                                        viewModel.setActivePanel(ActivePanel.None)
                                        viewModel.openExplicitNewBlankTab(isPrivate = true)
                                    }
                                    com.example.core.TipAction.OpenDownloads -> {
                                        viewModel.setActivePanel(ActivePanel.Downloads())
                                    }
                                    com.example.core.TipAction.OpenSettingsHub -> {
                                        viewModel.openSettingsDeepLink(com.example.ui.SettingsDeepLink(group = null, itemId = null, focusSearch = false))
                                    }
                                    com.example.core.TipAction.OpenSettingsSearch -> {
                                        viewModel.openSettingsDeepLink(com.example.ui.SettingsDeepLink(focusSearch = true))
                                    }
                                    is com.example.core.TipAction.OpenSettingsItem -> {
                                        viewModel.openSettingsDeepLink(
                                            com.example.ui.SettingsDeepLink(
                                                group = action.group,
                                                itemId = action.itemId
                                            )
                                        )
                                    }
                                }
                            },
                            onBack = { viewModel.setActivePanel(ActivePanel.Settings) }
                        )
                    }
                    ActivePanel.WatchMovie -> {
                        val watchRepo = (context.applicationContext as LumaApplication).watchMovieRepository
                        val orientationHost = LocalOrientationController.current
                        WatchMovieRoot(
                            repository = watchRepo,
                            onBackToBrowser = {
                                orientationHost.onWatchPlayerActiveChanged(false)
                                viewModel.setActivePanel(ActivePanel.None)
                            },
                            onOpenUrlInBrowser = { targetUrl ->
                                orientationHost.onWatchPlayerActiveChanged(false)
                                viewModel.setActivePanel(ActivePanel.None)
                                viewModel.openUrlInActiveTab(targetUrl)
                            },
                            onRequestPipForPlayer = {
                                orientationHost.releaseWatchMovieOrientation(
                                    reason = "watch_enter_pip",
                                    immediateDefault = true
                                )
                                val act = context as? MainActivity
                                if (act != null) {
                                    runCatching {
                                        act.enterPictureInPictureMode(
                                            PictureInPictureParams.Builder()
                                                .setAspectRatio(Rational(16, 9))
                                                .build()
                                        )
                                    }
                                }
                            },
                            openOfflineNonce = openWatchOfflineNonce
                        )
                    }
                }
            }

            LumaOpeningAnimation(
                visible = !openingFinished,
                homeReady = homeReady,
                reducedMotion = reducedMotion,
                onExitPhaseStarted = { openingExitStarted = true },
                onFinished = { viewModel.markOpeningFinished() }
            )
        }
    }

    // Sheets & Dialogs
    if (showShieldDialog) {
        val currentRule = activeTab?.takeIf { it.hasCommittedPage }?.let { viewModel.siteRuleForUrl(it.url) }
        val darkStatusMap by GeckoEngineManager.siteDarkStatusByHost.collectAsStateWithLifecycle()
        val currentDarkStatus = activeTab?.takeIf { it.hasCommittedPage }?.let {
            darkStatusMap[com.example.core.DarkWebsitePolicy.canonicalHostKey(it.url)]
        }
        SiteShieldDialog(
            tab = activeTab,
            settings = settings,
            siteRule = currentRule,
            onCopyUrl = { text -> viewModel.copyToClipboard(text, "Copied") },
            onUpdateSiteControl = { host, cookies, tracking, desktop ->
                viewModel.upsertSiteControl(host, cookies, tracking, desktop)
            },
            onSetSiteDarkMode = { host, mode ->
                viewModel.setSiteDarkMode(host, mode)
            },
            siteDarkStatus = currentDarkStatus,
            onDismiss = { showShieldDialog = false },
            onOpenSettings = { viewModel.setActivePanel(ActivePanel.Settings) }
        )
    }

    if (showBlockedPopupsDialog) {
        val siteAllowed = PopupBlockerPolicy.isSitePopupAllowed(activeSiteCanonicalHost, settings.popupAllowedSites)
        BlockedPopupsDialog(
            sourceHost = activeSiteCanonicalHost,
            blockedEntries = activeTabBlockedPopups,
            isSiteAllowed = siteAllowed,
            onToggleAllowSite = { allow ->
                if (allow) {
                    viewModel.allowPopupsForSite(activeSiteCanonicalHost)
                } else {
                    viewModel.disallowPopupsForSite(activeSiteCanonicalHost)
                }
            },
            onOpenBlockedUrlOnce = { url -> viewModel.openBlockedPopupOnce(url) },
            onOpenPopupSettings = { viewModel.setActivePanel(ActivePanel.Settings) },
            onDismiss = { showBlockedPopupsDialog = false }
        )
    }

    if (showMenuSheet) {
        BrowserMenuSheet(
            tab = activeTab,
            isBookmarked = isCurrentBookmarked,
            onDismiss = { showMenuSheet = false },
            onBack = { viewModel.goBack() },
            onForward = { viewModel.goForward() },
            onReloadOrStop = { viewModel.reloadOrStop() },
            onNewTab = { viewModel.openExplicitNewBlankTab(false) },
            onNewPrivateTab = { viewModel.openExplicitNewBlankTab(true) },
            onNewDarkWebTab = {
                SafeUtils.safeRun("DarkWebLaunch") {
                    context.startActivity(
                        com.example.darkweb.DarkWebActivity.createLaunchIntent(
                            context = context,
                            openNewTab = true
                        )
                    )
                }
            },
            onGoHome = { viewModel.openHomepageInActiveTab() },
            onToggleBookmark = { viewModel.toggleBookmarkForCurrent() },
            onOpenBookmarks = { viewModel.setActivePanel(ActivePanel.Bookmarks) },
            onOpenHistory = { viewModel.setActivePanel(ActivePanel.History) },
            onOpenDownloads = { viewModel.setActivePanel(ActivePanel.Downloads()) },
            onOpenOfflineLibrary = { viewModel.setActivePanel(ActivePanel.OfflineLibrary) },
            onOpenAddons = { viewModel.setActivePanel(ActivePanel.Addons) },
            onOpenQr = { viewModel.setActivePanel(ActivePanel.QrScanner) },
            onFindInPage = { viewModel.openFindBar() },
            onToggleDesktopMode = { viewModel.toggleDesktopMode() },
            onToggleReaderMode = { viewModel.toggleReaderMode() },
            onTranslatePage = { viewModel.translateCurrentPage() },
            onSaveAsPdf = { viewModel.saveCurrentPageAsPdf() },
            onPinToHomeScreen = {
                if (activeTab != null && !activeTab.isHomepage) {
                    showInstallWebAppDialog = true
                }
            },
            isInstallablePwa = isCurrentTabInstallablePwa,
            onShare = {
                if (activeTab != null && !activeTab.isHomepage) {
                    viewModel.shareUrl(activeTab.url, activeTab.title)
                }
            },
            onCopyLink = {
                if (activeTab != null && activeTab.hasCommittedPage) {
                    viewModel.copyToClipboard(UrlUtils.stripUserinfo(activeTab.url))
                }
            },
            onOpenShield = { showShieldDialog = true },
            hasUpdateBadge = updateState is AppUpdateState.Available || updateState is AppUpdateState.ReadyToInstall,
            onOpenSettings = { viewModel.setActivePanel(ActivePanel.Settings) }
        )
    }

    if (showInstallWebAppDialog && activeTab != null && !activeTab.isHomepage) {
        val targetUrl = activeTab.url
        val targetTitle = activeTab.title
        val targetPrivate = activeTab.isPrivate
        val targetManifest = activeTabManifest
        InstallWebAppDialog(
            pageUrl = targetUrl,
            pageTitle = targetTitle,
            isPrivateTab = targetPrivate,
            manifest = targetManifest,
            onDismiss = { showInstallWebAppDialog = false },
            onConfirmInstall = { customName, _ ->
                showInstallWebAppDialog = false
                if (!WebAppPolicy.canCreateShortcutDirectly(targetPrivate)) {
                    viewModel.onShowToast(WebAppPolicy.privateTabBlockMessage())
                } else {
                    scope.launch {
                        val draft = WebAppPolicy.buildFromPage(
                            pageUrl = targetUrl,
                            pageTitle = targetTitle,
                            customName = customName,
                            manifest = targetManifest
                        )
                        val (bitmap, iconPath) = WebAppRegistry.fetchAndCacheIcon(
                            context = context,
                            appId = draft.id,
                            iconUrl = draft.iconUrl,
                            appName = draft.name,
                            themeColorHex = draft.themeColorHex,
                            isMaskable = draft.isMaskableIcon
                        )
                        val finalApp = draft.copy(iconFilePath = iconPath)
                        when (val result = WebAppRegistry.pinShortcutToLauncher(context, finalApp, bitmap)) {
                            is PinShortcutResult.Pinned -> {
                                viewModel.onShowToast("Added ${finalApp.name} to Home screen.")
                            }
                            is PinShortcutResult.SavedRegistryOnly -> {
                                viewModel.onShowToast(result.reason)
                            }
                            is PinShortcutResult.Failed -> {
                                viewModel.onShowToast(result.reason)
                            }
                        }
                    }
                }
            }
        )
    }

    if (showInstalledWebAppsDialog) {
        InstalledWebAppsDialog(
            apps = installedWebApps,
            onOpenApp = { app ->
                showInstalledWebAppsDialog = false
                SafeUtils.safeRun("OpenWebApp") {
                    context.startActivity(WebAppRegistry.buildLaunchIntent(context, app))
                }
            },
            onRenameApp = { id, newName ->
                WebAppRegistry.rename(context, id, newName)
            },
            onRemoveApp = { app ->
                WebAppRegistry.remove(context, app.id)
                viewModel.onShowToast("Removed ${app.name}. Remove launcher icon manually if pinned.")
            },
            onDismiss = { showInstalledWebAppsDialog = false }
        )
    }

    contextMenuRequest?.let { req ->
        val isPriv = activeTab?.isPrivate == true
        val ctxOtherGroups = cluster.groups.filter {
            it.isPrivate == isPriv && it.id != activeTab?.groupId
        }
        ContextMenuSheet(
            request = req,
            availableGroups = ctxOtherGroups,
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

    movingTabId?.let { targetTabId ->
        val targetTab = cluster.tabs.firstOrNull { it.id == targetTabId }
        val candidateGroups = cluster.groups.filter {
            it.isPrivate == (targetTab?.isPrivate == true) && it.id != targetTab?.groupId
        }
        if (candidateGroups.isNotEmpty()) {
            MoveToGroupDialog(
                groups = candidateGroups,
                onDismiss = { movingTabId = null },
                onSelectGroup = { destGroupId ->
                    viewModel.moveTabToGroup(targetTabId, destGroupId)
                    movingTabId = null
                }
            )
        } else {
            movingTabId = null
        }
    }

    shortcutActionsTarget?.let { target ->
        ShortcutActionsDialog(
            shortcut = target,
            onDismiss = { shortcutActionsTarget = null },
            onOpenPrivateTab = {
                viewModel.openLinkInNewTab(target.url, isPrivate = true, switchTo = true)
            },
            onOpenGroupTab = {
                viewModel.openLinkInGroup(target.url)
            },
            onEdit = {
                editingShortcut = target
                showShortcutDialog = true
            },
            onDelete = {
                viewModel.deleteShortcut(target.id)
            }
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

    if (privateSessionSearch.pickerVisible && activeTab?.isPrivate == true) {
        com.example.ui.dialogs.PrivateSearchEngineDialog(
            state = privateSessionSearch,
            onSelectEngine = { viewModel.selectPrivateSearchEngine(it) },
            onDismiss = { viewModel.dismissPrivateSearchEnginePicker() }
        )
    }

    com.example.ui.components.OptimiseBrowserCleanScreen(
        state = cacheOptimizeState,
        onDoneDismiss = { viewModel.dismissCacheOptimiseScreen() }
    )

    if (showUpdateDialog) {
        AppUpdateDialog(
            state = updateState,
            onDismiss = { viewModel.dismissUpdateDialog() },
            onMinimize = { viewModel.minimizeUpdateDialog() },
            whatsNewExpanded = whatsNewExpanded,
            onToggleWhatsNew = { viewModel.toggleWhatsNewExpanded() },
            onCheckAgain = { viewModel.checkForUpdates(userInitiated = true) },
            onStartDownload = { viewModel.startUpdateDownload() },
            onCancelDownload = { viewModel.cancelUpdateDownload() },
            onOpenUnknownAppsSettings = { viewModel.openUnknownAppsPermissionSettings() },
            onInstallReadyApk = { viewModel.installReadyApk() },
            onDirectDownload = { url -> viewModel.openDirectUpdateDownload(url) }
        )
    } else if (openingFinished && homeReady && !updateDialogMinimized) {
        entryUpdatePromptRelease?.let { release ->
            EntryUpdatePromptDialog(
                release = release,
                whatsNewExpanded = whatsNewExpanded,
                onToggleWhatsNew = { viewModel.toggleWhatsNewExpanded() },
                onDownloadNow = { viewModel.onEntryUpdateDownloadNow() },
                onLater = { viewModel.onEntryUpdateLater() }
            )
        }
    }

    if (showStartupNotifSettingsDialog && !isExiting) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { showStartupNotifSettingsDialog = false },
            title = { androidx.compose.material3.Text("Allow notifications") },
            text = {
                androidx.compose.material3.Text(
                    "Enable notifications so YouTube and YouTube Music keep playing smoothly in the background, and to show progress for Watch Movie offline downloads and browser downloads."
                )
            },
            confirmButton = {
                androidx.compose.material3.TextButton(
                    onClick = {
                        showStartupNotifSettingsDialog = false
                        com.example.media.BatteryOptimizationHelper.launchNotificationSettingsWithFallback(context, null)
                    },
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("main_startup_notif_settings_button")
                ) {
                    androidx.compose.material3.Text("Enable in Settings")
                }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(
                    onClick = { showStartupNotifSettingsDialog = false },
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    androidx.compose.material3.Text("Not now")
                }
            },
            modifier = Modifier.testTag("main_startup_notif_dialog")
        )
    }

    if (showBgPermDialog && bgPermPromptText != null && !isExiting) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = {
                showBgPermDialog = false
                bgPermPromptDismissed = true
            },
            title = { androidx.compose.material3.Text("Keep Luma background playback active") },
            text = { androidx.compose.material3.Text(bgPermPromptText ?: "") },
            confirmButton = {
                androidx.compose.material3.TextButton(
                    onClick = {
                        showBgPermDialog = false
                        bgPermPromptDismissed = true
                        val snap = com.example.media.BatteryOptimizationHelper.readBackgroundPermissionSnapshot(context)
                        when {
                            !snap.runtimeNotificationGranted && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU ->
                                bgNotifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            !snap.appNotificationsEnabled || !snap.channelEnabled || !snap.channelLockscreenVisible ->
                                com.example.media.BatteryOptimizationHelper.launchNotificationSettingsWithFallback(context)
                            !snap.batteryUnrestricted ->
                                com.example.media.BatteryOptimizationHelper.launchBatteryExemptionWithFallback(context)
                        }
                    },
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("main_bg_permission_continue")
                ) {
                    androidx.compose.material3.Text("Continue")
                }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(
                    onClick = {
                        showBgPermDialog = false
                        bgPermPromptDismissed = true
                    },
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    androidx.compose.material3.Text("Not now")
                }
            }
        )
    }

    if (showExitDialog && !isExiting) {
        ExitConfirmationDialog(
            onStay = { showExitDialog = false },
            onExit = {
                if (!isExiting) {
                    isExiting = true
                    showExitDialog = false
                    onExitApp()
                }
            }
        )
    }
}

private fun formatNoticeBytes(bytes: Long): String {
    if (bytes <= 0L) return "0 B"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return String.format(Locale.US, "%.0f KB", kb)
    val mb = kb / 1024.0
    if (mb < 1024.0) return String.format(Locale.US, "%.1f MB", mb)
    val gb = mb / 1024.0
    return String.format(Locale.US, "%.2f GB", gb)
}

