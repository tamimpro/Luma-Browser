package com.example.data

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.net.Uri
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import com.example.core.InstalledWebApp
import com.example.core.SafeUtils
import com.example.core.WebAppPolicy
import com.example.webapp.WebAppActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

sealed class PinShortcutResult {
    data class Pinned(val app: InstalledWebApp) : PinShortcutResult()
    data class SavedRegistryOnly(val app: InstalledWebApp, val reason: String) : PinShortcutResult()
    data class Failed(val reason: String) : PinShortcutResult()
}

object WebAppRegistry {
    private const val REGISTRY_FILE = "web_apps_registry.json"
    private const val ICONS_DIR = "web_app_icons"
    private const val MAX_ICON_BYTES = 2 * 1024 * 1024
    private const val ICON_SIZE_PX = 192
    private const val CONNECT_TIMEOUT_MS = 5000
    private const val READ_TIMEOUT_MS = 5000

    private val _apps = MutableStateFlow<List<InstalledWebApp>>(emptyList())
    val apps: StateFlow<List<InstalledWebApp>> = _apps.asStateFlow()

    @Volatile
    private var loaded = false

    private fun registryFile(context: Context): File = File(context.applicationContext.filesDir, REGISTRY_FILE)
    private fun iconsDir(context: Context): File = File(context.applicationContext.filesDir, ICONS_DIR).apply {
        if (!exists()) mkdirs()
    }

    fun ensureLoaded(context: Context): List<InstalledWebApp> {
        if (loaded) return _apps.value
        synchronized(this) {
            if (loaded) return _apps.value
            val file = registryFile(context)
            val list = if (file.exists()) {
                runCatching { WebAppPolicy.decodeRegistryJson(file.readText()) }.getOrDefault(emptyList())
            } else {
                emptyList()
            }
            _apps.value = list
            loaded = true
            pruneOrphanedAssetsLocked(context, list)
            return list
        }
    }

    fun findById(context: Context, id: String): InstalledWebApp? {
        ensureLoaded(context)
        return _apps.value.firstOrNull { it.id == id }
    }

    fun upsert(context: Context, app: InstalledWebApp) {
        synchronized(this) {
            ensureLoaded(context)
            val next = WebAppPolicy.upsertRegistry(_apps.value, app)
            _apps.value = next
            persistLocked(context, next)
        }
    }

    fun rename(context: Context, id: String, newName: String) {
        synchronized(this) {
            ensureLoaded(context)
            val next = WebAppPolicy.renameInRegistry(_apps.value, id, newName)
            _apps.value = next
            persistLocked(context, next)
        }
    }

    fun markOpened(context: Context, id: String) {
        synchronized(this) {
            ensureLoaded(context)
            val now = System.currentTimeMillis()
            val next = _apps.value.map { if (it.id == id) it.copy(lastOpenedAtMs = now) else it }
            _apps.value = next
            persistLocked(context, next)
        }
    }

    fun remove(context: Context, id: String) {
        synchronized(this) {
            ensureLoaded(context)
            val existing = _apps.value.firstOrNull { it.id == id }
            if (existing?.iconFilePath?.isNotBlank() == true) {
                runCatching { File(existing.iconFilePath).delete() }
            }
            runCatching { File(iconsDir(context), "$id.png").delete() }
            val next = WebAppPolicy.removeFromRegistry(_apps.value, id)
            _apps.value = next
            persistLocked(context, next)
            pruneOrphanedAssetsLocked(context, next)
        }
    }

    /**
     * Deletes only orphaned shortcut icon PNGs and leftover registry temp files.
     * Never deletes shared GeckoRuntime caches, cookies, logins, or site storage.
     */
    fun pruneOrphanedAssets(context: Context): Int {
        synchronized(this) {
            val list = ensureLoaded(context)
            return pruneOrphanedAssetsLocked(context, list)
        }
    }

