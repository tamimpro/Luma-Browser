package com.example

import com.example.core.AstronomyCalculator
import com.example.core.BrowserSettings
import com.example.core.BrowserTab
import com.example.core.DarkWebsitePolicy
import com.example.core.DohProvider
import com.example.core.LocalNetworkPolicy
import com.example.core.LumaThemeMode
import com.example.core.PageSecurityState
import com.example.core.PrivacyLevel
import com.example.core.UrlUtils
import com.example.engine.FtpClientEngine
import com.example.engine.FtpErrorKind
import com.example.engine.FtpListOutcome
import com.example.engine.GeckoEngineManager
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.File
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.InetAddress
import java.net.ServerSocket
import java.nio.charset.StandardCharsets
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

class Round10FeaturesTest {

    // -------------------------------------------------------------------------
    // 1. Dark Theme = All Websites Load Dark + Per-site opt-out + Light stays light
    // -------------------------------------------------------------------------

    @Test
    fun `dark website policy activates for dark themes and keeps light theme light`() {
        assertTrue(DarkWebsitePolicy.isDarkThemeActive(LumaThemeMode.DEEP_SPACE, isPrivateMode = false, isSystemDark = false))
        assertTrue(DarkWebsitePolicy.isDarkThemeActive(LumaThemeMode.NEBULA, isPrivateMode = false, isSystemDark = false))
        assertTrue(DarkWebsitePolicy.isDarkThemeActive(LumaThemeMode.AMOLED_BLACK, isPrivateMode = false, isSystemDark = false))
        assertFalse(DarkWebsitePolicy.isDarkThemeActive(LumaThemeMode.LUNAR_LIGHT, isPrivateMode = false, isSystemDark = true))
        assertTrue(DarkWebsitePolicy.isDarkThemeActive(LumaThemeMode.LUNAR_LIGHT, isPrivateMode = true, isSystemDark = false))
        assertTrue(DarkWebsitePolicy.isDarkThemeActive(LumaThemeMode.DYNAMIC, isPrivateMode = false, isSystemDark = true))
        assertFalse(DarkWebsitePolicy.isDarkThemeActive(LumaThemeMode.DYNAMIC, isPrivateMode = false, isSystemDark = false))
    }

    @Test
    fun `per site force dark opt out only affects that host and preserves global dark theme`() {
        val disabled = DarkWebsitePolicy.withHostForceDarkDisabled(
            disabledHosts = emptySet(),
            urlOrHost = "https://www.example.com/article",
            disabled = true
        )
        assertTrue("example.com" in disabled)

        // Disabled host skips smart forced dark
        assertFalse(
            DarkWebsitePolicy.shouldApplySmartDarkToHost(
                urlOrHost = "https://m.example.com/read",
                themeMode = LumaThemeMode.DEEP_SPACE,
                isPrivateMode = false,
                isSystemDark = true,
                disabledHosts = disabled
            )
        )
        // Non-disabled host without native dark gets smart AMOLED dark under dark theme
        assertTrue(
            DarkWebsitePolicy.shouldApplySmartDarkToHost(
                urlOrHost = "https://wikipedia.org/wiki/Moon",
                themeMode = LumaThemeMode.DEEP_SPACE,
                isPrivateMode = false,
                isSystemDark = true,
                disabledHosts = disabled
            )
        )
        // Light theme never forces dark even if host is not disabled
        assertFalse(
            DarkWebsitePolicy.shouldApplySmartDarkToHost(
                urlOrHost = "https://wikipedia.org/wiki/Moon",
                themeMode = LumaThemeMode.LUNAR_LIGHT,
                isPrivateMode = false,
                isSystemDark = false,
                disabledHosts = emptySet()
            )
        )
    }

    // -------------------------------------------------------------------------
    // 2. Local Network Bypass + FTP/FTPS URL parsing + Credential Redaction
    // -------------------------------------------------------------------------

