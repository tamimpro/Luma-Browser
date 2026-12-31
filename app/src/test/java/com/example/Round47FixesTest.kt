package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.example.watchmovie.data.WatchMoviePrefsState
import com.example.watchmovie.data.WatchOfflineNotificationHelper
import com.example.watchmovie.model.StreamKind
import com.example.watchmovie.model.WatchEpisode
import com.example.watchmovie.model.WatchMediaDetail
import com.example.watchmovie.model.WatchMediaItem
import com.example.watchmovie.model.WatchMediaType
import com.example.watchmovie.model.WatchSeason
import com.example.watchmovie.model.WatchStreamSource
import com.example.watchmovie.ui.WatchMovieDetailScreen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Round47FixesTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun readProjectFile(path: String): String {
        val f = File(path).takeIf { it.exists() } ?: File("../$path")
        assertTrue("Expected file to exist: $path", f.exists())
        return f.readText()
    }

    @Test
    fun versionIsBumpedTo1244Code47() {
        assertEquals(49, BuildConfig.VERSION_CODE)
        assertEquals("1.2.46", BuildConfig.VERSION_NAME)
        val gradle = readProjectFile("app/build.gradle.kts")
        assertTrue(gradle.contains("versionCode = 49"))
        assertTrue(gradle.contains("""versionName = "1.2.46""""))
        assertTrue(gradle.contains("""applicationId = "com.aistudio.lumabrowser.k7m2vx""""))
        val flm = readProjectFile("app/src/main/java/com/example/data/FilterListManager.kt")
        assertTrue(flm.contains("LumaBrowser/1.2.46"))
    }

    @Test
    fun watchMovieUsesZeroFlowRowOrExperimentalLayoutApi() {
        val rootDir = File("app/src/main/java/com/example/watchmovie").takeIf { it.exists() }
            ?: File("src/main/java/com/example/watchmovie")
        assertTrue(rootDir.exists())
        val offenders = rootDir.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .filter {
                val txt = it.readText()
                txt.contains("FlowRow") || txt.contains("FlowColumn") || txt.contains("ExperimentalLayoutApi")
            }
            .map { it.name }
            .toList()
        assertTrue("Found binary-unsafe FlowRow/ExperimentalLayoutApi in: $offenders", offenders.isEmpty())

        val detailSrc = readProjectFile("app/src/main/java/com/example/watchmovie/ui/WatchMovieDetailScreen.kt")
        assertTrue(detailSrc.contains("WrapBadgeRow("))
    }

    @Test
    fun watchMovieDetailScreenRendersSeriesWithDuplicateKeysAndRetryWithoutCrashing() {
        val item = WatchMediaItem(
            id = "series_1",
            title = "Gopal Bhar (2026) S02 Bangla",
            detailUrl = "https://movies.example.org/gopal-bhar-s02/",
            sourceHost = "movies.example.org",
            mediaType = WatchMediaType.SERIES,
            year = "2026",
            quality = "1080p",
            language = "Bangla",
            rating = "8.7",
            ottPlatform = "SonyLIV",
            genres = listOf("Comedy", "Family")
        )
        val ep1 = WatchEpisode(
            id = "dup_ep_1",
            seasonNumber = 1,
            episodeNumber = 1,
            title = "Episode One",
            episodeUrl = item.detailUrl,
            streams = listOf(
                WatchStreamSource("st1", "HD", "https://cdn.example.org/ep1.m3u8", StreamKind.DIRECT_PLAYABLE)
            )
        )
        val ep1Dup = ep1.copy(title = "Episode One Duplicate")
        val ep2 = WatchEpisode(
            id = "ep_2",
            seasonNumber = 1,
            episodeNumber = 2,
            title = "Episode Two",
            episodeUrl = item.detailUrl,
            streams = listOf(
                WatchStreamSource("st2", "HD", "https://cdn.example.org/ep2.m3u8", StreamKind.DIRECT_PLAYABLE)
            )
        )
        val rel = item.copy(id = "rel_1", title = "Related Show")
        val detail = WatchMediaDetail(
            item = item,
            synopsis = "Classic comedy series.",
            runtime = "24m",
            streams = ep1.streams,
            seasons = listOf(WatchSeason(1, "Season 1", listOf(ep1, ep1Dup, ep2))),
            relatedItems = listOf(rel, rel)
        )
        var retried = false
        composeRule.setContent {
            WatchMovieDetailScreen(
                baseItem = item,
                detail = detail,
                isLoading = false,
                errorMessage = "Temporary network hiccup",
                isInMyList = false,
                prefs = WatchMoviePrefsState(),
                progressMap = emptyMap(),
                onBack = {},
                onToggleMyList = {},
                onPlayStream = { _, _, _, _, _ -> },
                onOpenDirectUrl = {},
                onUpdateAutoplay = {},
                onOpenRelated = {},
                onRetryDetail = { retried = true }
            )
        }

        composeRule.onNodeWithTag("watch_movie_detail_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("watch_detail_poster").assertIsDisplayed()
        composeRule.onNodeWithTag("watch_detail_error_card").assertIsDisplayed()
        composeRule.onNodeWithText("2026").assertIsDisplayed()
        composeRule.onNodeWithText("1080p").assertIsDisplayed()
        composeRule.onNodeWithTag("watch_detail_retry_button").performClick()
        assertTrue(retried)
    }

    @Test
    fun startupNotificationPermissionAndOfflineNotificationHooksAreWired() {
        val main = readProjectFile("app/src/main/java/com/example/MainActivity.kt")
        assertTrue(main.contains("startupNotifPermLauncher"))
        assertTrue(main.contains("Manifest.permission.POST_NOTIFICATIONS"))
        assertTrue(main.contains("shouldShowRequestPermissionRationale"))
        assertTrue(main.contains("main_startup_notif_dialog"))
        assertTrue(main.contains("WatchOfflineNotificationHelper.EXTRA_OPEN_WATCH_OFFLINE"))
        assertTrue(main.contains("openOfflineNonce = openWatchOfflineNonce"))

        val offlineMgr = readProjectFile("app/src/main/java/com/example/watchmovie/data/WatchMovieOfflineManager.kt")
        assertTrue(offlineMgr.contains("WatchOfflineNotificationHelper.showProgress"))
        assertTrue(offlineMgr.contains("WatchOfflineNotificationHelper.showPaused"))
        assertTrue(offlineMgr.contains("WatchOfflineNotificationHelper.showCompleted"))
        assertTrue(offlineMgr.contains("WatchOfflineNotificationHelper.showFailed"))
        assertTrue(offlineMgr.contains("WatchOfflineNotificationHelper.cancel"))

        val helper = readProjectFile("app/src/main/java/com/example/media/BatteryOptimizationHelper.kt")
        assertTrue(helper.contains("fun hasNotificationPermission(context: Context): Boolean"))

        val idA = WatchOfflineNotificationHelper.notificationId("movie_alpha")
        val idB = WatchOfflineNotificationHelper.notificationId("movie_beta")
        assertTrue(idA >= 52000 && idB >= 52000)
    }

    @Test
    fun modifiedRound47FilesContainNoEmDashes() {
        val files = listOf(
            "app/src/main/java/com/example/ui/screens/SettingsComponents.kt",
            "app/src/main/java/com/example/watchmovie/ui/WatchMovieDetailScreen.kt",
            "app/src/main/java/com/example/watchmovie/ui/WatchMovieCatalogScreen.kt",
            "app/src/main/java/com/example/watchmovie/ui/WatchMovieSearchAndLibraryScreens.kt",
            "app/src/main/java/com/example/watchmovie/ui/WatchMovieRoot.kt",
            "app/src/main/java/com/example/watchmovie/data/WatchOfflineNotificationHelper.kt",
            "app/src/main/java/com/example/watchmovie/data/WatchMovieOfflineManager.kt",
            "app/src/main/java/com/example/media/BatteryOptimizationHelper.kt",
            "app/src/main/java/com/example/MainActivity.kt",
            "app/src/test/java/com/example/Round47FixesTest.kt"
        )
        files.forEach { path ->
            assertFalse("Unexpected em dash in $path", readProjectFile(path).contains('\u2014'))
        }
    }
}
