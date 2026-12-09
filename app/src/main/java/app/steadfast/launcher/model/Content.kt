package app.steadfast.launcher.model

import kotlinx.serialization.Serializable

@Serializable
data class Task(
    val id: String,
    val text: String,
    val done: Boolean = false,
    /** Due date as epoch-day (local), or null. */
    val dueDay: Long? = null,
    val created: Long = 0,
)

@Serializable data class TaskList(val tasks: List<Task> = emptyList())

@Serializable
data class Note(
    val id: String,
    val title: String = "",
    val body: String = "",
    val pinned: Boolean = false,
    val updated: Long = 0,
) {
    val isBlank: Boolean get() = title.isBlank() && body.isBlank()
    val heading: String get() = title.ifBlank { body.lineSequence().firstOrNull { it.isNotBlank() }.orEmpty() }
    val preview: String get() = if (title.isBlank()) body.lineSequence().filter { it.isNotBlank() }.drop(1).firstOrNull().orEmpty()
        else body.lineSequence().firstOrNull { it.isNotBlank() }.orEmpty()
}

@Serializable data class NoteList(val notes: List<Note> = emptyList())

@Serializable enum class CardType { TODO, NOTES, TIMER }
@Serializable enum class LayoutMode { SCROLL, TABS }

@Serializable
data class CardPrefs(val type: CardType, val enabled: Boolean = true, val expanded: Boolean = false)

// ---------------- timers ----------------

@Serializable enum class TimerMode { STOPWATCH, TIMER, POMODORO }
@Serializable enum class PomoPhase { FOCUS, SHORT_BREAK, LONG_BREAK }

@Serializable
data class PomoPreset(val focusMin: Int, val shortMin: Int, val longMin: Int) {
    val label: String get() = "$focusMin/$shortMin"
}

@Serializable
data class TimerState(
    val mode: TimerMode = TimerMode.STOPWATCH,
    // stopwatch (wall-clock based so it survives process death)
    val swRunning: Boolean = false,
    val swStartedAt: Long = 0,
    val swAccumMs: Long = 0,
    /** Cumulative elapsed time at each lap. */
    val laps: List<Long> = emptyList(),
    // countdown timer
    val cdTotalMs: Long = 5 * 60_000L,
    val cdRunning: Boolean = false,
    val cdEndAt: Long = 0,
    val cdLeftMs: Long = 5 * 60_000L,
    // pomodoro
    val pomoPreset: PomoPreset = PomoPreset(25, 5, 15),
    val pomoPhase: PomoPhase = PomoPhase.FOCUS,
    /** 1-based index of the current focus round within the cycle. */
    val pomoRound: Int = 1,
    val pomoRunning: Boolean = false,
    val pomoEndAt: Long = 0,
    val pomoLeftMs: Long = 25 * 60_000L,
)
