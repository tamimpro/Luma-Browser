package com.example.media

import android.app.ActivityManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.AmbientVfxMode
import com.example.core.AodVisualPolicy
import com.example.core.AodVisualStyle
import com.example.core.SafeUtils
import com.example.core.VfxRenderMode
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

/**
 * Battery-respectful, burn-in-safe, ultra-dim OLED black ambient visual shown at the
 * bottom of the display during YouTube background playback.
 * Supports two honest modes:
 * - AOD: dim ambient visual triggered on screen lock (when enabled).
 * - LOCK_SCREEN: show-when-locked ambient VFX when the user wakes the screen to the lock screen.
 *   Automatically degrades to a static low-power glow with readable media controls on Power Save,
 *   low-RAM, reduced-motion, or rendering-error devices. Never bypasses device security, never
 *   turns the screen on by itself, and never keeps the screen forced on indefinitely.
 */
class AodVisualActivity : ComponentActivity() {

    private var lifecycleReceiverRegistered = false
    private var currentMode: AmbientVfxMode = AmbientVfxMode.AOD

    private val lifecycleReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_USER_PRESENT -> finish()
                Intent.ACTION_SCREEN_OFF -> {
                    if (currentMode == AmbientVfxMode.LOCK_SCREEN) {
                        finish()
                    }
                }
            }
        }
    }

    companion object {
        const val EXTRA_MODE = "com.example.media.EXTRA_AMBIENT_VFX_MODE"

        private fun isReducedMotionEnabled(context: Context): Boolean {
            return SafeUtils.safeCall("AodVisual", false) {
                Settings.Global.getFloat(
                    context.contentResolver,
                    Settings.Global.ANIMATOR_DURATION_SCALE,
                    1f
                ) == 0f
            }
        }

        private fun isLowRam(context: Context): Boolean {
            return SafeUtils.safeCall("AodVisual", false) {
                context.getSystemService(ActivityManager::class.java)?.isLowRamDevice == true
            }
        }

        fun launchIfAllowed(
            context: Context,
            mode: AmbientVfxMode = AmbientVfxMode.AOD,
            settingEnabled: Boolean = MediaPlaybackBridge.aodVfxEnabled
        ) {
            SafeUtils.safeRun("AodVisual") {
                if (!settingEnabled) return@safeRun
                val pm = context.getSystemService(PowerManager::class.java)
                val powerSave = pm?.isPowerSaveMode == true
                val media = MediaPlaybackBridge.mediaInfo.value
                val shouldShow = when (mode) {
                    AmbientVfxMode.AOD -> AodVisualPolicy.shouldShowAodVisual(
                        settingEnabled = settingEnabled,
                        isPlaying = media.isPlaying,
                        isYoutubeActive = media.isActive,
                        isScreenOffOrLocked = true,
                        isPowerSaveActive = powerSave
                    )
                    // LOCK_SCREEN supports static low-power glow even when Battery Saver is active.
                    AmbientVfxMode.LOCK_SCREEN -> settingEnabled &&
                        MediaPlaybackBridge.backgroundPlayEnabled &&
                        media.isPlaying &&
                        media.isActive
                }
                if (!shouldShow) return@safeRun
                val intent = Intent(context, AodVisualActivity::class.java).apply {
                    putExtra(EXTRA_MODE, mode.id)
                    addFlags(
                        Intent.FLAG_ACTIVITY_NEW_TASK or
                            Intent.FLAG_ACTIVITY_SINGLE_TOP or
                            Intent.FLAG_ACTIVITY_NO_ANIMATION
                    )
                }
                context.startActivity(intent)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        currentMode = AmbientVfxMode.fromId(intent.getStringExtra(EXTRA_MODE))
        applyModeWindowFlags(currentMode)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        currentMode = AmbientVfxMode.fromId(intent?.getStringExtra(EXTRA_MODE))
        SafeUtils.safeRun("AodVisual") {
            applyModeWindowFlags(currentMode)
            val filter = IntentFilter().apply {
                addAction(Intent.ACTION_USER_PRESENT)
                addAction(Intent.ACTION_SCREEN_OFF)
            }
            ContextCompat.registerReceiver(
                this,
                lifecycleReceiver,
                filter,
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
            lifecycleReceiverRegistered = true
        }

        val initialStyle = AodVisualPolicy.pickRandomStyle(System.currentTimeMillis())
        val pm = getSystemService(PowerManager::class.java)
        val initialRenderMode = AodVisualPolicy.resolveVfxRenderMode(
            isPowerSaveActive = pm?.isPowerSaveMode == true,
            isLowRamDevice = isLowRam(this),
            reduceMotionEnabled = isReducedMotionEnabled(this),
            renderErrorOccurred = false
        )

        setContent {
            val media by MediaPlaybackBridge.mediaInfo.collectAsStateWithLifecycle()
            LaunchedEffect(media.isPlaying, media.isActive) {
                if (!media.isActive || !media.isPlaying) {
                    delay(1500L)
                    if (!MediaPlaybackBridge.mediaInfo.value.isPlaying) {
                        finish()
                    }
                }
            }
            AodAmbientScreen(
                style = initialStyle,
                mode = currentMode,
                initialRenderMode = initialRenderMode,
                title = com.example.core.LumaBrandPolicy.resolveMediaNotificationTitle(media.title),
                artist = com.example.core.LumaBrandPolicy.resolveMediaNotificationSubtitle(media.artist, "LumaBrowser"),
                isPlaying = media.isPlaying,
                onTogglePlayPause = {
                    if (media.isPlaying) {
                        MediaPlaybackBridge.onPauseCommand?.invoke()
                    } else {
                        MediaPlaybackBridge.onPlayCommand?.invoke()
                    }
                },
                onNext = {
                    MediaPlaybackBridge.onNextCommand?.invoke()
                },
                onDismiss = { finish() }
            )
        }
    }

    private fun applyModeWindowFlags(mode: AmbientVfxMode) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED)
        }
        // Only AOD-style presentation softly keeps the screen active; LOCK_SCREEN never wakes or holds screen awake.
        if (mode == AmbientVfxMode.AOD) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        val pm = getSystemService(PowerManager::class.java)
        val lp = window.attributes
        lp.screenBrightness = AodVisualPolicy.resolveSafeBrightness(
            baseDim = if (mode == AmbientVfxMode.LOCK_SCREEN) 0.08f else AodVisualPolicy.BASE_DIM_BRIGHTNESS,
            isPowerSaveActive = pm?.isPowerSaveMode == true
        )
        window.attributes = lp
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
    }

    override fun onDestroy() {
        if (lifecycleReceiverRegistered) {
            SafeUtils.safeRun("AodVisual") {
                unregisterReceiver(lifecycleReceiver)
            }
            lifecycleReceiverRegistered = false
        }
        super.onDestroy()
    }
}

