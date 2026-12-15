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
}
