package com.example.core

import java.net.URI
import java.util.Locale

/**
 * Result of deciding whether to restore playback position and state after a
 * YouTube Music Song/Video (audio/video) switch.
 */
data class AvSwitchRestoreDecision(
    val shouldSeek: Boolean,
    val targetPositionSec: Double,
    val desiredPlaying: Boolean,
    val shouldClearSnapshot: Boolean
)

/**
 * Pure Kotlin policies for YouTube Music player tabs (Up next, Lyrics, Comments, Related)
 * and Song/Video (Audio/Video) switch continuity in both browser tabs and standalone shortcuts.
 */
object YouTubeMusicPolicy {
    const val HOST_YOUTUBE_MUSIC = "music.youtube.com"
    const val AV_SWITCH_WINDOW_MS = 10_000L
    const val AV_SWITCH_RESET_THRESHOLD_SEC = 1.5
    const val AV_SWITCH_MIN_SAVED_SEC = 3.0
    const val AV_SWITCH_TRANSITION_MS = 3_500L

    private val protectedApiPathRegex = Regex(
        """^(?:/youtubei/v1/(?:next|browse|player|guide|get_queue|updated_metadata|feedback)(?:$|[/?#])|/youtubei/v1/(?:music|comment|like|playlist|account)/)""",
        RegexOption.IGNORE_CASE
    )
    private val adPathOrQueryRegex = Regex(
        """(/youtubei/v1/player/ad_break|/pagead/|/api/stats/ads|/ptracking|/pcs/activeview|/get_midroll_info|[?&](?:adformat|oad|ad_type|ad_break)=)""",
        RegexOption.IGNORE_CASE
    )

    fun extractHost(urlOrHost: String): String {
        val trimmed = urlOrHost.trim().lowercase(Locale.ROOT)
        if (trimmed.isEmpty()) return ""
        return if (trimmed.contains("://")) {
            runCatching { URI(trimmed).host?.lowercase(Locale.ROOT)?.trimEnd('.') }.getOrNull().orEmpty()
        } else {
            trimmed.substringBefore('/').substringBefore(':').substringBefore('?').trimEnd('.')
        }
    }

    fun isYouTubeMusicUrl(urlOrHost: String): Boolean {
        val host = extractHost(urlOrHost)
        return host == HOST_YOUTUBE_MUSIC
    }

    /**
     * YouTube Music exposes full player tabs (Up next, Lyrics, Comments, Related) and
     * the Song/Video toggle on desktop-class UA. Keep explicit per-site user overrides
     * first, enable desktop UA strictly on music.youtube.com, and leave all other sites
     * (including m.youtube.com / www.youtube.com) untouched.
     */
    fun shouldUseDesktopModeForYouTubeMusic(
        urlOrHost: String,
        tabDesktopMode: Boolean,
        siteRuleDesktopOverride: Boolean? = null
    ): Boolean {
        if (siteRuleDesktopOverride != null) return siteRuleDesktopOverride
        if (isYouTubeMusicUrl(urlOrHost)) return true
        return tabDesktopMode
    }

    /**
     * Protects core music.youtube.com API requests needed for Lyrics, Related, Up next,
     * Comments, and Song/Video switching from accidental filtering by broad or refreshed
     * filter lists, while never protecting ad endpoints or ad query markers.
     */
    fun isProtectedYouTubeMusicApiPath(url: String): Boolean {
        val trimmed = url.trim()
        if (trimmed.isEmpty()) return false
        if (!isYouTubeMusicUrl(trimmed)) return false
        val lower = trimmed.lowercase(Locale.ROOT)
        if (adPathOrQueryRegex.containsMatchIn(lower)) return false
        val path = runCatching { URI(trimmed).rawPath.orEmpty() }.getOrDefault("")
        if (path.isEmpty()) return false
        return protectedApiPathRegex.containsMatchIn(path)
    }

