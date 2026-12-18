package com.example

import com.example.core.BrowserSettings
import com.example.core.CertificateErrorKind
import com.example.core.CommittedNavigationState
import com.example.core.DarkWebsitePolicy
import com.example.core.DohProvider
import com.example.core.LumaThemeMode
import com.example.core.NavigationSecurityPolicy
import com.example.core.PageSecurityState
import com.example.core.PermissionDefaultMode
import com.example.core.PrivacyLevel
import com.example.core.TabTrackerCountState
import com.example.core.TabTrackerCounter
import com.example.core.UrlUtils
import com.example.data.SitePermissionType
import com.example.engine.GeckoEngineManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mozilla.geckoview.WebRequestError
import java.io.File
import java.math.BigInteger
import java.security.Principal
import java.security.PublicKey
import java.security.cert.X509Certificate
import java.util.Date
import javax.security.auth.x500.X500Principal

class Round11SecurityAndThemesTest {

    // -------------------------------------------------------------------------
    // 1. Slow Navigation Consistency: Host, Lock, Cert & Content Never Diverge
    // -------------------------------------------------------------------------

    @Test
    fun `slow navigation keeps previous committed host lock and cert until destination commits`() {
        val bankCert = fakeX509Certificate(
            subjectDn = "CN=bank.example, O=Example Bank",
            issuerDn = "CN=Trusted Root CA, O=Example Trust",
            sanDns = listOf("bank.example"),
            notBeforeMs = 1_700_000_000_000L,
            notAfterMs = 1_900_000_000_000L,
            encodedBytes = "bank-cert-bytes".toByteArray()
        )
        val bankCertInfo = NavigationSecurityPolicy.extractCertificateInfo(bankCert, "bank.example")

        // Step 1: Commit and verify Page A (bank.example)
        var state = CommittedNavigationState()
        state = NavigationSecurityPolicy.onNavigationStarted(state, "https://bank.example/account")
        // From blank homepage, slow pending load must stay neutral (no destination host, no lock)
        assertEquals("", state.committedUrl)
        assertEquals("", state.committedHost)
        assertEquals(PageSecurityState.LOADING_NEUTRAL, state.securityState)
        assertNull(state.certificateInfo)
        assertTrue(state.isLoading)

        state = NavigationSecurityPolicy.onNavigationCommitted(state, "https://bank.example/account")
        // Immediately after commit before TLS callback: still neutral, never pre-locked
        assertEquals("bank.example", state.committedHost)
        assertEquals(PageSecurityState.LOADING_NEUTRAL, state.securityState)
        assertNull(state.certificateInfo)

        state = NavigationSecurityPolicy.onSecurityChanged(
            current = state,
            reportedHost = "bank.example",
            isSecure = true,
            hasMixedActiveContent = false,
            certificateInfo = bankCertInfo
        )
        state = NavigationSecurityPolicy.onNavigationFinished(state)
        assertEquals("bank.example", state.committedHost)
        assertEquals(PageSecurityState.SECURE, state.securityState)
        assertEquals(bankCertInfo, state.certificateInfo)
        val navIdA = state.navigationId

        // Step 2: Start slow navigation to Page B (news.example) — network stalls before commit
        state = NavigationSecurityPolicy.onNavigationStarted(state, "https://news.example/breaking")
        assertTrue(state.isLoading)
        assertEquals("https://news.example/breaking", state.pendingUrl)
        // Host, lock, and certificate MUST remain bound to committed Page A
        assertEquals("bank.example", state.committedHost)
        assertEquals("https://bank.example/account", state.committedUrl)
        assertEquals(PageSecurityState.SECURE, state.securityState)
        assertEquals(bankCertInfo, state.certificateInfo)
        assertEquals(navIdA, state.navigationId)

        // Step 3: Premature security callback for destination host before commit MUST be rejected
        val newsCert = fakeX509Certificate(
            subjectDn = "CN=news.example",
            issuerDn = "CN=Let's Encrypt R11, O=Let's Encrypt",
            sanDns = listOf("news.example"),
            notBeforeMs = 1_700_000_000_000L,
            notAfterMs = 1_900_000_000_000L,
            encodedBytes = "news-cert-bytes".toByteArray()
        )
        val newsCertInfo = NavigationSecurityPolicy.extractCertificateInfo(newsCert, "news.example")
        val afterPremature = NavigationSecurityPolicy.onSecurityChanged(
            current = state,
            reportedHost = "news.example",
            isSecure = true,
            hasMixedActiveContent = false,
            certificateInfo = newsCertInfo
        )
        assertEquals("bank.example", afterPremature.committedHost)
        assertEquals(bankCertInfo, afterPremature.certificateInfo)

        // Step 4: Destination finally commits -> navId advances, old cert cleared, state neutral until verified
        state = NavigationSecurityPolicy.onNavigationCommitted(state, "https://news.example/breaking")
        assertEquals("news.example", state.committedHost)
        assertEquals(navIdA + 1L, state.navigationId)
        assertEquals(PageSecurityState.LOADING_NEUTRAL, state.securityState)
        assertNull(state.certificateInfo)

        // Step 5: Verified TLS callback for committed news.example updates lock + cert together
        state = NavigationSecurityPolicy.onSecurityChanged(
            current = state,
            reportedHost = "news.example",
            isSecure = true,
            hasMixedActiveContent = false,
            certificateInfo = newsCertInfo
        )
        assertEquals(PageSecurityState.SECURE, state.securityState)
        assertEquals(newsCertInfo, state.certificateInfo)
    }

