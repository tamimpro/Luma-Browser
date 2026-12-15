package com.example.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.core.BrowserTab
import com.example.core.SafeUtils
import com.example.engine.EngineStatus
import com.example.engine.TabSessionManager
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
    onReloadTab: () -> Unit,
    onExitFullscreen: () -> Unit,
    modifier: Modifier = Modifier
) {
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
            kotlinx.coroutines.delay(140)
            transitionTrigger = false
        }
    }

    val scale by animateFloatAsState(
        targetValue = if (transitionTrigger) 0.96f else 1f,
        animationSpec = tween(180),
        label = "tabScale"
    )
    val alpha by animateFloatAsState(
        targetValue = if (transitionTrigger) 0.72f else 1f,
        animationSpec = tween(180),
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
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.ErrorOutline,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(48.dp)
                )
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = "Browser engine failed to start",
                    style = MaterialTheme.typography.headlineSmall
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = engineStatus.reason,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(16.dp))
                Button(onClick = onRetryEngine) {
                    Icon(Icons.Rounded.Refresh, contentDescription = null)
                    Spacer(modifier = Modifier.size(8.dp))
                    Text("Retry Engine")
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

            if (activeTab.hasCrashed) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 6.dp,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(24.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text("Tab stopped unexpectedly", style = MaterialTheme.typography.titleLarge)
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "Reload the page to restore your session.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        Button(onClick = onReloadTab) {
                            Icon(Icons.Rounded.Refresh, contentDescription = null)
                            Spacer(modifier = Modifier.size(8.dp))
                            Text("Reload Tab")
                        }
                    }
                }
            }

            if (isFullscreen && !isInPip) {
                Surface(
                    shape = CircleShape,
                    color = Color.Black.copy(alpha = 0.45f),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 16.dp, end = 16.dp)
                ) {
                    IconButton(
                        onClick = onExitFullscreen,
                        modifier = Modifier.testTag("exit_fullscreen_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.FullscreenExit,
                            contentDescription = "Exit fullscreen",
                            tint = Color.White
                        )
                    }
                }
            }
        }
    }
}
