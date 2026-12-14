package app.steadfast.launcher.data

import app.steadfast.launcher.model.SafeWebChange
import app.steadfast.launcher.model.SafeWebLevel
import app.steadfast.launcher.model.SafeWebMethod
import app.steadfast.launcher.model.SafeWebSettings
import app.steadfast.launcher.model.Stamp
import org.junit.Assert.*
import org.junit.Test

class SafeWebPolicyTest {
    private val day = 24L * 60 * 60 * 1000
    private fun at(days: Double, boot: Int = 1) = Stamp(1_700_000_000_000L + (days * day).toLong(), (days * day).toLong() + 5_000, boot)
    private val on = SafeWebSettings(enabled = true)

    @Test fun enablingIsInstantAndStartsClean() {
        val s = SafeWebPolicy.enable(SafeWebSettings(), SafeWebLevel.ADULT_ONLY, SafeWebMethod.PRIVATE_DNS)
        assertTrue(s.enabled); assertEquals(SafeWebLevel.ADULT_ONLY, s.level); assertEquals(SafeWebMethod.PRIVATE_DNS, s.method)
        assertEquals(on, SafeWebPolicy.enable(on, SafeWebLevel.ADULT_ONLY, SafeWebMethod.PRIVATE_DNS)) // already on: no downgrade through "enable"
    }

    @Test fun whatCountsAsLoosening() {
        assertTrue(SafeWebPolicy.isLoosening(on, on.copy(enabled = false)))
        assertTrue(SafeWebPolicy.isLoosening(on, on.copy(level = SafeWebLevel.ADULT_ONLY)))
        assertTrue(SafeWebPolicy.isLoosening(on, on.copy(method = SafeWebMethod.PRIVATE_DNS)))
        assertTrue(SafeWebPolicy.isLoosening(on.copy(strict = true), on.copy(strict = false)))
        // stronger or equal
        assertFalse(SafeWebPolicy.isLoosening(on.copy(level = SafeWebLevel.ADULT_ONLY), on))
        assertFalse(SafeWebPolicy.isLoosening(on.copy(method = SafeWebMethod.PRIVATE_DNS), on))
        assertFalse(SafeWebPolicy.isLoosening(on, on.copy(strict = true)))
        assertFalse(SafeWebPolicy.isLoosening(on, on))
        // nothing is weaker while it is off
        assertFalse(SafeWebPolicy.isLoosening(SafeWebSettings(), SafeWebSettings(level = SafeWebLevel.ADULT_ONLY)))
    }

    @Test fun aRequestWaitsSevenDaysThenCanBeConfirmed() {
        val s = SafeWebPolicy.request(on, SafeWebChange.OFF, at(0.0), "a")
        val p = s.pending.single()
        assertEquals(SafeWebPolicy.Phase.WAITING, SafeWebPolicy.phase(p, at(6.99)))
        assertEquals(7 * day - (6.5 * day).toLong(), SafeWebPolicy.remainingMs(p, at(6.5)))
        assertEquals(s, SafeWebPolicy.confirm(s, "a", at(6.99))) // too early: nothing changes
        assertEquals(SafeWebPolicy.Phase.READY, SafeWebPolicy.phase(p, at(7.0)))
        val done = SafeWebPolicy.confirm(s, "a", at(7.0))
        assertFalse(done.enabled); assertTrue(done.pending.isEmpty())
    }

    @Test fun askingAgainDoesNotRestartTheClock() {
        val s1 = SafeWebPolicy.request(on, SafeWebChange.OFF, at(0.0), "a")
        val s2 = SafeWebPolicy.request(s1, SafeWebChange.OFF, at(5.0), "b")
        assertEquals(s1, s2)
    }

    @Test fun cancelRemovesTheRequest() {
        val s = SafeWebPolicy.request(on, SafeWebChange.OFF, at(0.0), "a")
        assertTrue(SafeWebPolicy.cancel(s, "a").pending.isEmpty())
        assertEquals(s, SafeWebPolicy.cancel(s, "zzz"))
    }

    @Test fun requestsOnlyMakeSenseWhereTheyWouldWeakenSomething() {
        assertEquals(SafeWebSettings(), SafeWebPolicy.request(SafeWebSettings(), SafeWebChange.OFF, at(0.0), "a")) // off already
        assertEquals(on.copy(level = SafeWebLevel.ADULT_ONLY), SafeWebPolicy.request(on.copy(level = SafeWebLevel.ADULT_ONLY), SafeWebChange.LEVEL_ADULT_ONLY, at(0.0), "a"))
        assertEquals(on.copy(method = SafeWebMethod.PRIVATE_DNS), SafeWebPolicy.request(on.copy(method = SafeWebMethod.PRIVATE_DNS), SafeWebChange.METHOD_PRIVATE_DNS, at(0.0), "a"))
        assertEquals(on, SafeWebPolicy.request(on, SafeWebChange.LEAVE_STRICT, at(0.0), "a")) // not strict
    }