    private fun pruneOrphanedAssetsLocked(context: Context, list: List<InstalledWebApp>): Int {
        var deleted = 0
        SafeUtils.safeRun("WebAppRegistry") {
            val keepNames = list.flatMap { app ->
                val explicit = app.iconFilePath.takeIf { it.isNotBlank() }?.let { File(it).name }
                listOfNotNull("${app.id}.png", explicit)
            }.toSet()
            val dir = File(context.applicationContext.filesDir, ICONS_DIR)
            if (dir.exists() && dir.isDirectory) {
                dir.listFiles()?.forEach { file ->
                    if (file.isFile && file.name !in keepNames) {
                        if (file.delete()) deleted++
                    }
                }
            }
            val tmpFile = File(context.applicationContext.filesDir, "$REGISTRY_FILE.tmp")
            if (tmpFile.exists() && tmpFile.delete()) {
                deleted++
            }
        }
        return deleted
    }

    private fun persistLocked(context: Context, list: List<InstalledWebApp>) {
        SafeUtils.safeRun("WebAppRegistry") {
            val target = registryFile(context)
            val tmp = File(target.parentFile, "$REGISTRY_FILE.tmp")
            tmp.writeText(WebAppPolicy.encodeRegistryJson(list))
            if (!tmp.renameTo(target)) {
                target.writeText(WebAppPolicy.encodeRegistryJson(list))
                tmp.delete()
            }
        }
    }

    suspend fun fetchAndCacheIcon(
        context: Context,
        appId: String,
        iconUrl: String,
        appName: String,
        themeColorHex: String,
        isMaskable: Boolean
    ): Pair<Bitmap, String> = withContext(Dispatchers.IO) {
        val downloaded = downloadBitmap(iconUrl)
        val rendered = if (downloaded != null) {
            try {
                renderAdaptiveIconBitmap(downloaded, themeColorHex, isMaskable)
            } finally {
                if (!downloaded.isRecycled) {
                    downloaded.recycle()
                }
            }
        } else {
            renderMonogramIconBitmap(appName, themeColorHex)
        }
        val outFile = File(iconsDir(context), "$appId.png")
        val savedPath = runCatching {
            FileOutputStream(outFile).use { fos ->
                rendered.compress(Bitmap.CompressFormat.PNG, 95, fos)
            }
            outFile.absolutePath
        }.getOrDefault("")
        rendered to savedPath
    }

    fun loadCachedIconOrMonogram(context: Context, app: InstalledWebApp): Bitmap {
        val path = app.iconFilePath.ifBlank { File(iconsDir(context), "${app.id}.png").absolutePath }
        val file = File(path)
        if (file.exists()) {
            val decoded = runCatching { BitmapFactory.decodeFile(file.absolutePath) }.getOrNull()
            if (decoded != null) return decoded
        }
        return renderMonogramIconBitmap(app.name, app.themeColorHex)
    }

    fun renderAdaptiveIconBitmap(
        source: Bitmap,
        themeColorHex: String,
        isMaskable: Boolean
    ): Bitmap {
        val out = Bitmap.createBitmap(ICON_SIZE_PX, ICON_SIZE_PX, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val bgColor = parseColorOrDefault(themeColorHex, Color.parseColor("#181A24"))
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = bgColor }
        val radius = ICON_SIZE_PX * 0.22f
        canvas.drawRoundRect(RectF(0f, 0f, ICON_SIZE_PX.toFloat(), ICON_SIZE_PX.toFloat()), radius, radius, bgPaint)

        val insetFraction = if (isMaskable) 0.04f else 0.14f
        val inset = ICON_SIZE_PX * insetFraction
        val dst = RectF(inset, inset, ICON_SIZE_PX - inset, ICON_SIZE_PX - inset)
        val src = Rect(0, 0, source.width, source.height)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        canvas.drawBitmap(source, src, dst, paint)
        return out
    }

