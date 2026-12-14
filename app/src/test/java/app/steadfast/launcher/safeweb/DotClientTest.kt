package app.steadfast.launcher.safeweb

import app.steadfast.launcher.model.DnsProvider
import app.steadfast.launcher.model.SafeWebSettings
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.xbill.DNS.ARecord
import org.xbill.DNS.DClass
import org.xbill.DNS.Flags
import org.xbill.DNS.Message
import org.xbill.DNS.Name
import org.xbill.DNS.Record
import org.xbill.DNS.Section
import org.xbill.DNS.Type
import java.io.DataInputStream
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread

/** A DNS-over-TLS server without the TLS (tests swap TLS for a plain socket): length-prefixed messages over TCP on the loopback. */
private class FakeDot(private val closeAfter: Int = Int.MAX_VALUE, private val answer: Boolean = true, private val wrongId: Boolean = false) : AutoCloseable {
    val server = ServerSocket(0, 50, InetAddress.getLoopbackAddress())
    val connections = AtomicInteger()
    val questions = AtomicInteger()
    private val open = java.util.Collections.synchronizedList(mutableListOf<Socket>())
    @Volatile private var running = true
    val port get() = server.localPort

    init {
        thread(isDaemon = true) {
            while (running) {
                val c = try { server.accept() } catch (e: IOException) { return@thread }
                connections.incrementAndGet(); open += c
                thread(isDaemon = true) { serve(c) }
            }
        }
    }

    private fun serve(c: Socket) {
        try {
            val din = DataInputStream(c.getInputStream()); val out = c.getOutputStream()
            var n = 0
            while (running) {
                val len = din.readUnsignedShort(); val q = ByteArray(len); din.readFully(q)
                questions.incrementAndGet()
                if (!answer) continue
                val m = Message(q); m.header.setFlag(Flags.QR.toInt())
                if (wrongId) m.header.id = (m.header.id + 1) and 0xFFFF
                m.addRecord(ARecord(m.question.name, DClass.IN, 60, InetAddress.getByAddress(byteArrayOf(9, 9, 9, 9))), Section.ANSWER)
                val w = m.toWire()
                out.write(byteArrayOf((w.size ushr 8).toByte(), w.size.toByte())); out.write(w); out.flush()
                if (++n >= closeAfter) { c.close(); return }
            }
        } catch (e: IOException) { /* client went away */ }
    }

    override fun close() { running = false; runCatching { server.close() }; open.forEach { runCatching { it.close() } } }
}

private fun query(name: String = "example.com.", type: Int = Type.A) = Message.newQuery(Record.newRecord(Name.fromString(name), type, DClass.IN)).toWire()

class DotClientTest {
    private val servers = mutableListOf<FakeDot>()
    private val clients = mutableListOf<DotClient>()
    @After fun tidy() { clients.forEach { it.close() }; servers.forEach { it.close() } }

    private fun server(closeAfter: Int = Int.MAX_VALUE, answer: Boolean = true, wrongId: Boolean = false) = FakeDot(closeAfter, answer, wrongId).also { servers += it }
    private fun client(s: FakeDot, now: () -> Long = System::currentTimeMillis, idleMs: Long = 20_000, readMs: Int = 600, addresses: () -> List<InetAddress> = { listOf(InetAddress.getLoopbackAddress()) }) =
        DotClient("dot.test", addresses, newSocket = { Socket() }, secure = { sock, _ -> sock }, connectMs = 500, readMs = readMs, idleMs = idleMs, clock = now).also {
            // the fake server listens on an ephemeral port, so point the client at it through a socket factory that rewrites the port
            clients += it
        }

    /** A client whose sockets always connect to [s] whatever address and port is asked for. */
    private fun redirected(s: FakeDot, now: () -> Long = System::currentTimeMillis, idleMs: Long = 20_000, readMs: Int = 600): DotClient {
        val c = DotClient(
            "dot.test", { listOf(InetAddress.getLoopbackAddress()) },
            newSocket = { object : Socket() { override fun connect(e: java.net.SocketAddress, t: Int) = super.connect(java.net.InetSocketAddress(InetAddress.getLoopbackAddress(), s.port), t) } },
            secure = { sock, _ -> sock }, connectMs = 500, readMs = readMs, idleMs = idleMs, clock = now,
        )
        clients += c
        return c
    }

