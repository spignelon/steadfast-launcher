package app.steadfast.launcher.guard

/**
 * Remembers when each app was last closed, so a second way of noticing an app (see GuardService.onContentChanged) neither
 * closes it again while its window is still going away, nor keeps throwing the user home over an app that keeps coming back
 * (a picture-in-picture video, an overlay).
 */
class CloseLog {
    private class Entry(var at: Long, var count: Int)
    private val entries = HashMap<String, Entry>()

    /** Notes that [pkg] was closed at [now] (uptime ms). */
    fun record(pkg: String, now: Long) {
        val e = entries.getOrPut(pkg) { Entry(now, 0) }
        if (now - e.at > QUIET_MS) e.count = 0
        if (e.count == 0 || now - e.at > SETTLE_MS) e.count++
        e.at = now
    }

    /** True when the second way of noticing may close [pkg] now. */
    fun mayCloseAgain(pkg: String, now: Long): Boolean {
        val e = entries[pkg] ?: return true
        if (now - e.at < SETTLE_MS) return false
        if (e.count >= RUN && now - e.at < QUIET_MS) return false
        return true
    }

    companion object {
        /** An app that was just closed may still be tearing its window down. */
        const val SETTLE_MS = 2_500L
        /** Closed this many times in a row (each apart by more than [SETTLE_MS]) and it is left alone for [QUIET_MS]. */
        const val RUN = 3
        const val QUIET_MS = 30_000L
    }
}
