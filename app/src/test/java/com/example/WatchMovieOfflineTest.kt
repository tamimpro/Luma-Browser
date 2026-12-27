package com.example

import com.example.watchmovie.data.HlsPlaylistParseResult
import com.example.watchmovie.data.MovieOfflineVideoEntity
import com.example.watchmovie.data.WatchOfflinePolicy
import com.example.watchmovie.data.WatchOfflineStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.nio.file.Files

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class WatchMovieOfflineTest {

    @Test
    fun offlineKeyAndSafeFileStemHandleSpecialCharacters() {
        val movieKey = WatchOfflinePolicy.buildOfflineKey("movie-101")
        assertEquals("movie-101", movieKey)

        val epKey = WatchOfflinePolicy.buildOfflineKey("series-202", seasonNumber = 2, episodeNumber = 5)
        assertTrue(epKey.contains("series-202"))
        assertTrue(epKey.contains("s2") || epKey.contains("S2") || epKey.contains("2"))
        assertTrue(epKey.contains("e5") || epKey.contains("E5") || epKey.contains("5"))

        val stemA = WatchOfflinePolicy.buildSafeFileStem("../evil/path?a=1")
        val stemB = WatchOfflinePolicy.buildSafeFileStem("../evil/path?a=2")
        assertFalse(stemA.contains(".."))
        assertFalse(stemA.contains("/"))
        assertFalse(stemA.contains("?"))
        assertTrue(stemA != stemB)
    }

    @Test
    fun extensionInferenceAndHlsDetectionWorkAccurately() {
        assertEquals("mp4", WatchOfflinePolicy.inferVideoExtension("https://cdn.example.com/v.mp4?token=abc"))
        assertEquals("mkv", WatchOfflinePolicy.inferVideoExtension("https://cdn.example.com/movie.mkv"))
        assertEquals("webm", WatchOfflinePolicy.inferVideoExtension("https://cdn.example.com/clip.webm"))
        assertEquals("ts", WatchOfflinePolicy.inferVideoExtension("https://cdn.example.com/master.m3u8"))
        assertEquals("ts", WatchOfflinePolicy.inferVideoExtension("https://cdn.example.com/stream", formatHint = "HLS"))

        assertTrue(WatchOfflinePolicy.isHlsUrl("https://cdn.example.com/index.m3u8?sig=1"))
        assertTrue(WatchOfflinePolicy.isHlsUrl("https://cdn.example.com/playlist", formatHint = "m3u8"))
        assertFalse(WatchOfflinePolicy.isHlsUrl("https://cdn.example.com/video.mp4"))
    }

    @Test
    fun isSafeOfflineFileRejectsTraversalAndEmptyFiles() {
        val tempRoot = Files.createTempDirectory("watch_offline_test").toFile()
        try {
            val validFile = File(tempRoot, "movie_ok.mp4").apply { writeText("video-bytes") }
            val emptyFile = File(tempRoot, "empty.mp4").apply { writeText("") }
            val outsideFile = File(tempRoot.parentFile, "outside_${System.nanoTime()}.mp4").apply { writeText("secret") }
            try {
                assertTrue(WatchOfflinePolicy.isSafeOfflineFile(validFile.absolutePath, tempRoot))
                assertFalse(WatchOfflinePolicy.isSafeOfflineFile(emptyFile.absolutePath, tempRoot))
                assertFalse(WatchOfflinePolicy.isSafeOfflineFile(outsideFile.absolutePath, tempRoot))
                assertFalse(WatchOfflinePolicy.isSafeOfflineFile("", tempRoot))
            } finally {
                outsideFile.delete()
            }
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun headerSerializationFiltersToSafeHeadersOnly() {
        val json = WatchOfflinePolicy.serializeHeaders(
            mapOf(
                "Referer" to "https://example.com/watch",
                "Origin" to "https://example.com",
                "Authorization" to "Bearer secret",
                "Cookie" to "sid=123"
            )
        )
        val restored = WatchOfflinePolicy.deserializeHeaders(json)
        assertEquals("https://example.com/watch", restored["Referer"])
        assertEquals("https://example.com", restored["Origin"])
        assertFalse(restored.containsKey("Authorization"))
        assertFalse(restored.containsKey("Cookie"))
    }

    @Test
    fun progressAndFormattingHelpersReturnReadableStrings() {
        val byteEntity = MovieOfflineVideoEntity(
            offlineKey = "k1",
            itemId = "m1",
            title = "Test",
            detailUrl = "https://example.com/m1",
            downloadedBytes = 50L * 1024L * 1024L,
            totalBytes = 100L * 1024L * 1024L,
            status = WatchOfflineStatus.DOWNLOADING
        )
        assertEquals(0.5f, WatchOfflinePolicy.progressFraction(byteEntity), 0.01f)
        assertEquals(50, WatchOfflinePolicy.progressPercent(byteEntity))

        val segEntity = byteEntity.copy(downloadedSegments = 3, totalSegments = 12)
        assertEquals(0.25f, WatchOfflinePolicy.progressFraction(segEntity), 0.01f)
        assertEquals(25, WatchOfflinePolicy.progressPercent(segEntity))

        val doneEntity = byteEntity.copy(status = WatchOfflineStatus.COMPLETED)
        assertEquals(1f, WatchOfflinePolicy.progressFraction(doneEntity), 0.001f)
        assertEquals(100, WatchOfflinePolicy.progressPercent(doneEntity))

        assertEquals("0 MB", WatchOfflinePolicy.formatBytes(0L))
        assertEquals("1.0 MB", WatchOfflinePolicy.formatBytes(1024L * 1024L))
        assertEquals("2.00 GB", WatchOfflinePolicy.formatBytes(2L * 1024L * 1024L * 1024L))
        assertEquals("2.0 MB/s", WatchOfflinePolicy.formatSpeed(2L * 1024L * 1024L))
        assertEquals("45s left", WatchOfflinePolicy.formatEta(45L))
        assertEquals("2m 5s left", WatchOfflinePolicy.formatEta(125L))
        assertEquals("1h 1m left", WatchOfflinePolicy.formatEta(3665L))
    }

    @Test
    fun parseHlsMasterPlaylistSelectsPreferredQualityVariant() {
        val master = """
            #EXTM3U
            #EXT-X-STREAM-INF:BANDWIDTH=800000,RESOLUTION=640x360
            low/index.m3u8
            #EXT-X-STREAM-INF:BANDWIDTH=2500000,RESOLUTION=1280x720
            hd/index.m3u8
            #EXT-X-STREAM-INF:BANDWIDTH=5000000,RESOLUTION=1920x1080
            fhd/index.m3u8
        """.trimIndent()
        val res720 = WatchOfflinePolicy.parseHlsPlaylist("https://cdn.example.com/root/master.m3u8", master, preferredQualityHeight = 720)
        assertTrue(res720 is HlsPlaylistParseResult.MasterPlaylist)
        res720 as HlsPlaylistParseResult.MasterPlaylist
        assertEquals("https://cdn.example.com/root/hd/index.m3u8", res720.bestVariantUrl)
        assertEquals("720p", res720.qualityLabel)
    }

    @Test
    fun parseHlsMediaPlaylistExtractsVodSegmentsAndRejectsDrmOrLive() {
        val vod = """
            #EXTM3U
            #EXT-X-TARGETDURATION:6
            #EXTINF:6.0,
            seg_000.ts
            #EXTINF:6.0,
            seg_001.ts
            #EXT-X-ENDLIST
        """.trimIndent()
        val vodRes = WatchOfflinePolicy.parseHlsPlaylist("https://cdn.example.com/hls/index.m3u8", vod)
        assertTrue(vodRes is HlsPlaylistParseResult.MediaPlaylist)
        assertEquals(
            listOf("https://cdn.example.com/hls/seg_000.ts", "https://cdn.example.com/hls/seg_001.ts"),
            (vodRes as HlsPlaylistParseResult.MediaPlaylist).segmentUrls
        )

        val encrypted = """
            #EXTM3U
            #EXT-X-KEY:METHOD=AES-128,URI="https://cdn.example.com/key"
            #EXTINF:6.0,
            seg_000.ts
            #EXT-X-ENDLIST
        """.trimIndent()
        assertTrue(WatchOfflinePolicy.parseHlsPlaylist("https://cdn.example.com/hls/enc.m3u8", encrypted) is HlsPlaylistParseResult.Unsupported)

        val live = """
            #EXTM3U
            #EXTINF:6.0,
            seg_000.ts
        """.trimIndent()
        assertTrue(WatchOfflinePolicy.parseHlsPlaylist("https://cdn.example.com/hls/live.m3u8", live) is HlsPlaylistParseResult.Unsupported)

        val fmp4 = """
            #EXTM3U
            #EXT-X-MAP:URI="init.mp4"
            #EXTINF:6.0,
            seg_000.m4s
            #EXT-X-ENDLIST
        """.trimIndent()
        assertTrue(WatchOfflinePolicy.parseHlsPlaylist("https://cdn.example.com/hls/fmp4.m3u8", fmp4) is HlsPlaylistParseResult.Unsupported)
    }

    @Test
    fun offlineUiAndPlayerWiringPresentWithNoBannedPatterns() {
        val watchRootDir = File("src/main/java/com/example/watchmovie")
        assertTrue("Expected watchmovie dir at ${watchRootDir.absolutePath}", watchRootDir.isDirectory)

        val ktFiles = watchRootDir.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()
        for (file in ktFiles) {
            val content = file.readText()
            assertFalse("Em dash found in ${file.name}", content.contains('\u2014'))
            assertFalse("Hardcoded kyvzsm found in ${file.name}", content.contains("kyvzsm", ignoreCase = true))
        }

        val myListSrc = File(watchRootDir, "ui/WatchMovieSearchAndLibraryScreens.kt").readText()
        assertTrue(myListSrc.contains("watch_mylist_tab_saved"))
        assertTrue(myListSrc.contains("watch_mylist_tab_offline"))
        assertTrue(myListSrc.contains("WatchMovieOfflineTab"))

        val offlineTabSrc = File(watchRootDir, "ui/WatchMovieOfflineTab.kt").readText()
        assertTrue(offlineTabSrc.contains("watch_offline_storage_card"))
        assertTrue(offlineTabSrc.contains("watch_offline_pause_all"))
        assertTrue(offlineTabSrc.contains("watch_offline_resume_all"))
        assertTrue(offlineTabSrc.contains("watch_offline_clear_all"))
        assertTrue(offlineTabSrc.contains("OfflineSeriesStackCard"))

        val detailSrc = File(watchRootDir, "ui/WatchMovieDetailScreen.kt").readText()
        assertTrue(detailSrc.contains("watch_detail_download_movie_button"))
        assertTrue(detailSrc.contains("watch_detail_download_season_button"))
        assertTrue(detailSrc.contains("watch_detail_download_ep_"))

        val playerSrc = File(watchRootDir, "player/WatchPlayerController.kt").readText()
        assertTrue(playerSrc.contains("DefaultDataSource.Factory"))
        assertTrue(playerSrc.contains("isOfflineLocal"))

        val dbSrc = File("src/main/java/com/example/data/LumaDatabase.kt").readText()
        assertTrue(dbSrc.contains("version = 7"))
        assertTrue(dbSrc.contains("MIGRATION_6_7"))
        assertTrue(dbSrc.contains("watch_offline_videos"))
    }
}
