package com.example.core

import java.util.Locale

data class VideoRendition(
    val id: String,
    val label: String,
    val width: Int = 0,
    val height: Int = 0,
    val bitrateBps: Long = 0L,
    val fps: Float = 0f,
    val isHdr: Boolean = false
)

data class AudioRendition(
    val id: String,
    val label: String,
    val bitrateBps: Long = 0L,
    val channels: Int = 2,
    val sampleRateHz: Int = 48_000,
    val codec: String = "",
    val language: String = "",
    val isDefault: Boolean = false
)

data class AdaptivePlaybackTelemetry(
    val currentRenditionId: String,
    val manualSelectedId: String? = null,
    val stallsInWindow: Int = 0,
    val dropRatio: Double = 0.0,
    val bufferedAheadSec: Double = 0.0,
    val healthyElapsedMs: Long = 0L,
    val steppedDownByAdaptive: Boolean = false
)

enum class AdaptiveQualityAction {
    HOLD,
    CLIMB_UP,
    STEP_DOWN,
    EMERGENCY_STEP_DOWN
}

data class AdaptiveQualityDecision(
    val action: AdaptiveQualityAction,
    val targetRenditionId: String?,
    val note: String = ""
)

/**
 * Pure policy for maximum audio and video rendition ranking and adaptive climb/step-down decisions.
 * Never artificially caps resolution, bitrate, sample rate, or audio channel count.
 */
object MediaQualityPolicy {

    const val CLIMB_HEALTHY_MS = 4_000L
    const val CLIMB_MIN_BUFFER_SEC = 4.5
    const val CLIMB_MAX_DROP_RATIO = 0.025
    const val STEP_DOWN_STALL_COUNT = 2
    const val STEP_DOWN_DROP_RATIO = 0.12
    const val MANUAL_EMERGENCY_STALL_COUNT = 4
    const val MANUAL_EMERGENCY_DROP_RATIO = 0.25

    fun codecAudioScore(codec: String): Int {
        val c = codec.trim().lowercase(Locale.US)
        return when {
            c.contains("flac") || c.contains("alac") || c.contains("pcm") -> 100
            c.contains("opus") -> 90
            c.contains("ec-3") || c.contains("eac3") || c.contains("ac-3") || c.contains("ac3") -> 85
            c.contains("mp4a.40.2") || c.contains("aac") -> 80
            c.contains("mp4a.40.5") || c.contains("he-aac") -> 65
            c.contains("vorbis") -> 60
            c.contains("mp3") -> 50
            else -> 40
        }
    }

    /**
     * Ranks audio tracks to prefer full stereo/multichannel, maximum sample rate, maximum bitrate,
     * and transparent audio codecs while respecting the user's current language when present.
     */
    fun selectBestAudioRendition(
        tracks: List<AudioRendition>,
        preferredLanguage: String = ""
    ): AudioRendition? {
        if (tracks.isEmpty()) return null
        val normalizedLang = preferredLanguage.trim().lowercase(Locale.US).substringBefore('-')
        val candidates = if (normalizedLang.isNotEmpty()) {
            tracks.filter {
                it.language.trim().lowercase(Locale.US).substringBefore('-') == normalizedLang
            }.ifEmpty { tracks }
        } else {
            val defaultLang = tracks.firstOrNull { it.isDefault }?.language
                ?.trim()?.lowercase(Locale.US)?.substringBefore('-').orEmpty()
            if (defaultLang.isNotEmpty()) {
                tracks.filter {
                    it.language.trim().lowercase(Locale.US).substringBefore('-') == defaultLang
                }.ifEmpty { tracks }
            } else {
                tracks
            }
        }
        return candidates.maxWithOrNull(
            compareBy<AudioRendition>(
                { if (it.channels >= 2) 1 else 0 },
                { it.channels.coerceAtLeast(1) },
                { it.sampleRateHz.coerceAtLeast(0) },
                { it.bitrateBps.coerceAtLeast(0L) },
                { codecAudioScore(it.codec) }
            )
        )
    }

