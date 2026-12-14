package app.steadfast.launcher.debug

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import app.steadfast.launcher.model.SafeWebLevel
import app.steadfast.launcher.safeweb.SafeWebController

/** Debug builds only (see src/debug): `adb shell am broadcast -n <pkg>/app.steadfast.launcher.debug.DebugSafeWebReceiver -a app.steadfast.launcher.debug.SAFEWEB_START --es level FAMILY` (also _STOP and _RELEASE). */
class DebugSafeWebReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            "app.steadfast.launcher.debug.SAFEWEB_START" ->
                SafeWebController.start(context, setup = true, level = intent.getStringExtra("level")?.let { runCatching { SafeWebLevel.valueOf(it) }.getOrNull() })
            "app.steadfast.launcher.debug.SAFEWEB_STOP" -> SafeWebController.stop(context)
            // A developer's way out of Strict on an emulator, without waiting 7 days.
            "app.steadfast.launcher.debug.SAFEWEB_RELEASE" -> app.steadfast.launcher.safeweb.SafeWebStrict.release(context)
        }
    }
}
