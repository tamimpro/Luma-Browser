package com.example.engine

import com.example.core.LocalNetworkPolicy
import com.example.core.ParsedFtpUrl
import com.example.core.SafeUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.File
import java.io.IOException
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.io.RandomAccessFile
import java.net.ConnectException
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.nio.charset.StandardCharsets
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.atomic.AtomicBoolean
import javax.net.ssl.SSLException
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

data class FtpCredentials(
    val username: String,
    val password: String
)

data class FtpEntry(
    val name: String,
    val fullPath: String,
    val isDirectory: Boolean,
    val sizeBytes: Long,
    val modifiedAtMs: Long,
    val modifiedDisplay: String
)

enum class FtpErrorKind {
    UNREACHABLE,
    WRONG_PORT,
    LOGIN_REQUIRED,
    LOGIN_REJECTED,
    PERMISSION_DENIED,
    TIMEOUT,
    TLS_FAILED,
    NOT_FOUND,
    IO_ERROR
}

sealed interface FtpListOutcome {
    data class Success(
        val url: ParsedFtpUrl,
        val entries: List<FtpEntry>,
        val usedTls: Boolean,
        val supportsRestResume: Boolean,
        val serverBanner: String
    ) : FtpListOutcome

    data class Failure(
        val kind: FtpErrorKind,
        val message: String,
        val canRetryWithLogin: Boolean = false
    ) : FtpListOutcome
}

data class FtpProbeResult(
    val sizeBytes: Long,
    val supportsRest: Boolean,
    val usedTls: Boolean
)

/**
 * Pure Kotlin FTP & FTPS (explicit AUTH TLS + implicit 990) client engine.
 * - Connects directly via raw TCP/TLS sockets (bypasses browser DoH & HTTPS-Only automatically).
 * - Anonymous login by default; explicit credentials are held only in memory and NEVER logged.
 * - Parses MLSD, Unix LIST, and DOS/Windows LIST directory responses accurately.
 * - Supports FTP REST offset resume and honest single-connection streaming.
 */
object FtpClientEngine {

    private const val TAG = "FtpClientEngine"
    private const val CONNECT_TIMEOUT_MS = 8_000
    private const val READ_TIMEOUT_MS = 15_000

    private data class FtpReply(val code: Int, val lines: List<String>) {
        val message: String get() = lines.lastOrNull().orEmpty()
    }

    private class FtpSessionConn(
        var controlSocket: Socket,
        var reader: BufferedReader,
        var writer: BufferedWriter,
        var isTls: Boolean,
        val host: String
    ) : AutoCloseable {
        override fun close() {
            SafeUtils.safeRun(TAG) {
                writer.write("QUIT\r\n")
                writer.flush()
            }
            SafeUtils.safeRun(TAG) { reader.close() }
            SafeUtils.safeRun(TAG) { writer.close() }
            SafeUtils.safeRun(TAG) { controlSocket.close() }
        }
    }

