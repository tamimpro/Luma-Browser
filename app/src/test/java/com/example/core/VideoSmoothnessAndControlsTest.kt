package com.example.core

import com.example.engine.GeckoEngineManager
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class VideoSmoothnessAndControlsTest {

    private fun assetsDir(): File {
        val direct = File("src/main/assets")
        if (direct.exists()) return direct
        val fromRoot = File("app/src/main/assets")
        if (fromRoot.exists()) return fromRoot
        error("Could not locate app/src/main/assets from ${File(".").absolutePath}")
    }

    @Test
    fun `gecko runtime config enables hardware video decoding and smooth readahead buffering`() {
        val yaml = GeckoEngineManager.buildRuntimeConfigYaml(BrowserSettings())
        assertTrue(yaml.contains("media.hardware-video-decoding.enabled: true"))
        assertTrue(yaml.contains("media.av1.enabled: true"))
        assertTrue(yaml.contains("media.mediasource.enabled: true"))
        assertTrue(yaml.contains("media.mediasource.vp9.enabled: true"))
        assertTrue(yaml.contains("media.cache_readahead_limit: 120"))
        assertTrue(yaml.contains("media.cache_resume_threshold: 60"))
        assertTrue(yaml.contains("media.suspend-bkgnd-video.enabled: false"))
    }

    @Test
    fun `webextension never blocks media segments manifests range requests or googlevideo and avoids polling`() {
        val extDir = File(assetsDir(), "extensions/luma_helper")
        val bgJs = File(extDir, "background.js").readText()
        assertTrue("background.js must fast-pass media requests", bgJs.contains("isMediaOrManifestRequest"))
        assertTrue("background.js must never touch googlevideo.com", bgJs.contains("googlevideo.com"))
        assertTrue("background.js must pass HLS/DASH manifests and segments", bgJs.contains("m3u8") && bgJs.contains("mpd"))

        val guardJs = File(extDir, "popup_guard.js").readText()
        assertFalse("popup_guard.js must never use setInterval polling", guardJs.contains("setInterval("))
        assertTrue("popup_guard.js must pause heavy DOM observers during playback", guardJs.contains("shouldPauseHeavyWork"))
        assertTrue("popup_guard.js must include adaptive quality monitoring", guardJs.contains("evaluateAdaptiveHealth"))
        assertTrue("popup_guard.js must strip invisible player overlays", guardJs.contains("neutralizePlayerClickOverlays"))
    }

    @Test
    fun `fullscreen controls smart-skip unsupported items and never fabricate quality entries`() {
        // Basic video with seek + speed, NO qualities and NO playlist
        val basicJson = JSONObject().apply {
            put("pageUrl", "https://stream.example.org/watch/1")
            put("hasVideo", true)
            put("title", "Nature Clip")
            put("paused", false)
            put("buffering", false)
            put("isLive", false)
            put("currentTime", 42.5)
            put("duration", 180.0)
            put("bufferedEnd", 95.0)
            put("canSeek", true)
            put("canChangeRate", true)
            put("playbackRate", 1.25)
            put("qualities", JSONArray())
            put("hasNext", false)
            put("hasPrevious", false)
        }
        val basicState = FullscreenVideoState.fromBridgeJson(
            json = basicJson,
            tabId = "tab-1",
            fallbackTitle = "Fallback",
            previous = FullscreenVideoState()
        )
        assertTrue(basicState.showNativeOverlay)
        assertTrue(basicState.showSeekBar)
        assertTrue(basicState.showDoubleTapSeek)
        assertTrue(basicState.showSpeedControl)
        assertFalse("Quality control must stay hidden when site exposes no real levels", basicState.showQualityControl)
        assertTrue(basicState.qualities.isEmpty())
        assertFalse(basicState.showNextControl)
        assertFalse(basicState.showPreviousControl)
        val basicVisible = basicState.visibleControls()
        assertTrue(FullscreenControlType.PLAY_PAUSE in basicVisible)
        assertTrue(FullscreenControlType.SEEK_BAR in basicVisible)
        assertTrue(FullscreenControlType.DOUBLE_TAP_SEEK in basicVisible)
        assertTrue(FullscreenControlType.SPEED in basicVisible)
        assertFalse(FullscreenControlType.QUALITY in basicVisible)
        assertFalse(FullscreenControlType.NEXT in basicVisible)
        assertFalse(FullscreenControlType.PREVIOUS in basicVisible)

        // Live unseekable stream with real quality list and playlist
        val liveQualities = JSONArray().apply {
            put(JSONObject().apply {
                put("id", "auto")
                put("label", "Auto")
                put("height", 0)
                put("isAuto", true)
            })
            put(JSONObject().apply {
                put("id", "hls:2")
                put("label", "1080p")
                put("height", 1080)
                put("isAuto", false)
            })
            put(JSONObject().apply {
                put("id", "hls:1")
                put("label", "720p")
                put("height", 720)
                put("isAuto", false)
            })
        }
        val liveJson = JSONObject().apply {
            put("pageUrl", "https://live.example.org/channel")
            put("hasVideo", true)
            put("paused", false)
            put("isLive", true)
            put("duration", -1.0)
            put("canSeek", false)
            put("canChangeRate", true)
            put("qualities", liveQualities)
            put("activeQualityId", "hls:2")
            put("hasNext", true)
            put("hasPrevious", true)
        }
        val liveState = FullscreenVideoState.fromBridgeJson(
            json = liveJson,
            tabId = "tab-2",
            fallbackTitle = "Live Stream",
            previous = FullscreenVideoState()
        )
        assertFalse("Seek bar skipped for live stream", liveState.showSeekBar)
        assertFalse("Double-tap seek skipped for live stream", liveState.showDoubleTapSeek)
        assertFalse("Speed control skipped for live stream", liveState.showSpeedControl)
        assertTrue("Real quality entries shown when site exposes them", liveState.showQualityControl)
        assertEquals(3, liveState.qualities.size)
        assertTrue(liveState.showNextControl)
        assertTrue(liveState.showPreviousControl)

        // Locked state leaves only unlock control visible
        val locked = liveState.copy(isControlsLocked = true)
        assertEquals(setOf(FullscreenControlType.LOCK), locked.visibleControls())

        // YouTube keeps its own native controls without duplicate overlay
        val ytJson = JSONObject().apply {
            put("pageUrl", "https://m.youtube.com/watch?v=dQw4w9WgXcQ")
            put("hasVideo", true)
            put("duration", 212.0)
            put("canSeek", true)
        }
        val ytState = FullscreenVideoState.fromBridgeJson(
            json = ytJson,
            tabId = "tab-yt",
            fallbackTitle = "YouTube",
            previous = FullscreenVideoState()
        )
        assertTrue(ytState.isYoutubeHost)
        assertFalse(ytState.showNativeOverlay)
    }

    @Test
    fun `timestamp and speed formatting handle hours minutes seconds and invalid values safely`() {
        assertEquals("0:00", FullscreenVideoState.formatTimestamp(-5.0))
        assertEquals("0:00", FullscreenVideoState.formatTimestamp(Double.NaN))
        assertEquals("1:05", FullscreenVideoState.formatTimestamp(65.0))
        assertEquals("1:02:03", FullscreenVideoState.formatTimestamp(3723.0))
        assertEquals("1x", FullscreenVideoState.formatSpeed(1.0f))
        assertEquals("1.5x", FullscreenVideoState.formatSpeed(1.5f))
    }
}
