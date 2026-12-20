package com.example.core

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

enum class CrossfadePhase {
    IDLE,
    ARMED,
    PRELOADING,
    FADING_OUT,
    HANDOFF,
    FADING_IN,
    FALLBACK_WAIT,
    CANCELLED
}

data class CrossfadeConfig(
    val backgroundPlayEnabled: Boolean = true,
    val crossfadeEnabled: Boolean = true,
    val leadSeconds: Int = DEFAULT_LEAD_SECONDS
) {
    val clampedLeadSeconds: Int get() = leadSeconds.coerceIn(MIN_LEAD_SECONDS, MAX_LEAD_SECONDS)

    companion object {
        const val MIN_LEAD_SECONDS = 1
        const val MAX_LEAD_SECONDS = 12
        const val DEFAULT_LEAD_SECONDS = 5
        const val PRELOAD_EXTRA_SECONDS = 10.0
    }
}

data class CrossfadeState(
    val phase: CrossfadePhase = CrossfadePhase.IDLE,
    val sourceUrl: String = "",
    val nextUrl: String = "",
    val nextTitle: String = "",
    val currentVolume: Float = 1f,
    val handoffProgress: Float = 0f,
    val activeCancelReason: String? = null
)

/**
 * Pure state machine for Spotify-style single-session background crossfade transitions.
 *
 * Because GeckoView hosts one active HTMLMediaElement decoder per tab, this models an
 * honest single-stream sequence: discover & prefetch next URL before current ends,
 * smoothly fade out outgoing volume, navigate/handoff without duplicate audio, and
 * fade in incoming audio. Any skip, pause, seek, manual navigation, tab close, or
 * toggle-off cleanly cancels and restores volume to 1.0f.
 */
object CrossfadePolicy {

    /** Minimum track duration required before enabling crossfade (avoid clipping tiny clips). */
    const val MIN_TRACK_DURATION_SEC = 15.0

    /** Equal-power fade-out gain in [0f, 1f] for normalized progress [0f, 1f]. */
    fun fadeOutGain(progress: Float): Float {
        val p = progress.coerceIn(0f, 1f)
        return cos(p * (PI / 2.0)).toFloat().coerceIn(0f, 1f)
    }

    /** Equal-power fade-in gain in [0f, 1f] for normalized progress [0f, 1f]. */
    fun fadeInGain(progress: Float): Float {
        val p = progress.coerceIn(0f, 1f)
        return sin(p * (PI / 2.0)).toFloat().coerceIn(0f, 1f)
    }

    fun shouldPreload(
        config: CrossfadeConfig,
        durationSec: Double,
        currentTimeSec: Double,
        hasNextUrl: Boolean
    ): Boolean {
        if (!config.backgroundPlayEnabled || !config.crossfadeEnabled || !hasNextUrl) return false
        if (!durationSec.isFinite() || !currentTimeSec.isFinite()) return false
        if (durationSec < MIN_TRACK_DURATION_SEC) return false
        val remaining = durationSec - currentTimeSec
        val preloadWindow = config.clampedLeadSeconds + CrossfadeConfig.PRELOAD_EXTRA_SECONDS
        return remaining in 0.0..preloadWindow
    }

    fun shouldStartFadeOut(
        config: CrossfadeConfig,
        durationSec: Double,
        currentTimeSec: Double,
        hasNextUrl: Boolean
    ): Boolean {
        if (!config.backgroundPlayEnabled || !config.crossfadeEnabled || !hasNextUrl) return false
        if (!durationSec.isFinite() || !currentTimeSec.isFinite()) return false
        if (durationSec < MIN_TRACK_DURATION_SEC) return false
        val remaining = durationSec - currentTimeSec
        return remaining > 0.0 && remaining <= config.clampedLeadSeconds.toDouble()
    }

