package com.example

import com.example.core.DarkWebsitePolicy
import com.example.core.LumaThemeMode
import com.example.core.ResolvedSiteDarkMode
import com.example.core.SiteDarkMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure JVM tests for website dark-mode policy (updated for v1.1.23):
 * - Per-site options are Auto / Native dark / AMOLED remap / Original with legacy "forced" -> AUTO migration.
 * - Under dark browser themes, AUTO resolves to NATIVE for native-dark sites, ORIGINAL_FALLBACK when
 *   the contrast safety gate flagged the site unsafe, and SMART_AMOLED otherwise.
 * - Light browser themes and per-site Original (OFF) keep sites untouched.
 */
class Round13DarkModeTest {

    @Test
    fun siteDarkModeEncodeDecodeRoundTripAndLegacyForcedMigration() {
        val initial = mapOf(
            "m.news.example" to SiteDarkMode.NATIVE,
            "legacy.example" to SiteDarkMode.OFF,
            "auto.example" to SiteDarkMode.AUTO
        )
        val normalized = initial.entries.fold(emptyMap<String, SiteDarkMode>()) { acc, (k, v) ->
            DarkWebsitePolicy.withSiteDarkMode(acc, k, v)
        }
        assertFalse("AUTO entries are omitted from override map", normalized.containsKey("auto.example"))

        val encoded = DarkWebsitePolicy.encodeSiteDarkModes(normalized)
        assertEquals(setOf("news.example=native", "legacy.example=off"), encoded)

        val decoded = DarkWebsitePolicy.decodeSiteDarkModes(encoded)
        assertEquals(SiteDarkMode.NATIVE, DarkWebsitePolicy.siteDarkModeForHost("www.news.example", decoded))
        assertEquals(
            "Subdomain inherits parent domain override",
            SiteDarkMode.NATIVE,
            DarkWebsitePolicy.siteDarkModeForHost("amp.news.example", decoded)
        )
        assertEquals(SiteDarkMode.OFF, DarkWebsitePolicy.siteDarkModeForHost("legacy.example", decoded))

        // Legacy "forced" entry migrates cleanly to AUTO without crash or loss of other sites
        val legacyRaw = setOf("bus-tickets.example=forced", "news.example=native", "old.example=off")
        assertTrue(DarkWebsitePolicy.hasLegacyForcedEntries(legacyRaw))
        val migratedRaw = DarkWebsitePolicy.migrateLegacyForcedEntries(legacyRaw)
        assertFalse(DarkWebsitePolicy.hasLegacyForcedEntries(migratedRaw))
        assertEquals(setOf("news.example=native", "old.example=off"), migratedRaw)
        val migratedMap = DarkWebsitePolicy.decodeSiteDarkModes(migratedRaw)
        assertEquals(SiteDarkMode.AUTO, DarkWebsitePolicy.siteDarkModeForHost("bus-tickets.example", migratedMap))
        assertEquals(SiteDarkMode.AUTO, SiteDarkMode.fromId("forced"))
        assertEquals(SiteDarkMode.AUTO, SiteDarkMode.fromId("FORCED"))

        // Legacy forceDarkDisabledHosts still maps to OFF when no explicit entry exists
        assertEquals(
            SiteDarkMode.OFF,
            DarkWebsitePolicy.siteDarkModeForHost(
                urlOrHost = "old-site.example",
                siteDarkModes = emptyMap(),
                disabledHosts = setOf("old-site.example")
            )
        )
        // Explicit entry wins over legacy disabledHosts
        assertEquals(
            SiteDarkMode.NATIVE,
            DarkWebsitePolicy.siteDarkModeForHost(
                urlOrHost = "old-site.example",
                siteDarkModes = mapOf("old-site.example" to SiteDarkMode.NATIVE),
                disabledHosts = setOf("old-site.example")
            )
        )
    }

