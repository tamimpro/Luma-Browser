package com.example.darkweb

import android.content.Context
import com.example.core.SafeUtils
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Isolated file-backed storage layer strictly for DarkWeb metadata.
 * Uses a dedicated atomic JSON file (instead of process-cached SharedPreferences) so reads
 * remain fresh across the isolated :darkweb OS process and MainActivity's TabSwitcher without
 * ever using MODE_MULTI_PROCESS or touching normal LumaDatabase (history, bookmarks, downloads,
 * thumbnails, or suggestions).
 */
object DarkWebStore {

    private const val TAG = "DarkWebStore"
    private const val STATE_FILE_NAME = "luma_darkweb_isolated.json"
    private const val KEY_TABS_JSON = "darkweb_tabs_json"
    private const val KEY_ACTIVE_TAB_ID = "darkweb_active_tab_id"
    private const val KEY_SECURITY_LEVEL = "darkweb_security_level"
    private const val KEY_SESSION_ENGINE = "darkweb_session_engine"
    private const val KEY_BRIDGE_ENABLED = "darkweb_bridge_enabled"
    private const val KEY_BRIDGE_LINES = "darkweb_bridge_lines"
    private const val KEY_TOR_PHASE = "darkweb_tor_phase"
    private const val KEY_TOR_PERCENT = "darkweb_tor_percent"

    const val PROFILE_DIR_NAME = "darkweb_gecko_profile"
    const val CONFIG_FILE_NAME = "darkweb-geckoview-config.yaml"
    const val TEMP_DOWNLOAD_DIR_NAME = "darkweb_downloads_tmp"

    const val ACTION_CLOSE_DARKWEB_TAB = "com.aistudio.lumabrowser.action.CLOSE_DARKWEB_TAB"
    const val ACTION_DISCONNECT_TOR = "com.aistudio.lumabrowser.action.DISCONNECT_TOR"
    const val ACTION_DARKWEB_STATE_CHANGED = "com.aistudio.lumabrowser.action.DARKWEB_STATE_CHANGED"
    const val EXTRA_TAB_ID = "darkweb_tab_id"
    const val EXTRA_OPEN_NEW_TAB = "darkweb_open_new_tab"

    private val fileLock = Any()

    private fun stateFile(context: Context): File =
        File(context.applicationContext.filesDir, STATE_FILE_NAME)

    private fun readRoot(context: Context): JSONObject {
        synchronized(fileLock) {
            return SafeUtils.safeCall(TAG, JSONObject()) {
                val f = stateFile(context)
                if (!f.exists() || f.length() == 0L) return@safeCall JSONObject()
                JSONObject(f.readText())
            }
        }
    }

    private fun updateRoot(context: Context, mutate: (JSONObject) -> Unit) {
        synchronized(fileLock) {
            SafeUtils.safeRun(TAG) {
                val f = stateFile(context)
                val obj = if (f.exists() && f.length() > 0L) {
                    SafeUtils.safeCall(TAG, JSONObject()) { JSONObject(f.readText()) }
                } else {
                    JSONObject()
                }
                mutate(obj)
                f.parentFile?.mkdirs()
                val tmp = File(f.parentFile, "$STATE_FILE_NAME.tmp")
                tmp.writeText(obj.toString())
                if (!tmp.renameTo(f)) {
                    f.writeText(obj.toString())
                    tmp.delete()
                }
            }
        }
    }

    fun getDarkWebProfileDir(context: Context): File {
        return File(context.applicationContext.filesDir, PROFILE_DIR_NAME).apply { mkdirs() }
    }

    fun getDarkWebConfigFile(context: Context): File {
        return File(context.applicationContext.filesDir, CONFIG_FILE_NAME)
    }

    fun writeGeckoConfigYaml(
        context: Context,
        socksPort: Int,
        securityLevel: TorSecurityLevel
    ): File? {
        return SafeUtils.safeCall(TAG, null) {
            val file = getDarkWebConfigFile(context)
            file.writeText(DarkWebPolicy.buildDarkWebGeckoConfigYaml(socksPort, securityLevel))
            file
        }
    }

