package app.steadfast.launcher.timer

import app.steadfast.launcher.model.PomoPhase
import app.steadfast.launcher.model.PomoPreset
import app.steadfast.launcher.model.TimerState
import kotlin.math.max

/** What just finished, so callers can notify the user. */
sealed interface TimerEvent {
    data object CountdownDone : TimerEvent
    data class PomodoroPhaseDone(val finished: PomoPhase, val next: PomoPhase, val nextMs: Long) : TimerEvent
}

/** Pure timer logic: every function takes the current time explicitly so it is trivially testable. */
object TimerEngine {
    const val ROUNDS_BEFORE_LONG = 4
    val PRESETS = listOf(PomoPreset(25, 5, 15), PomoPreset(50, 10, 30), PomoPreset(90, 20, 30))

    // ---- stopwatch ----
    fun swElapsed(s: TimerState, now: Long): Long =
        s.swAccumMs + if (s.swRunning) max(0L, now - s.swStartedAt) else 0L

    fun swStart(s: TimerState, now: Long) = if (s.swRunning) s else s.copy(swRunning = true, swStartedAt = now)
    fun swPause(s: TimerState, now: Long) = if (!s.swRunning) s else s.copy(swRunning = false, swAccumMs = swElapsed(s, now))
    fun swReset(s: TimerState) = s.copy(swRunning = false, swStartedAt = 0, swAccumMs = 0, laps = emptyList())
    fun swLap(s: TimerState, now: Long) = if (!s.swRunning) s else s.copy(laps = s.laps + swElapsed(s, now))

    // ---- countdown ----
    fun cdRemaining(s: TimerState, now: Long): Long = if (s.cdRunning) max(0L, s.cdEndAt - now) else s.cdLeftMs

    fun cdSetDuration(s: TimerState, ms: Long): TimerState =
        if (s.cdRunning) s else s.copy(cdTotalMs = ms, cdLeftMs = ms)

    fun cdStart(s: TimerState, now: Long): TimerState =
        if (s.cdRunning || s.cdLeftMs <= 0) s else s.copy(cdRunning = true, cdEndAt = now + s.cdLeftMs)

    fun cdPause(s: TimerState, now: Long): TimerState =
        if (!s.cdRunning) s else s.copy(cdRunning = false, cdLeftMs = cdRemaining(s, now))

    fun cdReset(s: TimerState): TimerState = s.copy(cdRunning = false, cdLeftMs = s.cdTotalMs, cdEndAt = 0)

    // ---- pomodoro ----
    fun phaseMs(p: PomoPreset, phase: PomoPhase): Long = 60_000L * when (phase) {
        PomoPhase.FOCUS -> p.focusMin
        PomoPhase.SHORT_BREAK -> p.shortMin
        PomoPhase.LONG_BREAK -> p.longMin
    }

    fun pomoRemaining(s: TimerState, now: Long): Long = if (s.pomoRunning) max(0L, s.pomoEndAt - now) else s.pomoLeftMs

    fun pomoStart(s: TimerState, now: Long): TimerState =
        if (s.pomoRunning) s else s.copy(pomoRunning = true, pomoEndAt = now + s.pomoLeftMs)

    fun pomoPause(s: TimerState, now: Long): TimerState =
        if (!s.pomoRunning) s else s.copy(pomoRunning = false, pomoLeftMs = pomoRemaining(s, now))

    fun pomoReset(s: TimerState): TimerState =
        s.copy(pomoRunning = false, pomoPhase = PomoPhase.FOCUS, pomoRound = 1, pomoLeftMs = phaseMs(s.pomoPreset, PomoPhase.FOCUS), pomoEndAt = 0)

    fun pomoSetPreset(s: TimerState, preset: PomoPreset): TimerState =
        pomoReset(s.copy(pomoPreset = preset))

    /** Next phase after [phase] in round [round]. Returns (phase, round). */
    fun nextPhase(phase: PomoPhase, round: Int): Pair<PomoPhase, Int> = when (phase) {
        PomoPhase.FOCUS -> (if (round % ROUNDS_BEFORE_LONG == 0) PomoPhase.LONG_BREAK else PomoPhase.SHORT_BREAK) to round
        PomoPhase.SHORT_BREAK -> PomoPhase.FOCUS to round + 1
        PomoPhase.LONG_BREAK -> PomoPhase.FOCUS to 1
    }

    /** Skip to the next phase without waiting. Leaves the timer paused, ready to start. */
    fun pomoSkip(s: TimerState): TimerState {
        val (next, round) = nextPhase(s.pomoPhase, s.pomoRound)
        return s.copy(pomoRunning = false, pomoPhase = next, pomoRound = round, pomoLeftMs = phaseMs(s.pomoPreset, next), pomoEndAt = 0)
    }

    // ---- completion ----

    /** Advances any timers whose end time has passed. Returns the new state and what finished. */
    fun finishDue(s: TimerState, now: Long): Pair<TimerState, List<TimerEvent>> {
        var st = s
        val events = ArrayList<TimerEvent>(2)
        if (st.cdRunning && now >= st.cdEndAt) {
            st = st.copy(cdRunning = false, cdLeftMs = st.cdTotalMs, cdEndAt = 0)
            events += TimerEvent.CountdownDone
        }
        if (st.pomoRunning && now >= st.pomoEndAt) {
            val finished = st.pomoPhase
            val (next, round) = nextPhase(finished, st.pomoRound)
            val ms = phaseMs(st.pomoPreset, next)
            st = st.copy(pomoRunning = false, pomoPhase = next, pomoRound = round, pomoLeftMs = ms, pomoEndAt = 0)
            events += TimerEvent.PomodoroPhaseDone(finished, next, ms)
        }
        return st to events
    }

    /** Earliest moment any running timer ends, or null when nothing is running. */
    fun nextAlarmAt(s: TimerState): Long? =
        listOfNotNull(s.cdEndAt.takeIf { s.cdRunning }, s.pomoEndAt.takeIf { s.pomoRunning }).minOrNull()

    fun format(ms: Long, showCentis: Boolean = false): String {
        val total = max(0L, ms)
        val cs = total / 10 % 100
        val sec = total / 1000 % 60
        val min = total / 60_000 % 60
        val hr = total / 3_600_000
        val base = if (hr > 0) "%d:%02d:%02d".format(hr, min, sec) else "%02d:%02d".format(min, sec)
        return if (showCentis) "$base.%02d".format(cs) else base
    }
}
