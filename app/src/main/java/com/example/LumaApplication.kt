package com.example

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.example.crash.CrashHandler
import com.example.data.BrowserRepository
import com.example.data.LumaDatabase
import com.example.data.SettingsStore

class LumaApplication : Application(), ImageLoaderFactory {

    lateinit var settingsStore: SettingsStore
        private set

    lateinit var repository: BrowserRepository
        private set

    override fun onCreate() {
        super.onCreate()
        CrashHandler.install(this)
        settingsStore = SettingsStore(this)
        val db = LumaDatabase.getInstance(this)
        repository = BrowserRepository(db, settingsStore)
        // GeckoRuntime is NEVER created here at startup. It is initialized lazily on the main thread
        // only when the user opens a web page.
    }

    override fun newImageLoader(): ImageLoader {
        return ImageLoader.Builder(this)
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizePercent(0.12)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("favicon_cache"))
                    .maxSizeBytes(24L * 1024 * 1024)
                    .build()
            }
            .crossfade(true)
            .build()
    }
}
