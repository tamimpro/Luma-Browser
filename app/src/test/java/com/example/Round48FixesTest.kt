package com.example

import com.example.media.ActiveMediaInfo
import com.example.media.MediaPlaybackBridge
import com.example.watchmovie.data.MovieOfflineVideoEntity
import com.example.watchmovie.data.WatchOfflineStatus
import com.example.watchmovie.model.StreamKind
import com.example.watchmovie.ui.buildOfflineLocalStream
import com.example.watchmovie.ui.buildOfflineSeasonsForSeries
import com.example.watchmovie.ui.resolveAdjacentEpisode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class Round48FixesTest {

    private fun resolveProjectFile(relativePath: String): File {
        val candidates = listOf(
            File(relativePath),
            File("../$relativePath")
        )
        return candidates.firstOrNull { it.exists() }
            ?: error("Could not find $relativePath from ${File(".").absolutePath}")
    }

    @Test
    fun versionIsBumpedTo1_2_45Code48WithUnchangedAppId() {
        assertEquals(50, BuildConfig.VERSION_CODE)
        assertEquals("1.2.49", BuildConfig.VERSION_NAME)
        val gradle = resolveProjectFile("app/build.gradle.kts").readText()
        assertTrue(gradle.contains("""applicationId = "com.aistudio.lumabrowser.k7m2vx""""))
        assertTrue(gradle.contains("versionCode = 50"))
        assertTrue(gradle.contains("""versionName = "1.2.49""""))
        val flm = resolveProjectFile("app/src/main/java/com/example/data/FilterListManager.kt").readText()
        assertTrue(flm.contains("LumaBrowser/1.2.49"))
    }

    @Test
    fun youtubeCleanFixesStaleVideoPosterAndKeepsForbiddenTokensAbsent() {
        val js = resolveProjectFile("app/src/main/assets/extensions/luma_helper/youtube_clean.js").readText()
        assertFalse(js.contains("setTimeout"))
        assertFalse(js.contains("setInterval"))
        assertFalse(js.contains("MutationObserver"))
        assertFalse(js.contains("isPremium"))
        assertFalse(js.contains("hasPremium"))
        assertFalse(js.contains("\u2014"))

        // Problem 1: scoped opaque video player surface & stale poster/thumbnail cleanup
        assertTrue(js.contains("ytm-player, #player-container-id, #movie_player, .html5-video-player:not(.ytp-embed-error)"))
        assertTrue(js.contains("background-color: #000000 !important;"))
        assertTrue(js.contains("data-luma-video-started"))
        assertTrue(js.contains("function clearStaleVideoPosters"))
        assertTrue(js.contains("activeVideo.removeAttribute(\"poster\")"))
        assertTrue(js.contains(".ytp-cued-thumbnail-overlay-image"))
        assertTrue(js.contains("currentYoutubeVideoKey()"))
    }

    @Test
    fun geckoSurfaceContainerReflowsOnBothFullscreenEnterAndExit() {
        val src = resolveProjectFile("app/src/main/java/com/example/ui/components/GeckoSurfaceContainer.kt").readText()
        assertTrue(src.contains("wasFullscreen != isFullscreen && gv != null"))
        assertTrue(src.contains("setBackgroundColor(bgArgb)"))
    }

    @Test
    fun mediaPlaybackServicePromotesImmediatelyBeforeHeavyInitAndGuardsStopRace() {
        val src = resolveProjectFile("app/src/main/java/com/example/media/MediaPlaybackService.kt").readText()
        assertTrue(src.contains("var pendingForegroundStart: Boolean = false"))
        assertTrue(src.contains("private var isStopping = false"))

        val onCreateStart = src.indexOf("override fun onCreate()")
        val promoteInCreate = src.indexOf("promoteToForeground(MediaPlaybackBridge.mediaInfo.value, null)", onCreateStart)
        val audioMgrInit = src.indexOf("audioManager = getSystemService(AudioManager::class.java)", onCreateStart)
        val mediaSessionInit = src.indexOf("mediaSession = MediaSession(this", onCreateStart)
        assertTrue(onCreateStart >= 0 && promoteInCreate > onCreateStart)
        assertTrue("promoteToForeground must execute before AudioManager init", promoteInCreate < audioMgrInit)
        assertTrue("promoteToForeground must execute before MediaSession init", promoteInCreate < mediaSessionInit)

        val onStartIdx = src.indexOf("override fun onStartCommand(")
        val promoteInStart = src.indexOf("if (!isForeground || MediaPlaybackBridge.pendingForegroundStart)", onStartIdx)
        val actionSwitchIdx = src.indexOf("when (intent?.action)", onStartIdx)
        assertTrue(onStartIdx >= 0 && promoteInStart > onStartIdx)
        assertTrue("promoteToForeground must execute before handling actions in onStartCommand", promoteInStart < actionSwitchIdx)

        // Never call context.stopService while pendingForegroundStart is true
        assertTrue(src.contains("if (wasPendingFgs)"))
        assertTrue(src.contains("if (isStopping) return"))
        assertTrue(src.contains("MediaPlaybackBridge.pendingForegroundStart = false"))
    }

    @Test
    fun ytmOpenPlayerHandlesCollapsedBarAndMiniPlayerSupportsTapAndSwipeUp() {
        val js = resolveProjectFile("app/src/main/assets/extensions/luma_helper/youtube_clean.js").readText()
        val openIdx = js.indexOf("""if (msg.command === "ytm_open_player")""")
        val closeIdx = js.indexOf("""if (msg.command === "ytm_close_player")""", openIdx)
        assertTrue(openIdx >= 0 && closeIdx > openIdx)
        val openBlock = js.substring(openIdx, closeIdx)
        assertTrue("ytm_open_player must temporarily reveal collapsed bar", openBlock.contains("""setAttribute("data-luma-native-mini", "0")"""))
        assertTrue("ytm_open_player must search toggle button without requireUsable=true", openBlock.contains("""findYtMusicControl([".toggle-player-page-button"], false)"""))
        assertTrue("ytm_open_player must dispatch composed click for Polymer", openBlock.contains("composed: true"))
        assertTrue("ytm_open_player must include player page fallback", openBlock.contains("ytmusic-player-page"))

        val mini = resolveProjectFile("app/src/main/java/com/example/ui/components/YouTubeMusicMiniPlayerBar.kt").readText()
        assertTrue(mini.contains(".fillMaxHeight()"))
        assertTrue(mini.contains("detectVerticalDragGestures"))
        assertTrue(mini.contains("mini_player_open_button"))
        assertTrue(mini.contains("mini_player_prev_button"))
        assertTrue(mini.contains("mini_player_play_pause_button"))
        assertTrue(mini.contains("mini_player_next_button"))
        assertTrue(mini.contains("mini_player_close_button"))

        val main = resolveProjectFile("app/src/main/java/com/example/MainActivity.kt").readText()
        assertTrue(main.contains("AnimatedVisibility("))
        assertTrue(main.contains("GeckoEngineManager.sendVideoCommand(\"ytm_open_player\")"))
        assertTrue(main.contains("MediaPlaybackBridge.stopService(context)"))
    }

    @Test
    fun watchMovieOfflineSeriesBuildsAllSeasonsWithLocalStreamsForNextButton() {
        val ep1 = MovieOfflineVideoEntity(
            offlineKey = "show1::s1e1",
            itemId = "show1",
            title = "Test Show",
            episodeTitle = "Ep 1",
            seasonNumber = 1,
            episodeNumber = 1,
            localFilePath = "/tmp/fake_ep1.lumaoff",
            status = WatchOfflineStatus.COMPLETED,
            durationMs = 1_200_000L
        )
        val ep2 = ep1.copy(
            offlineKey = "show1::s1e2",
            episodeTitle = "Ep 2",
            episodeNumber = 2,
            localFilePath = "/tmp/fake_ep2.lumaoff"
        )
        val ep3Failed = ep1.copy(
            offlineKey = "show1::s1e3",
            episodeTitle = "Ep 3",
            episodeNumber = 3,
            status = WatchOfflineStatus.FAILED,
            localFilePath = "/tmp/fake_ep3.lumaoff"
        )

        val seasons = buildOfflineSeasonsForSeries(
            entities = listOf(ep2, ep3Failed, ep1),
            isPlayable = { it.status == WatchOfflineStatus.COMPLETED }
        )
        assertEquals(1, seasons.size)
        assertEquals(2, seasons.first().episodes.size)
        assertEquals(1, seasons.first().episodes[0].episodeNumber)
        assertEquals(2, seasons.first().episodes[1].episodeNumber)
        assertEquals(StreamKind.LOCAL_FILE, seasons.first().episodes[1].streams.first().kind)
        assertTrue(buildOfflineLocalStream(ep2).url.startsWith("file:"))

        val next = resolveAdjacentEpisode(seasons, seasons.first().episodes[0], +1)
        assertNotNull(next)
        assertEquals(2, next?.second?.episodeNumber)
        assertEquals(StreamKind.LOCAL_FILE, next?.second?.streams?.first()?.kind)

        val vmSrc = resolveProjectFile("app/src/main/java/com/example/watchmovie/ui/WatchMovieViewModel.kt").readText()
        assertTrue(vmSrc.contains("repository.findOfflineVideo(cacheKey)"))
        assertTrue(vmSrc.contains("isOfflineLocal = isLocal"))
        assertTrue(vmSrc.contains("is not downloaded for offline playback."))
        assertTrue(vmSrc.contains("repository.listOfflineVideosForItem(entity.itemId)"))
    }

    @Test
    fun changedFilesContainZeroEmDashesAndPreserveWrapBadgeRow() {
        val paths = listOf(
            "app/src/main/assets/extensions/luma_helper/youtube_clean.js",
            "app/src/main/java/com/example/ui/components/GeckoSurfaceContainer.kt",
            "app/src/main/java/com/example/media/MediaPlaybackService.kt",
            "app/src/main/java/com/example/ui/components/YouTubeMusicMiniPlayerBar.kt",
            "app/src/main/java/com/example/MainActivity.kt",
            "app/src/main/java/com/example/webapp/WebAppActivity.kt",
            "app/src/main/java/com/example/watchmovie/data/WatchMovieDao.kt",
            "app/src/main/java/com/example/watchmovie/data/WatchMovieRepository.kt",
            "app/src/main/java/com/example/watchmovie/ui/WatchMovieViewModel.kt"
        )
        paths.forEach { p ->
            assertFalse("Em dash found in $p", resolveProjectFile(p).readText().contains("\u2014"))
        }
        val detailSrc = resolveProjectFile("app/src/main/java/com/example/watchmovie/ui/WatchMovieDetailScreen.kt").readText()
        assertTrue(detailSrc.contains("WrapBadgeRow"))
    }
}
