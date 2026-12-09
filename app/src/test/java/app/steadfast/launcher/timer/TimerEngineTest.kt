package app.steadfast.launcher.timer

import app.steadfast.launcher.model.PomoPhase
import app.steadfast.launcher.model.PomoPreset
import app.steadfast.launcher.model.TimerState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TimerEngineTest {
    private val t0 = 1_000_000L

    @Test fun stopwatch_accumulatesAcrossPauses() {
        var s = TimerEngine.swStart(TimerState(), t0)
        s = TimerEngine.swPause(s, t0 + 5_000)
        assertEquals(5_000L, TimerEngine.swElapsed(s, t0 + 60_000)) // paused: no growth
        s = TimerEngine.swStart(s, t0 + 10_000)
        assertEquals(8_000L, TimerEngine.swElapsed(s, t0 + 13_000))
    }

    @Test fun stopwatch_lapsAreCumulative_andResetClears() {
        var s = TimerEngine.swStart(TimerState(), t0)
        s = TimerEngine.swLap(s, t0 + 2_000)
        s = TimerEngine.swLap(s, t0 + 7_000)
        assertEquals(listOf(2_000L, 7_000L), s.laps)
        s = TimerEngine.swReset(s)
        assertTrue(s.laps.isEmpty()); assertEquals(0L, TimerEngine.swElapsed(s, t0 + 9_000))
    }

    @Test fun countdown_pauseKeepsRemaining() {
        var s = TimerEngine.cdSetDuration(TimerState(), 60_000)
        s = TimerEngine.cdStart(s, t0)
        s = TimerEngine.cdPause(s, t0 + 20_000)
        assertEquals(40_000L, TimerEngine.cdRemaining(s, t0 + 99_000))
    }

    @Test fun countdown_finishesOnce_andResets() {
        var s = TimerEngine.cdStart(TimerEngine.cdSetDuration(TimerState(), 10_000), t0)
        val (early, e1) = TimerEngine.finishDue(s, t0 + 9_999)
        assertTrue(e1.isEmpty()); assertTrue(early.cdRunning)
        val (done, e2) = TimerEngine.finishDue(s, t0 + 10_000)
        assertEquals(listOf<TimerEvent>(TimerEvent.CountdownDone), e2)
        assertFalse(done.cdRunning); assertEquals(10_000L, done.cdLeftMs)
        assertTrue(TimerEngine.finishDue(done, t0 + 20_000).second.isEmpty()) // idempotent
    }

    @Test fun cannotStartCountdownAtZero() {
        val s = TimerEngine.cdSetDuration(TimerState(), 0)
        assertFalse(TimerEngine.cdStart(s, t0).cdRunning)
    }

    @Test fun pomodoro_cycleWithLongBreakAfterFourRounds() {
        var phase = PomoPhase.FOCUS; var round = 1
        val seen = ArrayList<PomoPhase>()
        repeat(8) {
            val (p, r) = TimerEngine.nextPhase(phase, round); phase = p; round = r; seen += p
        }
        assertEquals(
            listOf(
                PomoPhase.SHORT_BREAK, PomoPhase.FOCUS, PomoPhase.SHORT_BREAK, PomoPhase.FOCUS,
                PomoPhase.SHORT_BREAK, PomoPhase.FOCUS, PomoPhase.LONG_BREAK, PomoPhase.FOCUS,
            ), seen,
        )
        assertEquals(1, round) // cycle restarted after the long break
    }

    @Test fun pomodoro_finishAdvancesAndWaitsForStart() {
        var s = TimerEngine.pomoSetPreset(TimerState(), PomoPreset(25, 5, 15))
        s = TimerEngine.pomoStart(s, t0)
        val (next, events) = TimerEngine.finishDue(s, t0 + 25 * 60_000L)
        val ev = events.single() as TimerEvent.PomodoroPhaseDone
        assertEquals(PomoPhase.FOCUS, ev.finished); assertEquals(PomoPhase.SHORT_BREAK, ev.next)
        assertFalse(next.pomoRunning); assertEquals(5 * 60_000L, next.pomoLeftMs)
    }

    @Test fun pomodoro_skipAndReset() {
        var s = TimerEngine.pomoSkip(TimerState())
        assertEquals(PomoPhase.SHORT_BREAK, s.pomoPhase)
        s = TimerEngine.pomoReset(s)
        assertEquals(PomoPhase.FOCUS, s.pomoPhase); assertEquals(1, s.pomoRound)
    }

    @Test fun nextAlarm_isEarliestRunningTimer() {
        assertNull(TimerEngine.nextAlarmAt(TimerState()))
        val s = TimerState(cdRunning = true, cdEndAt = 500, pomoRunning = true, pomoEndAt = 300)
        assertEquals(300L, TimerEngine.nextAlarmAt(s))
    }

    @Test fun format_variants() {
        assertEquals("00:05", TimerEngine.format(5_000))
        assertEquals("25:00", TimerEngine.format(25 * 60_000L))
        assertEquals("1:01:01", TimerEngine.format(3_661_000))
        assertEquals("00:01.50", TimerEngine.format(1_500, showCentis = true))
    }
}