    fun renderMonogramIconBitmap(name: String, themeColorHex: String): Bitmap {
        val out = Bitmap.createBitmap(ICON_SIZE_PX, ICON_SIZE_PX, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val bgColor = parseColorOrDefault(themeColorHex, Color.parseColor("#3B5BDB"))
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = bgColor }
        val radius = ICON_SIZE_PX * 0.22f
        canvas.drawRoundRect(RectF(0f, 0f, ICON_SIZE_PX.toFloat(), ICON_SIZE_PX.toFloat()), radius, radius, bgPaint)

        val letter = WebAppPolicy.monogramForName(name)
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (isLightColor(bgColor)) Color.parseColor("#111318") else Color.WHITE
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textSize = ICON_SIZE_PX * 0.48f
        }
        val fm = textPaint.fontMetrics
        val baseline = (ICON_SIZE_PX / 2f) - ((fm.ascent + fm.descent) / 2f)
        canvas.drawText(letter, ICON_SIZE_PX / 2f, baseline, textPaint)
        return out
    }

    fun buildLaunchIntent(context: Context, app: InstalledWebApp): Intent {
        return Intent(context, WebAppActivity::class.java).apply {
            action = WebAppActivity.ACTION_LAUNCH_WEB_APP
            data = Uri.parse("luma-webapp://app/${app.id}")
            putExtra(WebAppActivity.EXTRA_WEB_APP_ID, app.id)
            putExtra(WebAppActivity.EXTRA_START_URL, app.startUrl)
            addFlags(Intent.FLAG_ACTIVITY_NEW_DOCUMENT or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    fun pinShortcutToLauncher(context: Context, app: InstalledWebApp, iconBitmap: Bitmap): PinShortcutResult {
        return try {
            upsert(context, app)
            if (!ShortcutManagerCompat.isRequestPinShortcutSupported(context)) {
                return PinShortcutResult.SavedRegistryOnly(
                    app = app,
                    reason = "Saved in Installed web apps. This launcher does not support pinned shortcuts automatically."
                )
            }
            val launchIntent = buildLaunchIntent(context, app)
            val shortcut = ShortcutInfoCompat.Builder(context, app.id)
                .setShortLabel(app.name.take(24).ifBlank { "Web App" })
                .setLongLabel(app.name.take(30).ifBlank { app.startUrl })
                .setIcon(IconCompat.createWithBitmap(iconBitmap))
                .setIntent(launchIntent)
                .build()
            val requested = ShortcutManagerCompat.requestPinShortcut(context, shortcut, null)
            if (requested) {
                PinShortcutResult.Pinned(app)
            } else {
                PinShortcutResult.SavedRegistryOnly(
                    app = app,
                    reason = "Saved in Installed web apps. Your launcher declined the pin request."
                )
            }
        } catch (e: Exception) {
            SafeUtils.safeLog("WebAppRegistry", "pinShortcut error", e)
            PinShortcutResult.Failed(e.message ?: "Could not create shortcut")
        }
    }

    private fun downloadBitmap(iconUrl: String): Bitmap? {
        if (!WebAppPolicy.isSupportedShortcutUrl(iconUrl)) return null
        return runCatching {
            val conn = (URL(iconUrl).openConnection() as HttpURLConnection).apply {
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                instanceFollowRedirects = true
                setRequestProperty("Accept", "image/png,image/webp,image/jpeg,image/*")
            }
            try {
                if (conn.responseCode !in 200..299) return null
                val bytes = conn.inputStream.use { input ->
                    val out = java.io.ByteArrayOutputStream()
                    val buf = ByteArray(8192)
                    var total = 0
                    while (true) {
                        val n = input.read(buf)
                        if (n <= 0) break
                        total += n
                        if (total > MAX_ICON_BYTES) return null
                        out.write(buf, 0, n)
                    }
                    out.toByteArray()
                }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            } finally {
                conn.disconnect()
            }
        }.getOrNull()
    }

    fun parseColorOrDefault(hex: String, fallback: Int): Int {
        val sanitized = WebAppPolicy.sanitizeHexColor(hex)
        if (sanitized.isBlank()) return fallback
        return runCatching { Color.parseColor(sanitized) }.getOrDefault(fallback)
    }

    private fun isLightColor(color: Int): Boolean {
        val r = Color.red(color)
        val g = Color.green(color)
        val b = Color.blue(color)
        val lum = (0.299 * r + 0.587 * g + 0.114 * b)
        return lum > 175
    }
}
