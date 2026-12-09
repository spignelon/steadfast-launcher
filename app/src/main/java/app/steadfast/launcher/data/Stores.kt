package app.steadfast.launcher.data

import android.content.Context
import app.steadfast.launcher.model.Settings

class SettingsStore(context: Context) {
    private val store = JsonStore(context, "settings", Settings.serializer(), Settings())
    val data get() = store.data
    suspend fun update(transform: (Settings) -> Settings) = store.update(transform)
}