    @Test
    fun `aborted slow navigation preserves previous committed page cleanly`() {
        var state = CommittedNavigationState()
        state = NavigationSecurityPolicy.onNavigationCommitted(state, "https://docs.example/guide")
        state = NavigationSecurityPolicy.onSecurityChanged(state, "docs.example", true, false, null)
        state = NavigationSecurityPolicy.onNavigationStarted(state, "https://unreachable.example/")
        state = NavigationSecurityPolicy.onNavigationAbortedOrFailed(state)

        assertEquals("docs.example", state.committedHost)
        assertEquals(PageSecurityState.SECURE, state.securityState)
        assertNull(state.pendingUrl)
        assertFalse(state.isLoading)
    }

    // -------------------------------------------------------------------------
    // 2. Certificate Details Extraction & Specific Hard-Blocked Errors (No Bypass)
    // -------------------------------------------------------------------------

    @Test
    fun `certificate info extracts host issuer validity dates and sha256 fingerprint`() {
        val cert = fakeX509Certificate(
            subjectDn = "CN=example.org, O=Example Org",
            issuerDn = "CN=R10, O=Let's Encrypt",
            sanDns = listOf("example.org", "*.example.org"),
            notBeforeMs = 1_735_689_600_000L, // 2025-01-01 00:00 UTC
            notAfterMs = 1_767_225_600_000L,  // 2026-01-01 00:00 UTC
            encodedBytes = "sample-der-certificate".toByteArray()
        )
        val info = NavigationSecurityPolicy.extractCertificateInfo(cert, "example.org")
        assertEquals("example.org", info.host)
        assertTrue(info.issuer.contains("Let's Encrypt"))
        assertEquals("2025-01-01 00:00 UTC", info.notBeforeUtc)
        assertEquals("2026-01-01 00:00 UTC", info.notAfterUtc)
        // SHA-256 fingerprint is 32 hex bytes separated by colons (95 chars)
        assertEquals(95, info.sha256Fingerprint.length)
        assertEquals(31, info.sha256Fingerprint.count { it == ':' })
        assertFalse(info.isSelfSigned)
    }

