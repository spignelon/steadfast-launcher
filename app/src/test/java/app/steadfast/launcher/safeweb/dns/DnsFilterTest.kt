package app.steadfast.launcher.safeweb.dns

import org.junit.Assert.*
import org.junit.Test
import org.xbill.DNS.*
import java.util.Random

class DnsFilterTest {
    private val list = DomainFilter.of("blocked.example", "adult.test")
    private val plain = DnsFilter(list, family = false)
    private val family = DnsFilter(list, family = true)

    private fun query(name: String, type: Int = Type.A, id: Int = 0x1234, edns: Boolean = false, rd: Boolean = true): ByteArray {
        val m = Message.newQuery(Record.newRecord(Name.fromString(name), type, DClass.IN))
        m.header.id = id
        if (!rd) m.header.unsetFlag(DnsFlags.RD)
        if (edns) m.addRecord(OPTRecord(4096, 0, 0), Section.ADDITIONAL)
        return m.toWire()
    }

    private fun respond(a: DnsAction): Message { assertTrue("expected Respond but was $a", a is DnsAction.Respond); return Message((a as DnsAction.Respond).wire) }

    @Test fun anUnlistedNameIsForwardedUntouched() {
        assertTrue(plain.judge(query("wikipedia.org.")) is DnsAction.Forward)
        assertTrue(plain.judge(query("blocked.example.net.")) is DnsAction.Forward)
        assertTrue(plain.judge(query("notblocked.example.")) is DnsAction.Forward)
    }

    @Test fun aListedNameGetsNxdomainWithTheSameIdAndQuestion() {
        val r = respond(plain.judge(query("blocked.example.", id = 0xBEEF)))
        assertEquals(0xBEEF, r.header.id)
        assertEquals(Rcode.NXDOMAIN, r.rcode)
        assertTrue(r.header.getFlag(DnsFlags.QR)); assertTrue(r.header.getFlag(DnsFlags.RA)); assertTrue(r.header.getFlag(DnsFlags.RD))
        assertEquals("blocked.example.", r.question.name.toString())
        assertEquals(Type.A, r.question.type)
        assertEquals(0, r.getSection(Section.ANSWER).size)
        val soa = r.getSection(Section.AUTHORITY).single() as SOARecord
        assertEquals(60L, soa.ttl); assertEquals(60L, soa.minimum)
    }

    @Test fun subdomainsAndAnyCaseAreBlockedForEveryRecordType() {
        for (t in listOf(Type.A, Type.AAAA, Type.MX, Type.TXT, Type.ANY, 65, 64, Type.CNAME)) {
            assertEquals("type $t", Rcode.NXDOMAIN, respond(plain.judge(query("WWW.Blocked.Example.", t))).rcode)
        }
        assertEquals(Rcode.NXDOMAIN, respond(plain.judge(query("a.b.adult.test."))).rcode)
    }

    @Test fun recursionDesiredIsCopiedNotInvented() {
        assertFalse(respond(plain.judge(query("blocked.example.", rd = false))).header.getFlag(DnsFlags.RD))
    }

    @Test fun ednsIsEchoedWhenTheQueryHadIt() {
        assertNotNull(respond(plain.judge(query("blocked.example.", edns = true))).opt)
        assertNull(respond(plain.judge(query("blocked.example.", edns = false))).opt)
    }

    @Test fun answersFitTheClientsBuffer() {
        val wire = (plain.judge(query("blocked.example.")) as DnsAction.Respond).wire
        assertTrue(wire.size <= 512)
    }

    // ---- shape checks ----

    @Test fun badShapesAreDropped() {
        assertTrue(plain.judge(ByteArray(0)) is DnsAction.Drop)
        assertTrue(plain.judge(ByteArray(11)) is DnsAction.Drop)
        // a response, not a query
        val resp = Message(query("blocked.example.")).also { it.header.setFlag(DnsFlags.QR) }.toWire()
        assertTrue(plain.judge(resp) is DnsAction.Drop)
        // not a plain query
        val notify = Message(query("blocked.example.")).also { it.header.opcode = Opcode.NOTIFY }.toWire()
        assertTrue(plain.judge(notify) is DnsAction.Drop)
        // two questions: a way to hide a listed name behind an innocent one
        val two = Message(0x1).also {
            it.addRecord(Record.newRecord(Name.fromString("wikipedia.org."), Type.A, DClass.IN), Section.QUESTION)
            it.addRecord(Record.newRecord(Name.fromString("blocked.example."), Type.A, DClass.IN), Section.QUESTION)
        }.toWire()
        assertTrue(plain.judge(two) is DnsAction.Drop)
        // no question at all
        assertTrue(plain.judge(Message(0x2).toWire()) is DnsAction.Drop)
    }

