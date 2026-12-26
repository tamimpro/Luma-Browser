package com.example.data

import android.content.Context
import com.example.core.CompiledFilterSnapshot
import com.example.core.FilterEngineUiState
import com.example.core.FilterListSource
import com.example.core.FilterListStatus
import com.example.core.FilterRefreshPolicy
import com.example.core.LumaFilterEngine
import com.example.core.SafeUtils
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * Manages cached filter-list compilation, starter asset loading, and background HTTPS updates
 * off the main thread so first paint stays fast. Uses strictly Luma-branded status messages.
 */
object FilterListManager {
    private const val TAG = "FilterListManager"
    private const val PREFS_NAME = "luma_filter_lists"
    private const val DIR_NAME = "luma_adblock"
    private const val SNAPSHOT_FILE = "compiled_snapshot.json"
    private const val META_FILE = "lists_meta.json"
    private const val KEY_ENABLED_PREFIX = "enabled_"
    private const val CONNECT_TIMEOUT_MS = 8_000
    private const val READ_TIMEOUT_MS = 12_000

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _uiState = MutableStateFlow(FilterEngineUiState())
    val uiState: StateFlow<FilterEngineUiState> = _uiState.asStateFlow()

    @Volatile
    private var activeSnapshot: CompiledFilterSnapshot = CompiledFilterSnapshot()

    @Volatile
    private var onSnapshotUpdated: ((CompiledFilterSnapshot) -> Unit)? = null

    @Volatile
    private var initializedOnce = false

    fun currentSnapshot(): CompiledFilterSnapshot = activeSnapshot

    fun setOnSnapshotUpdatedListener(listener: ((CompiledFilterSnapshot) -> Unit)?) {
        onSnapshotUpdated = listener
        if (activeSnapshot.networkBlockCount > 0 || activeSnapshot.cosmeticRuleCount > 0) {
            listener?.invoke(activeSnapshot)
        }
    }

    fun initializeAsync(context: Context) {
        if (initializedOnce) return
        initializedOnce = true
        val appCtx = context.applicationContext
        scope.launch {
            loadFromCacheOrStarter(appCtx)
            if (isAnyEnabledListDueForRefresh(appCtx)) {
                refreshInternal(appCtx, userInitiated = false)
            }
        }
    }

    fun refreshNow(context: Context) {
        if (_uiState.value.isRefreshing) return
        val appCtx = context.applicationContext
        scope.launch {
            refreshInternal(appCtx, userInitiated = true)
        }
    }

    fun setSourceEnabled(context: Context, sourceId: String, enabled: Boolean) {
        val appCtx = context.applicationContext
        val prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putBoolean(KEY_ENABLED_PREFIX + sourceId, enabled).apply()
        scope.launch {
            recompileFromLocalTexts(appCtx, statusMessage = "Filter lists updated")
        }
    }

    private fun isSourceEnabled(context: Context, source: FilterListSource): Boolean {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getBoolean(KEY_ENABLED_PREFIX + source.id, source.enabledByDefault)
    }

    private fun storageDir(context: Context): File {
        return File(context.filesDir, DIR_NAME).apply { mkdirs() }
    }

    private fun loadFromCacheOrStarter(context: Context) {
        val dir = storageDir(context)
        val snapFile = File(dir, SNAPSHOT_FILE)
        val cached = if (snapFile.exists()) {
            SafeUtils.safeCall(TAG, null) {
                CompiledFilterSnapshot.fromJsonString(snapFile.readText(Charsets.UTF_8))
            }
        } else {
            null
        }
        if (cached != null && (cached.networkBlockCount > 0 || cached.cosmeticRuleCount > 0)) {
            activeSnapshot = cached
            val meta = readMetaJson(dir)
            publishUiState(context, cached, meta, isRefreshing = false, statusMessage = "Cached rules active")
            onSnapshotUpdated?.invoke(cached)
        } else {
            recompileFromLocalTexts(context, statusMessage = "Starter rules active")
        }
    }