    @Test
    fun `local and private network hosts bypass DoH and HTTPS-Only while public hosts do not`() {
        val localHosts = listOf(
            "http://192.168.1.50:8080/status",
            "ftp://192.168.0.10:2121/Movies",
            "http://10.0.0.5/",
            "http://172.16.20.3/",
            "http://127.0.0.1:8000/",
            "http://localhost:3000/",
            "http://nas.local/files",
            "ftp://[::1]:2121/",
            "http://[fe80::1]/",
            "http://[fd12:3456::1]/"
        )
        localHosts.forEach { url ->
            assertTrue("Expected LAN bypass for $url", LocalNetworkPolicy.shouldBypassDoh(url))
            assertTrue("Expected HTTPS-Only bypass for $url", LocalNetworkPolicy.shouldBypassHttpsOnly(url))
        }

        val publicHosts = listOf(
            "https://example.com/",
            "https://1.1.1.1/",
            "https://172.32.0.1/",
            "https://8.8.8.8/"
        )
        publicHosts.forEach { url ->
            assertFalse("Public host must not bypass DoH: $url", LocalNetworkPolicy.shouldBypassDoh(url))
            assertFalse("Public host must not bypass HTTPS-Only: $url", LocalNetworkPolicy.shouldBypassHttpsOnly(url))
        }
    }

    @Test
    fun `ftp and ftps urls parse cleanly and never expose credentials in display or redacted urls`() {
        val parsed = LocalNetworkPolicy.parseFtpUrl("ftp://alice:s3cr3t@192.168.1.42:2121/Shared/Photos")
        assertNotNull(parsed)
        assertEquals("ftp", parsed!!.scheme)
        assertEquals("192.168.1.42", parsed.host)
        assertEquals(2121, parsed.port)
        assertEquals("/Shared/Photos", parsed.path)
        assertEquals("alice", parsed.username)
        assertEquals("s3cr3t", parsed.password)

        val redacted = parsed.toRedactedUrl()
        assertEquals("ftp://192.168.1.42:2121/Shared/Photos", redacted)
        assertFalse(redacted.contains("alice"))
        assertFalse(redacted.contains("s3cr3t"))

        val display = UrlUtils.formatDisplayUrl("ftps://bob:hunter2@nas.local:990/Backups")
        val displayFull = "${display.hostPart}${display.restPart}"
        assertFalse(displayFull.contains("bob"))
        assertFalse(displayFull.contains("hunter2"))
        assertTrue(display.hostPart.contains("nas.local"))

        val resolved = UrlUtils.resolveInput("ftp://192.168.1.10:2121/media", com.example.core.SearchEngine.GOOGLE)
        assertEquals("ftp://192.168.1.10:2121/media", resolved)

        val lanHttp = UrlUtils.resolveInput("192.168.1.1:8080", com.example.core.SearchEngine.GOOGLE)
        assertEquals("http://192.168.1.1:8080", lanHttp)
    }

    @Test
    fun `ftp parsers handle epsv pasv mlsd unix and dos listings accurately`() {
        assertEquals(50123, FtpClientEngine.parseEpsvPort("229 Entering Extended Passive Mode (|||50123|)"))
        val pasv = FtpClientEngine.parsePasvEndpoint("227 Entering Passive Mode (192,168,1,5,195,80)")
        assertEquals("192.168.1.5" to (195 * 256 + 80), pasv)

        val mlsd = FtpClientEngine.parseDirectoryListing(
            lines = listOf(
                "type=dir;modify=20260501120000; Movies",
                "type=file;size=4096;modify=20260502143000; readme.txt",
                "type=cdir; ."
            ),
            currentDir = "/",
            isMlsd = true
        )
        assertEquals(2, mlsd.size)
        assertTrue(mlsd[0].isDirectory)
        assertEquals("Movies", mlsd[0].name)
        assertEquals("/Movies", mlsd[0].fullPath)
        assertFalse(mlsd[1].isDirectory)
        assertEquals(4096L, mlsd[1].sizeBytes)

        val unix = FtpClientEngine.parseDirectoryListing(
            lines = listOf(
                "drwxr-xr-x 2 root root 4096 May 01 12:00 Photos",
                "-rw-r--r-- 1 root root 1048576 May 02 14:30 video clip.mp4"
            ),
            currentDir = "/Share",
            isMlsd = false
        )
        assertEquals(2, unix.size)
        assertTrue(unix[0].isDirectory)
        assertEquals("/Share/Photos", unix[0].fullPath)
        assertEquals("video clip.mp4", unix[1].name)
        assertEquals(1048576L, unix[1].sizeBytes)

        val dos = FtpClientEngine.parseDirectoryListing(
            lines = listOf(
                "05-01-26  12:00PM       <DIR>          Docs",
                "05-02-26  02:30PM                2048 report.pdf"
            ),
            currentDir = "/",
            isMlsd = false
        )
        assertEquals(2, dos.size)
        assertTrue(dos[0].isDirectory)
        assertEquals("Docs", dos[0].name)
        assertEquals(2048L, dos[1].sizeBytes)
    }

