package com.example.core

import android.app.Activity
import android.content.Context
import android.os.Build
import android.os.PowerManager
import android.view.Display

data class DisplayModeCandidate(
    val modeId: Int,
    val physicalWidth: Int,
    val physicalHeight: Int,
    val refreshRateHz: Float
)

/**
 * Selects the highest stable display refresh mode (90/120/144 Hz where offered) matching
 * the active display resolution while respecting battery saver and thermal throttling.
 * Never switches refresh modes mid-gesture or mid-scroll.
 */
object DisplayRefreshRateController {

    private const val MIN_HIGH_REFRESH_HZ = 60.5f

    /**
     * Pure mode-selection policy:
     * - Returns null during battery saver or thermal throttling so Android manages power safely.
     * - Otherwise selects the highest refresh rate mode matching the active physical resolution.
     */
    fun selectPreferredDisplayMode(
        modes: List<DisplayModeCandidate>,
        currentWidth: Int,
        currentHeight: Int,
        isPowerSaveMode: Boolean,
        isThermallyThrottled: Boolean
    ): DisplayModeCandidate? {
        if (isPowerSaveMode || isThermallyThrottled) return null
        if (modes.isEmpty() || currentWidth <= 0 || currentHeight <= 0) return null

        val matchingResolution = modes.filter {
            it.physicalWidth == currentWidth && it.physicalHeight == currentHeight
        }
        val pool = if (matchingResolution.isNotEmpty()) matchingResolution else modes
        val best = pool.maxByOrNull { it.refreshRateHz } ?: return null
        return if (best.refreshRateHz >= MIN_HIGH_REFRESH_HZ) best else null
    }

    fun isSystemThrottlingRefreshRate(context: Context): Boolean {
        return SafeUtils.safeCall("DisplayRefreshRate", false) {
            val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return@safeCall false
            if (pm.isPowerSaveMode) return@safeCall true
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                if (pm.currentThermalStatus >= PowerManager.THERMAL_STATUS_MODERATE) {
                    return@safeCall true
                }
            }
            false
        }
    }

    /**
     * Applies the optimal display mode to [activity]'s window once at lifecycle/config boundaries.
     * Returns the selected refresh rate in Hz, or 0f if left to system default.
     */
    @Suppress("DEPRECATION")
    fun applyOptimalRefreshRate(activity: Activity): Float {
        return SafeUtils.safeCall("DisplayRefreshRate", 0f) {
            val pm = activity.getSystemService(Context.POWER_SERVICE) as? PowerManager
            val powerSave = pm?.isPowerSaveMode == true
            val thermalThrottled = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
                (pm?.currentThermalStatus ?: PowerManager.THERMAL_STATUS_NONE) >= PowerManager.THERMAL_STATUS_MODERATE

            val display: Display = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                activity.display
            } else {
                activity.windowManager.defaultDisplay
            } ?: return@safeCall 0f

            val currentMode = display.mode ?: return@safeCall 0f
            val candidates = display.supportedModes.map { mode ->
                DisplayModeCandidate(
                    modeId = mode.modeId,
                    physicalWidth = mode.physicalWidth,
                    physicalHeight = mode.physicalHeight,
                    refreshRateHz = mode.refreshRate
                )
            }
            val chosen = selectPreferredDisplayMode(
                modes = candidates,
                currentWidth = currentMode.physicalWidth,
                currentHeight = currentMode.physicalHeight,
                isPowerSaveMode = powerSave,
                isThermallyThrottled = thermalThrottled
            )

            val attrs = activity.window.attributes
            val targetModeId = chosen?.modeId ?: 0
            if (attrs.preferredDisplayModeId != targetModeId) {
                attrs.preferredDisplayModeId = targetModeId
                attrs.preferredRefreshRate = 0f
                activity.window.attributes = attrs
            }
            chosen?.refreshRateHz ?: currentMode.refreshRate
        }
    }
}
