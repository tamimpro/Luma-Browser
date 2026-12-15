package com.example.engine

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import com.example.core.SafeUtils
import com.example.core.UrlUtils
import com.example.data.BrowserRepository
import com.example.data.DownloadEntity
import com.example.data.DownloadStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.mozilla.geckoview.WebResponse
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream

/**
 * Streams GeckoView WebResponse bodies directly to disk/MediaStore so session cookies are preserved.
 */
object DownloadStreamer {

    fun startResponseDownload(
        context: Context,
        repository: BrowserRepository,
        scope: CoroutineScope,
        response: WebResponse,
        onStatusMessage: (String) -> Unit
    ) {
        val bodyStream: InputStream? = SafeUtils.safeCall("DownloadStreamer", null) { response.body }
        if (bodyStream == null) {
            onStatusMessage("Download unavailable for this response.")
            return
        }

        val contentDisposition = SafeUtils.safeCall("DownloadStreamer", null) {
            response.headers["Content-Disposition"] ?: response.headers["content-disposition"]
        }
        val contentType = SafeUtils.safeCall("DownloadStreamer", "application/octet-stream") {
            response.headers["Content-Type"] ?: response.headers["content-type"] ?: "application/octet-stream"
        }
        val contentLength = SafeUtils.safeCall("DownloadStreamer", -1L) {
            response.headers["Content-Length"]?.toLongOrNull()
                ?: response.headers["content-length"]?.toLongOrNull()
                ?: -1L
        }

        val dispositionName = extractDispositionFileName(contentDisposition)
        val urlName = SafeUtils.safeCall("DownloadStreamer", null) {
            Uri.parse(response.uri).lastPathSegment
        }
        val fileName = UrlUtils.sanitizeFileName(dispositionName ?: urlName, contentType)

        scope.launch(Dispatchers.IO) {
            val rowId = repository.insertDownload(
                DownloadEntity(
                    fileName = fileName,
                    url = response.uri,
                    mimeType = contentType,
                    bytesDownloaded = 0L,
                    totalBytes = contentLength,
                    status = DownloadStatus.DOWNLOADING.name
                )
            )
            onStatusMessage("Downloading $fileName")

            val resultUri = SafeUtils.safeCall("DownloadStreamer", "") {
                writeStreamToDownloads(
                    context = context,
                    fileName = fileName,
                    mimeType = contentType,
                    input = bodyStream,
                    onProgress = { copied ->
                        scope.launch(Dispatchers.IO) {
                            repository.updateDownloadProgress(
                                rowId,
                                copied,
                                contentLength,
                                DownloadStatus.DOWNLOADING,
                                ""
                            )
                        }
                    }
                )
            }

            if (resultUri.isNotBlank()) {
                val finalSize = resolveWrittenBytes(context, resultUri).takeIf { it > 0 } ?: contentLength.coerceAtLeast(0L)
                repository.updateDownloadProgress(
                    id = rowId,
                    bytes = finalSize,
                    total = if (contentLength > 0) contentLength else finalSize,
                    status = DownloadStatus.COMPLETED,
                    localUri = resultUri
                )
                onStatusMessage("Downloaded $fileName")
            } else {
                repository.updateDownloadProgress(
                    id = rowId,
                    bytes = 0L,
                    total = contentLength,
                    status = DownloadStatus.FAILED,
                    localUri = ""
                )
                onStatusMessage("Download failed for $fileName")
            }
        }
    }

