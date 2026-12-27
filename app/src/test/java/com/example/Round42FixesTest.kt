package com.example

import com.example.core.LauncherShortcutAction
import com.example.core.LauncherShortcutPolicy
import com.example.core.MiniPlayerPolicy
import com.example.core.OfflineMediaPolicy
import com.example.core.YouTubeMusicPolicy
import com.example.update.AppUpdater
import com.example.update.ReleaseCheckOutcome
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

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Round42FixesTest {

    @Test
    fun versionAndFilterListUserAgentAreBumpedTo1239() {
        assertEquals(45, BuildConfig.VERSION_CODE)
        assertEquals("1.2.42", BuildConfig.VERSION_NAME)
        val gradle = File("build.gradle.kts").takeIf { it.exists() }
            ?: File("app/build.gradle.kts")
        val text = gradle.readText()
        assertTrue(text.contains("versionCode = 45"))
        assertTrue(text.contains("""versionName = "1.2.42""""))
        val flm = File("src/main/java/com/example/data/FilterListManager.kt").takeIf { it.exists() }
            ?: File("app/src/main/java/com/example/data/FilterListManager.kt")
        assertTrue(flm.readText().contains("LumaBrowser/1.2.42"))
    }

    @Test
    fun launcherShortcutsXmlManifestAndPolicyWorkCorrectly() {
        val shortcutsXml = File("src/main/res/xml/shortcuts.xml").takeIf { it.exists() }
            ?: File("app/src/main/res/xml/shortcuts.xml")
        val xml = shortcutsXml.readText()
        assertTrue(xml.contains("com.aistudio.lumabrowser.action.NEW_TAB"))
        assertTrue(xml.contains("com.aistudio.lumabrowser.action.PRIVATE_TAB"))
        assertTrue(xml.contains("com.aistudio.lumabrowser.k7m2vx"))
        assertTrue(xml.contains("com.example.MainActivity"))

        val manifest = File("src/main/AndroidManifest.xml").takeIf { it.exists() }
            ?: File("app/src/main/AndroidManifest.xml")
        assertTrue(manifest.readText().contains("android.app.shortcuts"))

        // Cold/warm New Tab opens normal tab without keyboard
        val newTab = LauncherShortcutPolicy.resolveDispatch(
            intentAction = LauncherShortcutAction.ACTION_NEW_TAB,
            alreadyConsumed = false,
            isFromRecentsHistory = false,
            isConfigurationRecreation = false
        )
        assertEquals(LauncherShortcutAction.NEW_TAB, newTab.action)
        assertTrue(newTab.shouldOpenTab)
        assertFalse(newTab.openPrivateSessionFlow)
        assertFalse(newTab.shouldFocusKeyboard)
        assertTrue(newTab.shouldConsumeIntent)

        // Private Tab opens private-session picker flow without keyboard
        val privateTab = LauncherShortcutPolicy.resolveDispatch(
            intentAction = LauncherShortcutAction.ACTION_PRIVATE_TAB,
            alreadyConsumed = false,
            isFromRecentsHistory = false,
            isConfigurationRecreation = false
        )
        assertEquals(LauncherShortcutAction.PRIVATE_TAB, privateTab.action)
        assertTrue(privateTab.shouldOpenTab)
        assertTrue(privateTab.openPrivateSessionFlow)
        assertFalse(privateTab.shouldFocusKeyboard)

        // Rotation / already consumed / recents history never duplicate tabs
        assertFalse(
            LauncherShortcutPolicy.resolveDispatch(
                LauncherShortcutAction.ACTION_NEW_TAB,
                alreadyConsumed = true,
                isFromRecentsHistory = false,
                isConfigurationRecreation = false
            ).shouldOpenTab
        )
        assertFalse(
            LauncherShortcutPolicy.resolveDispatch(
                LauncherShortcutAction.ACTION_PRIVATE_TAB,
                alreadyConsumed = false,
                isFromRecentsHistory = true,
                isConfigurationRecreation = false
            ).shouldOpenTab
        )
        assertFalse(
            LauncherShortcutPolicy.resolveDispatch(
                LauncherShortcutAction.ACTION_NEW_TAB,
                alreadyConsumed = false,
                isFromRecentsHistory = false,
                isConfigurationRecreation = true
            ).shouldOpenTab
        )
        assertNull(LauncherShortcutPolicy.resolveDispatch("android.intent.action.MAIN", false, false, false).action)
    }

    @Test
    fun youtubeCleanScriptHasNoForbiddenTokensAndFixesRootCauses() {
        val jsFile = File("src/main/assets/extensions/luma_helper/youtube_clean.js").takeIf { it.exists() }
            ?: File("app/src/main/assets/extensions/luma_helper/youtube_clean.js")
        val js = jsFile.readText()
        assertFalse(js.contains("setTimeout"))
        assertFalse(js.contains("setInterval"))
        assertFalse(js.contains("MutationObserver"))
        assertFalse(js.contains("isPremium"))
        assertFalse(js.contains("hasPremium"))
        assertTrue(js.contains("data-luma-native-mini"))
        assertTrue(js.contains("ytm_player_ui_state"))
        assertTrue(js.contains("ytm_save_offline_request"))
        assertTrue(js.contains("ytm_open_player"))
        assertTrue(js.contains("luma-ytm-save-offline-btn"))
        // Ensure crossfade no longer early-clicks nextBtn or zeroes volume on music.youtube.com
        assertFalse(js.contains("if (!isDucked) video.volume = 0;\n            nextBtn.click();"))
        // Ensure mid-song ad guard remains strict
        val adDecision = YouTubeMusicPolicy.evaluateYtMusicAdPlayback(
            isMusicYoutubeHost = true,
            hasAdShowingClass = true,
            hasAdInterruptingClass = true,
            hasActiveAdUiMarker = true,
            durationSec = 25.0
        )
        assertTrue(adDecision.isConfirmedAd)
        assertFalse(adDecision.shouldSeekToEnd)
        assertFalse(adDecision.shouldAdvanceQueue)
    }

    @Test
    fun miniPlayerPolicyGuaranteesZeroOverlapAndRespectsPowerAndMotion() {
        val b360 = MiniPlayerPolicy.computeMiniPlayerRowBudget(360)
        assertFalse(b360.hasOverlap)
        assertTrue(b360.textAreaMinDp >= 56)
        assertTrue(b360.buttonTouchDp >= 48)
        assertTrue(b360.showPrevButton)
        assertTrue(b360.showPlayPauseButton)
        assertTrue(b360.showNextButton)
        assertTrue(b360.showCloseButton)

        val b412 = MiniPlayerPolicy.computeMiniPlayerRowBudget(412)
        assertFalse(b412.hasOverlap)
        assertTrue(b412.showCloseButton)
        assertTrue(b412.textAreaMinDp > b360.textAreaMinDp)

        assertTrue(MiniPlayerPolicy.shouldAnimateVfx(isPlaying = true, isAppForeground = true, isPowerSaveMode = false, isReducedMotion = false))
        assertFalse(MiniPlayerPolicy.shouldAnimateVfx(isPlaying = false, isAppForeground = true, isPowerSaveMode = false, isReducedMotion = false))
        assertFalse(MiniPlayerPolicy.shouldAnimateVfx(isPlaying = true, isAppForeground = false, isPowerSaveMode = false, isReducedMotion = false))
        assertFalse(MiniPlayerPolicy.shouldAnimateVfx(isPlaying = true, isAppForeground = true, isPowerSaveMode = true, isReducedMotion = false))
        assertFalse(MiniPlayerPolicy.shouldAnimateVfx(isPlaying = true, isAppForeground = true, isPowerSaveMode = false, isReducedMotion = true))

        assertTrue(
            MiniPlayerPolicy.shouldShowNativeMiniPlayer(
                currentUrl = "https://music.youtube.com/watch?v=abc123",
                isActive = true,
                hasTitle = true,
                isPlayerPageExpanded = false,
                isFullscreenVideo = false,
                isOfflineLocalOwner = false
            )
        )
        assertFalse(
            MiniPlayerPolicy.shouldShowNativeMiniPlayer(
                currentUrl = "https://music.youtube.com/watch?v=abc123",
                isActive = true,
                hasTitle = true,
                isPlayerPageExpanded = true,
                isFullscreenVideo = false,
                isOfflineLocalOwner = false
            )
        )
        assertFalse(
            MiniPlayerPolicy.shouldShowNativeMiniPlayer(
                currentUrl = "https://example.com/",
                isActive = true,
                hasTitle = true,
                isPlayerPageExpanded = false,
                isFullscreenVideo = false,
                isOfflineLocalOwner = false
            )
        )
        assertTrue(
            MiniPlayerPolicy.shouldShowNativeMiniPlayer(
                currentUrl = "https://example.com/",
                isActive = true,
                hasTitle = true,
                isPlayerPageExpanded = true,
                isFullscreenVideo = false,
                isOfflineLocalOwner = true
            )
        )
    }

    @Test
    fun offlineMediaPolicyHonestyAndFormatting() {
        val drm = OfflineMediaPolicy.validateOfflineRequest(
            directAudioUrl = "https://cdn.example.com/song.mp3",
            isDrm = true,
            title = "Track"
        )
        assertFalse(drm.allowed)
        assertTrue(drm.reason.contains("DRM", ignoreCase = true))

        val blob = OfflineMediaPolicy.validateOfflineRequest(
            directAudioUrl = "blob:https://music.youtube.com/1234-5678",
            isDrm = false,
            title = "Track"
        )
        assertFalse(blob.allowed)
        assertTrue(blob.reason.isNotBlank())

        val direct = OfflineMediaPolicy.validateOfflineRequest(
            directAudioUrl = "https://cdn.example.com/song.m4a",
            isDrm = false,
            title = "My Song"
        )
        assertTrue(direct.allowed)

        assertEquals("ytm_abc123xy", OfflineMediaPolicy.buildTrackKey("A", "B", "https://music.youtube.com/watch?v=abc123XY&list=RD1"))
        assertEquals("2.5 MB", OfflineMediaPolicy.formatStorageSize((2.5 * 1024 * 1024).toLong()))
        assertEquals("m4a", OfflineMediaPolicy.inferExtensionFromMime("audio/mp4", "https://example.com/a"))
    }

    @Test
    fun versionJsonParsingIsBackwardCompatibleAndSupportsWhatsNew() {
        val oldJson = """{"versionCode":43,"versionName":"1.2.40","apk":"https://github.com/tamimpro/Luma-Browser/releases/download/latest/lumabrowser-debug.apk","commit":"abc1234"}"""
        val oldRes = AppUpdater.parseAndEvaluateVersionJson(oldJson, installedVersionCode = 42)
        assertTrue(oldRes is ReleaseCheckOutcome.Success)
        val oldRelease = (oldRes as ReleaseCheckOutcome.Success).release
        assertTrue(oldRelease.isUpdateAvailable)
        assertEquals(-1L, oldRelease.sizeBytes)
        assertTrue(oldRelease.whatsNew.isEmpty())

        val newJson = """{"versionCode":44,"versionName":"1.2.41","size":52428800,"apk":"https://github.com/tamimpro/Luma-Browser/releases/download/latest/lumabrowser-debug.apk","commit":"def5678","whatsNew":["Faster mini player VFX","Launcher shortcuts"]}"""
        val newRes = AppUpdater.parseAndEvaluateVersionJson(newJson, installedVersionCode = 42)
        assertTrue(newRes is ReleaseCheckOutcome.Success)
        val newRelease = (newRes as ReleaseCheckOutcome.Success).release
        assertEquals(52428800L, newRelease.sizeBytes)
        assertEquals(listOf("Faster mini player VFX", "Launcher shortcuts"), newRelease.whatsNew)

        val fallbackJson = """{"versionCode":45,"versionName":"1.2.42","sizeBytes":41943040,"apk":"https://github.com/tamimpro/Luma-Browser/releases/download/latest/lumabrowser-debug.apk","releaseNotes":"- Line one\n- Line two"}"""
        val fbRes = AppUpdater.parseAndEvaluateVersionJson(fallbackJson, installedVersionCode = 42)
        assertTrue(fbRes is ReleaseCheckOutcome.Success)
        val fbRelease = (fbRes as ReleaseCheckOutcome.Success).release
        assertEquals(41943040L, fbRelease.sizeBytes)
        assertEquals(listOf("Line one", "Line two"), fbRelease.whatsNew)
    }

    @Test
    fun workflowPublishesSizeAndWhatsNewWithoutExposingSecrets() {
        val wf = File(".github/workflows/android.yml").takeIf { it.exists() }
            ?: File("../.github/workflows/android.yml")
        assertNotNull(wf.takeIf { it.exists() })
        val text = wf.readText()
        assertTrue(text.contains("KEYSTORE_PASSPHRASE"))
        assertTrue(text.contains("debug.keystore.enc"))
        assertTrue(text.contains("\"size\":"))
        assertTrue(text.contains("\"whatsNew\":"))
    }
}
