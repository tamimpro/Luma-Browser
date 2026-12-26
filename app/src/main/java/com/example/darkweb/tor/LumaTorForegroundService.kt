package com.example.darkweb.tor

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.example.R
import com.example.core.SafeUtils
import com.example.darkweb.DarkWebActivity
import com.example.darkweb.DarkWebStore
import com.example.darkweb.TorPhase

/**
 * Foreground notification service shown strictly while embedded Tor is active inside :darkweb.
 * Stops cleanly on Disconnect or when the last DarkWeb tab closes.
 */
class LumaTorForegroundService : Service() {

    override fun onCreate() {
        super.onCreate()
        ensureChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_DISCONNECT -> {
                LumaTorController.disconnect(this)
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_STOP -> {
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
            else -> {
                val phaseName = intent?.getStringExtra(EXTRA_PHASE)
                val phase = TorPhase.entries.firstOrNull { it.name == phaseName } ?: TorPhase.STARTING
                val percent = intent?.getIntExtra(EXTRA_PERCENT, 0)?.coerceIn(0, 100) ?: 0
                val summary = intent?.getStringExtra(EXTRA_SUMMARY).orEmpty().ifBlank { phase.label }
                val notification = buildNotification(phase, percent, summary)
                SafeUtils.safeRun("LumaTorFgs") {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                        startForeground(
                            NOTIFICATION_ID,
                            notification,
                            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
                        )
                    } else {
                        startForeground(NOTIFICATION_ID, notification)
                    }
                }
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        SafeUtils.safeRun("LumaTorFgs") {
            stopForeground(STOP_FOREGROUND_REMOVE)
        }
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val mgr = getSystemService(NotificationManager::class.java) ?: return
        val existing = mgr.getNotificationChannel(CHANNEL_ID)
        if (existing != null) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Luma DarkWeb Tor",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Shows embedded Tor connection status while DarkWeb Mode is active."
            setShowBadge(false)
        }
        mgr.createNotificationChannel(channel)
    }

    private fun buildNotification(phase: TorPhase, percent: Int, summary: String): Notification {
        val openIntent = Intent(this, DarkWebActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPending = PendingIntent.getActivity(
            this,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val disconnectIntent = Intent(this, LumaTorForegroundService::class.java).apply {
            action = ACTION_DISCONNECT
        }
        val disconnectPending = PendingIntent.getService(
            this,
            1,
            disconnectIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val title = when (phase) {
            TorPhase.CONNECTED -> "Luma DarkWeb · Connected"
            TorPhase.ERROR -> "Luma DarkWeb · Tor Error"
            TorPhase.RECONNECTING -> "Luma DarkWeb · Reconnecting"
            TorPhase.DISCONNECTED -> "Luma DarkWeb · Stopped"
            else -> "Luma DarkWeb · Connecting ($percent%)"
        }

        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_luma_logo)
            .setContentTitle(title)
            .setContentText(summary)
            .setOngoing(phase != TorPhase.ERROR && phase != TorPhase.DISCONNECTED)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setContentIntent(openPending)
            .addAction(0, "Disconnect", disconnectPending)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)

        if (phase == TorPhase.BOOTSTRAPPING || phase == TorPhase.STARTING || phase == TorPhase.VERIFYING_CIRCUIT) {
            builder.setProgress(100, percent, percent <= 0)
        }
        return builder.build()
    }

    companion object {
        const val CHANNEL_ID = "luma_darkweb_tor"
        const val NOTIFICATION_ID = 4301
        const val ACTION_UPDATE = "com.aistudio.lumabrowser.tor.UPDATE"
        const val ACTION_STOP = "com.aistudio.lumabrowser.tor.STOP"
        const val ACTION_DISCONNECT = DarkWebStore.ACTION_DISCONNECT_TOR
        const val EXTRA_PHASE = "phase"
        const val EXTRA_PERCENT = "percent"
        const val EXTRA_SUMMARY = "summary"
    }
}
