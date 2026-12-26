package com.example.update

import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.example.BuildConfig
import com.example.core.SafeUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

data class ReleaseAssetInfo(
    val versionName: String,
    val remoteVersionCode: Int,
    val commit: String,
    val downloadUrl: String,
    val assetName: String,
    val sizeBytes: Long = -1L,
    val isUpdateAvailable: Boolean,
    val whatsNew: List<String> = emptyList()
)

sealed interface AppUpdateState {
    data object Idle : AppUpdateState
    data object Checking : AppUpdateState
    data class UpToDate(val checkedAtMillis: Long) : AppUpdateState
    data class Available(val release: ReleaseAssetInfo) : AppUpdateState
    data class Downloading(
        val release: ReleaseAssetInfo,
        val bytesDownloaded: Long,
        val totalBytes: Long
    ) : AppUpdateState
    data class Verifying(val release: ReleaseAssetInfo) : AppUpdateState
    data class ReadyToInstall(
        val release: ReleaseAssetInfo,
        val apkFile: File,
        val needsUnknownAppsPermission: Boolean
    ) : AppUpdateState
    data class Error(
        val message: String,
        val canRetry: Boolean = true,
        val directDownloadUrl: String? = null
    ) : AppUpdateState
}

sealed interface ReleaseCheckOutcome {
    data class Success(
        val release: ReleaseAssetInfo,
        val etag: String?,
        val rawJson: String,
        val fromCache: Boolean = false
    ) : ReleaseCheckOutcome
    data class Failure(val message: String) : ReleaseCheckOutcome
}

sealed interface ApkDownloadOutcome {
    data class Success(val file: File) : ApkDownloadOutcome
    data object Cancelled : ApkDownloadOutcome
    data class Failure(
        val message: String,
        val directDownloadUrl: String? = null
    ) : ApkDownloadOutcome
}

sealed interface ApkVerifyResult {
    data object Valid : ApkVerifyResult
    data class InvalidPackage(val message: String) : ApkVerifyResult
    data class SigningMismatch(val message: String) : ApkVerifyResult
    data class SigningUnreadable(val message: String) : ApkVerifyResult
}

internal sealed interface ApkTransferResult {
    data class Completed(val file: File, val bytesWritten: Long) : ApkTransferResult
    data object Cancelled : ApkTransferResult
    data class Failed(val message: String) : ApkTransferResult
}

object AppUpdater {

    const val GITHUB_OWNER = "tamimpro"
    const val GITHUB_REPO = "Luma-Browser"
    const val RELEASE_TAG = "latest"
    const val EXPECTED_ASSET_NAME = "lumabrowser-debug.apk"
    const val VERSION_JSON_URL =
        "https://github.com/$GITHUB_OWNER/$GITHUB_REPO/releases/download/$RELEASE_TAG/version.json"
    const val ALLOWED_DOWNLOAD_URL =
        "https://github.com/$GITHUB_OWNER/$GITHUB_REPO/releases/download/$RELEASE_TAG/$EXPECTED_ASSET_NAME"
    const val AUTO_CHECK_INTERVAL_MS = 60 * 60_000L

    private const val TAG = "AppUpdater"
    private const val CONNECT_TIMEOUT_MS = 15_000
    private const val READ_TIMEOUT_MS = 20_000
    private const val MAX_REDIRECTS = 6
    private const val MAX_DOWNLOAD_ATTEMPTS = 3

    private val userAgent: String
        get() = "LumaBrowser/${BuildConfig.VERSION_NAME} (Android ${Build.VERSION.RELEASE}; ${BuildConfig.APPLICATION_ID})"

    fun isAllowedDownloadUrl(url: String): Boolean {
        val trimmed = url.trim()
        return trimmed == ALLOWED_DOWNLOAD_URL ||
            (trimmed.startsWith("https://github.com/$GITHUB_OWNER/$GITHUB_REPO/releases/download/") &&
                trimmed.endsWith(".apk"))
    }

