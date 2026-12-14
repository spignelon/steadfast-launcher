package app.steadfast.launcher.safeweb

import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import app.steadfast.launcher.safeweb.dns.DnsFlags
import org.xbill.DNS.*
import java.io.DataInputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import kotlin.concurrent.thread

/** The upstream client against real sockets on this machine: a UDP server and a TCP server that misbehave on purpose. */
class UpstreamClientTest {
    private val lo = InetAddress.getLoopbackAddress()
    private val toClose = mutableListOf<AutoCloseable>()
    @After fun cleanup() { toClose.forEach { runCatching { it.close() } } }

    private fun query(name: String = "example.org.", id: Int = 0x1111) =
        Message.newQuery(Record.newRecord(Name.fromString(name), Type.A, DClass.IN)).also { it.header.id = id }.toWire()

    private fun answerFor(qb: ByteArray, ip: String = "1.2.3.4", id: Int? = null, tc: Boolean = false, name: String? = null): ByteArray {
        val m = Message(qb)
        val r = Message(id ?: m.header.id)
        r.header.setFlag(DnsFlags.QR)
        if (tc) r.header.setFlag(Flags.TC.toInt())
        r.addRecord(if (name != null) Record.newRecord(Name.fromString(name), Type.A, DClass.IN) else m.question, Section.QUESTION)
        if (!tc) r.addRecord(ARecord(m.question.name, DClass.IN, 60, InetAddress.getByName(ip)), Section.ANSWER)
        return r.toWire()
    }

    /** A UDP server that calls [handle] for each question and sends back what it returns (each item is one datagram). */
    private fun udpServer(handle: (ByteArray) -> List<ByteArray>): InetSocketAddress {
        val s = DatagramSocket(0, lo).also { toClose += it }
        thread(isDaemon = true) {
            val buf = ByteArray(4096)
            try {
                while (true) {
                    val p = DatagramPacket(buf, buf.size); s.receive(p)
                    for (r in handle(buf.copyOf(p.length))) s.send(DatagramPacket(r, r.size, p.address, p.port))
                }
            } catch (_: Exception) {}
        }
        return InetSocketAddress(lo, s.localPort)
    }

    private fun tcpServer(handle: (ByteArray) -> ByteArray): InetSocketAddress {
        val s = ServerSocket(0, 5, lo).also { toClose += it }
        thread(isDaemon = true) {
            try {
                while (true) {
                    val c = s.accept()
                    val din = DataInputStream(c.getInputStream())
                    val q = ByteArray(din.readUnsignedShort()); din.readFully(q)
                    val r = handle(q)
                    c.getOutputStream().apply { write(byteArrayOf((r.size ushr 8).toByte(), r.size.toByte())); write(r); flush() }
                    c.close()
                }
            } catch (_: Exception) {}
        }
        return InetSocketAddress(lo, s.localPort)
    }

    private fun client(vararg servers: InetSocketAddress, ms: Int = 400) =
        UpstreamClient({ servers.toList() }, { DatagramSocket() }, { Socket() }, perServerMs = ms)

    private fun ip(wire: ByteArray?) = (Message(wire!!).getSection(Section.ANSWER).single() as ARecord).address.hostAddress

    @Test fun aNormalAnswerComesBack() {
        val s = udpServer { listOf(answerFor(it, "9.9.9.9")) }
        assertEquals("9.9.9.9", ip(client(s).exchange(query())))
    }

    @Test fun aReplyWithTheWrongIdOrQuestionIsIgnoredUntilTheRightOneArrives() {
        val s = udpServer { q ->
            listOf(
                answerFor(q, "6.6.6.6", id = (Message(q).header.id + 1) and 0xFFFF), // wrong id
                answerFor(q, "6.6.6.7", name = "evil.example."),                      // wrong question
                byteArrayOf(1, 2, 3),                                                  // garbage
                answerFor(q, "5.5.5.5"),                                               // the real one
            )
        }
        assertEquals("5.5.5.5", ip(client(s).exchange(query())))
    }

    @Test fun onlyForgedRepliesMeansNoAnswer() {
        val s = udpServer { q -> listOf(answerFor(q, "6.6.6.6", id = (Message(q).header.id + 1) and 0xFFFF)) }
        assertNull(client(s, ms = 300).exchange(query()))
    }

    @Test fun aSilentServerTimesOutAndTheNextOneIsTried() {
        val dead = udpServer { emptyList() }
        val alive = udpServer { listOf(answerFor(it, "7.7.7.7")) }
        val t0 = System.nanoTime()
        assertEquals("7.7.7.7", ip(client(dead, alive, ms = 300).exchange(query())))
        assertTrue("took ${(System.nanoTime() - t0) / 1_000_000} ms", (System.nanoTime() - t0) / 1_000_000 in 250..1500)
    }

    @Test fun noServersMeansNoAnswer() {
        assertNull(UpstreamClient({ emptyList() }, { DatagramSocket() }, { Socket() }).exchange(query()))
    }

    @Test fun anUnreadableQueryIsRefusedWithoutAskingAnyone() {
        var hits = 0
        val s = udpServer { hits++; emptyList() }
        assertNull(client(s).exchange(ByteArray(4)))
        Thread.sleep(50); assertEquals(0, hits)
    }

    @Test fun aTruncatedAnswerIsAskedAgainOverTcp() {
        // both servers share a port number only by luck on a real network; here the UDP side says "truncated" and the client
        // reaches TCP on the same port, so the TCP server is bound to the UDP server's port.
        val udp = DatagramSocket(0, lo).also { toClose += it }
        val port = udp.localPort
        val tcpSock = ServerSocket(port, 5, lo).also { toClose += it }
        thread(isDaemon = true) {
            val buf = ByteArray(4096)
            try { while (true) { val p = DatagramPacket(buf, buf.size); udp.receive(p); val r = answerFor(buf.copyOf(p.length), tc = true); udp.send(DatagramPacket(r, r.size, p.address, p.port)) } } catch (_: Exception) {}
        }
        thread(isDaemon = true) {
            try {
                while (true) {
                    val c = tcpSock.accept(); val din = DataInputStream(c.getInputStream())
                    val q = ByteArray(din.readUnsignedShort()); din.readFully(q)
                    val r = answerFor(q, "4.4.4.4")
                    c.getOutputStream().apply { write(byteArrayOf((r.size ushr 8).toByte(), r.size.toByte())); write(r); flush() }; c.close()
                }
            } catch (_: Exception) {}
        }
        assertEquals("4.4.4.4", ip(client(InetSocketAddress(lo, port)).exchange(query())))
    }

    @Test fun ifTcpFailsTheTruncatedUdpAnswerIsStillReturned() {
        val s = udpServer { listOf(answerFor(it, tc = true)) } // nothing listens on TCP at that port
        val r = Message(client(s).exchange(query())!!)
        assertTrue(r.header.getFlag(Flags.TC.toInt()))
    }

    @Test fun manyQuestionsInParallelAllGetTheirOwnAnswers() {
        val s = udpServer { q -> listOf(answerFor(q, "10.0.${Message(q).header.id / 256}.${Message(q).header.id % 256}")) }
        val c = client(s)
        val results = java.util.concurrent.ConcurrentHashMap<Int, String?>()
        (1..40).map { i -> thread { results[i] = c.exchange(query(id = i))?.let(::ip) } }.forEach { it.join() }
        for (i in 1..40) assertEquals("10.0.0.$i", results[i])
    }
}
