package com.example

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.example.core.SafeUtils
import com.example.crash.CrashHandler
import com.example.data.BrowserRepository
import com.example.data.LumaDatabase
import com.example.data.SettingsStore
import com.example.watchmovie.data.WatchMoviePreferences
import com.example.watchmovie.data.WatchMovieRepository

/**
 * Pre-decodes the 512x512 brand logo once before the first Compose frame so the opening
 * animation renders from a single GPU texture with zero per-frame bitmap scaling or jank.
 */
object LumaBrandAssets {
    @Volatile
    private var cachedLogo: ImageBitmap? = null

    fun preload(context: Context) {
        if (cachedLogo != null) return
        SafeUtils.safeRun("LumaBrandAssets") {
            decodeLogoLocked(context)
        }
    }

    fun getOrDecodeLogo(context: Context): ImageBitmap? {
        cachedLogo?.let { return it }
        return SafeUtils.safeCall("LumaBrandAssets", null) {
            decodeLogoLocked(context)
        }
    }

    @Synchronized
    private fun decodeLogoLocked(context: Context): ImageBitmap? {
        cachedLogo?.let { return it }
        val options = BitmapFactory.Options().apply {
            inScaled = false
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val bitmap = BitmapFactory.decodeResource(
            context.applicationContext.resources,
            R.drawable.ic_luma_logo,
            options
        ) ?: return null
        return bitmap.asImageBitmap().also { cachedLogo = it }
    }
}

/**
 * Process-scoped cold-start tracker. Only a fresh process launch plays the animated logo opening.
 * Warm starts from Recents, returning from another app, or Activity recreations skip it.
 */
object ColdStartOpeningTracker {
    @Volatile
    var hasPlayedOpening: Boolean = false
        private set

    fun markPlayed() {
        hasPlayedOpening = true
    }

    internal fun resetForTesting() {
        hasPlayedOpening = false
    }
}

class LumaApplication : Application(), ImageLoaderFactory {

    lateinit var settingsStore: SettingsStore
        private set

    lateinit var repository: BrowserRepository
        private set

    lateinit var watchMovieRepository: WatchMovieRepository
        private set

    override fun onCreate() {
        super.onCreate()
        CrashHandler.install(this)
        LumaBrandAssets.preload(this)
        if (isDarkWebProcess()) {
            // Isolated :darkweb OS process must never open normal LumaDatabase or perform
            // direct clearnet background requests (such as FilterListManager downloads).
            return
        }
        settingsStore = SettingsStore(this)
        val db = LumaDatabase.getInstance(this)
        repository = BrowserRepository(db, settingsStore)
        val watchPrefs = WatchMoviePreferences(this)
        val watchOfflineManager = com.example.watchmovie.data.WatchMovieOfflineManager(
            context = this,
            dao = db.watchMovieDao(),
            preferences = watchPrefs
        )
        watchMovieRepository = WatchMovieRepository(
            dao = db.watchMovieDao(),
            preferences = watchPrefs,
            offlineManager = watchOfflineManager
        )
        // Load cached/starter adblock rules asynchronously off the main thread (never blocks first paint).
        com.example.data.FilterListManager.setOnSnapshotUpdatedListener { snapshot ->
            com.example.engine.GeckoEngineManager.applyFilterSnapshot(snapshot)
        }
        com.example.data.FilterListManager.initializeAsync(this)
        // GeckoRuntime is NEVER created here at startup. It is initialized lazily on the main thread
        // only when the user opens a web page.
    }

    private fun isDarkWebProcess(): Boolean {
        val name = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
            android.app.Application.getProcessName()
        } else {
            val pid = android.os.Process.myPid()
            val am = getSystemService(Context.ACTIVITY_SERVICE) as? android.app.ActivityManager
            am?.runningAppProcesses?.firstOrNull { it.pid == pid }?.processName.orEmpty()
        }
        return name.endsWith(":darkweb")
    }

    override fun newImageLoader(): ImageLoader {
        return ImageLoader.Builder(this)
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizePercent(0.18)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("media_image_cache"))
                    .maxSizeBytes(64L * 1024 * 1024)
                    .build()
            }
            .crossfade(true)
            .build()
    }
}