    /**
     * Parses version.json published directly in the GitHub release assets:
     * {"versionCode": 8, "versionName": "1.0.7", "apk": "https://...", "commit": "..."}
     */
    fun parseAndEvaluateVersionJson(
        jsonBody: String,
        installedVersionCode: Int
    ): ReleaseCheckOutcome {
        return try {
            val root = JSONObject(jsonBody)
            val remoteVersionCode = root.optInt("versionCode", -1)
            if (remoteVersionCode <= 0) {
                return ReleaseCheckOutcome.Failure("Update information is incomplete. Please try again later.")
            }

            val versionName = root.optString("versionName", "").trim()
            if (versionName.isBlank()) {
                return ReleaseCheckOutcome.Failure("Update version name is missing. Please try again later.")
            }

            val apkUrl = root.optString("apk", "").trim()
            if (!isAllowedDownloadUrl(apkUrl)) {
                return ReleaseCheckOutcome.Failure("Update download link did not match the trusted release location.")
            }

            val commit = root.optString("commit", "").trim()
            val assetName = apkUrl.substringAfterLast('/').ifBlank { EXPECTED_ASSET_NAME }
            val sizeBytes = listOf(
                root.optLong("size", -1L),
                root.optLong("sizeBytes", -1L),
                root.optLong("apkSizeBytes", -1L)
            ).firstOrNull { it > 0L } ?: -1L
            val whatsNew = parseWhatsNew(root)
            val isUpdateAvailable = remoteVersionCode > installedVersionCode

            ReleaseCheckOutcome.Success(
                release = ReleaseAssetInfo(
                    versionName = versionName,
                    remoteVersionCode = remoteVersionCode,
                    commit = commit,
                    downloadUrl = apkUrl,
                    assetName = assetName,
                    sizeBytes = sizeBytes,
                    isUpdateAvailable = isUpdateAvailable,
                    whatsNew = whatsNew
                ),
                etag = null,
                rawJson = jsonBody,
                fromCache = false
            )
        } catch (t: Throwable) {
            SafeUtils.safeLog(TAG, "Failed parsing version.json", t)
            ReleaseCheckOutcome.Failure("Could not read update details. Please try again.")
        }
    }

    internal fun parseWhatsNew(root: JSONObject): List<String> {
        val rawArray = root.optJSONArray("whatsNew") ?: root.optJSONArray("releaseNotes")
        if (rawArray != null) {
            val out = mutableListOf<String>()
            for (i in 0 until rawArray.length().coerceAtMost(20)) {
                val line = rawArray.optString(i, "").trim().removePrefix("-").removePrefix("*").trim()
                if (line.isNotBlank()) out.add(line)
            }
            return out
        }
        val rawStr = root.optString("whatsNew", "")
            .ifBlank { root.optString("releaseNotes", "") }
            .trim()
        if (rawStr.isBlank()) return emptyList()
        return rawStr.lines()
            .map { it.trim().removePrefix("-").removePrefix("*").trim() }
            .filter { it.isNotBlank() }
            .take(20)
    }

    suspend fun checkLatestRelease(
        context: Context,
        cachedEtag: String? = null,
        cachedJson: String? = null
    ): ReleaseCheckOutcome = withContext(Dispatchers.IO) {
        fetchVersionJson(
            url = VERSION_JSON_URL,
            cachedEtag = cachedEtag,
            cachedJson = cachedJson,
            installedVersionCode = BuildConfig.VERSION_CODE,
            allowLoopbackHttp = false
        )
    }

