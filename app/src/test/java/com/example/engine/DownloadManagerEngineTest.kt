package com.example.engine

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.BrowserRepository
import com.example.data.DownloadEntity
import com.example.data.DownloadStatus
import com.example.data.LumaDatabase
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.RandomAccessFile
import java.net.InetSocketAddress
import java.security.MessageDigest
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DownloadManagerEngineTest {

    private lateinit var context: Context
    private lateinit var db: LumaDatabase
    private lateinit var repository: BrowserRepository
    private var server: HttpServer? = null

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        File(context.filesDir, "download_parts").deleteRecursively()
        File(context.filesDir, "downloads").deleteRecursively()
        db = Room.inMemoryDatabaseBuilder(context, LumaDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = BrowserRepository(db, com.example.data.SettingsStore(context))
    }

    @After
    fun tearDown() {
        server?.stop(0)
        server = null
        db.close()
        File(context.filesDir, "download_parts").deleteRecursively()
        File(context.filesDir, "downloads").deleteRecursively()
    }

    // =========================================================================
    // PURE PLANNER, FILENAME, STORAGE & INTEGRITY TESTS
    // =========================================================================

    @Test
    fun `chooses optimal thread counts and builds contiguous non-overlapping byte segments`() {
        assertEquals(1, DownloadManagerEngine.chooseThreadCount(512L * 1024L, supportsRange = true))
        assertEquals(4, DownloadManagerEngine.chooseThreadCount(1024L * 1024L, supportsRange = true))
        assertEquals(1, DownloadManagerEngine.chooseThreadCount(100L * 1024L * 1024L, supportsRange = false))
        assertEquals(4, DownloadManagerEngine.chooseThreadCount(5L * 1024L * 1024L, supportsRange = true))
        assertEquals(6, DownloadManagerEngine.chooseThreadCount(24L * 1024L * 1024L, supportsRange = true))
        assertEquals(8, DownloadManagerEngine.chooseThreadCount(128L * 1024L * 1024L, supportsRange = true))

        val total = 262_147L // odd prime-ish size to verify remainder handling
        val segments = DownloadManagerEngine.buildSegments(total, 4)
        assertEquals(4, segments.size)
        assertEquals(0L, segments.first().startByte)
        assertEquals(total - 1L, segments.last().endByte)
        for (i in 1 until segments.size) {
            assertEquals(segments[i - 1].endByte + 1L, segments[i].startByte)
        }
        assertEquals(total, segments.sumOf { it.totalLength })
    }

    @Test
    fun `extracts Content-Disposition filenames, deduplicates names, and enforces storage headroom`() {
        assertEquals(
            "quarterly report.pdf",
            DownloadManagerEngine.extractContentDispositionFileName(
                """attachment; filename="fallback.pdf"; filename*=UTF-8''quarterly%20report.pdf"""
            )
        )
        assertEquals(
            "LumaBrowser-1.0.8.apk",
            DownloadManagerEngine.extractContentDispositionFileName(
                """attachment; filename="LumaBrowser-1.0.8.apk""""
            )
        )
        assertEquals(
            "archive (1).zip",
            DownloadManagerEngine.deduplicateFileName("archive.zip", setOf("archive.zip"))
        )
        assertEquals(
            "archive (2).zip",
            DownloadManagerEngine.deduplicateFileName("archive.zip", setOf("archive.zip", "archive (1).zip"))
        )

        assertTrue(DownloadManagerEngine.hasSufficientStorage(availableBytes = 200L * 1024 * 1024, totalBytes = 50L * 1024 * 1024))
        assertFalse(DownloadManagerEngine.hasSufficientStorage(availableBytes = 40L * 1024 * 1024, totalBytes = 20L * 1024 * 1024))
    }

    // =========================================================================
    // REAL LOCAL HTTP SERVER INTEGRATION TESTS
    // =========================================================================

    @Test
    fun `downloads file across parallel HTTP Range workers with exact byte-for-byte SHA-256 verification`() = runBlocking {
        val payload = buildDeterministicBytes(256 * 1024, seed = 17)
        val expectedHash = sha256Hex(payload)
        val receivedRanges = CopyOnWriteArrayList<String>()

        val port = startTestServer { path, method, headers, respond ->
            when (path) {
                "/redirect" -> respond(302, mapOf("Location" to "/file.bin"), ByteArray(0))
                "/file.bin" -> {
                    val baseHeaders = mutableMapOf(
                        "Accept-Ranges" to "bytes",
                        "ETag" to "\"v1-etag\"",
                        "Content-Type" to "application/octet-stream",
                        "Content-Disposition" to "attachment; filename=\"parallel_test.bin\""
                    )
                    if (method == "HEAD") {
                        baseHeaders["Content-Length"] = payload.size.toString()
                        respond(200, baseHeaders, ByteArray(0))
                    } else {
                        val range = headers["range"]
                        if (range != null && range.startsWith("bytes=")) {
                            receivedRanges.add(range)
                            val (start, end) = parseRange(range, payload.size)
                            val slice = payload.copyOfRange(start, end + 1)
                            baseHeaders["Content-Range"] = "bytes $start-$end/${payload.size}"
                            baseHeaders["Content-Length"] = slice.size.toString()
                            respond(206, baseHeaders, slice)
                        } else {
                            baseHeaders["Content-Length"] = payload.size.toString()
                            respond(200, baseHeaders, payload)
                        }
                    }
                }
                else -> respond(404, emptyMap(), ByteArray(0))
            }
        }

        val id = repository.insertDownload(
            DownloadEntity(
                fileName = "initial.bin",
                url = "http://127.0.0.1:$port/redirect",
                mimeType = "application/octet-stream",
                status = DownloadStatus.DOWNLOADING.name
            )
        )

        DownloadManagerEngine.executeManagedDownload(
            context = context,
            repository = repository,
            downloadId = id,
            request = DownloadRequestMeta(
                url = "http://127.0.0.1:$port/redirect",
                expectedSha256 = expectedHash,
                minParallelBytes = 32L * 1024L
            ),
            resumeFromDisk = false,
            pauseFlag = AtomicBoolean(false),
            cancelFlag = AtomicBoolean(false),
            onStatusMessage = {}
        )

        val row = repository.findDownloadById(id)
        assertNotNull(row)
        assertEquals("Download failed: ${row?.errorMessage}", DownloadStatus.COMPLETED.name, row?.status)
        // Must have executed at least 4 parallel byte-range requests
        assertTrue("Expected >= 4 Range requests, got ${receivedRanges.size}", receivedRanges.size >= 4)
        assertEquals("parallel_test.bin", row?.fileName)
        assertEquals(payload.size.toLong(), row?.bytesDownloaded)
        assertTrue(row?.supportsRange == true)

        val publishedUri = row?.localUri.orEmpty()
        assertTrue("Expected non-blank published URI", publishedUri.isNotBlank())
        assertEquals(expectedHash, readPublishedSha256(publishedUri))
        assertFalse(File(context.filesDir, "download_parts/dl_$id.part").exists())
        assertFalse(File(context.filesDir, "download_parts/dl_$id.state.json").exists())
    }

    @Test
    fun `falls back cleanly to single connection when server does not support Range`() = runBlocking {
        val payload = buildDeterministicBytes(140 * 1024, seed = 42)
        val expectedHash = sha256Hex(payload)

        val port = startTestServer { _, method, _, respond ->
            val headers = mapOf(
                "Content-Type" to "application/octet-stream",
                "Content-Length" to payload.size.toString()
            )
            if (method == "HEAD") {
                respond(200, headers, ByteArray(0))
            } else {
                respond(200, headers, payload)
            }
        }

        val id = repository.insertDownload(
            DownloadEntity(
                fileName = "single.bin",
                url = "http://127.0.0.1:$port/single.bin",
                mimeType = "application/octet-stream",
                status = DownloadStatus.DOWNLOADING.name
            )
        )

        DownloadManagerEngine.executeManagedDownload(
            context = context,
            repository = repository,
            downloadId = id,
            request = DownloadRequestMeta(
                url = "http://127.0.0.1:$port/single.bin",
                fileNameHint = "single.bin",
                expectedSha256 = expectedHash,
                minParallelBytes = 32L * 1024L
            ),
            resumeFromDisk = false,
            pauseFlag = AtomicBoolean(false),
            cancelFlag = AtomicBoolean(false),
            onStatusMessage = {}
        )

        val row = repository.findDownloadById(id)
        assertEquals("Download failed: ${row?.errorMessage}", DownloadStatus.COMPLETED.name, row?.status)
        assertFalse(row?.supportsRange == true)
        assertTrue(
            "Expected honest fallback reason in connectionModeNote, got '${row?.connectionModeNote}'",
            row?.connectionModeNote?.contains("Single connection", ignoreCase = true) == true
        )
        val publishedUri = row?.localUri.orEmpty()
        assertTrue("Expected non-blank published URI", publishedUri.isNotBlank())
        assertEquals(expectedHash, readPublishedSha256(publishedUri))
    }

    @Test
    fun `probes and engages parallel workers even when server omits Accept-Ranges header`() = runBlocking {
        val payload = buildDeterministicBytes(192 * 1024, seed = 73)
        val expectedHash = sha256Hex(payload)
        val receivedRanges = CopyOnWriteArrayList<String>()

        val port = startTestServer { _, method, headers, respond ->
            val baseHeaders = mutableMapOf(
                "Content-Type" to "application/octet-stream",
                "ETag" to "\"no-accept-ranges-etag\""
            )
            // Intentionally omit Accept-Ranges and reject HEAD with 405 to simulate real CDNs
            if (method == "HEAD") {
                respond(405, baseHeaders, ByteArray(0))
            } else {
                val range = headers["range"]
                if (range != null && range.startsWith("bytes=")) {
                    receivedRanges.add(range)
                    val (start, end) = parseRange(range, payload.size)
                    val slice = payload.copyOfRange(start, end + 1)
                    baseHeaders["Content-Range"] = "bytes $start-$end/${payload.size}"
                    baseHeaders["Content-Length"] = slice.size.toString()
                    respond(206, baseHeaders, slice)
                } else {
                    baseHeaders["Content-Length"] = payload.size.toString()
                    respond(200, baseHeaders, payload)
                }
            }
        }

        val id = repository.insertDownload(
            DownloadEntity(
                fileName = "cdn_file.bin",
                url = "http://127.0.0.1:$port/cdn_file.bin",
                mimeType = "application/octet-stream",
                status = DownloadStatus.DOWNLOADING.name
            )
        )

        DownloadManagerEngine.executeManagedDownload(
            context = context,
            repository = repository,
            downloadId = id,
            request = DownloadRequestMeta(
                url = "http://127.0.0.1:$port/cdn_file.bin",
                fileNameHint = "cdn_file.bin",
                expectedSha256 = expectedHash,
                minParallelBytes = 32L * 1024L
            ),
            resumeFromDisk = false,
            pauseFlag = AtomicBoolean(false),
            cancelFlag = AtomicBoolean(false),
            onStatusMessage = {}
        )

        val row = repository.findDownloadById(id)
        assertEquals("Download failed: ${row?.errorMessage}", DownloadStatus.COMPLETED.name, row?.status)
        assertTrue("Expected >= 4 Range requests, got ${receivedRanges.size}", receivedRanges.size >= 4)
        assertTrue(row?.supportsRange == true)
        assertEquals(expectedHash, readPublishedSha256(row?.localUri.orEmpty()))
    }

    @Test
    fun `forwards cookies only across same-site redirect hops and builds targeted download notification intent`() {
        assertTrue(
            DownloadManagerEngine.shouldForwardCookieOnHop(
                "https://files.example.org/download/1",
                "https://cdn.example.org/blob/1"
            )
        )
        assertFalse(
            DownloadManagerEngine.shouldForwardCookieOnHop(
                "https://files.example.org/download/1",
                "https://thirdparty-storage.net/blob/1"
            )
        )

        val intent = DownloadNotificationHelper.buildOpenDownloadsIntent(context, downloadId = 42L)
        assertTrue(intent.getBooleanExtra(DownloadNotificationHelper.EXTRA_OPEN_DOWNLOADS, false))
        assertEquals(42L, intent.getLongExtra(DownloadNotificationHelper.EXTRA_DOWNLOAD_ID, -1L))
    }

    @Test
    fun `resumes persisted partial segments with If-Range without re-downloading completed chunks`() = runBlocking {
        val payload = buildDeterministicBytes(256 * 1024, seed = 99)
        val expectedHash = sha256Hex(payload)
        val rangeRequests = CopyOnWriteArrayList<Pair<String, String>>()

        val port = startTestServer { _, method, headers, respond ->
            val baseHeaders = mutableMapOf(
                "Accept-Ranges" to "bytes",
                "ETag" to "\"resume-etag-1\"",
                "Content-Type" to "application/octet-stream"
            )
            if (method == "HEAD") {
                baseHeaders["Content-Length"] = payload.size.toString()
                respond(200, baseHeaders, ByteArray(0))
            } else {
                val range = headers["range"].orEmpty()
                val ifRange = headers["if-range"].orEmpty()
                rangeRequests.add(range to ifRange)
                val (start, end) = parseRange(range, payload.size)
                val slice = payload.copyOfRange(start, end + 1)
                baseHeaders["Content-Range"] = "bytes $start-$end/${payload.size}"
                baseHeaders["Content-Length"] = slice.size.toString()
                respond(206, baseHeaders, slice)
            }
        }

        val url = "http://127.0.0.1:$port/resumable.bin"
        val id = repository.insertDownload(
            DownloadEntity(
                fileName = "resumable.bin",
                url = url,
                mimeType = "application/octet-stream",
                bytesDownloaded = 64L * 1024L,
                totalBytes = payload.size.toLong(),
                status = DownloadStatus.PAUSED.name,
                etag = "\"resume-etag-1\"",
                supportsRange = true
            )
        )

        // Seed persisted .part with segment 0 already written and segments 1..3 remaining
        val partsDir = File(context.filesDir, "download_parts").apply { mkdirs() }
        val partFile = File(partsDir, "dl_$id.part")
        RandomAccessFile(partFile, "rw").use { raf ->
            raf.setLength(payload.size.toLong())
            raf.seek(0L)
            raf.write(payload, 0, 64 * 1024)
        }
        val segments = DownloadManagerEngine.buildSegments(payload.size.toLong(), 4)
        segments[0].writtenBytes = segments[0].totalLength
        writeSeededState(
            file = File(partsDir, "dl_$id.state.json"),
            url = url,
            fileName = "resumable.bin",
            totalBytes = payload.size.toLong(),
            etag = "\"resume-etag-1\"",
            segments = segments
        )

        DownloadManagerEngine.executeManagedDownload(
            context = context,
            repository = repository,
            downloadId = id,
            request = DownloadRequestMeta(
                url = url,
                fileNameHint = "resumable.bin",
                expectedSha256 = expectedHash,
                minParallelBytes = 32L * 1024L
            ),
            resumeFromDisk = true,
            pauseFlag = AtomicBoolean(false),
            cancelFlag = AtomicBoolean(false),
            onStatusMessage = {}
        )

        val row = repository.findDownloadById(id)
        assertEquals("Download failed: ${row?.errorMessage}", DownloadStatus.COMPLETED.name, row?.status)
        // Only the 3 unfinished segments should have been requested, all carrying If-Range
        assertEquals(3, rangeRequests.size)
        assertTrue(rangeRequests.none { it.first.startsWith("bytes=0-") })
        assertTrue(rangeRequests.all { it.second == "\"resume-etag-1\"" })

        val publishedUri = row?.localUri.orEmpty()
        assertTrue("Expected non-blank published URI", publishedUri.isNotBlank())
        assertEquals(expectedHash, readPublishedSha256(publishedUri))
    }

    @Test
    fun `restarts cleanly without corruption when remote ETag changes between pause and resume`() = runBlocking {
        val oldPayload = buildDeterministicBytes(128 * 1024, seed = 1)
        val newPayload = buildDeterministicBytes(128 * 1024, seed = 2)
        val newHash = sha256Hex(newPayload)
        val currentEtag = AtomicReference("\"v2-changed\"")

        val port = startTestServer { _, method, headers, respond ->
            val baseHeaders = mutableMapOf(
                "Accept-Ranges" to "bytes",
                "ETag" to currentEtag.get(),
                "Content-Type" to "application/octet-stream"
            )
            if (method == "HEAD") {
                baseHeaders["Content-Length"] = newPayload.size.toString()
                respond(200, baseHeaders, ByteArray(0))
            } else {
                val range = headers["range"]
                if (range != null && range.startsWith("bytes=")) {
                    val (start, end) = parseRange(range, newPayload.size)
                    val slice = newPayload.copyOfRange(start, end + 1)
                    baseHeaders["Content-Range"] = "bytes $start-$end/${newPayload.size}"
                    baseHeaders["Content-Length"] = slice.size.toString()
                    respond(206, baseHeaders, slice)
                } else {
                    baseHeaders["Content-Length"] = newPayload.size.toString()
                    respond(200, baseHeaders, newPayload)
                }
            }
        }

        val url = "http://127.0.0.1:$port/updated.bin"
        val id = repository.insertDownload(
            DownloadEntity(
                fileName = "updated.bin",
                url = url,
                mimeType = "application/octet-stream",
                bytesDownloaded = 32L * 1024L,
                totalBytes = oldPayload.size.toLong(),
                status = DownloadStatus.PAUSED.name,
                etag = "\"v1-old\"",
                supportsRange = true
            )
        )

        // Seed stale v1 partial data on disk
        val partsDir = File(context.filesDir, "download_parts").apply { mkdirs() }
        val partFile = File(partsDir, "dl_$id.part")
        RandomAccessFile(partFile, "rw").use { raf ->
            raf.setLength(oldPayload.size.toLong())
            raf.seek(0L)
            raf.write(oldPayload, 0, 32 * 1024)
        }
        val segments = DownloadManagerEngine.buildSegments(oldPayload.size.toLong(), 4)
        segments[0].writtenBytes = segments[0].totalLength
        writeSeededState(
            file = File(partsDir, "dl_$id.state.json"),
            url = url,
            fileName = "updated.bin",
            totalBytes = oldPayload.size.toLong(),
            etag = "\"v1-old\"",
            segments = segments
        )

        DownloadManagerEngine.executeManagedDownload(
            context = context,
            repository = repository,
            downloadId = id,
            request = DownloadRequestMeta(
                url = url,
                fileNameHint = "updated.bin",
                expectedSha256 = newHash,
                minParallelBytes = 32L * 1024L
            ),
            resumeFromDisk = true,
            pauseFlag = AtomicBoolean(false),
            cancelFlag = AtomicBoolean(false),
            onStatusMessage = {}
        )

        val row = repository.findDownloadById(id)
        assertEquals("Download failed: ${row?.errorMessage}", DownloadStatus.COMPLETED.name, row?.status)
        val publishedUri = row?.localUri.orEmpty()
        assertTrue("Expected non-blank published URI", publishedUri.isNotBlank())
        assertEquals(newHash, readPublishedSha256(publishedUri))
    }

    @Test
    fun `app kill recovery converts stale DOWNLOADING rows into resumable PAUSED state`() = runBlocking {
        val id = repository.insertDownload(
            DownloadEntity(
                fileName = "interrupted.zip",
                url = "https://files.example.org/interrupted.zip",
                mimeType = "application/zip",
                bytesDownloaded = 12345L,
                totalBytes = 99999L,
                status = DownloadStatus.DOWNLOADING.name
            )
        )
        repository.recoverInterruptedDownloads()
        val recovered = repository.findDownloadById(id)
        assertEquals(DownloadStatus.PAUSED.name, recovered?.status)
        assertEquals(12345L, recovered?.bytesDownloaded)
    }

    // =========================================================================
    // TEST HELPERS
    // =========================================================================

    private fun startTestServer(
        handler: (
            path: String,
            method: String,
            headers: Map<String, String>,
            respond: (Int, Map<String, String>, ByteArray) -> Unit
        ) -> Unit
    ): Int {
        val srv = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        srv.executor = Executors.newFixedThreadPool(8)
        srv.createContext("/") { exchange ->
            try {
                val reqHeaders = exchange.requestHeaders.entries.associate { (k, v) -> k.lowercase() to v.joinToString(",") }
                handler(exchange.requestURI.path, exchange.requestMethod, reqHeaders) { status, respHeaders, body ->
                    respHeaders.forEach { (k, v) -> exchange.responseHeaders.set(k, v) }
                    if (exchange.requestMethod == "HEAD" || body.isEmpty()) {
                        exchange.sendResponseHeaders(status, -1)
                    } else {
                        exchange.sendResponseHeaders(status, body.size.toLong())
                        exchange.responseBody.use { it.write(body) }
                    }
                }
            } finally {
                exchange.close()
            }
        }
        srv.start()
        server = srv
        return srv.address.port
    }

    private fun parseRange(rangeHeader: String, totalLength: Int): Pair<Int, Int> {
        val spec = rangeHeader.removePrefix("bytes=").trim()
        val parts = spec.split('-')
        val start = parts[0].toInt()
        val end = parts.getOrNull(1)?.takeIf { it.isNotBlank() }?.toInt() ?: (totalLength - 1)
        return start to end.coerceAtMost(totalLength - 1)
    }

    private fun buildDeterministicBytes(size: Int, seed: Int): ByteArray {
        val out = ByteArray(size)
        for (i in 0 until size) {
            out[i] = ((i * 31 + seed * 17) and 0xFF).toByte()
        }
        return out
    }

    private fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.joinToString("") { "%02x".format(it) }
    }

    private fun readPublishedSha256(localUri: String): String {
        val uri = android.net.Uri.parse(localUri)
        val bytes = if (uri.scheme == "file") {
            File(requireNotNull(uri.path)).readBytes()
        } else {
            requireNotNull(context.contentResolver.openInputStream(uri)).use { it.readBytes() }
        }
        return sha256Hex(bytes)
    }

    private fun writeSeededState(
        file: File,
        url: String,
        fileName: String,
        totalBytes: Long,
        etag: String,
        segments: List<DownloadSegment>
    ) {
        val segArr = JSONArray()
        segments.forEach { s ->
            segArr.put(
                JSONObject()
                    .put("i", s.index)
                    .put("s", s.startByte)
                    .put("e", s.endByte)
                    .put("w", s.writtenBytes)
            )
        }
        val json = JSONObject()
            .put("url", url)
            .put("finalUrl", url)
            .put("fileName", fileName)
            .put("mimeType", "application/octet-stream")
            .put("totalBytes", totalBytes)
            .put("etag", etag)
            .put("lastModified", "")
            .put("referer", "")
            .put("userAgent", "LumaTest/1.0")
            .put("cookieHeader", "")
            .put("supportsRange", true)
            .put("expectedSha256", "")
            .put("segments", segArr)
        file.writeText(json.toString())
    }
}
