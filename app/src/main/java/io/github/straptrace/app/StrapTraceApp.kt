package io.github.straptrace.app

import android.app.Application
import io.github.straptrace.app.core.SessionStore
import io.github.straptrace.app.sensor.PolarEcgSource
import java.io.File
import kotlinx.coroutines.MainScope

class StrapTraceApp : Application() {
    lateinit var hub: Hub
        private set

    override fun onCreate() {
        super.onCreate()
        val scope = MainScope()
        hub = Hub(this, PolarEcgSource(this, scope), SessionStore(File(filesDir, "sessions")), SettingsStore(this), scope)
    }
}