    private fun recompileFromLocalTexts(context: Context, statusMessage: String) {
        val dir = storageDir(context)
        val meta = readMetaJson(dir)
        val texts = mutableListOf<String>()
        LumaFilterEngine.DEFAULT_SOURCES.forEach { src ->
            if (!isSourceEnabled(context, src)) return@forEach
            val localFile = File(dir, "${src.id}.txt")
            val raw = if (localFile.exists()) {
                SafeUtils.safeCall(TAG, "") { localFile.readText(Charsets.UTF_8) }
            } else {
                ""
            }
            val effective = raw.ifBlank { readAssetText(context, src.assetPath) }
            if (effective.isNotBlank()) texts.add(effective)
        }
        val compiled = LumaFilterEngine.compileFromTexts(texts, compiledAtMs = System.currentTimeMillis())
        activeSnapshot = compiled
        writeAtomic(File(dir, SNAPSHOT_FILE), compiled.toJsonString())
        publishUiState(context, compiled, meta, isRefreshing = false, statusMessage = statusMessage)
        onSnapshotUpdated?.invoke(compiled)
    }

    private fun isAnyEnabledListDueForRefresh(context: Context): Boolean {
        val dir = storageDir(context)
        val meta = readMetaJson(dir)
        val now = System.currentTimeMillis()
        return LumaFilterEngine.DEFAULT_SOURCES.any { src ->
            if (!isSourceEnabled(context, src)) return@any false
            val entry = meta.optJSONObject(src.id)
            val updatedAt = entry?.optLong("updatedAt", 0L) ?: 0L
            FilterRefreshPolicy.isRefreshDue(updatedAt, now, src.refreshIntervalMs)
        }
    }

    private data class DownloadResult(
        val body: String? = null,
        val notModified: Boolean = false,
        val etag: String? = null,
        val lastModified: String? = null
    )

    private fun refreshInternal(context: Context, userInitiated: Boolean) {
        val dir = storageDir(context)
        val meta = readMetaJson(dir)
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        publishUiState(
            context,
            activeSnapshot,
            meta,
            isRefreshing = true,
            statusMessage = if (userInitiated) "Refreshing filter lists..." else "Updating filter lists in background..."
        )
        var updatedCount = 0
        var unchangedCount = 0
        var errorCount = 0
        val now = System.currentTimeMillis()

        LumaFilterEngine.DEFAULT_SOURCES.forEach { src ->
            if (!prefs.getBoolean(KEY_ENABLED_PREFIX + src.id, src.enabledByDefault)) return@forEach
            val entry = meta.optJSONObject(src.id) ?: JSONObject()
            val prevEtag = entry.optString("etag").takeIf { it.isNotBlank() }
            val prevLastModified = entry.optString("lastModified").takeIf { it.isNotBlank() }
            val result = downloadList(src.remoteUrl, prevEtag, prevLastModified)
            when {
                result.notModified -> {
                    entry.put("updatedAt", now)
                    entry.remove("error")
                    unchangedCount++
                }
                result.body != null && FilterRefreshPolicy.isValidFilterListPayload(result.body) -> {
                    writeAtomic(File(dir, "${src.id}.txt"), result.body)
                    val lineCount = result.body.lineSequence().count {
                        val t = it.trim()
                        t.isNotEmpty() && !t.startsWith("!") && !t.startsWith("[")
                    }
                    entry.put("updatedAt", now)
                    entry.put("ruleCount", lineCount)
                    entry.put("starter", false)
                    result.etag?.let { entry.put("etag", it) }
                    result.lastModified?.let { entry.put("lastModified", it) }
                    entry.remove("error")
                    updatedCount++
                }
                else -> {
                    entry.put("error", "Could not refresh ${src.displayName}")
                    errorCount++
                }
            }
            meta.put(src.id, entry)
        }

        writeAtomic(File(dir, META_FILE), meta.toString())
        val msg = when {
            updatedCount > 0 && errorCount == 0 -> "Filter lists updated"
            updatedCount > 0 -> "Updated $updatedCount list(s); kept cached copy for others"
            unchangedCount > 0 && errorCount == 0 -> "Filter lists already up to date"
            userInitiated -> "Refresh unavailable; keeping cached rules"
            else -> "Using cached filter rules"
        }
        if (updatedCount > 0 || (activeSnapshot.networkBlockCount == 0 && activeSnapshot.cosmeticRuleCount == 0)) {
            recompileFromLocalTexts(context, statusMessage = msg)
        } else {
            publishUiState(context, activeSnapshot, meta, isRefreshing = false, statusMessage = msg)
        }
    }

