package app.steadfast.launcher.data

/** Spells the time out in words ("quarter past six"). Pure, so it is unit tested. English only for now. */
object WordClock {
    private val numbers = listOf(
        "twelve", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten", "eleven",
    )

    private fun hourWord(h24: Int) = numbers[((h24 % 12) + 12) % 12]

    /** Returns the lines to show, e.g. ["quarter past", "six"], ["ten", "to", "seven"] or ["six", "o'clock"]. */
    fun lines(hour24: Int, minute: Int): List<String> {
        val h = hour24.mod(24)
        val m = minute.mod(60)
        // Round to the nearest five so the clock reads like a person would say it.
        val r = ((m + 2) / 5) * 5
        val hh = if (r >= 60) h + 1 else h
        val mm = r % 60
        val next = hourWord(hh + 1)
        val cur = hourWord(hh)
        return when {
            mm == 0 && hh % 24 == 0 -> listOf("midnight")
            mm == 0 && hh % 24 == 12 -> listOf("noon")
            mm == 0 -> listOf(cur, "o'clock")
            mm == 15 -> listOf("quarter", "past", cur)
            mm == 30 -> listOf("half", "past", cur)
            mm == 45 -> listOf("quarter", "to", next)
            mm < 30 -> listOf(numberWord(mm), "past", cur)
            else -> listOf(numberWord(60 - mm), "to", next)
        }
    }

    private fun numberWord(minutes: Int) = when (minutes) {
        5 -> "five"
        10 -> "ten"
        20 -> "twenty"
        25 -> "twenty five"
        else -> minutes.toString()
    }

    fun text(hour24: Int, minute: Int): String = lines(hour24, minute).joinToString(" ")
}
