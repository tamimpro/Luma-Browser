package com.example.media

import android.content.Context
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.Spatializer
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import android.os.Build
import com.example.core.AudioCapabilities
import com.example.core.AudioOutputHealth
import com.example.core.AudioOutputRoute
import com.example.core.AudioQualityPolicy
import com.example.core.AudioQualitySelector
import com.example.core.AudioRecoveryPolicy
import com.example.core.BrowserSettings
import com.example.core.SafeUtils
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Manages real Android audio output effects (EQ, LoudnessEnhancer), live route detection
 * (speaker, wired/USB headphones, Bluetooth), and platform Spatializer availability checks.
 *
 * All effect attachments are safely guarded because some Android OEMs restrict global mix
 * audio session 0 or do not expose Spatializer hardware. Degrades gracefully with honest
 * capability reporting and zero audio dropouts.
 */
object AudioOutputController {

    private val _capabilities = MutableStateFlow(AudioCapabilities())
    val capabilities: StateFlow<AudioCapabilities> = _capabilities.asStateFlow()

    private val recoveryPolicy = AudioRecoveryPolicy()
    private val _outputHealth = MutableStateFlow(AudioOutputHealth())
    val outputHealth: StateFlow<AudioOutputHealth> = _outputHealth.asStateFlow()

    private var initialized = false
    private var appContext: Context? = null
    private var audioManager: AudioManager? = null
    private var equalizer: Equalizer? = null
    private var loudnessEnhancer: LoudnessEnhancer? = null
    private var deviceCallback: AudioDeviceCallback? = null
    private var eqProbeDone = false
    private var eqProbeAvailable = false
    private var loudProbeDone = false
    private var loudProbeAvailable = false
    private var lastRoute: AudioOutputRoute? = null

    fun ensureInitialized(context: Context) {
        if (initialized) return
        initialized = true
        appContext = context.applicationContext
        audioManager = context.applicationContext.getSystemService(AudioManager::class.java)
        registerDeviceCallback()
        refreshCapabilities()
    }

    private fun registerDeviceCallback() {
        val am = audioManager ?: return
        if (deviceCallback != null) return
        val cb = object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
                refreshCapabilities()
            }

