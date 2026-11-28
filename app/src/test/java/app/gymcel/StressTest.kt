package app.gymcel

import app.gymcel.data.Store
import app.gymcel.data.StoreJson
import app.gymcel.domain.AppState
import app.gymcel.domain.Effort
import app.gymcel.domain.FieldKey
import app.gymcel.domain.HistExercise
import app.gymcel.domain.HistSet
import app.gymcel.domain.HistoryData
import app.gymcel.domain.HistoryEntry
import app.gymcel.domain.LIB
import app.gymcel.domain.LibraryData
import app.gymcel.domain.Logic
import app.gymcel.domain.MUSCLES
import app.gymcel.domain.Screen
import app.gymcel.domain.SessionData
import app.gymcel.domain.SetValues
import app.gymcel.domain.SheetMode
import app.gymcel.domain.StartSource
import app.gymcel.domain.WeightUnit

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File
import java.nio.file.Files
import kotlin.random.Random

/**
 * Throws long random sequences of user actions (including stale ids, double taps, junk input and
 * process restarts) at the app logic and checks it never crashes or ends up inconsistent.
 */
class StressTest {
    private val junk = listOf("", " ", "0", "-5", "abc", "9999999999999", "1e309", "NaN", "5:30", "12,5", "  7 ", ":", "1:2:3", "∞", "٣", "0.0001", ".")

