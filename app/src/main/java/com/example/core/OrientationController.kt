package com.example.core

import android.content.pm.ActivityInfo

/**
 * Exclusive owners permitted to request a temporary orientation lock.
 * Outside active fullscreen playback, the owner MUST always be [NONE] and
 * requestedOrientation MUST remain [ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED]
 * so the app follows the user's Android auto-rotate setting.
 */
enum class OrientationOwner {
    NONE,
    BROWSER_FULLSCREEN,
    WATCH_MOVIE_FULLSCREEN
}

/**
 * Explicit lifecycle phase tracked by [OrientationController] across normal browser
 * and standalone web-app activities.
 */
enum class OrientationPhase {
    NORMAL,
    ENTERING_FULLSCREEN,
    FULLSCREEN,
    EXITING_FULLSCREEN,
    RESTORED
}

/**
 * Snapshot of the pure-Kotlin [OrientationController] state, suitable for deterministic
 * unit testing without an Android Activity.
 */
data class OrientationControllerState(
    val phase: OrientationPhase = OrientationPhase.NORMAL,
    val owner: OrientationOwner = OrientationOwner.NONE,
    val appliedRequestedOrientation: Int = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED,
    val lastReason: String = "cold_start",
    val preLockSnapshot: PreFullscreenOrientationSnapshot? = null,
    val portraitHoldActive: Boolean = false,
    val portraitHoldStartedAtMs: Long = 0L,
    val portraitHoldTargetRestore: Int = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED,
    val staleLockRecoveries: Int = 0
)

/**
 * Action returned by [OrientationController] telling the single Activity sink what to apply.
 */
data class OrientationAction(
    val requestedOrientation: Int,
    val reason: String,
    val owner: OrientationOwner,
    val needsWatchdog: Boolean,
    val recoveredFromStaleLock: Boolean = false,
    val changed: Boolean = true
)

/**
 * Pure Kotlin single source of truth for orientation requests, release, portrait reflow hold,
 * and self-healing stale-lock watchdog across the entire app (browser fullscreen AND Watch Movie).
 *
 * No screen, composable, overlay, or delegate may set Activity.requestedOrientation directly.
 * All orientation transitions route through this controller and are applied exclusively by
 * MainActivity's single sink.
 */
