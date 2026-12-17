package com.example.engine

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.LumaApplication
import com.example.core.SafeUtils
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Internal non-exported BroadcastReceiver handling Pause, Resume, Cancel, and Retry
 * actions from download notifications.
 */
class DownloadActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        val downloadId = intent.getLongExtra(EXTRA_DOWNLOAD_ID, -1L)
        if (downloadId <= 0L) return

        val app = context.applicationContext as? LumaApplication ?: return
        val pendingResult = goAsync()
        receiverScope.launch {
            try {
                when (action) {
                    ACTION_PAUSE -> DownloadManagerEngine.pause(context.applicationContext, app.repository, downloadId)
                    ACTION_RESUME -> DownloadManagerEngine.resume(context.applicationContext, app.repository, downloadId) {}
                    ACTION_CANCEL -> DownloadManagerEngine.cancel(context.applicationContext, app.repository, downloadId)
                    ACTION_RETRY -> DownloadManagerEngine.retry(context.applicationContext, app.repository, downloadId) {}
                }
            } catch (t: Throwable) {
                SafeUtils.safeLog("DownloadActionReceiver", "Action $action failed", t)
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        const val ACTION_PAUSE = "com.aistudio.lumabrowser.action.DOWNLOAD_PAUSE"
        const val ACTION_RESUME = "com.aistudio.lumabrowser.action.DOWNLOAD_RESUME"
        const val ACTION_CANCEL = "com.aistudio.lumabrowser.action.DOWNLOAD_CANCEL"
        const val ACTION_RETRY = "com.aistudio.lumabrowser.action.DOWNLOAD_RETRY"
        const val EXTRA_DOWNLOAD_ID = "extra_download_id"

        private val receiverScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }
}