    suspend fun listDirectory(
        parsed: ParsedFtpUrl,
        credentials: FtpCredentials? = null,
        preferExplicitTls: Boolean = parsed.isFtps
    ): FtpListOutcome = withContext(Dispatchers.IO) {
        var conn: FtpSessionConn? = null
        try {
            val (opened, banner, supportsRest) = openAuthenticatedSession(
                parsed = parsed,
                credentials = credentials,
                preferExplicitTls = preferExplicitTls
            )
            conn = opened

            val targetDir = LocalNetworkPolicy.normalizeFtpPath(parsed.path)
            val cwdReply = sendCommand(conn, "CWD $targetDir")
            if (cwdReply.code !in 200..299) {
                val kind = classifyCode(cwdReply.code, cwdReply.message)
                return@withContext FtpListOutcome.Failure(
                    kind = kind,
                    message = humanizeCodeError(kind, targetDir, cwdReply.message),
                    canRetryWithLogin = kind == FtpErrorKind.PERMISSION_DENIED
                )
            }

            // Try MLSD first for structured timestamps & sizes, fall back to LIST
            val (rawLines, isMlsd) = fetchDirectoryListingLines(conn)
            val entries = parseDirectoryListing(rawLines, targetDir, isMlsd)
            FtpListOutcome.Success(
                url = parsed.copy(path = targetDir),
                entries = entries,
                usedTls = conn.isTls,
                supportsRestResume = supportsRest,
                serverBanner = banner
            )
        } catch (e: FtpProtocolException) {
            FtpListOutcome.Failure(
                kind = e.kind,
                message = e.userMessage,
                canRetryWithLogin = e.kind == FtpErrorKind.LOGIN_REQUIRED ||
                    e.kind == FtpErrorKind.LOGIN_REJECTED ||
                    e.kind == FtpErrorKind.PERMISSION_DENIED
            )
        } catch (e: SocketTimeoutException) {
            FtpListOutcome.Failure(
                kind = FtpErrorKind.TIMEOUT,
                message = "Connection timed out while contacting ${parsed.host}:${parsed.port}."
            )
        } catch (e: UnknownHostException) {
            FtpListOutcome.Failure(
                kind = FtpErrorKind.UNREACHABLE,
                message = "Could not find server \"${parsed.host}\" on this network."
            )
        } catch (e: ConnectException) {
            val msg = e.message.orEmpty().lowercase(Locale.US)
            val isRefused = "refused" in msg
            FtpListOutcome.Failure(
                kind = if (isRefused) FtpErrorKind.WRONG_PORT else FtpErrorKind.UNREACHABLE,
                message = if (isRefused) {
                    "Connection refused by ${parsed.host}:${parsed.port}. Check that the FTP server is running and the port is correct."
                } else {
                    "Could not reach ${parsed.host}:${parsed.port}."
                }
            )
        } catch (e: SSLException) {
            FtpListOutcome.Failure(
                kind = FtpErrorKind.TLS_FAILED,
                message = "FTPS encryption handshake failed on ${parsed.host}:${parsed.port}."
            )
        } catch (e: Throwable) {
            FtpListOutcome.Failure(
                kind = FtpErrorKind.IO_ERROR,
                message = e.message?.takeIf { it.isNotBlank() } ?: "Could not load directory from ${parsed.host}."
            )
        } finally {
            conn?.close()
        }
    }

    suspend fun probeFile(
        parsed: ParsedFtpUrl,
        credentials: FtpCredentials? = null,
        preferExplicitTls: Boolean = parsed.isFtps
    ): FtpProbeResult = withContext(Dispatchers.IO) {
        var conn: FtpSessionConn? = null
        try {
            val (opened, _, supportsRest) = openAuthenticatedSession(
                parsed = parsed,
                credentials = credentials,
                preferExplicitTls = preferExplicitTls
            )
            conn = opened
            sendCommand(conn, "TYPE I")
            val sizeReply = sendCommand(conn, "SIZE ${parsed.path}")
            val sizeBytes = if (sizeReply.code == 213) {
                sizeReply.message.removePrefix("213").trim().toLongOrNull() ?: -1L
            } else {
                -1L
            }
            var verifiedRest = supportsRest
            if (verifiedRest) {
                val restReply = sendCommand(conn, "REST 0")
                verifiedRest = restReply.code == 350
            }
            FtpProbeResult(
                sizeBytes = sizeBytes,
                supportsRest = verifiedRest,
                usedTls = conn.isTls
            )
        } finally {
            conn?.close()
        }
    }

