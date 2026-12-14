package app.steadfast.launcher.data

import app.steadfast.launcher.model.BedtimeSettings
import app.steadfast.launcher.model.ProfileSchedule
import app.steadfast.launcher.ui.settings.bedtimeChangeNote
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDateTime

/** What the Bedtime page tells the user about changing it. */
class BedtimePageNoteTest {
    private val b = BedtimeSettings(true, ProfileSchedule(ProfileSchedule.ALL_DAYS, 23 * 60, 7 * 60))
    private fun at(h: Int, m: Int = 0) = LocalDateTime.of(2026, 12, 14, h, m)

    @Test fun noNoteWhenOffOrFarFromBedtime() {
        assertNull(bedtimeChangeNote(b.copy(enabled = false), at(23, 30)))
        assertNull(bedtimeChangeNote(b, at(12)))
    }

    @Test fun theHourBeforeSaysOnlyStricter() = assertEquals(
        "Bedtime starts at 23:00. Until it ends you can only make it stricter.", bedtimeChangeNote(b, at(22, 15)),
    )

    @Test fun duringBedtimeSaysNothingCanChange() = assertEquals(
        "Bedtime is on until 07:00. Nothing can be changed until it ends.", bedtimeChangeNote(b, at(23, 30)),
    )
}
