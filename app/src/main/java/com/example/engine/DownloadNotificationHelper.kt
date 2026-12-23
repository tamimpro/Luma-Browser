package com.example.engine

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.core.SafeUtils
import java.util.Locale

/**
 * Manages system notifications for active, paused, completed, and failed downloads
 * with Pause, Resume, Cancel, Retry, and Open actions.
 */
object DownloadNotificationHelper {

    const val EXTRA_OPEN_DOWNLOADS = "com.example.extra.OPEN_DOWNLOADS"
    const val EXTRA_DOWNLOAD_ID = "com.example.extra.DOWNLOAD_ID"

    private const val CHANNEL_PROGRESS = "luma_downloads_progress"
    private const val CHANNEL_COMPLETE = "luma_downloads_complete"
    private const val NOTIF_ID_BASE = 41000

    fun notificationId(downloadId: Long): Int = NOTIF_ID_BASE + (downloadId % 10000L).toInt()

    private fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        if (nm.getNotificationChannel(CHANNEL_PROGRESS) == null) {
            val progressChannel = NotificationChannel(
                CHANNEL_PROGRESS,
                "Active Downloads",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Live download progress, speed, and pause/cancel controls"
                setShowBadge(false)
            }
            nm.createNotificationChannel(progressChannel)
        }
        if (nm.getNotificationChannel(CHANNEL_COMPLETE) == null) {
            val completeChannel = NotificationChannel(
                CHANNEL_COMPLETE,
                "Completed Downloads",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Download completion and error alerts"
            }
            nm.createNotificationChannel(completeChannel)
        }
    }

    private fun canPostNotifications(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return false
        }
        return true
    }

    fun showProgress(
        context: Context,
        downloadId: Long,
        fileName: String,
        downloadedBytes: Long,
        totalBytes: Long,
        speedBytesPerSec: Long,
        etaSeconds: Long,
        activeThreads: Int
    ) {
        if (!canPostNotifications(context)) return
        SafeUtils.safeRun("DownloadNotif") {
            ensureChannels(context)
            val pct = if (totalBytes > 0L) {
                ((downloadedBytes * 100L) / totalBytes).toInt().coerceIn(0, 100)
            } else {
                0
            }
            val subParts = mutableListOf<String>()
            if (totalBytes > 0L) {
                subParts.add("${formatBytesShort(downloadedBytes)} / ${formatBytesShort(totalBytes)}")
            } else {
                subParts.add(formatBytesShort(downloadedBytes))
            }
            if (speedBytesPerSec > 0L) {
                subParts.add(DownloadManagerEngine.formatSpeed(speedBytesPerSec))
            }
            if (etaSeconds > 0L) {
                subParts.add(DownloadManagerEngine.formatEta(etaSeconds))
            }
            if (activeThreads > 1) {
                subParts.add("${activeThreads}x")
            }

            val builder = NotificationCompat.Builder(context, CHANNEL_PROGRESS)
                .setSmallIcon(R.drawable.ic_stat_luma)
                .setContentTitle(fileName)
                .setContentText(subParts.joinToString(" | "))
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setSilent(true)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setContentIntent(openAppPendingIntent(context, downloadId))
                .setProgress(100, pct, totalBytes <= 0L)
                .addAction(
                    0,
                    "Pause",
                    actionPendingIntent(context, downloadId, DownloadActionReceiver.ACTION_PAUSE, 1)
                )
                .addAction(
                    0,
                    "Cancel",
                    actionPendingIntent(context, downloadId, DownloadActionReceiver.ACTION_CANCEL, 2)
                )

            NotificationManagerCompat.from(context).notify(notificationId(downloadId), builder.build())
        }
    }

    fun showPaused(
        context: Context,
        downloadId: Long,
        fileName: String,
        downloadedBytes: Long,
        totalBytes: Long
    ) {
        if (!canPostNotifications(context)) return
        SafeUtils.safeRun("DownloadNotif") {
            ensureChannels(context)
            val detail = if (totalBytes > 0L) {
                "Paused at ${formatBytesShort(downloadedBytes)} / ${formatBytesShort(totalBytes)}"
            } else {
                "Paused at ${formatBytesShort(downloadedBytes)}"
            }
            val pct = if (totalBytes > 0L) ((downloadedBytes * 100L) / totalBytes).toInt().coerceIn(0, 100) else 0
            val builder = NotificationCompat.Builder(context, CHANNEL_PROGRESS)
                .setSmallIcon(R.drawable.ic_stat_luma)
                .setContentTitle(fileName)
                .setContentText(detail)
                .setOngoing(false)
                .setOnlyAlertOnce(true)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setContentIntent(openAppPendingIntent(context, downloadId))
                .setProgress(100, pct, false)
                .addAction(
                    0,
                    "Resume",
                    actionPendingIntent(context, downloadId, DownloadActionReceiver.ACTION_RESUME, 3)
                )
                .addAction(
                    0,
                    "Cancel",
                    actionPendingIntent(context, downloadId, DownloadActionReceiver.ACTION_CANCEL, 4)
                )

            NotificationManagerCompat.from(context).notify(notificationId(downloadId), builder.build())
        }
    }

    fun showCompleted(
        context: Context,
        downloadId: Long,
        fileName: String,
        localUri: String,
        mimeType: String,
        finalSize: Long
    ) {
        if (!canPostNotifications(context)) return
        SafeUtils.safeRun("DownloadNotif") {
            ensureChannels(context)
            val openDownloadsIntent = openAppPendingIntent(context, downloadId)
            val openFileIntent = buildOpenFilePendingIntent(context, downloadId, localUri, mimeType)
                ?: openDownloadsIntent
            val builder = NotificationCompat.Builder(context, CHANNEL_COMPLETE)
                .setSmallIcon(R.drawable.ic_stat_luma)
                .setContentTitle("Download complete")
                .setContentText("$fileName (${formatBytesShort(finalSize)})")
                .setAutoCancel(true)
                .setOngoing(false)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .setContentIntent(openDownloadsIntent)
                .addAction(0, "Open", openFileIntent)

            NotificationManagerCompat.from(context).notify(notificationId(downloadId), builder.build())
        }
    }

    fun showFailed(
        context: Context,
        downloadId: Long,
        fileName: String,
        reason: String
    ) {
        if (!canPostNotifications(context)) return
        SafeUtils.safeRun("DownloadNotif") {
            ensureChannels(context)
            val builder = NotificationCompat.Builder(context, CHANNEL_COMPLETE)
                .setSmallIcon(R.drawable.ic_stat_luma)
                .setContentTitle("Download failed: $fileName")
                .setContentText(reason.ifBlank { "Tap Retry to download again." })
                .setAutoCancel(true)
                .setOngoing(false)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .setContentIntent(openAppPendingIntent(context, downloadId))
                .addAction(
                    0,
                    "Retry",
                    actionPendingIntent(context, downloadId, DownloadActionReceiver.ACTION_RETRY, 5)
                )

            NotificationManagerCompat.from(context).notify(notificationId(downloadId), builder.build())
        }
    }

    fun cancel(context: Context, downloadId: Long) {
        SafeUtils.safeRun("DownloadNotif") {
            NotificationManagerCompat.from(context).cancel(notificationId(downloadId))
        }
    }

    private fun actionPendingIntent(
        context: Context,
        downloadId: Long,
        action: String,
        slot: Int
    ): PendingIntent {
        val intent = Intent(context, DownloadActionReceiver::class.java).apply {
            this.action = action
            putExtra(DownloadActionReceiver.EXTRA_DOWNLOAD_ID, downloadId)
        }
        val reqCode = (downloadId.toInt() * 10) + slot
        return PendingIntent.getBroadcast(
            context,
            reqCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    fun buildOpenDownloadsIntent(context: Context, downloadId: Long): Intent {
        return Intent(context, MainActivity::class.java).apply {
            action = "com.example.action.OPEN_DOWNLOAD_$downloadId"
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_OPEN_DOWNLOADS, true)
            putExtra(EXTRA_DOWNLOAD_ID, downloadId)
        }
    }

    private fun openAppPendingIntent(context: Context, downloadId: Long): PendingIntent {
        val intent = buildOpenDownloadsIntent(context, downloadId)
        return PendingIntent.getActivity(
            context,
            NOTIF_ID_BASE + (downloadId % 10000L).toInt(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun buildOpenFilePendingIntent(
        context: Context,
        downloadId: Long,
        localUri: String,
        mimeType: String
    ): PendingIntent? {
        if (localUri.isBlank()) return null
        return SafeUtils.safeCall("DownloadNotif", null) {
            val viewIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(Uri.parse(localUri), mimeType.ifBlank { "*/*" })
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            PendingIntent.getActivity(
                context,
                NOTIF_ID_BASE + (downloadId % 10000L).toInt() + 50000,
                viewIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }
    }

    private fun formatBytesShort(bytes: Long): String {
        if (bytes <= 0L) return "0 B"
        val kb = bytes / 1024.0
        if (kb < 1024.0) return String.format(Locale.US, "%.1f KB", kb)
        val mb = kb / 1024.0
        if (mb < 1024.0) return String.format(Locale.US, "%.1f MB", mb)
        val gb = mb / 1024.0
        return String.format(Locale.US, "%.2f GB", gb)
    }
}
