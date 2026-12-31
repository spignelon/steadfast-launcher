package app.steadfast.launcher.guard

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.provider.MediaStore

/**
 * The phone's own camera. It stays open in bedtime, in the morning lock and with the app guard on, however it is opened
 * (the lock screen, the power button, a swipe): taking a picture isn't a feed. Only camera apps that came with the phone
 * count, so installing an app that also calls itself a camera doesn't let it through.
 */
object Cameras {
    fun packages(context: Context): Set<String> {
        val pm = context.packageManager
        val out = LinkedHashSet<String>()
        for (action in listOf(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA, MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA_SECURE)) {
            val intent = Intent(action)
            // The default one first, so it is the one a swipe opens.
            runCatching { pm.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.applicationInfo }.getOrNull()
                ?.takeIf { it.isSystem() }?.let { out += it.packageName }
            runCatching { pm.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY) }.getOrDefault(emptyList())
                .forEach { r -> r.activityInfo.applicationInfo.takeIf { it.isSystem() }?.let { out += it.packageName } }
        }
        out.remove("android")
        return out
    }

    private fun ApplicationInfo.isSystem() = flags and ApplicationInfo.FLAG_SYSTEM != 0
}
