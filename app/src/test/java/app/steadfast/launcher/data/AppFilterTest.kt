package app.steadfast.launcher.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.kxml2.io.KXmlParser
import java.io.StringReader

class AppFilterTest {
    private fun parse(xml: String) = AppFilter.parse(KXmlParser().apply { setInput(StringReader(xml)) })

    @Test fun mapsComponentsToDrawables() {
        val map = parse(
            """<resources>
                 <iconback img1="back"/>
                 <item component="ComponentInfo{com.google.android.apps.maps/com.google.android.maps.MapsActivity}" drawable="maps"/>
                 <item component="ComponentInfo{com.android.chrome/com.google.android.apps.chrome.Main}" drawable="chrome"/>
               </resources>""",
        )
        assertEquals(2, map.size)
        assertEquals("maps", map["com.google.android.apps.maps/com.google.android.maps.MapsActivity"])
        assertEquals("chrome", map["com.android.chrome/com.google.android.apps.chrome.Main"])
    }

    @Test fun expandsRelativeClassNames() {
        val map = parse("""<resources><item component="ComponentInfo{com.a/.Main}" drawable="a"/></resources>""")
        assertEquals("a", map["com.a/com.a.Main"])
    }

    @Test fun firstEntryWinsAndBadEntriesAreSkipped() {
        val map = parse(
            """<resources>
                 <item component="ComponentInfo{com.a/com.a.Main}" drawable="first"/>
                 <item component="ComponentInfo{com.a/com.a.Main}" drawable="second"/>
                 <item component="garbage" drawable="x"/>
                 <item component="ComponentInfo{com.b/com.b.Main}"/>
                 <item drawable="y"/>
               </resources>""",
        )
        assertEquals(1, map.size)
        assertEquals("first", map["com.a/com.a.Main"])
    }

    @Test fun emptyOrUnrelatedFilesGiveNothing() {
        assertTrue(parse("<resources/>").isEmpty())
        assertTrue(parse("""<resources><calendar component="ComponentInfo{a/b}" prefix="x"/></resources>""").isEmpty())
    }

    @Test fun normalizeRejectsMalformedComponents() {
        assertNull(AppFilter.normalize("nothing"))
        assertNull(AppFilter.normalize("ComponentInfo{/Main}"))
        assertNull(AppFilter.normalize("ComponentInfo{pkg/}"))
        assertEquals("p/p.C", AppFilter.normalize("  ComponentInfo{p/.C}  "))
    }
}