    internal fun fetchVersionJson(
        url: String,
        cachedEtag: String?,
        cachedJson: String?,
        installedVersionCode: Int,
        allowLoopbackHttp: Boolean
    ): ReleaseCheckOutcome {
        var conn: HttpURLConnection? = null
        try {
            val useEtag = cachedEtag?.takeIf { it.isNotBlank() && !cachedJson.isNullOrBlank() }
            conn = openHttpWithRedirects(
                startUrl = url,
                ifNoneMatch = useEtag,
                rangeStartBytes = null,
                allowLoopbackHttp = allowLoopbackHttp
            ) ?: return ReleaseCheckOutcome.Failure("Could not reach update server. Check your connection and retry.")

            val code = conn.responseCode
            val responseEtag = conn.getHeaderField("ETag")?.trim()?.takeIf { it.isNotBlank() }

            when (code) {
                HttpURLConnection.HTTP_NOT_MODIFIED -> {
                    if (!cachedJson.isNullOrBlank()) {
                        return when (val parsed = parseAndEvaluateVersionJson(cachedJson, installedVersionCode)) {
                            is ReleaseCheckOutcome.Success -> parsed.copy(
                                etag = responseEtag ?: cachedEtag,
                                rawJson = cachedJson,
                                fromCache = true
                            )
                            is ReleaseCheckOutcome.Failure -> {
                                conn.disconnect()
                                conn = null
                                fetchVersionJson(
                                    url = url,
                                    cachedEtag = null,
                                    cachedJson = null,
                                    installedVersionCode = installedVersionCode,
                                    allowLoopbackHttp = allowLoopbackHttp
                                )
                            }
                        }
                    }
                    conn.disconnect()
                    conn = null
                    return fetchVersionJson(
                        url = url,
                        cachedEtag = null,
                        cachedJson = null,
                        installedVersionCode = installedVersionCode,
                        allowLoopbackHttp = allowLoopbackHttp
                    )
                }
                HttpURLConnection.HTTP_OK -> {
                    val body = conn.inputStream.bufferedReader().use { it.readText() }
                    return when (val parsed = parseAndEvaluateVersionJson(body, installedVersionCode)) {
                        is ReleaseCheckOutcome.Success -> parsed.copy(
                            etag = responseEtag,
                            rawJson = body,
                            fromCache = false
                        )
                        is ReleaseCheckOutcome.Failure -> parsed
                    }
                }
                HttpURLConnection.HTTP_NOT_FOUND -> {
                    return ReleaseCheckOutcome.Failure("No update file is published right now. Please try again later.")
                }
                else -> {
                    return ReleaseCheckOutcome.Failure("Could not check for updates right now. Please try again.")
                }
            }
        } catch (_: UnknownHostException) {
            return ReleaseCheckOutcome.Failure("You appear to be offline. Connect to the internet and retry.")
        } catch (_: SocketTimeoutException) {
            return ReleaseCheckOutcome.Failure("Connection timed out while checking for updates. Please retry.")
        } catch (t: Throwable) {
            SafeUtils.safeLog(TAG, "Update check failed", t)
            return ReleaseCheckOutcome.Failure("Could not check for updates right now. Please retry.")
        } finally {
            conn?.disconnect()
        }
    }

    suspend fun downloadAndVerifyApk(
        context: Context,
        release: ReleaseAssetInfo,
        cancelled: AtomicBoolean,
        onProgress: (bytesDownloaded: Long, totalBytes: Long) -> Unit,
        onVerifying: () -> Unit = {}
    ): ApkDownloadOutcome = withContext(Dispatchers.IO) {
        if (!isAllowedDownloadUrl(release.downloadUrl)) {
            return@withContext ApkDownloadOutcome.Failure("Untrusted download URL blocked.")
        }

        val updateDir = File(context.cacheDir, "updates").apply { mkdirs() }
        updateDir.listFiles()?.forEach { old -> SafeUtils.safeRun(TAG) { old.delete() } }
        val targetFile = File(updateDir, EXPECTED_ASSET_NAME)

        when (
            val transfer = downloadApkToFile(
                url = release.downloadUrl,
                targetFile = targetFile,
                expectedReleaseSizeBytes = release.sizeBytes,
                cancelled = cancelled,
                allowLoopbackHttp = false,
                onProgress = onProgress
            )
        ) {
            ApkTransferResult.Cancelled -> return@withContext ApkDownloadOutcome.Cancelled
            is ApkTransferResult.Failed -> return@withContext ApkDownloadOutcome.Failure(
                message = transfer.message,
                directDownloadUrl = release.downloadUrl
            )
            is ApkTransferResult.Completed -> Unit
        }

        onVerifying()
        when (val verify = verifyDownloadedApkMatchesApp(context, targetFile)) {
            ApkVerifyResult.Valid -> ApkDownloadOutcome.Success(targetFile)
            is ApkVerifyResult.InvalidPackage -> {
                SafeUtils.safeRun(TAG) { targetFile.delete() }
                ApkDownloadOutcome.Failure(
                    message = verify.message,
                    directDownloadUrl = release.downloadUrl
                )
            }
            is ApkVerifyResult.SigningMismatch -> {
                SafeUtils.safeRun(TAG) { targetFile.delete() }
                ApkDownloadOutcome.Failure(
                    message = verify.message,
                    directDownloadUrl = null
                )
            }
            is ApkVerifyResult.SigningUnreadable -> {
                SafeUtils.safeRun(TAG) { targetFile.delete() }
                ApkDownloadOutcome.Failure(
                    message = verify.message,
                    directDownloadUrl = release.downloadUrl
                )
            }
        }
    }

