package com.example.webapp

import android.app.ActivityManager
import android.app.PictureInPictureParams
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.util.Rational
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.OpenInBrowser
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import com.example.MainActivity
import com.example.core.BrowserSettings
import com.example.core.InstalledWebApp
import com.example.core.OrientationController
import com.example.core.SafeUtils
import com.example.core.ScopeNavigationDecision
import com.example.core.WebAppDisplayMode
import com.example.core.WebAppPolicy
import com.example.data.SettingsStore
import com.example.data.WebAppRegistry
import com.example.engine.GeckoEngineManager
import com.example.ui.theme.LumaBrowserTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.mozilla.geckoview.AllowOrDeny
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoSessionSettings
import org.mozilla.geckoview.GeckoView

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

    private var activeApp: InstalledWebApp? = null
    private var activeBitmap: Bitmap? = null
    private var geckoSession: GeckoSession? = null
    private var currentUrl: String = ""
    private var canGoBack: Boolean = false
    private var isFullscreen: Boolean = false
    private var showAppMenu = mutableStateOf(false)
    private var showRemoveConfirm = mutableStateOf(false)
    private var showSplash = mutableStateOf(true)
    private var isInPip = mutableStateOf(false)
    private var currentSettings = BrowserSettings()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        WebAppRegistry.ensureLoaded(this)

        val resolved = resolveAppFromIntent(intent)
        if (resolved == null) {
            finish()
            return
        }
        activeApp = resolved
        currentUrl = resolved.startUrl
        WebAppRegistry.markOpened(this, resolved.id)

        val iconBmp = WebAppRegistry.loadCachedIconOrMonogram(this, resolved)
        activeBitmap = iconBmp
        applyTaskDescription(resolved, iconBmp)
        applySystemBarAppearance(resolved)

        lifecycleScope.launch {
            val loadedSettings = runCatching {
                SettingsStore(applicationContext).settingsFlow.first()
            }.getOrDefault(BrowserSettings())
            currentSettings = loadedSettings
            ensureSessionReady(resolved, loadedSettings)
            setContent {
                LumaBrowserTheme(themeMode = loadedSettings.themeMode, isPrivateMode = false) {
                    WebAppStandaloneContent(
                        app = resolved,
                        iconBitmap = iconBmp,
                        showSplash = showSplash.value,
                        isFullscreen = isFullscreen,
                        isInPip = isInPip.value,
                        showAppMenu = showAppMenu.value,
                        showRemoveConfirm = showRemoveConfirm.value,
                        onAttachGeckoView = { view ->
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
                            geckoSession?.reload()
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
        }
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        isInPip.value = isInPictureInPictureMode
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (isFullscreen && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && currentSettings.backgroundPlayEnabled) {
            SafeUtils.safeRun("WebAppActivity") {
                val params = PictureInPictureParams.Builder()
                    .setAspectRatio(Rational(16, 9))
                    .build()
                enterPictureInPictureMode(params)
            }
        }
    }

    override fun onDestroy() {
        if (isFinishing) {
            SafeUtils.safeRun("WebAppActivity") {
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
        val sessionSettings = GeckoSessionSettings.Builder()
            .usePrivateMode(false)
            .useTrackingProtection(true)
            .userAgentMode(GeckoSessionSettings.USER_AGENT_MODE_MOBILE)
            .build()
        val session = GeckoSession(sessionSettings)

        session.navigationDelegate = object : GeckoSession.NavigationDelegate {
            override fun onLocationChange(session: GeckoSession, url: String?, perms: List<GeckoSession.PermissionDelegate.ContentPermission>, hasUserGesture: Boolean) {
                if (!url.isNullOrBlank()) {
                    currentUrl = url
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

        session.contentDelegate = object : GeckoSession.ContentDelegate {
            override fun onFirstComposite(session: GeckoSession) {
                showSplash.value = false
            }

            override fun onFirstContentfulPaint(session: GeckoSession) {
                showSplash.value = false
            }

            override fun onFullScreen(session: GeckoSession, fullScreen: Boolean) {
                isFullscreen = fullScreen
                if (fullScreen) {
                    applyImmersiveMode(true)
                } else {
                    applyImmersiveMode(app.displayMode == WebAppDisplayMode.FULLSCREEN)
                }
            }
        }

        session.open(runtime)
        session.loadUri(app.startUrl)
        geckoSession = session
        if (app.displayMode == WebAppDisplayMode.FULLSCREEN) {
            applyImmersiveMode(true)
        }
    }

    private fun handleAppBack() {
        when {
            showAppMenu.value -> showAppMenu.value = false
            isFullscreen -> geckoSession?.exitFullScreen()
            canGoBack -> geckoSession?.goBack()
            else -> moveTaskToBack(true)
        }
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
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun WebAppStandaloneContent(
    app: InstalledWebApp,
    iconBitmap: Bitmap,
    showSplash: Boolean,
    isFullscreen: Boolean,
    isInPip: Boolean,
    showAppMenu: Boolean,
    showRemoveConfirm: Boolean,
    onAttachGeckoView: (GeckoView) -> Unit,
    onBackPressed: () -> Unit,
    onRevealMenu: () -> Unit,
    onDismissMenu: () -> Unit,
    onReload: () -> Unit,
    onOpenInBrowser: () -> Unit,
    onRequestRemove: () -> Unit,
    onDismissRemove: () -> Unit,
    onConfirmRemove: () -> Unit
) {
    BackHandler(onBack = onBackPressed)
    val bgInt = remember(app.backgroundColorHex, app.themeColorHex) {
        WebAppRegistry.parseColorOrDefault(
            app.backgroundColorHex.ifBlank { app.themeColorHex },
            android.graphics.Color.parseColor("#0F1117")
        )
    }
    val splashBg = Color(bgInt)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(splashBg)
            .then(
                if (isFullscreen || isInPip) Modifier else Modifier.statusBarsPadding().navigationBarsPadding()
            )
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
                                text = "Standalone app mode",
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
                        label = "Remove shortcut data",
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
                    Text("Removes this app entry from LumaBrowser. If an icon was pinned to your Android home screen, you may need to remove it manually from your launcher.")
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
