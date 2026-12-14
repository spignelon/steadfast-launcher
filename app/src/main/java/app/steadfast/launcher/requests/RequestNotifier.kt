package app.steadfast.launcher.requests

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
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import app.steadfast.launcher.MainActivity
import app.steadfast.launcher.SteadfastApp
import app.steadfast.launcher.data.Clocks
import app.steadfast.launcher.data.CoolingOffPolicy
import app.steadfast.launcher.data.CoolingOffPolicy.Outcome
import app.steadfast.launcher.data.SettingsStore
import app.steadfast.launcher.model.PendingApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Tells the person when the wait for an app is over, with Add and Decline buttons right in the notification. Nothing is ever added
 * without a tap. The same two choices are in Settings, so a missing notification permission only costs the heads-up.
 *
 * One system alarm is kept for the soonest request that is still waiting. Alarms don't survive a restart, so the app re-arms
 * it when it starts (it is the home app, so that is at boot) and whenever the list of requests changes.
 */
class RequestNotifier(private val context: Context, private val store: SettingsStore) {
    private val alarms = context.getSystemService(AlarmManager::class.java)
    private val notifications = context.getSystemService(NotificationManager::class.java)

    fun createChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            notifications.createNotificationChannel(
                NotificationChannel(CHANNEL, "Apps ready to add", NotificationManager.IMPORTANCE_DEFAULT).apply {
                    description = "Tells you when the wait for an app is over, so you can add it or decline it"
                },
            )
        }
    }

    /** Tells the person about every request whose wait just ended, then arms the alarm for the next one. */
    suspend fun handleDue() {
        val now = Clocks.stamp(context)
        var fresh = emptyList<PendingApp>()
        store.update { s ->
            fresh = CoolingOffPolicy.needNotice(s.pending, now)
            if (fresh.isEmpty()) s else s.copy(pending = CoolingOffPolicy.markNotified(s.pending, fresh.mapTo(HashSet()) { it.id }))
        }
        fresh.forEach { post(it, fullHome = false) }
        reschedule(store.data.first().pending)
    }

    /** Arms (or cancels) the alarm for the request that becomes ready first. */
    fun reschedule(list: List<PendingApp>) {
        val now = Clocks.stamp(context)
        val next = list.filter { !it.notified && !CoolingOffPolicy.isReady(it, now) }.minOfOrNull { CoolingOffPolicy.remainingMs(it, now) }
        if (next == null) { alarms.cancel(alarmIntent()); return }
        // A few minutes late is fine for this, so no exact-alarm permission is needed.
        alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, System.currentTimeMillis() + next + 1_000, alarmIntent())
    }

    suspend fun accept(id: String): Outcome {
        val now = Clocks.stamp(context)
        var outcome = Outcome.GONE
        var label = ""
        store.update { s ->
            label = s.pending.firstOrNull { it.id == id }?.app?.label.orEmpty()
            val (next, o) = CoolingOffPolicy.accept(s, id, now)
            outcome = o
            next
        }
        when (outcome) {
            Outcome.HOME_FULL -> store.data.first().pending.firstOrNull { it.id == id }?.let { post(it, fullHome = true) }
            else -> cancelNotification(id)
        }
        reschedule(store.data.first().pending)
        return outcome
    }

    suspend fun decline(id: String) {
        store.update { it.copy(pending = CoolingOffPolicy.cancel(it.pending, id)) }
        cancelNotification(id)
        reschedule(store.data.first().pending)
    }

    fun cancelNotification(id: String) = notifications.cancel(notificationId(id))

    private fun post(p: PendingApp, fullHome: Boolean) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        val title = if (fullHome) "Your home is full" else "${p.app.label} is ready to add"
        val text = if (fullHome) "Remove an app first, then add ${p.app.label} from Settings." else "Your wait is over. Add it, or decline."
        val b = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_menu_add)
            .setContentTitle(title)
            .setContentText(text)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setAutoCancel(false)
            .setOnlyAlertOnce(true)
            .setContentIntent(openApp())
        if (!fullHome) {
            b.addAction(0, "Add", action(p.id, ACTION_ACCEPT))
            b.addAction(0, "Decline", action(p.id, ACTION_DECLINE))
        }
        notifications.notify(notificationId(p.id), b.build())
    }

    private fun action(id: String, what: String): PendingIntent = PendingIntent.getBroadcast(
        context, notificationId(id) * 2 + if (what == ACTION_ACCEPT) 0 else 1,
        Intent(context, RequestActionReceiver::class.java).setAction(what).putExtra(EXTRA_ID, id),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun openApp(): PendingIntent = PendingIntent.getActivity(
        context, 0, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun alarmIntent(): PendingIntent = PendingIntent.getBroadcast(
        context, 2, Intent(context, RequestAlarmReceiver::class.java),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun notificationId(id: String): Int = 1000 + (id.hashCode() and 0x3fffffff) % 100_000

    companion object {
        const val CHANNEL = "ready_apps"
        const val ACTION_ACCEPT = "app.steadfast.launcher.REQUEST_ACCEPT"
        const val ACTION_DECLINE = "app.steadfast.launcher.REQUEST_DECLINE"
        const val EXTRA_ID = "id"
    }
}

/** The alarm for the next request that becomes ready. */
class RequestAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        val app = context.applicationContext as SteadfastApp
        app.appScope.launch(Dispatchers.IO) { try { app.requests.handleDue() } finally { pending.finish() } }
    }
}

/** The Add and Decline buttons of the notification. */
class RequestActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getStringExtra(RequestNotifier.EXTRA_ID) ?: return
        val pending = goAsync()
        val app = context.applicationContext as SteadfastApp
        app.appScope.launch(Dispatchers.IO) {
            try {
                when (intent.action) {
                    RequestNotifier.ACTION_ACCEPT -> app.requests.accept(id)
                    RequestNotifier.ACTION_DECLINE -> app.requests.decline(id)
                }
            } finally { pending.finish() }
        }
    }
}
