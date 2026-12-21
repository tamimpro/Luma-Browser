package com.example.core

import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import java.util.Locale

enum class DefaultBrowserStatus(
    val label: String,
    val isDefault: Boolean
) {
    DEFAULT("Default browser", true),
    NOT_DEFAULT("Not default", false)
}

sealed interface ExternalLinkPlan {
    data class ReuseExistingTab(val tabId: String) : ExternalLinkPlan
    data class ReuseBlankTab(val tabId: String) : ExternalLinkPlan
    data object OpenNewNormalTab : ExternalLinkPlan
}

/**
 * Pure policy deciding how incoming external ACTION_VIEW links open tabs.
 * Never overwrites active web tabs, never loses existing tabs, and never leaks
 * external app links into private browsing tabs.
 */
object ExternalLinkPolicy {

    fun isSupportedExternalScheme(rawUrl: String): Boolean {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) return false
        val schemeEnd = trimmed.indexOf("://")
        if (schemeEnd <= 0) return false
        val scheme = trimmed.substring(0, schemeEnd).lowercase(Locale.US)
        return scheme == "http" || scheme == "https" || scheme == "ftp" || scheme == "ftps"
    }

    fun decide(
        cluster: TabClusterState,
        normalizedUrl: String
    ): ExternalLinkPlan {
        val cleanUrl = normalizedUrl.trim()
        val existingMatch = cluster.tabs.firstOrNull { tab ->
            !tab.isPrivate && tab.url.isNotBlank() && tab.url == cleanUrl
        }
        if (existingMatch != null) {
            return ExternalLinkPlan.ReuseExistingTab(existingMatch.id)
        }

        val active = cluster.tabs.firstOrNull { it.id == cluster.activeTabId }
        if (active != null && !active.isPrivate && active.isHomepage) {
            return ExternalLinkPlan.ReuseBlankTab(active.id)
        }

        return ExternalLinkPlan.OpenNewNormalTab
    }
}

object DefaultBrowserHelper {

    fun isRoleManagerSupported(sdkInt: Int = Build.VERSION.SDK_INT): Boolean {
        return sdkInt >= Build.VERSION_CODES.Q
    }

    fun resolveStatus(isDefault: Boolean): DefaultBrowserStatus {
        return if (isDefault) DefaultBrowserStatus.DEFAULT else DefaultBrowserStatus.NOT_DEFAULT
    }

    fun isDefaultBrowser(context: Context): Boolean {
        return SafeUtils.safeCall("DefaultBrowser", false) {
            if (isRoleManagerSupported()) {
                val roleManager = context.getSystemService(RoleManager::class.java)
                if (roleManager != null && roleManager.isRoleAvailable(RoleManager.ROLE_BROWSER)) {
                    return@safeCall roleManager.isRoleHeld(RoleManager.ROLE_BROWSER)
                }
            }
            val probeIntent = Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com")).apply {
                addCategory(Intent.CATEGORY_BROWSABLE)
            }
            val pm = context.packageManager
            val resolved = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.resolveActivity(probeIntent, PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong()))
            } else {
                @Suppress("DEPRECATION")
                pm.resolveActivity(probeIntent, PackageManager.MATCH_DEFAULT_ONLY)
            }
            val pkg = resolved?.activityInfo?.packageName ?: return@safeCall false
            pkg == context.packageName
        }
    }

    fun getStatus(context: Context): DefaultBrowserStatus {
        return resolveStatus(isDefaultBrowser(context))
    }

    /**
     * Returns an Intent to request the Android browser role via RoleManager on Android 10+,
     * falling back to the system Default Apps settings screen (or app details) on older versions
     * or devices where RoleManager does not advertise ROLE_BROWSER.
     */
    fun createRequestDefaultBrowserIntent(context: Context): Intent? {
        return SafeUtils.safeCall("DefaultBrowser", null) {
            if (isRoleManagerSupported()) {
                val roleManager = context.getSystemService(RoleManager::class.java)
                if (roleManager != null && roleManager.isRoleAvailable(RoleManager.ROLE_BROWSER)) {
                    if (!roleManager.isRoleHeld(RoleManager.ROLE_BROWSER)) {
                        return@safeCall roleManager.createRequestRoleIntent(RoleManager.ROLE_BROWSER)
                    }
                }
            }
            createFallbackDefaultAppsIntent(context)
        }
    }

    fun createFallbackDefaultAppsIntent(context: Context): Intent? {
        return SafeUtils.safeCall("DefaultBrowser", null) {
            val pm = context.packageManager
            val defaultApps = Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS)
            if (defaultApps.resolveActivity(pm) != null) {
                return@safeCall defaultApps
            }
            val appDetails = Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.fromParts("package", context.packageName, null)
            )
            if (appDetails.resolveActivity(pm) != null) {
                appDetails
            } else {
                null
            }
        }
    }
}
