package app.steadfast.launcher.data.themes

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** The places a person can swap a picture of an imported theme from their own gallery. */
enum class ThemePicture(val role: String, val label: String, val png: Boolean) {
    WALLPAPER("wallpaper", "Wallpaper", false),
    PAGES("pages", "Settings background", false),
    LOGO("logo", "Logo", true),
    PAUSE("pause", "Pause picture", true),
}

/**
 * Imported themes live in app storage (filesDir/themes/<id>/). Nothing is shared with other apps and no
 * storage permission is used: the .zip is read through the system file picker.
 */
object ThemeStore {
    private fun root(context: Context) = File(context.filesDir, "themes")
    fun dir(context: Context, id: String) = File(root(context), id)

    private val specs = HashMap<String, Pair<Long, ThemeSpec>>()

    /** The parsed theme.json of an installed theme, or null if it isn't installed or is broken. Cached by file time. */
    @Synchronized
    fun spec(context: Context, id: String): ThemeSpec? {
        if (!ThemeSpec.ID.matches(id)) return null
        val f = File(dir(context, id), "theme.json")
        if (!f.isFile) { specs.remove(id); return null }
        val stamp = f.lastModified() + f.length()
        specs[id]?.let { if (it.first == stamp) return it.second }
        val spec = runCatching { ThemeSpec.parse(f.readText()) }.getOrNull()?.takeIf { it.id == id } ?: return null
        specs[id] = stamp to spec
        return spec
    }

    fun list(context: Context): List<ThemeSpec> =
        root(context).listFiles { f -> f.isDirectory && !f.name.startsWith(".") }.orEmpty()
            .mapNotNull { spec(context, it.name) }.sortedBy { it.name.lowercase() }

    /** The folders of all installed themes, for a backup. */
    fun folders(context: Context): List<File> = list(context).map { dir(context, it.id) }

    /**
     * Installs a theme folder taken out of a backup, with the pictures the person had swapped in it. It is checked like an
     * imported zip. Returns false when it isn't a usable theme. Blocking: call from a background thread.
     */
    fun restore(context: Context, from: File): Boolean = runCatching {
        val spec = ThemeZip.validate(from, checkFont = { FontCheck.usable(it) }, checkImage = { imageOk(it) })
        require(spec.id == from.name)
        require(File(from, "user").listFiles().orEmpty().all { imageOk(it) })
        install(context, from, spec.id, keepUserPictures = false)
        synchronized(this) { specs.remove(spec.id) }
    }.isSuccess

    /** Reads, checks and installs the zip at [uri]. Blocking: call from a background thread. */
    fun import(context: Context, uri: Uri): ThemeSpec {
        val work = File(context.cacheDir, "theme-import-${System.nanoTime()}")
        try {
            val input = context.contentResolver.openInputStream(uri) ?: throw ThemeException("That file couldn't be opened.")
            val top = input.use { ThemeZip.extract(it, work) }
            val spec = ThemeZip.validate(top, checkFont = { FontCheck.usable(it) }, checkImage = { imageOk(it) })
            install(context, top, spec.id)
            synchronized(this) { specs.remove(spec.id) }
            return spec
        } finally {
            work.deleteRecursively()
        }
    }

    private fun install(context: Context, from: File, id: String, keepUserPictures: Boolean = true) {
        val themes = root(context).also { it.mkdirs() }
        val staging = File(themes, ".new-$id").also { it.deleteRecursively() }
        from.copyRecursively(staging, overwrite = true)
        val target = dir(context, id)
        // A re-import updates the theme but keeps the pictures the person picked themselves.
        if (keepUserPictures) File(target, "user").takeIf { it.isDirectory }?.renameTo(File(staging, "user"))
        target.deleteRecursively()
        if (!staging.renameTo(target)) {
            staging.deleteRecursively()
            throw ThemeException("The theme couldn't be saved.")
        }
    }

    fun remove(context: Context, id: String) {
        if (!ThemeSpec.ID.matches(id)) return
        dir(context, id).deleteRecursively()
        synchronized(this) { specs.remove(id) }
    }

    /** A picture Android can read and that isn't absurdly large. */
    fun imageOk(f: File): Boolean {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(f.path, o)
        return o.outWidth > 0 && o.outHeight > 0 && o.outWidth.toLong() * o.outHeight < 40_000_000L
    }

    // ---- the person's own pictures ----