    /**
     * Downloads the APK to a temporary .part file with HTTP Range resume (206) or clean restart (200)
     * on transient network drops, verifies final file size against server headers and version.json size
     * when present, then moves the completed file into place.
     */
    internal fun downloadApkToFile(
        url: String,
        targetFile: File,
        expectedReleaseSizeBytes: Long,
        cancelled: AtomicBoolean,
        allowLoopbackHttp: Boolean,
        onProgress: (bytesDownloaded: Long, totalBytes: Long) -> Unit
    ): ApkTransferResult {
        val parent = targetFile.parentFile
        if (parent != null && !parent.exists()) {
            parent.mkdirs()
        }
        val partFile = File(parent ?: targetFile.parentFile, "${targetFile.name}.part")
        var lastError = "Download failed without altering your installed browser."

        for (attempt in 1..MAX_DOWNLOAD_ATTEMPTS) {
            if (cancelled.get()) {
                SafeUtils.safeRun(TAG) { partFile.delete(); targetFile.delete() }
                return ApkTransferResult.Cancelled
            }
            var activeConn: HttpURLConnection? = null
            try {
                val resumeOffset = if (partFile.exists() && partFile.length() > 0L) partFile.length() else 0L
                activeConn = openHttpWithRedirects(
                    startUrl = url,
                    ifNoneMatch = null,
                    rangeStartBytes = resumeOffset.takeIf { it > 0L },
                    allowLoopbackHttp = allowLoopbackHttp
                )
                if (activeConn == null) {
                    SafeUtils.safeRun(TAG) { partFile.delete() }
                    return ApkTransferResult.Failed("Download blocked because of an unsafe or invalid redirect.")
                }

                val code = activeConn.responseCode
                if (code == 416) {
                    // Range invalid (e.g. server file changed); restart cleanly.
                    SafeUtils.safeRun(TAG) { partFile.delete() }
                    lastError = "Update file changed on server. Please retry."
                    continue
                }
                if (code != HttpURLConnection.HTTP_OK && code != HttpURLConnection.HTTP_PARTIAL) {
                    lastError = "Failed to download update file (HTTP $code). Please retry."
                    continue
                }

                val isResuming = code == HttpURLConnection.HTTP_PARTIAL && resumeOffset > 0L
                val responseLength = activeConn.contentLengthLong.takeIf { it > 0L } ?: -1L
                val contentRangeTotal = parseContentRangeTotal(activeConn.getHeaderField("Content-Range"))
                val serverTotalBytes = when {
                    isResuming && contentRangeTotal > 0L -> contentRangeTotal
                    isResuming && responseLength > 0L -> resumeOffset + responseLength
                    !isResuming && responseLength > 0L -> responseLength
                    else -> -1L
                }
                val expectedTotal = when {
                    serverTotalBytes > 0L -> serverTotalBytes
                    expectedReleaseSizeBytes > 0L -> expectedReleaseSizeBytes
                    else -> -1L
                }

                var downloaded = if (isResuming) resumeOffset else 0L
                if (!isResuming && partFile.exists()) {
                    SafeUtils.safeRun(TAG) { partFile.delete() }
                }

                activeConn.inputStream.use { input ->
                    FileOutputStream(partFile, isResuming).use { output ->
                        val buffer = ByteArray(16 * 1024)
                        var lastEmitMs = 0L
                        while (true) {
                            if (cancelled.get()) {
                                SafeUtils.safeRun(TAG) { partFile.delete(); targetFile.delete() }
                                return ApkTransferResult.Cancelled
                            }
                            val read = input.read(buffer)
                            if (read <= 0) break
                            output.write(buffer, 0, read)
                            downloaded += read
                            val now = System.currentTimeMillis()
                            if (now - lastEmitMs >= 120L) {
                                onProgress(downloaded, expectedTotal)
                                lastEmitMs = now
                            }
                        }
                        output.flush()
                    }
                }
                onProgress(downloaded, if (expectedTotal > 0L) expectedTotal else downloaded)

                if (cancelled.get()) {
                    SafeUtils.safeRun(TAG) { partFile.delete(); targetFile.delete() }
                    return ApkTransferResult.Cancelled
                }

                val actualSize = partFile.length()
                if (actualSize <= 0L) {
                    SafeUtils.safeRun(TAG) { partFile.delete() }
                    lastError = "Downloaded update file was empty. Please retry."
                    continue
                }
                if (serverTotalBytes > 0L && actualSize < serverTotalBytes) {
                    lastError = "Downloaded file was incomplete. Please retry."
                    if (attempt < MAX_DOWNLOAD_ATTEMPTS) continue
                    SafeUtils.safeRun(TAG) { partFile.delete() }
                    return ApkTransferResult.Failed(lastError)
                }
                if (serverTotalBytes > 0L && actualSize > serverTotalBytes) {
                    SafeUtils.safeRun(TAG) { partFile.delete() }
                    lastError = "Downloaded file size did not match server length. Please retry."
                    continue
                }
                if (expectedReleaseSizeBytes > 0L && actualSize != expectedReleaseSizeBytes) {
                    if (actualSize < expectedReleaseSizeBytes && attempt < MAX_DOWNLOAD_ATTEMPTS) {
                        lastError = "Downloaded file was incomplete. Please retry."
                        continue
                    }
                    SafeUtils.safeRun(TAG) { partFile.delete() }
                    return ApkTransferResult.Failed("Downloaded file size did not match version metadata. Please retry.")
                }

                if (targetFile.exists()) {
                    targetFile.delete()
                }
                if (!partFile.renameTo(targetFile)) {
                    partFile.copyTo(targetFile, overwrite = true)
                    SafeUtils.safeRun(TAG) { partFile.delete() }
                }
                return ApkTransferResult.Completed(targetFile, actualSize)
            } catch (_: UnknownHostException) {
                lastError = "Network disconnected while downloading the update."
                if (attempt >= MAX_DOWNLOAD_ATTEMPTS) {
                    SafeUtils.safeRun(TAG) { partFile.delete(); targetFile.delete() }
                    return ApkTransferResult.Failed(lastError)
                }
            } catch (_: SocketTimeoutException) {
                lastError = "Download timed out. Please retry."
                if (attempt >= MAX_DOWNLOAD_ATTEMPTS) {
                    SafeUtils.safeRun(TAG) { partFile.delete(); targetFile.delete() }
                    return ApkTransferResult.Failed(lastError)
                }
            } catch (t: Throwable) {
                SafeUtils.safeLog(TAG, "APK download attempt $attempt failed", t)
                lastError = "Download interrupted without altering your installed browser."
                if (attempt >= MAX_DOWNLOAD_ATTEMPTS) {
                    SafeUtils.safeRun(TAG) { partFile.delete(); targetFile.delete() }
                    return ApkTransferResult.Failed(lastError)
                }
            } finally {
                activeConn?.disconnect()
            }
        }
        SafeUtils.safeRun(TAG) { partFile.delete(); targetFile.delete() }
        return ApkTransferResult.Failed(lastError)
    }