    @Test
    fun `loopback mini ftp server verifies live directory listing and REST offset download`() = runBlocking {
        val payloadBytes = "LumaBrowser-FTP-Resume-Payload-0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ".toByteArray(StandardCharsets.UTF_8)
        val controlServer = ServerSocket(0, 5, InetAddress.getByName("127.0.0.1"))
        val port = controlServer.localPort
        val running = AtomicBoolean(true)

        val serverThread = thread(isDaemon = true) {
            while (running.get()) {
                val client = try {
                    controlServer.accept()
                } catch (_: Throwable) {
                    break
                }
                thread(isDaemon = true) {
                    client.use { sock ->
                        val reader = BufferedReader(InputStreamReader(sock.getInputStream(), StandardCharsets.UTF_8))
                        val writer = BufferedWriter(OutputStreamWriter(sock.getOutputStream(), StandardCharsets.UTF_8))
                        fun send(line: String) {
                            writer.write("$line\r\n")
                            writer.flush()
                        }
                        var passiveServer: ServerSocket? = null
                        var restOffset = 0L
                        send("220 LumaMiniFTP ready")
                        try {
                            while (true) {
                                val cmdLine = reader.readLine() ?: break
                                val cmd = cmdLine.substringBefore(' ').uppercase()
                                val arg = cmdLine.substringAfter(' ', "")
                                when (cmd) {
                                    "USER" -> send("331 Anonymous ok")
                                    "PASS" -> send("230 Login successful")
                                    "FEAT" -> {
                                        send("211-Features:")
                                        send(" REST STREAM")
                                        send(" MLSD")
                                        send("211 End")
                                    }
                                    "OPTS" -> send("200 UTF8 set")
                                    "TYPE" -> send("200 Switching to Binary mode")
                                    "CWD" -> send("250 Directory changed to $arg")
                                    "EPSV" -> {
                                        passiveServer?.close()
                                        passiveServer = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))
                                        send("229 Entering Extended Passive Mode (|||${passiveServer!!.localPort}|)")
                                    }
                                    "MLSD" -> {
                                        send("150 Opening MLSD data connection")
                                        passiveServer?.accept()?.use { data ->
                                            val out = data.getOutputStream()
                                            out.write("type=dir;modify=20260501100000; FolderA\r\n".toByteArray(StandardCharsets.UTF_8))
                                            out.write("type=file;size=${payloadBytes.size};modify=20260502100000; sample.txt\r\n".toByteArray(StandardCharsets.UTF_8))
                                            out.flush()
                                        }
                                        send("226 Transfer complete")
                                    }
                                    "REST" -> {
                                        restOffset = arg.trim().toLongOrNull() ?: 0L
                                        send("350 Restarting at $restOffset")
                                    }
                                    "RETR" -> {
                                        send("150 Opening binary data connection")
                                        passiveServer?.accept()?.use { data ->
                                            val start = restOffset.toInt().coerceIn(0, payloadBytes.size)
                                            data.getOutputStream().write(payloadBytes, start, payloadBytes.size - start)
                                            data.getOutputStream().flush()
                                        }
                                        restOffset = 0L
                                        send("226 Transfer complete")
                                    }
                                    "QUIT" -> {
                                        send("221 Goodbye")
                                        break
                                    }
                                    else -> send("502 Command not implemented")
                                }
                            }
                        } catch (_: Throwable) {
                        } finally {
                            runCatching { passiveServer?.close() }
                        }
                    }
                }
            }
        }

        try {
            val parsedRoot = LocalNetworkPolicy.parseFtpUrl("ftp://127.0.0.1:$port/")!!
            val outcome = FtpClientEngine.listDirectory(parsedRoot)
            assertTrue("Expected FTP listing success, got $outcome", outcome is FtpListOutcome.Success)
            val success = outcome as FtpListOutcome.Success
            assertTrue(success.supportsRestResume)
            assertEquals(2, success.entries.size)
            assertEquals("FolderA", success.entries[0].name)
            assertEquals("sample.txt", success.entries[1].name)

            // Download with REST resume from offset 16
            val tempFile = File.createTempFile("luma_ftp_rest_test", ".txt")
            try {
                tempFile.writeBytes(payloadBytes.copyOfRange(0, 16))
                val fileUrl = parsedRoot.withPath("/sample.txt")
                val totalWritten = FtpClientEngine.downloadFileToDisk(
                    parsed = fileUrl,
                    targetFile = tempFile,
                    startOffset = 16L,
                    credentials = null,
                    preferExplicitTls = false,
                    pauseFlag = AtomicBoolean(false),
                    cancelFlag = AtomicBoolean(false),
                    onProgress = { _, _, _ -> }
                )
                assertEquals(payloadBytes.size.toLong(), totalWritten)
                assertEquals(
                    String(payloadBytes, StandardCharsets.UTF_8),
                    tempFile.readText(StandardCharsets.UTF_8)
                )
            } finally {
                tempFile.delete()
            }
        } finally {
            running.set(false)
            runCatching { controlServer.close() }
            serverThread.join(1000)
        }
    }

    // -------------------------------------------------------------------------
    // 3. Honest 3-State Security, Safe Defaults, Plain English Privacy, Sky Card, Gecko Prefs
    // -------------------------------------------------------------------------

    @Test
    fun `browser tab starts with neutral security state while loading and settings keep safe defaults`() {
        val tab = BrowserTab(id = "t1", url = "https://example.com", isLoading = true)
        assertEquals(PageSecurityState.LOADING_NEUTRAL, tab.securityState)

        val defaults = BrowserSettings()
        assertTrue(defaults.httpsOnlyEnabled)
        assertFalse(defaults.webRtcEnabled)
        assertTrue(defaults.popupAllowedSites.isEmpty())
        assertEquals(100, defaults.defaultTextZoomPercent)
        assertTrue(defaults.forceDarkDisabledHosts.isEmpty())

        // Plain-English privacy wording: zero raw Gecko pref names in user-facing summaries
        PrivacyLevel.entries.forEach { level ->
            assertFalse(level.summary.contains("resistFingerprinting", ignoreCase = true))
            assertFalse(level.title.contains("resistFingerprinting", ignoreCase = true))
        }
    }

    @Test
    fun `astronomy calculator uses device timezone without GPS wording or hardcoded LA`() {
        val dhakaNow = ZonedDateTime.of(2026, 6, 15, 20, 0, 0, 0, ZoneId.of("Asia/Dhaka"))
        val snap = AstronomyCalculator.compute(now = dhakaNow)
        assertTrue(snap.locationLabel.contains("Dhaka"))
        assertFalse(snap.locationLabel.contains("Los Angeles", ignoreCase = true))
        assertFalse(snap.locationLabel.contains("GPS", ignoreCase = true))
        assertTrue(snap.locationLabel.contains("approximate location", ignoreCase = true))

        val coordSnap = AstronomyCalculator.compute(now = dhakaNow, latitude = 23.81, longitude = 90.41)
        assertFalse(coordSnap.locationLabel.contains("GPS", ignoreCase = true))
        assertTrue(coordSnap.locationLabel.contains("Approximate location"))
    }

    @Test
    fun `gecko prefs yaml enforces DoH ECH LAN exclusion WebRTC block and dark scheme`() {
        val darkSettings = BrowserSettings(
            themeMode = LumaThemeMode.DEEP_SPACE,
            dohProvider = DohProvider.CLOUDFLARE,
            webRtcEnabled = false,
            httpsOnlyEnabled = true
        )
        GeckoEngineManager.setSystemDarkTheme(false)
        val yaml = GeckoEngineManager.buildRuntimeConfigYaml(darkSettings)
        assertTrue(yaml.contains("network.trr.mode: 3"))
        assertTrue(yaml.contains("network.dns.echconfig.enabled: true"))
        assertTrue(yaml.contains("network.trr.excluded-domains:"))
        assertTrue(yaml.contains("localhost"))
        assertTrue(yaml.contains("media.peerconnection.enabled: false"))
        assertTrue(yaml.contains("layout.css.prefers-color-scheme.content-override: 0"))

        val lightSettings = darkSettings.copy(themeMode = LumaThemeMode.LUNAR_LIGHT)
        GeckoEngineManager.setSystemDarkTheme(true)
        val lightYaml = GeckoEngineManager.buildRuntimeConfigYaml(lightSettings)
        assertTrue(lightYaml.contains("layout.css.prefers-color-scheme.content-override: 1"))
    }
}
