package com.example.core

/**
 * Pure Kotlin state machine and quality selection policies for smooth, resilient
 * audio playback, focus transitions (loss, transient, duck, gain), route changes,
 * and bounded single-shot recovery.
 */
enum class AudioFocusSignal {
    GAIN,
    LOSS,
    LOSS_TRANSIENT,
    LOSS_TRANSIENT_CAN_DUCK
}

enum class AudioFocusActionType {
    NONE,
    PAUSE,
    RESUME,
    DUCK,
    UNDUCK
}

data class AudioFocusDecision(
    val action: AudioFocusActionType,
    val volumeFactor: Float,
    val hasFocus: Boolean,
    val isDucked: Boolean,
    val resumeOnGain: Boolean
)

/**
 * Deterministic focus state machine.
 * - LOSS: pause and do NOT auto-resume on a later GAIN.
 * - LOSS_TRANSIENT: pause and remember [resumeOnGain] = wasPlaying (e.g. phone call).
 * - LOSS_TRANSIENT_CAN_DUCK: lower volume to [DUCK_VOLUME_FACTOR] and keep playing.
 * - GAIN: restore volume to 1.0f if ducked; resume ONLY if [resumeOnGain] was true.
 */
class AudioSessionStateMachine {
    companion object {
        const val FULL_VOLUME_FACTOR = 1.0f
        const val DUCK_VOLUME_FACTOR = 0.22f
    }

    var hasFocus: Boolean = false
        private set
    var isDucked: Boolean = false
        private set
    var resumeOnGain: Boolean = false
        private set

    fun onFocusRequested(granted: Boolean) {
        hasFocus = granted
        if (granted) {
            isDucked = false
        }
    }

    /** Marks that Android granted delayed audio focus so playback resumes once GAIN arrives. */
    fun onFocusDelayed(shouldResumeWhenGranted: Boolean) {
        hasFocus = false
        isDucked = false
        if (shouldResumeWhenGranted) {
            resumeOnGain = true
        }
    }

    fun onFocusAbandoned() {
        hasFocus = false
        isDucked = false
        resumeOnGain = false
    }

    fun onFocusChange(signal: AudioFocusSignal, isCurrentlyPlaying: Boolean): AudioFocusDecision {
        return when (signal) {
            AudioFocusSignal.LOSS -> {
                hasFocus = false
                isDucked = false
                resumeOnGain = false
                AudioFocusDecision(
                    action = if (isCurrentlyPlaying) AudioFocusActionType.PAUSE else AudioFocusActionType.NONE,
                    volumeFactor = FULL_VOLUME_FACTOR,
                    hasFocus = false,
                    isDucked = false,
                    resumeOnGain = false
                )
            }
            AudioFocusSignal.LOSS_TRANSIENT -> {
                hasFocus = false
                isDucked = false
                val shouldResumeLater = isCurrentlyPlaying || resumeOnGain
                resumeOnGain = shouldResumeLater
                AudioFocusDecision(
                    action = if (isCurrentlyPlaying) AudioFocusActionType.PAUSE else AudioFocusActionType.NONE,
                    volumeFactor = FULL_VOLUME_FACTOR,
                    hasFocus = false,
                    isDucked = false,
                    resumeOnGain = shouldResumeLater
                )
            }
            AudioFocusSignal.LOSS_TRANSIENT_CAN_DUCK -> {
                isDucked = true
                AudioFocusDecision(
                    action = AudioFocusActionType.DUCK,
                    volumeFactor = DUCK_VOLUME_FACTOR,
                    hasFocus = hasFocus,
                    isDucked = true,
                    resumeOnGain = resumeOnGain
                )
            }
            AudioFocusSignal.GAIN -> {
                val shouldResume = resumeOnGain
                val wasDucked = isDucked
                hasFocus = true
                isDucked = false
                resumeOnGain = false
                val action = when {
                    shouldResume -> AudioFocusActionType.RESUME
                    wasDucked -> AudioFocusActionType.UNDUCK
                    else -> AudioFocusActionType.NONE
                }
                AudioFocusDecision(
                    action = action,
                    volumeFactor = FULL_VOLUME_FACTOR,
                    hasFocus = true,
                    isDucked = false,
                    resumeOnGain = false
                )
            }
        }
    }
}

