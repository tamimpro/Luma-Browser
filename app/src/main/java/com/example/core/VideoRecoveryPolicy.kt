package com.example.core

/**
 * Snapshot of active media playback state saved before backgrounding, screen lock,
 * memory pressure, tab switching, or content-process eviction so playback and surface
 * recover cleanly without leaving a permanent black screen.
 */
data class VideoRecoverySnapshot(
    val tabId: String,
    val url: String,
    val positionSec: Double = 0.0,
    val durationSec: Double = 0.0,
    val wasPlaying: Boolean = false,
    val isYoutube: Boolean = false,
    val savedAtMs: Long = 0L
) {
    val hasRecoverablePosition: Boolean
        get() = positionSec.isFinite() && positionSec > 0.5 &&
            (durationSec <= 0.0 || !durationSec.isFinite() || positionSec < durationSec - 1.0)
}

enum class ResumeRecoveryAction {
    /** Session is healthy and backgrounding was brief — leave compositor/decoder untouched. */
    NONE,
    /** Re-activate session, rebind compositor surface to allocate a fresh Surface, and probe video decoder. */
    REBIND_SURFACE_AND_PROBE,
    /** Content process was killed/closed — recreate session, restore history/URL, position, and play state. */
    RECREATE_SESSION_AND_RESTORE
}

data class VideoProbeResult(
    val tabId: String,
    val hasVideo: Boolean,
    val videoWidth: Int,
    val readyState: Int,
    val hasError: Boolean,
    val currentTimeSec: Double,
    val paused: Boolean
)

/**
 * Pure policy governing recovery from permanent black video screens after long backgrounding,
 * screen lock, heavy memory pressure, or tab switching across YouTube and generic video sites.
 */
object VideoRecoveryPolicy {

    const val LONG_BACKGROUND_THRESHOLD_MS = 30_000L
    const val AUTO_RESTORE_WINDOW_MS = 60_000L
    const val MAX_AUTO_RESTORES_PER_WINDOW = 2

    /**
     * ComponentCallbacks2 trim thresholds indicating the OS is reclaiming graphics/decoder/content memory.
     * Kept as literal Android SDK constants so unit tests run purely on JVM without mocking.
     */
    const val TRIM_MEMORY_UI_HIDDEN = 20
    const val TRIM_MEMORY_BACKGROUND = 40
    const val TRIM_MEMORY_RUNNING_LOW = 10
    const val TRIM_MEMORY_RUNNING_CRITICAL = 15

    fun isHeavyMemoryPressure(trimLevel: Int): Boolean {
        return trimLevel == TRIM_MEMORY_RUNNING_LOW ||
            trimLevel == TRIM_MEMORY_RUNNING_CRITICAL ||
            trimLevel >= TRIM_MEMORY_BACKGROUND
    }

    fun decideOnResume(
        sessionExists: Boolean,
        sessionOpen: Boolean,
        hasCrashedOrKilled: Boolean,
        isHomepage: Boolean,
        isFtpPage: Boolean,
        backgroundDurationMs: Long,
        screenWasLocked: Boolean,
        hadMemoryPressure: Boolean,
        hasMediaSnapshot: Boolean,
        isYoutubePage: Boolean,
        recentAutoRestores: List<Long>,
        nowMs: Long
    ): ResumeRecoveryAction {
        if (isHomepage || isFtpPage) return ResumeRecoveryAction.NONE

        if (!sessionExists || !sessionOpen || hasCrashedOrKilled) {
            return if (canAutoRestoreKilledTab(recentAutoRestores, nowMs)) {
                ResumeRecoveryAction.RECREATE_SESSION_AND_RESTORE
            } else {
                ResumeRecoveryAction.NONE
            }
        }

        val longBackground = backgroundDurationMs >= LONG_BACKGROUND_THRESHOLD_MS
        val needsSurfaceRecovery = screenWasLocked || hadMemoryPressure || longBackground
        if (needsSurfaceRecovery && (hasMediaSnapshot || isYoutubePage)) {
            return ResumeRecoveryAction.REBIND_SURFACE_AND_PROBE
        }
        if (hadMemoryPressure || (longBackground && backgroundDurationMs >= 90_000L)) {
            return ResumeRecoveryAction.REBIND_SURFACE_AND_PROBE
        }
        return ResumeRecoveryAction.NONE
    }

