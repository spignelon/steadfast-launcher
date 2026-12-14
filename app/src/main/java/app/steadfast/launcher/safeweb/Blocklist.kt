package app.steadfast.launcher.safeweb

import android.content.Context
import app.steadfast.launcher.safeweb.dns.DomainFilter
import app.steadfast.launcher.safeweb.dns.HostsParser
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL

/**
 * The adult-site list. It is not part of the app: it is downloaded when the filter is set up (from the open StevenBlack project on
 * GitHub), turned into a compact hashed list on the phone, and refreshed about once a week while the filter is on. A failed refresh
 * keeps the list that is already there.
 *
 * Only the Safe web filter on this phone needs it. With the Private DNS method the provider does the blocking.
 */
object Blocklist {
    class Source(val name: String, val url: String, val minNames: Int)

    val SOURCES: List<Source> = listOf(
        Source("StevenBlack/hosts (adult sites)", "https://raw.githubusercontent.com/StevenBlack/hosts/master/alternates/porn-only/hosts", minNames = 20_000),
    )

    /** Hosts the lists may be fetched from. Everything is https. */
    private val ALLOWED_HOSTS = setOf("raw.githubusercontent.com")

    const val STALE_MS = 7L * 24 * 60 * 60 * 1000
    private const val RETRY_MS = 6L * 60 * 60 * 1000
    private const val QUICK_RETRY_MS = 30_000L
    private const val MAX_BYTES = 40L * 1024 * 1024
    private const val MIN_KEEP_FRACTION = 0.5

    private val _current = MutableStateFlow<DomainFilter?>(null)
    /** The list in use, or null when there is none yet. The filter follows this, so a refresh takes effect at once. */
    val current: StateFlow<DomainFilter?> = _current

    @Volatile private var lastAttempt = 0L
    private val lock = Any()

    fun file(context: Context) = File(context.filesDir, "safeweb/list.bin")

    /** Reads the stored list. A damaged file is deleted, so it is downloaded again. */
    fun load(context: Context): DomainFilter? = load(file(context))

    internal fun load(f: File): DomainFilter? {
        _current.value?.let { return it }
        if (!f.isFile) return null
        return try { f.inputStream().use { DomainFilter.read(it) }.also { _current.value = it } } catch (e: Exception) { f.delete(); null }
    }

    /** True when there is no list, or it is older than a week. */
    fun needsRefresh(context: Context, now: Long = System.currentTimeMillis()): Boolean = needsRefresh(file(context), now)

    internal fun needsRefresh(f: File, now: Long = System.currentTimeMillis()): Boolean = !f.isFile || now - f.lastModified() > STALE_MS

    /** Forgets the list in memory (tests). */
    internal fun resetForTests() { _current.value = null; lastAttempt = 0L }

    /** Whether it is worth trying again now (a failed try is not repeated for hours, or for half a minute when there is no list at all). */
    fun mayTry(hasList: Boolean, sinceLastAttemptMs: Long): Boolean = sinceLastAttemptMs > if (hasList) RETRY_MS else QUICK_RETRY_MS

    sealed interface Result {
        data class Updated(val names: Int) : Result
        data class Failed(val reason: String) : Result
    }

    /** True when a usable list is in place afterwards: the stored one, or a fresh download. Blocks, so call it off the main thread. */
    fun ensure(context: Context, force: Boolean = false): Boolean {
        val have = load(context) != null
        if (have && !force && !needsRefresh(context)) return true
        val since = System.currentTimeMillis() - lastAttempt
        if (!force && !mayTry(have, since)) return have
        refresh(context)
        return load(context) != null
    }

    /** Downloads, checks and stores the list. On any problem the list already in place is left as it is. */
    fun refresh(context: Context): Result = refresh(file(context), ::open)

    internal fun refresh(f: File, fetch: (String) -> InputStream): Result = synchronized(lock) {
        lastAttempt = System.currentTimeMillis()
        try {
            val names = HashSet<String>()
            for (s in SOURCES) {
                val got = fetch(s.url).use { HostsParser.parse(it.bufferedReader(Charsets.UTF_8)) }
                if (got.size < s.minNames) return Result.Failed("${s.name}: only ${got.size} names, expected at least ${s.minNames}")
                names += got
            }
            val hashes = HostsParser.hashes(names)
            val old = _current.value?.size ?: 0
            if (old > 0 && hashes.size < old * MIN_KEEP_FRACTION) return Result.Failed("new list is less than half the size of the current one")
            f.parentFile?.mkdirs()
            val tmp = File(f.parentFile, "list.tmp")
            tmp.outputStream().use { HostsParser.write(hashes, it) }
            val read = tmp.inputStream().use { DomainFilter.read(it) } // proves it can be read back
            if (!tmp.renameTo(f)) { f.delete(); if (!tmp.renameTo(f)) return Result.Failed("couldn't save the list") }
            _current.value = read
            Result.Updated(read.size)
        } catch (e: Exception) {
            Result.Failed(e.message ?: e.javaClass.simpleName)
        }
    }

    internal fun checkUrl(url: String): URL {
        val u = URL(url)
        require(u.protocol == "https" && u.host in ALLOWED_HOSTS) { "refusing to download from $url" }
        return u
    }

    private fun open(url: String): InputStream {
        val c = checkUrl(url).openConnection() as HttpURLConnection
        c.connectTimeout = 15_000
        c.readTimeout = 30_000
        c.instanceFollowRedirects = true
        c.setRequestProperty("Accept-Encoding", "identity")
        c.setRequestProperty("User-Agent", "Steadfast-Launcher")
        if (c.responseCode != 200) { c.disconnect(); throw IOException("HTTP ${c.responseCode}") }
        // Redirects are followed by the platform for the same protocol; make sure we still ended up on an allowed host.
        require(c.url.protocol == "https" && c.url.host in ALLOWED_HOSTS) { "redirected somewhere unexpected" }
        if (c.contentLengthLong > MAX_BYTES) { c.disconnect(); throw IOException("list is far larger than expected") }
        return LimitedInputStream(c.inputStream, MAX_BYTES)
    }

    /** Stops after [limit] bytes, so a bad server can't fill the phone. */
    internal class LimitedInputStream(private val inner: InputStream, private var left: Long) : InputStream() {
        override fun read(): Int { if (left <= 0) throw IOException("too large"); val b = inner.read(); if (b >= 0) left--; return b }
        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (left <= 0) throw IOException("too large")
            val n = inner.read(b, off, minOf(len.toLong(), left).toInt()); if (n > 0) left -= n; return n
        }
        override fun close() = inner.close()
    }
}
