package com.example.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AppUpdaterTest {

    @Test
    fun `parses valid github release json and marks newer build available`() {
        val sampleJson = """
            {
              "tag_name": "latest",
              "name": "LumaBrowser CI Build (versionCode: 3)",
              "body": "Automated build",
              "assets": [
                {
                  "name": "other-file.txt",
                  "size": 100,
                  "updated_at": "2026-12-15T12:00:00Z",
                  "browser_download_url": "https://github.com/tamimpro/Luma-Browser/releases/download/latest/other-file.txt"
                },
                {
                  "name": "lumabrowser-debug.apk",
                  "size": 45678901,
                  "updated_at": "2026-12-15T12:05:00Z",
                  "browser_download_url": "https://github.com/tamimpro/Luma-Browser/releases/download/latest/lumabrowser-debug.apk"
                }
              ]
            }
        """.trimIndent()

        val outcome = AppUpdater.parseAndEvaluateRelease(
            jsonBody = sampleJson,
            installedVersionCode = 2,
            installedBuildTimeMillis = 1700000000000L,
            installedApkSizeBytes = 40000000L
        )
        assertTrue(outcome is ReleaseCheckOutcome.Success)
        val release = (outcome as ReleaseCheckOutcome.Success).release
        assertEquals("lumabrowser-debug.apk", release.assetName)
        assertEquals(45678901L, release.sizeBytes)
        assertEquals(3, release.remoteVersionCode)
        assertTrue(release.isUpdateAvailable)
    }

    @Test
    fun `does not flag currently running ci build as update when size matches within window`() {
        val buildTime = 1765800000000L // 2025-12-15T12:00:00Z
        val updatedTime = buildTime + 90_000L // 90 seconds later on CI upload
        assertFalse(
            AppUpdater.evaluateIsNewer(
                remoteVersionCode = null,
                assetUpdatedAtMillis = updatedTime,
                assetSizeBytes = 52_000_000L,
                installedVersionCode = 2,
                installedBuildTimeMillis = buildTime,
                installedApkSizeBytes = 52_000_000L
            )
        )
    }

    @Test
    fun `flags update when release asset timestamp is strictly newer beyond grace window`() {
        val buildTime = 1765800000000L
        val newerUpload = buildTime + 10 * 60_000L
        assertTrue(
            AppUpdater.evaluateIsNewer(
                remoteVersionCode = null,
                assetUpdatedAtMillis = newerUpload,
                assetSizeBytes = 53_111_222L,
                installedVersionCode = 2,
                installedBuildTimeMillis = buildTime,
                installedApkSizeBytes = 52_000_000L
            )
        )
    }

    @Test
    fun `rejects untrusted download url or missing expected asset`() {
        val wrongHostJson = """
            {
              "name": "Bad Release",
              "assets": [
                {
                  "name": "lumabrowser-debug.apk",
                  "size": 123456,
                  "updated_at": "2026-12-15T12:05:00Z",
                  "browser_download_url": "https://evil.example.com/lumabrowser-debug.apk"
                }
              ]
            }
        """.trimIndent()
        val outcome = AppUpdater.parseAndEvaluateRelease(wrongHostJson, 2, 0L, 0L)
        assertTrue(outcome is ReleaseCheckOutcome.Failure)

        assertTrue(AppUpdater.isAllowedDownloadUrl(AppUpdater.ALLOWED_DOWNLOAD_URL))
        assertFalse(AppUpdater.isAllowedDownloadUrl("http://github.com/tamimpro/Luma-Browser/releases/download/latest/lumabrowser-debug.apk"))
        assertFalse(AppUpdater.isAllowedDownloadUrl("https://github.com/someone/else/releases/download/latest/lumabrowser-debug.apk"))
    }
}
