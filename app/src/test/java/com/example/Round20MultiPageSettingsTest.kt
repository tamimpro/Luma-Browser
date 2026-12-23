package com.example

import com.example.core.SettingsCatalog
import com.example.core.SettingsGroup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class Round20MultiPageSettingsTest {

    private fun projectFile(relativePath: String): File {
        val direct = File(relativePath)
        if (direct.exists()) return direct
        val fromApp = File("..", relativePath)
        if (fromApp.exists()) return fromApp
        return direct
    }

    @Test
    fun `ranked search accurately matches real features without false themes or engines`() {
        val values = mapOf(
            "theme_picker" to "Nebula",
            "search_engine" to "Google",
            "secure_dns" to "Cloudflare",
            "audio_quality" to "Custom"
        )

        // "custom" legitimately matches Custom DoH and Custom EQ preset, NOT theme_picker
        val customIds = SettingsCatalog.search("custom", values).map { it.item.id }.toSet()
        assertTrue("secure_dns" in customIds)
        assertTrue("audio_quality" in customIds)
        assertFalse("theme_picker must not falsely match 'custom'", "theme_picker" in customIds)

        // "custom theme" returns empty honestly because there is no custom theme editor
        assertTrue(SettingsCatalog.search("custom theme", values).isEmpty())

        // All real themes match theme_picker
        listOf("nebula", "galaxy", "planet surface", "deep space", "aurora sky", "lunar light", "amoled", "dynamic").forEach { term ->
            assertTrue("Expected theme_picker for '$term'", "theme_picker" in SettingsCatalog.visibleItemIds(term, values))
        }

        // Real search engines match; removed fake keywords (bing/ecosia) do not match
        assertTrue("search_engine" in SettingsCatalog.visibleItemIds("startpage", values))
        assertTrue("search_engine" in SettingsCatalog.visibleItemIds("wikipedia", values))
        assertFalse("bing" in SettingsCatalog.visibleItemIds("bing", values))
        assertFalse("ecosia" in SettingsCatalog.visibleItemIds("ecosia", values))

        // Real DoH providers match; removed fake keyword (adguard) does not match
        assertTrue("secure_dns" in SettingsCatalog.visibleItemIds("nextdns", values))
        assertTrue("secure_dns" in SettingsCatalog.visibleItemIds("quad9", values))
        assertTrue(SettingsCatalog.visibleItemIds("adguard", values).isEmpty())

        // Updates category is searchable
        val updateMatches = SettingsCatalog.search("updates", values).map { it.item.group }.toSet()
        assertTrue(SettingsGroup.UPDATES_ABOUT in updateMatches)

        // Exact title match ranks first
        val dnsResults = SettingsCatalog.search("Search engine", values)
        assertEquals("search_engine", dnsResults.first().item.id)
    }

    @Test
    fun `read only info rows and destructive rows are accurately flagged`() {
        val readOnlyIds = SettingsCatalog.items.filter { it.isReadOnly }.map { it.id }.toSet()
        assertEquals(
            setOf("homepage_startup", "language", "toolbar_url_bar", "download_location", "app_version", "geckoview_version"),
            readOnlyIds
        )

        val dangerIds = SettingsCatalog.items.filter { it.isDestructive }.map { it.id }.toSet()
        assertEquals(setOf("clear_data", "reset_theme_defaults"), dangerIds)
    }

    @Test
    fun `multi page architecture removes accordion uses BackHandler and keeps zero em dashes`() {
        val hostFile = projectFile("app/src/main/java/com/example/ui/screens/SettingsAndAddonsScreens.kt")
        val componentsFile = projectFile("app/src/main/java/com/example/ui/screens/SettingsComponents.kt")
        val generalFile = projectFile("app/src/main/java/com/example/ui/screens/SettingsSubPagesGeneral.kt")
        val privacyMediaFile = projectFile("app/src/main/java/com/example/ui/screens/SettingsSubPagesPrivacyMedia.kt")
        val catalogFile = projectFile("app/src/main/java/com/example/core/SettingsOrganization.kt")

        val hostText = hostFile.readText()
        assertTrue(hostText.contains("AnimatedContent"))
        assertTrue(hostText.contains("BackHandler(enabled = activeGroup != null)"))
        assertTrue(hostText.contains("SettingsCategoryCard"))
        assertTrue(hostText.contains("SettingsSearchResultCard"))
        assertFalse("Old one-page accordion state must be removed", hostText.contains("expandedGroups"))
        assertFalse("Old chip jump bar must be removed", hostText.contains("settings_jump_"))

        val genText = generalFile.readText()
        assertTrue(genText.contains("GeneralSettingsPage"))
        assertTrue(genText.contains("AppearanceSettingsPage"))
        assertTrue(genText.contains("UpdatesAboutSettingsPage"))

        val pmText = privacyMediaFile.readText()
        assertTrue(pmText.contains("PrivacySecuritySettingsPage"))
        assertTrue(pmText.contains("MediaDownloadsSettingsPage"))
        assertTrue(pmText.contains("Unavailable:"))

        val compText = componentsFile.readText()
        assertTrue(compText.contains("SettingsStickySectionHeader"))
        assertTrue(compText.contains("SettingsInfoRow"))
        assertTrue(compText.contains("Fixed"))
        assertTrue(compText.contains("private fun WrapBadgeRow"))
        assertFalse("Avoid FlowRow binary mismatch", compText.contains("FlowRow("))
        assertFalse("Avoid ExperimentalLayoutApi import", compText.contains("import androidx.compose.foundation.layout.ExperimentalLayoutApi"))

        listOf(hostFile, componentsFile, generalFile, privacyMediaFile, catalogFile).forEach { file ->
            assertFalse("Em dash found in ${file.path}", file.readText().contains('\u2014'))
        }

        val gradleText = projectFile("app/build.gradle.kts").readText()
        assertTrue(gradleText.contains("versionCode = 30"))
        assertTrue(gradleText.contains("versionName = \"1.1.28\""))
        assertTrue(gradleText.contains("applicationId = \"com.aistudio.lumabrowser.k7m2vx\""))
    }
}