    @Test
    fun `certificate errors are specific and strictly hard-blocked with zero bypass`() {
        val nowMs = 1_750_000_000_000L

        val expiredCert = fakeX509Certificate(
            subjectDn = "CN=expired.example",
            issuerDn = "CN=CA, O=Trust",
            sanDns = listOf("expired.example"),
            notBeforeMs = nowMs - 10_000_000L,
            notAfterMs = nowMs - 1_000L,
            encodedBytes = "expired".toByteArray()
        )
        val expiredReport = NavigationSecurityPolicy.classifyCertificateError(
            WebRequestError.ERROR_SECURITY_BAD_CERT,
            "https://expired.example/",
            expiredCert,
            nowMs
        )
        assertEquals(CertificateErrorKind.EXPIRED, expiredReport.kind)
        assertFalse(expiredReport.canBypass)

        val futureCert = fakeX509Certificate(
            subjectDn = "CN=future.example",
            issuerDn = "CN=CA, O=Trust",
            sanDns = listOf("future.example"),
            notBeforeMs = nowMs + 86_400_000L,
            notAfterMs = nowMs + 90_000_000L,
            encodedBytes = "future".toByteArray()
        )
        val futureReport = NavigationSecurityPolicy.classifyCertificateError(
            WebRequestError.ERROR_SECURITY_BAD_CERT,
            "https://future.example/",
            futureCert,
            nowMs
        )
        assertEquals(CertificateErrorKind.NOT_YET_VALID, futureReport.kind)
        assertFalse(futureReport.canBypass)

        val wrongHostCert = fakeX509Certificate(
            subjectDn = "CN=other.example",
            issuerDn = "CN=CA, O=Trust",
            sanDns = listOf("other.example"),
            notBeforeMs = nowMs - 10_000L,
            notAfterMs = nowMs + 10_000_000L,
            encodedBytes = "mismatch".toByteArray()
        )
        val mismatchReport = NavigationSecurityPolicy.classifyCertificateError(
            WebRequestError.ERROR_SECURITY_BAD_CERT,
            "https://target.example/",
            wrongHostCert,
            nowMs
        )
        assertEquals(CertificateErrorKind.HOSTNAME_MISMATCH, mismatchReport.kind)
        assertFalse(mismatchReport.canBypass)

        val selfSignedCert = fakeX509Certificate(
            subjectDn = "CN=self.example",
            issuerDn = "CN=self.example",
            sanDns = listOf("self.example"),
            notBeforeMs = nowMs - 10_000L,
            notAfterMs = nowMs + 10_000_000L,
            encodedBytes = "selfsigned".toByteArray()
        )
        val selfSignedReport = NavigationSecurityPolicy.classifyCertificateError(
            WebRequestError.ERROR_SECURITY_BAD_CERT,
            "https://self.example/",
            selfSignedCert,
            nowMs
        )
        assertEquals(CertificateErrorKind.SELF_SIGNED_OR_UNTRUSTED, selfSignedReport.kind)
        assertFalse(selfSignedReport.canBypass)

        val hstsReport = NavigationSecurityPolicy.classifyCertificateError(
            WebRequestError.ERROR_BAD_HSTS_CERT,
            "https://hsts.example/",
            null,
            nowMs
        )
        assertEquals(CertificateErrorKind.HSTS_FAILURE, hstsReport.kind)
        assertFalse(hstsReport.canBypass)
    }

    // -------------------------------------------------------------------------
    // 3. Honest Privacy Claims, Fingerprinting Prefs, Mixed Content & ECH
    // -------------------------------------------------------------------------

    @Test
    fun `balanced mode keeps fingerprinting off while strict enables it and mixed content is blocked`() {
        val balanced = BrowserSettings(privacyLevel = PrivacyLevel.BALANCED, dohProvider = DohProvider.CLOUDFLARE)
        assertFalse(balanced.isFingerprintingProtectionEnabled)
        assertTrue(balanced.isEchActiveWhenSupported)
        assertTrue(PrivacyLevel.BALANCED.summary.contains("OFF in Balanced", ignoreCase = true))

        val balancedYaml = GeckoEngineManager.buildRuntimeConfigYaml(balanced)
        assertTrue(balancedYaml.contains("privacy.resistFingerprinting: false"))
        assertTrue(balancedYaml.contains("security.mixed_content.block_active_content: true"))
        assertTrue(balancedYaml.contains("security.mixed_content.upgrade_display_content: true"))
        assertTrue(balancedYaml.contains("dom.security.https_only_mode: true"))

        val strict = balanced.copy(privacyLevel = PrivacyLevel.STRICT)
        assertTrue(strict.isFingerprintingProtectionEnabled)
        val strictYaml = GeckoEngineManager.buildRuntimeConfigYaml(strict)
        assertTrue(strictYaml.contains("privacy.resistFingerprinting: true"))

        val dohOff = balanced.copy(dohProvider = DohProvider.OFF)
        assertFalse(dohOff.isEchActiveWhenSupported)
    }

    // -------------------------------------------------------------------------
    // 4. Settings Permission Defaults (Location, Camera, Mic, Notifications = Ask)
    // -------------------------------------------------------------------------