    fun saveStreamAsFile(
        context: Context,
        repository: BrowserRepository,
        scope: CoroutineScope,
        fileName: String,
        mimeType: String,
        sourceUrl: String,
        inputStream: InputStream,
        onStatusMessage: (String) -> Unit
    ) {
        val cleanName = UrlUtils.sanitizeFileName(fileName, mimeType)
        scope.launch(Dispatchers.IO) {
            val rowId = repository.insertDownload(
                DownloadEntity(
                    fileName = cleanName,
                    url = sourceUrl,
                    mimeType = mimeType,
                    status = DownloadStatus.DOWNLOADING.name
                )
            )
            val savedUri = SafeUtils.safeCall("DownloadStreamer", "") {
                writeStreamToDownloads(context, cleanName, mimeType, inputStream) {}
            }
            if (savedUri.isNotBlank()) {
                val bytes = resolveWrittenBytes(context, savedUri)
                repository.updateDownloadProgress(rowId, bytes, bytes, DownloadStatus.COMPLETED, savedUri)
                onStatusMessage("Saved $cleanName")
            } else {
                repository.updateDownloadProgress(rowId, 0L, -1L, DownloadStatus.FAILED, "")
                onStatusMessage("Failed to save $cleanName")
            }
        }
    }

    private fun writeStreamToDownloads(
        context: Context,
        fileName: String,
        mimeType: String,
        input: InputStream,
        onProgress: (Long) -> Unit
    ): String {
        input.use { stream ->
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val resolver = context.contentResolver
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                    put(MediaStore.Downloads.MIME_TYPE, mimeType)
                    put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/LumaBrowser")
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }
                val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return ""
                var copied = 0L
                resolver.openOutputStream(uri)?.use { out ->
                    val buffer = ByteArray(16 * 1024)
                    var lastReport = 0L
                    while (true) {
                        val read = stream.read(buffer)
                        if (read <= 0) break
                        out.write(buffer, 0, read)
                        copied += read
                        val now = System.currentTimeMillis()
                        if (now - lastReport > 350L) {
                            onProgress(copied)
                            lastReport = now
                        }
                    }
                    out.flush()
                }
                values.clear()
                values.put(MediaStore.Downloads.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
                return uri.toString()
            } else {
                val dir = File(context.filesDir, "downloads").apply { mkdirs() }
                val target = File(dir, fileName)
                var copied = 0L
                FileOutputStream(target).use { out ->
                    val buffer = ByteArray(16 * 1024)
                    while (true) {
                        val read = stream.read(buffer)
                        if (read <= 0) break
                        out.write(buffer, 0, read)
                        copied += read
                    }
                    out.flush()
                }
                val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", target)
                return uri.toString()
            }
        }
    }

    private fun resolveWrittenBytes(context: Context, uriStr: String): Long {
        return SafeUtils.safeCall("DownloadStreamer", 0L) {
            val uri = Uri.parse(uriStr)
            context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length.coerceAtLeast(0L) } ?: 0L
        }
    }

    private fun extractDispositionFileName(header: String?): String? {
        if (header.isNullOrBlank()) return null
        val match = Regex("""filename\*?=(?:UTF-8'')?["']?([^"';]+)["']?""", RegexOption.IGNORE_CASE)
            .find(header)
        return match?.groupValues?.getOrNull(1)
    }

    fun openDownloadedFile(context: Context, localUri: String, mimeType: String, onMessage: (String) -> Unit) {
        if (localUri.isBlank()) {
            onMessage("File is not available on disk.")
            return
        }
        SafeUtils.safeRun("DownloadStreamer") {
            val uri = Uri.parse(localUri)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, mimeType.ifBlank { "*/*" })
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (intent.resolveActivity(context.packageManager) != null) {
                context.startActivity(intent)
            } else {
                onMessage("No installed app can open this file type.")
            }
        }
    }

    fun shareDownloadedFile(
        context: Context,
        localUri: String,
        mimeType: String,
        fileName: String,
        onMessage: (String) -> Unit
    ) {
        if (localUri.isBlank()) {
            onMessage("File is not available on disk.")
            return
        }
        SafeUtils.safeRun("DownloadStreamer") {
            val uri = Uri.parse(localUri)
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = mimeType.ifBlank { "*/*" }
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, fileName)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(shareIntent, "Share $fileName").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
        }
    }
}
