package com.example.watchmovie.data

import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.content.ContextCompat
import com.example.LumaApplication
import com.example.core.SafeUtils
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Foreground service that keeps Watch Movie offline downloads alive when the app
 * is minimized, backgrounded, or the screen locks.
 * Calls startForeground() immediately in onCreate/onStartCommand before any work.
 */
class WatchOfflineDownloadService : Service() {

    private var wakeLock: PowerManager.WakeLock? = null
    private var isForegroundPromoted = false
    @Volatile private var isStopping = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        isStopping = false
        promoteToForegroundImmediate("Offline Downloads", "Preparing background download...", 0, true)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Always satisfy startForegroundService() contract first before any branching or work.
        promoteToForegroundImmediate("Offline Downloads", "Checking download queue...", 0, true)

        val action = intent?.action.orEmpty()
        val offlineKey = intent?.getStringExtra(EXTRA_OFFLINE_KEY).orEmpty()
        val manager = (application as? LumaApplication)?.let { app ->
            runCatching { app.watchMovieRepository.offlineManager }.getOrNull()
        }

        when (action) {
            ACTION_STOP -> {
                stopSelfCleanly()
                return START_NOT_STICKY
            }
            ACTION_PAUSE -> {
                if (offlineKey.isNotBlank()) manager?.pause(offlineKey)
                return START_STICKY
            }
            ACTION_RESUME -> {
                if (offlineKey.isNotBlank()) manager?.resume(offlineKey)
                acquireWakeLock()
                return START_STICKY
            }
            ACTION_CANCEL -> {
                if (offlineKey.isNotBlank()) manager?.cancelAndDelete(offlineKey)
                return START_STICKY
            }
            ACTION_PAUSE_ALL -> {
                manager?.pauseAll()
                stopSelfCleanly()
                return START_NOT_STICKY
            }
            ACTION_RESUME_ALL -> {
                acquireWakeLock()
                manager?.resumeAll()
                return START_STICKY
            }
            else -> {
                val activeCount = intent?.getIntExtra(EXTRA_ACTIVE_COUNT, 0) ?: 0
                val summaryTitle = intent?.getStringExtra(EXTRA_TITLE).orEmpty().ifBlank { "Offline Downloads" }
                val summaryText = intent?.getStringExtra(EXTRA_TEXT).orEmpty().ifBlank {
                    if (activeCount > 1) "Downloading $activeCount videos..." else "Downloading video in background..."
                }
                val percent = (intent?.getIntExtra(EXTRA_PERCENT, 0) ?: 0).coerceIn(0, 100)
                val indeterminate = intent?.getBooleanExtra(EXTRA_INDETERMINATE, percent <= 0) ?: (percent <= 0)
                val waiting = intent?.getBooleanExtra(EXTRA_WAITING, false) ?: false

                if (!waiting) {
                    acquireWakeLock()
                } else {
                    releaseWakeLock()
                }
                promoteToForegroundImmediate(summaryTitle, summaryText, percent, indeterminate, waiting)
                manager?.onServiceHeartbeat()
                return START_STICKY
            }
        }
    }

    override fun onDestroy() {
        releaseWakeLock()
        isForegroundPromoted = false
        isRunning.set(false)
        pendingForegroundStart.set(false)
        super.onDestroy()
    }

    private fun promoteToForegroundImmediate(
        title: String,
        text: String,
        percent: Int,
        indeterminate: Boolean,
        isWaitingForNetwork: Boolean = false
    ) {
        SafeUtils.safeRun("WatchOfflineSvc") {
            val pausePi = if (!isWaitingForNetwork) {
                PendingIntent.getService(
                    this,
                    52001,
                    Intent(this, WatchOfflineDownloadService::class.java).apply { action = ACTION_PAUSE_ALL },
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            } else {
                null
            }
            val resumePi = if (isWaitingForNetwork) {
                PendingIntent.getService(
                    this,
                    52002,
                    Intent(this, WatchOfflineDownloadService::class.java).apply { action = ACTION_RESUME_ALL },
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            } else {
                null
            }
            val notif = WatchOfflineNotificationHelper.buildServiceNotification(
                context = this,
                title = title,
                text = text,
                percent = percent,
                indeterminate = indeterminate,
                pauseAllPendingIntent = pausePi,
                resumeAllPendingIntent = resumePi,
                isWaitingForNetwork = isWaitingForNetwork
            )
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    WatchOfflineNotificationHelper.SERVICE_NOTIFICATION_ID,
                    notif,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
                )
            } else {
                startForeground(WatchOfflineNotificationHelper.SERVICE_NOTIFICATION_ID, notif)
            }
            isForegroundPromoted = true
            isRunning.set(true)
            pendingForegroundStart.set(false)
        }
    }

    private fun stopSelfCleanly() {
        if (isStopping) return
        isStopping = true
        releaseWakeLock()
        SafeUtils.safeRun("WatchOfflineSvc") {
            stopForeground(STOP_FOREGROUND_REMOVE)
        }
        isForegroundPromoted = false
        isRunning.set(false)
        pendingForegroundStart.set(false)
        stopSelf()
    }

    private fun acquireWakeLock() {
        SafeUtils.safeRun("WatchOfflineSvc") {
            val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return@safeRun
            if (wakeLock == null) {
                wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "LumaBrowser:WatchOfflineDownload").apply {
                    setReferenceCounted(false)
                }
            }
            val lock = wakeLock ?: return@safeRun
            if (!lock.isHeld) {
                lock.acquire(30L * 60L * 1000L)
            }
        }
    }

    private fun releaseWakeLock() {
        SafeUtils.safeRun("WatchOfflineSvc") {
            wakeLock?.let { lock ->
                if (lock.isHeld) lock.release()
            }
        }
    }

    companion object {
        const val ACTION_ENSURE_RUNNING = "com.example.watchmovie.action.OFFLINE_ENSURE"
        const val ACTION_PAUSE = "com.example.watchmovie.action.OFFLINE_PAUSE"
        const val ACTION_RESUME = "com.example.watchmovie.action.OFFLINE_RESUME"
        const val ACTION_CANCEL = "com.example.watchmovie.action.OFFLINE_CANCEL"
        const val ACTION_PAUSE_ALL = "com.example.watchmovie.action.OFFLINE_PAUSE_ALL"
        const val ACTION_RESUME_ALL = "com.example.watchmovie.action.OFFLINE_RESUME_ALL"
        const val ACTION_STOP = "com.example.watchmovie.action.OFFLINE_STOP"

        const val EXTRA_OFFLINE_KEY = "extra_offline_key"
        const val EXTRA_TITLE = "extra_title"
        const val EXTRA_TEXT = "extra_text"
        const val EXTRA_PERCENT = "extra_percent"
        const val EXTRA_INDETERMINATE = "extra_indeterminate"
        const val EXTRA_ACTIVE_COUNT = "extra_active_count"
        const val EXTRA_WAITING = "extra_waiting"

        private val isRunning = AtomicBoolean(false)
        private val pendingForegroundStart = AtomicBoolean(false)

        fun ensureStarted(
            context: Context,
            title: String = "Offline Downloads",
            text: String = "Downloading in background...",
            percent: Int = 0,
            indeterminate: Boolean = true,
            activeCount: Int = 1,
            waitingForNetwork: Boolean = false
        ) {
            SafeUtils.safeRun("WatchOfflineSvc") {
                val intent = Intent(context, WatchOfflineDownloadService::class.java).apply {
                    action = ACTION_ENSURE_RUNNING
                    putExtra(EXTRA_TITLE, title)
                    putExtra(EXTRA_TEXT, text)
                    putExtra(EXTRA_PERCENT, percent.coerceIn(0, 100))
                    putExtra(EXTRA_INDETERMINATE, indeterminate)
                    putExtra(EXTRA_ACTIVE_COUNT, activeCount)
                    putExtra(EXTRA_WAITING, waitingForNetwork)
                }
                if (isRunning.get() || pendingForegroundStart.get()) {
                    runCatching { context.startService(intent) }.onFailure {
                        pendingForegroundStart.set(true)
                        ContextCompat.startForegroundService(context, intent)
                    }
                } else {
                    pendingForegroundStart.set(true)
                    runCatching { ContextCompat.startForegroundService(context, intent) }.onFailure {
                        pendingForegroundStart.set(false)
                        // On Android 12+ background FGS restriction, fall back gracefully without crashing.
                    }
                }
            }
        }

        fun requestStop(context: Context) {
            if (!isRunning.get() && !pendingForegroundStart.get()) return
            SafeUtils.safeRun("WatchOfflineSvc") {
                val intent = Intent(context, WatchOfflineDownloadService::class.java).apply {
                    action = ACTION_STOP
                }
                // Always send ACTION_STOP via startService so a pending foreground start still calls startForeground() first.
                runCatching { context.startService(intent) }.onFailure {
                    isRunning.set(false)
                    pendingForegroundStart.set(false)
                }
            }
        }
    }
}