    @Test
    fun `all four sensitive permissions default to Ask and honor Allow or Block overrides`() {
        val defaults = BrowserSettings()
        assertEquals(PermissionDefaultMode.ASK, defaults.permissionDefaultFor(SitePermissionType.LOCATION))
        assertEquals(PermissionDefaultMode.ASK, defaults.permissionDefaultFor(SitePermissionType.CAMERA))
        assertEquals(PermissionDefaultMode.ASK, defaults.permissionDefaultFor(SitePermissionType.MICROPHONE))
        assertEquals(PermissionDefaultMode.ASK, defaults.permissionDefaultFor(SitePermissionType.NOTIFICATIONS))

        val customized = defaults.copy(
            locationPermissionDefault = PermissionDefaultMode.BLOCK,
            cameraPermissionDefault = PermissionDefaultMode.ALLOW,
            microphonePermissionDefault = PermissionDefaultMode.BLOCK,
            notificationsPermissionDefault = PermissionDefaultMode.BLOCK
        )
        assertEquals(PermissionDefaultMode.BLOCK, customized.permissionDefaultFor(SitePermissionType.LOCATION))
        assertEquals(PermissionDefaultMode.ALLOW, customized.permissionDefaultFor(SitePermissionType.CAMERA))
        assertEquals(PermissionDefaultMode.BLOCK, customized.permissionDefaultFor(SitePermissionType.MICROPHONE))
        assertEquals(PermissionDefaultMode.BLOCK, customized.permissionDefaultFor(SitePermissionType.NOTIFICATIONS))
    }

    // -------------------------------------------------------------------------
    // 5. Anti-Userinfo Spoofing & Full Registrable Domain Preservation
    // -------------------------------------------------------------------------

    @Test
    fun `userinfo spoofing urls display real host and never show trusted userinfo`() {
        val spoofUrl = "https://trusted.example@evil.example/login?next=account"
        assertEquals("evil.example", UrlUtils.extractRawHost(spoofUrl))
        assertEquals("evil.example", UrlUtils.extractHost(spoofUrl))
        val stripped = UrlUtils.stripUserinfo(spoofUrl)
        assertEquals("https://evil.example/login?next=account", stripped)
        assertFalse(stripped.contains("trusted.example"))

        val display = UrlUtils.formatDisplayUrl(spoofUrl)
        assertEquals("evil.example", display.hostPart)
        assertFalse(display.hostPart.contains("@"))
        assertFalse(display.hostPart.contains("trusted.example"))
    }

    @Test
    fun `splitHostForDisplay preserves full registrable domain even with deep subdomains`() {
        val deep = UrlUtils.splitHostForDisplay("https://login.secure.portal.mybank.co.uk/verify")
        assertEquals("login.secure.portal.", deep.subdomainPrefix)
        assertEquals("mybank.co.uk", deep.registrableDomain)

        val simple = UrlUtils.splitHostForDisplay("https://www.example.com/page")
        assertEquals("example.com", simple.registrableDomain)

        val ipHost = UrlUtils.splitHostForDisplay("http://192.168.1.50:8080/files")
        assertEquals("", ipHost.subdomainPrefix)
        assertEquals("192.168.1.50", ipHost.registrableDomain)
    }

    // -------------------------------------------------------------------------
    // 6. Single-Source Blocked-Tracker Count (Monotonic, Deduped, Clean Reset)
    // -------------------------------------------------------------------------

    @Test
    fun `blocked tracker counter is monotonic within navigation and resets cleanly on commit`() {
        var counter = TabTrackerCountState()
        counter = TabTrackerCounter.onDocumentCommitted(counter, navigationId = 1L, committedUrl = "https://site.example/page1")
        assertEquals(0, counter.count)

        counter = TabTrackerCounter.recordBlocked(counter, navigationId = 1L, dedupeKey = "gecko:https://ads.example/a.js")
        counter = TabTrackerCounter.recordBlocked(counter, navigationId = 1L, dedupeKey = "gecko:https://ads.example/a.js") // duplicate
        counter = TabTrackerCounter.recordBlocked(counter, navigationId = 1L, dedupeKey = "ext:https://track.example/t.js")
        assertEquals(2, counter.count)

        // Stale navigation event must be ignored
        val afterStale = TabTrackerCounter.recordBlocked(counter, navigationId = 99L, dedupeKey = "ext:stale")
        assertEquals(2, afterStale.count)

        // Same-document #fragment commit keeps count intact
        counter = TabTrackerCounter.onDocumentCommitted(counter, navigationId = 1L, committedUrl = "https://site.example/page1#section-2")
        assertEquals(2, counter.count)

        // New document commit resets cleanly to 0
        counter = TabTrackerCounter.onDocumentCommitted(counter, navigationId = 2L, committedUrl = "https://site.example/page2")
        assertEquals(0, counter.count)

        counter = TabTrackerCounter.recordBlocked(counter, navigationId = 2L, dedupeKey = "ext:https://ad2.example/x.js")
        assertEquals(1, counter.count)
    }

