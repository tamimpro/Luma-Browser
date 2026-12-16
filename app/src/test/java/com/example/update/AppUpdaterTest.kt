package com.example.update

import com.sun.net.httpserver.HttpServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.net.InetSocketAddress
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AppUpdaterTest {

    @Test
    fun `updater points directly to release version json with 1 hour auto check and zero github api url`() {
        assertEquals(
            "https://github.com/tamimpro/Luma-Browser/releases/download/latest/version.json",
            AppUpdater.VERSION_JSON_URL
        )
        assertEquals(60 * 60_000L, AppUpdater.AUTO_CHECK_INTERVAL_MS)
        assertFalse(AppUpdater.VERSION_JSON_URL.contains("api.github.com"))
        assertFalse(AppUpdater.ALLOWED_DOWNLOAD_URL.contains("api.github.com"))
    }

    @Test
    fun `parses valid version json and compares versionCode accurately`() {
        val sampleJson = """
            {
              "versionCode": 6,
              "versionName": "1.0.5",
              "apk": "https://github.com/tamimpro/Luma-Browser/releases/download/latest/lumabrowser-debug.apk",
              "commit": "abc1234def5678"
            }
        """.trimIndent()

        val newer = AppUpdater.parseAndEvaluateVersionJson(sampleJson, installedVersionCode = 5)
        assertTrue(newer is ReleaseCheckOutcome.Success)
        val release = (newer as ReleaseCheckOutcome.Success).release
        assertEquals(6, release.remoteVersionCode)
        assertEquals("1.0.5", release.versionName)
        assertEquals("abc1234def5678", release.commit)
        assertEquals("lumabrowser-debug.apk", release.assetName)
        assertTrue(release.isUpdateAvailable)

        val same = AppUpdater.parseAndEvaluateVersionJson(sampleJson, installedVersionCode = 6)
        assertTrue(same is ReleaseCheckOutcome.Success)
        assertFalse((same as ReleaseCheckOutcome.Success).release.isUpdateAvailable)

        val older = AppUpdater.parseAndEvaluateVersionJson(sampleJson, installedVersionCode = 7)
        assertTrue(older is ReleaseCheckOutcome.Success)
        assertFalse((older as ReleaseCheckOutcome.Success).release.isUpdateAvailable)
    }

    @Test
    fun `rejects untrusted apk url or missing version fields`() {
        val wrongHostJson = """
            {
              "versionCode": 9,
              "versionName": "1.0.9",
              "apk": "https://evil.example.com/lumabrowser-debug.apk",
              "commit": "deadbeef"
            }
        """.trimIndent()
        assertTrue(AppUpdater.parseAndEvaluateVersionJson(wrongHostJson, 5) is ReleaseCheckOutcome.Failure)

        val missingCodeJson = """
            {
              "versionName": "1.0.9",
              "apk": "https://github.com/tamimpro/Luma-Browser/releases/download/latest/lumabrowser-debug.apk"
            }
        """.trimIndent()
        assertTrue(AppUpdater.parseAndEvaluateVersionJson(missingCodeJson, 5) is ReleaseCheckOutcome.Failure)

        assertTrue(AppUpdater.isAllowedDownloadUrl(AppUpdater.ALLOWED_DOWNLOAD_URL))
        assertFalse(AppUpdater.isAllowedDownloadUrl("http://github.com/tamimpro/Luma-Browser/releases/download/latest/lumabrowser-debug.apk"))
        assertFalse(AppUpdater.isAllowedDownloadUrl("https://github.com/someone/else/releases/download/latest/lumabrowser-debug.apk"))
    }

    @Test
    fun `sends If-None-Match ETag header and reuses cached json on 304 Not Modified across redirects`() {
        val body = """
            {
              "versionCode": 6,
              "versionName": "1.0.5",
              "apk": "https://github.com/tamimpro/Luma-Browser/releases/download/latest/lumabrowser-debug.apk",
              "commit": "1234567890abcdef"
            }
        """.trimIndent()
        val etagValue = "\"luma-v6-etag\""
        val targetHits = AtomicInteger(0)

        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/latest/version.json") { exchange ->
            exchange.responseHeaders.add("Location", "/cdn/version.json")
            exchange.sendResponseHeaders(302, -1)
            exchange.close()
        }
        server.createContext("/cdn/version.json") { exchange ->
            targetHits.incrementAndGet()
            val ifNoneMatch = exchange.requestHeaders.getFirst("If-None-Match")
            if (ifNoneMatch == etagValue) {
                exchange.responseHeaders.add("ETag", etagValue)
                exchange.sendResponseHeaders(304, -1)
            } else {
                val bytes = body.toByteArray()
                exchange.responseHeaders.add("ETag", etagValue)
                exchange.responseHeaders.add("Content-Type", "application/json")
                exchange.sendResponseHeaders(200, bytes.size.toLong())
                exchange.responseBody.use { it.write(bytes) }
            }
            exchange.close()
        }
        server.createContext("/error") { exchange ->
            exchange.sendResponseHeaders(503, -1)
            exchange.close()
        }
        server.start()
        try {
            val baseUrl = "http://127.0.0.1:${server.address.port}"

            // First fetch: 302 -> 200 with ETag
            val first = AppUpdater.fetchVersionJson(
                url = "$baseUrl/latest/version.json",
                cachedEtag = null,
                cachedJson = null,
                installedVersionCode = 5,
                allowLoopbackHttp = true
            )
            assertTrue(first is ReleaseCheckOutcome.Success)
            val firstOk = first as ReleaseCheckOutcome.Success
            assertFalse(firstOk.fromCache)
            assertEquals(etagValue, firstOk.etag)
            assertTrue(firstOk.release.isUpdateAvailable)
            assertEquals("1.0.5", firstOk.release.versionName)

            // Second fetch with cached ETag: 302 -> 304 Not Modified reuses cached JSON cleanly
            val second = AppUpdater.fetchVersionJson(
                url = "$baseUrl/latest/version.json",
                cachedEtag = firstOk.etag,
                cachedJson = firstOk.rawJson,
                installedVersionCode = 5,
                allowLoopbackHttp = true
            )
            assertTrue(second is ReleaseCheckOutcome.Success)
            val secondOk = second as ReleaseCheckOutcome.Success
            assertTrue(secondOk.fromCache)
            assertEquals(6, secondOk.release.remoteVersionCode)
            assertEquals(2, targetHits.get())

            // Error returns plain message without raw rate limit wording
            val err = AppUpdater.fetchVersionJson(
                url = "$baseUrl/error",
                cachedEtag = null,
                cachedJson = null,
                installedVersionCode = 5,
                allowLoopbackHttp = true
            )
            assertTrue(err is ReleaseCheckOutcome.Failure)
            val msg = (err as ReleaseCheckOutcome.Failure).message.lowercase()
            assertFalse(msg.contains("rate limit"))
            assertFalse(msg.contains("api.github.com"))
        } finally {
            server.stop(0)
        }
    }
}
