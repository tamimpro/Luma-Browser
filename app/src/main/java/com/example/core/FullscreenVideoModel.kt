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
    val tabUrl: String = "",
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
    val seekPendingUntilMs: Long = 0L,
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

    fun isTargetBuffered(targetSec: Double): Boolean {
        if (!targetSec.isFinite() || targetSec < 0.0) return false
        return bufferedEndSec > 0.0 && targetSec <= bufferedEndSec - 0.1
    }

    fun shouldShowBufferingSpinner(nowMs: Long = System.currentTimeMillis()): Boolean {
        if (!isBuffering) return false
        if (seekPendingUntilMs > nowMs && isTargetBuffered(currentTimeSec)) return false
        return true
    }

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

        fun isSeekCapable(
            durationSec: Double,
            isLive: Boolean,
            seekStartSec: Double = 0.0,
            seekEndSec: Double = durationSec
        ): Boolean {
            if (isLive) return false
            if (!durationSec.isFinite() || durationSec <= 0.0) return false
            if (!seekStartSec.isFinite() || !seekEndSec.isFinite()) return false
            return (seekEndSec - seekStartSec) > 0.5
        }

        fun clampSeekTarget(
            targetSec: Double,
            seekStartSec: Double = 0.0,
            seekEndSec: Double
        ): Double {
            if (!seekStartSec.isFinite() || !seekEndSec.isFinite() || seekEndSec <= seekStartSec) {
                return 0.0
            }
            if (!targetSec.isFinite()) return seekStartSec.coerceAtLeast(0.0)
            val lo = seekStartSec.coerceAtLeast(0.0)
            val hi = seekEndSec.coerceAtLeast(lo)
            return targetSec.coerceIn(lo, hi)
        }

        fun accumulateDoubleTapSeek(
            currentSide: Int,
            currentBurstSec: Int,
            tapSide: Int,
            stepSec: Int = 10
        ): Pair<Int, Int> {
            val normSide = if (tapSide < 0) -1 else 1
            val safeStep = stepSec.coerceAtLeast(1)
            val nextBurst = if (currentSide == normSide) currentBurstSec.coerceAtLeast(0) + safeStep else safeStep
            return normSide to nextBurst
        }

        /**
         * Parses a video_state message from the luma_helper content script (main frame or embedded iframe).
         * Never fabricates quality entries; keeps only real entries reported by the site player.
         * Converges honestly on real player time when seekConfirmed fires or pending seek window expires.
         */
        fun fromBridgeJson(
            json: JSONObject,
            tabId: String,
            fallbackTitle: String,
            previous: FullscreenVideoState,
            activeTabUrl: String = previous.tabUrl
        ): FullscreenVideoState {
            val nowMs = System.currentTimeMillis()
            val pageUrl = json.optString("pageUrl", previous.pageUrl)
            val resolvedTabUrl = json.optString("tabUrl", "").ifBlank { activeTabUrl }.ifBlank { pageUrl }
            val isYoutube = GoogleDomainPolicy.isYoutubeHost(resolvedTabUrl) ||
                GoogleDomainPolicy.isYoutubeHost(pageUrl)
            val hasVideo = json.optBoolean("hasVideo", false)
            if (!hasVideo) {
                // Do not let an empty sub-frame overwrite an active fullscreen video from another frame
                if (previous.hasActiveVideo && previous.tabId == tabId && pageUrl != previous.pageUrl) {
                    return previous
                }
                return previous.copy(
                    tabId = tabId,
                    pageUrl = pageUrl,
                    tabUrl = resolvedTabUrl,
                    hasActiveVideo = false,
                    isYoutubeHost = isYoutube,
                    seekPendingUntilMs = 0L,
                    updatedAtMs = nowMs
                )
            }

            val duration = json.optDouble("duration", -1.0)
            val finiteDuration = if (duration.isFinite() && duration > 0.0) duration else 0.0
            val reportedCurrentTime = json.optDouble("currentTime", 0.0).let {
                if (it.isFinite() && it >= 0.0) it else 0.0
            }
            val bufferedEnd = json.optDouble("bufferedEnd", 0.0).let {
                if (it.isFinite() && it >= 0.0) it else 0.0
            }
            val isLive = json.optBoolean("isLive", false) || finiteDuration <= 0.0
            val canSeek = json.optBoolean("canSeek", false) && !isLive && finiteDuration > 0.0
            val canChangeSpeed = json.optBoolean("canChangeRate", false) && !isLive
            val rate = json.optDouble("playbackRate", 1.0).toFloat().coerceIn(0.25f, 3.0f)
            val seekConfirmed = json.optBoolean("seekConfirmed", false)

            // Hold optimistic position briefly while seeked is in flight, then converge honestly to real time.
            val holdPending = !seekConfirmed &&
                previous.seekPendingUntilMs > nowMs &&
                previous.tabId == tabId &&
                kotlin.math.abs(reportedCurrentTime - previous.currentTimeSec) > 1.25
            val effectiveCurrentTime = if (holdPending) previous.currentTimeSec else reportedCurrentTime
            val nextSeekPendingUntil = if (seekConfirmed || !holdPending) 0L else previous.seekPendingUntilMs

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
                tabUrl = resolvedTabUrl,
                title = title,
                hasActiveVideo = true,
                isPlaying = !json.optBoolean("paused", true),
                isBuffering = json.optBoolean("buffering", false),
                isLive = isLive,
                currentTimeSec = effectiveCurrentTime,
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
                seekPendingUntilMs = nextSeekPendingUntil,
                updatedAtMs = nowMs
            )
        }
    }
}

