package com.example.update

/**
 * Decides when to check direct version.json and display the "New version available" prompt.
 *
 * Rules:
 * - Checks direct version.json on every cold start and on every resume from background
 *   (no 1-hour throttle and no GitHub API call).
 * - When a newer versionCode exists, shows the prompt at most once per open/resume cycle.
 * - "Later" dismisses only for the current open cycle so the next time the user opens
 *   or resumes the app from background, the prompt shows again until updated.
 * - Respects the user's Settings toggle (default ON).
 * - Network failures stay silent and are retried automatically on the next open/resume.
 */
object UpdateEntryPromptPolicy {

    const val MIN_RESUME_BACKGROUND_MS = 1_000L

    fun shouldCheckOnAppOpen(
        promptsEnabled: Boolean,
        isUpdateFlowBusy: Boolean
    ): Boolean {
        if (!promptsEnabled) return false
        if (isUpdateFlowBusy) return false
        return true
    }

    fun shouldResetPromptCycleOnResume(
        wasBackgrounded: Boolean,
        isChangingConfiguration: Boolean,
        backgroundDurationMs: Long,
        isOpeningExternalSettings: Boolean
    ): Boolean {
        if (!wasBackgrounded) return false
        if (isChangingConfiguration) return false
        if (isOpeningExternalSettings) return false
        return backgroundDurationMs >= MIN_RESUME_BACKGROUND_MS
    }

    fun shouldShowEntryPrompt(
        promptsEnabled: Boolean,
        openingFinished: Boolean,
        homeReady: Boolean,
        release: ReleaseAssetInfo?,
        installedVersionCode: Int,
        dismissedThisCycle: Boolean,
        shownThisCycle: Boolean,
        isUpdateDialogVisible: Boolean = false
    ): Boolean {
        if (!promptsEnabled) return false
        if (!openingFinished || !homeReady) return false
        if (isUpdateDialogVisible) return false
        if (dismissedThisCycle || shownThisCycle) return false
        if (release == null || !release.isUpdateAvailable) return false
        if (release.remoteVersionCode <= installedVersionCode) return false
        return true
    }
}
