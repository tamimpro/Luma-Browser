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

    @Suppress("DEPRECATION")
    private fun fakePackageInfo(
        pkg: String,
        versionCode: Long,
        sigBytes: ByteArray?
    ): android.content.pm.PackageInfo {
        return android.content.pm.PackageInfo().apply {
            packageName = pkg
            this.versionCode = versionCode.toInt()
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
                longVersionCode = versionCode
            }
            if (sigBytes != null) {
                signatures = arrayOf(android.content.pm.Signature(sigBytes))
            }
        }
    }

    @Test
    fun `verifyPackageInfos accepts matching signer refuses mismatch and reports unreadable honestly`() {
        val pkg = "com.aistudio.lumabrowser.k7m2vx"
        val certA = "luma-signing-cert-A-bytes".toByteArray()
        val certB = "different-signing-cert-B-bytes".toByteArray()

        val installed = fakePackageInfo(pkg, versionCode = 7, sigBytes = certA)
        val matchingArchive = fakePackageInfo(pkg, versionCode = 8, sigBytes = certA)
        val mismatchedArchive = fakePackageInfo(pkg, versionCode = 8, sigBytes = certB)
        val emptyArchive = fakePackageInfo(pkg, versionCode = 8, sigBytes = null)

        // 1. Matching signer passes through exact extractSigningCertSha256 + evaluateSigningDigests path
        assertEquals(
            ApkVerifyResult.Valid,
            AppUpdater.verifyPackageInfos(
                installedInfo = installed,
                archiveInfo = matchingArchive,
                expectedPackageName = pkg,
                installedVersionCode = 7L
            )
        )

        // 2. Empty primary archive info recovers via GET_SIGNATURES legacyArchiveInfo fallback
        assertEquals(
            ApkVerifyResult.Valid,
            AppUpdater.verifyPackageInfos(
                installedInfo = installed,
                archiveInfo = emptyArchive,
                expectedPackageName = pkg,
                installedVersionCode = 7L,
                legacyArchiveInfo = matchingArchive
            )
        )

        // 3. Different non-empty signers on both sides returns SigningMismatch
        val mismatch = AppUpdater.verifyPackageInfos(
            installedInfo = installed,
            archiveInfo = mismatchedArchive,
            expectedPackageName = pkg,
            installedVersionCode = 7L
        )
        assertTrue("Expected SigningMismatch, got $mismatch", mismatch is ApkVerifyResult.SigningMismatch)

        // 4. Unreadable archive digests MUST return SigningUnreadable (never false SigningMismatch)
        val unreadable = AppUpdater.verifyPackageInfos(
            installedInfo = installed,
            archiveInfo = emptyArchive,
            expectedPackageName = pkg,
            installedVersionCode = 7L
        )
        assertTrue("Expected SigningUnreadable, got $unreadable", unreadable is ApkVerifyResult.SigningUnreadable)
        assertFalse((unreadable as ApkVerifyResult.SigningUnreadable).message.lowercase().contains("differs"))
    }

    @Test
    fun `downloadApkToFile resumes via HTTP Range after mid-stream drop and verifies final size`() {
        val fullPayload = ByteArray(40 * 1024) { idx -> (idx % 251).toByte() }
        val splitPoint = 16 * 1024
        val requestCount = AtomicInteger(0)
        val sawRangeHeader = java.util.concurrent.atomic.AtomicBoolean(false)

        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/lumabrowser-debug.apk") { exchange ->
            val attempt = requestCount.incrementAndGet()
            val range = exchange.requestHeaders.getFirst("Range")
            if (attempt == 1) {
                exchange.responseHeaders.add("Content-Type", "application/vnd.android.package-archive")
                exchange.sendResponseHeaders(200, fullPayload.size.toLong())
                exchange.responseBody.write(fullPayload, 0, splitPoint)
                exchange.responseBody.flush()
                exchange.close()
            } else if (range != null && range.startsWith("bytes=")) {
                sawRangeHeader.set(true)
                val start = range.removePrefix("bytes=").substringBefore('-').toInt()
                val remaining = fullPayload.size - start
                exchange.responseHeaders.add("Content-Range", "bytes $start-${fullPayload.size - 1}/${fullPayload.size}")
                exchange.sendResponseHeaders(206, remaining.toLong())
                exchange.responseBody.use { it.write(fullPayload, start, remaining) }
                exchange.close()
            } else {
                exchange.sendResponseHeaders(200, fullPayload.size.toLong())
                exchange.responseBody.use { it.write(fullPayload) }
                exchange.close()
            }
        }
        server.start()
        val tempDir = kotlin.io.path.createTempDirectory("luma-update-test").toFile()
        try {
            val target = java.io.File(tempDir, "lumabrowser-debug.apk")
            val result = AppUpdater.downloadApkToFile(
                url = "http://127.0.0.1:${server.address.port}/lumabrowser-debug.apk",
                targetFile = target,
                expectedReleaseSizeBytes = fullPayload.size.toLong(),
                cancelled = java.util.concurrent.atomic.AtomicBoolean(false),
                allowLoopbackHttp = true,
                onProgress = { _, _ -> }
            )
            assertTrue("Expected Completed after Range resume, got $result", result is ApkTransferResult.Completed)
            assertTrue("Expected second attempt to send Range header", sawRangeHeader.get())
            assertEquals(2, requestCount.get())
            assertEquals(fullPayload.size.toLong(), target.length())
            assertTrue(fullPayload.contentEquals(target.readBytes()))
        } finally {
            server.stop(0)
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun `entry update prompt checks on every open and resume and shows max once per cycle`() {
        // Check policy: runs when toggle is ON and updater flow is idle
        assertTrue(
            UpdateEntryPromptPolicy.shouldCheckOnAppOpen(
                promptsEnabled = true,
                isUpdateFlowBusy = false
            )
        )
        assertFalse(
            UpdateEntryPromptPolicy.shouldCheckOnAppOpen(
                promptsEnabled = false,
                isUpdateFlowBusy = false
            )
        )
        assertFalse(
            UpdateEntryPromptPolicy.shouldCheckOnAppOpen(
                promptsEnabled = true,
                isUpdateFlowBusy = true
            )
        )

        // Resume cycle reset rules
        assertTrue(
            UpdateEntryPromptPolicy.shouldResetPromptCycleOnResume(
                wasBackgrounded = true,
                isChangingConfiguration = false,
                backgroundDurationMs = UpdateEntryPromptPolicy.MIN_RESUME_BACKGROUND_MS,
                isOpeningExternalSettings = false
            )
        )
        assertFalse(
            UpdateEntryPromptPolicy.shouldResetPromptCycleOnResume(
                wasBackgrounded = false,
                isChangingConfiguration = false,
                backgroundDurationMs = 10_000L,
                isOpeningExternalSettings = false
            )
        )
        assertFalse(
            UpdateEntryPromptPolicy.shouldResetPromptCycleOnResume(
                wasBackgrounded = true,
                isChangingConfiguration = true,
                backgroundDurationMs = 10_000L,
                isOpeningExternalSettings = false
            )
        )
        assertFalse(
            UpdateEntryPromptPolicy.shouldResetPromptCycleOnResume(
                wasBackgrounded = true,
                isChangingConfiguration = false,
                backgroundDurationMs = 10_000L,
                isOpeningExternalSettings = true
            )
        )
        assertFalse(
            UpdateEntryPromptPolicy.shouldResetPromptCycleOnResume(
                wasBackgrounded = true,
                isChangingConfiguration = false,
                backgroundDurationMs = UpdateEntryPromptPolicy.MIN_RESUME_BACKGROUND_MS - 1L,
                isOpeningExternalSettings = false
            )
        )

        val newerRelease = ReleaseAssetInfo(
            remoteVersionCode = 20,
            versionName = "1.1.18",
            commit = "abcdef1",
            assetName = "lumabrowser-debug.apk",
            downloadUrl = AppUpdater.ALLOWED_DOWNLOAD_URL,
            sizeBytes = 0L,
            isUpdateAvailable = true
        )

        // Wait until opening finishes and home is ready
        assertFalse(
            UpdateEntryPromptPolicy.shouldShowEntryPrompt(
                promptsEnabled = true,
                openingFinished = false,
                homeReady = true,
                release = newerRelease,
                installedVersionCode = 19,
                dismissedThisCycle = false,
                shownThisCycle = false
            )
        )

        // Shows cleanly on open once home is ready
        assertTrue(
            UpdateEntryPromptPolicy.shouldShowEntryPrompt(
                promptsEnabled = true,
                openingFinished = true,
                homeReady = true,
                release = newerRelease,
                installedVersionCode = 19,
                dismissedThisCycle = false,
                shownThisCycle = false
            )
        )

        // Max once per cycle: once shown or dismissed with Later, stays hidden in same session
        assertFalse(
            UpdateEntryPromptPolicy.shouldShowEntryPrompt(
                promptsEnabled = true,
                openingFinished = true,
                homeReady = true,
                release = newerRelease,
                installedVersionCode = 19,
                dismissedThisCycle = false,
                shownThisCycle = true
            )
        )
        assertFalse(
            UpdateEntryPromptPolicy.shouldShowEntryPrompt(
                promptsEnabled = true,
                openingFinished = true,
                homeReady = true,
                release = newerRelease,
                installedVersionCode = 19,
                dismissedThisCycle = true,
                shownThisCycle = false
            )
        )

        // Does not stack over full update dialog
        assertFalse(
            UpdateEntryPromptPolicy.shouldShowEntryPrompt(
                promptsEnabled = true,
                openingFinished = true,
                homeReady = true,
                release = newerRelease,
                installedVersionCode = 19,
                dismissedThisCycle = false,
                shownThisCycle = false,
                isUpdateDialogVisible = true
            )
        )

        // After app resumes from background, cycle resets and same newer version prompts again
        assertTrue(
            UpdateEntryPromptPolicy.shouldShowEntryPrompt(
                promptsEnabled = true,
                openingFinished = true,
                homeReady = true,
                release = newerRelease,
                installedVersionCode = 19,
                dismissedThisCycle = false,
                shownThisCycle = false
            )
        )

        // Disabled setting switch or up-to-date release never shows
        assertFalse(
            UpdateEntryPromptPolicy.shouldShowEntryPrompt(
                promptsEnabled = false,
                openingFinished = true,
                homeReady = true,
                release = newerRelease,
                installedVersionCode = 19,
                dismissedThisCycle = false,
                shownThisCycle = false
            )
        )
        assertFalse(
            UpdateEntryPromptPolicy.shouldShowEntryPrompt(
                promptsEnabled = true,
                openingFinished = true,
                homeReady = true,
                release = newerRelease.copy(remoteVersionCode = 19, isUpdateAvailable = false),
                installedVersionCode = 19,
                dismissedThisCycle = false,
                shownThisCycle = false
            )
        )
    }
}
