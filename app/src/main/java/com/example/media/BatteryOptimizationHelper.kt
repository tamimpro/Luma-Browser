package com.example.media

import android.Manifest
import android.app.Notification
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.core.content.ContextCompat
import com.example.core.BackgroundPermissionSnapshot
import com.example.core.BackgroundPlaybackPolicy
import com.example.core.ManufacturerFamily
import com.example.core.SafeUtils

/**
 * Checks Android battery optimization, notification, and lockscreen channel status,
 * and safely opens user-consented exemption or OEM battery settings with clean fallbacks.
 */
object BatteryOptimizationHelper {

    fun isIgnoringBatteryOptimizations(context: Context): Boolean {
        return SafeUtils.safeCall("BatteryOpt", false) {
            val pm = context.getSystemService(PowerManager::class.java) ?: return@safeCall false
            pm.isIgnoringBatteryOptimizations(context.packageName)
        }
    }

    fun hasNotificationPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            SafeUtils.safeCall("BatteryOpt", false) {
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                    PackageManager.PERMISSION_GRANTED
            }
        } else {
            true
        }
    }

    fun readBackgroundPermissionSnapshot(
        context: Context,
        channelId: String = MediaPlaybackService.CHANNEL_ID
    ): BackgroundPermissionSnapshot {
        val runtimeGranted = hasNotificationPermission(context)
        val nm = SafeUtils.safeCall("BatteryOpt", null) {
            context.getSystemService(NotificationManager::class.java)
        }
        val appEnabled = SafeUtils.safeCall("BatteryOpt", true) {
            nm?.areNotificationsEnabled() ?: true
        }
        val channel = SafeUtils.safeCall("BatteryOpt", null) {
            nm?.getNotificationChannel(channelId)
        }
        val channelEnabled = channel == null || channel.importance != NotificationManager.IMPORTANCE_NONE
        val lockscreenVisible = channel == null || channel.lockscreenVisibility != Notification.VISIBILITY_SECRET
        return BackgroundPermissionSnapshot(
            runtimeNotificationGranted = runtimeGranted,
            appNotificationsEnabled = appEnabled,
            channelEnabled = channelEnabled,
            channelLockscreenVisible = lockscreenVisible,
            batteryUnrestricted = isIgnoringBatteryOptimizations(context)
        )
    }

    fun createNotificationSettingsIntent(context: Context, channelId: String? = null): Intent {
        return if (!channelId.isNullOrBlank()) {
            Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS).apply {
                putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                putExtra(Settings.EXTRA_CHANNEL_ID, channelId)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        } else {
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
    }

    fun launchNotificationSettingsWithFallback(
        context: Context,
        channelId: String? = MediaPlaybackService.CHANNEL_ID
    ): Boolean {
        val candidates = listOf(
            createNotificationSettingsIntent(context, channelId),
            createNotificationSettingsIntent(context, null),
            createAppDetailsIntent(context)
        )
        return launchFirstResolvable(context, candidates)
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
