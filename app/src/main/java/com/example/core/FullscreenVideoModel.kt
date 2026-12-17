package com.example.core

import org.json.JSONObject
import java.util.Locale
import kotlin.math.max

data class VideoQualityOption(
    val id: String,
    val label: String,
    val height: Int,
    val isAuto: Boolean = false
)

enum class FullscreenControlType {
    PLAY_PAUSE,
    SEEK_BAR,
    DOUBLE_TAP_SEEK,
    BRIGHTNESS_VOLUME_SWIPE,
    SPEED,
    QUALITY,
    PREVIOUS,
    NEXT,
    LOCK,
    EXIT_FULLSCREEN
}

/**
 * Real-time capability and playback state for the active fullscreen video.
 * Every control is enabled only when the site and player actually expose support;
 * unsupported controls are skipped cleanly and quality entries are never fabricated.
 */
data class FullscreenVideoState(
    val tabId: String = "",
    val pageUrl: String = "",
    val title: String = "",
    val hasActiveVideo: Boolean = false,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val isLive: Boolean = false,
    val currentTimeSec: Double = 0.0,
    val durationSec: Double = 0.0,
    val bufferedEndSec: Double = 0.0,
    val canSeek: Boolean = false,
    val canChangeSpeed: Boolean = false,
    val playbackRate: Float = 1.0f,
    val qualities: List<VideoQualityOption> = emptyList(),
    val activeQualityId: String = "",
    val adaptiveQualityNote: String = "",
    val hasNext: Boolean = false,
    val hasPrevious: Boolean = false,
    val isControlsLocked: Boolean = false,
    val isYoutubeHost: Boolean = false,
    val updatedAtMs: Long = 0L
) {
    val showNativeOverlay: Boolean
        get() = !isYoutubeHost && hasActiveVideo

    val showSeekBar: Boolean
        get() = canSeek && !isLive && durationSec.isFinite() && durationSec > 0.0

    val showDoubleTapSeek: Boolean
        get() = showSeekBar

    val showSpeedControl: Boolean
        get() = canChangeSpeed && !isLive

    val showQualityControl: Boolean
        get() = qualities.isNotEmpty()

    val showNextControl: Boolean
        get() = hasNext

    val showPreviousControl: Boolean
        get() = hasPrevious

    fun visibleControls(): Set<FullscreenControlType> {
        if (!hasActiveVideo) return setOf(FullscreenControlType.EXIT_FULLSCREEN)
        if (isControlsLocked) return setOf(FullscreenControlType.LOCK)
        val out = linkedSetOf(
            FullscreenControlType.PLAY_PAUSE,
            FullscreenControlType.BRIGHTNESS_VOLUME_SWIPE,
            FullscreenControlType.LOCK,
            FullscreenControlType.EXIT_FULLSCREEN
        )
        if (showSeekBar) {
            out.add(FullscreenControlType.SEEK_BAR)
            out.add(FullscreenControlType.DOUBLE_TAP_SEEK)
        }
        if (showSpeedControl) {
            out.add(FullscreenControlType.SPEED)
        }
        if (showQualityControl) {
            out.add(FullscreenControlType.QUALITY)
        }
        if (showPreviousControl) {
            out.add(FullscreenControlType.PREVIOUS)
        }
        if (showNextControl) {
            out.add(FullscreenControlType.NEXT)
        }
        return out
    }

    companion object {
        val SUPPORTED_SPEEDS: List<Float> = listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f)

        fun formatTimestamp(seconds: Double): String {
            if (!seconds.isFinite() || seconds < 0.0) return "0:00"
            val total = max(0L, seconds.toLong())
            val hours = total / 3600L
            val minutes = (total % 3600L) / 60L
            val secs = total % 60L
            return if (hours > 0L) {
                String.format(Locale.US, "%d:%02d:%02d", hours, minutes, secs)
            } else {
                String.format(Locale.US, "%d:%02d", minutes, secs)
            }
        }

        fun formatSpeed(rate: Float): String {
            val rounded = (rate * 100f).toInt()
            return when (rounded) {
                100 -> "1x"
                50 -> "0.5x"
                75 -> "0.75x"
                125 -> "1.25x"
                150 -> "1.5x"
                200 -> "2x"
                else -> String.format(Locale.US, "%.2gx", rate)
            }
        }

        /**
         * Parses a video_state message from the luma_helper content script.
         * Never fabricates quality entries; keeps only real entries reported by the site player.
         */
        fun fromBridgeJson(
            json: JSONObject,
            tabId: String,
            fallbackTitle: String,
            previous: FullscreenVideoState
        ): FullscreenVideoState {
            val pageUrl = json.optString("pageUrl", previous.pageUrl)
            val isYoutube = GoogleDomainPolicy.isYoutubeHost(pageUrl)
            val hasVideo = json.optBoolean("hasVideo", false)
            if (!hasVideo) {
                return previous.copy(
                    tabId = tabId,
                    pageUrl = pageUrl,
                    hasActiveVideo = false,
                    isYoutubeHost = isYoutube,
                    updatedAtMs = System.currentTimeMillis()
                )
            }

            val duration = json.optDouble("duration", -1.0)
            val finiteDuration = if (duration.isFinite() && duration > 0.0) duration else 0.0
            val currentTime = json.optDouble("currentTime", 0.0).let {
                if (it.isFinite() && it >= 0.0) it else 0.0
            }
            val bufferedEnd = json.optDouble("bufferedEnd", 0.0).let {
                if (it.isFinite() && it >= 0.0) it else 0.0
            }
            val isLive = json.optBoolean("isLive", false) || finiteDuration <= 0.0
            val canSeek = json.optBoolean("canSeek", false) && !isLive && finiteDuration > 0.0
            val canChangeSpeed = json.optBoolean("canChangeRate", false) && !isLive
            val rate = json.optDouble("playbackRate", 1.0).toFloat().coerceIn(0.25f, 3.0f)

            val parsedQualities = mutableListOf<VideoQualityOption>()
            val qArr = json.optJSONArray("qualities")
            if (qArr != null) {
                val seenIds = HashSet<String>()
                for (i in 0 until qArr.length()) {
                    val item = qArr.optJSONObject(i) ?: continue
                    val id = item.optString("id", "").trim()
                    val label = item.optString("label", "").trim()
                    if (id.isEmpty() || label.isEmpty() || !seenIds.add(id)) continue
                    parsedQualities.add(
                        VideoQualityOption(
                            id = id,
                            label = label,
                            height = item.optInt("height", 0),
                            isAuto = item.optBoolean("isAuto", false)
                        )
                    )
                }
            }

            val activeQualityId = json.optString("activeQualityId", "")
            val title = json.optString("title", "").trim().ifBlank { fallbackTitle }
            val hasNext = json.optBoolean("hasNext", previous.hasNext)
            val hasPrev = json.optBoolean("hasPrevious", previous.hasPrevious)

            return previous.copy(
                tabId = tabId,
                pageUrl = pageUrl,
                title = title,
                hasActiveVideo = true,
                isPlaying = !json.optBoolean("paused", true),
                isBuffering = json.optBoolean("buffering", false),
                isLive = isLive,
                currentTimeSec = currentTime,
                durationSec = finiteDuration,
                bufferedEndSec = bufferedEnd.coerceAtMost(
                    if (finiteDuration > 0.0) finiteDuration else bufferedEnd
                ),
                canSeek = canSeek,
                canChangeSpeed = canChangeSpeed,
                playbackRate = rate,
                qualities = parsedQualities,
                activeQualityId = activeQualityId,
                adaptiveQualityNote = json.optString("adaptiveNote", ""),
                hasNext = hasNext,
                hasPrevious = hasPrev,
                isYoutubeHost = isYoutube,
                updatedAtMs = System.currentTimeMillis()
            )
        }
    }
}
