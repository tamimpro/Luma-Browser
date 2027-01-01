package com.example

import androidx.media3.common.C
import com.example.core.BackgroundPlaybackPolicy
import com.example.watchmovie.data.LumaOfflineVault
import com.example.watchmovie.data.WatchOfflinePolicy
import com.example.watchmovie.model.WatchPlayerTrackOption
import com.example.watchmovie.player.WatchPlayerController
import com.example.watchmovie.source.MovieLinkBdDomainResolver
import com.example.watchmovie.source.Pd2PayloadParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.nio.file.Files

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Round50FixesTest {

    @Test
    fun versionMatchesRound50Target() {
        assertEquals(50, BuildConfig.VERSION_CODE)
        assertEquals("1.2.49", BuildConfig.VERSION_NAME)
        val gradle = File("build.gradle.kts").readText()
        assertTrue(gradle.contains("versionCode = 50"))
        assertTrue(gradle.contains("""versionName = "1.2.49""""))
        assertTrue(gradle.contains("""applicationId = "com.aistudio.lumabrowser.k7m2vx""""))
        val flm = File("src/main/java/com/example/data/FilterListManager.kt").readText()
        assertTrue(flm.contains("LumaBrowser/1.2.49"))
    }

    @Test
    fun domainResolverUsesActivePrimaryMirrorAndRecognizesLegacyMirrors() {
        assertEquals("https://swr3u5.movielinkbd.cx/", MovieLinkBdDomainResolver.PRIMARY_MIRROR_URL)
        assertEquals("https://movielinkbd.tv/", MovieLinkBdDomainResolver.SECONDARY_MIRROR_URL)
        assertTrue(MovieLinkBdDomainResolver.isMovieLinkMirrorHost("https://3m3uch.movielinkbd.cx/series/test"))
        assertTrue(MovieLinkBdDomainResolver.isMovieLinkMirrorHost("https://swr3u5.movielinkbd.cx/"))
        assertTrue(MovieLinkBdDomainResolver.isMovieLinkMirrorHost("movielinkbd.tv"))
        assertTrue(MovieLinkBdDomainResolver.isMovieLinkMirrorHost("movielinkbd.com"))
        assertFalse(MovieLinkBdDomainResolver.isMovieLinkMirrorHost("https://evil.example.com/"))
        assertFalse(MovieLinkBdDomainResolver.isMovieLinkMirrorHost("https://notmovielinkbd.cx/"))
    }

    @Test
    fun pd2ParserExtractsSeasonsFromLabelsPrefersCastVttAndHandlesSingleEpisodeSeries() {
        val multiSeasonHtml = """
            <html><body><script>
            window.__PD2 = {
                "title": "Sample Drama",
                "langs": "Bangla",
                "subs": [
                    {
                        "label": "English",
                        "lang": "en",
                        "url": "https://cdn.example.com/sub_obfuscated.jpg",
                        "cast": "https://cdn.example.com/sub_real.vtt"
                    }
                ],
                "hlsPool": ["https://hls1.example.com/a", "https://hls2.example.com/b"],
                "episodes": [
                    {
                        "season": 0,
                        "number": 1,
                        "label": "S01E01 Pilot",
                        "master": "https://cdn.example.com/s1e1/master.m3u8"
                    },
                    {
                        "season": 0,
                        "number": 1,
                        "label": "S02E01 Return",
                        "master": "https://cdn.example.com/s2e1/master.m3u8"
                    },
                    {
                        "season": 0,
                        "number": 0,
                        "num_end": 24,
                        "label": "S02E21-24 Finale",
                        "master": "https://cdn.example.com/s2e21/master.m3u8"
                    }
                ]
            };
            </script></body></html>
        """.trimIndent()

        val parsed = Pd2PayloadParser.parseFromHtml(
            html = multiSeasonHtml,
            playerUrl = "https://swr3u5.movielinkbd.cx/p/token123"
        )
        assertNotNull(parsed)
        assertTrue(parsed!!.isSeries)
        assertEquals(2, parsed.seasons.size)
        assertEquals(1, parsed.seasons[0].seasonNumber)
        assertEquals(1, parsed.seasons[0].episodes.size)
        assertEquals(2, parsed.seasons[1].seasonNumber)
        assertEquals(2, parsed.seasons[1].episodes.size)
        assertEquals(21, parsed.seasons[1].episodes[1].episodeNumber)
        assertEquals("S02E21-24 Finale", parsed.seasons[1].episodes[1].title)
        assertEquals(1, parsed.subtitles.size)
        assertEquals("https://cdn.example.com/sub_real.vtt", parsed.subtitles[0].url)
        assertEquals("text/vtt", parsed.subtitles[0].mimeType)
        assertEquals(listOf("https://hls1.example.com/", "https://hls2.example.com/"), parsed.hlsPool)

        val singleEpHtml = """
            <script>
            window.__PD2 = {
                "title": "New Series",
                "master": "https://cdn.example.com/ep1/master.m3u8",
                "episodes": [
                    {
                        "season": 0,
                        "number": 1,
                        "label": "Episode 1"
                    }
                ]
            };
            </script>
        """.trimIndent()
        val singleParsed = Pd2PayloadParser.parseFromHtml(
            html = singleEpHtml,
            playerUrl = "https://swr3u5.movielinkbd.cx/p/single",
            treatAsSeriesHint = true
        )
        assertNotNull(singleParsed)
        assertTrue(singleParsed!!.isSeries)
        assertEquals(1, singleParsed.seasons.size)
        assertEquals(1, singleParsed.seasons[0].episodes.size)
        assertEquals("https://cdn.example.com/ep1/master.m3u8", singleParsed.seasons[0].episodes[0].streams.first().url)
    }

    @Test
    fun offlinePolicyResolvesRelocatedVaultFilesSafelyAcrossUpdates() {
        val tempRoot = Files.createTempDirectory("luma_offline_r50").toFile()
        try {
            val vaultFile = File(tempRoot, "sample_item_abc123.${LumaOfflineVault.VAULT_EXTENSION}")
            val key = LumaOfflineVault.ensureNoMediaAndKey(tempRoot)
            val salt = LumaOfflineVault.randomSalt()
            val header = LumaOfflineVault.buildVaultHeader(salt)
            val fileKey = LumaOfflineVault.deriveFileKey(key, salt)
            val payload = ByteArray(2048) { (it % 127).toByte() }
            LumaOfflineVault.xorCtr(fileKey, salt, 0L, payload, 0, payload.size)
            vaultFile.writeBytes(header + payload)
            assertTrue(LumaOfflineVault.isPlayableVaultFile(vaultFile))

            val shiftedStoredPath = "/data/data/com.aistudio.lumabrowser.k7m2vx/files/watch_offline/${vaultFile.name}"
            val resolved = WatchOfflinePolicy.resolveExistingOfflineFile(shiftedStoredPath, tempRoot)
            assertNotNull(resolved)
            assertEquals(vaultFile.canonicalPath, resolved!!.canonicalPath)

            val traversal = WatchOfflinePolicy.resolveExistingOfflineFile("/etc/passwd", tempRoot)
            assertNull(traversal)

            val thumbsDir = File(tempRoot, "thumbs").apply { mkdirs() }
            val thumb = File(thumbsDir, "thumb_1.jpg").apply { writeBytes(ByteArray(64) { 1 }) }
            val shiftedThumb = "/data/data/com.aistudio.lumabrowser.k7m2vx/files/watch_offline/thumbs/thumb_1.jpg"
            assertEquals(thumb.canonicalPath, WatchOfflinePolicy.resolveExistingThumbFile(shiftedThumb, thumbsDir)?.canonicalPath)
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun hdrDetectionAndTrackLabelsSupportOriginalQuality() {
        assertEquals("Dolby Vision", WatchPlayerController.detectDynamicRangeLabelFromValues(C.COLOR_TRANSFER_SDR, "dvhe.05.06"))
        assertEquals("HDR10", WatchPlayerController.detectDynamicRangeLabelFromValues(C.COLOR_TRANSFER_ST2084, "hvc1.2.4.L153.90"))
        assertEquals("HLG", WatchPlayerController.detectDynamicRangeLabelFromValues(C.COLOR_TRANSFER_HLG, "hev1.2.4.L150.90"))
        assertEquals("10-bit", WatchPlayerController.detectDynamicRangeLabelFromValues(C.COLOR_TRANSFER_SDR, "hvc1.2.4.L153.90"))
        assertEquals("", WatchPlayerController.detectDynamicRangeLabelFromValues(C.COLOR_TRANSFER_SDR, "avc1.640028"))

        assertTrue(WatchPlayerController.isHdrDynamicRange("Dolby Vision"))
        assertTrue(WatchPlayerController.isHdrDynamicRange("HDR10"))
        assertTrue(WatchPlayerController.isHdrDynamicRange("HLG"))
        assertFalse(WatchPlayerController.isHdrDynamicRange("10-bit"))
        assertFalse(WatchPlayerController.isHdrDynamicRange(""))

        assertEquals("4K HDR10", WatchPlayerController.buildVideoTrackLabel(2160, "HDR10"))
        assertEquals("1080p HLG", WatchPlayerController.buildVideoTrackLabel(1080, "HLG"))
        assertEquals("720p", WatchPlayerController.buildVideoTrackLabel(720, ""))

        val option = WatchPlayerTrackOption(
            groupIndex = 0,
            trackIndex = 0,
            label = "4K HDR10",
            heightPx = 2160,
            isHdr = true,
            dynamicRangeLabel = "HDR10",
            optionKey = "2160_HDR10"
        )
        assertTrue(option.isHdr)
        assertEquals("2160_HDR10", option.optionKey)
    }

    @Test
    fun backgroundWakeLockHeldDuringTrackTransitionAndJsCleanOfForbiddenTokens() {
        assertTrue(
            BackgroundPlaybackPolicy.shouldAcquireWakeLock(
                backgroundPlayEnabled = true,
                isMediaActive = true,
                isPlaying = false,
                userExplicitlyStopped = false,
                isTransitioningTrack = true
            )
        )
        assertFalse(
            BackgroundPlaybackPolicy.shouldAcquireWakeLock(
                backgroundPlayEnabled = true,
                isMediaActive = true,
                isPlaying = false,
                userExplicitlyStopped = true,
                isTransitioningTrack = true
            )
        )
        assertFalse(
            BackgroundPlaybackPolicy.shouldAcquireWakeLock(
                backgroundPlayEnabled = false,
                isMediaActive = true,
                isPlaying = false,
                userExplicitlyStopped = false,
                isTransitioningTrack = true
            )
        )

        val ytJs = File("src/main/assets/extensions/luma_helper/youtube_clean.js").readText()
        assertTrue(ytJs.contains("isActuallyHidden"))
        assertTrue(ytJs.contains("bg_media_ended"))
        assertTrue(ytJs.contains("bg_advance_next"))
        assertTrue(ytJs.contains("webkitvisibilitychange"))
        assertTrue(ytJs.contains("doc.addEventListener(\"ended\", onCaptureMediaEvent, true)"))
        listOf("setTimeout", "setInterval", "MutationObserver", "isPremium", "hasPremium").forEach { forbidden ->
            assertFalse("youtube_clean.js must not contain $forbidden", ytJs.contains(forbidden))
        }

        val bgJs = File("src/main/assets/extensions/luma_helper/background.js").readText()
        assertTrue(bgJs.contains("\"bg_media_ended\""))
    }
}
