package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.darkweb.DarkWebFlowStage
import com.example.darkweb.DarkWebIssueKind
import com.example.darkweb.DarkWebPolicy
import com.example.darkweb.DarkWebSearchEngine
import com.example.darkweb.DarkWebStore
import com.example.darkweb.DarkWebTabRecord
import com.example.darkweb.TabType
import com.example.darkweb.TorConnectionState
import com.example.darkweb.TorPhase
import com.example.darkweb.TorSecurityLevel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Round43DarkWebTest {

    private fun projectFile(pathFromRoot: String): File {
        val fromRoot = File(pathFromRoot)
        if (fromRoot.exists()) return fromRoot
        return File(pathFromRoot.removePrefix("app/"))
    }

    @Test
    fun versionAndUserAgentMatchRound43() {
        assertEquals(44, BuildConfig.VERSION_CODE)
        assertEquals("1.2.41", BuildConfig.VERSION_NAME)
        val gradle = projectFile("app/build.gradle.kts").readText()
        assertTrue(gradle.contains("versionCode = 44"))
        assertTrue(gradle.contains("""versionName = "1.2.41""""))
        assertTrue(gradle.contains("guardianproject.tor.android"))
        val flm = projectFile("app/src/main/java/com/example/data/FilterListManager.kt").readText()
        assertTrue(flm.contains("LumaBrowser/1.2.41"))
    }

    @Test
    fun manifestIsolatesDarkWebComponentsInDedicatedProcess() {
        val manifest = projectFile("app/src/main/AndroidManifest.xml").readText()
        assertTrue(manifest.contains("android.permission.FOREGROUND_SERVICE_DATA_SYNC"))
        assertTrue(manifest.contains("""android:name=".darkweb.DarkWebActivity""""))
        assertTrue(manifest.contains("""android:name=".darkweb.tor.LumaTorForegroundService""""))
        assertTrue(manifest.contains("""android:name="org.torproject.jni.TorService""""))
        assertTrue(manifest.contains("""android:process=":darkweb""""))
    }

    @Test
    fun tabTypeIncludesDarkWebBesideNormalAndPrivate() {
        assertEquals(listOf(TabType.NORMAL, TabType.PRIVATE, TabType.DARK_WEB), TabType.entries)
        assertEquals(TabType.DARK_WEB, TabType.fromId("dark_web"))
    }

    @Test
    fun bootstrapParserHandlesRealTorControlEventsAndIgnoresNoise() {
        val parsed = DarkWebPolicy.parseBootstrapEvent(
            """NOTICE BOOTSTRAP PROGRESS=45 TAG=requesting_descriptors SUMMARY="Asking for relay descriptors""""
        )
        assertNotNull(parsed)
        assertEquals(45, parsed?.percent)
        assertEquals("requesting_descriptors", parsed?.tag)
        assertEquals("Asking for relay descriptors", parsed?.summary)
        assertNull(DarkWebPolicy.parseBootstrapEvent("unrelated status message"))
    }

    @Test
    fun torStateTransitionsFailClosedUntilCircuitAndPortReady() {
        var state = TorConnectionState(phase = TorPhase.STARTING)
        assertFalse(state.isReadyForTraffic)
        assertFalse(DarkWebPolicy.isSafeToLoadOverTor(state, "https://duck.ai"))

        state = DarkWebPolicy.applyBootstrapEvent(
            state,
            """BOOTSTRAP PROGRESS=100 TAG=done SUMMARY="Done""""
        )
        assertEquals(TorPhase.VERIFYING_CIRCUIT, state.phase)
        assertFalse(state.isReadyForTraffic)
        assertFalse(DarkWebPolicy.isSafeToLoadOverTor(state, "https://duck.ai"))

        state = DarkWebPolicy.onCircuitBuilt(state, circuitId = "42", socksPort = 9050)
        assertEquals(TorPhase.CONNECTED, state.phase)
        assertTrue(state.isReadyForTraffic)
        assertTrue(DarkWebPolicy.isSafeToLoadOverTor(state, "https://duck.ai"))
        assertTrue(
            DarkWebPolicy.isSafeToLoadOverTor(
                state,
                "http://${DarkWebSearchEngine.AHMIA.onionHost}/search/?q=test"
            )
        )
        // Local/private addresses stay blocked even when Tor is connected.
        assertFalse(DarkWebPolicy.isSafeToLoadOverTor(state, "http://192.168.1.1/"))
        assertFalse(DarkWebPolicy.isSafeToLoadOverTor(state, "http://127.0.0.1:8080/"))

        state = DarkWebPolicy.onTorFailure(state, "circuit timeout")
        assertEquals(TorPhase.ERROR, state.phase)
        assertEquals(0, state.socksPort)
        assertEquals(1, state.consecutiveFailures)
        assertFalse(DarkWebPolicy.isSafeToLoadOverTor(state, "https://duck.ai"))

        val disconnected = DarkWebPolicy.onTorDisconnected()
        assertEquals(TorPhase.DISCONNECTED, disconnected.phase)
        assertFalse(disconnected.isReadyForTraffic)
    }

    @Test
    fun geckoConfigYamlForcesSocks5RemoteDnsFailClosedAndSecurityLevels() {
        val disconnectedYaml = DarkWebPolicy.buildDarkWebGeckoConfigYaml(0, TorSecurityLevel.STANDARD)
        assertTrue(disconnectedYaml.contains("network.proxy.type: 1"))
        assertTrue(disconnectedYaml.contains("network.proxy.socks: \"127.0.0.1\""))
        assertTrue(disconnectedYaml.contains("network.proxy.socks_port: 9"))
        assertTrue(disconnectedYaml.contains("network.proxy.socks_version: 5"))
        assertTrue(disconnectedYaml.contains("network.proxy.socks_remote_dns: true"))
        assertTrue(disconnectedYaml.contains("network.proxy.failover_direct: false"))
        assertTrue(disconnectedYaml.contains("network.trr.mode: 5"))
        assertTrue(disconnectedYaml.contains("network.http.http3.enable: false"))
        assertTrue(disconnectedYaml.contains("media.peerconnection.enabled: false"))
        assertTrue(disconnectedYaml.contains("dom.serviceWorkers.enabled: false"))
        assertTrue(disconnectedYaml.contains("privacy.resistFingerprinting: true"))
        assertTrue(disconnectedYaml.contains("privacy.firstparty.isolate: true"))

        val safestYaml = DarkWebPolicy.buildDarkWebGeckoConfigYaml(9050, TorSecurityLevel.SAFEST)
        assertTrue(safestYaml.contains("network.proxy.socks_port: 9050"))
        assertTrue(safestYaml.contains("javascript.enabled: false"))
        assertTrue(safestYaml.contains("javascript.options.ion: false"))
        assertTrue(safestYaml.contains("javascript.options.wasm: false"))
        assertTrue(safestYaml.contains("webgl.disabled: true"))
        assertTrue(safestYaml.contains("svg.disabled: true"))
    }

    @Test
    fun onionValidationLookalikeAndClearnetProxyDetection() {
        val ddgOnion = DarkWebSearchEngine.DUCKDUCKGO_ONION.onionHost
        val ahmiaOnion = DarkWebSearchEngine.AHMIA.onionHost
        assertTrue(DarkWebPolicy.isValidV3OnionHost(ddgOnion))
        assertTrue(DarkWebPolicy.isValidV3OnionHost(ahmiaOnion))
        assertNull(DarkWebPolicy.detectLookalikeOnion(ddgOnion))
        assertNull(DarkWebPolicy.detectLookalikeOnion(ahmiaOnion))

        val lookalike = "duckduckgogg42xjoc72x3sjasowoarfbgcmvfimaftt6twagswzczzz.onion"
        assertNotNull(DarkWebPolicy.detectLookalikeOnion(lookalike))
        assertNotNull(DarkWebPolicy.detectLookalikeOnion("example.onion.to"))
        assertTrue(DarkWebPolicy.isClearnetOnionProxy("example.onion.ws"))
        assertFalse(DarkWebPolicy.isValidV3OnionHost("short.onion"))
        assertNotNull(
            DarkWebPolicy.parseOnionLocationHeader("https://$ddgOnion/")
        )
        assertNull(DarkWebPolicy.parseOnionLocationHeader("http://invalid.onion/"))
    }

    @Test
    fun verifiedSearchEnginesAndAddressMismatchDetection() {
        assertEquals(
            setOf(DarkWebSearchEngine.DUCKDUCKGO_ONION, DarkWebSearchEngine.AHMIA),
            DarkWebSearchEngine.entries.toSet()
        )
        val ddg = DarkWebSearchEngine.DUCKDUCKGO_ONION
        assertFalse(DarkWebPolicy.isSearchEngineAddressMismatch(ddg, "https://${ddg.onionHost}/?q=privacy"))
        assertFalse(DarkWebPolicy.isSearchEngineAddressMismatch(ddg, "https://duckduckgo.com/html/?q=privacy"))
        assertTrue(DarkWebPolicy.isSearchEngineAddressMismatch(ddg, "https://fake-duckduckgo.example/?q=privacy"))

        val resolvedSafest = DarkWebPolicy.resolveDarkWebInput("tor guide", ddg, TorSecurityLevel.SAFEST)
        assertTrue(resolvedSafest.contains("/html/?q=tor+guide"))
        assertEquals(
            "http://${DarkWebSearchEngine.AHMIA.onionHost}",
            DarkWebPolicy.resolveDarkWebInput(DarkWebSearchEngine.AHMIA.onionHost, ddg)
        )
    }

    @Test
    fun unsafeDownloadsRedirectsAndExternalSchemesAreFlagged() {
        assertTrue(DarkWebPolicy.isUnsafeOrExecutableDownload("payload.apk", "application/vnd.android.package-archive", null))
        assertTrue(DarkWebPolicy.isUnsafeOrExecutableDownload("script.sh", "text/plain", null))
        assertFalse(DarkWebPolicy.isUnsafeOrExecutableDownload("report.txt", "text/plain", "https://example.com/report.txt"))

        assertTrue(
            DarkWebPolicy.isSuspiciousRedirect(
                "http://${DarkWebSearchEngine.AHMIA.onionHost}/",
                "https://clearnet.example/"
            )
        )
        assertTrue(DarkWebPolicy.isExternalAppUri("intent://open#Intent;end"))
        assertTrue(DarkWebPolicy.isExternalAppUri("tel:+1234567890"))
    }

    @Test
    fun bridgeValidationIsHonestAboutUnbundledPluggableTransports() {
        val vanillaOnly = DarkWebPolicy.validateBridgeLines(
            "192.0.2.10:9001 AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA"
        )
        assertTrue(vanillaOnly.isValid)
        assertEquals(1, vanillaOnly.vanillaLines.size)
        assertTrue(vanillaOnly.unsupportedTransports.isEmpty())

        val obfs4 = DarkWebPolicy.validateBridgeLines(
            "obfs4 192.0.2.10:443 BBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBB cert=abc iat-mode=0"
        )
        assertFalse(obfs4.isValid)
        assertTrue("obfs4" in obfs4.unsupportedTransports)
        assertTrue(obfs4.summaryMessage.contains("not bundled", ignoreCase = true))
    }

    @Test
    fun noticeDeduplicationAndAll13TriggersBuiltCleanly() {
        assertEquals(13, DarkWebIssueKind.entries.size)
        DarkWebIssueKind.entries.forEach { kind ->
            val notice = DarkWebPolicy.buildNotice(kind, scope = "test.onion", detail = "detail")
            assertTrue(notice.title.isNotBlank())
            assertTrue(notice.message.isNotBlank())
            assertTrue(notice.actions.isNotEmpty())
        }
        val first = DarkWebPolicy.buildNotice(DarkWebIssueKind.MIXED_CONTENT, scope = "site.onion")
        assertTrue(DarkWebPolicy.shouldShowNotice(first.issueKey, emptySet(), null))
        assertFalse(DarkWebPolicy.shouldShowNotice(first.issueKey, emptySet(), first))
        assertFalse(DarkWebPolicy.shouldShowNotice(first.issueKey, setOf(first.issueKey), null))
    }

    @Test
    fun flowReducerCoversHideMeConfirmAndGoBack() {
        val disconnected = TorConnectionState()
        val r1 = DarkWebPolicy.onHideMeTapped(disconnected, acceptedWarning = false)
        assertEquals(DarkWebFlowStage.HIDING_YOU, r1.stage)
        assertTrue(r1.shouldStartTor)

        val r2 = DarkWebPolicy.onTorConnected(acceptedWarning = false)
        assertEquals(DarkWebFlowStage.CONFIRM_ENTER, r2.stage)
        assertFalse(r2.acceptedWarning)

        val back = DarkWebPolicy.onConfirmEnterGoBack()
        assertEquals(DarkWebFlowStage.ENTRANCE, back.stage)

        val entered = DarkWebPolicy.onConfirmEnterAccepted()
        assertEquals(DarkWebFlowStage.HOME, entered.stage)
        assertTrue(entered.acceptedWarning)
    }

    @Test
    fun darkWebStorePersistsAndClearsWithoutTouchingNormalDb() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        DarkWebStore.clearAllDarkWebSessionData(ctx, keepBridgeAndSecurityPrefs = false)
        val tab = DarkWebTabRecord(id = "dw-1", title = "Onion Tab", displayHost = "test.onion", isOnion = true)
        DarkWebStore.saveTabs(ctx, listOf(tab), tab.id)
        DarkWebStore.saveSecurityLevel(ctx, TorSecurityLevel.SAFER)
        DarkWebStore.saveTorStatusSnapshot(ctx, TorPhase.CONNECTED, 100)

        assertEquals(1, DarkWebStore.loadTabs(ctx).size)
        assertEquals("dw-1", DarkWebStore.getActiveTabId(ctx))
        assertEquals(TorSecurityLevel.SAFER, DarkWebStore.loadSecurityLevel(ctx))
        assertEquals(TorPhase.CONNECTED to 100, DarkWebStore.loadTorStatusSnapshot(ctx))

        DarkWebStore.clearAllDarkWebSessionData(ctx, keepBridgeAndSecurityPrefs = true)
        assertTrue(DarkWebStore.loadTabs(ctx).isEmpty())
        assertNull(DarkWebStore.getActiveTabId(ctx))
        assertEquals(TorSecurityLevel.SAFER, DarkWebStore.loadSecurityLevel(ctx))
        assertEquals(TorPhase.DISCONNECTED to 0, DarkWebStore.loadTorStatusSnapshot(ctx))
    }
}
