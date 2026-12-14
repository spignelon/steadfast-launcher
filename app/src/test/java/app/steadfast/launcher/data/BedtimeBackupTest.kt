package app.steadfast.launcher.data

import app.steadfast.launcher.model.AppRef
import app.steadfast.launcher.model.BedtimeSettings
import app.steadfast.launcher.model.ProfileSchedule
import app.steadfast.launcher.model.Settings
import app.steadfast.launcher.model.Stamp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** A restore can't shorten or end a bedtime that is already on, and a hand-edited file is cleaned up. */
class BedtimeBackupTest {
    private val now = Stamp(1_700_000_000_000L, 5_000L, 1)
    private fun merge(cur: BedtimeSettings, back: BedtimeSettings, fresh: Boolean = false) =
        BackupCodec.merge(Settings(onboarded = true, bedtime = cur), Settings(onboarded = true, bedtime = back), now, fresh).bedtime

    private val on = BedtimeSettings(true, ProfileSchedule(ProfileSchedule.ALL_DAYS, 23 * 60, 7 * 60))
    private val other = BedtimeSettings(true, ProfileSchedule(ProfileSchedule.WEEKDAYS, 60, 5 * 60), listOf(AppRef("pay", "pay.Main", 0, "Pay")))

    @Test fun aBedtimeAlreadyOnIsKeptAsItIs() {
        assertEquals(on, merge(on, other))
        assertEquals(on, merge(on, BedtimeSettings()))
    }

    @Test fun aBackupCanSwitchBedtimeOnWhenItWasOff() {
        val m = merge(BedtimeSettings(), other)
        assertTrue(m.enabled)
        assertEquals(other.schedule, m.schedule)
    }

    @Test fun aBackupWithBedtimeOffLeavesItOff() = assertFalse(merge(BedtimeSettings(), BedtimeSettings()).enabled)

    @Test fun aFreshInstallTakesTheBackup() = assertEquals(other, merge(BedtimeSettings(), other, fresh = true))

    @Test fun badValuesAreCleanedUp() {
        val b = BackupCodec.sanitize(Settings(bedtime = BedtimeSettings(true, ProfileSchedule(0xFFFF, -9, 50_000), List(5) { AppRef("p$it", "c", 0, "l") }))).bedtime
        assertEquals(ProfileSchedule.ALL_DAYS, b.schedule.days)
        assertEquals(0, b.schedule.startMin)
        assertEquals(24 * 60 - 1, b.schedule.endMin)
        assertEquals(BedtimeSettings.MAX_EXTRA, b.extraApps.size)
    }

    @Test fun anOldBackupWithoutBedtimeStillLoads() {
        val old = BackupCodec.encode(Backup()).replace(Regex("\"bedtime\"\\s*:\\s*\\{.*?\\}\\s*\\}\\s*,?"), "")
        val r = BackupCodec.decode(old) as BackupResult.Ok
        assertFalse(r.backup.settings.bedtime.enabled)
    }
}