    fun onPlaybackTick(
        current: CrossfadeState,
        config: CrossfadeConfig,
        sourceUrl: String,
        durationSec: Double,
        currentTimeSec: Double,
        isPaused: Boolean,
        nextUrl: String?,
        nextTitle: String?
    ): CrossfadeState {
        if (!config.backgroundPlayEnabled || !config.crossfadeEnabled) {
            return reset(reason = "disabled")
        }
        if (isPaused) {
            return if (current.phase == CrossfadePhase.FADING_OUT || current.phase == CrossfadePhase.PRELOADING) {
                reset(reason = "paused")
            } else {
                current.copy(currentVolume = 1f)
            }
        }
        if (sourceUrl.isNotBlank() && current.sourceUrl.isNotBlank() && sourceUrl != current.sourceUrl &&
            current.phase != CrossfadePhase.HANDOFF && current.phase != CrossfadePhase.FADING_IN
        ) {
            return CrossfadeState(
                phase = CrossfadePhase.IDLE,
                sourceUrl = sourceUrl,
                currentVolume = 1f
            )
        }
        if (!durationSec.isFinite() || durationSec < MIN_TRACK_DURATION_SEC || !currentTimeSec.isFinite()) {
            return current.copy(sourceUrl = sourceUrl, currentVolume = 1f)
        }

        val resolvedNextUrl = nextUrl?.trim().orEmpty()
        val hasNext = resolvedNextUrl.isNotEmpty() && resolvedNextUrl != sourceUrl
        val remaining = (durationSec - currentTimeSec).coerceAtLeast(0.0)
        val lead = config.clampedLeadSeconds.toDouble()

        if (current.phase == CrossfadePhase.FADING_IN) {
            val fadeProgress = (currentTimeSec / lead).toFloat().coerceIn(0f, 1f)
            return if (fadeProgress >= 1f) {
                CrossfadeState(
                    phase = CrossfadePhase.IDLE,
                    sourceUrl = sourceUrl,
                    currentVolume = 1f,
                    handoffProgress = 1f
                )
            } else {
                current.copy(
                    sourceUrl = sourceUrl,
                    currentVolume = fadeInGain(fadeProgress),
                    handoffProgress = fadeProgress
                )
            }
        }

        if (!hasNext) {
            return if (current.phase == CrossfadePhase.FADING_OUT || current.phase == CrossfadePhase.PRELOADING) {
                reset(reason = "no_next_video")
            } else {
                current.copy(phase = CrossfadePhase.IDLE, sourceUrl = sourceUrl, currentVolume = 1f)
            }
        }

        return when {
            remaining <= 0.35 -> {
                CrossfadeState(
                    phase = CrossfadePhase.HANDOFF,
                    sourceUrl = sourceUrl,
                    nextUrl = resolvedNextUrl,
                    nextTitle = nextTitle?.trim().orEmpty(),
                    currentVolume = 0f,
                    handoffProgress = 1f
                )
            }

            shouldStartFadeOut(config, durationSec, currentTimeSec, true) -> {
                val p = (1.0 - (remaining / lead)).toFloat().coerceIn(0f, 1f)
                CrossfadeState(
                    phase = CrossfadePhase.FADING_OUT,
                    sourceUrl = sourceUrl,
                    nextUrl = resolvedNextUrl,
                    nextTitle = nextTitle?.trim().orEmpty(),
                    currentVolume = fadeOutGain(p),
                    handoffProgress = p
                )
            }

            shouldPreload(config, durationSec, currentTimeSec, true) -> {
                CrossfadeState(
                    phase = CrossfadePhase.PRELOADING,
                    sourceUrl = sourceUrl,
                    nextUrl = resolvedNextUrl,
                    nextTitle = nextTitle?.trim().orEmpty(),
                    currentVolume = 1f,
                    handoffProgress = 0f
                )
            }

            else -> {
                CrossfadeState(
                    phase = CrossfadePhase.ARMED,
                    sourceUrl = sourceUrl,
                    nextUrl = resolvedNextUrl,
                    nextTitle = nextTitle?.trim().orEmpty(),
                    currentVolume = 1f,
                    handoffProgress = 0f
                )
            }
        }
    }

    fun onIncomingTrackStarted(newUrl: String, config: CrossfadeConfig): CrossfadeState {
        return if (config.backgroundPlayEnabled && config.crossfadeEnabled) {
            CrossfadeState(
                phase = CrossfadePhase.FADING_IN,
                sourceUrl = newUrl,
                currentVolume = fadeInGain(0.05f),
                handoffProgress = 0.05f
            )
        } else {
            reset(reason = "disabled")
        }
    }

    /** Fallback when network stalls or handoff fails: restore full volume with no silence loop. */
    fun onHandoffFailureOrTimeout(current: CrossfadeState): CrossfadeState {
        return CrossfadeState(
            phase = CrossfadePhase.FALLBACK_WAIT,
            sourceUrl = current.sourceUrl,
            currentVolume = 1f,
            handoffProgress = 0f,
            activeCancelReason = "handoff_fallback"
        )
    }

    /** Immediate cancel/reset for skip, seek, pause, manual nav, tab close, or toggle off. */
    fun reset(reason: String = "manual"): CrossfadeState {
        return CrossfadeState(
            phase = CrossfadePhase.CANCELLED,
            currentVolume = 1f,
            handoffProgress = 0f,
            activeCancelReason = reason
        )
    }
}
