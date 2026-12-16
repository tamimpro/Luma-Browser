package com.example.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UrlUtilsTest {

    @Test
    fun `resolves domain without scheme to https`() {
        assertEquals("https://nasa.gov", UrlUtils.resolveInput("nasa.gov", SearchEngine.GOOGLE))
        assertEquals("https://en.wikipedia.org/wiki/Moon", UrlUtils.resolveInput("en.wikipedia.org/wiki/Moon", SearchEngine.DUCKDUCKGO))
    }

    @Test
    fun `resolves localhost and ipv4 to http`() {
        assertEquals("http://localhost:8080", UrlUtils.resolveInput("localhost:8080", SearchEngine.GOOGLE))
        assertEquals("http://192.168.1.10/status", UrlUtils.resolveInput("192.168.1.10/status", SearchEngine.GOOGLE))
    }

    @Test
    fun `resolves search query using selected engine`() {
        assertEquals(
            "https://www.google.com/search?q=orion+nebula",
            UrlUtils.resolveInput("orion nebula", SearchEngine.GOOGLE)
        )
        assertEquals(
            "https://duckduckgo.com/?q=eclipse+2026",
            UrlUtils.resolveInput("eclipse 2026", SearchEngine.DUCKDUCKGO)
        )
    }

    @Test
    fun `youtube prefers mobile unless desktop mode enabled`() {
        assertEquals(
            "https://m.youtube.com/watch?v=abc123",
            UrlUtils.applyYoutubeMobilePreference("https://www.youtube.com/watch?v=abc123", isDesktopMode = false)
        )
        assertEquals(
            "https://www.youtube.com/watch?v=abc123",
            UrlUtils.applyYoutubeMobilePreference("https://m.youtube.com/watch?v=abc123", isDesktopMode = true)
        )
    }

    @Test
    fun `strips tracking params while preserving video id and narrow google auth params`() {
        val cleaned = UrlUtils.stripTrackingParams("https://m.youtube.com/watch?v=xyz&utm_source=share&fbclid=12345&si=track")
        assertEquals("https://m.youtube.com/watch?v=xyz", cleaned)

        val googleSignin = "https://accounts.google.com/v3/signin/identifier?continue=https://www.google.com&utm_source=keep&si=token123"
        assertEquals(googleSignin, UrlUtils.stripTrackingParams(googleSignin))

        val googleSearch = "https://www.google.com/search?q=luma&gs_lcrp=abc&si=xyz"
        assertEquals(googleSearch, UrlUtils.stripTrackingParams(googleSearch))
    }

    @Test
    fun `sanitizes unsafe filenames and detects external schemes`() {
        assertEquals("report_2026.pdf", UrlUtils.sanitizeFileName("../../report:2026?.pdf"))
        assertTrue(UrlUtils.sanitizeFileName(null, "application/pdf").endsWith(".pdf"))
        assertTrue(UrlUtils.isExternalScheme("mailto:astro@example.org"))
        assertTrue(UrlUtils.isExternalScheme("tel:+15550100"))
        assertFalse(UrlUtils.isExternalScheme("https://nasa.gov"))
    }

    @Test
    fun `builds favicon lookup url only for web hosts`() {
        assertEquals(
            "https://www.google.com/s2/favicons?domain=www.heavens-above.com&sz=128",
            UrlUtils.buildFaviconUrl("https://www.heavens-above.com/main.aspx")
        )
        assertEquals("", UrlUtils.buildFaviconUrl(""))
        assertEquals("", UrlUtils.buildFaviconUrl("about:blank"))
    }

    @Test
    fun `formatDisplayUrl hides only https and separates host from path`() {
        val httpsFormatted = UrlUtils.formatDisplayUrl("https://m.youtube.com/watch?v=dQw4w9WgXcQ")
        assertEquals("", httpsFormatted.schemePrefix)
        assertEquals("m.youtube.com", httpsFormatted.hostPart)
        assertEquals("/watch?v=dQw4w9WgXcQ", httpsFormatted.restPart)

        val httpFormatted = UrlUtils.formatDisplayUrl("http://192.168.1.1:8080/status")
        assertEquals("http://", httpFormatted.schemePrefix)
        assertEquals("192.168.1.1:8080", httpFormatted.hostPart)
        assertEquals("/status", httpFormatted.restPart)

        val bareHost = UrlUtils.formatDisplayUrl("https://nasa.gov")
        assertEquals("", bareHost.schemePrefix)
        assertEquals("nasa.gov", bareHost.hostPart)
        assertEquals("", bareHost.restPart)
    }
}
