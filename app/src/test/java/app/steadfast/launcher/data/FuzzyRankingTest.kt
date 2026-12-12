package app.steadfast.launcher.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FuzzyRankingTest {
    @Test fun emptyQueryMatchesEverythingEqually() {
        assertEquals(0, Fuzzy.score("Chrome", ""))
        assertEquals(0, Fuzzy.score("Chrome", "   "))
    }

    @Test fun noMatchIsMinusOne() {
        assertEquals(-1, Fuzzy.score("Chrome", "zzz"))
        assertEquals(-1, Fuzzy.score("Chrome", "chromes")) // longer than the label
    }

    @Test fun rankingGoesExactPrefixWordStartSubstringSubsequence() {
        val exact = Fuzzy.score("Maps", "maps")
        val prefix = Fuzzy.score("Maps Go", "maps")
        val word = Fuzzy.score("Google Maps", "maps")
        val sub = Fuzzy.score("Gmapsx", "maps")
        val subseq = Fuzzy.score("Mobile Apps", "maps")
        assertTrue("$exact $prefix $word $sub $subseq", exact > prefix && prefix > word && word > sub && sub > subseq)
        assertTrue(subseq > 0)
    }

    @Test fun caseAndSurroundingSpacesDontMatter() {
        assertEquals(Fuzzy.score("YouTube Music", "ytm"), Fuzzy.score("youtube music", "  YTM "))
        assertTrue(Fuzzy.score("YouTube Music", "ytm") > 0)
    }

    @Test fun shorterLabelsRankHigherForTheSamePrefix() {
        assertTrue(Fuzzy.score("Clock", "c") > Fuzzy.score("Calculator Plus Pro", "c"))
    }

    @Test fun neverThrowsOnOddInput() {
        for (q in listOf("%", "\u0000", "🙂", "a".repeat(500), "[", "\\")) {
            for (l in listOf("", "x", "App 🙂", "a".repeat(500))) Fuzzy.score(l, q)
        }
    }
}
