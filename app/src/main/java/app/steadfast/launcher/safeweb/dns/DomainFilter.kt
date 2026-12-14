package app.steadfast.launcher.safeweb.dns

import java.io.DataInputStream
import java.io.InputStream

/**
 * "Is this host name on the list?" A listed domain blocks itself and every subdomain: asking about `a.b.example.com`
 * checks `a.b.example.com`, `b.example.com` and `example.com`, but never the bare top level (`com`) and never a
 * name that merely ends in the same letters (`notexample.com`).
 *
 * The list is a sorted array of 64-bit hashes (FNV-1a), about 6 bytes per domain, searched with a binary search. It is built
 * on the phone (HostsParser) from a hosts file downloaded from GitHub (StevenBlack). A hash match on a name that is not listed has a chance of about
 * one in 10^14 for a list this size, which is why no names are stored.
 */
class DomainFilter(private val hashes: LongArray) {
    val size: Int get() = hashes.size

    /** True when [name] (as read from a DNS question, with or without the trailing dot, any case) or a parent is listed. */
    fun isBlocked(name: String): Boolean {
        val host = normalize(name) ?: return false
        var start = 0
        // Walk the suffixes: "a.b.com", "b.com". The last label on its own ("com") is never looked up.
        while (true) {
            val dot = host.indexOf('.', start)
            if (dot < 0) return false
            if (contains(hash(host, start))) return true
            start = dot + 1
        }
    }

    internal fun contains(h: Long): Boolean = java.util.Arrays.binarySearch(hashes, h) >= 0

    companion object {
        private const val FNV_OFFSET = -3750763034362895579L // 0xcbf29ce484222325
        private const val FNV_PRIME = 0x100000001b3L
        private val MAGIC = byteArrayOf('S'.code.toByte(), 'W'.code.toByte(), 'B'.code.toByte(), 'L'.code.toByte())
        const val VERSION = 1

        /** Lowercase, without the trailing dot. Null for the root, an empty name, or something that can't be a host name. */
        fun normalize(name: String): String? {
            var n = name
            if (n.endsWith(".")) n = n.dropLast(1)
            if (n.isEmpty() || n.length > 253) return null
            return n.lowercase(java.util.Locale.ROOT)
        }

        /** FNV-1a over the ASCII bytes of s[from..]. Names with other characters hash as their low byte; they never match a listed host. */
        fun hash(s: String, from: Int = 0): Long {
            var h = FNV_OFFSET
            for (i in from until s.length) {
                h = h xor (s[i].code and 0xFF).toLong()
                h *= FNV_PRIME
            }
            return h
        }

        /** Reads the file written by HostsParser. Throws if it is not that format. */
        fun read(input: InputStream): DomainFilter {
            val din = DataInputStream(input.buffered())
            val magic = ByteArray(4); din.readFully(magic)
            require(magic.contentEquals(MAGIC)) { "not a blocklist file" }
            val version = din.readInt()
            require(version == VERSION) { "unsupported blocklist version $version" }
            val count = din.readInt()
            require(count in 0..5_000_000) { "implausible blocklist size $count" }
            val out = LongArray(count)
            for (i in 0 until count) out[i] = din.readLong()
            for (i in 1 until count) require(out[i - 1] < out[i]) { "blocklist is not sorted" }
            return DomainFilter(out)
        }

        fun of(vararg names: String): DomainFilter = DomainFilter(names.map { hash(it.lowercase(java.util.Locale.ROOT)) }.distinct().sorted().toLongArray())
    }
}