    /**
     * Streams a file from an FTP/FTPS server into [targetFile] starting at [startOffset] (when > 0 and supported).
     * Returns total bytes present in [targetFile] when finished or paused.
     */
    fun downloadFileToDisk(
        parsed: ParsedFtpUrl,
        targetFile: File,
        startOffset: Long,
        credentials: FtpCredentials?,
        preferExplicitTls: Boolean,
        pauseFlag: AtomicBoolean,
        cancelFlag: AtomicBoolean,
        onProgress: (bytesWrittenTotal: Long, usedTls: Boolean, supportsRest: Boolean) -> Unit
    ): Long {
        var conn: FtpSessionConn? = null
        var dataSocket: Socket? = null
        try {
            val (opened, _, supportsRestFeat) = openAuthenticatedSession(
                parsed = parsed,
                credentials = credentials,
                preferExplicitTls = preferExplicitTls
            )
            conn = opened
            val typeReply = sendCommand(conn, "TYPE I")
            if (typeReply.code !in 200..299) {
                throw FtpProtocolException(FtpErrorKind.IO_ERROR, "Server rejected binary transfer mode.")
            }

            var actualStart = 0L
            var supportsRest = supportsRestFeat
            if (startOffset > 0L) {
                val restReply = sendCommand(conn, "REST $startOffset")
                if (restReply.code == 350) {
                    actualStart = startOffset
                    supportsRest = true
                } else {
                    actualStart = 0L
                    supportsRest = false
                }
            }

            dataSocket = openPassiveDataSocket(conn)
            val retrReply = sendCommand(conn, "RETR ${parsed.path}")
            if (retrReply.code !in listOf(125, 150)) {
                val kind = classifyCode(retrReply.code, retrReply.message)
                throw FtpProtocolException(kind, humanizeCodeError(kind, parsed.path, retrReply.message))
            }

            var totalWritten = actualStart
            targetFile.parentFile?.mkdirs()
            RandomAccessFile(targetFile, "rw").use { raf ->
                if (actualStart == 0L) {
                    raf.setLength(0L)
                }
                raf.seek(actualStart)
                BufferedInputStream(dataSocket.getInputStream(), 64 * 1024).use { input ->
                    val buffer = ByteArray(64 * 1024)
                    var lastReportMs = 0L
                    while (true) {
                        if (cancelFlag.get() || pauseFlag.get()) {
                            break
                        }
                        val read = input.read(buffer)
                        if (read <= 0) break
                        raf.write(buffer, 0, read)
                        totalWritten += read
                        val now = System.currentTimeMillis()
                        if (now - lastReportMs >= 200L) {
                            lastReportMs = now
                            onProgress(totalWritten, conn.isTls, supportsRest)
                        }
                    }
                }
            }
            onProgress(totalWritten, conn.isTls, supportsRest)
            SafeUtils.safeRun(TAG) { dataSocket.close() }
            dataSocket = null

            if (!cancelFlag.get() && !pauseFlag.get()) {
                val doneReply = readReply(conn.reader)
                if (doneReply.code !in 200..299) {
                    throw FtpProtocolException(
                        FtpErrorKind.IO_ERROR,
                        "FTP transfer did not complete cleanly (${doneReply.code})."
                    )
                }
            }
            return totalWritten
        } finally {
            SafeUtils.safeRun(TAG) { dataSocket?.close() }
            conn?.close()
        }
    }

    private class FtpProtocolException(
        val kind: FtpErrorKind,
        val userMessage: String
    ) : IOException(userMessage)

