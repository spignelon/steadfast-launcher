package app.steadfast.launcher.data

import app.steadfast.launcher.model.AppRef
import app.steadfast.launcher.model.Settings

/** Search over the apps in your groups only. Steadfast is not a way to reach apps you didn't choose. */
object HomeSearch {
    data class Hit(val app: AppRef, val label: String, val score: Int)

    /**
     * The apps of every group, the one showing now first, each app once. With focus mode on, an app its group hides is left
     * out; an app in two groups follows the one showing now, or else the first that holds it.
     */
    fun apps(s: Settings): List<AppRef> =
        (listOf(s.profile) + s.profiles.filter { it.id != s.profile.id })
            .flatMap { g -> g.apps.map { it to (it.key in g.distractingKeys) } }
            .distinctBy { it.first.key }
            .filterNot { s.focusMode && it.second }
            .map { it.first }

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
