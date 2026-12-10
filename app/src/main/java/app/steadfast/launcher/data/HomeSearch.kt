package app.steadfast.launcher.data

import app.steadfast.launcher.model.AppRef

/** Search over the apps on the home screen only. Steadfast is not a way to reach apps you didn't choose. */
object HomeSearch {
    data class Hit(val app: AppRef, val label: String, val score: Int)

    /** [home] is the list to search, [labelOf] gives the name shown for an app (its custom rename, if any). */
    fun search(home: List<AppRef>, query: String, labelOf: (AppRef) -> String = { it.label }): List<Hit> {
        val hits = home.mapNotNull { a ->
            val label = labelOf(a)
            val s = Fuzzy.score(label, query)
            if (s >= 0) Hit(a, label, s) else null
        }
        return if (query.isBlank()) hits.sortedBy { it.label.lowercase() } else hits.sortedByDescending { it.score }
    }
}
