package app.steadfast.launcher.data

import app.steadfast.launcher.model.PendingSafeWeb
import app.steadfast.launcher.model.SafeWebChange
import app.steadfast.launcher.model.SafeWebLevel
import app.steadfast.launcher.model.SafeWebMethod
import app.steadfast.launcher.model.SafeWebSettings
import app.steadfast.launcher.model.Settings
import app.steadfast.launcher.model.Stamp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** A restore can never weaken Safe web, and cannot bring another phone's waiting clocks or Strict with it. */
class SafeWebBackupTest {
    private val now = Stamp(1_700_000_000_000L, 5_000L, 1)
    private fun merge(cur: SafeWebSettings, back: SafeWebSettings, fresh: Boolean = false) =
        BackupCodec.merge(Settings(onboarded = true, safeWeb = cur), Settings(onboarded = true, safeWeb = back), now, fresh).safeWeb

    private val on = SafeWebSettings(enabled = true, level = SafeWebLevel.FAMILY, method = SafeWebMethod.LOCAL_VPN)
    private val weaker = SafeWebSettings(enabled = true, level = SafeWebLevel.ADULT_ONLY, method = SafeWebMethod.PRIVATE_DNS)
    private val ancient = Stamp(1L, 1L, 0)

    @Test fun safeWebAlreadyOnIsKeptAsItIs() {
        assertEquals(on, merge(on, weaker))
        assertEquals(on, merge(on, SafeWebSettings()))
    }

    @Test fun waitingRequestsOnThisPhoneSurviveARestore() {
        val cur = on.copy(pending = listOf(PendingSafeWeb("a", SafeWebChange.OFF, now)))
        assertEquals(cur, merge(cur, SafeWebSettings()))
    }

    @Test fun aBackupCanSwitchSafeWebOn() {
        val m = merge(SafeWebSettings(), weaker)
        assertTrue(m.enabled); assertEquals(SafeWebLevel.ADULT_ONLY, m.level); assertEquals(SafeWebMethod.PRIVATE_DNS, m.method)
    }

    @Test fun aBackupWithSafeWebOffLeavesItOff() = assertFalse(merge(SafeWebSettings(), SafeWebSettings()).enabled)

    @Test fun aRestoreOnAnExistingInstallNeverBringsRequestsOrStrict() {
        // An old, hand-edited "ready" request must not become a way out, and Strict is the device's own state.
        val back = on.copy(strict = true, pending = listOf(PendingSafeWeb("old", SafeWebChange.OFF, ancient)))
        val m = merge(SafeWebSettings(), back)
        assertTrue(m.enabled); assertEquals(emptyList<PendingSafeWeb>(), m.pending); assertFalse(m.strict)
    }

    @Test fun aFreshInstallRestartsEveryWaitAndNeverTakesStrict() {
        val back = on.copy(strict = true, pending = listOf(PendingSafeWeb("old", SafeWebChange.OFF, ancient)))
        val m = merge(SafeWebSettings(), back, fresh = true)
        assertTrue(m.enabled); assertFalse(m.strict)
        assertEquals(listOf(now), m.pending.map { it.requestedAt })
        assertEquals(SafeWebPolicy.Phase.WAITING, SafeWebPolicy.phase(m.pending.single(), now))
    }

    @Test fun badFilesAreCleanedUp() {
        val dirty = SafeWebSettings(enabled = false, strict = true, pending = listOf(PendingSafeWeb("x", SafeWebChange.OFF, now)))
        assertEquals(SafeWebSettings(), BackupCodec.sanitize(Settings(safeWeb = dirty)).safeWeb)
        val dup = on.copy(pending = List(6) { PendingSafeWeb("p$it", SafeWebChange.OFF, now) })
        assertEquals(1, BackupCodec.sanitize(Settings(safeWeb = dup)).safeWeb.pending.size)
    }

    @Test fun anOldBackupWithoutSafeWebStillLoads() {
        val old = BackupCodec.encode(Backup()).replace(Regex("\"safeWeb\"\\s*:\\s*\\{[^}]*(\\[[^\\]]*\\])?[^}]*\\}\\s*,?"), "")
        val r = BackupCodec.decode(old) as BackupResult.Ok
        assertFalse(r.backup.settings.safeWeb.enabled)
    }
}
