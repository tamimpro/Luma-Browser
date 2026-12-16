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
    val isUpdateAvailable: Boolean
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
    data class ReadyToInstall(
        val release: ReleaseAssetInfo,
        val apkFile: File,
        val needsUnknownAppsPermission: Boolean
    ) : AppUpdateState
    data class Error(val message: String, val canRetry: Boolean = true) : AppUpdateState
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
    data class Failure(val message: String) : ApkDownloadOutcome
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
     * {"versionCode": 5, "versionName": "1.0.4", "apk": "https://...", "commit": "..."}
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
            val sizeBytes = root.optLong("size", -1L).takeIf { it > 0L } ?: -1L
            val isUpdateAvailable = remoteVersionCode > installedVersionCode

            ReleaseCheckOutcome.Success(
                release = ReleaseAssetInfo(
                    versionName = versionName,
                    remoteVersionCode = remoteVersionCode,
                    commit = commit,
                    downloadUrl = apkUrl,
                    assetName = assetName,
                    sizeBytes = sizeBytes,
                    isUpdateAvailable = isUpdateAvailable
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
        onProgress: (bytesDownloaded: Long, totalBytes: Long) -> Unit
    ): ApkDownloadOutcome = withContext(Dispatchers.IO) {
        if (!isAllowedDownloadUrl(release.downloadUrl)) {
            return@withContext ApkDownloadOutcome.Failure("Untrusted download URL blocked.")
        }

        val updateDir = File(context.cacheDir, "updates").apply { mkdirs() }
        updateDir.listFiles()?.forEach { old -> SafeUtils.safeRun(TAG) { old.delete() } }
        val targetFile = File(updateDir, EXPECTED_ASSET_NAME)

        var activeConn: HttpURLConnection? = null
        try {
            activeConn = openHttpWithRedirects(
                startUrl = release.downloadUrl,
                ifNoneMatch = null,
                allowLoopbackHttp = false
            ) ?: return@withContext ApkDownloadOutcome.Failure("Download blocked because of an unsafe or invalid redirect.")

            val code = activeConn.responseCode
            if (code !in 200..299) {
                return@withContext ApkDownloadOutcome.Failure("Failed to download update file. Please retry.")
            }

            val contentLength = activeConn.contentLengthLong.takeIf { it > 0L } ?: -1L
            val reportedTotal = if (contentLength > 0L) contentLength else release.sizeBytes
            var downloaded = 0L

            activeConn.inputStream.use { input ->
                FileOutputStream(targetFile).use { output ->
                    val buffer = ByteArray(16 * 1024)
                    var lastEmitMs = 0L
                    while (true) {
                        if (cancelled.get()) {
                            SafeUtils.safeRun(TAG) { targetFile.delete() }
                            return@withContext ApkDownloadOutcome.Cancelled
                        }
                        val read = input.read(buffer)
                        if (read <= 0) break
                        output.write(buffer, 0, read)
                        downloaded += read
                        val now = System.currentTimeMillis()
                        if (now - lastEmitMs >= 120L) {
                            onProgress(downloaded, reportedTotal)
                            lastEmitMs = now
                        }
                    }
                    output.flush()
                }
            }
            onProgress(downloaded, if (reportedTotal > 0L) reportedTotal else downloaded)

            if (cancelled.get()) {
                SafeUtils.safeRun(TAG) { targetFile.delete() }
                return@withContext ApkDownloadOutcome.Cancelled
            }

            if (targetFile.length() <= 0L) {
                SafeUtils.safeRun(TAG) { targetFile.delete() }
                return@withContext ApkDownloadOutcome.Failure("Downloaded update file was empty. Please retry.")
            }

            if (contentLength > 0L && targetFile.length() != contentLength) {
                SafeUtils.safeRun(TAG) { targetFile.delete() }
                return@withContext ApkDownloadOutcome.Failure("Downloaded file was incomplete. Please retry.")
            }

            val verifyError = verifyDownloadedApkMatchesApp(context, targetFile)
            if (verifyError != null) {
                SafeUtils.safeRun(TAG) { targetFile.delete() }
                return@withContext ApkDownloadOutcome.Failure(verifyError)
            }

            ApkDownloadOutcome.Success(targetFile)
        } catch (_: UnknownHostException) {
            SafeUtils.safeRun(TAG) { targetFile.delete() }
            ApkDownloadOutcome.Failure("Network disconnected while downloading the update.")
        } catch (_: SocketTimeoutException) {
            SafeUtils.safeRun(TAG) { targetFile.delete() }
            ApkDownloadOutcome.Failure("Download timed out. Please retry.")
        } catch (t: Throwable) {
            SafeUtils.safeLog(TAG, "APK download failed", t)
            SafeUtils.safeRun(TAG) { targetFile.delete() }
            ApkDownloadOutcome.Failure("Download failed without altering your installed browser.")
        } finally {
            activeConn?.disconnect()
        }
    }

    private fun openHttpWithRedirects(
        startUrl: String,
        ifNoneMatch: String?,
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
     */
    @Suppress("DEPRECATION")
    private fun verifyDownloadedApkMatchesApp(context: Context, apkFile: File): String? {
        return try {
            val pm = context.packageManager
            val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                PackageManager.GET_SIGNING_CERTIFICATES
            } else {
                PackageManager.GET_SIGNATURES
            }
            val archiveInfo = pm.getPackageArchiveInfo(apkFile.absolutePath, flags)
                ?: return "Downloaded file is not a valid Android APK package."

            if (archiveInfo.packageName != context.packageName) {
                return "Refused update: package ID (${archiveInfo.packageName}) does not match LumaBrowser."
            }

            val archiveVersionCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                archiveInfo.longVersionCode
            } else {
                archiveInfo.versionCode.toLong()
            }
            if (archiveVersionCode < BuildConfig.VERSION_CODE.toLong()) {
                return "Refused update: downloaded version ($archiveVersionCode) is older than installed (${BuildConfig.VERSION_CODE})."
            }

            // getPackageArchiveInfo often leaves signingInfo empty until the archive
            // paths are set on applicationInfo. Without this the same signing key
            // was reported as different and every in-app update was refused.
            archiveInfo.applicationInfo?.let { appInfo ->
                appInfo.sourceDir = apkFile.absolutePath
                appInfo.publicSourceDir = apkFile.absolutePath
            }
            val installedInfo = pm.getPackageInfo(context.packageName, flags)
            val installedDigests = extractSigningCertSha256(installedInfo)
            var archiveDigests = extractSigningCertSha256(archiveInfo)
            if (archiveDigests.isEmpty()) {
                @Suppress("DEPRECATION")
                val legacyInfo = pm.getPackageArchiveInfo(
                    apkFile.absolutePath,
                    PackageManager.GET_SIGNATURES
                )
                if (legacyInfo != null) {
                    legacyInfo.applicationInfo?.let { appInfo ->
                        appInfo.sourceDir = apkFile.absolutePath
                        appInfo.publicSourceDir = apkFile.absolutePath
                    }
                    archiveDigests = extractSigningCertSha256(legacyInfo)
                }
            }
            if (installedDigests.isNotEmpty() &&
                (archiveDigests.isEmpty() || installedDigests.intersect(archiveDigests).isEmpty())
            ) {
                return "Refused update: APK signing key differs from installed app. Upgrading would fail or lose data."
            }
            null
        } catch (t: Throwable) {
            SafeUtils.safeLog(TAG, "APK verification error", t)
            "Could not verify the downloaded APK package."
        }
    }

    @Suppress("DEPRECATION")
    private fun extractSigningCertSha256(info: PackageInfo): Set<String> {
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