    private fun openAuthenticatedSession(
        parsed: ParsedFtpUrl,
        credentials: FtpCredentials?,
        preferExplicitTls: Boolean
    ): Triple<FtpSessionConn, String, Boolean> {
        val rawSocket = Socket()
        rawSocket.connect(InetSocketAddress(parsed.host, parsed.port), CONNECT_TIMEOUT_MS)
        rawSocket.soTimeout = READ_TIMEOUT_MS

        var activeSocket: Socket = rawSocket
        var isTls = false

        // Implicit FTPS on port 990 wraps TLS immediately before reading banner
        if (parsed.isFtps && parsed.port == 990) {
            val sslFactory = SSLSocketFactory.getDefault() as SSLSocketFactory
            val sslSocket = sslFactory.createSocket(rawSocket, parsed.host, parsed.port, true) as SSLSocket
            sslSocket.soTimeout = READ_TIMEOUT_MS
            sslSocket.startHandshake()
            activeSocket = sslSocket
            isTls = true
        }

        val conn = FtpSessionConn(
            controlSocket = activeSocket,
            reader = BufferedReader(InputStreamReader(activeSocket.getInputStream(), StandardCharsets.UTF_8)),
            writer = BufferedWriter(OutputStreamWriter(activeSocket.getOutputStream(), StandardCharsets.UTF_8)),
            isTls = isTls,
            host = parsed.host
        )

        val greeting = readReply(conn.reader)
        if (greeting.code !in 200..299) {
            conn.close()
            throw FtpProtocolException(FtpErrorKind.IO_ERROR, "Unexpected FTP server greeting (${greeting.code}).")
        }

        // Upgrade to explicit FTPS (AUTH TLS) if requested or ftps:// on non-990 port
        if (!conn.isTls && preferExplicitTls) {
            val authReply = sendCommand(conn, "AUTH TLS")
            if (authReply.code == 234) {
                val sslFactory = SSLSocketFactory.getDefault() as SSLSocketFactory
                val sslSocket = sslFactory.createSocket(conn.controlSocket, parsed.host, parsed.port, true) as SSLSocket
                sslSocket.soTimeout = READ_TIMEOUT_MS
                sslSocket.startHandshake()
                conn.controlSocket = sslSocket
                conn.reader = BufferedReader(InputStreamReader(sslSocket.getInputStream(), StandardCharsets.UTF_8))
                conn.writer = BufferedWriter(OutputStreamWriter(sslSocket.getOutputStream(), StandardCharsets.UTF_8))
                conn.isTls = true
                sendCommand(conn, "PBSZ 0")
                sendCommand(conn, "PROT P")
            } else if (parsed.isFtps) {
                conn.close()
                throw FtpProtocolException(
                    FtpErrorKind.TLS_FAILED,
                    "Server does not support FTPS (AUTH TLS)."
                )
            }
        }

        // Authenticate: explicit credentials or anonymous by default
        val isAnonymous = credentials == null
        val user = credentials?.username?.takeIf { it.isNotBlank() } ?: "anonymous"
        val pass = credentials?.password ?: "luma@local"

        val userReply = sendCommand(conn, "USER $user")
        when (userReply.code) {
            230 -> Unit // logged in without password
            331, 332 -> {
                val passReply = sendCommand(conn, "PASS $pass")
                if (passReply.code !in 200..299) {
                    conn.close()
                    val kind = if (isAnonymous) FtpErrorKind.LOGIN_REQUIRED else FtpErrorKind.LOGIN_REJECTED
                    val msg = if (isAnonymous) {
                        "This FTP server requires a username and password."
                    } else {
                        "Login rejected by ${parsed.host}. Check your username and password."
                    }
                    throw FtpProtocolException(kind, msg)
                }
            }
            else -> {
                conn.close()
                val kind = if (isAnonymous) FtpErrorKind.LOGIN_REQUIRED else FtpErrorKind.LOGIN_REJECTED
                val msg = if (isAnonymous) {
                    "Anonymous access is disabled on ${parsed.host}. Sign in to continue."
                } else {
                    "Login rejected by ${parsed.host} (${userReply.code})."
                }
                throw FtpProtocolException(kind, msg)
            }
        }

        // Probe server features (REST STREAM, UTF8)
        var supportsRest = false
        val featReply = SafeUtils.safeCall(TAG, null) { sendCommand(conn, "FEAT") }
        if (featReply != null && featReply.code == 211) {
            val allFeat = featReply.lines.joinToString("\n").uppercase(Locale.US)
            supportsRest = "REST STREAM" in allFeat
            if ("UTF8" in allFeat) {
                SafeUtils.safeRun(TAG) { sendCommand(conn, "OPTS UTF8 ON") }
            }
        }

        return Triple(conn, greeting.message, supportsRest)
    }

