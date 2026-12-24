package com.example.core

import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

enum class AodAnimationSpeed(
    val id: String,
    val label: String,
    val phaseStepMultiplier: Float
) {
    MEDIUM("medium", "Medium", 1.45f),
    FAST("fast", "Fast", 2.35f)
}

enum class AodVisualStyle(val id: String, val label: String) {
    STARS("stars", "Starfield"),
    NEBULA("nebula", "Nebula Drift"),
    WAVES("waves", "Ambient Waves"),
    EQUALIZER("equalizer", "Soft Equalizer")
}

enum class AmbientVfxMode(val id: String) {
    AOD("aod"),
    LOCK_SCREEN("lock_screen");

    companion object {
        fun fromId(id: String?): AmbientVfxMode =
            entries.firstOrNull { it.id == id } ?: AOD
    }
}

enum class VfxRenderMode(val id: String, val label: String) {
    ANIMATED_MEDIUM_FAST("animated", "Animated"),
    STATIC_LOW_POWER_GLOW("static_low_power_glow", "Static Low-Power Glow")
}

/**
 * Pure policy for YouTube and YouTube Music screen-off AOD-style and lock-screen ambient visuals:
 * - Very low OLED brightness, battery-sensible frame pacing (20 fps), burn-in-safe pixel shift.
 * - Fast and medium animation speeds only (no slow ambient drift styles).
 * - Never bypasses Android keyguard security, never turns the screen on by itself, and
 *   degrades gracefully to the standard media notification when OS/OEM limits apply.
 */
object AodVisualPolicy {
    const val BASE_DIM_BRIGHTNESS = 0.06f
    const val MIN_DIM_BRIGHTNESS = 0.03f
    const val MAX_DIM_BRIGHTNESS = 0.10f
    const val MAX_BURN_IN_SHIFT_PX = 14f
    const val FRAME_INTERVAL_MS = 50L
    const val BASE_PHASE_STEP = 0.085f

    fun speedForStyle(style: AodVisualStyle): AodAnimationSpeed = when (style) {
        AodVisualStyle.STARS -> AodAnimationSpeed.MEDIUM
        AodVisualStyle.NEBULA -> AodAnimationSpeed.MEDIUM
        AodVisualStyle.WAVES -> AodAnimationSpeed.FAST
        AodVisualStyle.EQUALIZER -> AodAnimationSpeed.FAST
    }

    fun resolveFrameIntervalMs(isPowerSaveActive: Boolean = false): Long {
        return if (isPowerSaveActive) 66L else FRAME_INTERVAL_MS
    }

    /**
     * Selects the battery-safe static low-power glow fallback whenever the device is in Power Save,
     * has low RAM, disables animations (reduced motion), or encountered a rendering error.
     */
    fun resolveVfxRenderMode(
        isPowerSaveActive: Boolean = false,
        isLowRamDevice: Boolean = false,
        reduceMotionEnabled: Boolean = false,
        renderErrorOccurred: Boolean = false
    ): VfxRenderMode {
        return if (isPowerSaveActive || isLowRamDevice || reduceMotionEnabled || renderErrorOccurred) {
            VfxRenderMode.STATIC_LOW_POWER_GLOW
        } else {
            VfxRenderMode.ANIMATED_MEDIUM_FAST
        }
    }

    fun shouldShowAodVisual(
        settingEnabled: Boolean,
        isPlaying: Boolean,
        isYoutubeActive: Boolean,
        isScreenOffOrLocked: Boolean,
        isPowerSaveActive: Boolean
    ): Boolean {
        return settingEnabled &&
            isPlaying &&
            isYoutubeActive &&
            isScreenOffOrLocked &&
            !isPowerSaveActive
    }

    /**
     * Determines whether the show-when-locked ambient VFX presentation should appear when
     * the user wakes the device to the lock screen during background YouTube playback.
     */
    fun shouldShowLockScreenVfx(
        settingEnabled: Boolean,
        backgroundPlayEnabled: Boolean,
        isPlaying: Boolean,
        isMediaActive: Boolean,
        isDeviceLocked: Boolean,
        isPowerSaveActive: Boolean
    ): Boolean {
        return settingEnabled &&
            backgroundPlayEnabled &&
            isPlaying &&
            isMediaActive &&
            isDeviceLocked &&
            !isPowerSaveActive
    }

    fun pickRandomStyle(seed: Long, exclude: AodVisualStyle? = null): AodVisualStyle {
        val candidates = AodVisualStyle.entries.let { all ->
            if (exclude != null && all.size > 1) all.filterNot { it == exclude } else all
        }
        return candidates[Random(seed).nextInt(candidates.size)]
    }

    /**
     * Smooth Lissajous burn-in-protection offset so ambient elements gently shift over time
     * and never sit on identical OLED pixels.
     */
    fun computeBurnInShiftPx(
        elapsedSeconds: Long,
        maxShiftPx: Float = MAX_BURN_IN_SHIFT_PX
    ): Pair<Float, Float> {
        val safeMax = maxShiftPx.coerceIn(0f, 32f)
        val t = elapsedSeconds.toDouble()
        val dx = (sin(t * 0.047) * safeMax).toFloat()
        val dy = (cos(t * 0.031) * (safeMax * 0.6f)).toFloat()
        return dx to dy
    }

    /** Keeps brightness very low and battery-safe across states. */
    fun resolveSafeBrightness(
        baseDim: Float = BASE_DIM_BRIGHTNESS,
        isPowerSaveActive: Boolean = false
    ): Float {
        if (isPowerSaveActive) return MIN_DIM_BRIGHTNESS
        return baseDim.coerceIn(MIN_DIM_BRIGHTNESS, MAX_DIM_BRIGHTNESS)
    }

    /** Honest status string explaining AOD visual availability/limits on Android devices. */
    fun platformSupportSummary(aodAvailable: Boolean, powerSaveActive: Boolean): String = when {
        powerSaveActive ->
            "Paused while Battery Saver is active to protect battery. Audio keeps playing."
        !aodAvailable ->
            "Android apps cannot draw inside the system Always-On Display. Uses a dimmed fallback visual when permitted; audio continues normally."
        else ->
            "Android does not allow apps inside the system Always-On Display. Uses a dimmed, burn-in-safe ambient visual during YouTube playback (subject to OEM rules)."
    }

    /** Honest status string explaining lock-screen VFX limits and full-screen intent permission. */
    fun lockScreenSupportSummary(
        fullScreenIntentAllowed: Boolean,
        powerSaveActive: Boolean
    ): String = when {
        powerSaveActive ->
            "Paused during Battery Saver. Media notification controls stay available on the lock screen."
        !fullScreenIntentAllowed ->
            "Full-screen notification access is off. Tap below to allow it, or LumaBrowser falls back safely to the media notification."
        else ->
            "Shows a dim ambient visual over the lock screen when you wake the device during YouTube playback. Does not bypass PIN, pattern, or biometric security."
    }
}