class OrientationController(
    private val minPortraitSettleMs: Long = DEFAULT_MIN_PORTRAIT_SETTLE_MS,
    private val maxPortraitHoldMs: Long = DEFAULT_MAX_PORTRAIT_HOLD_MS
) {
    var state: OrientationControllerState = OrientationControllerState()
        private set

    companion object {
        const val DEFAULT_ORIENTATION = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        const val WATCHDOG_INTERVAL_MS = 250L
        const val DEFAULT_MIN_PORTRAIT_SETTLE_MS = 280L
        // Strictly under 1 second so the watchdog detects and releases any lingering lock promptly.
        const val DEFAULT_MAX_PORTRAIT_HOLD_MS = 850L

        fun isLandscapeLock(requestedOrientation: Int): Boolean {
            return when (requestedOrientation) {
                ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE,
                ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE,
                ActivityInfo.SCREEN_ORIENTATION_REVERSE_LANDSCAPE,
                ActivityInfo.SCREEN_ORIENTATION_USER_LANDSCAPE,
                ActivityInfo.SCREEN_ORIENTATION_LOCKED -> true
                else -> false
            }
        }

        fun isAnyExplicitLock(requestedOrientation: Int): Boolean {
            return FullscreenStateMachine.isExplicitOrientationLock(requestedOrientation)
        }

        /**
         * Sanitizes any requested orientation value so a browser/player landscape lock can never
         * be persisted or restored as the user's pre-fullscreen preference.
         */
        fun sanitizeRestoredOrientation(rawRequestedOrientation: Int): Int {
            return if (isLandscapeLock(rawRequestedOrientation)) {
                DEFAULT_ORIENTATION
            } else {
                rawRequestedOrientation
            }
        }
    }

    /**
     * Always resets to [DEFAULT_ORIENTATION] on cold start, process restart, or crash recovery.
     * No stale lock may ever survive recreation or startup.
     */
    fun resetOnColdStart(reason: String = "cold_start"): OrientationAction {
        state = OrientationControllerState(
            phase = OrientationPhase.NORMAL,
            owner = OrientationOwner.NONE,
            appliedRequestedOrientation = DEFAULT_ORIENTATION,
            lastReason = reason,
            preLockSnapshot = null,
            portraitHoldActive = false,
            portraitHoldStartedAtMs = 0L,
            portraitHoldTargetRestore = DEFAULT_ORIENTATION,
            staleLockRecoveries = state.staleLockRecoveries
        )
        return OrientationAction(
            requestedOrientation = DEFAULT_ORIENTATION,
            reason = reason,
            owner = OrientationOwner.NONE,
            needsWatchdog = false,
            changed = true
        )
    }

    /**
     * Captures a sanitized pre-fullscreen orientation snapshot before an owner locks orientation.
     * Never allows an active or stale app-applied landscape lock to poison the snapshot.
     */
    fun captureSafeSnapshot(
        currentIsLandscape: Boolean,
        currentRequestedOrientation: Int,
        isInMultiWindow: Boolean
    ): PreFullscreenOrientationSnapshot {
        val currentOrientation = if (currentIsLandscape) {
            FullscreenOrientation.LANDSCAPE
        } else {
            FullscreenOrientation.PORTRAIT
        }
        val appOwnsLock = state.owner != OrientationOwner.NONE ||
            state.portraitHoldActive ||
            isLandscapeLock(currentRequestedOrientation)
        val raw = PreFullscreenOrientationSnapshot(
            orientation = currentOrientation,
            requestedOrientation = currentRequestedOrientation,
            isInMultiWindow = isInMultiWindow
        )
        val sanitized = FullscreenStateMachine.sanitizePreFullscreenSnapshot(
            rawSnapshot = raw,
            browserLockedForFullscreen = appOwnsLock,
            lastUserSnapshot = state.preLockSnapshot
        )
        return sanitized.copy(
            requestedOrientation = sanitizeRestoredOrientation(sanitized.requestedOrientation)
        )
    }

    /**
     * Requests a fullscreen orientation lock for [owner]. Only [OrientationOwner.BROWSER_FULLSCREEN]
     * and [OrientationOwner.WATCH_MOVIE_FULLSCREEN] may request landscape, and never in multi-window.
     * For portrait fullscreen videos, orientation remains [DEFAULT_ORIENTATION] so we never fight
     * system auto-rotate (Rules 2, 3, 10).
     */
    fun requestFullscreenOrientation(
        owner: OrientationOwner,
        targetOrientation: FullscreenOrientation,
        reason: String,
        preLockSnapshot: PreFullscreenOrientationSnapshot,
        isInMultiWindow: Boolean
    ): OrientationAction {
        if (owner == OrientationOwner.NONE) {
            return forceReleaseToDefault(reason = "invalid_owner_$reason")
        }
        // Capture pre-fullscreen snapshot exactly once at entry; never overwrite while active or exiting.
        val alreadyHoldingSnapshot = state.preLockSnapshot != null && (
            state.owner != OrientationOwner.NONE ||
                state.phase == OrientationPhase.ENTERING_FULLSCREEN ||
                state.phase == OrientationPhase.FULLSCREEN ||
                state.portraitHoldActive
            )
        val safeSnapshot = if (alreadyHoldingSnapshot) {
            state.preLockSnapshot!!
        } else {
            preLockSnapshot.copy(
                requestedOrientation = sanitizeRestoredOrientation(preLockSnapshot.requestedOrientation)
            )
        }

        if (isInMultiWindow || safeSnapshot.isInMultiWindow) {
            state = state.copy(
                phase = OrientationPhase.FULLSCREEN,
                owner = owner,
                appliedRequestedOrientation = DEFAULT_ORIENTATION,
                lastReason = "${reason}_multi_window_skip",
                preLockSnapshot = safeSnapshot,
                portraitHoldActive = false,
                portraitHoldStartedAtMs = 0L,
                portraitHoldTargetRestore = DEFAULT_ORIENTATION
            )
            return OrientationAction(
                requestedOrientation = DEFAULT_ORIENTATION,
                reason = state.lastReason,
                owner = owner,
                needsWatchdog = true,
                changed = false
            )
        }

        // Only fullscreen video may request landscape; portrait video stays UNSPECIFIED so we never fight auto-rotate.
        val desired = when (targetOrientation) {
            FullscreenOrientation.LANDSCAPE -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            FullscreenOrientation.PORTRAIT -> DEFAULT_ORIENTATION
        }
        val changed = desired != state.appliedRequestedOrientation || state.owner != owner || state.portraitHoldActive
        state = state.copy(
            phase = OrientationPhase.FULLSCREEN,
            owner = owner,
            appliedRequestedOrientation = desired,
            lastReason = reason,
            preLockSnapshot = safeSnapshot,
            portraitHoldActive = false,
            portraitHoldStartedAtMs = 0L,
            portraitHoldTargetRestore = DEFAULT_ORIENTATION
        )
        return OrientationAction(
            requestedOrientation = desired,
            reason = reason,
            owner = owner,
            needsWatchdog = true,
            changed = changed
        )
    }

    /**
     * Releases a fullscreen orientation lock held by [owner].
     * - If pre-fullscreen was portrait with no explicit lock (and not multi-window and not immediate),
     *   snaps briefly to PORTRAIT so exiting landscape video returns to portrait cleanly, then arms
     *   the bounded watchdog hold (released immediately on upright sensor/config or by 850ms max).
     * - Otherwise immediately restores [DEFAULT_ORIENTATION] (or the sanitized pre-fullscreen lock).
     */
    fun releaseOwner(
        owner: OrientationOwner,
        reason: String,
        isInMultiWindow: Boolean,
        nowMs: Long,
        immediateDefault: Boolean = false
    ): OrientationAction {
        if (state.owner != owner) {
            // Even if a different owner or none holds the lock, never leave a stale landscape lock behind.
            return if (state.owner == OrientationOwner.NONE && isLandscapeLock(state.appliedRequestedOrientation)) {
                forceReleaseToDefault(reason = "release_mismatch_$reason")
            } else {
                OrientationAction(
                    requestedOrientation = state.appliedRequestedOrientation,
                    reason = "noop_not_owner_$reason",
                    owner = state.owner,
                    needsWatchdog = state.owner != OrientationOwner.NONE || state.portraitHoldActive,
                    changed = false
                )
            }
        }

        val snapshot = state.preLockSnapshot
        val restoreReq = if (immediateDefault || isInMultiWindow || snapshot?.isInMultiWindow == true) {
            DEFAULT_ORIENTATION
        } else {
            sanitizeRestoredOrientation(snapshot?.requestedOrientation ?: DEFAULT_ORIENTATION)
        }
        val shouldSnapPortrait = !immediateDefault &&
            !isInMultiWindow &&
            snapshot?.isInMultiWindow != true &&
            !isAnyExplicitLock(restoreReq) &&
            (snapshot?.orientation ?: FullscreenOrientation.PORTRAIT) == FullscreenOrientation.PORTRAIT

        return if (shouldSnapPortrait) {
            state = state.copy(
                phase = OrientationPhase.EXITING_FULLSCREEN,
                owner = OrientationOwner.NONE,
                appliedRequestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT,
                lastReason = reason,
                preLockSnapshot = null,
                portraitHoldActive = true,
                portraitHoldStartedAtMs = nowMs,
                portraitHoldTargetRestore = restoreReq
            )
            OrientationAction(
                requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT,
                reason = reason,
                owner = OrientationOwner.NONE,
                needsWatchdog = true,
                changed = true
            )
        } else {
            state = state.copy(
                phase = OrientationPhase.RESTORED,
                owner = OrientationOwner.NONE,
                appliedRequestedOrientation = restoreReq,
                lastReason = reason,
                preLockSnapshot = null,
                portraitHoldActive = false,
                portraitHoldStartedAtMs = 0L,
                portraitHoldTargetRestore = DEFAULT_ORIENTATION
            )
            OrientationAction(
                requestedOrientation = restoreReq,
                reason = reason,
                owner = OrientationOwner.NONE,
                needsWatchdog = isAnyExplicitLock(restoreReq),
                changed = true
            )
        }
    }

    /**
     * Immediately drops any active owner or portrait hold and returns to [DEFAULT_ORIENTATION].
     * Used on cold start, PiP, screen-off, backgrounding, or watchdog recovery.
     */
    fun forceReleaseToDefault(
        reason: String,
        recoveredFromStaleLock: Boolean = false
    ): OrientationAction {
        val changed = state.owner != OrientationOwner.NONE ||
            state.portraitHoldActive ||
            state.appliedRequestedOrientation != DEFAULT_ORIENTATION
        state = state.copy(
            phase = OrientationPhase.RESTORED,
            owner = OrientationOwner.NONE,
            appliedRequestedOrientation = DEFAULT_ORIENTATION,
            lastReason = reason,
            preLockSnapshot = null,
            portraitHoldActive = false,
            portraitHoldStartedAtMs = 0L,
            portraitHoldTargetRestore = DEFAULT_ORIENTATION,
            staleLockRecoveries = state.staleLockRecoveries + if (recoveredFromStaleLock) 1 else 0
        )
        return OrientationAction(
            requestedOrientation = DEFAULT_ORIENTATION,
            reason = reason,
            owner = OrientationOwner.NONE,
            needsWatchdog = false,
            recoveredFromStaleLock = recoveredFromStaleLock,
            changed = changed
        )
    }

    /**
     * Self-healing watchdog evaluation. Call periodically (every 250ms while locked/holding)
     * and immediately on every lifecycle, config, back, PiP, tab, or panel transition.
     *
     * Guarantees:
     * 1. If neither fullscreen owner is active and actual requestedOrientation is landscape,
     *    releases IMMEDIATELY to [DEFAULT_ORIENTATION].
     * 2. If a portrait reflow hold is active, releases as soon as upright/auto-rotate-off-portrait
     *    after [minPortraitSettleMs] OR unconditionally after [maxPortraitHoldMs] (< 1 second).
     * 3. If no fullscreen owner is active and an unexpected non-default lock remains,
     *    releases immediately to [DEFAULT_ORIENTATION].
     */
    fun evaluateWatchdog(
        actualRequestedOrientation: Int,
        isBrowserFullscreenActive: Boolean,
        isWatchFullscreenActive: Boolean,
        isInMultiWindow: Boolean,
        autoRotateEnabled: Boolean,
        configIsPortrait: Boolean,
        sensorDegrees: Int?,
        nowMs: Long
    ): OrientationAction? {
        // Case 1: Controller believes an owner is active, but the UI/state says fullscreen ended!
        if (state.owner == OrientationOwner.BROWSER_FULLSCREEN && !isBrowserFullscreenActive) {
            return forceReleaseToDefault(
                reason = "watchdog_browser_fs_inactive",
                recoveredFromStaleLock = true
            )
        }
        if (state.owner == OrientationOwner.WATCH_MOVIE_FULLSCREEN && !isWatchFullscreenActive) {
            return forceReleaseToDefault(
                reason = "watchdog_watch_fs_inactive",
                recoveredFromStaleLock = true
            )
        }

        // Case 2: No fullscreen owner is active, yet the Activity has a landscape lock (from ANY source).
        if (!isBrowserFullscreenActive && !isWatchFullscreenActive && isLandscapeLock(actualRequestedOrientation)) {
            return forceReleaseToDefault(
                reason = "watchdog_stale_landscape_lock",
                recoveredFromStaleLock = true
            )
        }

        // Case 3: Active transient portrait reflow hold after exiting fullscreen.
        if (state.portraitHoldActive && !isBrowserFullscreenActive && !isWatchFullscreenActive) {
            val elapsed = (nowMs - state.portraitHoldStartedAtMs).coerceAtLeast(0L)
            val shouldRelease = isInMultiWindow || FullscreenStateMachine.shouldReleasePortraitHold(
                isFullscreenNow = false,
                isInMultiWindow = isInMultiWindow,
                autoRotateEnabled = autoRotateEnabled,
                configIsPortrait = configIsPortrait,
                sensorDegrees = sensorDegrees,
                elapsedSinceExitMs = elapsed,
                minSettleMs = minPortraitSettleMs,
                maxHoldMs = maxPortraitHoldMs
            ) || elapsed >= maxPortraitHoldMs
            if (shouldRelease) {
                val restoreReq = if (isInMultiWindow) {
                    DEFAULT_ORIENTATION
                } else {
                    sanitizeRestoredOrientation(state.portraitHoldTargetRestore)
                }
                state = state.copy(
                    phase = OrientationPhase.RESTORED,
                    owner = OrientationOwner.NONE,
                    appliedRequestedOrientation = restoreReq,
                    lastReason = "portrait_hold_released",
                    preLockSnapshot = null,
                    portraitHoldActive = false,
                    portraitHoldStartedAtMs = 0L,
                    portraitHoldTargetRestore = DEFAULT_ORIENTATION
                )
                return OrientationAction(
                    requestedOrientation = restoreReq,
                    reason = "portrait_hold_released",
                    owner = OrientationOwner.NONE,
                    needsWatchdog = false,
                    changed = actualRequestedOrientation != restoreReq
                )
            }
            return null
        }

        // Case 4: No fullscreen owner is active, no portrait hold is active, yet any non-default lock remains.
        if (!isBrowserFullscreenActive && !isWatchFullscreenActive && isAnyExplicitLock(actualRequestedOrientation)) {
            return forceReleaseToDefault(
                reason = "watchdog_stale_explicit_lock",
                recoveredFromStaleLock = true
            )
        }

        // Case 5: Multi-window never holds a lock.
        if (isInMultiWindow && isAnyExplicitLock(actualRequestedOrientation)) {
            return forceReleaseToDefault(
                reason = "watchdog_multi_window_unlock",
                recoveredFromStaleLock = true
            )
        }

        return null
    }

    /**
     * Explicit portrait recovery hook (e.g. user presses Back or rotates phone upright when not fullscreen).
     */
    fun recoverOnUserPortraitOrBack(
        actualRequestedOrientation: Int,
        isBrowserFullscreenActive: Boolean,
        isWatchFullscreenActive: Boolean
    ): OrientationAction? {
        if (isBrowserFullscreenActive || isWatchFullscreenActive) return null
        if (state.portraitHoldActive || state.owner != OrientationOwner.NONE || isAnyExplicitLock(actualRequestedOrientation)) {
            return forceReleaseToDefault(
                reason = "user_portrait_recovery",
                recoveredFromStaleLock = isLandscapeLock(actualRequestedOrientation)
            )
        }
        return null
    }
}