    internal fun parseContentRangeTotal(headerValue: String?): Long {
        if (headerValue.isNullOrBlank()) return -1L
        val totalPart = headerValue.substringAfter('/', "").trim()
        return totalPart.toLongOrNull()?.takeIf { it > 0L } ?: -1L
    }

    private fun openHttpWithRedirects(
        startUrl: String,
        ifNoneMatch: String?,
        rangeStartBytes: Long?,
        allowLoopbackHttp: Boolean
    ): HttpURLConnection? {
        var currentUrl = startUrl
        repeat(MAX_REDIRECTS) {
            val parsed = URL(currentUrl)
            val isHttps = parsed.protocol.equals("https", ignoreCase = true)
            val isAllowedLoopback = allowLoopbackHttp &&
                parsed.protocol.equals("http", ignoreCase = true) &&
                (parsed.host == "127.0.0.1" || parsed.host == "localhost")
            if (!isHttps && !isAllowedLoopback) {
                return null
            }
            val conn = (parsed.openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                requestMethod = "GET"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                setRequestProperty("User-Agent", userAgent)
                setRequestProperty("Accept", "application/json, */*")
                if (!ifNoneMatch.isNullOrBlank()) {
                    setRequestProperty("If-None-Match", ifNoneMatch)
                }
                if (rangeStartBytes != null && rangeStartBytes > 0L) {
                    setRequestProperty("Range", "bytes=$rangeStartBytes-")
                }
            }
            val status = conn.responseCode
            if (status in listOf(301, 302, 303, 307, 308)) {
                val location = conn.getHeaderField("Location")
                conn.disconnect()
                if (location.isNullOrBlank()) return null
                val next = URL(parsed, location)
                val nextHttps = next.protocol.equals("https", ignoreCase = true)
                val nextLoopback = allowLoopbackHttp &&
                    next.protocol.equals("http", ignoreCase = true) &&
                    (next.host == "127.0.0.1" || next.host == "localhost")
                if (!nextHttps && !nextLoopback) {
                    return null
                }
                currentUrl = next.toString()
            } else {
                return conn
            }
        }
        return null
    }

