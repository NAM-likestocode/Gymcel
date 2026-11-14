package app.gymcel

import app.gymcel.data.DurableFile
import app.gymcel.data.Store
import app.gymcel.data.StoreJson
import app.gymcel.domain.FieldKey
import app.gymcel.domain.HistoryData
import app.gymcel.domain.LibraryData
import app.gymcel.domain.Logic
import app.gymcel.domain.Screen
import app.gymcel.domain.SessionData
import app.gymcel.domain.StartSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files

class PersistenceTest {
    private lateinit var dir: File
    private val scopes = mutableListOf<CoroutineScope>()

    @Before fun setUp() { dir = Files.createTempDirectory("gymcel").toFile() }

    @After fun tearDown() {
        scopes.forEach { it.cancel() }
        dir.deleteRecursively()
    }

    private fun store(): Store = Store(dir, CoroutineScope(SupervisorJob()).also { scopes += it })

    @Test fun durableFileRoundTrip() {
        val f = DurableFile(dir, "x.json")
        f.write("one")
        f.write("two")
        assertEquals("two", f.read { it })
        assertEquals("one", File(dir, "x.json.prev").readText())
    }

    @Test fun crashBetweenRenamesRecoversFromTmp() {
        val f = DurableFile(dir, "x.json")
        f.write("""{"v":1}""")
        // Simulate: new data fully written + synced to tmp, main already moved to prev, then the process died.
        File(dir, "x.json").renameTo(File(dir, "x.json.prev"))
        File(dir, "x.json.tmp").writeText("""{"v":2}""")
        assertEquals("""{"v":2}""", f.read { StoreJson.parseToJsonElement(it).toString() })
        assertTrue(File(dir, "x.json").exists()) // repaired
    }

    @Test fun tornWriteFallsBackToPrevious() {
        val f = DurableFile(dir, "x.json")
        f.write("""{"v":1}""")
        f.write("""{"v":2}""")
        File(dir, "x.json").writeText("""{"v":""") // corrupted main
        File(dir, "x.json.tmp").writeText("""{"v":3""") // half-written tmp
        assertEquals("""{"v":1}""", f.read { StoreJson.parseToJsonElement(it).toString() })
        assertTrue(dir.listFiles()!!.any { it.name.startsWith("x.json.corrupt-") })
    }

    @Test fun firstRunSeedsRoutinesAndPersistsThem() {
        val s = store()
        assertEquals(listOf("Full Body", "FBEOD"), s.state.library.workouts.map { it.name })
        assertEquals(listOf(11, 15), s.state.library.workouts.map { it.exercises.size })
        assertEquals("full_body", s.state.library.defaultId)
        assertTrue(File(dir, "library.json").exists())
        assertEquals(2, store().state.library.workouts.size)
    }

    @Test fun activeWorkoutSurvivesProcessDeath() {
        val s1 = store()
        s1.dispatch { Logic.requestStart(it, StartSource.FromRoutine("fbeod"), 1000L) }
        val e = s1.state.session.active!!.exercises[0]
        s1.dispatch { Logic.activeCell(it, e.key, e.sets[0].id, FieldKey.WEIGHT, "105") }
        s1.dispatch { Logic.complete(it, 2000L) }
        s1.dispatch { Logic.selNote(it, "felt heavy") }
        s1.flush()

        val s2 = store()
        assertEquals(Screen.ACTIVE, s2.state.session.screen)
        assertEquals(s1.state.session, s2.state.session)
        val a = s2.state.session.active!!
        assertEquals(1000L, a.start)
        assertEquals(105.0, a.exercises[0].sets[0].v.weight!!, 0.0)
        assertNotNull(s2.state.session.rest)
        assertEquals("felt heavy", a.exercises[0].sets[1].note)
    }

    @Test fun backgroundWriterPersistsWithoutExplicitFlush() {
        val s1 = store()
        s1.dispatch { Logic.requestStart(it, StartSource.Empty, 5L) }
        val deadline = System.currentTimeMillis() + 5000
        var ok = false
        while (System.currentTimeMillis() < deadline) {
            val txt = File(dir, "session.json").takeIf { it.exists() }?.readText()
            if (txt != null && StoreJson.decodeFromString(SessionData.serializer(), txt).active != null) { ok = true; break }
            Thread.sleep(10)
        }
        assertTrue("session was not written in the background", ok)
    }

    @Test fun corruptSessionDoesNotTakeLibraryDown() {
        store().flush()
        File(dir, "session.json").writeText("garbage{{{")
        File(dir, "session.json.prev").delete()
        val s = store()
        assertEquals(2, s.state.library.workouts.size)
        assertEquals(Screen.HOME, s.state.session.screen)
    }

    @Test fun unknownFieldsFromNewerVersionsAreIgnored() {
        val lib = StoreJson.encodeToString(LibraryData.serializer(), demoLibrary())
        File(dir, "library.json").writeText(lib.replaceFirst("{", """{"futureThing":[1,2,3],"""))
        val s = store()
        assertEquals(4, s.state.library.workouts.size)
    }

    @Test fun danglingSessionIsRepairedOnLoad() {
        File(dir, "library.json").writeText(StoreJson.encodeToString(LibraryData.serializer(), demoLibrary()))
        File(dir, "history.json").writeText(StoreJson.encodeToString(HistoryData.serializer(), HistoryData()))
        File(dir, "session.json").writeText(StoreJson.encodeToString(SessionData.serializer(), SessionData(screen = Screen.HIST_DETAIL, histId = "nope")))
        val s = store()
        assertEquals(Screen.HISTORY, s.state.session.screen)
        assertNull(s.state.session.active)
    }
}
