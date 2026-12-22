package com.example

import com.example.core.SettingsCatalog
import com.example.core.SettingsGroup
import com.example.update.AppUpdater
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class Round19SettingsAndUpdateTest {

    private fun projectFile(relativePath: String): File {
        val direct = File(relativePath)
        if (direct.exists()) return direct
        val fromApp = File("..", relativePath)
        if (fromApp.exists()) return fromApp
        return direct
    }

    @Test
    fun `settings catalog exposes five logical groups with all required items and descriptions`() {
        assertEquals(
            listOf(
                SettingsGroup.GENERAL,
                SettingsGroup.APPEARANCE,
                SettingsGroup.PRIVACY_SECURITY,
                SettingsGroup.MEDIA_DOWNLOADS,
                SettingsGroup.UPDATES_ABOUT
            ),
            SettingsGroup.entries
        )

        val expectedIds = mapOf(
            SettingsGroup.GENERAL to setOf(
                "search_engine",
                "homepage_startup",
                "language",
                "confirm_before_exit",
                "firefox_addons"
            ),
            SettingsGroup.APPEARANCE to setOf(
                "theme_picker",
                "site_dark_mode",
                "text_size",
                "toolbar_url_bar",
                "reset_theme_defaults"
            ),
            SettingsGroup.PRIVACY_SECURITY to setOf(
                "privacy_level",
                "https_only",
                "secure_dns",
                "webrtc",
                "popups",
                "site_permissions",
                "site_controls",
                "clear_data"
            ),
            SettingsGroup.MEDIA_DOWNLOADS to setOf(
                "background_play",
                "crossfade",
                "audio_quality",
                "aod_vfx",
                "lock_screen_vfx",
                "download_manager",
                "download_location"
            ),
            SettingsGroup.UPDATES_ABOUT to setOf(
                "check_updates",
                "update_prompt_toggle",
                "app_version",
                "geckoview_version",
                "about_app"
            )
        )

        expectedIds.forEach { (group, ids) ->
            val actualIds = SettingsCatalog.itemsInGroup(group).map { it.id }.toSet()
            assertEquals("Mismatch in group $group", ids, actualIds)
        }

        // No duplicate IDs and every setting has clear title + description
        val allIds = SettingsCatalog.items.map { it.id }
        assertEquals(allIds.size, allIds.toSet().size)
        SettingsCatalog.items.forEach { item ->
            assertTrue("Blank title for ${item.id}", item.title.isNotBlank())
            assertTrue("Blank description for ${item.id}", item.description.isNotBlank())
        }

        // Destructive actions flagged explicitly
        val destructiveIds = SettingsCatalog.items.filter { it.isDestructive }.map { it.id }.toSet()
        assertEquals(setOf("clear_data", "reset_theme_defaults"), destructiveIds)
    }

    @Test
    fun `settings search filters across titles descriptions keywords and current values`() {
        val values = mapOf(
            "theme_picker" to "Nebula",
            "search_engine" to "DuckDuckGo",
            "secure_dns" to "Cloudflare"
        )

        assertTrue("secure_dns" in SettingsCatalog.visibleItemIds("doh", values))
        assertTrue("webrtc" in SettingsCatalog.visibleItemIds("webrtc", values))
        assertTrue("theme_picker" in SettingsCatalog.visibleItemIds("nebula", values))
        assertTrue("aod_vfx" in SettingsCatalog.visibleItemIds("aod vfx", values))
        assertTrue("crossfade" in SettingsCatalog.visibleItemIds("crossfade", values))
        assertTrue("geckoview_version" in SettingsCatalog.visibleItemIds("geckoview", values))
        assertTrue("search_engine" in SettingsCatalog.visibleItemIds("duckduckgo", values))

        val downloadMatches = SettingsCatalog.visibleItemIds("download", values)
        assertTrue("download_manager" in downloadMatches)
        assertTrue("download_location" in downloadMatches)

        // Multi-token search must match all tokens
        assertEquals(setOf("secure_dns"), SettingsCatalog.visibleItemIds("cloudflare dns", values))
        assertTrue(SettingsCatalog.visibleItemIds("no_such_setting_xyz", values).isEmpty())
        assertTrue(SettingsCatalog.visibleGroups("no_such_setting_xyz", values).isEmpty())

        // Blank query reveals all groups and items
        assertEquals(SettingsGroup.entries, SettingsCatalog.visibleGroups("   ", values))
        assertEquals(SettingsCatalog.items.size, SettingsCatalog.visibleItemIds("", values).size)
    }

    @Test
    fun `watch movie homepage keeps Continue Watching and removes Recently Watched Episodes`() {
        val catalogFile = projectFile("app/src/main/java/com/example/watchmovie/ui/WatchMovieCatalogScreen.kt")
        assertTrue("Expected WatchMovieCatalogScreen.kt to exist", catalogFile.exists())
        val content = catalogFile.readText()
        assertTrue(content.contains("Continue Watching"))
        assertFalse(
            "Recently Watched Episodes section must be removed from WatchMovieCatalogScreen",
            content.contains("Recently Watched Episodes", ignoreCase = true)
        )
        assertFalse(
            "Unused recentEpisodes parameter should be removed from WatchMovieCatalogScreen",
            content.contains("recentEpisodes")
        )
    }

    @Test
    fun `version bump updater url and zero em dashes remain clean for v1 1 17`() {
        val gradleFile = projectFile("app/build.gradle.kts")
        assertTrue("Expected app/build.gradle.kts to exist", gradleFile.exists())
        val gradleText = gradleFile.readText()
        assertTrue(gradleText.contains("versionCode = 26"))
        assertTrue(gradleText.contains("versionName = \"1.1.24\""))
        assertTrue(gradleText.contains("applicationId = \"com.aistudio.lumabrowser.k7m2vx\""))

        assertEquals(
            "https://github.com/tamimpro/Luma-Browser/releases/download/latest/version.json",
            AppUpdater.VERSION_JSON_URL
        )
        assertFalse(AppUpdater.VERSION_JSON_URL.contains("api.github.com"))

        val touchedFiles = listOf(
            "app/src/main/java/com/example/core/SettingsOrganization.kt",
            "app/src/main/java/com/example/ui/screens/SettingsComponents.kt",
            "app/src/main/java/com/example/ui/screens/SettingsAndAddonsScreens.kt",
            "app/src/main/java/com/example/update/UpdateEntryPromptPolicy.kt",
            "app/src/main/java/com/example/watchmovie/ui/WatchMovieCatalogScreen.kt",
            "app/src/main/java/com/example/watchmovie/ui/WatchMovieRoot.kt",
            "app/src/main/java/com/example/ui/dialogs/BrowserDialogs.kt"
        )
        touchedFiles.forEach { rel ->
            val file = projectFile(rel)
            assertTrue("Missing file $rel", file.exists())
            assertFalse(
                "Literal em dash found in $rel",
                file.readText().contains('\u2014')
            )
        }
    }
}