    /**
     * Decides how to handle a new stream event right after the user toggles Song <-> Video.
     * - Ignores unavailable/disabled switches and expired snapshots.
     * - Leaves YouTube Music alone if it already preserved the playback position.
     * - Restores the saved position if YouTube Music unexpectedly reset near 0s.
     */
    fun resolveAvSwitchRestoreTarget(
        savedPosSec: Double,
        newPosSec: Double,
        wasPlaying: Boolean,
        switchAgeMs: Long,
        switchAvailable: Boolean = true,
        newDurationSec: Double = Double.NaN
    ): AvSwitchRestoreDecision {
        if (!switchAvailable) {
            return AvSwitchRestoreDecision(
                shouldSeek = false,
                targetPositionSec = newPosSec.coerceAtLeast(0.0),
                desiredPlaying = wasPlaying,
                shouldClearSnapshot = true
            )
        }
        if (switchAgeMs < 0L || switchAgeMs > AV_SWITCH_WINDOW_MS) {
            return AvSwitchRestoreDecision(
                shouldSeek = false,
                targetPositionSec = newPosSec.coerceAtLeast(0.0),
                desiredPlaying = wasPlaying,
                shouldClearSnapshot = true
            )
        }
        if (!savedPosSec.isFinite() || savedPosSec <= AV_SWITCH_MIN_SAVED_SEC) {
            return AvSwitchRestoreDecision(
                shouldSeek = false,
                targetPositionSec = newPosSec.coerceAtLeast(0.0),
                desiredPlaying = wasPlaying,
                shouldClearSnapshot = true
            )
        }
        val safeNewPos = if (newPosSec.isFinite() && newPosSec >= 0.0) newPosSec else 0.0
        if (safeNewPos >= AV_SWITCH_RESET_THRESHOLD_SEC) {
            // YouTube Music already preserved playback position across the switch.
            return AvSwitchRestoreDecision(
                shouldSeek = false,
                targetPositionSec = safeNewPos,
                desiredPlaying = wasPlaying,
                shouldClearSnapshot = true
            )
        }
        val clampedTarget = if (newDurationSec.isFinite() && newDurationSec > 1.0) {
            savedPosSec.coerceIn(0.0, (newDurationSec - 0.5).coerceAtLeast(0.0))
        } else {
            savedPosSec.coerceAtLeast(0.0)
        }
        return AvSwitchRestoreDecision(
            shouldSeek = true,
            targetPositionSec = clampedTarget,
            desiredPlaying = wasPlaying,
            shouldClearSnapshot = true
        )
    }

    const val YTM_MAX_AD_DURATION_SEC = 120.0
    const val YT_MAX_AD_DURATION_SEC = 180.0

    data class YtMusicAdDecision(
        val isConfirmedAd: Boolean,
        val shouldMuteAndFastForward: Boolean,
        val shouldSeekToEnd: Boolean,
        val shouldAdvanceQueue: Boolean,
        val shouldRestoreMainSong: Boolean
    )

    /**
     * Guards mid-song ads on music.youtube.com so:
     * - A stale .ad-showing class on a short song (<= 180s) never triggers 16x speed or mute.
     * - Ad handling on YouTube Music never seeks to end or advances to the next track.
     * - Returning to the main song always restores muted state and playback rate.
     */
    fun evaluateYtMusicAdPlayback(
        isMusicYoutubeHost: Boolean,
        hasAdShowingClass: Boolean,
        hasAdInterruptingClass: Boolean,
        hasActiveAdUiMarker: Boolean,
        durationSec: Double
    ): YtMusicAdDecision {
        val validDuration = durationSec.isFinite() && durationSec > 0.0
        if (isMusicYoutubeHost) {
            val withinAdDuration = !validDuration || durationSec <= YTM_MAX_AD_DURATION_SEC
            val confirmed = withinAdDuration && (hasAdInterruptingClass || (hasAdShowingClass && hasActiveAdUiMarker))
            return YtMusicAdDecision(
                isConfirmedAd = confirmed,
                shouldMuteAndFastForward = confirmed,
                shouldSeekToEnd = false,
                shouldAdvanceQueue = false,
                shouldRestoreMainSong = !confirmed
            )
        }
        val withinGeneralAdDuration = !validDuration || durationSec <= YT_MAX_AD_DURATION_SEC
        val confirmed = withinGeneralAdDuration && (hasAdShowingClass || hasAdInterruptingClass)
        return YtMusicAdDecision(
            isConfirmedAd = confirmed,
            shouldMuteAndFastForward = confirmed,
            shouldSeekToEnd = confirmed,
            shouldAdvanceQueue = false,
            shouldRestoreMainSong = !confirmed
        )
    }

