package app.gymcel

import app.gymcel.domain.ActiveExercise
import app.gymcel.domain.ActiveSet
import app.gymcel.domain.AppState
import app.gymcel.domain.FieldKey
import app.gymcel.domain.HistExercise
import app.gymcel.domain.HistSet
import app.gymcel.domain.HistoryData
import app.gymcel.domain.HistoryEntry
import app.gymcel.domain.Logic
import app.gymcel.domain.PlanExercise
import app.gymcel.domain.PlanSet
import app.gymcel.domain.Routine
import app.gymcel.domain.SessionData
import app.gymcel.domain.SetValues
import app.gymcel.domain.ShareCodec
import app.gymcel.domain.SheetMode
import app.gymcel.domain.Side.L
import app.gymcel.domain.Side.R
import app.gymcel.domain.StartSource
import app.gymcel.domain.WeightUnit
import app.gymcel.domain.ActiveWorkout
import app.gymcel.domain.Screen
import app.gymcel.domain.seedLibrary
import app.gymcel.domain.setLabel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UniTest {
    private fun fresh() = Logic.sanitize(AppState(library = demoLibrary()))

    private fun AppState.ex(i: Int) = session.active!!.exercises[i]

    @Test fun oneSidedExercisesStartUnilateral() {
        assertTrue(Logic.newEx("bss").uni)
        assertEquals(listOf(L, R, L, R, L, R), Logic.newEx("bss").sets.map { it.side })
        assertFalse(Logic.newEx("bench").uni)
        assertTrue(Logic.newEx("bench").sets.all { it.side == null })
        assertFalse(Logic.newEx("treadmill").uni)
        assertTrue(app.gymcel.domain.BUILTIN.first { it.id == "p_fbeod" }.exercises.first { it.exId == "leg_ext_uni" }.uni)
    }

    @Test fun rightFirstPutsTheRightSetFirstInEveryPair() {
        var s = Logic.setFirstSide(fresh(), R)
        s = Logic.requestStart(s, StartSource.FromRoutine("w1"), 0)
        val key = s.ex(0).key
        s = Logic.toggleUni(s, key)
        assertEquals(listOf(R, L, R, L, R, L), s.ex(0).sets.map { it.side })
        assertEquals(listOf("1R", "1L", "2R", "2L", "3R", "3L"), s.ex(0).sets.indices.map { setLabel(s.ex(0).sets.map { it.side }, it) })
        s = Logic.addSet(s, key)
        assertEquals(listOf(R, L), s.ex(0).sets.takeLast(2).map { it.side })
    }

    @Test fun changingTheFirstSideReordersRoutinesAndTheRunningWorkout() {
        var s = Logic.requestStart(fresh(), StartSource.FromRoutine("w1"), 0)
        s = Logic.toggleUni(s, s.ex(0).key)
        s = Logic.setFirstSide(s, R)
        assertEquals(listOf(R, L, R, L, R, L), s.ex(0).sets.map { it.side })
        s = Logic.doneSummary(Logic.finish(s, 1000), 2000, updateRoutine = true)
        // The saved routine is right-first too, so starting it again doesn't count as a change.
        s = Logic.requestStart(s, StartSource.FromRoutine("w1"), 3000)
        assertEquals(listOf(R, L, R, L, R, L), s.ex(0).sets.map { it.side })
        assertFalse(Logic.summaryChanged(s))
        s = Logic.setFirstSide(s, L)
        assertEquals(listOf(L, R, L, R, L, R), s.library.workouts.first { it.id == "w1" }.exercises[0].sets.map { it.side })
    }

    @Test fun switchingOnGivesEverySetALeftAndARight() {
        var s = Logic.requestStart(fresh(), StartSource.FromRoutine("w1"), 0)
        val key = s.ex(0).key
        s = Logic.toggleUni(s, key)
        assertEquals(listOf(L, R, L, R, L, R), s.ex(0).sets.map { it.side })
        assertEquals(listOf("1L", "1R", "2L", "2R", "3L", "3R"), s.ex(0).sets.indices.map { setLabel(s.ex(0).sets.map { it.side }, it) })
        assertEquals(3, Logic.setProgress(s.ex(0)).second)
        // And back: one set per pair again.
        s = Logic.toggleUni(s, key)
        assertEquals(3, s.ex(0).sets.size)
        assertTrue(s.ex(0).sets.all { it.side == null })
    }

    @Test fun leftAndRightAreLoggedSeparately() {
        var s = Logic.requestStart(fresh(), StartSource.FromRoutine("w1"), 0)
        val key = s.ex(0).key
        s = Logic.toggleUni(s, key)
        val (l1, r1) = s.ex(0).sets
        s = Logic.activeCell(s, key, l1.id, FieldKey.REPS, "10")
        s = Logic.activeCell(s, key, r1.id, FieldKey.REPS, "7")
        s = Logic.toggleSet(s, key, l1.id, 1)
        // Straight on to the other side: no rest yet, and the right side is selected.
        assertNull(s.session.rest)
        assertEquals(1, s.session.active!!.sel)
        s = Logic.toggleSet(s, key, r1.id, 2)
        assertNotNull(s.session.rest)
        assertEquals(10.0, s.ex(0).sets[0].v.reps)
        assertEquals(7.0, s.ex(0).sets[1].v.reps)
        // 60 kg × 10 left + 60 kg × 7 right, and it counts as one set.
        val st = Logic.stats(s, s.session.active!!)
        assertEquals(60L * 17, st.vol)
        assertEquals(1, st.sets)
    }

    @Test fun allLeftsThenAllRightsStillRests() {
        var s = Logic.requestStart(fresh(), StartSource.FromRoutine("w1"), 0)
        val key = s.ex(0).key
        s = Logic.toggleUni(s, key)
        val ids = s.ex(0).sets.map { it.id }
        // Drag the lefts to the top: 1L 2L 3L 1R 2R 3R.
        s = Logic.moveSet(s, key, ids[2], ids[1])
        s = Logic.moveSet(s, key, ids[4], ids[1])
        assertEquals(listOf(L, L, L, R, R, R), s.ex(0).sets.map { it.side })
        s = Logic.toggleSet(s, key, s.ex(0).sets[0].id, 1)
        assertNotNull("next set is the same side, so rest", s.session.rest)
    }

    @Test fun addingAndRemovingSetsWorksInPairs() {
        var s = Logic.requestStart(fresh(), StartSource.FromRoutine("w1"), 0)
        val key = s.ex(0).key
        s = Logic.toggleUni(s, key)
        s = Logic.addSet(s, key)
        assertEquals(8, s.ex(0).sets.size)
        assertEquals(listOf(L, R), s.ex(0).sets.takeLast(2).map { it.side })
        repeat(10) { s = Logic.removeSet(s, key) }
        assertEquals(listOf(L, R), s.ex(0).sets.map { it.side })
    }

    @Test fun switchingOffKeepsTheLoggedSide() {
        var s = Logic.requestStart(fresh(), StartSource.FromRoutine("w1"), 0)
        val key = s.ex(0).key
        s = Logic.toggleUni(s, key)
        s = Logic.toggleSet(s, key, s.ex(0).sets[1].id, 1) // only 1R done
        s = Logic.toggleUni(s, key)
        assertTrue(s.ex(0).sets[0].done)
    }

    @Test fun savesBackAndRepeatsFromHistory() {
        var s = Logic.requestStart(fresh(), StartSource.FromRoutine("w1"), 0)
        val key = s.ex(0).key
        s = Logic.toggleUni(s, key)
        s = Logic.activeCell(s, key, s.ex(0).sets[1].id, FieldKey.WEIGHT, "55")
        s = Logic.complete(s, 1)
        s = Logic.finish(s, 2)
        assertTrue(Logic.summaryChanged(s))
        s = Logic.doneSummary(s, 3, updateRoutine = true)
        val saved = s.library.workouts.first { it.id == "w1" }.exercises[0]
        assertTrue(saved.uni)
        assertEquals(listOf(L, R, L, R, L, R), saved.sets.map { it.side })
        assertTrue(s.history.entries[0].exercises[0].uni)
        assertEquals(listOf(L, R, L, R, L, R), s.history.entries[0].exercises[0].sets.map { it.side })
        s = Logic.requestStart(s, StartSource.FromHistory(s.history.entries[0].id), 4)
        assertTrue(s.ex(0).uni)
        assertEquals(6, s.ex(0).sets.size)
    }

    @Test fun editorToggleSplitsSets() {
        var s = Logic.editRoutine(fresh(), "w1")
        s = Logic.draftUni(s, s.session.draft!!.exercises[1].key)
        assertEquals(6, s.session.draft!!.exercises[1].sets.size)
        s = Logic.draftAddSet(s, s.session.draft!!.exercises[1].key)
        s = Logic.saveDraft(s)
        val w = s.library.workouts.first { it.id == "w1" }
        assertTrue(w.exercises[1].uni)
        assertEquals(listOf(L, R, L, R, L, R, L, R), w.exercises[1].sets.map { it.side })
        assertFalse(w.exercises[0].uni)
    }

    @Test fun cardioCantBeUnilateral() {
        var s = Logic.requestStart(fresh(), StartSource.FromRoutine("w4"), 0)
        s = Logic.toggleUni(s, s.ex(0).key)
        assertFalse(s.ex(0).uni)
    }

    @Test fun sharingKeepsSides() {
        var a = Logic.editRoutine(fresh(), "w1")
        val k = a.session.draft!!.exercises[0].key
        a = Logic.draftUni(a, k)
        a = Logic.draftCell(a, k, a.session.draft!!.exercises[0].sets[1].id, FieldKey.WEIGHT, "45")
        a = Logic.saveDraft(a)
        val r = a.library.workouts.first { it.id == "w1" }
        val msg = ShareCodec.message(r, WeightUnit.KG)
        assertTrue(msg, msg.contains("3 × 8 per side"))
        val b = Logic.confirmImport(Logic.openImport(fresh(), msg))
        val got = b.library.workouts[0].exercises
        assertEquals(listOf(true, false, false, false), got.map { it.uni })
        assertEquals(listOf(L, R, L, R, L, R), got[0].sets.map { it.side })
        assertEquals(listOf(60.0, 45.0), got[0].sets.take(2).map { it.v.weight })
    }

    @Test fun oldSharedCodesSplitIntoBothSides() {
        val old = ShareCodec.encode(app.gymcel.domain.SharedRoutine(n = "Old", e = listOf(app.gymcel.domain.SharedEx("bss", 90, listOf(listOf(20.0, 10.0, null), listOf(20.0, 8.0, null)), u = true))))
        val s = Logic.confirmImport(Logic.openImport(fresh(), old))
        assertEquals(listOf(10.0, 10.0, 8.0, 8.0), s.library.workouts[0].exercises[0].sets.map { it.v.reps })
        assertEquals(listOf(L, R, L, R), s.library.workouts[0].exercises[0].sets.map { it.side })
    }

    @Test fun swappingTakesTheNewExercisesDefault() {
        var s = Logic.requestStart(fresh(), StartSource.FromRoutine("w3"), 0)
        val key = s.ex(0).key
        s = Logic.pickFromSheet(Logic.openSheet(s, SheetMode.SWAP, key), "bss")
        assertTrue(s.ex(0).uni)
        assertEquals(8, s.ex(0).sets.size)
        s = Logic.pickFromSheet(Logic.openSheet(s, SheetMode.SWAP, key), "squat")
        assertFalse(s.ex(0).uni)
        assertEquals(4, s.ex(0).sets.size)
    }

    /** Before sides existed, one unilateral set meant "this on both sides" and volume counted it twice. */
    @Test fun dataFromOlderVersionsIsSplitOnLoad() {
        val v = SetValues(weight = 20.0, reps = 10.0)
        val lib = demoLibrary().copy(workouts = listOf(Routine("u", "Uni", listOf(PlanExercise(exId = "bss", uni = true, sets = List(2) { PlanSet(v = v) })))))
        val hist = HistoryData(entries = listOf(HistoryEntry(name = "Uni", dateMs = 0, durSec = 60, sets = 2, vol = 800, kcal = 0,
            exercises = listOf(HistExercise(exId = "bss", uni = true, sets = List(2) { HistSet(v = v) })))))
        val ae = ActiveExercise(exId = "bss", uni = true, sets = listOf(ActiveSet(v = v, done = true), ActiveSet(v = v)))
        val ses = SessionData(screen = Screen.ACTIVE, active = ActiveWorkout(start = 0, exercises = listOf(ae), focus = ae.key, sel = 1))
        val s = Logic.sanitize(AppState(library = lib, history = hist, session = ses))
        assertEquals(listOf(L, R, L, R), s.library.workouts[0].exercises[0].sets.map { it.side })
        assertEquals(listOf(L, R, L, R), s.history.entries[0].exercises[0].sets.map { it.side })
        val a = s.session.active!!
        assertEquals(listOf(true, true, false, false), a.exercises[0].sets.map { it.done })
        assertEquals("still on the set that was selected", 2, a.sel)
        assertEquals("one set of 20 × 10 on both sides", 400L, Logic.stats(s, a).vol)
        assertEquals(1, Logic.stats(s, a).sets)
        assertTrue(a.exercises[0].sets.map { it.id }.toSet().size == 4)
    }

    @Test fun dragMovesExercisesAndSets() {
        var s = Logic.requestStart(fresh(), StartSource.FromRoutine("w1"), 0)
        val keys = s.session.active!!.exercises.map { it.key }
        s = Logic.moveExTo(s, keys[0], keys[3])
        assertEquals(listOf(keys[1], keys[2], keys[3], keys[0]), s.session.active!!.exercises.map { it.key })
        val k = keys[1]
        s = Logic.focusEx(s, k)
        val ids = s.session.active!!.exercises.first { it.key == k }.sets.map { it.id }
        s = Logic.selectSet(s, k, ids[0])
        s = Logic.moveSet(s, k, ids[0], ids[2])
        assertEquals(listOf(ids[1], ids[2], ids[0]), s.session.active!!.exercises.first { it.key == k }.sets.map { it.id })
        assertEquals("selection follows the moved set", 2, s.session.active!!.sel)

        var e = Logic.editRoutine(fresh(), "w1")
        val dk = e.session.draft!!.exercises.map { it.key }
        e = Logic.draftMoveTo(e, dk[3], dk[0])
        assertEquals(listOf(dk[3], dk[0], dk[1], dk[2]), e.session.draft!!.exercises.map { it.key })
        val ds = e.session.draft!!.exercises[0].sets.map { it.id }
        e = Logic.draftMoveSet(e, dk[3], ds[2], ds[0])
        assertEquals(listOf(ds[2], ds[0], ds[1]), e.session.draft!!.exercises[0].sets.map { it.id })
        e = Logic.draftMoveTo(e, dk[0], "stale")
        assertEquals(listOf(dk[3], dk[0], dk[1], dk[2]), e.session.draft!!.exercises.map { it.key })
    }
}