    /**
     * Ranks video renditions from highest quality to lowest quality (resolution, bitrate, fps, HDR).
     * Never drops renditions due to artificial bandwidth caps.
     */
    fun rankVideoRenditionsDescending(tracks: List<VideoRendition>): List<VideoRendition> {
        return tracks.sortedWith(
            compareByDescending<VideoRendition> { it.height.coerceAtLeast(0) }
                .thenByDescending { it.bitrateBps.coerceAtLeast(0L) }
                .thenByDescending { it.fps }
                .thenByDescending { if (it.isHdr) 1 else 0 }
                .thenByDescending { it.width.coerceAtLeast(0) }
        )
    }

    fun selectHighestVideoRendition(tracks: List<VideoRendition>): VideoRendition? {
        return rankVideoRenditionsDescending(tracks).firstOrNull()
    }

    /**
     * Adaptive quality controller:
     * - Actively climbs up toward maximum sustainable quality when playback is smooth.
     * - Steps down one rung only on real stall/frame-drop risk.
     * - Respects manual user selection unless severe repeated stalls threaten playback.
     */
    fun evaluateAdaptiveStep(
        tracks: List<VideoRendition>,
        telemetry: AdaptivePlaybackTelemetry
    ): AdaptiveQualityDecision {
        val ranked = rankVideoRenditionsDescending(tracks)
        if (ranked.size <= 1) {
            return AdaptiveQualityDecision(AdaptiveQualityAction.HOLD, null)
        }
        val currentIdx = ranked.indexOfFirst { it.id == telemetry.currentRenditionId }
        if (currentIdx < 0) {
            // Unknown active rendition: immediately target the maximum rendition unless locked.
            val target = telemetry.manualSelectedId?.takeIf { id -> ranked.any { it.id == id } }
                ?: ranked.first().id
            return AdaptiveQualityDecision(
                action = AdaptiveQualityAction.CLIMB_UP,
                targetRenditionId = target,
                note = "Selecting highest quality"
            )
        }

        val hasManualLock = !telemetry.manualSelectedId.isNullOrBlank()
        if (hasManualLock) {
            val severeStall = telemetry.stallsInWindow >= MANUAL_EMERGENCY_STALL_COUNT ||
                (telemetry.stallsInWindow >= 2 && telemetry.dropRatio >= MANUAL_EMERGENCY_DROP_RATIO)
            if (severeStall && currentIdx < ranked.lastIndex) {
                val lower = ranked[currentIdx + 1]
                return AdaptiveQualityDecision(
                    action = AdaptiveQualityAction.EMERGENCY_STEP_DOWN,
                    targetRenditionId = lower.id,
                    note = "Adjusted to ${lower.label} to prevent stall"
                )
            }
            return AdaptiveQualityDecision(AdaptiveQualityAction.HOLD, null)
        }

        val underStress = telemetry.stallsInWindow >= STEP_DOWN_STALL_COUNT ||
            telemetry.dropRatio >= STEP_DOWN_DROP_RATIO ||
            (telemetry.stallsInWindow >= 1 && telemetry.bufferedAheadSec < 1.2)
        if (underStress && currentIdx < ranked.lastIndex) {
            val lower = ranked[currentIdx + 1]
            return AdaptiveQualityDecision(
                action = AdaptiveQualityAction.STEP_DOWN,
                targetRenditionId = lower.id,
                note = "Stepped to ${lower.label} for smooth playback"
            )
        }

        val isHealthy = telemetry.stallsInWindow == 0 &&
            telemetry.dropRatio <= CLIMB_MAX_DROP_RATIO &&
            telemetry.bufferedAheadSec >= CLIMB_MIN_BUFFER_SEC &&
            telemetry.healthyElapsedMs >= CLIMB_HEALTHY_MS
        if (isHealthy && currentIdx > 0) {
            val higher = ranked[currentIdx - 1]
            return AdaptiveQualityDecision(
                action = AdaptiveQualityAction.CLIMB_UP,
                targetRenditionId = higher.id,
                note = "Upgraded to ${higher.label}"
            )
        }

        return AdaptiveQualityDecision(AdaptiveQualityAction.HOLD, null)
    }
}
