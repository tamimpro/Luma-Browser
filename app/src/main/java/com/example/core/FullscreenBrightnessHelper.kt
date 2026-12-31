package com.example.core

import android.app.Activity
import android.view.Window
import android.view.WindowManager

/**
 * Pure state tracker for fullscreen window brightness override and restoration.
 * Captures the prior window brightness once per session so boosted values never leak
 * after exiting fullscreen, ending playback, entering PiP, or pausing/backgrounding.
 */
class BrightnessRestoreTracker {
    private var captured = false
    private var previousBrightness: Float = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
    private var modified = false

    val hasOverride: Boolean
        get() = modified

    fun captureIfNeeded(currentWindowBrightness: Float) {
        if (!captured) {
            previousBrightness = currentWindowBrightness
            captured = true
        }
    }

    fun recordOverrideApplied(targetBrightness: Float): Float {
        if (!captured) {
            previousBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
            captured = true
        }
        modified = true
        return targetBrightness.coerceIn(0.02f, 1.0f)
    }

    /**
     * Returns the exact brightness to write back to Window.attributes.screenBrightness,
     * or null if no override was applied and no restore write is needed.
     */
    fun consumeRestoreValue(): Float? {
        if (!modified && !captured) return null
        val restoreTo = previousBrightness
        modified = false
        captured = false
        return restoreTo
    }

    fun currentBaselineOrDefault(defaultValue: Float = 0.5f): Float =
        previousBrightness.takeIf { it in 0.05f..1.0f } ?: defaultValue

    fun reset() {
        captured = false
        previousBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
        modified = false
    }
}

object FullscreenBrightnessHelper {

    fun captureAndApply(
        window: Window?,
        tracker: BrightnessRestoreTracker,
        targetBrightness: Float
    ) {
        if (window == null) return
        SafeUtils.safeRun("Brightness") {
            val lp = window.attributes
            tracker.captureIfNeeded(lp.screenBrightness)
            val clamped = tracker.recordOverrideApplied(targetBrightness)
            if (lp.screenBrightness != clamped) {
                lp.screenBrightness = clamped
                window.attributes = lp
            }
        }
    }

    fun restoreImmediately(
        window: Window?,
        tracker: BrightnessRestoreTracker
    ) {
        val target = tracker.consumeRestoreValue() ?: return
        if (window == null) return
        SafeUtils.safeRun("Brightness") {
            val lp = window.attributes
            if (lp.screenBrightness != target) {
                lp.screenBrightness = target
                window.attributes = lp
            }
        }
    }

    fun forceResetToSystemDefault(activity: Activity?) {
        val window = activity?.window ?: return
        SafeUtils.safeRun("Brightness") {
            val lp = window.attributes
            if (lp.screenBrightness != WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE) {
                lp.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                window.attributes = lp
            }
        }
    }
}
