package app.steadfast.launcher.safeweb.dns

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.xbill.DNS.*

class DnsResponderTest {
    private val list = DomainFilter.of("blocked.example")
    private val client4 = byteArrayOf(10, 0, 0, 2)
    private val server4 = byteArrayOf(8, 8, 8, 8)

    private fun q(name: String, type: Int = Type.A, id: Int = 0x2222): ByteArray =
        Message.newQuery(Record.newRecord(Name.fromString(name), type, DClass.IN)).also { it.header.id = id }.toWire()

    private fun packet(payload: ByteArray, version: Int = 4): Packet.Udp {
        val src = if (version == 4) client4 else ByteArray(16) { (it + 1).toByte() }
        val dst = if (version == 4) server4 else ByteArray(16) { (0x20 + it).toByte() }
        val raw = IpPacket.buildUdp(version, src, dst, 51000, 53, payload)
        return IpPacket.parse(raw, raw.size) as Packet.Udp
    }

    private fun responder(family: Boolean = false, upstream: suspend (ByteArray) -> ByteArray? = { null }, mtu: Int = 1500) =
        DnsResponder({ DnsFilter(list, family) }, upstream, mtu)

    private fun reply(bytes: ByteArray?): Pair<Packet.Udp, Message> {
        val p = IpPacket.parse(bytes!!, bytes.size) as Packet.Udp
        return p to Message(p.payload)
    }

    private fun upstreamEcho(ip: String = "93.184.216.34"): suspend (ByteArray) -> ByteArray? = { qb ->
        val m = Message(qb)
        val r = Message(m.header.id)
        r.header.setFlag(DnsFlags.QR); r.header.setFlag(DnsFlags.RA)
        r.addRecord(m.question, Section.QUESTION)
        r.addRecord(ARecord(m.question.name, DClass.IN, 300, java.net.InetAddress.getByName(ip)), Section.ANSWER)
        r.toWire()
    }

    @Test fun anAllowedNameIsForwardedAndTheAnswerComesBackFromTheServerTheAppAsked() = runBlocking {
        val (p, m) = reply(responder(upstream = upstreamEcho()).answer(packet(q("wikipedia.org."))))
        assertArrayEquals(server4, p.src); assertArrayEquals(client4, p.dst) // from 8.8.8.8 back to the client
        assertEquals(53, p.srcPort); assertEquals(51000, p.dstPort)
        assertEquals(0x2222, m.header.id)
        assertEquals("93.184.216.34", (m.getSection(Section.ANSWER).single() as ARecord).address.hostAddress)
    }

    @Test fun aBlockedNameNeverReachesTheUpstream() = runBlocking {
        var asked = 0
        val (_, m) = reply(responder(upstream = { asked++; null }).answer(packet(q("www.blocked.example."))))
        assertEquals(Rcode.NXDOMAIN, m.rcode); assertEquals(0, asked)
    }

    @Test fun anUpstreamThatFailsGivesServfail() = runBlocking {
        val (_, m) = reply(responder(upstream = { null }).answer(packet(q("wikipedia.org.", id = 0x77))))
        assertEquals(Rcode.SERVFAIL, m.rcode); assertEquals(0x77, m.header.id)
    }

    @Test fun anUpstreamThatThrowsGivesNoReplyNotACrash() = runBlocking {
        assertNull(responder(upstream = { throw IllegalStateException("boom") }).answer(packet(q("wikipedia.org."))))
    }

    @Test fun cancellationIsNotSwallowed() {
        try {
            runBlocking { responder(upstream = { throw kotlinx.coroutines.CancellationException("stop") }).answer(packet(q("wikipedia.org."))) }
            fail("expected cancellation")
        } catch (e: kotlinx.coroutines.CancellationException) { /* good */ }
    }

    @Test fun badQuestionsGetNoReply() = runBlocking {
        assertNull(responder().answer(packet(ByteArray(5))))
        assertNull(responder().answer(packet(Message(1).toWire())))
    }

    @Test fun ipv6QuestionsAreAnsweredOverIpv6() = runBlocking {
        val bytes = responder().answer(packet(q("blocked.example."), version = 6))
        val (p, m) = reply(bytes)
        assertEquals(6, p.version); assertEquals(Rcode.NXDOMAIN, m.rcode)
        assertEquals(0, IpPacket.checksum(6, p.src, p.dst, 17, bytes!!.copyOfRange(40, bytes.size)))
    }

    @Test fun theFamilyLevelAnswersASearchHostWithTheSafeAlias() = runBlocking {
        val seen = mutableListOf<String>()
        val up: suspend (ByteArray) -> ByteArray? = { qb -> seen += Message(qb).question.name.toString(); upstreamEcho("216.239.38.120")(qb) }
        val (_, m) = reply(responder(family = true, upstream = up).answer(packet(q("www.google.com."))))
        assertEquals(listOf("forcesafesearch.google.com."), seen) // the real google host is never asked
        val ans = m.getSection(Section.ANSWER)
        assertTrue(ans[0] is CNAMERecord); assertTrue(ans[1] is ARecord)
        assertEquals("www.google.com.", m.question.name.toString())
    }

    @Test fun anOverlongAnswerIsCutToFitAndMarkedTruncated() = runBlocking {
        val big: suspend (ByteArray) -> ByteArray? = { qb ->
            val m = Message(qb); val r = Message(m.header.id)
            r.header.setFlag(DnsFlags.QR); r.addRecord(m.question, Section.QUESTION)
            repeat(80) { r.addRecord(ARecord(m.question.name, DClass.IN, 60, java.net.InetAddress.getByName("10.1.${it / 200}.${it % 200}")), Section.ANSWER) }
            r.toWire(65000)
        }
        val bytes = responder(upstream = big, mtu = 600).answer(packet(q("wikipedia.org.")))!!
        assertTrue("size ${bytes.size}", bytes.size <= 600)
        val (_, m) = reply(bytes)
        assertTrue(m.header.getFlag(Flags.TC.toInt()))
    }
}
