package com.example.watchmovie.data

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.core.SafeUtils
import com.example.engine.DownloadManagerEngine
import kotlin.math.abs

/**
 * Manages system notifications for Watch Movie offline downloads (progress, paused, completed, failed).
 * All calls respect Android 13+ POST_NOTIFICATIONS permission and fail safely without throwing.
 */
object WatchOfflineNotificationHelper {

    const val EXTRA_OPEN_WATCH_OFFLINE = "com.example.extra.OPEN_WATCH_OFFLINE"
    const val SERVICE_NOTIFICATION_ID = 51999

    const val CHANNEL_PROGRESS = "luma_watch_offline_progress"
    private const val CHANNEL_COMPLETE = "luma_watch_offline_complete"
    private const val NOTIF_ID_BASE = 52000

    fun notificationId(offlineKey: String): Int {
        val bucket = abs(offlineKey.hashCode()) % 9000
        return NOTIF_ID_BASE + bucket
    }

    private fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        if (nm.getNotificationChannel(CHANNEL_PROGRESS) == null) {
            val progressChannel = NotificationChannel(
                CHANNEL_PROGRESS,
                "Offline Video Downloads",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Live progress for movies and episodes saved offline"
                setShowBadge(false)
            }
            nm.createNotificationChannel(progressChannel)
        }
        if (nm.getNotificationChannel(CHANNEL_COMPLETE) == null) {
            val completeChannel = NotificationChannel(
                CHANNEL_COMPLETE,
                "Completed Offline Videos",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Completion and error alerts for offline movies and episodes"
            }
            nm.createNotificationChannel(completeChannel)
        }
    }

    fun canPostNotifications(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = SafeUtils.safeCall("WatchOfflineNotif", false) {
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS
                ) == PackageManager.PERMISSION_GRANTED
            }
            if (!granted) return false
        }
        return SafeUtils.safeCall("WatchOfflineNotif", true) {
            NotificationManagerCompat.from(context).areNotificationsEnabled()
        }
    }

    private fun openOfflineTabIntent(context: Context, offlineKey: String): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_NEW_TASK
            putExtra(EXTRA_OPEN_WATCH_OFFLINE, true)
        }
        val reqCode = notificationId(offlineKey)
        return PendingIntent.getActivity(
            context,
            reqCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    fun showProgress(
        context: Context,
        offlineKey: String,
        title: String,
        percent: Int,
        downloadedBytes: Long,
        totalBytes: Long,
        speedBytesPerSec: Long,
        etaSeconds: Long
    ) {
        if (!canPostNotifications(context)) return
        SafeUtils.safeRun("WatchOfflineNotif") {
            ensureChannels(context)
            val clampedPct = percent.coerceIn(0, 100)
            val parts = mutableListOf<String>()
            if (totalBytes > 0L) {
                parts.add("${clampedPct}% (${formatBytesShort(downloadedBytes)} / ${formatBytesShort(totalBytes)})")
            } else if (downloadedBytes > 0L) {
                parts.add(formatBytesShort(downloadedBytes))
            } else {
                parts.add("Starting offline save...")
            }
            if (speedBytesPerSec > 0L) {
                parts.add(DownloadManagerEngine.formatSpeed(speedBytesPerSec))
            }
            if (etaSeconds > 0L) {
                parts.add(DownloadManagerEngine.formatEta(etaSeconds))
            }

            val builder = NotificationCompat.Builder(context, CHANNEL_PROGRESS)
                .setSmallIcon(R.drawable.ic_stat_luma)
                .setContentTitle(title.ifBlank { "Offline video" })
                .setContentText(parts.joinToString(" | "))
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setSilent(true)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setContentIntent(openOfflineTabIntent(context, offlineKey))
                .setProgress(100, clampedPct, totalBytes <= 0L && clampedPct == 0)

            NotificationManagerCompat.from(context).notify(notificationId(offlineKey), builder.build())
        }
    }

    fun showPaused(
        context: Context,
        offlineKey: String,
        title: String,
        downloadedBytes: Long,
        totalBytes: Long
    ) {
        if (!canPostNotifications(context)) return
        SafeUtils.safeRun("WatchOfflineNotif") {
            ensureChannels(context)
            val pct = if (totalBytes > 0L) ((downloadedBytes * 100L) / totalBytes).toInt().coerceIn(0, 100) else 0
            val text = if (totalBytes > 0L) {
                "Paused at ${formatBytesShort(downloadedBytes)} / ${formatBytesShort(totalBytes)}"
            } else {
                "Paused at ${formatBytesShort(downloadedBytes)}"
            }
            val builder = NotificationCompat.Builder(context, CHANNEL_PROGRESS)
                .setSmallIcon(R.drawable.ic_stat_luma)
                .setContentTitle(title.ifBlank { "Offline video" })
                .setContentText(text)
                .setOngoing(false)
                .setOnlyAlertOnce(true)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setContentIntent(openOfflineTabIntent(context, offlineKey))
                .setProgress(100, pct, false)

            NotificationManagerCompat.from(context).notify(notificationId(offlineKey), builder.build())
        }
    }

    fun showWaitingForNetwork(
        context: Context,
        offlineKey: String,
        title: String,
        downloadedBytes: Long,
        totalBytes: Long
    ) {
        if (!canPostNotifications(context)) return
        SafeUtils.safeRun("WatchOfflineNotif") {
            ensureChannels(context)
            val pct = if (totalBytes > 0L) ((downloadedBytes * 100L) / totalBytes).toInt().coerceIn(0, 100) else 0
            val text = if (totalBytes > 0L) {
                "Waiting for network (${formatBytesShort(downloadedBytes)} / ${formatBytesShort(totalBytes)})"
            } else {
                "Waiting for network, will auto-resume"
            }
            val builder = NotificationCompat.Builder(context, CHANNEL_PROGRESS)
                .setSmallIcon(R.drawable.ic_stat_luma)
                .setContentTitle(title.ifBlank { "Offline video" })
                .setContentText(text)
                .setOngoing(false)
                .setOnlyAlertOnce(true)
                .setSilent(true)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setContentIntent(openOfflineTabIntent(context, offlineKey))
                .setProgress(100, pct, totalBytes <= 0L)

            NotificationManagerCompat.from(context).notify(notificationId(offlineKey), builder.build())
        }
    }

    fun buildServiceNotification(
        context: Context,
        title: String = "Offline Downloads",
        text: String = "Preparing background download...",
        percent: Int = 0,
        indeterminate: Boolean = true,
        pauseAllPendingIntent: PendingIntent? = null,
        resumeAllPendingIntent: PendingIntent? = null,
        isWaitingForNetwork: Boolean = false
    ): android.app.Notification {
        ensureChannels(context)
        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_NEW_TASK
            putExtra(EXTRA_OPEN_WATCH_OFFLINE, true)
        }
        val contentPi = PendingIntent.getActivity(
            context,
            SERVICE_NOTIFICATION_ID,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val builder = NotificationCompat.Builder(context, CHANNEL_PROGRESS)
            .setSmallIcon(R.drawable.ic_stat_luma)
            .setContentTitle(title.ifBlank { "Offline Downloads" })
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setContentIntent(contentPi)
            .setProgress(100, percent.coerceIn(0, 100), indeterminate && !isWaitingForNetwork)
        if (pauseAllPendingIntent != null) {
            builder.addAction(0, "Pause All", pauseAllPendingIntent)
        } else if (resumeAllPendingIntent != null) {
            builder.addAction(0, "Resume All", resumeAllPendingIntent)
        }
        return builder.build()
    }

    fun showCompleted(
        context: Context,
        offlineKey: String,
        title: String,
        fileSizeBytes: Long
    ) {
        if (!canPostNotifications(context)) return
        SafeUtils.safeRun("WatchOfflineNotif") {
            ensureChannels(context)
            val detail = if (fileSizeBytes > 0L) {
                "Saved for offline (${formatBytesShort(fileSizeBytes)})"
            } else {
                "Ready to watch offline in Luma"
            }
            val builder = NotificationCompat.Builder(context, CHANNEL_COMPLETE)
                .setSmallIcon(R.drawable.ic_stat_luma)
                .setContentTitle(title.ifBlank { "Offline video ready" })
                .setContentText(detail)
                .setOngoing(false)
                .setAutoCancel(true)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .setContentIntent(openOfflineTabIntent(context, offlineKey))

            NotificationManagerCompat.from(context).notify(notificationId(offlineKey), builder.build())
        }
    }

    fun showFailed(
        context: Context,
        offlineKey: String,
        title: String,
        errorMessage: String
    ) {
        if (!canPostNotifications(context)) return
        SafeUtils.safeRun("WatchOfflineNotif") {
            ensureChannels(context)
            val builder = NotificationCompat.Builder(context, CHANNEL_COMPLETE)
                .setSmallIcon(R.drawable.ic_stat_luma)
                .setContentTitle("Offline save failed")
                .setContentText("${title.ifBlank { "Video" }}: ${errorMessage.ifBlank { "Tap to retry." }}")
                .setOngoing(false)
                .setAutoCancel(true)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .setContentIntent(openOfflineTabIntent(context, offlineKey))

            NotificationManagerCompat.from(context).notify(notificationId(offlineKey), builder.build())
        }
    }

    fun cancel(context: Context, offlineKey: String) {
        SafeUtils.safeRun("WatchOfflineNotif") {
            NotificationManagerCompat.from(context).cancel(notificationId(offlineKey))
        }
    }

    private fun formatBytesShort(bytes: Long): String {
        if (bytes <= 0L) return "0 MB"
        val mb = bytes / (1024.0 * 1024.0)
        return if (mb >= 1024.0) {
            String.format(java.util.Locale.US, "%.2f GB", mb / 1024.0)
        } else {
            String.format(java.util.Locale.US, "%.1f MB", mb)
        }
    }
}