    fun loadTabs(context: Context): List<DarkWebTabRecord> {
        return SafeUtils.safeCall(TAG, emptyList()) {
            val arr = readRoot(context).optJSONArray(KEY_TABS_JSON) ?: return@safeCall emptyList()
            val list = mutableListOf<DarkWebTabRecord>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optString("id", "").trim()
                if (id.isEmpty()) continue
                list.add(
                    DarkWebTabRecord(
                        id = id,
                        title = obj.optString("title", "DarkWeb Tab").ifBlank { "DarkWeb Tab" },
                        displayHost = obj.optString("host", ""),
                        isOnion = obj.optBoolean("onion", false),
                        createdAtMs = obj.optLong("createdAt", System.currentTimeMillis()),
                        lastActiveAtMs = obj.optLong("lastActiveAt", System.currentTimeMillis())
                    )
                )
            }
            list
        }
    }

    fun saveTabs(context: Context, tabs: List<DarkWebTabRecord>, activeTabId: String?) {
        val arr = JSONArray()
        for (tab in tabs) {
            arr.put(
                JSONObject()
                    .put("id", tab.id)
                    .put("title", tab.title.take(64))
                    // Store host label only when strictly non-empty; cleared on close/New Identity.
                    .put("host", tab.displayHost.take(80))
                    .put("onion", tab.isOnion)
                    .put("createdAt", tab.createdAtMs)
                    .put("lastActiveAt", tab.lastActiveAtMs)
            )
        }
        updateRoot(context) { root ->
            root.put(KEY_TABS_JSON, arr)
            root.put(KEY_ACTIVE_TAB_ID, activeTabId ?: "")
        }
    }

    fun getActiveTabId(context: Context): String? {
        val raw = readRoot(context).optString(KEY_ACTIVE_TAB_ID, "")
        return raw.ifBlank { null }
    }

    fun loadSecurityLevel(context: Context): TorSecurityLevel {
        return TorSecurityLevel.fromId(readRoot(context).optString(KEY_SECURITY_LEVEL, ""))
    }

    fun saveSecurityLevel(context: Context, level: TorSecurityLevel) {
        updateRoot(context) { root ->
            root.put(KEY_SECURITY_LEVEL, level.id)
        }
    }

    fun loadSessionEngine(context: Context): DarkWebSearchEngine? {
        return DarkWebSearchEngine.fromId(readRoot(context).optString(KEY_SESSION_ENGINE, ""))
    }

    fun saveSessionEngine(context: Context, engine: DarkWebSearchEngine?) {
        updateRoot(context) { root ->
            root.put(KEY_SESSION_ENGINE, engine?.id ?: "")
        }
    }

    fun loadBridgeConfig(context: Context): TorBridgeConfig {
        val p = readRoot(context)
        return TorBridgeConfig(
            enabled = p.optBoolean(KEY_BRIDGE_ENABLED, false),
            customLines = p.optString(KEY_BRIDGE_LINES, "")
        )
    }

    fun saveBridgeConfig(context: Context, config: TorBridgeConfig) {
        updateRoot(context) { root ->
            root.put(KEY_BRIDGE_ENABLED, config.enabled)
            root.put(KEY_BRIDGE_LINES, config.customLines)
        }
    }

    fun saveTorStatusSnapshot(context: Context, phase: TorPhase, percent: Int) {
        updateRoot(context) { root ->
            root.put(KEY_TOR_PHASE, phase.name)
            root.put(KEY_TOR_PERCENT, percent.coerceIn(0, 100))
        }
    }

    fun loadTorStatusSnapshot(context: Context): Pair<TorPhase, Int> {
        val p = readRoot(context)
        val phaseName = p.optString(KEY_TOR_PHASE, "")
        val phase = TorPhase.entries.firstOrNull { it.name == phaseName } ?: TorPhase.DISCONNECTED
        val percent = p.optInt(KEY_TOR_PERCENT, 0).coerceIn(0, 100)
        return phase to percent
    }

    /**
     * Removes all DarkWeb session cookies, cache, IndexedDB, localStorage, temp downloads,
     * and session metadata. Never touches normal or private browser storage.
     */
    fun clearAllDarkWebSessionData(context: Context, keepBridgeAndSecurityPrefs: Boolean = true) {
        SafeUtils.safeRun(TAG) {
            val appCtx = context.applicationContext
            if (keepBridgeAndSecurityPrefs) {
                updateRoot(appCtx) { root ->
                    root.remove(KEY_TABS_JSON)
                    root.remove(KEY_ACTIVE_TAB_ID)
                    root.remove(KEY_SESSION_ENGINE)
                    root.remove(KEY_TOR_PHASE)
                    root.remove(KEY_TOR_PERCENT)
                }
            } else {
                synchronized(fileLock) {
                    val f = stateFile(appCtx)
                    if (f.exists()) f.delete()
                }
            }

            val profileDir = File(appCtx.filesDir, PROFILE_DIR_NAME)
            if (profileDir.exists()) {
                profileDir.deleteRecursively()
            }
            val tmpDownloads = File(appCtx.cacheDir, TEMP_DOWNLOAD_DIR_NAME)
            if (tmpDownloads.exists()) {
                tmpDownloads.deleteRecursively()
            }
            val isolatedDownloads = File(appCtx.filesDir, "darkweb_downloads")
            if (isolatedDownloads.exists()) {
                isolatedDownloads.deleteRecursively()
            }
        }
    }
}