enum class AudioHealthStatus {
    HEALTHY,
    RECOVERING,
    FAILED
}

data class AudioOutputHealth(
    val status: AudioHealthStatus = AudioHealthStatus.HEALTHY,
    val attemptsUsed: Int = 0,
    val lastReason: String = "",
    val resumePositionMs: Long = 0L
)

/**
 * Bounds automatic audio recovery to a single attempt per playback session so a
 * broken device output or dead stream never loops infinitely.
 */
class AudioRecoveryPolicy(
    private val maxAttempts: Int = MAX_RECOVERY_ATTEMPTS
) {
    companion object {
        const val MAX_RECOVERY_ATTEMPTS = 1
    }

    var state: AudioOutputHealth = AudioOutputHealth()
        private set

    fun resetForNewPlayback() {
        state = AudioOutputHealth()
    }

    /**
     * Requests a recovery attempt on failure. Returns true if the caller should execute
     * one bounded recovery preserving [positionMs], or false if the retry budget is
     * exhausted (state transitions to [AudioHealthStatus.FAILED]).
     */
    fun onOutputFailure(reason: String, positionMs: Long): Boolean {
        val cleanReason = reason.trim().ifBlank { "Audio output failed" }
        val safePos = positionMs.coerceAtLeast(0L)
        if (state.attemptsUsed < maxAttempts) {
            state = AudioOutputHealth(
                status = AudioHealthStatus.RECOVERING,
                attemptsUsed = state.attemptsUsed + 1,
                lastReason = cleanReason,
                resumePositionMs = safePos
            )
            return true
        }
        state = AudioOutputHealth(
            status = AudioHealthStatus.FAILED,
            attemptsUsed = state.attemptsUsed,
            lastReason = cleanReason,
            resumePositionMs = safePos
        )
        return false
    }

    fun onRecovered() {
        state = AudioOutputHealth(
            status = AudioHealthStatus.HEALTHY,
            attemptsUsed = state.attemptsUsed,
            lastReason = "",
            resumePositionMs = 0L
        )
    }
}

/** Descriptor for choosing the best available audio stream without downgrading quality. */
data class AudioTrackCandidate(
    val id: String,
    val codec: String,
    val bitrateKbps: Int,
    val channels: Int = 2,
    val sampleRateHz: Int = 48_000,
    val language: String = ""
)

object AudioQualitySelector {
    private val LOSSLESS_CODECS = setOf("flac", "alac", "pcm", "wav", "ape", "wv")
    private val MODERN_CODECS = setOf("opus", "ec-3", "eac3", "ac-4", "aac", "mp4a")

    /**
     * Selects the highest-quality track matching [preferredLanguage] (falling back to all
     * tracks if none match the language). Prefers lossless codecs when available, then
     * highest bitrate, channel count, and sample rate.
     */
    fun selectBestTrack(
        candidates: List<AudioTrackCandidate>,
        preferredLanguage: String = ""
    ): AudioTrackCandidate? {
        if (candidates.isEmpty()) return null
        val normLang = preferredLanguage.trim().lowercase()
        val langPool = if (normLang.isNotBlank()) {
            candidates.filter { it.language.trim().lowercase().startsWith(normLang) }
                .ifEmpty { candidates }
        } else {
            candidates
        }
        return langPool.maxWithOrNull(
            compareBy<AudioTrackCandidate>(
                { codecRank(it.codec) },
                { it.bitrateKbps },
                { it.channels },
                { it.sampleRateHz }
            )
        )
    }

    /** True only when at least one post-processing effect is explicitly enabled. */
    fun shouldAttachEffects(
        eqEnabled: Boolean,
        loudnessEnabled: Boolean
    ): Boolean = eqEnabled || loudnessEnabled

    private fun codecRank(rawCodec: String): Int {
        val c = rawCodec.trim().lowercase()
        return when {
            c in LOSSLESS_CODECS -> 3
            c.startsWith("opus") || c in MODERN_CODECS -> 2
            else -> 1
        }
    }
}
