package com.example.update

/**
 * Decides when to show the cold-start "New version available" prompt.
 * Never delays home/opening, throttles background checks to once per hour,
 * and respects "Later" for the current session plus 24 hours (next-day reminder).
 */
object UpdateEntryPromptPolicy {

    const val AUTO_CHECK_INTERVAL_MS = AppUpdater.AUTO_CHECK_INTERVAL_MS
    const val LATER_SNOOZE_INTERVAL_MS = 24 * 60 * 60_000L

    fun shouldRunBackgroundAutoCheck(lastCheckMs: Long, nowMs: Long): Boolean {
        if (lastCheckMs <= 0L) return true
        val elapsed = nowMs - lastCheckMs
        return elapsed < 0L || elapsed >= AUTO_CHECK_INTERVAL_MS
    }

    fun shouldShowEntryPrompt(
        promptsEnabled: Boolean,
        isColdStart: Boolean,
        openingFinished: Boolean,
        homeReady: Boolean,
        release: ReleaseAssetInfo?,
        installedVersionCode: Int,
        dismissedThisSession: Boolean,
        lastDismissedMs: Long,
        nowMs: Long
    ): Boolean {
        if (!promptsEnabled) return false
        if (!isColdStart) return false
        if (!openingFinished || !homeReady) return false
        if (dismissedThisSession) return false
        if (release == null || !release.isUpdateAvailable) return false
        if (release.remoteVersionCode <= installedVersionCode) return false
        if (lastDismissedMs > 0L) {
            val elapsedSinceDismiss = nowMs - lastDismissedMs
            if (elapsedSinceDismiss in 0 until LATER_SNOOZE_INTERVAL_MS) {
                return false
            }
        }
        return true
    }
}
