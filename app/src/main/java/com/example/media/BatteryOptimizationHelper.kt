package com.example.media

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import com.example.core.BackgroundPlaybackPolicy
import com.example.core.ManufacturerFamily
import com.example.core.SafeUtils

/**
 * Checks Android battery optimization status and safely opens user-consented
 * exemption or manufacturer-specific background battery settings with clean fallbacks.
 */
object BatteryOptimizationHelper {

    fun isIgnoringBatteryOptimizations(context: Context): Boolean {
        return SafeUtils.safeCall("BatteryOpt", false) {
            val pm = context.getSystemService(PowerManager::class.java) ?: return@safeCall false
            pm.isIgnoringBatteryOptimizations(context.packageName)
        }
    }

    fun createBatteryOptimizationRequestIntent(context: Context): Intent {
        return Intent(
            Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
            Uri.parse("package:${context.packageName}")
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    fun createBatteryOptimizationListIntent(): Intent {
        return Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    fun createAppDetailsIntent(context: Context): Intent {
        return Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.parse("package:${context.packageName}")
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    /**
     * Call only after explicit user consent in the explanation dialog.
     * Falls back to the system battery optimization list or app details if blocked by OEM.
     */
    fun launchBatteryExemptionWithFallback(context: Context): Boolean {
        val candidates = listOf(
            createBatteryOptimizationRequestIntent(context),
            createBatteryOptimizationListIntent(),
            createAppDetailsIntent(context)
        )
        return launchFirstResolvable(context, candidates)
    }

    /**
     * Opens manufacturer-specific battery/autostart settings when available,
     * falling back safely to App info -> Battery / system battery optimization settings.
     */
    fun launchManufacturerBatterySettings(context: Context): Boolean {
        val family = BackgroundPlaybackPolicy.detectManufacturer(
            rawManufacturer = Build.MANUFACTURER.orEmpty(),
            rawBrand = Build.BRAND.orEmpty()
        )
        val oemIntents = when (family) {
            ManufacturerFamily.SAMSUNG -> listOf(
                componentIntent("com.samsung.android.lool", "com.samsung.android.sm.battery.ui.BatteryActivity"),
                componentIntent("com.samsung.android.sm", "com.samsung.android.sm.ui.battery.BatteryActivity")
            )
            ManufacturerFamily.XIAOMI -> listOf(
                componentIntent("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity"),
                componentIntent("com.miui.powerkeeper", "com.miui.powerkeeper.ui.HiddenAppsConfigActivity")
            )
            ManufacturerFamily.OPPO, ManufacturerFamily.REALME, ManufacturerFamily.ONEPLUS -> listOf(
                componentIntent("com.coloros.safecenter", "com.coloros.safecenter.permission.startup.StartupAppListActivity"),
                componentIntent("com.oplus.battery", "com.oplus.powermanager.fuelgaue.PowerUsageModelActivity")
            )
            ManufacturerFamily.VIVO -> listOf(
                componentIntent("com.iqoo.secure", "com.iqoo.secure.ui.phoneoptimize.BgStartUpManager"),
                componentIntent("com.vivo.permissionmanager", "com.vivo.permissionmanager.activity.BgStartUpManagerActivity")
            )
            ManufacturerFamily.HUAWEI -> listOf(
                componentIntent("com.huawei.systemmanager", "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity")
            )
            else -> emptyList()
        }
        val candidates = oemIntents + listOf(
            createAppDetailsIntent(context),
            createBatteryOptimizationListIntent()
        )
        return launchFirstResolvable(context, candidates)
    }

    private fun componentIntent(pkg: String, cls: String): Intent {
        return Intent().apply {
            component = ComponentName(pkg, cls)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    private fun launchFirstResolvable(context: Context, intents: List<Intent>): Boolean {
        val pm = context.packageManager
        for (intent in intents) {
            val launched = SafeUtils.safeCall("BatteryOpt", false) {
                if (intent.resolveActivity(pm) != null) {
                    context.startActivity(intent)
                    true
                } else {
                    false
                }
            }
            if (launched) return true
        }
        return false
    }
}
