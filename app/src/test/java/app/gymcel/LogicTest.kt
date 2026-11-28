package app.gymcel

import app.gymcel.domain.AppState
import app.gymcel.domain.ConfirmAction
import app.gymcel.domain.FieldKey
import app.gymcel.domain.Logic
import app.gymcel.domain.Screen
import app.gymcel.domain.SheetMode
import app.gymcel.domain.StartSource
import app.gymcel.domain.WeightUnit

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LogicTest {
    private val t0 = 1_760_000_000_000L
    private fun fresh() = AppState(library = demoLibrary())
    private fun started(id: String = "w1") = Logic.requestStart(fresh(), StartSource.FromRoutine(id), t0)

    @Test fun startingUsesTheRoutine() {
        val s = started()
        val a = s.session.active!!
        assertEquals(Screen.ACTIVE, s.session.screen)
        assertEquals("Push Day", a.name)
        assertEquals("w1", a.workoutId)
        assertEquals(a.exercises[0].key, a.focus)
        assertEquals(0, a.sel)
        assertTrue(a.exercises.all { e -> e.sets.all { it.prev == it.v && !it.done } })
    }

    @Test fun loggingFillsGhostValuesAndStartsRest() {
        var s = started()
        s = Logic.complete(s, t0 + 1000)
        val e = s.session.active!!.exercises[0]
        assertTrue(e.sets[0].done)
        assertEquals(60.0, e.sets[0].v.weight!!, 0.0)
        assertEquals(1, s.session.active!!.sel)
        assertEquals(t0 + 1000 + 150_000, s.session.rest!!.end)
        assertEquals(150, s.session.rest!!.total)
    }

    @Test fun typedValuesOverrideGhosts() {
        var s = started()
        val e = s.session.active!!.exercises[0]
        s = Logic.activeCell(s, e.key, e.sets[0].id, FieldKey.WEIGHT, "62,5")
        s = Logic.activeCell(s, e.key, e.sets[0].id, FieldKey.REPS, "7")
        s = Logic.toggleSet(s, e.key, e.sets[0].id, t0)
        val done = s.session.active!!.exercises[0].sets[0]
        assertEquals(62.5, done.v.weight!!, 0.0)
        assertEquals(7.0, done.v.reps!!, 0.0)
        assertEquals(8.0, done.v.rpe!!, 0.0)
        // Editing a logged set updates its value; blanking it falls back to the previous one.
        s = Logic.activeCell(s, e.key, e.sets[0].id, FieldKey.WEIGHT, "")
        assertEquals(60.0, s.session.active!!.exercises[0].sets[0].v.weight!!, 0.0)
    }

    @Test fun finishingAnExerciseAdvancesToTheNext() {
        var s = started()
        repeat(3) { s = Logic.complete(s, t0) }
        val a = s.session.active!!
        assertEquals(a.exercises[1].key, a.focus)
        assertEquals(0, a.sel)
    }

    @Test fun untickingKeepsRestAndValues() {
        var s = started()
        s = Logic.complete(s, t0)
        val e = s.session.active!!.exercises[0]
        s = Logic.toggleSet(s, e.key, e.sets[0].id, t0 + 5)
        assertFalse(s.session.active!!.exercises[0].sets[0].done)
        assertNotNull(s.session.rest)
    }

    @Test fun restTimerAdjustAndTick() {
        var s = Logic.complete(started(), t0)
        s = Logic.restAdj(s, 15, t0)
        assertEquals(t0 + 165_000, s.session.rest!!.end)
        s = Logic.tick(s, t0 + 165_000)
        assertTrue(s.session.rest!!.done)
        assertTrue(Logic.tick(s, t0 + 165_100) === s)
        s = Logic.tick(s, t0 + 167_300)
        assertNull(s.session.rest)
        // −15 close to the end cancels it.
        s = Logic.complete(started(), t0)
        s = Logic.restAdj(s, -15, t0 + 140_000)
        assertNull(s.session.rest)
    }

    @Test fun doneSummaryRecordsHistoryAndUpdatesRoutine() {
        var s = started()
        val e = s.session.active!!.exercises[0]
        s = Logic.activeCell(s, e.key, e.sets[0].id, FieldKey.WEIGHT, "65")
        s = Logic.complete(s, t0 + 60_000)
        s = Logic.finish(s, t0 + 3_600_000)
        assertEquals(Screen.SUMMARY, s.session.screen)
        // New numbers alone don't change what the routine is, so nothing is asked.
        assertFalse(Logic.summaryChanged(s))
        s = Logic.pressDone(s, t0 + 3_700_000)
        assertNull(s.ui.confirm)
        assertEquals(Screen.HOME, s.session.screen)
        assertNull(s.session.active)
        val h = s.history.entries.single()
        assertEquals(3600, h.durSec)
        assertEquals(1, h.sets)
        assertEquals(65L * 8, h.vol)
        assertEquals(65.0, s.library.workouts.first { it.id == "w1" }.exercises[0].sets[0].v.weight!!, 0.0)
    }

    /** Swaps bench for the dumbbell press, logs it at 30 kg and adds a set to incline, then finishes. */
    private fun rebuiltWorkout(): AppState {
        var s = started()
        val bench = s.session.active!!.exercises[0]
        s = Logic.pickFromSheet(Logic.openSheet(s, SheetMode.SWAP, bench.key), "db_bench")
        s = Logic.activeCell(s, bench.key, bench.sets[0].id, FieldKey.WEIGHT, "30")
        s = Logic.complete(s, t0)
        val incline = s.session.active!!.exercises[1]
        s = Logic.activeCell(s, incline.key, incline.sets[0].id, FieldKey.WEIGHT, "24")
        s = Logic.toggleSet(s, incline.key, incline.sets[0].id, t0 + 1)
        return Logic.finish(s, t0 + 1000)
    }

    @Test fun rebuiltWorkoutAsksAndKeepingTheRoutineStillSavesTheNumbers() {
        var s = Logic.pressDone(rebuiltWorkout(), t0 + 2000)
        val c = s.ui.confirm!!
        assertTrue(c.body.contains("Added: ") && c.body.contains("Removed: Bench Press"))
        assertEquals(Screen.SUMMARY, s.session.screen) // nothing saved until answered
        s = Logic.confirmAlt(s, t0 + 3000) // "Keep as it was"
        assertEquals(Screen.HOME, s.session.screen)
        assertEquals(1, s.history.entries.size)
        val w = s.library.workouts.first { it.id == "w1" }
        assertEquals(listOf("bench", "incline", "ohp", "pushdown"), w.exercises.map { it.exId })
        assertEquals(60.0, w.exercises[0].sets[0].v.weight!!, 0.0) // bench wasn't done today
        assertEquals(24.0, w.exercises[1].sets[0].v.weight!!, 0.0) // incline was, at a new weight
        assertEquals(22.0, w.exercises[1].sets[1].v.weight!!, 0.0) // … but only the set that was logged
    }

    @Test fun rebuiltWorkoutCanUpdateTheRoutine() {
        var s = Logic.pressDone(rebuiltWorkout(), t0 + 2000)
        s = Logic.confirmOk(s, t0 + 3000)
        assertEquals(listOf("db_bench", "incline", "ohp", "pushdown"), s.library.workouts.first { it.id == "w1" }.exercises.map { it.exId })
        // Dismissing the question instead leaves the summary open.
        assertEquals(Screen.SUMMARY, Logic.confirmCancel(Logic.pressDone(rebuiltWorkout(), t0)).session.screen)
    }

    @Test fun exercisesRememberWhatWasLoggedLastTime() {
        var s = Logic.confirmAlt(Logic.pressDone(rebuiltWorkout(), t0 + 2000), t0 + 3000)
        // Next time the press is swapped in, it comes with the 30 kg from before instead of bench's 60.
        s = Logic.requestStart(s, StartSource.FromRoutine("w1"), t0 + 86_400_000)
        val bench = s.session.active!!.exercises[0]
        s = Logic.pickFromSheet(Logic.openSheet(s, SheetMode.SWAP, bench.key), "db_bench")
        assertEquals(listOf(30.0, 30.0, 30.0), s.session.active!!.exercises[0].sets.map { it.v.weight })
        // And when it's added to a workout or routine it starts from that session's sets.
        assertEquals(listOf(30.0), Logic.newExFor(s, "db_bench").sets.map { it.v.weight })
        assertEquals(3, Logic.newExFor(s, "squat").sets.size)
    }

    @Test fun workoutWithoutARoutineAsksToBecomeOne() {
        var s = Logic.requestStart(fresh(), StartSource.Empty, t0)
        s = Logic.pickFromSheet(Logic.openSheet(s, SheetMode.ACTIVE), "bench")
        s = Logic.finish(Logic.complete(s, t0 + 1), t0 + 1000)
        s = Logic.pressDone(s, t0 + 2000)
        assertEquals("Save as a routine?", s.ui.confirm!!.title)
        assertEquals(4, Logic.confirmAlt(s, t0 + 3000).library.workouts.size)
        assertEquals(5, Logic.confirmOk(s, t0 + 3000).library.workouts.size)
    }

    @Test fun switchingUnitsConvertsEveryWeight() {
        var s = started()
        s = Logic.finish(Logic.complete(s, t0), t0 + 1000)
        s = Logic.doneSummary(s, t0 + 2000)
        s = Logic.setUnit(s, WeightUnit.LB, t0)
        assertEquals(WeightUnit.KG, s.library.settings.unit) // asks first: there's history
        s = Logic.confirmOk(s, t0)
        assertEquals(WeightUnit.LB, s.library.settings.unit)
        assertEquals(132.5, s.library.workouts[0].exercises[0].sets[0].v.weight!!, 0.0) // 60 kg
        assertEquals(132.5, s.history.entries[0].exercises[0].sets[0].v.weight!!, 0.0)
        assertEquals(1060L, s.history.entries[0].vol) // 132.5 × 8
        s = Logic.confirmOk(Logic.setUnit(s, WeightUnit.KG, t0), t0)
        assertEquals(60.0, s.library.workouts[0].exercises[0].sets[0].v.weight!!, 0.0)
        assertEquals(22.0, s.library.workouts[0].exercises[1].sets[0].v.weight!!, 0.0)
        assertEquals(480L, s.history.entries[0].vol)
    }

    @Test fun backupBringsEverythingBack() {
        var s = started()
        s = Logic.doneSummary(Logic.finish(Logic.complete(s, t0), t0 + 1000), t0 + 2000)
        val file = app.gymcel.data.Backup.encode(s, t0)
        assertNull(app.gymcel.data.Backup.decode("{\"hello\": 1}"))
        assertNull(app.gymcel.data.Backup.decode("not json"))
        assertTrue(Logic.askRestoreBackup(fresh(), null, t0).ui.toast!!.text.contains("backup"))
        var other = Logic.requestStart(AppState(), StartSource.Empty, t0)
        other = Logic.askRestoreBackup(other, app.gymcel.data.Backup.decode(file), t0)
        assertNull(other.session.active?.takeIf { other.ui.confirm == null })
        other = Logic.confirmOk(other, t0)
        assertEquals(s.library, other.library)
        assertEquals(s.history, other.history)
        assertNull(other.session.active)
    }

    @Test fun emptySessionsDontLitterHistory() {
        var s = Logic.requestStart(fresh(), StartSource.Empty, t0)
        s = Logic.doneSummary(Logic.finish(s, t0 + 1000), t0 + 2000)
        assertTrue(s.history.entries.isEmpty())
        assertEquals(4, s.library.workouts.size)
    }

    @Test fun startingOverAnActiveWorkoutAsksFirst() {
        var s = started()
        s = Logic.requestStart(s, StartSource.FromRoutine("w2"), t0)
        assertEquals("Push Day", s.session.active!!.name)
        assertTrue(s.ui.confirm!!.action is ConfirmAction.StartWorkout)
        s = Logic.confirmOk(s, t0)
        assertEquals("Pull Day", s.session.active!!.name)
        assertNull(s.ui.confirm)
    }

    @Test fun reopenAndContinueReplacesTheSameHistoryEntry() {
        var s = Logic.complete(started(), t0)
        s = Logic.doneSummary(Logic.finish(s, t0 + 600_000), t0 + 600_000)
        val id = s.history.entries.single().id
        s = Logic.confirmOk(Logic.askContinue(s, id, t0 + 900_000), t0 + 900_000)
        val a = s.session.active!!
        assertEquals(id, a.histId)
        assertEquals(t0 + 900_000 - 600_000, a.start)
        assertEquals(1, a.exercises.sumOf { e -> e.sets.count { it.done } })
        s = Logic.complete(s, t0 + 1_000_000)
        s = Logic.doneSummary(Logic.finish(s, t0 + 1_000_000), t0 + 1_000_000)
        val h = s.history.entries.single()
        assertEquals(id, h.id)
        assertEquals(2, h.sets)
        assertEquals(t0, h.dateMs)
    }

    @Test fun historyActions() {
        var s = Logic.complete(started(), t0)
        s = Logic.doneSummary(Logic.finish(s, t0 + 1000), t0 + 1000)
        val id = s.history.entries.single().id
        s = Logic.openHistDetail(s, id)
        s = Logic.confirmOk(Logic.askSaveHistory(s, id, t0), t0)
        assertEquals(5, s.library.workouts.size)
        assertTrue(s.library.workouts[0].name.startsWith("Push Day ("))
        assertNotNull(s.ui.toast)
        s = Logic.confirmOk(Logic.askDeleteHistory(s, id, t0), t0)
        assertTrue(s.history.entries.isEmpty())
        assertEquals(Screen.HISTORY, s.session.screen)
    }

    @Test fun deletingTheStarredRoutineClearsItsStar() {
        var s = Logic.editRoutine(fresh(), "w1")
        s = Logic.confirmOk(Logic.askDeleteRoutine(s), t0)
        assertTrue(s.library.starred.isEmpty())
        assertTrue(Logic.pressWorkout(Logic.go(s, Screen.HOME)).ui.chooser) // nothing starred: pick one
        assertEquals(3, s.library.workouts.size)
        assertEquals(Screen.ROUTINES, s.session.screen)
        s = Logic.pressWorkout(Logic.go(s, Screen.HOME))
        assertTrue(s.ui.chooser)
    }

    @Test fun draftRoundTripKeepsHiddenFields() {
        var s = Logic.setEffort(fresh(), app.gymcel.domain.Effort.OFF)
        s = Logic.editRoutine(s, "w1")
        s = Logic.draftName(s, "Push Day v2")
        s = Logic.saveDraft(s)
        val w = s.library.workouts.first { it.id == "w1" }
        assertEquals("Push Day v2", w.name)
        assertEquals(8.0, w.exercises[0].sets[0].v.rpe!!, 0.0) // not shown with effort off, but kept
    }

    @Test fun draftNeedsNameAndExercises() {
        var s = Logic.newDraft(fresh())
        assertTrue(Logic.saveDraft(s) === s)
        s = Logic.draftName(s, "Arms")
        assertTrue(Logic.saveDraft(s) === s)
        s = Logic.openSheet(s, SheetMode.DRAFT)
        s = Logic.pickFromSheet(s, "curl")
        s = Logic.saveDraft(s)
        assertEquals("Arms", s.library.workouts[0].name)
        assertEquals(Screen.ROUTINES, s.session.screen)
    }

    @Test fun swappingToADifferentKindResetsValues() {
        var s = started()
        val key = s.session.active!!.exercises[0].key
        s = Logic.pickFromSheet(Logic.openSheet(s, SheetMode.SWAP, key), "treadmill")
        val e = s.session.active!!.exercises.first { it.key == key }
        assertEquals("treadmill", e.exId)
        assertEquals(60, e.rest)
        assertEquals(20.0, e.sets[0].v.min!!, 0.0)
        assertNull(e.sets[0].prev)
    }

    @Test fun backNavigation() {
        var s = started()
        s = Logic.back(s)!!
        assertEquals(Screen.HOME, s.session.screen)
        assertNull(Logic.back(s))
        s = Logic.openDrawer(s, true)
        assertFalse(Logic.back(s)!!.ui.drawer)
    }

    @Test fun sanitizeRepairsDanglingState() {
        val broken = AppState(
            library = demoLibrary().copy(starred = listOf("gone", "w2")),
            session = app.gymcel.domain.SessionData(screen = Screen.ACTIVE, active = null),
        )
        val s = Logic.sanitize(broken)
        assertEquals(Screen.HOME, s.session.screen)
        assertEquals(listOf("w2"), s.library.starred)
        // A save from before several routines could be starred had a single "default".
        val old = Logic.sanitize(AppState(library = demoLibrary().copy(starred = emptyList(), defaultId = "w3")))
        assertEquals(listOf("w3"), old.library.starred)
        assertNull(old.library.defaultId)
    }

    private fun did(s: AppState, id: String, at: Long): AppState {
        val x = Logic.complete(Logic.requestStart(s, StartSource.FromRoutine(id), at), at + 1000)
        return Logic.doneSummary(Logic.finish(x, at + 2000), at + 3000)
    }

    @Test fun starredRoutinesLineUpWithTheNextOneOnTop() {
        val day = 86_400_000L
        var s = Logic.toggleStar(Logic.toggleStar(fresh(), "w2"), "w3") // push, pull, legs
        assertEquals(listOf("w1", "w2", "w3"), Logic.homeRoutines(s).map { it.id })
        assertNull(Logic.lastRoutine(s))
        s = did(s, "w1", t0)
        // Push is done: pull and legs move up, push is the last one.
        assertEquals(listOf("w2", "w3", "w1"), Logic.homeRoutines(s).map { it.id })
        assertEquals("w1", Logic.lastRoutine(s)!!.id)
        assertEquals("w2", Logic.defaultRoutine(s)!!.id)
        s = did(did(s, "w2", t0 + day), "w3", t0 + 2 * day)
        assertEquals(listOf("w1", "w2", "w3"), Logic.homeRoutines(s).map { it.id })
        assertEquals("w3", Logic.lastRoutine(s)!!.id)
        // Switched off, they stay in the order of the routine list.
        s = did(Logic.setHomeNextFirst(s, false), "w1", t0 + 3 * day)
        assertEquals(listOf("w1", "w2", "w3"), Logic.homeRoutines(s).map { it.id })
        // Tapping one on the home screen starts that one, whatever is next in line.
        s = Logic.launchComplete(Logic.pressRoutine(s, "w3"), t0 + 4 * day)
        assertEquals("Legs", s.session.active!!.name)
        // Unstarring takes it off the home screen.
        assertEquals(listOf("w1", "w3"), Logic.homeRoutines(Logic.toggleStar(s, "w2")).map { it.id })
    }

    @Test fun discardingThrowsTheWorkoutAway() {
        var s = Logic.complete(started(), t0 + 1000)
        val routines = s.library.workouts
        s = Logic.askDiscard(s)
        assertNotNull(Logic.confirmCancel(s).session.active) // changed your mind
        s = Logic.confirmOk(s, t0 + 2000)
        assertNull(s.session.active)
        assertTrue(s.history.entries.isEmpty())
        assertEquals(Screen.HOME, s.session.screen)
        assertEquals(routines, s.library.workouts)
        // A reopened workout keeps the version that was saved.
        s = did(fresh(), "w1", t0)
        val saved = s.history.entries.single()
        s = Logic.reopen(s, saved.id, t0 + 10_000)
        s = Logic.confirmOk(Logic.askDiscard(Logic.complete(s, t0 + 11_000)), t0 + 12_000)
        assertEquals(saved, s.history.entries.single())
    }

    @Test fun savedWorkoutCanMoveToAnotherDay() {
        val day = 86_400_000L
        var s = did(did(fresh(), "w1", t0), "w2", t0 + day)
        val push = s.history.entries.first { it.name == "Push Day" }
        s = Logic.openHistDetail(s, push.id)
        val midnight = t0 - t0 % day
        s = Logic.setHistDate(s, midnight + 3 * day, midnight)
        val moved = s.history.entries.first { it.id == push.id }
        assertEquals(t0 + 3 * day, moved.dateMs) // same time of day, three days on
        assertEquals(push.id, s.history.entries.first().id) // and it's the newest entry now
    }

    @Test fun recentlyDoneExercisesComeFirstWhenAdding() {
        var s = did(fresh(), "w2", t0) // pull day: deadlift, pull-up, row, curl
        s = Logic.openSheet(Logic.requestStart(s, StartSource.FromRoutine("w1"), t0 + 10_000), SheetMode.ACTIVE)
        assertEquals(listOf("deadlift", "pullup", "row", "curl"), Logic.sheetItems(s).take(4).map { it.id })
        assertTrue("bench" in Logic.sheetTaken(s))
        // Once one of them is in the workout it goes back to its usual place.
        s = Logic.openSheet(Logic.pickFromSheet(s, "deadlift"), SheetMode.ACTIVE)
        assertEquals(listOf("pullup", "row", "curl"), Logic.sheetItems(s).take(3).map { it.id })
    }
}
