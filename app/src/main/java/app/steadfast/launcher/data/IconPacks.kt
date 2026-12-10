package app.steadfast.launcher.data

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Resources
import android.graphics.drawable.Drawable
import androidx.core.content.res.ResourcesCompat
import org.xmlpull.v1.XmlPullParser

/** Reads the `appfilter.xml` that ADW/Nova-style icon packs ship. Pure parsing, so it is unit tested. */
object AppFilter {
    /** Maps "package/class" to the drawable name the pack uses for that app. */
    fun parse(parser: XmlPullParser): Map<String, String> {
        val out = HashMap<String, String>()
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG && parser.name == "item") {
                val component = attr(parser, "component")
                val drawable = attr(parser, "drawable")
                if (component != null && drawable != null) {
                    normalize(component)?.let { out.putIfAbsent(it, drawable) }
                }
            }
            event = parser.next()
        }
        return out
    }

    private fun attr(p: XmlPullParser, name: String): String? {
        for (i in 0 until p.attributeCount) if (p.getAttributeName(i) == name) return p.getAttributeValue(i)
        return null
    }

    /** "ComponentInfo{com.a/com.a.Main}" becomes "com.a/com.a.Main". Returns null for anything else (calendar prefixes, etc). */
    fun normalize(raw: String): String? {
        val inner = raw.trim().removePrefix("ComponentInfo{").removeSuffix("}")
        val slash = inner.indexOf('/')
        if (slash <= 0 || slash == inner.lastIndex) return null
        val pkg = inner.substring(0, slash)
        val cls = inner.substring(slash + 1).let { if (it.startsWith(".")) pkg + it else it }
        return "$pkg/$cls"
    }
}

data class IconPackInfo(val pkg: String, val label: String)

/** One loaded icon pack. Apps the pack doesn't cover keep their own icon. */
class IconPack(val pkg: String, private val res: Resources, private val map: Map<String, String>) {
    val size: Int get() = map.size

    fun drawableFor(component: ComponentName): Drawable? {
        val name = map["${component.packageName}/${component.className}"] ?: return null
        val id = res.getIdentifier(name, "drawable", pkg).takeIf { it != 0 } ?: return null
        return runCatching { ResourcesCompat.getDrawable(res, id, null) }.getOrNull()
    }
}

object IconPacks {
    private val actions = listOf(
        "org.adw.launcher.THEMES",
        "com.novalauncher.THEME",
        "com.anddoes.launcher.THEME",
        "com.fede.launcher.THEME_ICONPACK",
        "com.gau.go.launcherex.theme",
    )

    fun installed(context: Context): List<IconPackInfo> {
        val pm = context.packageManager
        val found = LinkedHashMap<String, IconPackInfo>()
        for (action in actions) {
            val list = runCatching { pm.queryIntentActivities(Intent(action), PackageManager.GET_META_DATA) }.getOrDefault(emptyList())
            for (info in list) {
                val pkg = info.activityInfo.packageName
                found.getOrPut(pkg) { IconPackInfo(pkg, info.loadLabel(pm).toString().ifBlank { pkg }) }
            }
        }
        return found.values.sortedBy { it.label.lowercase() }
    }

    /** Loads [pkg]'s mapping, or null when it isn't installed or has no usable appfilter. */
    fun load(context: Context, pkg: String): IconPack? = runCatching {
        val res = context.packageManager.getResourcesForApplication(pkg)
        val xmlId = res.getIdentifier("appfilter", "xml", pkg)
        val map = if (xmlId != 0) {
            res.getXml(xmlId).use { AppFilter.parse(it) }
        } else {
            val factory = org.xmlpull.v1.XmlPullParserFactory.newInstance()
            val parser = factory.newPullParser()
            res.assets.open("appfilter.xml").use { stream ->
                parser.setInput(stream, null)
                AppFilter.parse(parser)
            }
        }
        if (map.isEmpty()) null else IconPack(pkg, res, map)
    }.getOrNull()
}