enum class FullscreenOverlayPlacement {
    /** Do not draw any browser overlay in fullscreen (e.g., YouTube provides its own complete controls). */
    HIDDEN,
    /** Draw the full auto-hiding native fullscreen video controls overlay with safe cutout margins. */
    NATIVE_CONTROLS,
    /** Draw a compact, safe-margin exit pill at TopCenter (never TopEnd/BottomEnd) when no video metadata is active. */
    GENERIC_FALLBACK_TOP_CENTER
}

data class FullscreenOverlaySafeMargins(
    val horizontalDp: Int,
    val topDp: Int,
    val bottomDp: Int
)

/**
 * Pure policy deciding whether and where browser fullscreen chrome may appear so it never
 * overlaps YouTube's autoplay/CC/settings/fullscreen cluster or generic site player controls
 * in portrait or landscape, including notch/cutout displays.
 */
object FullscreenOverlayPolicy {

    fun isYoutubeFullscreenContext(activeTabUrl: String, videoState: FullscreenVideoState): Boolean {
        return videoState.isYoutubeHost ||
            GoogleDomainPolicy.isYoutubeHost(activeTabUrl) ||
            GoogleDomainPolicy.isYoutubeHost(videoState.tabUrl) ||
            GoogleDomainPolicy.isYoutubeHost(videoState.pageUrl)
    }

    fun resolvePlacement(
        isFullscreen: Boolean,
        isInPip: Boolean,
        activeTabUrl: String,
        videoState: FullscreenVideoState,
        enhancedVideoPlayerEnabled: Boolean = false
    ): FullscreenOverlayPlacement {
        if (!isFullscreen || isInPip) return FullscreenOverlayPlacement.HIDDEN
        if (isYoutubeFullscreenContext(activeTabUrl, videoState)) {
            return FullscreenOverlayPlacement.HIDDEN
        }
        // Website player is default: never replace the site's own controls unless user explicitly enables it.
        if (!enhancedVideoPlayerEnabled) {
            return if (videoState.hasActiveVideo) {
                FullscreenOverlayPlacement.HIDDEN
            } else {
                FullscreenOverlayPlacement.GENERIC_FALLBACK_TOP_CENTER
            }
        }
        return if (videoState.showNativeOverlay) {
            FullscreenOverlayPlacement.NATIVE_CONTROLS
        } else {
            FullscreenOverlayPlacement.GENERIC_FALLBACK_TOP_CENTER
        }
    }

    fun safeMargins(
        isLandscape: Boolean,
        hasDisplayCutout: Boolean
    ): FullscreenOverlaySafeMargins {
        val horizontal = when {
            isLandscape && hasDisplayCutout -> 28
            isLandscape -> 24
            else -> 16
        }
        val top = if (hasDisplayCutout) 14 else 10
        val bottom = if (isLandscape) 12 else 14
        return FullscreenOverlaySafeMargins(
            horizontalDp = horizontal,
            topDp = top,
            bottomDp = bottom
        )
    }
}