    private fun downloadList(
        remoteUrl: String,
        etag: String? = null,
        lastModified: String? = null
    ): DownloadResult {
        return SafeUtils.safeCall(TAG, DownloadResult()) {
            val conn = (URL(remoteUrl).openConnection() as HttpURLConnection).apply {
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "LumaBrowser/1.1.36")
                if (!etag.isNullOrBlank()) setRequestProperty("If-None-Match", etag)
                if (!lastModified.isNullOrBlank()) setRequestProperty("If-Modified-Since", lastModified)
            }
            try {
                val code = conn.responseCode
                if (code == HttpURLConnection.HTTP_NOT_MODIFIED) {
                    return@safeCall DownloadResult(notModified = true, etag = etag, lastModified = lastModified)
                }
                if (code !in 200..299) return@safeCall DownloadResult()
                val bytes = conn.inputStream.use { input ->
                    val buffer = ByteArray(8192)
                    val out = java.io.ByteArrayOutputStream()
                    var total = 0
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        total += read
                        if (total > FilterRefreshPolicy.MAX_LIST_BYTES) return@safeCall DownloadResult()
                        out.write(buffer, 0, read)
                    }
                    out.toByteArray()
                }
                DownloadResult(
                    body = String(bytes, Charsets.UTF_8),
                    etag = conn.getHeaderField("ETag")?.takeIf { it.isNotBlank() },
                    lastModified = conn.getHeaderField("Last-Modified")?.takeIf { it.isNotBlank() }
                )
            } finally {
                conn.disconnect()
            }
        }
    }

    private fun readAssetText(context: Context, assetPath: String): String {
        return SafeUtils.safeCall(TAG, "") {
            context.assets.open(assetPath).bufferedReader(Charsets.UTF_8).use { it.readText() }
        }
    }

    private fun readMetaJson(dir: File): JSONObject {
        val file = File(dir, META_FILE)
        if (!file.exists()) return JSONObject()
        return SafeUtils.safeCall(TAG, JSONObject()) {
            JSONObject(file.readText(Charsets.UTF_8))
        }
    }

    private fun writeAtomic(target: File, content: String) {
        SafeUtils.safeRun(TAG) {
            val tmp = File(target.parentFile, "${target.name}.tmp")
            tmp.writeText(content, Charsets.UTF_8)
            if (target.exists()) target.delete()
            if (!tmp.renameTo(target)) {
                target.writeText(content, Charsets.UTF_8)
                tmp.delete()
            }
        }
    }

    private fun publishUiState(
        context: Context,
        snapshot: CompiledFilterSnapshot,
        meta: JSONObject,
        isRefreshing: Boolean,
        statusMessage: String
    ) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val statuses = LumaFilterEngine.DEFAULT_SOURCES.map { src ->
            val obj = meta.optJSONObject(src.id)
            FilterListStatus(
                sourceId = src.id,
                displayName = src.displayName,
                description = src.description,
                enabled = prefs.getBoolean(KEY_ENABLED_PREFIX + src.id, src.enabledByDefault),
                ruleCount = obj?.optInt("ruleCount", 0) ?: 0,
                lastUpdatedMs = obj?.optLong("updatedAt", 0L) ?: 0L,
                usingBundledStarter = obj?.optBoolean("starter", true) ?: true,
                lastError = obj?.optString("error")?.takeIf { it.isNotBlank() }
            )
        }
        val latest = statuses.maxOfOrNull { it.lastUpdatedMs } ?: snapshot.compiledAtMs
        _uiState.value = FilterEngineUiState(
            engineLabel = "Luma Rule Engine (Kotlin/JS)",
            nativeRustActive = false,
            initialized = true,
            isRefreshing = isRefreshing,
            totalNetworkRules = snapshot.networkBlockCount,
            totalExceptionRules = snapshot.networkExceptionCount,
            totalCosmeticRules = snapshot.cosmeticRuleCount,
            totalScriptletRules = snapshot.scriptletRuleCount,
            lastUpdatedMs = latest,
            statusMessage = statusMessage,
            lists = statuses
        )
    }
}