    // -------------------------------------------------------------------------
    // 7. Five Heavy Artwork Themes & Dark Website Integration
    // -------------------------------------------------------------------------

    @Test
    fun `all five heavy artwork themes activate dark web mode and bundle compressed webp drawables`() {
        val artworkModes = listOf(
            LumaThemeMode.NEBULA to "img_theme_nebula.webp",
            LumaThemeMode.GALAXY to "img_theme_galaxy.webp",
            LumaThemeMode.PLANET_SURFACE to "img_theme_planet_surface.webp",
            LumaThemeMode.DEEP_SPACE_STATION to "img_theme_deep_space_station.webp",
            LumaThemeMode.AURORA_SKY to "img_theme_aurora_sky.webp"
        )
        val resDir = File("src/main/res/drawable-nodpi").takeIf { it.exists() }
            ?: File("app/src/main/res/drawable-nodpi")

        artworkModes.forEach { (mode, fileName) ->
            assertTrue("${mode.name} should have artwork", mode.hasArtwork)
            assertTrue(
                "${mode.name} must make websites dark even when system is light",
                DarkWebsitePolicy.isDarkThemeActive(mode, isPrivateMode = false, isSystemDark = false)
            )
            assertNotNull(DarkWebsitePolicy.firstPaintBackgroundHex(mode, isPrivateMode = false, isSystemDark = false))
            val asset = File(resDir, fileName)
            assertTrue("Missing compressed artwork ${asset.path}", asset.exists())
            assertTrue("Artwork ${asset.name} should be compressed (< 250 KB), was ${asset.length()} bytes", asset.length() in 5_000L..250_000L)
        }
    }

    // -------------------------------------------------------------------------
    // Helper: Minimal JVM X509Certificate stub for deterministic unit testing
    // -------------------------------------------------------------------------

    private fun fakeX509Certificate(
        subjectDn: String,
        issuerDn: String,
        sanDns: List<String>,
        notBeforeMs: Long,
        notAfterMs: Long,
        encodedBytes: ByteArray
    ): X509Certificate = object : X509Certificate() {
        private val subject = X500Principal(subjectDn)
        private val issuer = X500Principal(issuerDn)

        override fun getSubjectX500Principal(): X500Principal = subject
        override fun getIssuerX500Principal(): X500Principal = issuer
        override fun getNotBefore(): Date = Date(notBeforeMs)
        override fun getNotAfter(): Date = Date(notAfterMs)
        override fun getEncoded(): ByteArray = encodedBytes
        override fun getSubjectAlternativeNames(): MutableCollection<MutableList<*>> =
            sanDns.map { mutableListOf<Any>(2, it) }.toMutableList()

        override fun hasUnsupportedCriticalExtension(): Boolean = false
        override fun getCriticalExtensionOIDs(): MutableSet<String> = mutableSetOf()
        override fun getNonCriticalExtensionOIDs(): MutableSet<String> = mutableSetOf()
        override fun getExtensionValue(oid: String?): ByteArray? = null
        override fun checkValidity() = Unit
        override fun checkValidity(date: Date?) = Unit
        override fun getVersion(): Int = 3
        override fun getSerialNumber(): BigInteger = BigInteger.ONE
        override fun getIssuerDN(): Principal = issuer
        override fun getSubjectDN(): Principal = subject
        override fun getTBSCertificate(): ByteArray = encodedBytes
        override fun getSignature(): ByteArray = ByteArray(0)
        override fun getSigAlgName(): String = "SHA256withRSA"
        override fun getSigAlgOID(): String = "1.2.840.113549.1.1.11"
        override fun getSigAlgParams(): ByteArray? = null
        override fun getIssuerUniqueID(): BooleanArray? = null
        override fun getSubjectUniqueID(): BooleanArray? = null
        override fun getKeyUsage(): BooleanArray? = null
        override fun getBasicConstraints(): Int = -1
        override fun verify(key: PublicKey?) = Unit
        override fun verify(key: PublicKey?, sigProvider: String?) = Unit
        override fun toString(): String = "FakeCert($subjectDn)"
        override fun getPublicKey(): PublicKey = object : PublicKey {
            override fun getAlgorithm(): String = "RSA"
            override fun getFormat(): String = "X.509"
            override fun getEncoded(): ByteArray = ByteArray(0)
        }
    }
}
