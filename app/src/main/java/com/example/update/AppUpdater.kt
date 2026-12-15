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
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs

data class ReleaseAssetInfo(
    val assetName: String,
    val downloadUrl: String,
    val sizeBytes: Long,
    val updatedAtIso: String,
    val updatedAtMillis: Long,
    val releaseName: String,
    val releaseNotes: String,
    val remoteVersionCode: Int?,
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
    data class Success(val release: ReleaseAssetInfo) : ReleaseCheckOutcome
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
    const val RELEASE_API_URL =
        "https://api.github.com/repos/$GITHUB_OWNER/$GITHUB_REPO/releases/tags/$RELEASE_TAG"
    const val ALLOWED_DOWNLOAD_URL =
        "https://github.com/$GITHUB_OWNER/$GITHUB_REPO/releases/download/$RELEASE_TAG/$EXPECTED_ASSET_NAME"

    private const val TAG = "AppUpdater"
    // GitHub Actions compiles the APK shortly before uploading the release asset.
    private const val BUILD_UPLOAD_GRACE_MS = 3 * 60_000L
    private const val SAME_ASSET_WINDOW_MS = 20 * 60_000L
    private const val CONNECT_TIMEOUT_MS = 15_000
    private const val READ_TIMEOUT_MS = 20_000
    private const val MAX_REDIRECTS = 6

    private val userAgent: String
        get() = "LumaBrowser/${BuildConfig.VERSION_NAME} (Android ${Build.VERSION.RELEASE}; ${BuildConfig.APPLICATION_ID})"

    fun isAllowedDownloadUrl(url: String): Boolean {
        val trimmed = url.trim()
        return trimmed == ALLOWED_DOWNLOAD_URL ||
            (trimmed.startsWith("https://github.com/$GITHUB_OWNER/$GITHUB_REPO/releases/download/") &&
                trimmed.endsWith("/$EXPECTED_ASSET_NAME"))
    }

    /**
     * Parses the GitHub release JSON response and determines whether the asset is newer
     * than the locally installed build.
     */
    fun parseAndEvaluateRelease(
        jsonBody: String,
        installedVersionCode: Int,
        installedBuildTimeMillis: Long,
        installedApkSizeBytes: Long
    ): ReleaseCheckOutcome {
        return try {
            val root = JSONObject(jsonBody)
            val releaseName = root.optString("name", "").trim()
            val releaseBody = root.optString("body", "").trim()
            val assets = root.optJSONArray("assets")
                ?: return ReleaseCheckOutcome.Failure("No downloadable APK asset found in this release.")

            var matchedAsset: JSONObject? = null
            for (i in 0 until assets.length()) {
                val item = assets.optJSONObject(i) ?: continue
                if (item.optString("name") == EXPECTED_ASSET_NAME) {
                    matchedAsset = item
                    break
                }
            }
            val asset = matchedAsset
                ?: return ReleaseCheckOutcome.Failure("Release does not contain $EXPECTED_ASSET_NAME.")

            val downloadUrl = asset.optString("browser_download_url", "").trim()
            if (!isAllowedDownloadUrl(downloadUrl)) {
                return ReleaseCheckOutcome.Failure("Release download URL did not match the trusted repository.")
            }

            val sizeBytes = asset.optLong("size", -1L)
            if (sizeBytes <= 0L) {
                return ReleaseCheckOutcome.Failure("Release APK reported an invalid file size.")
            }

            val updatedAtIso = asset.optString("updated_at", "").trim()
            val updatedAtMillis = try {
                Instant.parse(updatedAtIso).toEpochMilli()
            } catch (_: Throwable) {
                return ReleaseCheckOutcome.Failure("Release build timestamp could not be read.")
            }

            val remoteVersionCode = extractRemoteVersionCode("$releaseName\n$releaseBody")
            val isUpdateAvailable = evaluateIsNewer(
                remoteVersionCode = remoteVersionCode,
                assetUpdatedAtMillis = updatedAtMillis,
                assetSizeBytes = sizeBytes,
                installedVersionCode = installedVersionCode,
                installedBuildTimeMillis = installedBuildTimeMillis,
                installedApkSizeBytes = installedApkSizeBytes
            )

            ReleaseCheckOutcome.Success(
                ReleaseAssetInfo(
                    assetName = EXPECTED_ASSET_NAME,
                    downloadUrl = downloadUrl,
                    sizeBytes = sizeBytes,
                    updatedAtIso = updatedAtIso,
                    updatedAtMillis = updatedAtMillis,
                    releaseName = releaseName.ifBlank { "Latest Build" },
                    releaseNotes = releaseBody,
                    remoteVersionCode = remoteVersionCode,
                    isUpdateAvailable = isUpdateAvailable
                )
            )
        } catch (t: Throwable) {
            SafeUtils.safeLog(TAG, "Failed parsing GitHub release JSON", t)
            ReleaseCheckOutcome.Failure("Received an unexpected response from GitHub.")
        }
    }

    internal fun evaluateIsNewer(
        remoteVersionCode: Int?,
        assetUpdatedAtMillis: Long,
        assetSizeBytes: Long,
        installedVersionCode: Int,
        installedBuildTimeMillis: Long,
        installedApkSizeBytes: Long
    ): Boolean {
        if (remoteVersionCode != null) {
            if (remoteVersionCode > installedVersionCode) return true
            if (remoteVersionCode < installedVersionCode) return false
        }
        if (installedApkSizeBytes > 0L &&
            assetSizeBytes == installedApkSizeBytes &&
            abs(assetUpdatedAtMillis - installedBuildTimeMillis) <= SAME_ASSET_WINDOW_MS
        ) {
            return false
        }
        return assetUpdatedAtMillis > (installedBuildTimeMillis + BUILD_UPLOAD_GRACE_MS)
    }

    internal fun extractRemoteVersionCode(text: String): Int? {
        val match = Regex("""versionCode\s*[:=]\s*(\d+)""", RegexOption.IGNORE_CASE).find(text)
        return match?.groupValues?.getOrNull(1)?.toIntOrNull()
    }

    suspend fun checkLatestRelease(context: Context): ReleaseCheckOutcome = withContext(Dispatchers.IO) {
        var conn: HttpURLConnection? = null
        try {
            val url = URL(RELEASE_API_URL)
            conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                setRequestProperty("User-Agent", userAgent)
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
            }

            val code = conn.responseCode
            when {
                code == 200 -> {
                    val body = conn.inputStream.bufferedReader().use { it.readText() }
                    val installedSize = resolveInstalledApkSize(context)
                    parseAndEvaluateRelease(
                        jsonBody = body,
                        installedVersionCode = BuildConfig.VERSION_CODE,
                        installedBuildTimeMillis = BuildConfig.BUILD_TIME_MILLIS,
                        installedApkSizeBytes = installedSize
                    )
                }
                code == 403 || code == 429 -> {
                    ReleaseCheckOutcome.Failure("GitHub rate limit reached. Please try again later.")
                }
                code == 404 -> {
                    ReleaseCheckOutcome.Failure("No release build is published on GitHub yet.")
                }
                else -> {
                    ReleaseCheckOutcome.Failure("GitHub update check failed (HTTP $code). Please retry.")
                }
            }
        } catch (_: UnknownHostException) {
            ReleaseCheckOutcome.Failure("You appear to be offline. Connect to the internet and retry.")
        } catch (_: SocketTimeoutException) {
            ReleaseCheckOutcome.Failure("Connection to GitHub timed out. Please retry.")
        } catch (t: Throwable) {
            SafeUtils.safeLog(TAG, "Update check failed", t)
            ReleaseCheckOutcome.Failure("Could not check for updates right now. Please retry.")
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
            activeConn = openHttpsWithRedirects(release.downloadUrl)
                ?: return@withContext ApkDownloadOutcome.Failure("Download blocked because of an unsafe or invalid redirect.")

            val code = activeConn.responseCode
            if (code !in 200..299) {
                return@withContext ApkDownloadOutcome.Failure("Failed to download APK (HTTP $code).")
            }

            val total = activeConn.contentLengthLong.takeIf { it > 0L } ?: release.sizeBytes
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
                            onProgress(downloaded, total)
                            lastEmitMs = now
                        }
                    }
                    output.flush()
                }
            }
            onProgress(downloaded, total)

            if (cancelled.get()) {
                SafeUtils.safeRun(TAG) { targetFile.delete() }
                return@withContext ApkDownloadOutcome.Cancelled
            }

            if (release.sizeBytes > 0L && targetFile.length() != release.sizeBytes) {
                SafeUtils.safeRun(TAG) { targetFile.delete() }
                return@withContext ApkDownloadOutcome.Failure("Downloaded APK size did not match GitHub release.")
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
            ApkDownloadOutcome.Failure("Download failed cleanly without altering your installed browser.")
        } finally {
            activeConn?.disconnect()
        }
    }

    private fun openHttpsWithRedirects(startUrl: String): HttpURLConnection? {
        var currentUrl = startUrl
        repeat(MAX_REDIRECTS) {
            val parsed = URL(currentUrl)
            if (!parsed.protocol.equals("https", ignoreCase = true)) {
                return null
            }
            val conn = (parsed.openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                requestMethod = "GET"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                setRequestProperty("User-Agent", userAgent)
            }
            val status = conn.responseCode
            if (status in listOf(301, 302, 303, 307, 308)) {
                val location = conn.getHeaderField("Location")
                conn.disconnect()
                if (location.isNullOrBlank()) return null
                val next = URL(parsed, location)
                if (!next.protocol.equals("https", ignoreCase = true)) {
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

            val installedInfo = pm.getPackageInfo(context.packageName, flags)
            val installedDigests = extractSigningCertSha256(installedInfo)
            val archiveDigests = extractSigningCertSha256(archiveInfo)
            if (installedDigests.isNotEmpty() && archiveDigests.isNotEmpty() &&
                installedDigests.intersect(archiveDigests).isEmpty()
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

    fun resolveInstalledApkSize(context: Context): Long {
        return SafeUtils.safeCall(TAG, -1L) {
            val path = context.applicationInfo.sourceDir ?: return@safeCall -1L
            File(path).length()
        }
    }

    fun formatBytes(bytes: Long): String {
        if (bytes <= 0L) return "Unknown size"
        val mb = bytes / (1024.0 * 1024.0)
        return String.format(Locale.US, "%.1f MB", mb)
    }

    fun formatReleaseDate(millis: Long): String {
        return try {
            val zdt = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault())
            zdt.format(DateTimeFormatter.ofPattern("MMM d, yyyy HH:mm", Locale.getDefault()))
        } catch (_: Throwable) {
            ""
        }
    }
}
