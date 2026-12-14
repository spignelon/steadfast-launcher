package app.steadfast.launcher

import android.app.Application
import app.steadfast.launcher.data.AppRepository
import app.steadfast.launcher.data.NoteStore
import app.steadfast.launcher.data.SettingsStore
import app.steadfast.launcher.data.TaskStore
import app.steadfast.launcher.data.TimerStore
import app.steadfast.launcher.data.UsageStore
import app.steadfast.launcher.data.LocationProvider
import app.steadfast.launcher.data.WeatherRepository
import app.steadfast.launcher.data.WeatherStore
import app.steadfast.launcher.requests.RequestNotifier
import app.steadfast.launcher.timer.TimerScheduler
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** Manual dependency container: small app, no DI framework needed. */
class SteadfastApp : Application() {
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    lateinit var settings: SettingsStore
        private set
    lateinit var apps: AppRepository
        private set
    lateinit var tasks: TaskStore
        private set
    lateinit var notes: NoteStore
        private set
    lateinit var timer: TimerStore
        private set
    lateinit var weatherStore: WeatherStore
        private set
    lateinit var usage: UsageStore
        private set
    val weather = WeatherRepository()
    lateinit var location: LocationProvider
        private set
    lateinit var timerScheduler: TimerScheduler
        private set
    lateinit var safeWebMonitor: app.steadfast.launcher.safeweb.SafeWebMonitor
        private set
    lateinit var requests: RequestNotifier
        private set

    override fun onCreate() {
        super.onCreate()
        settings = SettingsStore(this)
        tasks = TaskStore(this)
        notes = NoteStore(this)
        timer = TimerStore(this)
        weatherStore = WeatherStore(this)
        usage = UsageStore(this)
        location = LocationProvider(this)
        timerScheduler = TimerScheduler(this, timer).also { it.createChannel() }
        requests = RequestNotifier(this, settings).also { it.createChannel() }
        apps = AppRepository(this, appScope)
        apps.start()
        safeWebMonitor = app.steadfast.launcher.safeweb.SafeWebMonitor(this, appScope, settings.data.map { it.safeWeb }.distinctUntilChanged())
        safeWebMonitor.start()
        // Alarms are lost when the phone restarts: finish what is due and arm the next one.
        appScope.launch(Dispatchers.IO) { runCatching { timerScheduler.handleDue() } }
        // Same for the apps waiting to be added: tell the person about any whose wait ended, and keep one alarm armed for the next.
        appScope.launch(Dispatchers.IO) { runCatching { requests.handleDue() } }
        appScope.launch(Dispatchers.IO) {
            settings.data.map { s -> s.pending.map { Triple(it.id, it.requestedAt, it.waitHours) to it.notified } }.distinctUntilChanged()
                .collect { runCatching { requests.reschedule(settings.data.first().pending) } }
        }
    }
}