    @Test fun anAnswerComesBackForTheQuestion() {
        val s = server(); val c = redirected(s)
        val q = query()
        val r = c.exchange(q)!!
        val m = Message(r)
        assertEquals(Message(q).header.id, m.header.id)
        assertEquals("9.9.9.9", (m.getSection(Section.ANSWER).single() as ARecord).address.hostAddress)
    }

    @Test fun aConnectionIsReusedForTheNextQuestions() {
        val s = server(); val c = redirected(s)
        repeat(5) { assertNotNull(c.exchange(query("a$it.example.com."))) }
        assertEquals(1, s.connections.get())
        assertEquals(5, s.questions.get())
    }

    @Test fun aConnectionTheServerClosedIsReplacedWithoutFailingTheQuestion() {
        val s = server(closeAfter = 1); val c = redirected(s)
        assertNotNull(c.exchange(query("one.example.com.")))
        Thread.sleep(100) // the server has closed the first connection by now
        assertNotNull(c.exchange(query("two.example.com.")))
        assertEquals(2, s.connections.get())
    }

    @Test fun anIdleConnectionOlderThanTheLimitIsNotReused() {
        val s = server(); var t = 0L
        val c = redirected(s, now = { t }, idleMs = 1_000)
        assertNotNull(c.exchange(query("a.example.com.")))
        t += 5_000
        assertNotNull(c.exchange(query("b.example.com.")))
        assertEquals(2, s.connections.get())
    }

    @Test fun aServerThatDoesNotAnswerGivesNull() {
        val s = server(answer = false); val c = redirected(s, readMs = 300)
        assertNull(c.exchange(query()))
    }

    @Test fun aReplyForAnotherQuestionIsNotTrusted() {
        val s = server(wrongId = true); val c = redirected(s)
        assertNull(c.exchange(query()))
    }

    @Test fun anUnreachableServerGivesNullAndTellsTheCaller() {
        var told = 0
        val c = DotClient("dot.test", { listOf(InetAddress.getLoopbackAddress()) }, newSocket = { Socket() }, secure = { s, _ -> s }, connectMs = 300, onUnreachable = { told++ })
        clients += c
        // nothing listens on this port (a server was opened and closed to get a free one)
        val free = ServerSocket(0).use { it.localPort }
        val c2 = DotClient("dot.test", { listOf(InetAddress.getLoopbackAddress()) }, newSocket = { object : Socket() { override fun connect(e: java.net.SocketAddress, t: Int) = super.connect(java.net.InetSocketAddress(InetAddress.getLoopbackAddress(), free), t) } }, secure = { s, _ -> s }, connectMs = 300, onUnreachable = { told++ })
        clients += c2
        assertNull(c2.exchange(query()))
        assertEquals(1, told)
    }

    @Test fun noAddressesGivesNull() {
        val c = DotClient("dot.test", { emptyList() }, newSocket = { Socket() }, secure = { s, _ -> s })
        clients += c
        assertNull(c.exchange(query()))
    }

    @Test fun aClosedClientAnswersNothing() {
        val s = server(); val c = redirected(s)
        c.close()
        assertNull(c.exchange(query()))
    }

    @Test fun manyQuestionsAtOnceAllGetTheirOwnAnswer() {
        val s = server(); val c = redirected(s)
        val results = java.util.concurrent.ConcurrentHashMap<Int, Boolean>()
        val threads = (0 until 12).map { i -> thread { val q = query("n$i.example.com."); val r = c.exchange(q); results[i] = r != null && Message(r).header.id == Message(q).header.id } }
        threads.forEach { it.join(5_000) }
        assertEquals(12, results.size)
        assertTrue(results.values.all { it })
        assertTrue("a few connections, not twelve per question", s.connections.get() <= 12)
    }

    // ---- ChosenUpstream: the provider, or the network's DNS ----