@Composable
private fun AodAmbientScreen(
    style: AodVisualStyle,
    mode: AmbientVfxMode,
    initialRenderMode: VfxRenderMode,
    title: String,
    artist: String,
    isPlaying: Boolean,
    onTogglePlayPause: () -> Unit,
    onNext: () -> Unit,
    onDismiss: () -> Unit
) {
    var renderErrorOccurred by remember { mutableStateOf(false) }
    val renderMode = remember(initialRenderMode, renderErrorOccurred) {
        if (renderErrorOccurred) VfxRenderMode.STATIC_LOW_POWER_GLOW else initialRenderMode
    }
    val isStaticFallback = renderMode == VfxRenderMode.STATIC_LOW_POWER_GLOW
    // Battery-sensible 20 fps pacing with crisp medium and fast animation tiers only (no slow modes).
    val frameIntervalMs = remember(isStaticFallback) {
        AodVisualPolicy.resolveFrameIntervalMs(isPowerSaveActive = isStaticFallback)
    }
    val speed = remember(style) { AodVisualPolicy.speedForStyle(style) }
    var tick by remember { mutableLongStateOf(0L) }
    LaunchedEffect(style, frameIntervalMs, isStaticFallback) {
        if (isStaticFallback) return@LaunchedEffect
        while (true) {
            delay(frameIntervalMs)
            tick += 1L
        }
    }
    val elapsedSeconds = (tick * frameIntervalMs) / 1000L
    val phase = tick * AodVisualPolicy.BASE_PHASE_STEP * speed.phaseStepMultiplier
    val (shiftX, shiftY) = if (isStaticFallback) {
        0f to 0f
    } else {
        AodVisualPolicy.computeBurnInShiftPx(elapsedSeconds)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .clickable(
                indication = null,
                interactionSource = remember { MutableInteractionSource() },
                onClick = onDismiss
            )
            .testTag(if (mode == AmbientVfxMode.LOCK_SCREEN) "lock_screen_vfx_root" else "aod_visual_root")
    ) {
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp, vertical = 26.dp)
                .graphicsLayer {
                    translationX = shiftX
                    translationY = shiftY
                },
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (isStaticFallback) {
                StaticLowPowerGlow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(if (mode == AmbientVfxMode.LOCK_SCREEN) 108.dp else 96.dp)
                        .testTag("vfx_static_low_power_glow")
                )
            } else {
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(if (mode == AmbientVfxMode.LOCK_SCREEN) 128.dp else 112.dp)
                ) {
                    val drawSucceeded = runCatching {
                        val w = size.width
                        val h = size.height
                        when (style) {
                            AodVisualStyle.STARS -> {
                                for (i in 0 until 32) {
                                    val fx = ((i * 73 + 17) % 100) / 100f
                                    val fy = ((i * 41 + 11) % 100) / 100f
                                    val drift = (sin(phase * 1.15f + i) * 0.032f)
                                    val twinkle = (0.24f + 0.44f * abs(sin(phase * 1.55f + i * 1.3f))).coerceIn(0.16f, 0.68f)
                                    drawCircle(
                                        color = if (i % 3 == 0) Color(0xFFB39DDB).copy(alpha = twinkle)
                                        else Color(0xFFDCE6FF).copy(alpha = twinkle),
                                        radius = if (i % 5 == 0) 3.2f else 1.9f,
                                        center = Offset(((fx + drift + 1f) % 1f) * w, fy * h)
                                    )
                                }
                            }
                            AodVisualStyle.NEBULA -> {
                                val pulse = 0.90f + 0.14f * sin(phase * 1.35f)
                                val c1x = w * (0.34f + 0.14f * sin(phase * 1.10f))
                                val c2x = w * (0.66f + 0.13f * sin(phase * 1.25f + 1.8f))
                                drawCircle(
                                    brush = Brush.radialGradient(
                                        colors = listOf(Color(0xFF7E57C2).copy(alpha = 0.36f), Color.Transparent),
                                        center = Offset(c1x, h * 0.58f),
                                        radius = w * 0.36f * pulse
                                    ),
                                    center = Offset(c1x, h * 0.58f),
                                    radius = w * 0.36f * pulse
                                )
                                drawCircle(
                                    brush = Brush.radialGradient(
                                        colors = listOf(Color(0xFFEC407A).copy(alpha = 0.28f), Color.Transparent),
                                        center = Offset(c2x, h * 0.50f),
                                        radius = w * 0.30f * pulse
                                    ),
                                    center = Offset(c2x, h * 0.50f),
                                    radius = w * 0.30f * pulse
                                )
                            }
                            AodVisualStyle.WAVES -> {
                                val colors = listOf(
                                    Color(0xFF9575CD).copy(alpha = 0.44f),
                                    Color(0xFF64B5F6).copy(alpha = 0.34f),
                                    Color(0xFFF06292).copy(alpha = 0.28f)
                                )
                                colors.forEachIndexed { idx, color ->
                                    val path = Path()
                                    val amp = (14f + idx * 6f)
                                    val freq = (1.8f + idx * 0.45f)
                                    val baseY = h * (0.56f + idx * 0.10f)
                                    path.moveTo(0f, baseY)
                                    var x = 0f
                                    while (x <= w) {
                                        val angle = (x / w) * 2f * PI.toFloat() * freq + phase * (1.85f + idx * 0.45f)
                                        path.lineTo(x, baseY + sin(angle) * amp)
                                        x += 12f
                                    }
                                    drawPath(path = path, color = color, style = Stroke(width = 2.8f))
                                }
                            }
                            AodVisualStyle.EQUALIZER -> {
                                val bars = 18
                                val gap = w / (bars * 2f)
                                val barW = gap * 0.9f
                                for (i in 0 until bars) {
                                    val amp = (0.18f + 0.74f * abs(sin(phase * (2.15f + (i % 4) * 0.22f) + i * 0.52f)))
                                    val barH = (h * 0.68f * amp).coerceAtLeast(10f)
                                    val x = gap * 0.5f + i * (gap * 2f)
                                    val tint = if (i % 2 == 0) Color(0xFFB39DDB) else Color(0xFFF48FB1)
                                    drawRoundRect(
                                        color = tint.copy(alpha = 0.48f),
                                        topLeft = Offset(x, h - barH - 8f),
                                        size = Size(barW, barH),
                                        cornerRadius = CornerRadius(barW / 2f, barW / 2f)
                                    )
                                }
                            }
                        }
                    }.isSuccess
                    if (!drawSucceeded && !renderErrorOccurred) {
                        renderErrorOccurred = true
                    }
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = title,
                color = Color(0xFFF0EAFE).copy(alpha = 0.90f),
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (mode == AmbientVfxMode.LOCK_SCREEN || isStaticFallback) {
                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(20.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = onTogglePlayPause,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(Color(0xFF1B1726).copy(alpha = 0.84f))
                            .border(1.dp, Color(0xFFB39DDB).copy(alpha = 0.66f), CircleShape)
                            .testTag("lock_screen_vfx_play_pause")
                    ) {
                        Icon(
                            imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = if (isPlaying) "Pause playback" else "Resume playback",
                            tint = Color(0xFFF4F0FF).copy(alpha = 0.94f),
                            modifier = Modifier.size(24.dp)
                        )
                    }
                    IconButton(
                        onClick = onNext,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(Color(0xFF1B1726).copy(alpha = 0.84f))
                            .border(1.dp, Color(0xFFB39DDB).copy(alpha = 0.66f), CircleShape)
                            .testTag("lock_screen_vfx_next")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.SkipNext,
                            contentDescription = "Next track",
                            tint = Color(0xFFF4F0FF).copy(alpha = 0.94f),
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
            }
            Text(
                text = if (isStaticFallback) {
                    "$artist · Static glow · ${if (mode == AmbientVfxMode.LOCK_SCREEN) "unlock or tap to hide" else "tap to dismiss"}"
                } else if (mode == AmbientVfxMode.LOCK_SCREEN) {
                    "$artist · ${style.label} · ${speed.label} · unlock or tap to hide"
                } else {
                    "$artist · ${style.label} · ${speed.label} · tap to dismiss"
                },
                color = Color(0xFFD5CBEF).copy(alpha = 0.68f),
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun StaticLowPowerGlow(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .background(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color(0xFF7E57C2).copy(alpha = 0.30f),
                        Color(0xFF4527A0).copy(alpha = 0.14f),
                        Color.Transparent
                    )
                ),
                shape = CircleShape
            )
    )
}
