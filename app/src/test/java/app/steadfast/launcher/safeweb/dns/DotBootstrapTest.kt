package app.steadfast.launcher.safeweb.dns

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.xbill.DNS.AAAARecord
import org.xbill.DNS.ARecord
import org.xbill.DNS.DClass
import org.xbill.DNS.Flags
import org.xbill.DNS.Message
import org.xbill.DNS.Section
import org.xbill.DNS.Type
import java.net.InetAddress

class DotBootstrapTest {
    private fun answerer(v4: List<String>, v6: List<String>, counter: IntArray = IntArray(1)): (ByteArray) -> ByteArray? = { q ->
        counter[0]++
        val m = Message(q); m.header.setFlag(Flags.QR.toInt())
        val list = if (m.question.type == Type.A) v4 else if (m.question.type == Type.AAAA) v6 else emptyList()
        list.forEach {
            val a = InetAddress.getByName(it)
            m.addRecord(if (m.question.type == Type.A) ARecord(m.question.name, DClass.IN, 60, a) else AAAARecord(m.question.name, DClass.IN, 60, a), Section.ANSWER)
        }
        m.toWire()
    }

    @Test fun findsBothFamiliesWithIPv4First() {
        val b = DotBootstrap("dns.example.com", answerer(listOf("192.0.2.1", "192.0.2.2"), listOf("2001:db8::1")))
        assertEquals(listOf("192.0.2.1", "192.0.2.2", "2001:db8:0:0:0:0:0:1"), b.addresses().map { it.hostAddress })
    }

    @Test fun remembersTheAnswerForAWhile() {
        val n = IntArray(1); var t = 0L
        val b = DotBootstrap("dns.example.com", answerer(listOf("192.0.2.1"), emptyList(), n), keepMs = 1_000, clock = { t })
        b.addresses(); val after = n[0]
        b.addresses()
        assertEquals(after, n[0])
        t += 2_000
        b.addresses()
        assertTrue(n[0] > after)
    }

    @Test fun forgetAsksAgain() {
        val n = IntArray(1)
        val b = DotBootstrap("dns.example.com", answerer(listOf("192.0.2.1"), emptyList(), n))
        b.addresses(); val after = n[0]
        b.forget(); b.addresses()
        assertTrue(n[0] > after)
    }

    @Test fun noAnswerGivesAnEmptyListNotAnError() {
        assertEquals(emptyList<InetAddress>(), DotBootstrap("dns.example.com", { null }).addresses())
        assertEquals(emptyList<InetAddress>(), DotBootstrap("dns.example.com", { byteArrayOf(1, 2, 3) }).addresses())
        assertEquals(emptyList<InetAddress>(), DotBootstrap("dns.example.com", { throw java.io.IOException("x") }).addresses())
    }
}
