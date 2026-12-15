package com.example

import android.app.Application
import com.example.crash.CrashHandler
import com.example.data.BrowserRepository
import com.example.data.LumaDatabase
import com.example.data.SettingsStore

class LumaApplication : Application() {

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
}