    private fun userDir(context: Context, id: String) = File(dir(context, id), "user")
    private fun userFile(context: Context, id: String, role: String): File? =
        listOf("png", "jpg").map { File(userDir(context, id), "$role.$it") }.firstOrNull { it.isFile }

    fun hasUserPicture(context: Context, id: String): Boolean = userDir(context, id).listFiles().orEmpty().isNotEmpty()

    fun setUserPicture(context: Context, id: String, slot: ThemePicture, uri: Uri): Boolean = runCatching {
        val bmp: Bitmap = if (Build.VERSION.SDK_INT >= 28) {
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
                val longest = maxOf(info.size.width, info.size.height)
                if (longest > MAX_EDGE) decoder.setTargetSampleSize((longest / MAX_EDGE) + 1)
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
        } else {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            val opts = BitmapFactory.Options().apply { inSampleSize = (maxOf(bounds.outWidth, bounds.outHeight) / MAX_EDGE) + 1 }
            context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) } ?: return false
        }
        val dir = userDir(context, id).also { it.mkdirs() }
        File(dir, "${slot.role}.png").delete()
        File(dir, "${slot.role}.jpg").delete()
        val out = File(dir, "${slot.role}.${if (slot.png) "png" else "jpg"}")
        out.outputStream().use { bmp.compress(if (slot.png) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG, 90, it) }
        true
    }.getOrDefault(false)

    fun clearUserPictures(context: Context, id: String) { userDir(context, id).deleteRecursively() }

    // ---- loading pictures for drawing ----

    private const val MAX_EDGE = 2400

    private fun decode(f: File): ImageBitmap? = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(f.path, bounds)
        val longest = maxOf(bounds.outWidth, bounds.outHeight)
        var sample = 1
        while (longest / (sample * 2) >= MAX_EDGE) sample *= 2
        BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = sample })?.asImageBitmap()
    }.getOrNull()

    /**
     * Every picture the theme uses, keyed by role ("wallpaper", "pages", "logo", "pause", "pausebg", "particle",
     * "panel", "panel-active", "button", "button-active", "icon:<name>"). A picture the person chose wins over the zip's.
     */
    suspend fun loadImages(context: Context, spec: ThemeSpec): Map<String, ImageBitmap> = withContext(Dispatchers.IO) {
        val base = dir(context, spec.id)
        val out = HashMap<String, ImageBitmap>()
        fun load(role: String, path: String?, userRole: String? = null) {
            val file = (userRole?.let { userFile(context, spec.id, it) }) ?: path?.let { File(base, it) }?.takeIf { it.isFile } ?: return
            decode(file)?.let { out[role] = it }
        }
        load("wallpaper", spec.background.image, "wallpaper")
        load("pages", spec.background.pagesImage, "pages")
        load("logo", spec.logo.image, "logo")
        load("pause", spec.pause.image, "pause")
        load("pausebg", spec.pause.background)
        load("particle", spec.effects.particles?.image)
        load("panel", spec.panel.image)
        load("panel-active", spec.panel.imageActive)
        load("button", spec.button.image)
        load("button-active", spec.button.imageActive)
        spec.icons.forEach { (name, path) -> load("icon:$name", path) }
        // Behind settings pages the picture is softened: shrinking it and stretching it back looks like a blur and is nearly free.
        (out["pages"] ?: out["wallpaper"])?.let { src ->
            val b = spec.background.pagesBlur.coerceIn(0f, 1f)
            out["pagesbg"] = if (b < 0.05f) src else runCatching {
                val edge = (1400f - 1300f * b).toInt().coerceAtLeast(80)
                val k = edge.toFloat() / maxOf(src.width, src.height)
                android.graphics.Bitmap.createScaledBitmap(src.asAndroidBitmap(), (src.width * k).toInt().coerceAtLeast(2), (src.height * k).toInt().coerceAtLeast(2), true).asImageBitmap()
            }.getOrDefault(src)
        }
        out
    }

    fun fontFile(context: Context, spec: ThemeSpec, path: String?): File? =
        path?.let { File(dir(context, spec.id), it) }?.takeIf { it.isFile }
}

/** Font checks shared with the importer. */
internal object FontCheck {
    fun usable(file: File): Boolean = runCatching { Typeface.createFromFile(file) != null && file.length() in 1..12_000_000 }.getOrDefault(false)
}