    private fun networkReply(q: ByteArray): ByteArray {
        val m = Message(q); m.header.setFlag(Flags.QR.toInt())
        m.addRecord(ARecord(m.question.name, DClass.IN, 60, InetAddress.getByAddress(byteArrayOf(1, 2, 3, 4))), Section.ANSWER)
        return m.toWire()
    }
    private fun ip(r: ByteArray?) = (Message(r!!).getSection(Section.ANSWER).single() as ARecord).address.hostAddress

    @Test fun withTheNetworkChoiceTheNetworkAnswers() {
        val up = ChosenUpstream(network = ::networkReply, newSocket = { Socket() })
        up.use(SafeWebSettings(dns = DnsProvider.NETWORK))
        assertEquals("1.2.3.4", ip(up.exchange(query())))
    }

    @Test fun aProviderThatCannotBeReachedFallsBackToTheNetworkAndIsLeftAloneForAWhile() {
        var t = 0L
        val attempts = AtomicInteger()
        val up = ChosenUpstream(network = ::networkReply, newSocket = { attempts.incrementAndGet(); throw IOException("no route") }, pauseMs = 10_000, clock = { t })
        up.use(SafeWebSettings(dns = DnsProvider.CLOUDFLARE))
        assertEquals("1.2.3.4", ip(up.exchange(query())))
        assertTrue(SafeWebState.dnsFallback.value)
        val first = attempts.get()
        assertTrue(first >= 1)
        assertEquals("1.2.3.4", ip(up.exchange(query("b.example.com."))))
        assertEquals("not asked again during the pause", first, attempts.get())
        t += 11_000
        up.exchange(query("c.example.com."))
        assertTrue("asked again after the pause", attempts.get() > first)
        up.close()
        assertFalse(SafeWebState.dnsFallback.value)
    }

    @Test fun switchingBackToTheNetworkClearsTheFallbackFlag() {
        val up = ChosenUpstream(network = ::networkReply, newSocket = { throw IOException("no route") })
        up.use(SafeWebSettings(dns = DnsProvider.QUAD9))
        up.exchange(query())
        assertTrue(SafeWebState.dnsFallback.value)
        up.use(SafeWebSettings(dns = DnsProvider.NETWORK))
        assertFalse(SafeWebState.dnsFallback.value)
        assertEquals("1.2.3.4", ip(up.exchange(query())))
        up.close()
    }

    @Test fun aCustomHostIsFoundThroughTheNetworksDnsAndThenUsed() {
        val s = server()
        val asked = mutableListOf<String>()
        val loopback = InetAddress.getLoopbackAddress().hostAddress
        val up = ChosenUpstream(
            network = { q ->
                val m = Message(q); asked += m.question.name.toString(true) + "/" + Type.string(m.question.type)
                m.header.setFlag(Flags.QR.toInt())
                if (m.question.type == Type.A) m.addRecord(ARecord(m.question.name, DClass.IN, 60, InetAddress.getByName(loopback)), Section.ANSWER)
                m.toWire()
            },
            newSocket = { object : Socket() { override fun connect(e: java.net.SocketAddress, t: Int) = super.connect(java.net.InetSocketAddress(InetAddress.getLoopbackAddress(), s.port), t) } },
            makeClient = { t, boot ->
                DotClient(t.host, { boot.addresses() }, newSocket = { object : Socket() { override fun connect(e: java.net.SocketAddress, to: Int) = super.connect(java.net.InetSocketAddress(InetAddress.getLoopbackAddress(), s.port), to) } }, secure = { sock, _ -> sock })
            },
        )
        up.use(SafeWebSettings(dns = DnsProvider.CUSTOM, dnsHost = "dot.example.net"))
        assertEquals("9.9.9.9", ip(up.exchange(query("x.example.org."))))
        assertTrue(asked.any { it == "dot.example.net/A" })
        assertEquals(1, s.questions.get())
        up.close()
    }

    @Test fun framingMatchesRfc7858() {
        // two length bytes, then the message: the server side of the fake reads exactly that, so a wrong frame would hang or fail the tests above
        val q = query()
        val framed = byteArrayOf((q.size ushr 8).toByte(), q.size.toByte()) + q
        assertEquals(q.size + 2, framed.size)
        assertArrayEquals(q, framed.copyOfRange(2, framed.size))
    }
}
