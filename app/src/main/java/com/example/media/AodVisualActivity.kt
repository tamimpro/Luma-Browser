package com.example.media

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import com.example.core.AodVisualPolicy
import com.example.core.AodVisualStyle
import com.example.core.SafeUtils
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

/**
 * Battery-respectful, burn-in-safe, ultra-dim OLED black ambient visual shown at the
 * bottom of the lock screen while YouTube audio plays (when enabled and permitted by OS/OEM).
 * Degrades gracefully with zero crash and never interrupts background audio playback.
 */
class AodVisualActivity : ComponentActivity() {

    private var unlockReceiverRegistered = false

    private val unlockReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == Intent.ACTION_USER_PRESENT) {
                finish()
            }
        }
    }

    companion object {
        fun launchIfAllowed(context: Context) {
            SafeUtils.safeRun("AodVisual") {
                val pm = context.getSystemService(PowerManager::class.java)
                val powerSave = pm?.isPowerSaveMode == true
                val media = MediaPlaybackBridge.mediaInfo.value
                val shouldShow = AodVisualPolicy.shouldShowAodVisual(
                    settingEnabled = true,
                    isPlaying = media.isPlaying,
                    isYoutubeActive = media.isActive,
                    isScreenOffOrLocked = true,
                    isPowerSaveActive = powerSave
                )
                if (!shouldShow) return@safeRun
                val intent = Intent(context, AodVisualActivity::class.java).apply {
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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        SafeUtils.safeRun("AodVisual") {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                setShowWhenLocked(true)
            } else {
                @Suppress("DEPRECATION")
                window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED)
            }
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            val pm = getSystemService(PowerManager::class.java)
            val lp = window.attributes
            lp.screenBrightness = AodVisualPolicy.resolveSafeBrightness(
                isPowerSaveActive = pm?.isPowerSaveMode == true
            )
            window.attributes = lp
            val controller = WindowCompat.getInsetsController(window, window.decorView)
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())

            ContextCompat.registerReceiver(
                this,
                unlockReceiver,
                IntentFilter(Intent.ACTION_USER_PRESENT),
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
            unlockReceiverRegistered = true
        }

        val initialStyle = AodVisualPolicy.pickRandomStyle(System.currentTimeMillis())

        setContent {
            val media by MediaPlaybackBridge.mediaInfo.collectAsStateWithLifecycle()
            LaunchedEffect(media.isPlaying, media.isActive) {
                if (!media.isActive || !media.isPlaying) {
                    delay(1200L)
                    if (!MediaPlaybackBridge.mediaInfo.value.isPlaying) {
                        finish()
                    }
                }
            }
            AodAmbientScreen(
                style = initialStyle,
                title = media.title.ifBlank { "YouTube Audio" },
                artist = media.artist.ifBlank { "LumaBrowser" },
                onDismiss = { finish() }
            )
        }
    }

    override fun onDestroy() {
        if (unlockReceiverRegistered) {
            SafeUtils.safeRun("AodVisual") {
                unregisterReceiver(unlockReceiver)
            }
            unlockReceiverRegistered = false
        }
        super.onDestroy()
    }
}

@Composable
private fun AodAmbientScreen(
    style: AodVisualStyle,
    title: String,
    artist: String,
    onDismiss: () -> Unit
) {
    // Low-frequency tick (~12 fps) keeps battery draw very low on OLED displays.
    var tick by remember { mutableLongStateOf(0L) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(85L)
            tick += 1L
        }
    }
    val elapsedSeconds = (tick * 85L) / 1000L
    val phase = tick * 0.08f
    val (shiftX, shiftY) = AodVisualPolicy.computeBurnInShiftPx(elapsedSeconds)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .clickable(
                indication = null,
                interactionSource = remember { MutableInteractionSource() },
                onClick = onDismiss
            )
            .testTag("aod_visual_root")
    ) {
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 30.dp)
                .graphicsLayer {
                    translationX = shiftX
                    translationY = shiftY
                },
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(112.dp)
            ) {
                val w = size.width
                val h = size.height
                when (style) {
                    AodVisualStyle.STARS -> {
                        for (i in 0 until 28) {
                            val fx = ((i * 73 + 17) % 100) / 100f
                            val fy = ((i * 41 + 11) % 100) / 100f
                            val drift = (sin(phase * 0.35f + i) * 0.015f)
                            val twinkle = (0.20f + 0.28f * abs(sin(phase * 0.55f + i * 1.3f))).coerceIn(0.12f, 0.48f)
                            drawCircle(
                                color = if (i % 3 == 0) Color(0xFFB39DDB).copy(alpha = twinkle)
                                else Color(0xFFDCE6FF).copy(alpha = twinkle),
                                radius = if (i % 5 == 0) 2.6f else 1.5f,
                                center = Offset(((fx + drift + 1f) % 1f) * w, fy * h)
                            )
                        }
                    }
                    AodVisualStyle.NEBULA -> {
                        val c1x = w * (0.32f + 0.08f * sin(phase * 0.22f))
                        val c2x = w * (0.68f + 0.07f * sin(phase * 0.18f + 1.8f))
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(Color(0xFF7E57C2).copy(alpha = 0.24f), Color.Transparent),
                                center = Offset(c1x, h * 0.60f),
                                radius = w * 0.36f
                            ),
                            center = Offset(c1x, h * 0.60f),
                            radius = w * 0.36f
                        )
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(Color(0xFFEC407A).copy(alpha = 0.18f), Color.Transparent),
                                center = Offset(c2x, h * 0.52f),
                                radius = w * 0.30f
                            ),
                            center = Offset(c2x, h * 0.52f),
                            radius = w * 0.30f
                        )
                    }
                    AodVisualStyle.WAVES -> {
                        val colors = listOf(
                            Color(0xFF9575CD).copy(alpha = 0.30f),
                            Color(0xFF64B5F6).copy(alpha = 0.24f),
                            Color(0xFFF06292).copy(alpha = 0.18f)
                        )
                        colors.forEachIndexed { idx, color ->
                            val path = Path()
                            val amp = (12f + idx * 5f)
                            val freq = (1.6f + idx * 0.45f)
                            val baseY = h * (0.58f + idx * 0.10f)
                            path.moveTo(0f, baseY)
                            var x = 0f
                            while (x <= w) {
                                val angle = (x / w) * 2f * PI.toFloat() * freq + phase * (0.65f + idx * 0.18f)
                                path.lineTo(x, baseY + sin(angle) * amp)
                                x += 12f
                            }
                            drawPath(path = path, color = color, style = Stroke(width = 2.2f))
                        }
                    }
                    AodVisualStyle.EQUALIZER -> {
                        val bars = 18
                        val gap = w / (bars * 2f)
                        val barW = gap * 0.9f
                        for (i in 0 until bars) {
                            val amp = (0.20f + 0.65f * abs(sin(phase * 0.95f + i * 0.55f)))
                            val barH = (h * 0.62f * amp).coerceAtLeast(8f)
                            val x = gap * 0.5f + i * (gap * 2f)
                            val tint = if (i % 2 == 0) Color(0xFFB39DDB) else Color(0xFFF48FB1)
                            drawRoundRect(
                                color = tint.copy(alpha = 0.36f),
                                topLeft = Offset(x, h - barH - 8f),
                                size = Size(barW, barH),
                                cornerRadius = CornerRadius(barW / 2f, barW / 2f)
                            )
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = title,
                color = Color(0xFFE0D7F5).copy(alpha = 0.46f),
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "$artist · ${style.label} · tap to dismiss",
                color = Color(0xFFB8AED4).copy(alpha = 0.34f),
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
