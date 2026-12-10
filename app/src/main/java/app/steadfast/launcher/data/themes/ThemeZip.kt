package app.steadfast.launcher.data.themes

import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.zip.ZipInputStream

/** Why a theme .zip was refused. [message] is written for the person importing it. */
class ThemeException(message: String) : IOException(message)

/**
 * Safe unpacking and checking of a theme zip. Pure JVM so it can be unit-tested. Nothing is trusted: paths
 * are checked against zip-slip, sizes and counts are capped, and only picture, font and text files are kept.
 */
object ThemeZip {
    const val MAX_ENTRIES = 400
    const val MAX_TOTAL = 80L * 1024 * 1024
    const val MAX_FILE = 25L * 1024 * 1024
    const val MAX_JSON = 256L * 1024
    val ALLOWED = setOf("json", "png", "jpg", "jpeg", "webp", "ttf", "otf", "txt", "md")
    val FONT = setOf("ttf", "otf")

    /** Unpacks [input] into the empty folder [dest] and returns the folder that holds theme.json. */
    fun extract(input: InputStream, dest: File): File {
        dest.mkdirs()
        val root = dest.canonicalFile
        var entries = 0
        var total = 0L
        try {
            ZipInputStream(input.buffered()).use { zip ->
                while (true) {
                    val e = zip.nextEntry ?: break
                    val name = e.name.replace('\\', '/').trimStart('/')
                    if (name.isEmpty()) continue
                    val parts = name.split('/').filter { it.isNotEmpty() }
                    if (parts.any { it == ".." }) throw ThemeException("That zip has an unsafe path ($name) and was not opened.")
                    // Folders, macOS leftovers and hidden files are skipped quietly.
                    if (e.isDirectory || parts.first() == "__MACOSX" || parts.last().startsWith(".")) continue
                    if (++entries > MAX_ENTRIES) throw ThemeException("That zip has too many files (the limit is $MAX_ENTRIES).")
                    val ext = parts.last().substringAfterLast('.', "").lowercase()
                    if (ext !in ALLOWED) throw ThemeException("\"${parts.last()}\" isn't allowed in a theme. Themes can hold pictures, fonts, text and theme.json only.")
                    val out = File(root, parts.joinToString("/")).canonicalFile
                    if (!out.path.startsWith(root.path + File.separator)) throw ThemeException("That zip has an unsafe path ($name) and was not opened.")
                    out.parentFile?.mkdirs()
                    var size = 0L
                    out.outputStream().use { o ->
                        val buf = ByteArray(16 * 1024)
                        while (true) {
                            val n = zip.read(buf)
                            if (n < 0) break
                            size += n
                            total += n
                            if (size > MAX_FILE) throw ThemeException("\"${parts.last()}\" is too big (the limit is ${MAX_FILE / 1024 / 1024} MB per file).")
                            if (total > MAX_TOTAL) throw ThemeException("That theme is too big (the limit is ${MAX_TOTAL / 1024 / 1024} MB in all).")
                            o.write(buf, 0, n)
                        }
                    }
                }
            }
        } catch (e: ThemeException) {
            throw e
        } catch (e: IOException) {
            throw ThemeException("That file isn't a readable .zip.")
        }
        if (entries == 0) throw ThemeException("That zip is empty or isn't a .zip file.")
        return findRoot(root)
    }

    /** theme.json may sit at the top of the zip or inside one wrapping folder (what most zip tools make). */
    private fun findRoot(root: File): File {
        if (File(root, "theme.json").isFile) return root
        val dirs = root.listFiles { f -> f.isDirectory }.orEmpty()
        val only = dirs.singleOrNull { File(it, "theme.json").isFile }
        return only ?: throw ThemeException("That zip has no theme.json at its top level.")
    }

    /**
     * Reads and checks theme.json in [dir]. [checkFont] and [checkImage] are supplied by the app (they need
     * Android); they return null when the file is fine or a short complaint otherwise.
     */
    fun validate(
        dir: File,
        checkFont: (File) -> Boolean = { true },
        checkImage: (File) -> Boolean = { true },
    ): ThemeSpec {
        val file = File(dir, "theme.json")
        if (!file.isFile) throw ThemeException("That zip has no theme.json at its top level.")
        if (file.length() > MAX_JSON) throw ThemeException("theme.json is too big.")
        val spec = try { ThemeSpec.parse(file.readText()) } catch (e: Exception) {
            throw ThemeException("theme.json couldn't be read: ${e.message?.lineSequence()?.firstOrNull()?.take(120) ?: "invalid JSON"}")
        }
        if (spec.format > ThemeSpec.FORMAT) throw ThemeException("This theme was made for a newer version of Steadfast. Update the app to use it.")
        if (!ThemeSpec.ID.matches(spec.id)) throw ThemeException("theme.json needs an \"id\" of lower-case letters, numbers and dashes (up to 40).")
        if (spec.name.isBlank() || spec.name.length > 40) throw ThemeException("theme.json needs a \"name\" of up to 40 characters.")
        val root = dir.canonicalFile
        for (path in spec.referencedFiles().distinct()) {
            val f = File(root, path).canonicalFile
            if (!f.path.startsWith(root.path + File.separator)) throw ThemeException("theme.json points outside the theme ($path).")
            if (!f.isFile) throw ThemeException("theme.json mentions \"$path\" but it isn't in the zip.")
            val ext = f.extension.lowercase()
            if (ext in FONT) { if (!checkFont(f)) throw ThemeException("\"$path\" isn't a font Android can read.") }
            else if (ext in setOf("png", "jpg", "jpeg", "webp")) { if (!checkImage(f)) throw ThemeException("\"$path\" isn't a picture Android can read.") }
            else throw ThemeException("\"$path\" isn't a picture or font file.")
        }
        return spec
    }
}
