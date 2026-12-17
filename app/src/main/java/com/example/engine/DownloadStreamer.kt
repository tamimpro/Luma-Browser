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
        referer: String = "",
        onDownloadStarted: ((downloadId: Long, fileName: String) -> Unit)? = null,
        onStatusMessage: (String) -> Unit
    ) {
        DownloadManagerEngine.startResponseDownload(
            context = context,
            repository = repository,
            response = response,
            referer = referer,
            onDownloadStarted = onDownloadStarted,
            onStatusMessage = onStatusMessage
        )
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
        scope.launch(Dispatchers.IO) {
            val existing = repository.getExistingDownloadFileNames()
            val cleanName = DownloadManagerEngine.deduplicateFileName(
                UrlUtils.sanitizeFileName(fileName, mimeType),
                existing
            )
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
                DownloadNotificationHelper.showCompleted(context, rowId, cleanName, savedUri, mimeType, bytes)
                onStatusMessage("Saved $cleanName")
            } else {
                repository.updateDownloadProgress(rowId, 0L, -1L, DownloadStatus.FAILED, "", "Failed to save file.")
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
                    val buffer = ByteArray(64 * 1024)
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
                    val buffer = ByteArray(64 * 1024)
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