    private fun randomAction(r: Random, s: AppState, clock: Long): Pair<String, (AppState) -> AppState> {
        val a = s.session.active
        val exKeys = (a?.exercises?.map { it.key } ?: emptyList()) + "stale-key"
        val ex = a?.exercises?.randomOrNull(r)
        val setIds = (ex?.sets?.map { it.id } ?: emptyList()) + "stale-set"
        val dr = s.session.draft
        val dex = dr?.exercises?.randomOrNull(r)
        val dKeys = (dr?.exercises?.map { it.key } ?: emptyList()) + "stale-key"
        val histIds = s.history.entries.map { it.id } + "stale-hist"
        val routineIds = s.library.workouts.map { it.id } + "stale-routine"
        val exKey = ex?.key ?: exKeys.random(r)
        val all: List<Pair<String, (AppState) -> AppState>> = listOf(
            "go" to { x -> Logic.go(x, Screen.entries.random(r)) },
            "drawer" to { x -> Logic.openDrawer(x, r.nextBoolean()) },
            "back" to { x -> Logic.back(x) ?: x },
            "press" to { x -> Logic.pressWorkout(x) },
            "launch" to { x -> Logic.launchComplete(x, clock) },
            "start" to { x ->
                Logic.requestStart(x, listOf(StartSource.FromRoutine(routineIds.random(r)), StartSource.FromProgram("p" + r.nextInt(6)), StartSource.FromHistory(histIds.random(r)), StartSource.Empty).random(r), clock)
            },
            "complete" to { x -> Logic.complete(x, clock) },
            "toggle" to { x -> Logic.toggleSet(x, exKey, setIds.random(r), clock) },
            "cell" to { x -> Logic.activeCell(x, exKey, setIds.random(r), FieldKey.entries.random(r), junk.random(r)) },
            "select" to { x -> Logic.selectSet(x, exKey, setIds.random(r)) },
            "focus" to { x -> Logic.focusEx(x, exKeys.random(r)) },
            "note" to { x -> Logic.selNote(x, junk.random(r).repeat(r.nextInt(1, 40))) },
            "rest" to { x -> Logic.activeRest(x, exKey, listOf(-15, 15).random(r)) },
            "menu" to { x -> Logic.toggleMenu(x, exKey) },
            "skip" to { x -> Logic.skipEx(x, exKey) },
            "remove" to { x -> Logic.removeEx(x, exKey) },
            "move" to { x -> Logic.moveEx(x, exKey, listOf(-1, 1).random(r)) },
            "moveTo" to { x -> Logic.moveExTo(x, exKey, exKeys.random(r)) },
            "moveSet" to { x -> Logic.moveSet(x, exKey, setIds.random(r), setIds.random(r)) },
            "addSet" to { x -> Logic.addSet(x, exKey) },
            "removeSet" to { x -> Logic.removeSet(x, exKey) },
            "restAdj" to { x -> Logic.restAdj(x, listOf(-15, 15).random(r), clock) },
            "restSkip" to { x -> Logic.restSkip(x) },
            "tick" to { x -> Logic.tick(x, clock) },
            "sheet" to { x -> Logic.openSheet(x, SheetMode.entries.random(r), exKeys.random(r)) },
            "query" to { x -> Logic.setQuery(x, junk.random(r)) },
            "muscle" to { x -> Logic.setMuscle(x, MUSCLES.random(r)) },
            "pick" to { x -> Logic.pickFromSheet(x, (LIB.map { it.id } + "unknown-ex").random(r)) },
            "closeSheet" to { x -> Logic.closeSheet(x) },
            "finish" to { x -> Logic.finish(x, clock) },
            "continue" to { x -> Logic.continueWorkout(x) },
            "pressDone" to { x -> Logic.pressDone(x, clock) },
            "confirmAlt" to { x -> Logic.confirmAlt(x, clock) },
            "unit" to { x -> Logic.setUnit(x, app.gymcel.domain.WeightUnit.entries.random(r), clock) },
            "firstSide" to { x -> Logic.setFirstSide(x, app.gymcel.domain.Side.entries.random(r)) },
            "done" to { x -> Logic.doneSummary(x, clock, r.nextBoolean()) },
            "minimize" to { x -> Logic.minimize(x) },
            "resume" to { x -> Logic.resume(x) },
            "newDraft" to { x -> Logic.newDraft(x) },
            "edit" to { x -> Logic.editRoutine(x, routineIds.random(r)) },
            "draftName" to { x -> Logic.draftName(x, junk.random(r) + r.nextInt()) },
            "template" to { x -> Logic.useTemplate(x, (app.gymcel.domain.BUILTIN + x.library.workouts).random(r)) },
            "draftCell" to { x -> Logic.draftCell(x, dex?.key ?: dKeys.random(r), (dex?.sets?.map { it.id } ?: listOf("s")).random(r), FieldKey.entries.random(r), junk.random(r)) },
            "draftAddSet" to { x -> Logic.draftAddSet(x, dKeys.random(r)) },
            "draftRemoveSet" to { x -> Logic.draftRemoveSet(x, dKeys.random(r), (dex?.sets?.map { it.id } ?: listOf("s")).random(r)) },
            "draftMove" to { x -> Logic.draftMove(x, dKeys.random(r), listOf(-1, 1).random(r)) },
            "draftMoveTo" to { x -> Logic.draftMoveTo(x, dKeys.random(r), dKeys.random(r)) },
            "draftMoveSet" to { x -> val ids = (dex?.sets?.map { it.id } ?: listOf("s")) + "stale"; Logic.draftMoveSet(x, dex?.key ?: dKeys.random(r), ids.random(r), ids.random(r)) },
            "draftRemove" to { x -> Logic.draftRemove(x, dKeys.random(r)) },
            "draftRest" to { x -> Logic.draftRest(x, dKeys.random(r), listOf(-15, 15).random(r)) },
            "saveDraft" to { x -> Logic.saveDraft(x) },
            "cancelDraft" to { x -> Logic.cancelDraft(x) },
            "deleteRoutine" to { x -> Logic.askDeleteRoutine(x) },
            "histDetail" to { x -> Logic.openHistDetail(x, histIds.random(r)) },
            "askSave" to { x -> Logic.askSaveHistory(x, histIds.random(r), clock) },
            "askRestore" to { x -> Logic.askRestore(x, histIds.random(r), clock) },
            "askContinue" to { x -> Logic.askContinue(x, histIds.random(r), clock) },
            "askDelete" to { x -> Logic.askDeleteHistory(x, histIds.random(r), clock) },
            "confirmOk" to { x -> Logic.confirmOk(x, clock) },
            "confirmCancel" to { x -> Logic.confirmCancel(x) },
            "star" to { x -> Logic.toggleStar(x, routineIds.random(r)) },
            "pressRoutine" to { x -> Logic.pressRoutine(x, routineIds.random(r)) },
            "discard" to { x -> Logic.askDiscard(x) },
            "homeOrder" to { x -> Logic.setHomeNextFirst(x, r.nextBoolean()) },
            "effort" to { x -> Logic.setEffort(x, Effort.entries.random(r)) },
            "unit" to { x -> Logic.setUnit(x, WeightUnit.entries.random(r)) },
            "weight" to { x -> Logic.setWeightKg(x, r.nextDouble(-100.0, 1000.0)) },
            "height" to { x -> Logic.setHeightCm(x, r.nextInt(-100, 400)) },
            "exForm" to { x -> Logic.openExForm(x, listOf(null, SheetMode.DRAFT, SheetMode.ACTIVE, SheetMode.SWAP).random(r), junk.random(r) + r.nextInt(5)) },
            "exFormEdit" to { x -> Logic.exForm(x) { f -> f.copy(name = (junk + listOf("Bench Press", "Zercher", "Sled")).random(r), cardio = r.nextBoolean(), muscle = app.gymcel.domain.CUSTOM_MUSCLES.random(r), cal = app.gymcel.domain.CalKind.entries.random(r)) } },
            "exFormSave" to { x -> Logic.saveExForm(x) },
            "exEdit" to { x -> Logic.editExercise(x, (x.library.custom.map { it.id } + "c_none").random(r)) },
            "exDelete" to { x -> Logic.askDeleteExercise(x) },
            "exQuery" to { x -> Logic.setExQuery(x, junk.random(r)) },
            "share" to { x -> Logic.openShare(x, routineIds.random(r)) },
            "import" to { x ->
                val w = x.library.workouts.randomOrNull(r)
                Logic.openImport(x, if (w != null && r.nextBoolean()) app.gymcel.domain.ShareCodec.message(w, WeightUnit.KG) else junk.random(r))
            },
            "importOk" to { x -> Logic.confirmImport(x) },
            "uni" to { x -> Logic.toggleUni(x, exKey) },
            "draftUni" to { x -> Logic.draftUni(x, dKeys.random(r)) },
        )
        // Weight the logging actions so long workouts actually build up.
        val hot = setOf("complete", "toggle", "cell", "addSet", "pick", "start", "confirmOk", "done", "finish", "exFormSave", "importOk")
        val pool = all + all.filter { it.first in hot } + all.filter { it.first in hot }
        return pool.random(r)
    }

