package app.steadfast.launcher.data

import android.content.Context
import android.os.SystemClock
import android.provider.Settings as SysSettings
import app.steadfast.launcher.model.Stamp

/** The three clocks the waits are measured with (see [CoolingOffPolicy.elapsedSince]). */
object Clocks {
    fun stamp(context: Context): Stamp {
        val boot = SysSettings.Global.getInt(context.contentResolver, SysSettings.Global.BOOT_COUNT, -1)
        return Stamp(System.currentTimeMillis(), SystemClock.elapsedRealtime(), boot)
    }
}