    @Test fun truncatedQueriesAreDroppedAtEveryLength() {
        val q = query("blocked.example.")
        for (cut in 0 until q.size) assertTrue("cut $cut", plain.judge(q.copyOf(cut)) is DnsAction.Drop)
    }

    @Test fun nonInternetClassIsForwardedNotJudged() {
        val m = Message(0x77).also { it.addRecord(Record.newRecord(Name.fromString("version.bind."), Type.TXT, DClass.CH), Section.QUESTION) }
        assertTrue(plain.judge(m.toWire()) is DnsAction.Forward)
    }

    @Test fun randomBytesNeverThrow() {
        val rnd = Random(42)
        val base = query("blocked.example.", edns = true)
        repeat(20000) {
            val b = if (rnd.nextInt(3) == 0) ByteArray(rnd.nextInt(80)).also { rnd.nextBytes(it) } else base.copyOf().also { x -> repeat(1 + rnd.nextInt(4)) { x[rnd.nextInt(x.size)] = rnd.nextInt().toByte() } }
            plain.judge(b); family.judge(b)
        }
    }

    // ---- public encrypted DNS ----

    @Test fun encryptedDnsServicesAndTheFirefoxCanaryAreRefused() {
        for (n in listOf("dns.google.", "mozilla.cloudflare-dns.com.", "cloudflare-dns.com.", "chrome.cloudflare-dns.com.", "dns.quad9.net.",
            "use-application-dns.net.", "doh.opendns.com.", "x.dns.nextdns.io.", "dns.sb.")) {
            assertEquals(n, Rcode.NXDOMAIN, respond(plain.judge(query(n))).rcode)
        }
    }

    @Test fun theFamilyHostsUsedForPrivateDnsAreNotRefused() {
        assertTrue(plain.judge(query("family.cloudflare-dns.com.")) is DnsAction.Forward)
        assertTrue(plain.judge(query("family.adguard-dns.com.")) is DnsAction.Forward)
        assertTrue(plain.judge(query("dnsx.google.")) is DnsAction.Forward) // "dns.google" must not match by suffix letters
    }

    // ---- safe search ----

    @Test fun withoutFamilyLevelSearchHostsAreLeftAlone() {
        assertTrue(plain.judge(query("www.google.com.")) is DnsAction.Forward)
        assertTrue(plain.judge(query("www.youtube.com.")) is DnsAction.Forward)
    }

    @Test fun withFamilyLevelSearchHostsAreRewrittenToTheirSafeTwins() {
        val cases = mapOf(
            "www.google.com." to "forcesafesearch.google.com.",
            "www.google.co.in." to "forcesafesearch.google.com.",
            "www.google.de." to "forcesafesearch.google.com.",
            "www.youtube.com." to "restrict.youtube.com.",
            "m.youtube.com." to "restrict.youtube.com.",
            "youtubei.googleapis.com." to "restrict.youtube.com.",
            "youtube.googleapis.com." to "restrict.youtube.com.",
            "www.youtube-nocookie.com." to "restrict.youtube.com.",
            "www.bing.com." to "strict.bing.com.",
            "duckduckgo.com." to "safe.duckduckgo.com.",
        )
        for ((from, to) in cases) for (t in listOf(Type.A, Type.AAAA)) {
            val a = family.judge(query(from, t))
            assertTrue("$from $t -> $a", a is DnsAction.Rewrite)
            val up = Message((a as DnsAction.Rewrite).upstreamQuery)
            assertEquals(to, up.question.name.toString()); assertEquals(t, up.question.type)
            assertEquals(to, a.alias.toString())
        }
    }

