package app.steadfast.launcher

import android.app.Application
import app.steadfast.launcher.data.AppRepository
import app.steadfast.launcher.data.SettingsStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/** Manual dependency container: small app, no DI framework needed. */
class SteadfastApp : Application() {
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    lateinit var settings: SettingsStore
        private set
    lateinit var apps: AppRepository
        private set

    override fun onCreate() {
        super.onCreate()
        settings = SettingsStore(this)
        apps = AppRepository(this, appScope)
        apps.start()
    }
}
