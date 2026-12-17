package com.example.core

import com.example.engine.GeckoEngineManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MediaQualityPolicyTest {

    @Test
    fun `selectBestAudioRendition prioritizes stereo multichannel max sample rate and bitrate`() {
        val tracks = listOf(
            AudioRendition(id = "a1", label = "Mono 64k", bitrateBps = 64_000, channels = 1, sampleRateHz = 22_050, codec = "mp4a.40.5", language = "en"),
            AudioRendition(id = "a2", label = "Stereo 128k", bitrateBps = 128_000, channels = 2, sampleRateHz = 44_100, codec = "mp4a.40.2", language = "en", isDefault = true),
            AudioRendition(id = "a3", label = "Stereo 256k Opus", bitrateBps = 256_000, channels = 2, sampleRateHz = 48_000, codec = "opus", language = "en"),
            AudioRendition(id = "a4", label = "5.1 384k EAC3", bitrateBps = 384_000, channels = 6, sampleRateHz = 48_000, codec = "ec-3", language = "en"),
            AudioRendition(id = "a5", label = "5.1 512k ES", bitrateBps = 512_000, channels = 6, sampleRateHz = 48_000, codec = "ec-3", language = "es")
        )

        val bestDefaultLang = MediaQualityPolicy.selectBestAudioRendition(tracks)
        assertNotNull(bestDefaultLang)
        assertEquals("a4", bestDefaultLang?.id)

        val bestSpanish = MediaQualityPolicy.selectBestAudioRendition(tracks, preferredLanguage = "es-MX")
        assertEquals("a5", bestSpanish?.id)
    }

    @Test
    fun `rankVideoRenditionsDescending selects highest resolution bitrate fps and HDR without cap`() {
        val tracks = listOf(
            VideoRendition(id = "v480", label = "480p", width = 854, height = 480, bitrateBps = 1_200_000, fps = 30f),
            VideoRendition(id = "v1080", label = "1080p", width = 1920, height = 1080, bitrateBps = 5_000_000, fps = 30f),
            VideoRendition(id = "v1080_60", label = "1080p60", width = 1920, height = 1080, bitrateBps = 8_000_000, fps = 60f),
            VideoRendition(id = "v2160_hdr", label = "4K HDR", width = 3840, height = 2160, bitrateBps = 22_000_000, fps = 60f, isHdr = true)
        )

        val highest = MediaQualityPolicy.selectHighestVideoRendition(tracks)
        assertEquals("v2160_hdr", highest?.id)
        assertEquals(listOf("v2160_hdr", "v1080_60", "v1080", "v480"), MediaQualityPolicy.rankVideoRenditionsDescending(tracks).map { it.id })
    }

    @Test
    fun `adaptive controller climbs up on smooth playback steps down only on stalls and respects manual lock`() {
        val tracks = listOf(
            VideoRendition(id = "v480", label = "480p", height = 480, bitrateBps = 1_000_000),
            VideoRendition(id = "v720", label = "720p", height = 720, bitrateBps = 2_800_000),
            VideoRendition(id = "v1080", label = "1080p", height = 1080, bitrateBps = 6_000_000)
        )

        // Healthy playback at 720p climbs to 1080p
        val climb = MediaQualityPolicy.evaluateAdaptiveStep(
            tracks = tracks,
            telemetry = AdaptivePlaybackTelemetry(
                currentRenditionId = "v720",
                stallsInWindow = 0,
                dropRatio = 0.005,
                bufferedAheadSec = 8.0,
                healthyElapsedMs = 5_000L
            )
        )
        assertEquals(AdaptiveQualityAction.CLIMB_UP, climb.action)
        assertEquals("v1080", climb.targetRenditionId)

        // Stalls at 1080p step down one rung to 720p
        val stepDown = MediaQualityPolicy.evaluateAdaptiveStep(
            tracks = tracks,
            telemetry = AdaptivePlaybackTelemetry(
                currentRenditionId = "v1080",
                stallsInWindow = 2,
                dropRatio = 0.08,
                bufferedAheadSec = 1.0
            )
        )
        assertEquals(AdaptiveQualityAction.STEP_DOWN, stepDown.action)
        assertEquals("v1080".let { "v720" }, stepDown.targetRenditionId)

        // Manual lock holds despite mild stress
        val holdManual = MediaQualityPolicy.evaluateAdaptiveStep(
            tracks = tracks,
            telemetry = AdaptivePlaybackTelemetry(
                currentRenditionId = "v1080",
                manualSelectedId = "v1080",
                stallsInWindow = 2,
                dropRatio = 0.14,
                bufferedAheadSec = 2.0
            )
        )
        assertEquals(AdaptiveQualityAction.HOLD, holdManual.action)

        // Manual lock steps down only in severe repeated stall emergency
        val emergencyManual = MediaQualityPolicy.evaluateAdaptiveStep(
            tracks = tracks,
            telemetry = AdaptivePlaybackTelemetry(
                currentRenditionId = "v1080",
                manualSelectedId = "v1080",
                stallsInWindow = 4,
                dropRatio = 0.30,
                bufferedAheadSec = 0.2
            )
        )
        assertEquals(AdaptiveQualityAction.EMERGENCY_STEP_DOWN, emergencyManual.action)
        assertEquals("v720", emergencyManual.targetRenditionId)
    }

    @Test
    fun `gecko runtime config removes audio quality caps enables multichannel and keeps fast DoH warmup`() {
        val yaml = GeckoEngineManager.buildRuntimeConfigYaml(BrowserSettings())
        assertTrue("Voice routing must stay disabled for full-bandwidth media audio", yaml.contains("media.cubeb.output_voice_routing: false"))
        assertTrue("Multichannel audio output must be permitted", yaml.contains("media.audio.max_channels: 8"))
        assertTrue("High-bitrate audio codecs must be enabled", yaml.contains("media.opus.enabled: true") && yaml.contains("media.flac.enabled: true"))
        assertTrue("Color management must be enabled for crisp video rendering", yaml.contains("gfx.color_management.mode: 2"))
        assertTrue("DoH should not wait on portal delay", yaml.contains("network.trr.wait-for-portal: false"))
        assertTrue("Failed DNS entries must not be cached via grace period", yaml.contains("network.dnsCacheExpirationGracePeriod: 0"))
    }
}