    /**
     * Confirms the downloaded file is a readable Android APK with the exact same applicationId,
     * compatible versionCode (>= installed), and matching signing certificate SHA-256 so Android
     * preserves user data on upgrade.
     *
     * Sets sourceDir and publicSourceDir on the archive ApplicationInfo and falls back to
     * GET_SIGNATURES so Android devices never report false signing mismatches when
     * GET_SIGNING_CERTIFICATES returns empty for an archive APK.
     */
    @Suppress("DEPRECATION")
    private fun verifyDownloadedApkMatchesApp(context: Context, apkFile: File): ApkVerifyResult {
        return try {
            val pm = context.packageManager
            val apkPath = apkFile.absolutePath
            val primaryFlags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                PackageManager.GET_SIGNING_CERTIFICATES
            } else {
                PackageManager.GET_SIGNATURES
            }
            val archiveInfo = pm.getPackageArchiveInfo(apkPath, primaryFlags)
                ?: pm.getPackageArchiveInfo(apkPath, PackageManager.GET_SIGNATURES)
                ?: return ApkVerifyResult.InvalidPackage("Downloaded file is not a valid Android APK package.")

            archiveInfo.applicationInfo?.sourceDir = apkPath
            archiveInfo.applicationInfo?.publicSourceDir = apkPath

            val legacyArchiveInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P &&
                extractSigningCertSha256(archiveInfo).isEmpty()
            ) {
                pm.getPackageArchiveInfo(apkPath, PackageManager.GET_SIGNATURES)?.also {
                    it.applicationInfo?.sourceDir = apkPath
                    it.applicationInfo?.publicSourceDir = apkPath
                }
            } else {
                null
            }

