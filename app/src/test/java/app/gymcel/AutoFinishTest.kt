package app.gymcel

import app.gymcel.data.StoreJson
import app.gymcel.domain.AppState
import app.gymcel.domain.Logic
import app.gymcel.domain.Screen
import app.gymcel.domain.SessionData
import app.gymcel.domain.SheetMode
import app.gymcel.domain.StartSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoFinishTest {
    private val t0 = 1_760_000_000_000L
    private val h = 3_600_000L
    private fun started() = Logic.requestStart(AppState(library = demoLibrary()), StartSource.FromRoutine("w1"), t0)

    @Test fun runningUnderFiveHoursIsLeftAlone() {
        val s = Logic.complete(started(), t0 + 1000)
        assertNull(Logic.autoFinish(s, t0 + 5 * h))
        assertEquals(s.session.active, Logic.tick(s, t0 + 5 * h).session.active)
    }

    @Test fun forgottenWorkoutIsSavedWithTwoHours() {
        var s = Logic.complete(started(), t0 + 1000)
        val routines = s.library.workouts
        s = Logic.tick(s, t0 + 30 * h)
        assertNull(s.session.active)
        assertEquals(Screen.HOME, s.session.screen)
        val e = s.history.entries.single()
        assertEquals(2 * 3600L, e.durSec)
        assertEquals(t0, e.dateMs)
        assertEquals(1, e.sets)
        assertTrue(s.ui.toast!!.text.contains("Push Day"))
        // The routine isn't changed behind the user's back.
        assertEquals(routines, s.library.workouts)
    }

    @Test fun emptyForgottenWorkoutIsDropped() {
        val s = Logic.tick(started(), t0 + 6 * h)
        assertNull(s.session.active)
        assertTrue(s.history.entries.isEmpty())
        assertNull(s.ui.toast)
    }

    @Test fun summaryLeftOpenIsSavedAndLongFinishesAreCapped() {
        var s = Logic.complete(started(), t0 + 1000)
        s = Logic.finish(s, t0 + 7 * h) // finished by hand, but far too late
        assertNull(Logic.autoFinish(s, t0 + 8 * h)) // the user is looking at it: leave it
        s = Logic.tick(s, t0 + 13 * h)
        assertEquals(2 * 3600L, s.history.entries.single().durSec)
        assertEquals(45 * 60L, Logic.durationSec(t0, t0 + 45 * 60_000))
    }

    @Test fun reopenedLongWorkoutIsntFinishedStraightAway() {
        var s = Logic.doneSummary(Logic.finish(Logic.complete(started(), t0 + 1000), t0 + 60_000), t0 + 61_000)
        val id = s.history.entries[0].id
        s = Logic.saveDurEdit(Logic.durEditAdj(Logic.openDurEdit(Logic.openHistDetail(s, id)), 6 * 3600)) // 6 h 1 min
        val later = t0 + 100 * h
        s = Logic.reopen(s, id, later)
        s = Logic.tick(s, later + 250)
        assertEquals(id, s.session.active!!.histId)
        // Ten more minutes are added to the six hours it had.
        val done = Logic.doneSummary(Logic.finish(s, later + 600_000), later + 600_000)
        assertEquals(6 * 3600L + 60 + 600, done.history.entries.single().durSec)
        // Left open after reopening, it closes with the duration it had.
        val left = Logic.tick(s, later + 6 * h)
        assertNull(left.session.active)
        assertEquals(6 * 3600L + 60, left.history.entries.single().durSec)
    }

    @Test fun otherScreensStayPut() {
        var s = Logic.complete(started(), t0 + 1000)
        s = Logic.go(s, Screen.HISTORY)
        s = Logic.tick(s, t0 + 6 * h)
        assertEquals(Screen.HISTORY, s.session.screen)
    }

    @Test fun durationCanBeEdited() {
        var s = Logic.tick(Logic.complete(started(), t0 + 1000), t0 + 30 * h)
        s = Logic.openHistDetail(s, s.history.entries[0].id)
        s = Logic.openDurEdit(s)
        assertEquals(7200L, s.ui.durEdit)
        s = Logic.durEditAdj(s, -3600)
        s = Logic.durEditAdj(s, 300)
        assertEquals(3900L, s.ui.durEdit)
        assertEquals(60L, Logic.durEditAdj(s, -99_999).ui.durEdit)
        assertNull(Logic.back(s)!!.ui.durEdit)
        s = Logic.saveDurEdit(s)
        assertNull(s.ui.durEdit)
        assertEquals(3900L, s.history.entries[0].durSec)
    }

    /** Bench swapped for the dumbbell press and one set logged, then forgotten for over a day. */
    private fun forgottenRebuilt(): AppState {
        var s = started()
        s = Logic.pickFromSheet(Logic.openSheet(s, SheetMode.SWAP, s.session.active!!.exercises[0].key), "db_bench")
        return Logic.tick(Logic.complete(s, t0 + 1000), t0 + 30 * h)
    }

    private fun pushDay(s: AppState) = s.library.workouts.first { it.id == "w1" }.exercises.map { it.exId }

    @Test fun forgottenRebuiltWorkoutAsksAboutTheRoutineAfterwards() {
        val s = forgottenRebuilt()
        assertEquals(1, s.history.entries.size) // saved without waiting for the answer
        assertEquals(listOf("bench", "incline", "ohp", "pushdown"), pushDay(s))
        val c = s.ui.confirm!!
        assertEquals("Update “Push Day”?", c.title)
        assertTrue(c.body.contains("left running") && c.body.contains("Removed: Bench Press"))
        val updated = Logic.confirmOk(s, t0 + 31 * h)
        assertEquals(listOf("db_bench", "incline", "ohp", "pushdown"), pushDay(updated))
        assertNull(updated.session.question)
        assertEquals(1, updated.history.entries.size)
        // "Keep as it was", or closing the question, leaves the routine alone and doesn't ask again.
        for (kept in listOf(Logic.confirmAlt(s, t0 + 31 * h), Logic.confirmCancel(s), Logic.back(s)!!)) {
            assertEquals(listOf("bench", "incline", "ohp", "pushdown"), pushDay(kept))
            assertNull(kept.session.question)
            assertNull(Logic.tick(kept, t0 + 32 * h).ui.confirm)
        }
    }

    @Test fun theQuestionSurvivesTheAppBeingClosed() {
        val s = forgottenRebuilt()
        val session = StoreJson.decodeFromString(SessionData.serializer(), StoreJson.encodeToString(SessionData.serializer(), s.session))
        var again = Logic.sanitize(AppState(library = s.library, history = s.history, session = session))
        assertNull(again.ui.confirm)
        again = Logic.tick(again, t0 + 50 * h)
        assertEquals("Update “Push Day”?", again.ui.confirm!!.title)
        assertEquals(listOf("db_bench", "incline", "ohp", "pushdown"), pushDay(Logic.confirmOk(again, t0 + 50 * h)))
        // Data saved before the question existed loads without one.
        assertNull(StoreJson.decodeFromString(SessionData.serializer(), "{}").question)
    }

    @Test fun theQuestionWaitsForAnotherOneToBeAnswered() {
        var s = forgottenRebuilt()
        s = s.copy(ui = s.ui.copy(confirm = null))
        s = Logic.askDeleteHistory(s, s.history.entries[0].id, t0 + 31 * h)
        val other = s.ui.confirm
        assertNotNull(other)
        assertEquals(other, Logic.tick(s, t0 + 31 * h).ui.confirm)
        s = Logic.tick(Logic.confirmCancel(s), t0 + 31 * h)
        assertEquals("Update “Push Day”?", s.ui.confirm!!.title)
    }

    @Test fun forgottenWorkoutWithoutARoutineAsksToBecomeOne() {
        var s = Logic.requestStart(AppState(library = demoLibrary()), StartSource.Empty, t0)
        s = Logic.pickFromSheet(Logic.openSheet(s, SheetMode.ACTIVE), "bench")
        s = Logic.tick(Logic.complete(s, t0 + 1), t0 + 6 * h)
        assertEquals("Save as a routine?", s.ui.confirm!!.title)
        assertTrue(s.ui.confirm!!.body.contains("left running"))
        assertEquals(4, Logic.confirmAlt(s, t0 + 7 * h).library.workouts.size)
        val saved = Logic.confirmOk(s, t0 + 7 * h)
        assertEquals(5, saved.library.workouts.size)
        assertEquals(listOf("bench"), saved.library.workouts[0].exercises.map { it.exId })
    }

    @Test fun forgottenWorkoutDoneAsPlannedAsksNothing() {
        val s = Logic.tick(Logic.complete(started(), t0 + 1000), t0 + 30 * h)
        assertNull(s.ui.confirm)
        assertNull(s.session.question)
    }
}