    private fun fetchDirectoryListingLines(conn: FtpSessionConn): Pair<List<String>, Boolean> {
        sendCommand(conn, "TYPE A")
        // Attempt MLSD first
        val mlsdResult = SafeUtils.safeCall(TAG, null) {
            val ds = openPassiveDataSocket(conn)
            try {
                val r = sendCommand(conn, "MLSD")
                if (r.code in listOf(125, 150)) {
                    val lines = readAllDataLines(ds)
                    SafeUtils.safeRun(TAG) { ds.close() }
                    readReply(conn.reader)
                    lines
                } else {
                    SafeUtils.safeRun(TAG) { ds.close() }
                    null
                }
            } catch (t: Throwable) {
                SafeUtils.safeRun(TAG) { ds.close() }
                null
            }
        }
        if (mlsdResult != null) return mlsdResult to true

        // Fallback to standard LIST
        val ds = openPassiveDataSocket(conn)
        try {
            val listReply = sendCommand(conn, "LIST")
            if (listReply.code !in listOf(125, 150)) {
                val kind = classifyCode(listReply.code, listReply.message)
                throw FtpProtocolException(kind, humanizeCodeError(kind, "/", listReply.message))
            }
            val lines = readAllDataLines(ds)
            SafeUtils.safeRun(TAG) { ds.close() }
            readReply(conn.reader)
            return lines to false
        } finally {
            SafeUtils.safeRun(TAG) { ds.close() }
        }
    }

    private fun openPassiveDataSocket(conn: FtpSessionConn): Socket {
        // Try EPSV first (works across IPv4 & IPv6 + avoids NAT address mismatches)
        val epsvReply = sendCommand(conn, "EPSV")
        var dataHost = conn.host
        var dataPort = -1
        if (epsvReply.code == 229) {
            dataPort = parseEpsvPort(epsvReply.message) ?: -1
        }
        if (dataPort !in 1..65535) {
            val pasvReply = sendCommand(conn, "PASV")
            if (pasvReply.code != 227) {
                throw FtpProtocolException(
                    FtpErrorKind.IO_ERROR,
                    "FTP server refused passive mode (${pasvReply.code})."
                )
            }
            val parsed = parsePasvEndpoint(pasvReply.message)
                ?: throw FtpProtocolException(FtpErrorKind.IO_ERROR, "Invalid PASV response from FTP server.")
            // Always prefer the control connection's host if PASV returns 0.0.0.0 or a non-matching private IP
            dataHost = if (parsed.first == "0.0.0.0" || parsed.first.isBlank()) conn.host else conn.host
            dataPort = parsed.second
        }

        val dataSocket = Socket()
        dataSocket.connect(InetSocketAddress(dataHost, dataPort), CONNECT_TIMEOUT_MS)
        dataSocket.soTimeout = READ_TIMEOUT_MS
        if (conn.isTls) {
            val sslFactory = SSLSocketFactory.getDefault() as SSLSocketFactory
            val sslData = sslFactory.createSocket(dataSocket, dataHost, dataPort, true) as SSLSocket
            sslData.soTimeout = READ_TIMEOUT_MS
            sslData.startHandshake()
            return sslData
        }
        return dataSocket
    }

