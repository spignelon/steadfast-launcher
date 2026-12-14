package app.steadfast.launcher.safeweb.dns

import org.xbill.DNS.CNAMERecord
import org.xbill.DNS.DClass
import org.xbill.DNS.Message
import org.xbill.DNS.Name
import org.xbill.DNS.OPTRecord
import org.xbill.DNS.Opcode
import org.xbill.DNS.Rcode
import org.xbill.DNS.Record
import org.xbill.DNS.SOARecord
import org.xbill.DNS.Section
import org.xbill.DNS.Type
import java.security.SecureRandom

/** What to do with one DNS question. */
sealed interface DnsAction {
    /** Not a question we will handle (malformed, several questions, not a plain query). No reply: the app's own timeout does the rest. */
    data object Drop : DnsAction

    /** Answer right away with these bytes. */
    class Respond(val wire: ByteArray) : DnsAction

    /** Ask the upstream resolver the same thing and hand its answer back unchanged. */
    data object Forward : DnsAction

    /**
     * Ask the upstream [upstreamQuery] (the same question about [alias], the safe host) and turn its answer into the answer to
     * [original] with [DnsFilter.complete].
     */
    class Rewrite(val original: ByteArray, val upstreamQuery: ByteArray, val alias: Name) : DnsAction
}

/**
 * The decisions of the Safe web filter for DNS questions, with no network or Android in it so it is easy to test.
 *
 *  1. Anything that is not exactly one plain question is dropped. A filter that read a question differently from the
 *     resolver behind it could be fooled, so odd shapes are refused instead of passed on.
 *  2. Names on the blocklist, public encrypted-DNS services and the Firefox canary get "no such host" for every record type.
 *  3. With [family] on, the search and video hosts that have a safe twin are answered as an alias of it.
 *  4. Everything else goes on to the real resolver untouched.
 */
class DnsFilter(private val blocklist: DomainFilter, private val family: Boolean) {

    fun judge(query: ByteArray): DnsAction {
        val msg = parse(query) ?: return DnsAction.Drop
        val header = msg.header
        if (header.getFlag(DnsFlags.QR) || header.opcode != Opcode.QUERY || header.getCount(Section.QUESTION) != 1) return DnsAction.Drop
        val q = msg.question ?: return DnsAction.Drop
        if (q.dClass != DClass.IN) return DnsAction.Forward
        val name = DomainFilter.normalize(q.name.toString()) ?: return DnsAction.Forward

        if (DohGuard.isBlockedHost(name) || blocklist.isBlocked(name)) return DnsAction.Respond(nxdomain(msg, q))

        if (family) {
            val target = SafeSearchMap.target(name)
            if (target != null) {
                return when (q.type) {
                    Type.A, Type.AAAA -> {
                        val alias = Name.fromConstantString(target)
                        val up = Message.newQuery(Record.newRecord(alias, q.type, DClass.IN))
                        up.header.id = RANDOM.nextInt(0x10000)
                        DnsAction.Rewrite(query, up.toWire(), alias)
                    }
                    // Browsers use these to find the real servers (and encrypted hello); no answer sends them to the A and AAAA records.
                    TYPE_SVCB, TYPE_HTTPS -> DnsAction.Respond(noData(msg, q))
                    else -> DnsAction.Forward
                }
            }
        }
        return DnsAction.Forward
    }