            override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
                refreshCapabilities()
            }
        }
        SafeUtils.safeRun("AudioOutput") {
            am.registerAudioDeviceCallback(cb, null)
            deviceCallback = cb
        }
    }

    private fun detectActiveRoute(): Pair<AudioOutputRoute, String> {
        val am = audioManager ?: return AudioOutputRoute.SPEAKER to "Device speaker"
        val outputs = SafeUtils.safeCall("AudioOutput", emptyArray()) {
            am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        }
        val bluetooth = outputs.firstOrNull { dev ->
            dev.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                    (dev.type == AudioDeviceInfo.TYPE_BLE_HEADSET ||
                        dev.type == AudioDeviceInfo.TYPE_BLE_SPEAKER ||
                        dev.type == AudioDeviceInfo.TYPE_BLE_BROADCAST))
        }
        if (bluetooth != null) {
            return AudioOutputRoute.BLUETOOTH to (bluetooth.productName?.toString().orEmpty().ifBlank { "Bluetooth audio" })
        }
        val wired = outputs.firstOrNull { dev ->
            dev.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                dev.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                dev.type == AudioDeviceInfo.TYPE_USB_HEADSET ||
                dev.type == AudioDeviceInfo.TYPE_USB_DEVICE
        }
        if (wired != null) {
            return AudioOutputRoute.WIRED_HEADPHONES to (wired.productName?.toString().orEmpty().ifBlank { "Wired / USB audio" })
        }
        val speaker = outputs.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
        return if (speaker != null) {
            AudioOutputRoute.SPEAKER to "Device speaker"
        } else {
            AudioOutputRoute.OTHER to "External output"
        }
    }

    private fun checkSpatializerSupport(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S_V2) return false
        val am = audioManager ?: return false
        return SafeUtils.safeCall("AudioOutput", false) {
            val spatializer = am.spatializer
            spatializer.isAvailable &&
                spatializer.immersiveAudioLevel != Spatializer.SPATIALIZER_IMMERSIVE_LEVEL_NONE
        }
    }

    fun refreshCapabilities(): AudioCapabilities {
        val (route, name) = detectActiveRoute()
        val routeChanged = lastRoute != null && lastRoute != route
        lastRoute = route
        val spatialSupported = checkSpatializerSupport()
        // Never allocate/release session-0 effects repeatedly on every route change callback;
        // probe once at startup to prevent AudioFlinger dropouts on OEM firmware.
        if (!eqProbeDone) {
            eqProbeAvailable = equalizer != null || probeEqualizerAvailable()
            eqProbeDone = true
        }
        if (!loudProbeDone) {
            loudProbeAvailable = loudnessEnhancer != null || probeLoudnessAvailable()
            loudProbeDone = true
        }
        val eqReady = equalizer != null || eqProbeAvailable
        val loudReady = loudnessEnhancer != null || loudProbeAvailable
        val note = buildString {
            if (!eqReady && !loudReady) {
                append("System audio effects (session 0) are restricted by this device firmware.")
            } else if (!eqReady) {
                append("Equalizer effect is unavailable on this device firmware.")
            } else if (!loudReady) {
                append("Loudness enhancer is unavailable on this device firmware.")
            } else if (routeChanged) {
                append("Audio route updated to $name. Effects remain bypassed when OFF.")
            } else {
                append("Effects attach to Android's output mix when enabled; left bypassed when OFF.")
            }
        }
        val next = AudioCapabilities(
            eqAvailable = eqReady,
            loudnessAvailable = loudReady,
            spatialSupported = spatialSupported,
            activeRoute = route,
            activeRouteName = name,
            statusNote = note
        )
        _capabilities.value = next
        return next
    }

    fun resetRecoveryForPlayback() {
        recoveryPolicy.resetForNewPlayback()
        _outputHealth.value = recoveryPolicy.state
    }

    /**
     * Attempts at most one bounded recovery when audio output fails, preserving playback
     * position. Returns true if caller should execute recovery, false if unrecoverable.
     */
    fun recordFailureAndShouldRecover(reason: String, positionMs: Long): Boolean {
        val shouldRecover = recoveryPolicy.onOutputFailure(reason, positionMs)
        _outputHealth.value = recoveryPolicy.state
        return shouldRecover
    }

    fun markOutputRecovered() {
        recoveryPolicy.onRecovered()
        _outputHealth.value = recoveryPolicy.state
    }

    private fun probeEqualizerAvailable(): Boolean {
        return SafeUtils.safeCall("AudioOutput", false) {
            val eq = Equalizer(0, 0)
            eq.release()
            true
        }
    }

    private fun probeLoudnessAvailable(): Boolean {
        return SafeUtils.safeCall("AudioOutput", false) {
            val le = LoudnessEnhancer(0)
            le.release()
            true
        }
    }

    /**
     * Applies user EQ and loudness preferences. When OFF, releases effects so audio flows
     * straight through with zero extra processing or resampling.
     */
    fun applySettings(context: Context, settings: BrowserSettings) {
        ensureInitialized(context)
        if (!AudioQualitySelector.shouldAttachEffects(settings.audioEqEnabled, settings.audioLoudnessEnabled)) {
            // Complete bypass when both effects are OFF (zero resampling or DSP overhead).
            releaseEqualizer()
            releaseLoudness()
            refreshCapabilities()
            return
        }
        // EQ
        if (settings.audioEqEnabled) {
            SafeUtils.safeRun("AudioOutput") {
                val eq = equalizer ?: Equalizer(0, 0).also { equalizer = it }
                val bandRange = eq.bandLevelRange
                val minMb = bandRange.getOrNull(0) ?: (-1200).toShort()
                val maxMb = bandRange.getOrNull(1) ?: 1200.toShort()
                val count = eq.numberOfBands.toInt().coerceAtLeast(0)
                val targetBands = AudioQualityPolicy.normalizeBands(settings.audioEqBandLevelsDb)
                for (i in 0 until count) {
                    val mappedIdx = if (count <= 1) 0 else ((i.toFloat() / (count - 1)) * (targetBands.size - 1)).toInt()
                        .coerceIn(0, targetBands.size - 1)
                    val gainMb = AudioQualityPolicy.dbToMilliBels(targetBands[mappedIdx], minMb, maxMb)
                    eq.setBandLevel(i.toShort(), gainMb)
                }
                eq.enabled = true
            }
        } else {
            releaseEqualizer()
        }

        // Loudness enhancer
        if (settings.audioLoudnessEnabled) {
            SafeUtils.safeRun("AudioOutput") {
                val le = loudnessEnhancer ?: LoudnessEnhancer(0).also { loudnessEnhancer = it }
                le.setTargetGain(AudioQualityPolicy.clampLoudnessMb(settings.audioLoudnessGainMb))
                le.enabled = true
            }
        } else {
            releaseLoudness()
        }

        refreshCapabilities()
    }

    private fun releaseEqualizer() {
        SafeUtils.safeRun("AudioOutput") {
            equalizer?.enabled = false
            equalizer?.release()
        }
        equalizer = null
    }

    private fun releaseLoudness() {
        SafeUtils.safeRun("AudioOutput") {
            loudnessEnhancer?.enabled = false
            loudnessEnhancer?.release()
        }
        loudnessEnhancer = null
    }

    fun releaseAll() {
        releaseEqualizer()
        releaseLoudness()
        val am = audioManager
        val cb = deviceCallback
        if (am != null && cb != null) {
            SafeUtils.safeRun("AudioOutput") {
                am.unregisterAudioDeviceCallback(cb)
            }
        }
        deviceCallback = null
        initialized = false
    }
}
