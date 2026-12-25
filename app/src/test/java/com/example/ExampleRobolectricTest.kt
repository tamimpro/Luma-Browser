package com.example

import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.core.BrowserSettings
import com.example.core.PrivacyLevel
import com.example.data.BrowserRepository
import com.example.data.LumaDatabase
import com.example.data.SettingsStore
import com.example.engine.GeckoEngineManager
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.mozilla.geckoview.ContentBlocking
import org.mozilla.geckoview.GeckoRuntimeSettings
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @Test
    fun `read app name from context`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("LumaBrowser", appName)
    }

    @Test
    fun `gecko runtime settings accepts 100 percent zoom without throwing`() {
        val built = GeckoRuntimeSettings.Builder()
            .automaticFontSizeAdjustment(false)
            .fontSizeFactor(1.0f)
            .build()
        assertFalse(built.automaticFontSizeAdjustment)
        assertEquals(1.0f, built.fontSizeFactor, 0.001f)
    }

    @Test
    fun `default mobile user agent matches Firefox GeckoView without custom app tokens`() {
        val ua = GeckoEngineManager.getDefaultMobileUserAgent()
        assertTrue("Unexpected UA: $ua", ua.contains("Mobile; rv:162.0"))
        assertTrue("Unexpected UA: $ua", ua.contains("Gecko/162.0 Firefox/162.0"))
        assertFalse(ua.contains("LumaBrowser"))
        assertFalse(ua.contains("Headless"))
    }

    @Test
    fun `resolveSystemLocaleTags reflects system default locale`() {
        val previous = Locale.getDefault()
        try {
            Locale.setDefault(Locale("bn", "BD"))
            val tags = GeckoEngineManager.resolveSystemLocaleTags().toList()
            assertTrue("Expected bn-BD in $tags", tags.contains("bn-BD"))
            assertTrue("Expected bn fallback in $tags", tags.contains("bn"))
        } finally {
            Locale.setDefault(previous)
        }
    }

    @Test
    fun `room migration 2 to 3 preserves existing user records and seeds google site control`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "migration_test_v2_v3.db"
        context.deleteDatabase(dbName)

        val callback = object : SupportSQLiteOpenHelper.Callback(2) {
            override fun onCreate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS bookmarks (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, title TEXT NOT NULL, url TEXT NOT NULL, createdAt INTEGER NOT NULL)"
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS history (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, title TEXT NOT NULL, url TEXT NOT NULL, visitedAt INTEGER NOT NULL)"
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS downloads (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, fileName TEXT NOT NULL, url TEXT NOT NULL, mimeType TEXT NOT NULL, bytesDownloaded INTEGER NOT NULL, totalBytes INTEGER NOT NULL, status TEXT NOT NULL, localUri TEXT NOT NULL, createdAt INTEGER NOT NULL)"
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS shortcuts (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, title TEXT NOT NULL, url TEXT NOT NULL, sortOrder INTEGER NOT NULL, isAstronomy INTEGER NOT NULL, faviconUrl TEXT NOT NULL DEFAULT '')"
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS tab_groups (id TEXT NOT NULL PRIMARY KEY, name TEXT NOT NULL, colorId TEXT NOT NULL, isCollapsed INTEGER NOT NULL, createdAt INTEGER NOT NULL)"
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS saved_tabs (id TEXT NOT NULL PRIMARY KEY, url TEXT NOT NULL, title TEXT NOT NULL, groupId TEXT, isPinned INTEGER NOT NULL, desktopMode INTEGER NOT NULL, textZoomPercent INTEGER NOT NULL, thumbnailPath TEXT, sortOrder INTEGER NOT NULL, createdAt INTEGER NOT NULL)"
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS site_permissions (host TEXT NOT NULL, permissionType TEXT NOT NULL, granted INTEGER NOT NULL, updatedAt INTEGER NOT NULL, PRIMARY KEY(host, permissionType))"
                )
                db.execSQL("INSERT INTO bookmarks (title, url, createdAt) VALUES ('NASA', 'https://www.nasa.gov', 1000)")
            }

            override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
        }

        val config = SupportSQLiteOpenHelper.Configuration.builder(context)
            .name(dbName)
            .callback(callback)
            .build()
        val helper = FrameworkSQLiteOpenHelperFactory().create(config)
        val v2Db = helper.writableDatabase
        LumaDatabase.MIGRATION_2_3.migrate(v2Db)

        v2Db.query("SELECT title, url FROM bookmarks").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals("NASA", cursor.getString(0))
            assertEquals("https://www.nasa.gov", cursor.getString(1))
        }

        v2Db.query("SELECT host, cookiesAllowed, trackingPolicy, desktopMode FROM site_settings WHERE host = 'google.com'").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals("google.com", cursor.getString(0))
            assertEquals(1, cursor.getInt(1))
            assertEquals("standard", cursor.getString(2))
            assertEquals(0, cursor.getInt(3))
        }
        v2Db.close()
        context.deleteDatabase(dbName)
    }

    @Test
    fun `balanced content blocking uses default ETP with AD flag and narrow query strip allowlist`() {
        val balanced = GeckoEngineManager.buildContentBlockingSettings(
            BrowserSettings(privacyLevel = PrivacyLevel.BALANCED)
        )
        assertEquals(ContentBlocking.EtpLevel.DEFAULT, balanced.enhancedTrackingProtectionLevel)
        assertTrue(
            "Balanced mode must keep AntiTracking.AD enabled",
            (balanced.antiTrackingCategories and ContentBlocking.AntiTracking.AD) != 0
        )
        assertEquals(0, balanced.antiTrackingCategories and ContentBlocking.AntiTracking.FINGERPRINTING)
        assertEquals(
            ContentBlocking.CookieBehavior.ACCEPT_FIRST_PARTY_AND_ISOLATE_OTHERS,
            balanced.cookieBehavior
        )
        assertEquals(
            ContentBlocking.CookieBehavior.ACCEPT_FIRST_PARTY_AND_ISOLATE_OTHERS,
            balanced.cookieBehaviorPrivateMode
        )
        assertTrue(balanced.queryParameterStrippingEnabled)
        assertTrue(balanced.queryParameterStrippingPrivateBrowsingEnabled)
        assertEquals(
            listOf(
                "www.google.com",
                "accounts.google.com",
                "www.gstatic.com",
                "ssl.gstatic.com",
                "fonts.gstatic.com",
                "recaptcha.net",
                "www.recaptcha.net"
            ),
            balanced.queryParameterStrippingAllowList.toList()
        )

        val strict = GeckoEngineManager.buildContentBlockingSettings(
            BrowserSettings(privacyLevel = PrivacyLevel.STRICT)
        )
        assertEquals(ContentBlocking.EtpLevel.STRICT, strict.enhancedTrackingProtectionLevel)
        assertTrue((strict.antiTrackingCategories and ContentBlocking.AntiTracking.AD) != 0)
        assertTrue((strict.antiTrackingCategories and ContentBlocking.AntiTracking.FINGERPRINTING) != 0)
        assertTrue((strict.antiTrackingCategories and ContentBlocking.AntiTracking.STP) != 0)
    }

    @Test
    fun `runtime config yaml uses native Gecko pref names and enables hardware video decoding`() {
        val yaml = GeckoEngineManager.buildRuntimeConfigYaml(
            BrowserSettings(privacyLevel = PrivacyLevel.BALANCED)
        )
        assertFalse("Pref keys must not use .boolean suffix", yaml.contains(".boolean:"))
        assertFalse("Pref keys must not use .int suffix", yaml.contains(".int:"))
        assertTrue(yaml.contains("media.hardware-video-decoding.enabled: true"))
        assertTrue(yaml.contains("privacy.resistFingerprinting: false"))
        assertTrue(yaml.contains("media.peerconnection.enabled: false"))
        assertTrue(yaml.contains("dom.disable_open_during_load: true"))
        assertTrue(yaml.contains("dom.popup_maximum: 3"))
        assertTrue(yaml.contains("dom.popup_allowed_events: \"click dblclick\""))
        assertFalse(yaml.contains("network.dns.disablePrefetch"))
        assertFalse(yaml.contains("network.http.speculative-parallel-limit"))
    }

    @Test
    fun `youtube_clean script uses exportFunction without polling loops and hides ad slots`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val script = context.assets.open("extensions/luma_helper/youtube_clean.js")
            .bufferedReader()
            .use { it.readText() }
        assertTrue("Must export visibility getters into page compartment", script.contains("exportFunction"))
        assertFalse("Must not use setInterval polling", script.contains("setInterval"))
        assertFalse("Must not use setTimeout polling", script.contains("setTimeout"))
        assertFalse("Must not use MutationObserver", script.contains("MutationObserver"))
        assertTrue(script.contains("ytm-promoted-sparkles-web-renderer"))
        assertTrue(script.contains("ytm-promoted-video-renderer"))
        assertTrue(script.contains(".ytp-ad-overlay-container"))
    }

    @Test
    fun `popup_guard script is lightweight, trusted-event only, and excluded from YouTube`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val guard = context.assets.open("extensions/luma_helper/popup_guard.js")
            .bufferedReader()
            .use { it.readText() }
        assertTrue(guard.contains("event.isTrusted"))
        assertFalse("Must not use setInterval polling", guard.contains("setInterval"))
        assertTrue("Must inspect underlying links under overlays", guard.contains("elementsFromPoint"))
        assertTrue("Must guard protected UI elements against false positives", guard.contains("isProtectedElement"))

        val manifest = context.assets.open("extensions/luma_helper/manifest.json")
            .bufferedReader()
            .use { it.readText() }
        assertTrue(manifest.contains("popup_guard.js"))
        assertTrue(manifest.contains("webRequestBlocking"))
        assertTrue(manifest.contains("*://m.youtube.com/*"))
        assertTrue(manifest.contains("*://www.youtube.com/*"))
    }

    @Test
    fun `history suggestions pair exact same-row title and URL, deduplicate by URL, and cap at 8`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, LumaDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val repo = BrowserRepository(db, SettingsStore(context))

            // Simulate navigation sequence: Fandom -> Google Search -> HelloTars -> repeated Fandom visit
            val fandomUrl = "https://interstellarfilm.fandom.com/wiki/TARS"
            repo.recordHistory("interstellarfilm.fandom.com", fandomUrl, isPrivate = false)
            repo.updateLatestHistoryTitle(fandomUrl, "TARS | Interstellar Wiki | Fandom")

            val googleSearchUrl = "https://www.google.com/search?q=tars"
            repo.recordHistory("google.com", googleSearchUrl, isPrivate = false)
            repo.updateLatestHistoryTitle(googleSearchUrl, "tars - Google Search")

            val tarsSiteUrl = "https://hellotars.com/"
            repo.recordHistory("hellotars.com", tarsSiteUrl, isPrivate = false)
            repo.updateLatestHistoryTitle(tarsSiteUrl, "Tars | AI Agents for Customer Service")

            // Repeat visit to Fandom updates latest visit without creating duplicate suggestion rows
            Thread.sleep(5)
            repo.recordHistory("interstellarfilm.fandom.com", fandomUrl, isPrivate = false)
            repo.updateLatestHistoryTitle(fandomUrl, "TARS | Interstellar Wiki | Fandom")

            val suggestions = repo.searchSuggestions("tars")
            assertEquals(3, suggestions.size)
            assertEquals(fandomUrl, suggestions[0].url)
            assertEquals("TARS | Interstellar Wiki | Fandom", suggestions[0].title)
            assertEquals(tarsSiteUrl, suggestions[1].url)
            assertEquals("Tars | AI Agents for Customer Service", suggestions[1].title)
            assertEquals(googleSearchUrl, suggestions[2].url)
            assertEquals("tars - Google Search", suggestions[2].title)

            // Verify cap at 8 distinct URLs even with 12 matching entries
            for (i in 1..10) {
                val u = "https://tars-example-$i.com/page"
                repo.recordHistory("tars-example-$i.com", u, isPrivate = false)
                repo.updateLatestHistoryTitle(u, "Tars Page $i")
            }
            val capped = repo.searchSuggestions("tars")
            assertEquals(8, capped.size)
            assertEquals(8, capped.map { it.url }.distinct().size)
        } finally {
            db.close()
        }
    }
}

