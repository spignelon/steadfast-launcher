package app.steadfast.launcher.data

import android.content.Context
import app.steadfast.launcher.guard.UsageDay
import app.steadfast.launcher.model.NoteList
import app.steadfast.launcher.model.Settings
import app.steadfast.launcher.model.TaskList
import app.steadfast.launcher.model.TimerState
import app.steadfast.launcher.model.WeatherSnapshot

class SettingsStore(context: Context) {
    private val store = JsonStore(context, "settings", Settings.serializer(), Settings())
    val data get() = store.data
    suspend fun update(transform: (Settings) -> Settings) = store.update(transform)
}

class TaskStore(context: Context) {
    private val store = JsonStore(context, "tasks", TaskList.serializer(), TaskList())
    val data get() = store.data
    suspend fun update(transform: (TaskList) -> TaskList) = store.update(transform)
}

class NoteStore(context: Context) {
    private val store = JsonStore(context, "notes", NoteList.serializer(), NoteList())
    val data get() = store.data
    suspend fun update(transform: (NoteList) -> NoteList) = store.update(transform)
}

class TimerStore(context: Context) {
    private val store = JsonStore(context, "timer", TimerState.serializer(), TimerState())
    val data get() = store.data
    suspend fun update(transform: (TimerState) -> TimerState) = store.update(transform)
}

class WeatherStore(context: Context) {
    private val store = JsonStore(context, "weather", WeatherSnapshot.serializer(), WeatherSnapshot())
    val data get() = store.data
    suspend fun update(transform: (WeatherSnapshot) -> WeatherSnapshot) = store.update(transform)
}

/** How long each app was used today, kept by the optional accessibility service. Never leaves the phone. */
class UsageStore(context: Context) {
    private val store = JsonStore(context, "usage", UsageDay.serializer(), UsageDay())
    val data get() = store.data
    suspend fun update(transform: (UsageDay) -> UsageDay) = store.update(transform)
}