    /**
     * Determines whether an open overlay backdrop should be cleared so it cannot swallow
     * taps after a hidden upsell dialog, mid-song ad, or track transition on music.youtube.com,
     * while preserving backdrops belonging to legitimate user-opened dialogs/menus.
     */
    fun shouldDismissOverlayBackdrop(
        backdropOpened: Boolean,
        hasVisibleNonUpsellDialog: Boolean,
        hasSuppressedUpsellDialog: Boolean
    ): Boolean {
        if (hasVisibleNonUpsellDialog) return false
        return backdropOpened || hasSuppressedUpsellDialog
    }

    // Single-source-of-truth YouTube Music mini player row geometry (matches youtube_clean.js).
    const val MINI_PLAYER_HEIGHT_DP = 68
    const val MINI_PLAYER_THUMB_SIZE_DP = 48
    const val MINI_PLAYER_INFO_MARGIN_LEFT_DP = 12
    const val MINI_PLAYER_INFO_MARGIN_RIGHT_DP = 6
    const val MINI_PLAYER_PADDING_LEFT_DP = 8
    const val MINI_PLAYER_PADDING_RIGHT_DP = 4
    const val MINI_PLAYER_PREV_BUTTON_DP = 32
    const val MINI_PLAYER_PLAY_PAUSE_BUTTON_DP = 36
    const val MINI_PLAYER_NEXT_BUTTON_DP = 32
    const val MINI_PLAYER_EXPAND_BUTTON_DP = 32
    const val MINI_PLAYER_CONTENT_BOTTOM_PAD_DP = 84

    data class MiniPlayerLayoutSpec(
        val viewportWidthDp: Int,
        val barHeightDp: Int,
        val thumbStartDp: Int,
        val thumbEndDp: Int,
        val infoStartDp: Int,
        val infoEndDp: Int,
        val infoWidthDp: Int,
        val controlsTotalDp: Int,
        val contentBottomPaddingDp: Int,
        val hasOverlap: Boolean
    )

    fun computeMiniPlayerLayout(viewportWidthDp: Int): MiniPlayerLayoutSpec {
        val controlsTotal = MINI_PLAYER_PREV_BUTTON_DP +
            MINI_PLAYER_PLAY_PAUSE_BUTTON_DP +
            MINI_PLAYER_NEXT_BUTTON_DP +
            MINI_PLAYER_EXPAND_BUTTON_DP
        val thumbStart = MINI_PLAYER_PADDING_LEFT_DP
        val thumbEnd = thumbStart + MINI_PLAYER_THUMB_SIZE_DP
        val infoStart = thumbEnd + MINI_PLAYER_INFO_MARGIN_LEFT_DP
        val controlsStart = viewportWidthDp - MINI_PLAYER_PADDING_RIGHT_DP - controlsTotal
        val infoEnd = (controlsStart - MINI_PLAYER_INFO_MARGIN_RIGHT_DP).coerceAtLeast(infoStart)
        val infoWidth = (infoEnd - infoStart).coerceAtLeast(0)
        return MiniPlayerLayoutSpec(
            viewportWidthDp = viewportWidthDp,
            barHeightDp = MINI_PLAYER_HEIGHT_DP,
            thumbStartDp = thumbStart,
            thumbEndDp = thumbEnd,
            infoStartDp = infoStart,
            infoEndDp = infoEnd,
            infoWidthDp = infoWidth,
            controlsTotalDp = controlsTotal,
            contentBottomPaddingDp = MINI_PLAYER_CONTENT_BOTTOM_PAD_DP,
            hasOverlap = infoStart < thumbEnd || infoEnd > controlsStart
        )
    }
}