    @Test fun eachKindAppliesItsOwnChange() {
        val strict = on.copy(strict = true)
        fun go(s: SafeWebSettings, k: SafeWebChange): SafeWebSettings {
            val r = SafeWebPolicy.request(s, k, at(0.0), "x")
            return SafeWebPolicy.confirm(r, "x", at(8.0))
        }
        assertEquals(SafeWebLevel.ADULT_ONLY, go(on, SafeWebChange.LEVEL_ADULT_ONLY).level)
        assertEquals(SafeWebMethod.PRIVATE_DNS, go(on, SafeWebChange.METHOD_PRIVATE_DNS).method)
        assertFalse(go(strict, SafeWebChange.LEAVE_STRICT).strict)
        assertTrue(go(strict, SafeWebChange.LEAVE_STRICT).enabled)
        val off = go(strict, SafeWebChange.OFF)
        assertFalse(off.enabled); assertFalse(off.strict)
    }

    @Test fun confirmingOneRequestKeepsTheOthers() {
        var s = SafeWebPolicy.request(on, SafeWebChange.LEVEL_ADULT_ONLY, at(0.0), "a")
        s = SafeWebPolicy.request(s, SafeWebChange.METHOD_PRIVATE_DNS, at(1.0), "b")
        val r = SafeWebPolicy.confirm(s, "a", at(7.5))
        assertEquals(SafeWebLevel.ADULT_ONLY, r.level)
        assertEquals(listOf(SafeWebChange.METHOD_PRIVATE_DNS), r.pending.map { it.kind })
    }

    @Test fun requestsThatBecomeUselessAreDropped() {
        var s = SafeWebPolicy.request(on, SafeWebChange.LEVEL_ADULT_ONLY, at(0.0), "a")
        // the user is now stricter than the request: level is already... still FAMILY, so it stays
        assertEquals(1, SafeWebPolicy.prune(s).pending.size)
        s = s.copy(level = SafeWebLevel.ADULT_ONLY)
        assertTrue(SafeWebPolicy.prune(s).pending.isEmpty())
        assertTrue(SafeWebPolicy.prune(on.copy(enabled = false, pending = listOf(s.pending.first()))).pending.isEmpty())
    }

    @Test fun theWaitUsesTheBootAwareTimeSource() {
        val s = SafeWebPolicy.request(on, SafeWebChange.OFF, Stamp(wall = 1_000_000L, elapsed = 10_000L, boot = 1), "a")
        // same boot: only the monotonic clock counts, so winding the wall clock forward gains nothing
        val windedForward = Stamp(wall = 1_000_000L + 30 * day, elapsed = 10_000L + 1_000, boot = 1)
        assertEquals(SafeWebPolicy.Phase.WAITING, SafeWebPolicy.phase(s.pending.single(), windedForward))
        // after a reboot the wall clock is what is left to go by
        val rebooted = Stamp(wall = 1_000_000L + 8 * day, elapsed = 500L, boot = 2)
        assertEquals(SafeWebPolicy.Phase.READY, SafeWebPolicy.phase(s.pending.single(), rebooted))
    }

    @Test fun requestsAreCapped() {
        var s = on.copy(strict = true)
        for ((i, k) in SafeWebChange.entries.withIndex()) s = SafeWebPolicy.request(s, k, at(0.0), "r$i")
        assertTrue(s.pending.size <= SafeWebPolicy.MAX_PENDING)
    }

    @Test fun hostsForPrivateDns() {
        assertEquals("family.adguard-dns.com", SafeWebPolicy.privateDnsHost(SafeWebLevel.FAMILY))
        assertEquals("family.cloudflare-dns.com", SafeWebPolicy.privateDnsHost(SafeWebLevel.ADULT_ONLY))
    }

    @Test fun strengthLadder() {
        assertEquals(SafeWebPolicy.Strength.OFF, SafeWebPolicy.strength(SafeWebSettings(), true, true))
        assertEquals(SafeWebPolicy.Strength.STANDARD, SafeWebPolicy.strength(on, false, false))
        assertEquals(SafeWebPolicy.Strength.SELF_HEALING, SafeWebPolicy.strength(on, true, false))
        assertEquals(SafeWebPolicy.Strength.ENFORCED, SafeWebPolicy.strength(on, true, true))
        assertEquals(SafeWebPolicy.Strength.ENFORCED, SafeWebPolicy.strength(on, false, true))
    }