    private fun checkInvariants(s: AppState, ctx: String) {
        val a = s.session.active
        if (a != null) {
            if (a.focus != null) {
                val fe = a.exercises.firstOrNull { it.key == a.focus } ?: fail("$ctx: focus points nowhere")
                fe as app.gymcel.domain.ActiveExercise
                assertTrue("$ctx: sel ${a.sel} out of ${fe.sets.size}", a.sel in 0..maxOf(0, fe.sets.size - 1))
            }
            for (e in a.exercises) {
                assertTrue("$ctx: exercise without sets", e.sets.isNotEmpty())
                assertTrue("$ctx: rest out of range", e.rest in 0..600)
                assertTrue("$ctx: cardio marked unilateral", !(e.uni && app.gymcel.domain.isCardio(e.exId)))
                assertTrue("$ctx: sides don't match unilateral", e.sets.all { (it.side != null) == e.uni })
                for (x in e.sets) for (k in FieldKey.entries) { val v = x.v[k]; assertTrue("$ctx: bad value $v", v == null || v.isFinite()) }
            }
        }
        when (s.session.screen) {
            Screen.ACTIVE, Screen.SUMMARY -> assertTrue("$ctx: active screen without workout", a != null)
            Screen.EDIT -> assertTrue("$ctx: edit without draft", s.session.draft != null)
            else -> Unit
        }
        for (e in s.library.workouts.flatMap { it.exercises }) assertTrue("$ctx: routine sides", e.sets.all { (it.side != null) == e.uni })
        for (e in s.session.draft?.exercises.orEmpty()) assertTrue("$ctx: draft sides", e.sets.all { (it.side != null) == e.uni })
        assertEquals("$ctx: state not stable under sanitize", s.copy(ui = s.ui), Logic.sanitize(s))
        assertTrue("$ctx: weight", s.library.settings.weightKg in 30.0..300.0)
        assertEquals("$ctx: duplicate custom ids", s.library.custom.size, s.library.custom.map { it.id }.toSet().size)
        assertTrue("$ctx: blank custom name", s.library.custom.all { it.name.isNotBlank() })
    }

    private fun roundTrip(s: AppState, ctx: String) {
        assertEquals(ctx, s.library, StoreJson.decodeFromString(LibraryData.serializer(), StoreJson.encodeToString(LibraryData.serializer(), s.library)))
        assertEquals(ctx, s.history, StoreJson.decodeFromString(HistoryData.serializer(), StoreJson.encodeToString(HistoryData.serializer(), s.history)))
        assertEquals(ctx, s.session, StoreJson.decodeFromString(SessionData.serializer(), StoreJson.encodeToString(SessionData.serializer(), s.session)))
    }

