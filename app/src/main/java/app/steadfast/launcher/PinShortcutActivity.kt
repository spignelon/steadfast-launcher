package app.steadfast.launcher

import android.content.pm.LauncherApps
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import app.steadfast.launcher.model.ThemeSettings
import app.steadfast.launcher.ui.components.PillButton
import app.steadfast.launcher.ui.components.blockTouchesBelow
import app.steadfast.launcher.ui.components.solid
import app.steadfast.launcher.ui.theme.LocalLook
import app.steadfast.launcher.ui.theme.LocalPalette
import app.steadfast.launcher.ui.theme.SteadfastTheme

/**
 * A browser asked the home app to take a pinned shortcut (a web app installed from Brave, Chrome's "Add to Home screen"…).
 *
 * Accepting only puts it in the list of apps you can choose from. Getting it onto the home screen still goes through the
 * usual wait, so this is not a way around that rule. Only shortcuts are accepted: widgets are refused.
 */
class PinShortcutActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val launcherApps = getSystemService(LauncherApps::class.java)
        val request = runCatching { launcherApps.getPinItemRequest(intent) }.getOrNull()
        val info = request?.takeIf { it.requestType == LauncherApps.PinItemRequest.REQUEST_TYPE_SHORTCUT && it.isValid }?.shortcutInfo
        if (request == null || info == null) {
            finish()
            return
        }

        val label = (info.shortLabel ?: info.longLabel)?.toString().orEmpty().ifBlank { "this shortcut" }
        val source = runCatching { packageManager.getApplicationLabel(packageManager.getApplicationInfo(info.`package`, 0)).toString() }.getOrNull()
        val icon: ImageBitmap? = runCatching {
            launcherApps.getShortcutIconDrawable(info, resources.displayMetrics.densityDpi)?.toBitmap(160, 160)?.asImageBitmap()
        }.getOrNull()
        val app = application as SteadfastApp

        fun accept() {
            // accept() only works while Steadfast is the home app; say so instead of failing silently.
            val ok = runCatching { request.accept() }.getOrDefault(false)
            if (ok) app.apps.scheduleRefresh(immediate = true)
            Toast.makeText(
                this,
                if (ok) "Added to your app list. Choosing it for home still has to wait before it can be added." else "Couldn't add it. Steadfast has to be your home app.",
                Toast.LENGTH_LONG,
            ).show()
            finish()
        }

        setContent {
            val settings by app.settings.data.collectAsState(null)
            SteadfastTheme(settings?.theme ?: ThemeSettings()) {
                val p = LocalPalette.current
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.55f))
                        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { finish() },
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        Modifier
                            .padding(28.dp)
                            .fillMaxWidth()
                            .clip(LocalLook.current.shape(24.dp))
                            .background(p.solid)
                            .blockTouchesBelow()
                            .padding(24.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (icon != null) {
                                Image(icon, null, Modifier.size(48.dp).clip(LocalLook.current.shape(12.dp)))
                                Spacer(Modifier.size(16.dp))
                            }
                            Column {
                                Text("Add to your app list?", color = p.textDim, fontSize = 13.sp)
                                Text(label, color = p.text, fontSize = 22.sp, fontWeight = FontWeight.Medium, maxLines = 2)
                                if (source != null) Text("Shortcut from $source", color = p.textDim, fontSize = 13.sp)
                            }
                        }
                        Text(
                            "It will show up in Choose your apps. Putting it on your home screen still has to wait (2 days or more) before you can add it.",
                            color = p.textDim, fontSize = 14.sp, lineHeight = 21.sp, modifier = Modifier.padding(top = 16.dp),
                        )
                        Spacer(Modifier.height(20.dp))
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            PillButton("Cancel", { finish() }, filled = false, modifier = Modifier.weight(1f))
                            PillButton("Add", { accept() }, modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}
