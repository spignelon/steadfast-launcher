package app.steadfast.launcher.data

import app.steadfast.launcher.model.GuardSettings
import app.steadfast.launcher.model.Settings
import app.steadfast.launcher.model.Stamp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** A restore can only make the app guard stricter, and bad numbers in a hand-edited file are cleaned up. */
class GuardBackupTest {
    private val now = Stamp(1_700_000_000_000L, 5_000L, 1)
    private fun merge(cur: GuardSettings, back: GuardSettings, fresh: Boolean = false) =
        BackupCodec.merge(Settings(onboarded = true, guard = cur), Settings(onboarded = true, guard = back), now, fresh).guard

    @Test fun aRestoreCanSwitchTheGuardOnButNeverOff() {
        assertTrue(merge(GuardSettings(closeOthers = false), GuardSettings(closeOthers = true)).closeOthers)
        assertTrue(merge(GuardSettings(closeOthers = true), GuardSettings(closeOthers = false)).closeOthers)
    }

    @Test fun aRestoreCannotSwitchHandoffsOn() {
        assertFalse(merge(GuardSettings(allowHandoffs = false), GuardSettings(allowHandoffs = true)).allowHandoffs)
        assertFalse(merge(GuardSettings(allowHandoffs = true), GuardSettings(allowHandoffs = false)).allowHandoffs)
        assertTrue(merge(GuardSettings(allowHandoffs = true), GuardSettings(allowHandoffs = true)).allowHandoffs)
    }

    @Test fun theTimerLookAndDayStartComeFromTheBackup() {
        val g = merge(GuardSettings(), GuardSettings(timer = true, timerPkgs = setOf("a", "b"), timerColor = 0xE6FFFFFFL, dayStartMin = 240, timerX = 0.2f, timerY = 0.7f))
        assertTrue(g.timer); assertEquals(setOf("a", "b"), g.timerPkgs); assertEquals(0xE6FFFFFFL, g.timerColor); assertEquals(240, g.dayStartMin)
        assertEquals(0.2f, g.timerX, 0f); assertEquals(0.7f, g.timerY, 0f)
    }

    @Test fun aFreshInstallTakesTheBackupAsIs() {
        val g = merge(GuardSettings(), GuardSettings(closeOthers = true, allowHandoffs = true), fresh = true)
        assertTrue(g.closeOthers); assertTrue(g.allowHandoffs)
    }

    @Test fun badValuesAreCleanedUp() {
        val g = BackupCodec.sanitize(Settings(guard = GuardSettings(dayStartMin = 99_999, timerX = Float.NaN, timerY = -3f))).guard
        assertEquals(24 * 60 - 1, g.dayStartMin)
        assertEquals(1f, g.timerX, 0f)
        assertEquals(0f, g.timerY, 0f)
        assertEquals(0, BackupCodec.sanitize(Settings(guard = GuardSettings(dayStartMin = -5))).guard.dayStartMin)
    }

    @Test fun anOldBackupWithoutGuardSettingsStillLoads() {
        val old = BackupCodec.encode(app.steadfast.launcher.data.Backup()).replace(Regex("\"guard\"\\s*:\\s*\\{[^}]*\\}\\s*,?"), "")
        val r = BackupCodec.decode(old) as BackupResult.Ok
        assertFalse(r.backup.settings.guard.any)
    }

    @Test fun theSettingsRoundTripThroughJson() {
        val g = GuardSettings(true, true, true, setOf("x"), 0xE63DDC97L, 0.25f, 0.5f, 270)
        val text = BackupCodec.encode(Backup(settings = Settings(guard = g)))
        assertEquals(g, (BackupCodec.decode(text) as BackupResult.Ok).backup.settings.guard)
    }
}
