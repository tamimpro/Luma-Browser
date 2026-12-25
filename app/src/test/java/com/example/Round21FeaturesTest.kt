package com.example

import com.example.core.BrowserTab
import com.example.core.DefaultBrowserHelper
import com.example.core.DefaultBrowserStatus
import com.example.core.ExternalLinkPlan
import com.example.core.ExternalLinkPolicy
import com.example.core.SettingsCatalog
import com.example.core.SettingsGroup
import com.example.core.TabClusterState
import com.example.core.TipAction
import com.example.core.TipCatalog
import com.example.data.BrowserRepository
import com.example.data.ShortcutEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class Round21FeaturesTest {

    private fun projectFile(relativePath: String): File {
        val direct = File(relativePath)
        if (direct.exists()) return direct
        val fromApp = File("..", relativePath)
        if (fromApp.exists()) return fromApp
        return direct
    }

    @Test
    fun `default browser status and RoleManager API gate work accurately`() {
        assertEquals(DefaultBrowserStatus.DEFAULT, DefaultBrowserHelper.resolveStatus(true))
        assertEquals("Default browser", DefaultBrowserHelper.resolveStatus(true).label)
        assertEquals(DefaultBrowserStatus.NOT_DEFAULT, DefaultBrowserHelper.resolveStatus(false))
        assertEquals("Not default", DefaultBrowserHelper.resolveStatus(false).label)
        assertFalse(DefaultBrowserHelper.isRoleManagerSupported(28))
        assertTrue(DefaultBrowserHelper.isRoleManagerSupported(29))
        assertTrue(DefaultBrowserHelper.isRoleManagerSupported(36))
    }

    @Test
    fun `external link policy preserves existing tabs respects private mode and reuses exact or blank normal tab`() {
        assertTrue(ExternalLinkPolicy.isSupportedExternalScheme("https://example.com/path"))
        assertTrue(ExternalLinkPolicy.isSupportedExternalScheme("http://example.com"))
        assertTrue(ExternalLinkPolicy.isSupportedExternalScheme("ftp://files.example.com"))
        assertTrue(ExternalLinkPolicy.isSupportedExternalScheme("ftps://files.example.com"))
        assertFalse(ExternalLinkPolicy.isSupportedExternalScheme("javascript:alert(1)"))
        assertFalse(ExternalLinkPolicy.isSupportedExternalScheme("content://media/1"))
        assertFalse(ExternalLinkPolicy.isSupportedExternalScheme(""))

        val normalHome = BrowserTab(id = "home", url = "", isPrivate = false)
        val normalSite = BrowserTab(id = "site1", url = "https://example.com/a", isPrivate = false)
        val privateHome = BrowserTab(id = "priv_home", url = "", isPrivate = true)
        val privateSameUrl = BrowserTab(id = "priv_same", url = "https://example.com/target", isPrivate = true)

        // Exact normal match reuses that tab
        val matchCluster = TabClusterState(
            tabs = listOf(normalSite, privateSameUrl),
            groups = emptyList(),
            activeTabId = "site1"
        )
        assertEquals(
            ExternalLinkPlan.ReuseExistingTab("site1"),
            ExternalLinkPolicy.decide(matchCluster, "https://example.com/a")
        )

        // Blank normal homepage active tab is reused cleanly
        val blankNormalCluster = TabClusterState(
            tabs = listOf(normalHome, normalSite),
            groups = emptyList(),
            activeTabId = "home"
        )
        assertEquals(
            ExternalLinkPlan.ReuseBlankTab("home"),
            ExternalLinkPolicy.decide(blankNormalCluster, "https://example.com/new")
        )

        // Private active tab (even blank or same URL) MUST NOT be reused; opens new normal tab
        val privateActiveCluster = TabClusterState(
            tabs = listOf(normalSite, privateHome, privateSameUrl),
            groups = emptyList(),
            activeTabId = "priv_home"
        )
        assertEquals(
            ExternalLinkPlan.OpenNewNormalTab,
            ExternalLinkPolicy.decide(privateActiveCluster, "https://example.com/target")
        )

        // Active non-blank normal tab opens a new normal tab without losing it
        val busyNormalCluster = TabClusterState(
            tabs = listOf(normalSite),
            groups = emptyList(),
            activeTabId = "site1"
        )
        assertEquals(
            ExternalLinkPlan.OpenNewNormalTab,
            ExternalLinkPolicy.decide(busyNormalCluster, "https://example.org/")
        )
    }

    @Test
    fun `settings search finds default browser and tips directly on Settings hub`() {
        assertEquals(null, SettingsCatalog.itemById("default_browser"))
        listOf("default", "browser", "link").forEach { query ->
            assertTrue(
                "Expected top-level default browser match for '$query'",
                SettingsCatalog.matchesTopLevelDefaultBrowser(query, "Not default")
            )
        }

        assertEquals(null, SettingsCatalog.itemById("tips"))
        listOf("tips", "guide", "help").forEach { query ->
            assertTrue("Expected top-level tips match for '$query'", SettingsCatalog.matchesTopLevelTips(query))
        }
        val hubText = projectFile("app/src/main/java/com/example/ui/screens/SettingsAndAddonsScreens.kt").readText()
        assertTrue(hubText.contains("key = \"hub_default_browser_row\""))
        assertTrue(hubText.contains("tag = \"default_browser_row\""))
        assertTrue(hubText.contains("key = \"hub_tips_row\""))
        assertTrue(hubText.contains("tag = \"open_tips_button\""))
        val generalSubText = projectFile("app/src/main/java/com/example/ui/screens/SettingsSubPagesGeneral.kt").readText()
        assertFalse("Default browser must not be nested in GeneralSettingsPage", generalSubText.contains("default_browser_row"))
        assertFalse("Tips must not be nested in UpdatesAboutSettingsPage", generalSubText.contains("open_tips_button"))
    }

    @Test
    fun `tip catalog covers all 15 real features has valid targets and resumes sensibly`() {
        val tips = TipCatalog.tips
        assertEquals(15, tips.size)
        val ids = tips.map { it.id }.toSet()
        val requiredIds = setOf(
            "tab_groups", "private_tabs", "ad_blocking", "popup_bypass",
            "background_play", "fullscreen_gestures", "download_manager",
            "secure_dns", "themes", "settings_search", "update_prompt",
            "default_browser", "ftp_browser", "aod_vfx", "exit_warning"
        )
        assertEquals(requiredIds, ids)

        val validSettingIds = SettingsCatalog.items.map { it.id }.toSet()
        tips.forEach { tip ->
            assertTrue(tip.title.isNotBlank())
            assertTrue(tip.description.isNotBlank())
            assertFalse("Em dash in tip ${tip.id}", tip.title.contains('\u2014') || tip.description.contains('\u2014'))
            assertFalse("Placeholder text in tip ${tip.id}", tip.description.contains("lorem", ignoreCase = true))
            val action = tip.action
            if (action != null) {
                assertFalse("Missing actionLabel for ${tip.id}", tip.actionLabel.isNullOrBlank())
            }
            if (action is TipAction.OpenSettingsItem) {
                assertTrue("Tip ${tip.id} targets missing setting ${action.itemId}", action.itemId in validSettingIds)
                assertEquals(action.group, SettingsCatalog.itemById(action.itemId)?.group)
            }
        }

        // Honest: no fake action button for fullscreen gestures or FTP browser
        assertEquals(null, tips.first { it.id == "fullscreen_gestures" }.action)
        assertEquals(null, tips.first { it.id == "ftp_browser" }.action)

        // Resume logic
        assertEquals(0, TipCatalog.initialPageFor(-1))
        assertEquals(0, TipCatalog.initialPageFor(0))
        assertEquals(4, TipCatalog.initialPageFor(4))
        assertEquals(0, TipCatalog.initialPageFor(tips.lastIndex))
        assertEquals(0, TipCatalog.initialPageFor(99))
    }

    @Test
    fun `bd tickets kept without railway and railway removal helper targets only railway host`() {
        val existing = listOf(
            ShortcutEntity(id = 1, title = "YouTube", url = "https://m.youtube.com", sortOrder = 0),
            ShortcutEntity(id = 2, title = "Custom Site", url = "https://my.example.org", sortOrder = 15)
        )
        val missing = BrowserRepository.computeMissingBdTravelShortcuts(existing)
        assertEquals(1, missing.size)
        assertEquals("BD Tickets", missing[0].title)
        assertEquals("https://bdtickets.com/", missing[0].url)
        assertEquals(16, missing[0].sortOrder)
        assertTrue(missing[0].faviconUrl.contains("bdtickets.com"))

        // Deduplicates when BD Tickets is already present
        val withOne = existing + ShortcutEntity(id = 3, title = "My BD Tickets", url = "https://www.bdtickets.com/bus", sortOrder = 20)
        assertTrue(BrowserRepository.computeMissingBdTravelShortcuts(withOne).isEmpty())

        // Railway removal matches only eticket.railway.gov.bd and never touches BD Tickets or custom shortcuts
        val mixed = withOne + listOf(
            ShortcutEntity(id = 4, title = "Bangladesh Railway e-ticket", url = "https://eticket.railway.gov.bd/", sortOrder = 21),
            ShortcutEntity(id = 5, title = "Rail News", url = "https://news.example.com/railway", sortOrder = 22)
        )
        assertEquals(listOf(4L), BrowserRepository.findBangladeshRailwayShortcutIds(mixed))
        val remaining = mixed.filterNot { it.id in BrowserRepository.findBangladeshRailwayShortcutIds(mixed) }
        // Idempotent second pass removes nothing
        assertTrue(BrowserRepository.findBangladeshRailwayShortcutIds(remaining).isEmpty())
    }

    @Test
    fun `manifest intent filters shortcut label wrapping zero em dashes and version 1_1_21`() {
        val manifest = projectFile("app/src/main/AndroidManifest.xml").readText()
        assertTrue(manifest.contains("android.intent.action.VIEW"))
        assertTrue(manifest.contains("android.intent.category.BROWSABLE"))
        assertTrue(manifest.contains("<data android:scheme=\"http\" />"))
        assertTrue(manifest.contains("<data android:scheme=\"https\" />"))
        // Verify http/https filter is separate from ftp/ftps for reliable RoleManager qualification
        val viewFilters = Regex("<intent-filter>.*?</intent-filter>", RegexOption.DOT_MATCHES_ALL)
            .findAll(manifest)
            .map { it.value }
            .filter { it.contains("android.intent.action.VIEW") }
            .toList()
        assertTrue(
            "Expected dedicated http/https intent filter without ftp mixed in",
            viewFilters.any { it.contains("scheme=\"http\"") && it.contains("scheme=\"https\"") && !it.contains("scheme=\"ftp\"") }
        )

        val homeText = projectFile("app/src/main/java/com/example/ui/screens/HomepageScreen.kt").readText()
        assertTrue(homeText.contains("maxLines = 3"))

        val gradleText = projectFile("app/build.gradle.kts").readText()
        assertTrue(gradleText.contains("versionCode = 37"))
        assertTrue(gradleText.contains("versionName = \"1.1.35\""))
        assertTrue(gradleText.contains("applicationId = \"com.aistudio.lumabrowser.k7m2vx\""))

        val checkedFiles = listOf(
            "app/src/main/java/com/example/core/DefaultBrowserHelper.kt",
            "app/src/main/java/com/example/core/TipsData.kt",
            "app/src/main/java/com/example/core/SettingsOrganization.kt",
            "app/src/main/java/com/example/ui/screens/TipsScreen.kt",
            "app/src/main/java/com/example/ui/screens/SettingsSubPagesGeneral.kt",
            "app/src/main/java/com/example/ui/screens/SettingsAndAddonsScreens.kt",
            "app/src/main/java/com/example/data/BrowserRepository.kt"
        )
        checkedFiles.forEach { path ->
            val text = projectFile(path).readText()
            assertFalse("Em dash found in $path", text.contains('\u2014'))
        }

        val tipsScreenText = projectFile("app/src/main/java/com/example/ui/screens/TipsScreen.kt").readText()
        assertFalse("Avoid FlowRow binary mismatch", tipsScreenText.contains("FlowRow("))
    }
}