    private fun readAllDataLines(socket: Socket): List<String> {
        val out = mutableListOf<String>()
        BufferedReader(InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8)).use { br ->
            while (true) {
                val line = br.readLine() ?: break
                if (line.isNotBlank()) out.add(line)
            }
        }
        return out
    }

    private fun sendCommand(conn: FtpSessionConn, command: String): FtpReply {
        conn.writer.write(command)
        conn.writer.write("\r\n")
        conn.writer.flush()
        return readReply(conn.reader)
    }

    private fun readReply(reader: BufferedReader): FtpReply {
        val first = reader.readLine() ?: throw IOException("FTP server closed the connection.")
        if (first.length < 3) throw IOException("Malformed FTP reply.")
        val code = first.substring(0, 3).toIntOrNull() ?: throw IOException("Invalid FTP reply code.")
        val lines = mutableListOf(first)
        if (first.length >= 4 && first[3] == '-') {
            val endPrefix = "$code "
            while (true) {
                val next = reader.readLine() ?: break
                lines.add(next)
                if (next.startsWith(endPrefix)) break
            }
        }
        return FtpReply(code, lines)
    }

    private fun classifyCode(code: Int, message: String): FtpErrorKind {
        val lower = message.lowercase(Locale.US)
        return when {
            code == 530 -> FtpErrorKind.LOGIN_REJECTED
            code == 550 && ("permission" in lower || "denied" in lower || "access" in lower) -> FtpErrorKind.PERMISSION_DENIED
            code == 550 -> FtpErrorKind.NOT_FOUND
            code == 553 -> FtpErrorKind.PERMISSION_DENIED
            else -> FtpErrorKind.IO_ERROR
        }
    }

    private fun humanizeCodeError(kind: FtpErrorKind, path: String, serverMsg: String): String {
        return when (kind) {
            FtpErrorKind.PERMISSION_DENIED -> "Permission denied for $path."
            FtpErrorKind.NOT_FOUND -> "Folder or file not found: $path."
            FtpErrorKind.LOGIN_REJECTED -> "Authentication required or rejected by server."
            else -> serverMsg.ifBlank { "FTP server error for $path." }
        }
    }

    // =========================================================================
    // PURE PARSERS (TESTABLE WITHOUT NETWORK)
    // =========================================================================

    internal fun parseEpsvPort(reply: String): Int? {
        val match = Regex("""\(\|\|\|(\d+)\|\)""").find(reply) ?: return null
        return match.groupValues[1].toIntOrNull()?.takeIf { it in 1..65535 }
    }

    internal fun parsePasvEndpoint(reply: String): Pair<String, Int>? {
        val match = Regex("""(\d+),(\d+),(\d+),(\d+),(\d+),(\d+)""").find(reply) ?: return null
        val g = match.groupValues
        val host = "${g[1]}.${g[2]}.${g[3]}.${g[4]}"
        val p1 = g[5].toIntOrNull() ?: return null
        val p2 = g[6].toIntOrNull() ?: return null
        val port = (p1 shl 8) + p2
        if (port !in 1..65535) return null
        return host to port
    }

    fun parseDirectoryListing(lines: List<String>, currentDir: String, isMlsd: Boolean): List<FtpEntry> {
        val out = mutableListOf<FtpEntry>()
        for (raw in lines) {
            val entry = if (isMlsd) {
                parseMlsdLine(raw, currentDir)
            } else {
                parseUnixListLine(raw, currentDir) ?: parseDosListLine(raw, currentDir)
            }
            if (entry != null && entry.name != "." && entry.name != "..") {
                out.add(entry)
            }
        }
        return out
    }

    internal fun parseMlsdLine(line: String, currentDir: String): FtpEntry? {
        val sep = line.indexOf(' ')
        if (sep <= 0) return null
        val factsPart = line.substring(0, sep)
        val name = line.substring(sep + 1).trim()
        if (name.isBlank() || name == "." || name == "..") return null

        var isDir = false
        var size = 0L
        var modMs = 0L
        var modDisplay = ""

        factsPart.split(';').forEach { kv ->
            val eq = kv.indexOf('=')
            if (eq <= 0) return@forEach
            val key = kv.substring(0, eq).trim().lowercase(Locale.US)
            val value = kv.substring(eq + 1).trim()
            when (key) {
                "type" -> {
                    val lv = value.lowercase(Locale.US)
                    if (lv == "cdir" || lv == "pdir") return null
                    isDir = lv == "dir"
                }
                "size", "sizd" -> size = value.toLongOrNull() ?: 0L
                "modify" -> {
                    val parsed = parseMlsdTimestamp(value)
                    modMs = parsed.first
                    modDisplay = parsed.second
                }
            }
        }
        return FtpEntry(
            name = name,
            fullPath = LocalNetworkPolicy.resolveChildPath(currentDir, name),
            isDirectory = isDir,
            sizeBytes = if (isDir) 0L else size.coerceAtLeast(0L),
            modifiedAtMs = modMs,
            modifiedDisplay = modDisplay
        )
    }

    private fun parseMlsdTimestamp(raw: String): Pair<Long, String> {
        val clean = raw.substringBefore('.').take(14)
        if (clean.length < 14) return 0L to ""
        return try {
            val parser = SimpleDateFormat("yyyyMMddHHmmss", Locale.US).apply {
                timeZone = TimeZone.getTimeZone("UTC")
            }
            val date = parser.parse(clean) ?: return 0L to ""
            val display = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(date)
            date.time to display
        } catch (_: Throwable) {
            0L to ""
        }
    }

    private val unixListRegex = Regex(
        """^([dlcbps-])([rwxstST-]{9})\S*\s+\d+\s+\S+\s+\S+\s+(\d+)\s+([A-Za-z]{3}\s+\d{1,2}\s+(?:\d{2}:\d{2}|\d{4}))\s+(.+)$"""
    )

    internal fun parseUnixListLine(line: String, currentDir: String): FtpEntry? {
        val m = unixListRegex.matchEntire(line.trim()) ?: return null
        val typeChar = m.groupValues[1]
        val isDir = typeChar == "d"
        val size = m.groupValues[3].toLongOrNull() ?: 0L
        val dateStr = m.groupValues[4].replace(Regex("""\s+"""), " ")
        var name = m.groupValues[5].trim()
        if (typeChar == "l" && " -> " in name) {
            name = name.substringBefore(" -> ").trim()
        }
        if (name.isBlank() || name == "." || name == "..") return null
        val modMs = parseUnixDateMs(dateStr)
        return FtpEntry(
            name = name,
            fullPath = LocalNetworkPolicy.resolveChildPath(currentDir, name),
            isDirectory = isDir,
            sizeBytes = if (isDir) 0L else size.coerceAtLeast(0L),
            modifiedAtMs = modMs,
            modifiedDisplay = dateStr
        )
    }

    private fun parseUnixDateMs(dateStr: String): Long {
        return try {
            if (':' in dateStr) {
                val year = Calendar.getInstance().get(Calendar.YEAR)
                SimpleDateFormat("yyyy MMM d HH:mm", Locale.US).parse("$year $dateStr")?.time ?: 0L
            } else {
                SimpleDateFormat("MMM d yyyy", Locale.US).parse(dateStr)?.time ?: 0L
            }
        } catch (_: Throwable) {
            0L
        }
    }

    private val dosListRegex = Regex(
        """^(\d{2}-\d{2}-\d{2,4})\s+(\d{2}:\d{2}(?:AM|PM)?)\s+(<DIR>|\d+)\s+(.+)$""",
        RegexOption.IGNORE_CASE
    )

    internal fun parseDosListLine(line: String, currentDir: String): FtpEntry? {
        val m = dosListRegex.matchEntire(line.trim()) ?: return null
        val datePart = m.groupValues[1]
        val timePart = m.groupValues[2]
        val sizeOrDir = m.groupValues[3]
        val name = m.groupValues[4].trim()
        if (name.isBlank() || name == "." || name == "..") return null
        val isDir = sizeOrDir.equals("<DIR>", ignoreCase = true)
        val size = if (isDir) 0L else (sizeOrDir.toLongOrNull() ?: 0L)
        return FtpEntry(
            name = name,
            fullPath = LocalNetworkPolicy.resolveChildPath(currentDir, name),
            isDirectory = isDir,
            sizeBytes = size,
            modifiedAtMs = 0L,
            modifiedDisplay = "$datePart $timePart"
        )
    }
}