            val installedInfo = pm.getPackageInfo(context.packageName, primaryFlags)
            val legacyInstalledInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P &&
                extractSigningCertSha256(installedInfo).isEmpty()
            ) {
                SafeUtils.safeCall(TAG, null) {
                    pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNATURES)
                }
            } else {
                null
            }

            verifyPackageInfos(
                installedInfo = installedInfo,
                archiveInfo = archiveInfo,
                expectedPackageName = context.packageName,
                installedVersionCode = BuildConfig.VERSION_CODE.toLong(),
                legacyInstalledInfo = legacyInstalledInfo,
                legacyArchiveInfo = legacyArchiveInfo
            )
        } catch (t: Throwable) {
            SafeUtils.safeLog(TAG, "APK verification error", t)
            ApkVerifyResult.SigningUnreadable(
                "Could not verify the APK signing certificate on this device. You can retry or download the APK directly."
            )
        }
    }

    @Suppress("DEPRECATION")
    internal fun verifyPackageInfos(
        installedInfo: PackageInfo,
        archiveInfo: PackageInfo,
        expectedPackageName: String,
        installedVersionCode: Long,
        legacyInstalledInfo: PackageInfo? = null,
        legacyArchiveInfo: PackageInfo? = null
    ): ApkVerifyResult {
        if (archiveInfo.packageName != expectedPackageName) {
            return ApkVerifyResult.InvalidPackage(
                "Refused update: package ID (${archiveInfo.packageName}) does not match LumaBrowser."
            )
        }

        val archiveVersionCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            archiveInfo.longVersionCode
        } else {
            archiveInfo.versionCode.toLong()
        }
        if (archiveVersionCode < installedVersionCode) {
            return ApkVerifyResult.InvalidPackage(
                "Refused update: downloaded version ($archiveVersionCode) is older than installed ($installedVersionCode)."
            )
        }

        val installedDigests = extractSigningCertSha256(installedInfo).ifEmpty {
            legacyInstalledInfo?.let { extractSigningCertSha256(it) }.orEmpty()
        }
        val archiveDigests = extractSigningCertSha256(archiveInfo).ifEmpty {
            legacyArchiveInfo?.let { extractSigningCertSha256(it) }.orEmpty()
        }
        return evaluateSigningDigests(installedDigests, archiveDigests)
    }

    /**
     * Only refuses as a signing mismatch when BOTH installed and archive certificate sets are
     * non-empty and share zero SHA-256 digests. If either side cannot be read on a device,
     * returns SigningUnreadable so the user gets an honest message and direct download fallback.
     */
    internal fun evaluateSigningDigests(
        installedDigests: Set<String>,
        archiveDigests: Set<String>
    ): ApkVerifyResult {
        if (installedDigests.isEmpty() || archiveDigests.isEmpty()) {
            return ApkVerifyResult.SigningUnreadable(
                "Could not read the APK signing certificate on this device. You can retry or download the APK directly."
            )
        }
        if (installedDigests.intersect(archiveDigests).isEmpty()) {
            return ApkVerifyResult.SigningMismatch(
                "Refused update: APK signing key differs from installed app. Upgrading would fail or lose data."
            )
        }
        return ApkVerifyResult.Valid
    }

    @Suppress("DEPRECATION")
    internal fun extractSigningCertSha256(info: PackageInfo): Set<String> {
        val out = mutableSetOf<String>()
        val md = MessageDigest.getInstance("SHA-256")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val signingInfo = info.signingInfo
            val sigs = if (signingInfo?.hasMultipleSigners() == true) {
                signingInfo.apkContentsSigners
            } else {
                signingInfo?.signingCertificateHistory ?: signingInfo?.apkContentsSigners
            }
            sigs?.forEach { sig ->
                val hash = md.digest(sig.toByteArray()).joinToString("") { "%02x".format(it) }
                out.add(hash)
            }
        }
        if (out.isEmpty()) {
            info.signatures?.forEach { sig ->
                val hash = md.digest(sig.toByteArray()).joinToString("") { "%02x".format(it) }
                out.add(hash)
            }
        }
        return out
    }

    fun canRequestPackageInstalls(context: Context): Boolean {
        return SafeUtils.safeCall(TAG, false) {
            context.packageManager.canRequestPackageInstalls()
        }
    }

    fun openUnknownAppsSettings(context: Context): Boolean {
        return SafeUtils.safeCall(TAG, false) {
            val intent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES).apply {
                data = Uri.parse("package:${context.packageName}")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        }
    }

    fun launchPackageInstaller(context: Context, apkFile: File): Boolean {
        if (!apkFile.exists()) return false
        return SafeUtils.safeCall(TAG, false) {
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                apkFile
            )
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        }
    }

    fun cleanupStaleUpdateFiles(context: Context) {
        SafeUtils.safeRun(TAG) {
            val dir = File(context.cacheDir, "updates")
            if (!dir.exists()) return@safeRun
            val pm = context.packageManager
            dir.listFiles()?.forEach { file ->
                if (file.name.endsWith(".part")) {
                    if (System.currentTimeMillis() - file.lastModified() > 6 * 60 * 60_000L) {
                        file.delete()
                    }
                    return@forEach
                }
                val archive = SafeUtils.safeCall(TAG, null) {
                    pm.getPackageArchiveInfo(file.absolutePath, 0)
                }
                val archiveVersion = archive?.let {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) it.longVersionCode
                    else @Suppress("DEPRECATION") it.versionCode.toLong()
                } ?: -1L
                val isAlreadyInstalledOrOld = archive == null ||
                    archiveVersion <= BuildConfig.VERSION_CODE.toLong() ||
                    (System.currentTimeMillis() - file.lastModified() > 24 * 60 * 60_000L)
                if (isAlreadyInstalledOrOld) {
                    file.delete()
                }
            }
        }
    }

    fun formatBytes(bytes: Long): String {
        if (bytes <= 0L) return "Unknown size"
        val mb = bytes / (1024.0 * 1024.0)
        return String.format(Locale.US, "%.1f MB", mb)
    }
}
