package com.example.core

import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

enum class AodVisualStyle(val id: String, val label: String) {
    STARS("stars", "Starfield"),
    NEBULA("nebula", "Nebula Drift"),
    WAVES("waves", "Ambient Waves"),
    EQUALIZER("equalizer", "Soft Equalizer")
}

/**
 * Pure policy for YouTube screen-off / lock-screen AOD ambient visuals:
 * - Very low brightness, battery-respectful, burn-in-safe slow pixel drift.
 * - Degrades gracefully when device/OEM does not permit lock-screen display or power save is ON.
 */
object AodVisualPolicy {
    const val BASE_DIM_BRIGHTNESS = 0.06f
    const val MIN_DIM_BRIGHTNESS = 0.03f
    const val MAX_DIM_BRIGHTNESS = 0.10f
    const val MAX_BURN_IN_SHIFT_PX = 14f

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
            "System Always-On Display support could not be confirmed on this device; audio continues normally when locked."
        else ->
            "Uses a dimmed, burn-in-safe ambient visual at the bottom of the screen during YouTube lock-screen playback (subject to OEM lock-screen rules)."
    }
}
