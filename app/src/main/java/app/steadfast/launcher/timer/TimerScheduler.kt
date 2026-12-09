package app.steadfast.launcher.timer

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import app.steadfast.launcher.MainActivity
import app.steadfast.launcher.SteadfastApp
import app.steadfast.launcher.data.TimerStore
import app.steadfast.launcher.model.PomoPhase
import app.steadfast.launcher.model.TimerState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Keeps a single system alarm in sync with the earliest running timer and posts a notification when it ends.
 * Uses AlarmManager.setAlarmClock when the user allows exact alarms, and an inexact alarm otherwise.
 */
class TimerScheduler(private val context: Context, private val store: TimerStore) {
    private val alarms = context.getSystemService(AlarmManager::class.java)
    private val notifications = context.getSystemService(NotificationManager::class.java)

    fun createChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            notifications.createNotificationChannel(
                NotificationChannel(CHANNEL, "Timers", NotificationManager.IMPORTANCE_HIGH).apply {
                    description = "Timer, stopwatch and Pomodoro alerts"
                },
            )
        }
    }

    private fun openApp(): PendingIntent = PendingIntent.getActivity(
        context, 0, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun alarmIntent(): PendingIntent = PendingIntent.getBroadcast(
        context, 1, Intent(context, TimerAlarmReceiver::class.java),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    /** True when the OS lets us ring on the dot (always true before Android 12). */
    fun canRingExactly(): Boolean = Build.VERSION.SDK_INT < 31 || alarms.canScheduleExactAlarms()

    /** (Re)arm or cancel the system alarm based on the given state. */
    fun reschedule(state: TimerState) {
        val at = TimerEngine.nextAlarmAt(state)
        if (at == null) {
            alarms.cancel(alarmIntent())
        } else {
            val exact = canRingExactly() && try {
                alarms.setAlarmClock(AlarmManager.AlarmClockInfo(at, openApp()), alarmIntent())
                true
            } catch (e: SecurityException) {
                Log.w(TAG, "setAlarmClock refused", e)
                false
            }
            // Without the exact-alarm grant the alert may be a few minutes late, which still beats a crash.
            if (!exact) alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, alarmIntent())
        }
    }

    /** Finish anything that is due, notify, and re-arm. Safe to call from the UI or the receiver. */
    suspend fun handleDue() {
        val events = ArrayList<TimerEvent>(2)
        store.update { s ->
            val (next, e) = TimerEngine.finishDue(s, System.currentTimeMillis())
            events += e
            next
        }
        events.forEach(::notify)
        reschedule(store.data.first())
    }

    private fun notify(event: TimerEvent) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        val (title, text) = when (event) {
            TimerEvent.CountdownDone -> "Timer finished" to "Your countdown is complete."
            is TimerEvent.PomodoroPhaseDone -> when (event.finished) {
                PomoPhase.FOCUS -> "Focus session complete" to
                    "Take a ${event.nextMs / 60_000} minute ${if (event.next == PomoPhase.LONG_BREAK) "long " else ""}break."
                else -> "Break over" to "Ready for the next ${event.nextMs / 60_000} minute focus session?"
            }
        }
        val n = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle(title)
            .setContentText(text)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(openApp())
            .build()
        notifications.notify(NOTIFICATION_ID, n)
    }

    companion object {
        private const val TAG = "TimerScheduler"
        const val CHANNEL = "timers"
        private const val NOTIFICATION_ID = 42
    }
}

class TimerAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        val app = context.applicationContext as SteadfastApp
        app.appScope.launch(Dispatchers.IO) {
            try { app.timerScheduler.handleDue() } finally { pending.finish() }
        }
    }
}
