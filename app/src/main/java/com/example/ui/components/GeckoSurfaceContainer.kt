package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.core.BrowserTab
import com.example.core.SafeUtils
import com.example.engine.EngineStatus
import com.example.engine.TabSessionManager
import com.example.ui.theme.LumaSpace
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoView

/**
 * Keeps a single GeckoView instance mounted across web-tab switches and animates tab transitions smoothly.
 */
@Composable
fun GeckoSurfaceContainer(
    activeTab: BrowserTab,
    engineStatus: EngineStatus,
    isFullscreen: Boolean,
    isInPip: Boolean,
    sessionManager: TabSessionManager,
    onAttachGeckoView: (GeckoView?) -> Unit,
    onRetryEngine: () -> Unit,
    onGoHome: () -> Unit,
    onReloadTab: () -> Unit,
    onExitFullscreen: () -> Unit,
    modifier: Modifier = Modifier
) {
    val reducedMotion = rememberReducedMotion()
    var pulseKey by remember { mutableStateOf(activeTab.id) }
    var transitionTrigger by remember { mutableStateOf(false) }

    LaunchedEffect(activeTab.id) {
        if (pulseKey != activeTab.id) {
            pulseKey = activeTab.id
            transitionTrigger = true
        }
    }
    LaunchedEffect(transitionTrigger) {
        if (transitionTrigger) {
            kotlinx.coroutines.delay(if (reducedMotion) 0 else 130)
            transitionTrigger = false
        }
    }

    val scale by animateFloatAsState(
        targetValue = if (transitionTrigger) 0.97f else 1f,
        animationSpec = LumaMotion.spec(reducedMotion, 180),
        label = "tabScale"
    )
    val alpha by animateFloatAsState(
        targetValue = if (transitionTrigger) 0.78f else 1f,
        animationSpec = LumaMotion.spec(reducedMotion, 180),
        label = "tabAlpha"
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        if (engineStatus is EngineStatus.Failed) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(LumaSpace.xxl),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier
                        .widthIn(max = 460.dp)
                        .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(18.dp))
                ) {
                    Column(
                        modifier = Modifier.padding(LumaSpace.xl),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ErrorOutline,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(40.dp)
                        )
                        Spacer(modifier = Modifier.height(LumaSpace.md))
                        Text(
                            text = "Browser engine failed to start",
                            style = MaterialTheme.typography.titleLarge,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(LumaSpace.sm))
                        Text(
                            text = engineStatus.reason,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(LumaSpace.lg))
                        Row(horizontalArrangement = Arrangement.spacedBy(LumaSpace.md)) {
                            OutlinedButton(
                                onClick = onGoHome,
                                modifier = Modifier.minimumInteractiveComponentSize()
                            ) {
                                Icon(Icons.Rounded.Home, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Home")
                            }
                            Button(
                                onClick = onRetryEngine,
                                modifier = Modifier.minimumInteractiveComponentSize()
                            ) {
                                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Retry Engine")
                            }
                        }
                    }
                }
            }
        } else {
            val session: GeckoSession? = remember(activeTab.id, engineStatus) {
                sessionManager.getOrCreateSession(activeTab)
            }

            AndroidView(
                factory = { ctx ->
                    GeckoView(ctx).apply {
                        coverUntilFirstPaint(android.graphics.Color.BLACK)
                        onAttachGeckoView(this)
                    }
                },
                update = { geckoView ->
                    SafeUtils.safeRun("GeckoSurface") {
                        onAttachGeckoView(geckoView)
                        if (session != null && geckoView.session !== session) {
                            geckoView.setSession(session)
                        }
                    }
                },
                modifier = Modifier
                    .fillMaxSize()
                    .let { if (!isFullscreen && !isInPip) it.statusBarsPadding() else it }
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        this.alpha = alpha
                    }
            )

            AnimatedVisibility(
                visible = activeTab.hasCrashed,
                enter = fadeIn(LumaMotion.spec(reducedMotion, 180)) +
                    scaleIn(initialScale = 0.94f, animationSpec = LumaMotion.spec(reducedMotion, 180)),
                exit = fadeOut(LumaMotion.spec(reducedMotion, 140)) +
                    scaleOut(targetScale = 0.94f, animationSpec = LumaMotion.spec(reducedMotion, 140)),
                modifier = Modifier.align(Alignment.Center)
            ) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 6.dp,
                    modifier = Modifier
                        .padding(LumaSpace.xl)
                        .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(18.dp))
                ) {
                    Column(
                        modifier = Modifier.padding(LumaSpace.xl),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text("Tab stopped unexpectedly", style = MaterialTheme.typography.titleLarge)
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "Reload the page to restore your session.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        Button(
                            onClick = onReloadTab,
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Icon(Icons.Rounded.Refresh, contentDescription = null)
                            Spacer(modifier = Modifier.size(8.dp))
                            Text("Reload Tab")
                        }
                    }
                }
            }

            AnimatedVisibility(
                visible = isFullscreen && !isInPip,
                enter = fadeIn(LumaMotion.spec(reducedMotion, 200)) +
                    scaleIn(initialScale = 0.9f, animationSpec = LumaMotion.spec(reducedMotion, 200)),
                exit = fadeOut(LumaMotion.spec(reducedMotion, 160)) +
                    scaleOut(targetScale = 0.9f, animationSpec = LumaMotion.spec(reducedMotion, 160)),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .statusBarsPadding()
                    .padding(top = 12.dp, end = 12.dp)
            ) {
                Surface(
                    shape = CircleShape,
                    color = Color.Black.copy(alpha = 0.5f)
                ) {
                    IconButton(
                        onClick = onExitFullscreen,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("exit_fullscreen_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.FullscreenExit,
                            contentDescription = "Exit fullscreen",
                            tint = Color.White,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }
        }
    }
}