    @Test fun randomActionSequencesNeverBreakInvariants() {
        var total = 0
        for (seed in 0 until 150) {
            val r = Random(seed)
            var s = AppState(library = demoLibrary())
            var clock = 1_760_000_000_000L
            val trail = ArrayDeque<String>()
            repeat(1500) { step ->
                clock += r.nextLong(0, 90_000)
                val (name, act) = randomAction(r, s, clock)
                trail.addLast(name); if (trail.size > 12) trail.removeFirst()
                val ctx = "seed=$seed step=$step after ${trail.joinToString(" → ")}"
                s = try { act(s) } catch (e: Throwable) { throw AssertionError("$ctx threw", e) }
                checkInvariants(s, ctx)
                if (step % 100 == 0) roundTrip(s, ctx)
                total++
            }
        }
        println("stress: $total actions OK")
    }

    @Test fun randomRestartsKeepEverythingPersisted() {
        val dir = Files.createTempDirectory("gymcel-stress").toFile()
        val scopes = mutableListOf<CoroutineScope>()
        fun open(): Store {
            // A killed process takes its writer thread with it: stop the previous store's writer completely.
            scopes.forEach { sc -> sc.cancel(); kotlinx.coroutines.runBlocking { sc.coroutineContext[kotlinx.coroutines.Job]!!.join() } }
            scopes.clear()
            return Store(dir, CoroutineScope(SupervisorJob()).also { scopes += it })
        }
        try {
            for (seed in 0 until 20) {
                val r = Random(1000 + seed)
                var store = open()
                var clock = 1_760_000_000_000L
                repeat(800) { step ->
                    clock += r.nextLong(0, 60_000)
                    val (_, act) = randomAction(r, store.state, clock)
                    store.dispatch(act)
                    if (r.nextInt(40) == 0) {
                        // Graceful background + kill: everything must come back exactly (except transient UI).
                        store.flush()
                        val before = store.state
                        store = open()
                        val ctx = "seed=$seed step=$step"
                        assertEquals(ctx, Logic.sanitize(before.copy(ui = store.state.ui)).library, store.state.library)
                        assertEquals(ctx, before.history, store.state.history)
                        assertEquals(ctx, Logic.sanitize(before.copy(ui = store.state.ui)).session, store.state.session)
                    } else if (r.nextInt(60) == 0) {
                        // Hard kill without flush: whatever is on disk must load into a consistent state.
                        store = open()
                        checkInvariants(store.state, "hard-kill seed=$seed step=$step")
                    }
                }
            }
        } finally {
            scopes.forEach { it.cancel() }
            dir.deleteRecursively()
        }
    }

    @Test fun bigHistoryLoadsFast() {
        val dir = Files.createTempDirectory("gymcel-big").toFile()
        val scope = CoroutineScope(SupervisorJob())
        try {
            val r = Random(7)
            val entries = List(3000) { i ->
                HistoryEntry(
                    name = "Workout $i", dateMs = 1_600_000_000_000L + i * 86_400_000L, durSec = 3600, sets = 24, vol = 9000, kcal = 0,
                    exercises = List(6) { HistExercise(exId = LIB.random(r).id, rest = 120, sets = List(4) { HistSet(v = SetValues(weight = 60.0, reps = 8.0, rpe = 8.0), note = if (r.nextInt(10) == 0) "note" else "") }) },
                )
            }
            File(dir, "history.json").writeText(StoreJson.encodeToString(HistoryData.serializer(), HistoryData(entries = entries)))
            val sizeMb = File(dir, "history.json").length() / 1e6
            val t = System.nanoTime()
            val store = Store(dir, scope)
            val ms = (System.nanoTime() - t) / 1e6
            assertEquals(3000, store.state.history.entries.size)
            println("big history: %.1f MB loaded in %.0f ms".format(sizeMb, ms))
            assertTrue("loading took $ms ms", ms < 5000)
            // Logging a set in a big install must not rewrite history.
            val before = File(dir, "history.json").lastModified()
            store.dispatch { Logic.requestStart(it, StartSource.FromRoutine("full_body"), 0L) }
            store.dispatch { Logic.complete(it, 1L) }
            store.flush()
            assertEquals(before, File(dir, "history.json").lastModified())
        } finally {
            scope.cancel()
            dir.deleteRecursively()
        }
    }
}
