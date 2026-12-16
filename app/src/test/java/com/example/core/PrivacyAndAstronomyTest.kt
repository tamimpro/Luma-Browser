package com.example.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class PrivacyAndAstronomyTest {

    @Test
    fun `privacy defaults keep WebRTC off, DoH on Cloudflare, Balanced privacy`() {
        val defaults = BrowserSettings()
        assertFalse(defaults.webRtcEnabled)
        assertEquals(DohProvider.CLOUDFLARE, defaults.dohProvider)
        assertEquals("https://mozilla.cloudflare-dns.com/dns-query", defaults.effectiveDohUri)
        assertEquals(PrivacyLevel.BALANCED, defaults.privacyLevel)
        assertFalse(defaults.isFingerprintingProtectionEnabled)
        assertTrue(defaults.httpsOnlyEnabled)

        val strict = defaults.copy(privacyLevel = PrivacyLevel.STRICT)
        assertTrue(strict.isFingerprintingProtectionEnabled)
        assertFalse(strict.webRtcEnabled)
    }

    @Test
    fun `astronomy calculator computes valid moon phase, illumination, sunrise, sunset and event`() {
        val knownNewMoon = ZonedDateTime.of(2026, 1, 18, 20, 0, 0, 0, ZoneId.of("UTC"))
        val snapshot = AstronomyCalculator.compute(
            now = knownNewMoon,
            latitude = 23.8103,
            longitude = 90.4125,
            locationName = "Dhaka"
        )
        assertTrue(snapshot.illuminationPercent in 0..100)
        assertTrue(snapshot.illuminationPercent <= 5)
        assertEquals("New Moon", snapshot.moonPhaseName)
        assertTrue(snapshot.sunriseTime.matches(Regex("""\d{2}:\d{2}""")))
        assertTrue(snapshot.sunsetTime.matches(Regex("""\d{2}:\d{2}""")))
        assertTrue(snapshot.nextEvent.daysAway >= 0)
        assertEquals("Dhaka", snapshot.locationLabel)
    }

    @Test
    fun `default timezone location produces local morning sunrise and evening sunset`() {
        val dhakaNoon = ZonedDateTime.of(2026, 4, 15, 12, 0, 0, 0, ZoneId.of("Asia/Dhaka"))
        val snapshot = AstronomyCalculator.compute(now = dhakaNoon)
        assertFalse(snapshot.usingGpsLocation)
        assertTrue(snapshot.locationLabel.contains("Dhaka"))
        val riseHour = snapshot.sunriseTime.substringBefore(":").toInt()
        val setHour = snapshot.sunsetTime.substringBefore(":").toInt()
        assertTrue("Expected morning sunrise, got ${snapshot.sunriseTime}", riseHour in 4..8)
        assertTrue("Expected evening sunset, got ${snapshot.sunsetTime}", setHour in 16..20)
    }

    @Test
    fun `google allowlist strictly contains only www google, accounts google, and www gstatic`() {
        assertEquals(
            setOf("www.google.com", "accounts.google.com", "www.gstatic.com"),
            GoogleDomainPolicy.narrowFirstPartyAllowlist
        )
        val allowed = listOf(
            "https://www.google.com/search?q=space",
            "https://accounts.google.com/v3/signin",
            "https://www.gstatic.com/og/_/js/k=og.js"
        )
        allowed.forEach { url ->
            assertTrue("Expected narrow allowlisted host: $url", GoogleDomainPolicy.isGoogleServiceAllowlistedHost(url))
            assertFalse("Expected non-YouTube: $url", GoogleDomainPolicy.isYoutubeHost(url))
        }

        val neverAllowed = listOf(
            "https://google.com/",
            "https://mail.google.com/mail/u/0/",
            "https://drive.google.com/",
            "https://docs.google.com/",
            "https://maps.google.com/",
            "https://m.youtube.com/watch?v=123",
            "https://www.youtube.com/",
            "https://youtu.be/abc",
            "https://www.youtube-nocookie.com/embed/abc",
            "https://rr1---sn-test.googlevideo.com/videoplayback",
            "https://i.ytimg.com/vi/abc/hqdefault.jpg",
            "https://googleads.g.doubleclick.net/pagead/id",
            "https://pagead2.googlesyndication.com/pagead/js/adsbygoogle.js",
            "https://www.googleadservices.com/pagead/conversion.js",
            "https://adservice.google.com/adsid/google/ui"
        )
        neverAllowed.forEach { url ->
            assertFalse("Must never allowlist non-narrow, YouTube, or ad host: $url", GoogleDomainPolicy.isGoogleServiceAllowlistedHost(url))
        }

        // DoH fallback helper covers Google/YouTube network recovery while excluding ad endpoints
        assertTrue(GoogleDomainPolicy.isGoogleDohFallbackHost("https://mail.google.com/"))
        assertTrue(GoogleDomainPolicy.isGoogleDohFallbackHost("https://m.youtube.com/watch?v=123"))
        assertFalse(GoogleDomainPolicy.isGoogleDohFallbackHost("https://googleads.g.doubleclick.net/"))
        assertFalse(GoogleDomainPolicy.isGoogleDohFallbackHost("https://pagead2.googlesyndication.com/"))
    }

    @Test
    fun `tracking protection respects balanced vs strict, per-site rules, and always enforces strict on youtube`() {
        val searchUrl = "https://www.google.com/search?q=geckoview"
        val youtubeUrl = "https://m.youtube.com/watch?v=dQw4w9WgXcQ"
        val thirdPartyUrl = "https://news.ycombinator.com/"

        // Balanced default relaxes ETP on Google Search, keeps strict on third-party and YouTube
        assertFalse(GoogleDomainPolicy.shouldEnableTrackingProtection(searchUrl, PrivacyLevel.BALANCED, null))
        assertTrue(GoogleDomainPolicy.shouldEnableTrackingProtection(thirdPartyUrl, PrivacyLevel.BALANCED, null))
        assertTrue(GoogleDomainPolicy.shouldEnableTrackingProtection(youtubeUrl, PrivacyLevel.BALANCED, null))

        // Strict privacy enables tracking protection everywhere unless overridden on non-YouTube site
        assertTrue(GoogleDomainPolicy.shouldEnableTrackingProtection(searchUrl, PrivacyLevel.STRICT, null))
        val strictGoogleOverride = SiteControlRule("google.com", cookiesAllowed = true, trackingPolicy = SiteTrackingPolicy.STRICT)
        assertTrue(GoogleDomainPolicy.shouldEnableTrackingProtection(searchUrl, PrivacyLevel.BALANCED, strictGoogleOverride))

        // Even if a permissive rule existed for YouTube, YouTube must stay strictly protected
        val fakePermissiveYtRule = SiteControlRule("youtube.com", cookiesAllowed = true, trackingPolicy = SiteTrackingPolicy.STANDARD)
        assertTrue(GoogleDomainPolicy.shouldEnableTrackingProtection(youtubeUrl, PrivacyLevel.BALANCED, fakePermissiveYtRule))

        assertEquals("google.com", GoogleDomainPolicy.canonicalControlHost("https://accounts.google.com/ServiceLogin"))
        assertEquals("youtube.com", GoogleDomainPolicy.canonicalControlHost("https://m.youtube.com/watch?v=1"))
    }
}

