package com.example.core

import com.example.engine.GeckoEngineManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.mozilla.geckoview.GeckoRuntimeSettings
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DirectUnblockTest {

    @Test
    fun `direct typed domains normalize to https and keep path query fragment verbatim`() {
        assertEquals(
            "https://blockedsite.com",
            UrlUtils.resolveInput("blockedsite.com", SearchEngine.GOOGLE)
        )
        assertEquals(
            "https://blockedsite.com/Watch/File?Id=AbC123&Token=XyZ#Part2",
            UrlUtils.resolveInput("BlockedSite.COM/Watch/File?Id=AbC123&Token=XyZ#Part2", SearchEngine.GOOGLE)
        )
        assertEquals(
            "https://blockedsite.com/?ref=DirectTab",
            UrlUtils.resolveInput("blockedsite.com?ref=DirectTab", SearchEngine.GOOGLE)
        )
        assertEquals(
            "https://xn--bcher-kva.example/Item",
            UrlUtils.resolveInput("xn--bcher-kva.example/Item", SearchEngine.GOOGLE)
        )
        assertEquals(
            "https://www.google.com/search?q=how+does+ech+work",
            UrlUtils.resolveInput("how does ech work", SearchEngine.GOOGLE)
        )
    }

    @Test
    fun `toggleWwwVariant switches apex and www cleanly while keeping exact path and query`() {
        assertEquals(
            "https://www.blockedsite.com/path/to/file?id=1#top",
            UrlUtils.toggleWwwVariant("https://blockedsite.com/path/to/file?id=1#top")
        )
        assertEquals(
            "https://blockedsite.com/path/to/file?id=1#top",
            UrlUtils.toggleWwwVariant("https://www.blockedsite.com/path/to/file?id=1#top")
        )
        assertNull(UrlUtils.toggleWwwVariant("https://sub.blockedsite.com/page"))
        assertNull(UrlUtils.toggleWwwVariant("http://192.168.1.1/status"))
    }

    @Test
    fun `DoH uses TRR_MODE_ONLY with IP bootstrap strict ECH and alternate provider failover`() {
        GeckoEngineManager.resetDohOverrideForTesting()
        val settings = BrowserSettings(dohProvider = DohProvider.CLOUDFLARE)

        assertEquals(GeckoRuntimeSettings.TRR_MODE_ONLY, GeckoEngineManager.resolveTrrMode(settings))
        assertEquals(
            GeckoRuntimeSettings.TRR_MODE_DISABLED,
            GeckoEngineManager.resolveTrrMode(settings.copy(dohProvider = DohProvider.OFF))
        )

        val yaml = GeckoEngineManager.buildRuntimeConfigYaml(settings)
        assertTrue("Expected TRR mode 3 (DoH-only) in YAML:\n$yaml", yaml.contains("network.trr.mode: 3"))
        assertTrue("Expected Cloudflare IP bootstrap in YAML:\n$yaml", yaml.contains("network.trr.bootstrapAddr: \"1.1.1.1\""))
        assertTrue("Expected ECH enabled in YAML:\n$yaml", yaml.contains("network.dns.echconfig.enabled: true"))
        assertTrue(
            "Expected ECH origin fallback enabled when all ECH configs fail in YAML:\n$yaml",
            yaml.contains("network.dns.echconfig.fallback_to_origin_when_all_failed: true")
        )

        val alternate = GeckoEngineManager.switchToAlternateDohProvider(settings)
        assertEquals(DohProvider.QUAD9, alternate)
        assertEquals(DohProvider.QUAD9, GeckoEngineManager.activeDohProvider(settings))
        assertEquals("9.9.9.9", GeckoEngineManager.activeBootstrapAddress(settings))
        assertEquals(GeckoRuntimeSettings.TRR_MODE_ONLY, GeckoEngineManager.resolveTrrMode(settings))

        val alternateYaml = GeckoEngineManager.buildRuntimeConfigYaml(settings)
        assertTrue(alternateYaml.contains("network.trr.uri: \"https://dns.quad9.net/dns-query\""))
        assertTrue(alternateYaml.contains("network.trr.bootstrapAddr: \"9.9.9.9\""))
        assertTrue(alternateYaml.contains("network.trr.mode: 3"))

        GeckoEngineManager.resetDohOverrideForTesting()
    }
}
