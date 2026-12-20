package com.example

import com.example.core.DarkColorMath
import com.example.core.DarkWebsitePolicy
import com.example.core.LumaThemeMode
import com.example.core.ResolvedSiteDarkMode
import com.example.core.RgbaColor
import com.example.core.SiteDarkMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure JVM tests for the v1.0.13 forced-dark readability fix:
 * - Native dark detection from HTML/CSS markup signals
 * - Per-site Auto / Native / Forced / Off mode resolution, inheritance, and persistence
 * - WCAG contrast remapping for ticket-booking price cards, dim grey secondary text,
 *   neutral light buttons, and saturated brand CTA buttons
 * - YouTube native dark mode preservation under Auto
 */
class Round13DarkModeTest {

    @Test
    fun siteDarkModeEncodeDecodeRoundTripAndLegacyFallback() {
        val initial = mapOf(
            "https://www.bus-tickets.example/search" to SiteDarkMode.FORCED,
            "m.news.example" to SiteDarkMode.NATIVE,
            "legacy.example" to SiteDarkMode.OFF,
            "auto.example" to SiteDarkMode.AUTO
        )
        val normalized = initial.entries.fold(emptyMap<String, SiteDarkMode>()) { acc, (k, v) ->
            DarkWebsitePolicy.withSiteDarkMode(acc, k, v)
        }
        assertFalse("AUTO entries are omitted from override map", normalized.containsKey("auto.example"))

        val encoded = DarkWebsitePolicy.encodeSiteDarkModes(normalized)
        assertEquals(setOf("bus-tickets.example=forced", "news.example=native", "legacy.example=off"), encoded)

        val decoded = DarkWebsitePolicy.decodeSiteDarkModes(encoded)
        assertEquals(SiteDarkMode.FORCED, DarkWebsitePolicy.siteDarkModeForHost("bus-tickets.example", decoded))
        assertEquals(
            "Subdomain inherits parent domain override",
            SiteDarkMode.FORCED,
            DarkWebsitePolicy.siteDarkModeForHost("checkout.bus-tickets.example", decoded)
        )
        assertEquals(SiteDarkMode.NATIVE, DarkWebsitePolicy.siteDarkModeForHost("www.news.example", decoded))
        assertEquals(SiteDarkMode.OFF, DarkWebsitePolicy.siteDarkModeForHost("legacy.example", decoded))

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
    fun resolveEffectiveModeMatrixCoversAutoNativeForcedOffAndYoutube() {
        // Ticket booking site without native dark -> SMART in AUTO under dark theme
        assertEquals(
            ResolvedSiteDarkMode.SMART,
            DarkWebsitePolicy.resolveEffectiveMode(
                urlOrHost = "https://bus-tickets.example/routes",
                siteMode = SiteDarkMode.AUTO,
                themeMode = LumaThemeMode.DEEP_SPACE,
                isPrivateMode = false,
                isSystemDark = true,
                hasNativeDarkSupport = false
            )
        )

        // News site WITH native dark -> NATIVE in AUTO (never force-inverted)
        assertEquals(
            ResolvedSiteDarkMode.NATIVE,
            DarkWebsitePolicy.resolveEffectiveMode(
                urlOrHost = "https://news.example/article",
                siteMode = SiteDarkMode.AUTO,
                themeMode = LumaThemeMode.DEEP_SPACE,
                isPrivateMode = false,
                isSystemDark = true,
                hasNativeDarkSupport = true
            )
        )

        // YouTube ALWAYS uses NATIVE under AUTO even if markup probe returned false
        assertEquals(
            ResolvedSiteDarkMode.NATIVE,
            DarkWebsitePolicy.resolveEffectiveMode(
                urlOrHost = "https://m.youtube.com/watch?v=abc",
                siteMode = SiteDarkMode.AUTO,
                themeMode = LumaThemeMode.AMOLED_BLACK,
                isPrivateMode = false,
                isSystemDark = true,
                hasNativeDarkSupport = false
            )
        )

        // Explicit NATIVE override keeps a light site untouched by forced remapping
        assertEquals(
            ResolvedSiteDarkMode.NATIVE,
            DarkWebsitePolicy.resolveEffectiveMode(
                urlOrHost = "https://bus-tickets.example",
                siteMode = SiteDarkMode.NATIVE,
                themeMode = LumaThemeMode.DEEP_SPACE,
                isPrivateMode = false,
                isSystemDark = true,
                hasNativeDarkSupport = false
            )
        )

        // Explicit FORCED overrides even native dark detection and light theme
        assertEquals(
            ResolvedSiteDarkMode.SMART,
            DarkWebsitePolicy.resolveEffectiveMode(
                urlOrHost = "https://news.example",
                siteMode = SiteDarkMode.FORCED,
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
                  .meta { color: #777777; }
                  .btn-book { background: #e53935; color: #ffffff; }
                </style>
              </head>
              <body><div class="price-card"><span class="meta">AC Sleeper</span></div></body>
            </html>
        """.trimIndent()
        assertFalse(DarkWebsitePolicy.detectNativeDarkSignalsFromMarkup(ticketBookingFixture))

        val newsWithMediaQueryFixture = """
            <!doctype html>
            <html>
              <head>
                <style>
                  body { background: #fff; color: #111; }
                  @media (prefers-color-scheme: dark) {
                    body { background: #121212; color: #f2f2f2; }
                  }
                </style>
              </head>
              <body><article><h1>Daily Report</h1></article></body>
            </html>
        """.trimIndent()
        assertTrue(DarkWebsitePolicy.detectNativeDarkSignalsFromMarkup(newsWithMediaQueryFixture))

        val metaColorSchemeFixture = """
            <html><head><meta name="color-scheme" content="light dark"></head><body></body></html>
        """.trimIndent()
        assertTrue(DarkWebsitePolicy.detectNativeDarkSignalsFromMarkup(metaColorSchemeFixture))

        val dataThemeDarkFixture = """<html data-theme="dark"><body></body></html>"""
        assertTrue(DarkWebsitePolicy.detectNativeDarkSignalsFromMarkup(dataThemeDarkFixture))
    }

    @Test
    fun darkColorMathEnsuresReadableTextDarkCardsAndBrandButtons() {
        // Ticket text including dim grey copy (#555, #666, #777, #888) must achieve >= 4.5:1 on CARD_DARK
        val problematicTextColors = listOf("#111111", "#222222", "#555555", "#666666", "#777777", "#888888")
        for (hex in problematicTextColors) {
            val raw = DarkColorMath.parseHex(hex)
            assertNotNull("Expected valid hex $hex", raw)
            val remapped = DarkColorMath.remapTextForDarkSurface(raw!!)
            assertTrue(
                "Text $hex remapped to $remapped must have >= 4.5:1 contrast on CARD_DARK (got ${DarkColorMath.contrastRatio(remapped, DarkColorMath.CARD_DARK)})",
                DarkColorMath.hasReadableContrast(remapped, DarkColorMath.CARD_DARK, minRatio = 4.5)
            )
        }

        // Harsh white and off-white price cards darken cleanly to CARD_DARK
        assertEquals(
            DarkColorMath.CARD_DARK,
            DarkColorMath.remapSurfaceForDarkTheme(DarkColorMath.parseHex("#FFFFFF")!!)
        )
        assertEquals(
            DarkColorMath.CARD_DARK,
            DarkColorMath.remapSurfaceForDarkTheme(DarkColorMath.parseHex("#F5F6F8")!!)
        )

        // Neutral light buttons darken to NEUTRAL_BTN_DARK
        assertEquals(
            DarkColorMath.NEUTRAL_BTN_DARK,
            DarkColorMath.remapSurfaceForDarkTheme(DarkColorMath.parseHex("#FFFFFF")!!, isButton = true)
        )
        assertEquals(
            DarkColorMath.NEUTRAL_BTN_DARK,
            DarkColorMath.remapSurfaceForDarkTheme(DarkColorMath.parseHex("#EFEFEF")!!, isButton = true)
        )

        // Saturated brand CTA buttons retain their recognizable brand color with readable foreground text
        val brandButtons = listOf("#E53935", "#00A651", "#FF6D00", "#1976D2", "#FFEB3B")
        for (hex in brandButtons) {
            val bg = DarkColorMath.parseHex(hex)!!
            assertTrue("Expected brand button detection for $hex", DarkColorMath.isBrandColoredButton(bg))
            assertNull(
                "Brand button $hex must keep its background color",
                DarkColorMath.remapSurfaceForDarkTheme(bg, isButton = true)
            )
            val fg = DarkColorMath.readableForegroundFor(bg)
            val ratio = DarkColorMath.contrastRatio(fg, bg)
            assertTrue(
                "Brand button $hex text $fg must be clearly readable (ratio=$ratio)",
                ratio >= 3.0
            )
        }

        // Bright readable accent color stays unchanged
        val brightAccent = RgbaColor(132, 184, 255)
        assertEquals(brightAccent, DarkColorMath.remapTextForDarkSurface(brightAccent))
    }

    @Test
    fun shouldApplySmartDarkToHostRespectsNewOptionalParameters() {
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
                themeMode = LumaThemeMode.DEEP_SPACE,
                isPrivateMode = false,
                isSystemDark = true,
                disabledHosts = emptySet(),
                siteDarkModes = emptyMap(),
                hasNativeDarkSupport = true
            )
        )
        assertFalse(
            DarkWebsitePolicy.shouldApplySmartDarkToHost(
                urlOrHost = "https://www.youtube.com/watch?v=123",
                themeMode = LumaThemeMode.DEEP_SPACE,
                isPrivateMode = false,
                isSystemDark = true,
                disabledHosts = emptySet(),
                siteDarkModes = emptyMap(),
                hasNativeDarkSupport = false
            )
        )
        assertTrue(
            DarkWebsitePolicy.shouldApplySmartDarkToHost(
                urlOrHost = "https://news.example",
                themeMode = LumaThemeMode.DEEP_SPACE,
                isPrivateMode = false,
                isSystemDark = true,
                disabledHosts = emptySet(),
                siteDarkModes = mapOf("news.example" to SiteDarkMode.FORCED),
                hasNativeDarkSupport = true
            )
        )
    }
}
