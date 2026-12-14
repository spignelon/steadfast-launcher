package app.steadfast.launcher.safeweb.dns

import java.io.BufferedReader
import java.io.DataOutputStream
import java.io.OutputStream

/**
 * Turns a "hosts"-format list (`0.0.0.0 example.com`, as published by StevenBlack and others) into the compact hashed list that
 * [DomainFilter] searches. Pure and tolerant: a line that isn't a plain host name is skipped, never an error.
 */
object HostsParser {
    /** Shared platforms that no adult list may take down as a whole. Individual subdomains stay blockable. */
    val NEVER_BLOCK_WHOLE: Set<String> = setOf(
        "blogspot.com", "wordpress.com", "tumblr.com", "github.io", "githubusercontent.com", "google.com", "youtube.com",
        "reddit.com", "twitter.com", "x.com", "facebook.com", "instagram.com", "wikipedia.org", "amazonaws.com", "cloudfront.net",
        "bing.com", "yahoo.com", "microsoft.com", "apple.com", "cloudflare.com", "netlify.app", "vercel.app", "weebly.com",
        "wixsite.com", "medium.com", "pinterest.com", "telegram.org", "t.me", "discord.com", "twitch.tv", "bit.ly",
        "github.com", "gitlab.com", "amazon.com", "whatsapp.com", "linkedin.com", "dropbox.com", "steadfast.ujjawalsaini.com",
    )

    private val LOCAL = setOf("localhost", "localhost.localdomain", "local", "broadcasthost", "0.0.0.0", "ip6-localhost", "ip6-loopback")
    private val SINKS = setOf("0.0.0.0", "127.0.0.1", "::1", "::")
    private val HOST = Regex("[a-z0-9]([a-z0-9_-]*[a-z0-9])?(\\.[a-z0-9]([a-z0-9_-]*[a-z0-9])?)+")

    /** Host names in [reader], lowercase, at most [maxNames] of them (a list larger than that is refused by the caller). */
    fun parse(reader: BufferedReader, maxNames: Int = 3_000_000): Set<String> {
        val names = HashSet<String>()
        while (true) {
            var line = reader.readLine() ?: break
            val hash = line.indexOf('#')
            if (hash >= 0) line = line.substring(0, hash)
            line = line.trim()
            if (line.isEmpty()) continue
            val parts = line.split(' ', '\t').filter { it.isNotEmpty() }
            if (parts.size < 2 || parts[0] !in SINKS) continue
            for (i in 1 until parts.size) {
                val host = parts[i].trim('.').lowercase(java.util.Locale.ROOT)
                if (host.length > 253 || host in LOCAL || !HOST.matches(host)) continue
                names.add(host)
                require(names.size <= maxNames) { "list is far larger than expected" }
            }
        }
        return names
    }

    /**
     * The sorted, de-duplicated hashes to store. Shared platforms are left out, and a name is dropped when one of its parents
     * (never the bare top level) is listed, since the parent already blocks it.
     */
    fun hashes(names: Set<String>): LongArray {
        val kept = names.filter { it !in NEVER_BLOCK_WHOLE }.toHashSet()
        val out = HashSet<Long>(kept.size)
        for (n in kept) {
            var covered = false
            var dot = n.indexOf('.')
            // parents: "b.example.com" -> "example.com" (the last label on its own is never a parent)
            while (dot >= 0) {
                val parent = n.substring(dot + 1)
                if (parent.indexOf('.') < 0) break
                if (parent in kept) { covered = true; break }
                dot = n.indexOf('.', dot + 1)
            }
            if (!covered) out.add(DomainFilter.hash(n))
        }
        return out.toLongArray().also { it.sort() }
    }

    /** The file format [DomainFilter.read] reads. */
    fun write(hashes: LongArray, out: OutputStream) {
        val d = DataOutputStream(out.buffered())
        d.write(byteArrayOf('S'.code.toByte(), 'W'.code.toByte(), 'B'.code.toByte(), 'L'.code.toByte()))
        d.writeInt(DomainFilter.VERSION)
        d.writeInt(hashes.size)
        for (h in hashes) d.writeLong(h)
        d.flush()
    }
}
