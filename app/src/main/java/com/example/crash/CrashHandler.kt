package com.example.crash

import android.content.Context
import android.content.Intent
import com.example.core.SafeUtils
import java.io.File
import kotlin.system.exitProcess

object CrashHandler {

    private const val FILE_CRASH_STATE = "luma_crash_state.txt"
    private const val FILE_CLEAR_TABS_FLAG = "luma_clear_tabs_flag"
    const val EXTRA_REASON = "crash_reason"
    const val EXTRA_LOOP_GUARD = "loop_guard"

    fun install(context: Context) {
        val appContext = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            try {
                val now = System.currentTimeMillis()
                val stateFile = File(appContext.filesDir, FILE_CRASH_STATE)
                val (lastCrash, prevCount) = readCrashState(stateFile)
                val isRecentLoop = (now - lastCrash) < 15_000L
                val nextCount = if (isRecentLoop) prevCount + 1 else 1
                writeCrashState(stateFile, now, nextCount)

                val reason = buildString {
                    append(throwable.javaClass.simpleName)
                    val msg = throwable.message
                    if (!msg.isNullOrBlank()) {
                        append(": ")
                        append(msg.take(240))
                    }
                    append(" (on thread ")
                    append(thread.name)
                    append(")")
                }

                val intent = Intent(appContext, CrashRecoveryActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                    putExtra(EXTRA_REASON, reason)
                    putExtra(EXTRA_LOOP_GUARD, nextCount >= 2)
                }
                appContext.startActivity(intent)
                android.os.Process.killProcess(android.os.Process.myPid())
                exitProcess(10)
            } catch (t: Throwable) {
                SafeUtils.safeLog("CrashHandler", "Fallback to system handler", t)
                previous?.uncaughtException(thread, throwable)
            }
        }
    }

    fun consumeClearTabsOnLaunch(context: Context): Boolean {
        return SafeUtils.safeCall("CrashHandler", false) {
            val flagFile = File(context.applicationContext.filesDir, FILE_CLEAR_TABS_FLAG)
            if (flagFile.exists()) {
                flagFile.delete()
                true
            } else {
                false
            }
        }
    }

    fun markClearTabsNextLaunch(context: Context) {
        SafeUtils.safeRun("CrashHandler") {
            File(context.applicationContext.filesDir, FILE_CLEAR_TABS_FLAG).writeText("1")
        }
    }

    fun resetCrashCounter(context: Context) {
        SafeUtils.safeRun("CrashHandler") {
            File(context.applicationContext.filesDir, FILE_CRASH_STATE).delete()
        }
    }

    private fun readCrashState(file: File): Pair<Long, Int> {
        return SafeUtils.safeCall("CrashHandler", 0L to 0) {
            if (!file.exists()) return@safeCall 0L to 0
            val parts = file.readText().trim().split(":")
            val ts = parts.getOrNull(0)?.toLongOrNull() ?: 0L
            val cnt = parts.getOrNull(1)?.toIntOrNull() ?: 0
            ts to cnt
        }
    }

    private fun writeCrashState(file: File, timestampMs: Long, count: Int) {
        SafeUtils.safeRun("CrashHandler") {
            file.writeText("$timestampMs:$count")
        }
    }
}
