package app.steadfast.launcher.data

/** Tiny fuzzy matcher for app search. Returns -1 when there is no match, higher is better. */
object Fuzzy {
    fun score(label: String, query: String): Int {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return 0
        val l = label.lowercase()
        if (l == q) return 1000
        if (l.startsWith(q)) return 900 - (l.length - q.length).coerceAtMost(100)
        val words = l.split(' ', '-', '_', '.')
        if (words.any { it.startsWith(q) }) return 800 - l.indexOf(q).coerceAtLeast(0).coerceAtMost(100)
        val idx = l.indexOf(q)
        if (idx >= 0) return 700 - idx.coerceAtMost(100)
        // subsequence match ("ytm" -> "YouTube Music")
        var qi = 0
        var gaps = 0
        var last = -1
        for (i in l.indices) {
            if (qi < q.length && l[i] == q[qi]) {
                if (last >= 0 && i - last > 1) gaps++
                last = i
                qi++
            }
        }
        return if (qi == q.length) (500 - gaps * 20 - (l.length - q.length)).coerceAtLeast(1) else -1
    }
}