    /**
     * The answer to the original question, built from what the upstream said about the alias: the alias record first, then the
     * upstream's records. Null when the upstream answer can't be read or isn't the answer to what we asked.
     */
    fun complete(rw: DnsAction.Rewrite, upstreamAnswer: ByteArray): ByteArray? {
        val orig = parse(rw.original) ?: return null
        val up = parse(upstreamAnswer) ?: return null
        val asked = Message(rw.upstreamQuery)
        val uq = up.question
        if (up.header.id != asked.header.id || uq == null || uq.name != rw.alias || uq.type != asked.question?.type) return null
        val oq = orig.question ?: return null

        val out = Message(orig.header.id)
        out.header.setFlag(DnsFlags.QR)
        out.header.setFlag(DnsFlags.RA)
        if (orig.header.getFlag(DnsFlags.RD)) out.header.setFlag(DnsFlags.RD)
        out.header.rcode = up.header.rcode
        out.addRecord(oq, Section.QUESTION)
        if (up.header.rcode == Rcode.NOERROR) {
            val answers = up.getSection(Section.ANSWER)
            val ttl = answers.minOfOrNull { it.ttl } ?: ALIAS_TTL
            out.addRecord(CNAMERecord(oq.name, DClass.IN, minOf(ttl, ALIAS_TTL), rw.alias), Section.ANSWER)
            answers.forEach { out.addRecord(it, Section.ANSWER) }
        }
        addEdns(orig, out)
        return out.toWire(maxSize(orig))
    }

    /** A "could not get an answer" reply, for when the upstream fails. */
    fun servfail(query: ByteArray): ByteArray? {
        val msg = parse(query) ?: return null
        val q = msg.question ?: return null
        val out = reply(msg, q, Rcode.SERVFAIL)
        return out.toWire(maxSize(msg))
    }

    // ---- building answers ----

    private fun nxdomain(msg: Message, q: Record): ByteArray {
        val out = reply(msg, q, Rcode.NXDOMAIN)
        out.addRecord(SOARecord(Name.root, DClass.IN, NEGATIVE_TTL, SOA_HOST, SOA_ADMIN, 1, 3600, 600, 86400, NEGATIVE_TTL), Section.AUTHORITY)
        return out.toWire(maxSize(msg))
    }

    private fun noData(msg: Message, q: Record): ByteArray {
        val out = reply(msg, q, Rcode.NOERROR)
        out.addRecord(SOARecord(Name.root, DClass.IN, NEGATIVE_TTL, SOA_HOST, SOA_ADMIN, 1, 3600, 600, 86400, NEGATIVE_TTL), Section.AUTHORITY)
        return out.toWire(maxSize(msg))
    }

    private fun reply(msg: Message, q: Record, rcode: Int): Message {
        val out = Message(msg.header.id)
        out.header.setFlag(DnsFlags.QR)
        out.header.setFlag(DnsFlags.RA)
        if (msg.header.getFlag(DnsFlags.RD)) out.header.setFlag(DnsFlags.RD)
        out.header.rcode = rcode
        out.addRecord(q, Section.QUESTION)
        addEdns(msg, out)
        return out
    }

    private fun addEdns(from: Message, to: Message) {
        if (from.opt != null) to.addRecord(OPTRecord(EDNS_PAYLOAD, 0, 0), Section.ADDITIONAL)
    }

    private fun maxSize(msg: Message): Int = (msg.opt?.payloadSize ?: 512).coerceIn(512, EDNS_PAYLOAD)

    companion object {
        private val RANDOM = SecureRandom()
        const val TYPE_SVCB = 64
        const val TYPE_HTTPS = 65
        const val EDNS_PAYLOAD = 1232
        const val NEGATIVE_TTL = 60L
        const val ALIAS_TTL = 300L
        private val SOA_HOST = Name.fromConstantString("safeweb.invalid.")
        private val SOA_ADMIN = Name.fromConstantString("steadfast.invalid.")

        /** Null for anything that is not a readable DNS message. Never throws. */
        fun parse(wire: ByteArray): Message? = try {
            if (wire.size < 12) null else Message(wire)
        } catch (e: Exception) {
            null
        }
    }
}

/** dnsjava declares its header flags as bytes; the header methods take ints. */
internal object DnsFlags {
    val QR = org.xbill.DNS.Flags.QR.toInt()
    val RA = org.xbill.DNS.Flags.RA.toInt()
    val RD = org.xbill.DNS.Flags.RD.toInt()
}
