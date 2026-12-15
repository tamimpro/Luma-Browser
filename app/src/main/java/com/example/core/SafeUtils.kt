package com.example.core

import android.util.Log

/**
 * Crash-safe execution and logging helpers.
 * Logging is strictly guarded so it can never throw, including inside catch blocks or JVM tests.
 */
object SafeUtils {

    fun safeLog(tag: String, message: String, throwable: Throwable? = null) {
        try {
            if (throwable != null) {
                Log.w(tag, message, throwable)
            } else {
                Log.d(tag, message)
            }
        } catch (_: Throwable) {
            // Never allow logging to throw into callers or catch blocks.
        }
    }

    inline fun <T> safeCall(tag: String, fallback: T, block: () -> T): T {
        return try {
            block()
        } catch (t: Throwable) {
            safeLog(tag, "safeCall recovered: ${t.message}", t)
            fallback
        }
    }

    inline fun safeRun(tag: String, block: () -> Unit) {
        try {
            block()
        } catch (t: Throwable) {
            safeLog(tag, "safeRun recovered: ${t.message}", t)
        }
    }
}