    @Test fun downRules() {
        val vpn = on
        assertFalse(SafeWebPolicy.isDown(SafeWebSettings(), false, PrivateDnsStatus.OFF)) // off: never down
        assertFalse(SafeWebPolicy.isDown(vpn, true, PrivateDnsStatus.OFF))
        assertTrue(SafeWebPolicy.isDown(vpn, false, PrivateDnsStatus.OK))
        val pd = on.copy(method = SafeWebMethod.PRIVATE_DNS)
        assertFalse(SafeWebPolicy.isDown(pd, false, PrivateDnsStatus.OK)) // the VPN doesn't matter for this method
        assertTrue(SafeWebPolicy.isDown(pd, true, PrivateDnsStatus.WRONG))
        assertTrue(SafeWebPolicy.isDown(pd, true, PrivateDnsStatus.OFF))
        assertTrue(SafeWebPolicy.isDown(pd, true, PrivateDnsStatus.UNSUPPORTED))
        assertFalse(SafeWebPolicy.isDown(pd, true, PrivateDnsStatus.UNKNOWN)) // no network: not knowing isn't failing
    }

    @Test fun cleanDropsStrictAndRequestsWhenOff() {
        val s = SafeWebPolicy.request(on.copy(strict = true), SafeWebChange.OFF, at(0.0), "a")
        val c = SafeWebPolicy.clean(s.copy(enabled = false))
        assertFalse(c.strict); assertTrue(c.pending.isEmpty())
        val dup = on.copy(pending = listOf(s.pending.first(), s.pending.first().copy(id = "b")))
        assertEquals(1, SafeWebPolicy.clean(dup).pending.size)
    }

    // ---- DownGate ----

    @Test fun downIsOnlyReportedAfterTheGracePeriod() {
        val g = DownGate(20_000)
        assertFalse(g.update(true, 1_000))
        assertFalse(g.update(true, 20_999))
        assertTrue(g.update(true, 21_000))
        assertTrue(g.update(true, 99_000))
    }

    @Test fun upIsReportedAtOnceAndRestartsTheGrace() {
        val g = DownGate(20_000)
        g.update(true, 0); assertTrue(g.update(true, 25_000))
        assertFalse(g.update(false, 25_100))
        assertFalse(g.update(true, 26_000)) // grace starts afresh
        assertTrue(g.update(true, 46_000))
    }

    @Test fun aFlickerNeverReachesTheGrace() {
        val g = DownGate(20_000)
        var t = 0L
        repeat(50) { g.update(true, t); t += 15_000; assertFalse(g.update(false, t)); t += 1_000 }
    }

    // ---- Private DNS reading ----

    @Test fun privateDnsStatusFromTheSettings() {
        val host = "family.adguard-dns.com"
        assertEquals(PrivateDnsStatus.OK, PrivateDnsCheckAlias.eval("hostname", "family.adguard-dns.com", host))
        assertEquals(PrivateDnsStatus.OK, PrivateDnsCheckAlias.eval("HOSTNAME", " Family.AdGuard-DNS.com. ", host))
        assertEquals(PrivateDnsStatus.WRONG, PrivateDnsCheckAlias.eval("hostname", "dns.google", host))
        assertEquals(PrivateDnsStatus.WRONG, PrivateDnsCheckAlias.eval("hostname", null, host))
        assertEquals(PrivateDnsStatus.WRONG, PrivateDnsCheckAlias.eval("hostname", "xfamily.adguard-dns.com", host))
        assertEquals(PrivateDnsStatus.OFF, PrivateDnsCheckAlias.eval("off", null, host))
        assertEquals(PrivateDnsStatus.OFF, PrivateDnsCheckAlias.eval("opportunistic", null, host))
        assertEquals(PrivateDnsStatus.UNKNOWN, PrivateDnsCheckAlias.eval(null, null, host))
        assertEquals(PrivateDnsStatus.UNKNOWN, PrivateDnsCheckAlias.eval("weird", null, host))
        assertEquals(PrivateDnsStatus.UNSUPPORTED, app.steadfast.launcher.safeweb.PrivateDnsCheck.evaluate("hostname", host, host, supported = false))
    }
}

private object PrivateDnsCheckAlias {
    fun eval(mode: String?, spec: String?, host: String) = app.steadfast.launcher.safeweb.PrivateDnsCheck.evaluate(mode, spec, host)
}
