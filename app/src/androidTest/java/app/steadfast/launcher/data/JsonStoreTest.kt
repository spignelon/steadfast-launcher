package app.steadfast.launcher.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import app.steadfast.launcher.model.TimerState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import java.io.File
import java.util.UUID

/** The settings, tasks and notes all live in JsonStore files, so a bad file must never lose the app or block saving. */
class JsonStoreTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val name = "test-" + UUID.randomUUID()
    private val file get() = File(context.filesDir, "datastore/$name.json")
    private fun store() = JsonStore(context, name, TimerState.serializer(), TimerState())

    @Before fun clean() { file.delete() }
    @After fun cleanup() { file.delete(); File(context.filesDir, "datastore/$name.corrupt.json").delete() }

    @Test fun startsWithTheDefault() = runBlocking {
        assertEquals(TimerState(), store().data.first())
    }

    @Test fun savesAndReadsBack() = runBlocking {
        val s = store()
        s.update { it.copy(swAccumMs = 1234, laps = listOf(1L, 2L)) }
        assertEquals(1234L, s.data.first().swAccumMs)
        assertEquals(listOf(1L, 2L), s.data.first().laps)
        assertEquals(true, file.readText().contains("1234"))
    }

    @Test fun aNewStoreOnTheSameFileSeesTheSavedValue() = runBlocking {
        val first = store()
        first.update { it.copy(swAccumMs = 77) }
        file.parentFile!!.mkdirs()
        // A second store on the same file would be refused while the first is alive, so read the file as a restart would.
        val text = file.readText()
        assertEquals(77L, AppJson.decodeFromString(TimerState.serializer(), text).swAccumMs)
    }

    @Test fun aCorruptFileIsReplacedByTheDefaultAndSavingStillWorks() = runBlocking {
        file.parentFile!!.mkdirs()
        file.writeText("{ this is not json ")
        val s = store()
        assertEquals(TimerState(), s.data.first())
        s.update { it.copy(swAccumMs = 5) }
        assertEquals(5L, s.data.first().swAccumMs)
        // The unreadable file is kept for recovery rather than silently destroyed.
        assertEquals("{ this is not json ", File(context.filesDir, "datastore/$name.corrupt.json").readText())
    }

    @Test fun aValueOfTheWrongTypeFromAnotherVersionIsCorruptionToo() = runBlocking {
        file.parentFile!!.mkdirs()
        file.writeText("""{"swAccumMs":"not a number"}""")
        assertEquals(TimerState(), store().data.first())
    }

    @Test fun anEmptyFileIsTheDefault() = runBlocking {
        file.parentFile!!.mkdirs()
        file.writeText("   ")
        assertEquals(TimerState(), store().data.first())
    }

    @Test fun keysFromANewerVersionAreIgnored() = runBlocking {
        file.parentFile!!.mkdirs()
        file.writeText("""{"swAccumMs":9,"fromTheFuture":[1,2,3]}""")
        assertEquals(9L, store().data.first().swAccumMs)
    }

    @Test fun parallelUpdatesDontLoseWrites() = runBlocking {
        val s = store()
        (1..50).map { async(Dispatchers.Default) { s.update { it.copy(swAccumMs = it.swAccumMs + 1) } } }.awaitAll()
        assertEquals(50L, s.data.first().swAccumMs)
    }
}