    @Test
    fun resolveEffectiveModeSupportsSmartAmoledAndNativeWithoutLightThemeChanges() {
        assertEquals(
            setOf(SiteDarkMode.AUTO, SiteDarkMode.NATIVE, SiteDarkMode.AMOLED, SiteDarkMode.OFF),
            SiteDarkMode.entries.toSet()
        )
        assertEquals(
            setOf(
                ResolvedSiteDarkMode.OFF,
                ResolvedSiteDarkMode.NATIVE,
                ResolvedSiteDarkMode.SMART_AMOLED,
                ResolvedSiteDarkMode.ORIGINAL_FALLBACK
            ),
            ResolvedSiteDarkMode.entries.toSet()
        )

        // Under dark theme + AUTO without native dark -> SMART_AMOLED
        assertEquals(
            ResolvedSiteDarkMode.SMART_AMOLED,
            DarkWebsitePolicy.resolveEffectiveMode(
                urlOrHost = "https://bus-tickets.example/routes",
                siteMode = SiteDarkMode.AUTO,
                themeMode = LumaThemeMode.NEBULA,
                isPrivateMode = false,
                isSystemDark = true,
                hasNativeDarkSupport = false
            )
        )

        // Under dark theme + AUTO with native dark -> NATIVE (never double-darken)
        assertEquals(
            ResolvedSiteDarkMode.NATIVE,
            DarkWebsitePolicy.resolveEffectiveMode(
                urlOrHost = "https://news.example/article",
                siteMode = SiteDarkMode.AUTO,
                themeMode = LumaThemeMode.NEBULA,
                isPrivateMode = false,
                isSystemDark = true,
                hasNativeDarkSupport = true
            )
        )

        // Explicit NATIVE signals dark preference even on light theme
        assertEquals(
            ResolvedSiteDarkMode.NATIVE,
            DarkWebsitePolicy.resolveEffectiveMode(
                urlOrHost = "https://news.example",
                siteMode = SiteDarkMode.NATIVE,
                themeMode = LumaThemeMode.LUNAR_LIGHT,
                isPrivateMode = false,
                isSystemDark = false,
                hasNativeDarkSupport = true
            )
        )

        // Explicit OFF keeps site light even in dark / private mode
        assertEquals(
            ResolvedSiteDarkMode.OFF,
            DarkWebsitePolicy.resolveEffectiveMode(
                urlOrHost = "https://bus-tickets.example",
                siteMode = SiteDarkMode.OFF,
                themeMode = LumaThemeMode.DEEP_SPACE,
                isPrivateMode = true,
                isSystemDark = true,
                hasNativeDarkSupport = false
            )
        )

        // Lunar light + AUTO keeps sites OFF
        assertEquals(
            ResolvedSiteDarkMode.OFF,
            DarkWebsitePolicy.resolveEffectiveMode(
                urlOrHost = "https://bus-tickets.example",
                siteMode = SiteDarkMode.AUTO,
                themeMode = LumaThemeMode.LUNAR_LIGHT,
                isPrivateMode = false,
                isSystemDark = false,
                hasNativeDarkSupport = false
            )
        )
    }

    @Test
    fun detectNativeDarkSignalsDistinguishesTicketBookingFromNativeDarkNews() {
        val ticketBookingFixture = """
            <!doctype html>
            <html>
              <head>
                <style>
                  body { background: #f5f6f8; color: #222; }
                  .price-card { background: #ffffff; border: 1px solid #e0e0e0; }
                </style>
              </head>
              <body><div class="price-card">AC Sleeper</div></body>
            </html>
        """.trimIndent()
        assertFalse(DarkWebsitePolicy.detectNativeDarkSignalsFromMarkup(ticketBookingFixture))

        val newsWithMediaQueryFixture = """
            <!doctype html>
            <html>
              <head>
                <style>
                  @media (prefers-color-scheme: dark) {
                    body { background: #121212; color: #f2f2f2; }
                  }
                </style>
              </head>
              <body><article><h1>Daily Report</h1></article></body>
            </html>
        """.trimIndent()
        assertTrue(DarkWebsitePolicy.detectNativeDarkSignalsFromMarkup(newsWithMediaQueryFixture))
    }

    @Test
    fun shouldApplySmartDarkToHostTargetsLightSitesOnly() {
        assertTrue(
            DarkWebsitePolicy.shouldApplySmartDarkToHost(
                urlOrHost = "https://bus-tickets.example",
                themeMode = LumaThemeMode.DEEP_SPACE,
                isPrivateMode = false,
                isSystemDark = true,
                disabledHosts = emptySet(),
                siteDarkModes = emptyMap(),
                hasNativeDarkSupport = false
            )
        )
        assertFalse(
            DarkWebsitePolicy.shouldApplySmartDarkToHost(
                urlOrHost = "https://news.example",
                themeMode = LumaThemeMode.NEBULA,
                isPrivateMode = true,
                isSystemDark = true,
                disabledHosts = emptySet(),
                siteDarkModes = mapOf("news.example" to SiteDarkMode.NATIVE),
                hasNativeDarkSupport = true
            )
        )
        assertFalse(
            DarkWebsitePolicy.shouldApplySmartDarkToHost(
                urlOrHost = "https://bus-tickets.example",
                themeMode = LumaThemeMode.LUNAR_LIGHT,
                isPrivateMode = false,
                isSystemDark = false,
                disabledHosts = emptySet(),
                siteDarkModes = emptyMap(),
                hasNativeDarkSupport = false
            )
        )
        assertFalse(
            DarkWebsitePolicy.shouldApplySmartDarkToHost(
                urlOrHost = "https://bus-tickets.example",
                themeMode = LumaThemeMode.AMOLED_BLACK,
                isPrivateMode = false,
                isSystemDark = true,
                disabledHosts = setOf("bus-tickets.example"),
                siteDarkModes = emptyMap(),
                hasNativeDarkSupport = false
            )
        )
    }
}
