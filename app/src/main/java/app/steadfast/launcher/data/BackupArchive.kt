package app.steadfast.launcher.data

import app.steadfast.launcher.data.themes.ThemeSpec
import app.steadfast.launcher.data.themes.ThemeZip
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * The backup .zip: `backup.json` (see [Backup]), the chosen background picture and imported font under `files/`, and every
 * imported theme under `themes/<id>/`. Pure JVM so it is unit tested. Reading trusts nothing: only those names are
 * accepted, paths are checked against zip-slip, and sizes and counts are capped.
 */
object BackupArchive {
    const val JSON = "backup.json"
    const val IMAGE = "files/background.jpg"
    const val FONT = "files/custom_font.ttf"
    const val MAX_ENTRIES = 8_000
    const val MAX_THEMES = 60
    const val MAX_TOTAL = 700L * 1024 * 1024
    const val MAX_FILE = ThemeZip.MAX_FILE

    /** What was unpacked from a backup zip, as files in the folder it was read into. */
    class Contents(val json: String, val image: File?, val font: File?, val themes: List<File>)

    class Invalid(message: String) : IOException(message)

    /** True when [head], the first bytes of a file, are those of a zip. Anything else is read as the older JSON backup. */
    fun isZip(head: ByteArray): Boolean =
        head.size >= 4 && head[0] == 'P'.code.toByte() && head[1] == 'K'.code.toByte() && head[2] == 3.toByte() && head[3] == 4.toByte()

    /** Writes the zip. [themes] are installed theme folders, each named after its theme id. */
    fun write(out: OutputStream, json: String, image: File?, font: File?, themes: List<File>) {
        ZipOutputStream(out.buffered()).use { zip ->
            fun entry(name: String, write: () -> Unit) {
                zip.putNextEntry(ZipEntry(name))
                write()
                zip.closeEntry()
            }
            fun file(name: String, f: File) = entry(name) { f.inputStream().use { it.copyTo(zip) } }
            entry(JSON) { zip.write(json.toByteArray()) }
            image?.takeIf { it.isFile }?.let { file(IMAGE, it) }
            font?.takeIf { it.isFile }?.let { file(FONT, it) }
            for (theme in themes.filter { it.isDirectory && ThemeSpec.ID.matches(it.name) }) {
                theme.walkTopDown().onEnter { !it.name.startsWith(".") }
                    .filter { it.isFile && !it.name.startsWith(".") && it.extension.lowercase() in ThemeZip.ALLOWED }
                    .forEach { file("themes/${theme.name}/${it.relativeTo(theme).invariantSeparatorsPath}", it) }
            }
        }
    }

    /** Unpacks [input] into the empty folder [dest]. Throws [Invalid], with a message for the person, when the zip isn't a safe backup. */
    fun read(input: InputStream, dest: File): Contents {
        dest.mkdirs()
        val root = dest.canonicalFile
        var entries = 0
        var total = 0L
        val themes = LinkedHashSet<String>()
        try {
            ZipInputStream(input.buffered()).use { zip ->
                while (true) {
                    val e = zip.nextEntry ?: break
                    if (e.isDirectory) continue
                    val name = e.name
                    val parts = name.split('/')
                    if (name.startsWith("/") || '\\' in name || parts.any { it.isEmpty() || it == ".." || it.startsWith(".") }) {
                        throw Invalid("That backup has an unsafe file path and was not opened.")
                    }
                    val inTheme = parts.size >= 3 && parts[0] == "themes" && ThemeSpec.ID.matches(parts[1]) &&
                        parts.last().substringAfterLast('.', "").lowercase() in ThemeZip.ALLOWED
                    // Anything a newer version might add is skipped, not unpacked.
                    if (name != JSON && name != IMAGE && name != FONT && !inTheme) continue
                    if (++entries > MAX_ENTRIES) throw Invalid("That backup has too many files.")
                    if (inTheme) {
                        themes += parts[1]
                        if (themes.size > MAX_THEMES) throw Invalid("That backup has too many themes.")
                    }
                    val out = File(root, name).canonicalFile
                    if (!out.path.startsWith(root.path + File.separator)) throw Invalid("That backup has an unsafe file path and was not opened.")
                    out.parentFile?.mkdirs()
                    val limit = if (name == JSON) BackupCodec.MAX_BYTES.toLong() else MAX_FILE
                    var size = 0L
                    out.outputStream().use { o ->
                        val buf = ByteArray(16 * 1024)
                        while (true) {
                            val n = zip.read(buf)
                            if (n < 0) break
                            size += n
                            total += n
                            if (size > limit || total > MAX_TOTAL) throw Invalid("That backup is too large.")
                            o.write(buf, 0, n)
                        }
                    }
                }
            }
        } catch (e: Invalid) {
            throw e
        } catch (e: IOException) {
            throw Invalid("That backup file couldn't be read. It may be damaged, or the phone is out of space.")
        }
        val json = File(root, JSON).takeIf { it.isFile } ?: throw Invalid("That zip isn't a Steadfast backup.")
        return Contents(
            json = json.readText(),
            image = File(root, IMAGE).takeIf { it.isFile },
            font = File(root, FONT).takeIf { it.isFile },
            themes = themes.map { File(root, "themes/$it") },
        )
    }
}