    @Test fun otherYoutubeHostsAreNotRewritten() {
        for (n in listOf("youtube.com.", "youtu.be.", "s.ytimg.com.", "googleapis.com.", "www.google.example.", "google.com.", "maps.google.com."))
            assertTrue(n, family.judge(query(n)) is DnsAction.Forward)
    }

    @Test fun httpsAndSvcbQueriesForARewrittenHostGetNoDataSoBrowsersFallBackToTheAddresses() {
        for (t in listOf(DnsFilter.TYPE_HTTPS, DnsFilter.TYPE_SVCB)) {
            val r = respond(family.judge(query("www.google.com.", t)))
            assertEquals(Rcode.NOERROR, r.rcode); assertEquals(0, r.getSection(Section.ANSWER).size)
        }
        assertTrue(family.judge(query("www.google.com.", Type.TXT)) is DnsAction.Forward)
    }

    private fun upstreamAnswer(rw: DnsAction.Rewrite, ip: String = "216.239.38.120", rcode: Int = Rcode.NOERROR, id: Int? = null, nameOverride: String? = null): ByteArray {
        val asked = Message(rw.upstreamQuery)
        val m = Message(id ?: asked.header.id)
        m.header.setFlag(DnsFlags.QR); m.header.setFlag(DnsFlags.RA); m.header.rcode = rcode
        val qn = nameOverride?.let { Name.fromString(it) } ?: asked.question.name
        m.addRecord(Record.newRecord(qn, asked.question.type, DClass.IN), Section.QUESTION)
        if (rcode == Rcode.NOERROR) m.addRecord(ARecord(qn, DClass.IN, 120, java.net.InetAddress.getByName(ip)), Section.ANSWER)
        return m.toWire()
    }

    @Test fun theRewrittenAnswerIsAnAliasPlusTheUpstreamAddressWithTheOriginalIdAndQuestion() {
        val rw = family.judge(query("www.google.com.", id = 0xABCD)) as DnsAction.Rewrite
        val out = Message(family.complete(rw, upstreamAnswer(rw))!!)
        assertEquals(0xABCD, out.header.id)
        assertEquals("www.google.com.", out.question.name.toString())
        val ans = out.getSection(Section.ANSWER)
        assertEquals(2, ans.size)
        val cname = ans[0] as CNAMERecord
        assertEquals("www.google.com.", cname.name.toString()); assertEquals("forcesafesearch.google.com.", cname.target.toString())
        assertTrue(cname.ttl <= 120)
        assertEquals("216.239.38.120", (ans[1] as ARecord).address.hostAddress)
        assertEquals(Rcode.NOERROR, out.rcode)
    }

    @Test fun anUpstreamFailureIsPassedOnWithoutAnAlias() {
        val rw = family.judge(query("www.google.com.")) as DnsAction.Rewrite
        val out = Message(family.complete(rw, upstreamAnswer(rw, rcode = Rcode.SERVFAIL))!!)
        assertEquals(Rcode.SERVFAIL, out.rcode); assertEquals(0, out.getSection(Section.ANSWER).size)
    }

    @Test fun anUpstreamAnswerThatIsNotTheAnswerToOurQuestionIsRefused() {
        val rw = family.judge(query("www.google.com.")) as DnsAction.Rewrite
        assertNull(family.complete(rw, upstreamAnswer(rw, id = (Message(rw.upstreamQuery).header.id + 1) and 0xFFFF))) // wrong id
        assertNull(family.complete(rw, upstreamAnswer(rw, nameOverride = "evil.example."))) // wrong question
        assertNull(family.complete(rw, ByteArray(5)))
        assertNull(family.complete(rw, rw.upstreamQuery.copyOf(3)))
    }

    @Test fun servfailReplyKeepsTheClientsId() {
        val r = Message(family.servfail(query("www.google.com.", id = 0x4242))!!)
        assertEquals(0x4242, r.header.id); assertEquals(Rcode.SERVFAIL, r.rcode)
        assertNull(family.servfail(ByteArray(3)))
    }

    @Test fun eachRewriteUsesAFreshRandomUpstreamId() {
        val ids = (1..200).map { Message((family.judge(query("www.google.com.")) as DnsAction.Rewrite).upstreamQuery).header.id }.toSet()
        assertTrue("only ${ids.size} distinct ids", ids.size > 150)
    }
}