    fun decideOnTabActivated(
        sessionExists: Boolean,
        sessionOpen: Boolean,
        hasCrashedOrKilled: Boolean,
        isHomepage: Boolean,
        isFtpPage: Boolean,
        hadMemoryPressureSinceDeactivated: Boolean,
        hasMediaSnapshot: Boolean,
        recentAutoRestores: List<Long>,
        nowMs: Long
    ): ResumeRecoveryAction {
        if (isHomepage || isFtpPage) return ResumeRecoveryAction.NONE

        if (!sessionExists || !sessionOpen || hasCrashedOrKilled) {
            return if (canAutoRestoreKilledTab(recentAutoRestores, nowMs)) {
                ResumeRecoveryAction.RECREATE_SESSION_AND_RESTORE
            } else {
                ResumeRecoveryAction.NONE
            }
        }
        if (hadMemoryPressureSinceDeactivated && hasMediaSnapshot) {
            return ResumeRecoveryAction.REBIND_SURFACE_AND_PROBE
        }
        return ResumeRecoveryAction.NONE
    }

    fun canAutoRestoreKilledTab(recentAutoRestores: List<Long>, nowMs: Long): Boolean {
        val recentCount = recentAutoRestores.count { ts -> (nowMs - ts) in 0..AUTO_RESTORE_WINDOW_MS }
        return recentCount < MAX_AUTO_RESTORES_PER_WINDOW
    }

    fun recordAutoRestoreTimestamp(recentAutoRestores: List<Long>, nowMs: Long): List<Long> {
        return (recentAutoRestores.filter { ts -> (nowMs - ts) in 0..AUTO_RESTORE_WINDOW_MS } + nowMs)
            .takeLast(MAX_AUTO_RESTORES_PER_WINDOW + 2)
    }

    /**
     * Determines whether a post-rebind decoder probe indicates a permanently dead video element
     * that requires a safe page/session reload (while preserving snapshot position and play state).
     */
    fun shouldReloadAfterProbe(
        snapshot: VideoRecoverySnapshot?,
        probe: VideoProbeResult,
        recentAutoRestores: List<Long>,
        nowMs: Long
    ): Boolean {
        if (!canAutoRestoreKilledTab(recentAutoRestores, nowMs)) return false
        if (probe.hasError) return true
        if (snapshot == null) return false
        val expectedVideo = snapshot.wasPlaying || snapshot.hasRecoverablePosition
        if (!expectedVideo) return false
        if (!probe.hasVideo) return true
        return probe.readyState == 0 && probe.videoWidth == 0
    }

    fun shouldResumeAfterRestore(snapshot: VideoRecoverySnapshot?): Boolean {
        return snapshot?.wasPlaying == true
    }

    fun mergeSnapshot(
        existing: VideoRecoverySnapshot?,
        tabId: String,
        url: String,
        positionSec: Double? = null,
        durationSec: Double? = null,
        isPlaying: Boolean? = null,
        nowMs: Long = System.currentTimeMillis()
    ): VideoRecoverySnapshot {
        val samePage = existing != null && existing.tabId == tabId &&
            existing.url.substringBefore('#').equals(url.substringBefore('#'), ignoreCase = true)
        val basePos = if (samePage) existing!!.positionSec else 0.0
        val baseDur = if (samePage) existing!!.durationSec else 0.0
        val basePlaying = if (samePage) existing!!.wasPlaying else false
        val nextPos = positionSec?.takeIf { it.isFinite() && it >= 0.0 } ?: basePos
        val nextDur = durationSec?.takeIf { it.isFinite() && it > 0.0 } ?: baseDur
        val nextPlaying = isPlaying ?: basePlaying
        return VideoRecoverySnapshot(
            tabId = tabId,
            url = url,
            positionSec = nextPos,
            durationSec = nextDur,
            wasPlaying = nextPlaying,
            isYoutube = GoogleDomainPolicy.isYoutubeHost(url),
            savedAtMs = nowMs
        )
    }
}
