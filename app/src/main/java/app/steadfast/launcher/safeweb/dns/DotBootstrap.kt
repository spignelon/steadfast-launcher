package app.steadfast.launcher.safeweb.dns

import org.xbill.DNS.AAAARecord
import org.xbill.DNS.ARecord
import org.xbill.DNS.DClass
import org.xbill.DNS.Message
import org.xbill.DNS.Name
import org.xbill.DNS.Record
import org.xbill.DNS.Section
import org.xbill.DNS.Type
import java.net.InetAddress

/**
 * Finds the addresses of a custom encrypted-DNS host by asking [ask] (the network's own DNS, outside the filter), IPv4 first.
 * Remembers them for [keepMs]; [forget] drops them (used when the server could not be reached).
 */
class DotBootstrap(private val host: String, private val ask: (ByteArray) -> ByteArray?, private val keepMs: Long = 10 * 60_000L, private val clock: () -> Long = System::currentTimeMillis) {
    private var found: List<InetAddress> = emptyList()
    private var at = 0L

    @Synchronized fun addresses(): List<InetAddress> {
        if (found.isNotEmpty() && clock() - at < keepMs) return found
        val v4 = lookup(Type.A)
        val v6 = lookup(Type.AAAA)
        found = (v4 + v6).distinctBy { it.hostAddress }
        at = clock()
        return found
    }

    @Synchronized fun forget() { found = emptyList() }

    private fun lookup(type: Int): List<InetAddress> {
        val name = runCatching { Name.fromString("$host.") }.getOrNull() ?: return emptyList()
        val q = Message.newQuery(Record.newRecord(name, type, DClass.IN)).toWire()
        val reply = runCatching { ask(q) }.getOrNull() ?: return emptyList()
        val m = runCatching { Message(reply) }.getOrNull() ?: return emptyList()
        return m.getSection(Section.ANSWER).mapNotNull {
            when (it) { is ARecord -> it.address; is AAAARecord -> it.address; else -> null }
        }
    }
}
