package app.gymcel

import app.gymcel.data.StoreJson
import app.gymcel.domain.AppState
import app.gymcel.domain.HistExercise
import app.gymcel.domain.HistSet
import app.gymcel.domain.HistoryData
import app.gymcel.domain.HistoryEntry
import app.gymcel.domain.Logic
import app.gymcel.domain.Metric
import app.gymcel.domain.Progress
import app.gymcel.domain.Screen
import app.gymcel.domain.SetValues
import app.gymcel.domain.StartSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProgressTest {
    private val day = 86_400_000L
    private val t0 = 1_760_000_000_000L

    private fun bench(id: String, date: Long, vararg sets: Pair<Double, Double>) = HistoryEntry(
        id = id, name = "Push Day", dateMs = date, durSec = 1800, sets = sets.size,
        vol = sets.sumOf { it.first * it.second }.toLong(), kcal = 0,
        exercises = listOf(HistExercise(exId = "bench", sets = sets.map { HistSet(v = SetValues(weight = it.first, reps = it.second)) })),
    )

    private fun withHistory(vararg e: HistoryEntry) = AppState(library = demoLibrary(), history = HistoryData(entries = e.toList().sortedByDescending { it.dateMs }))

    @Test fun changeIsMarkedOnTheBestSetsNumber() {
        fun mark(vararg today: Pair<Double, Double>): app.gymcel.domain.Mark? {
            val s = withHistory(bench("a", t0, 50.0 to 8.0), bench("b", t0 + day, *today))
            val h = s.history.entries.first { it.id == "b" }.exercises[0]
            return Progress.mark(Progress.of(s, "bench", currentHistId = "b"), h.sets.map { it.v }, h.sets.map { it.done })
        }
        // Same weight, one more rep: "+1" goes next to the reps of the best set (index 1).
        assertEquals(app.gymcel.domain.Mark(1, app.gymcel.domain.FieldKey.REPS, 1.0), mark(40.0 to 12.0, 50.0 to 9.0))
        // Heavier: the change is in the weight.
        assertEquals(app.gymcel.domain.Mark(0, app.gymcel.domain.FieldKey.WEIGHT, 2.5), mark(52.5 to 6.0))
        // Nothing changed: nothing to show.
        assertNull(mark(50.0 to 8.0))
    }

    @Test fun everySetIsComparedWithTheSameSetLastTime() {
        val s = withHistory(
            bench("a", t0, 50.0 to 8.0, 50.0 to 7.0, 50.0 to 6.0),
            bench("b", t0 + day, 52.5 to 8.0, 50.0 to 8.0, 50.0 to 5.0, 40.0 to 12.0),
        )
        val b = s.history.entries.first { it.id == "b" }
        val d = Progress.setDiffs(s, b.exercises[0], b.dateMs, b.id)
        assertEquals(app.gymcel.domain.SetDiff(weight = 2.5), d[0])   // heavier
        assertEquals(app.gymcel.domain.SetDiff(reps = 1.0), d[1])     // one more rep
        assertEquals(app.gymcel.domain.SetDiff(reps = -1.0), d[2])    // one fewer
        assertNull(d[3])                                              // a fourth set there wasn't last time
        // Last time without a weight written down: no "+50 kg", the reps still compare.
        val s2 = withHistory(bench("a", t0, 0.0 to 8.0), bench("b", t0 + day, 50.0 to 9.0))
        val b2 = s2.history.entries.first { it.id == "b" }
        assertEquals(app.gymcel.domain.SetDiff(reps = 1.0), Progress.setDiffs(s2, b2.exercises[0], b2.dateMs, b2.id)[0])
        // The first session has nothing before it.
        val a0 = s.history.entries.first { it.id == "a" }
        assertTrue(Progress.setDiffs(s, a0.exercises[0], a0.dateMs, a0.id).all { it == null })
    }

    @Test fun leftAndRightAreComparedWithTheirOwnSide() {
        fun curl(id: String, date: Long, vararg sets: Triple<app.gymcel.domain.Side, Double, Double>) = HistoryEntry(
            id = id, name = "Arms", dateMs = date, durSec = 600, sets = sets.size / 2, vol = 0, kcal = 0,
            exercises = listOf(HistExercise(exId = "curl", uni = true, sets = sets.map { HistSet(v = SetValues(weight = it.second, reps = it.third), side = it.first) })),
        )
        val L = app.gymcel.domain.Side.L
        val R = app.gymcel.domain.Side.R
        val s = withHistory(
            curl("a", t0, Triple(L, 16.0, 10.0), Triple(R, 16.0, 10.0), Triple(L, 16.0, 8.0), Triple(R, 16.0, 8.0)),
            curl("b", t0 + day, Triple(L, 15.0, 10.0), Triple(R, 16.0, 11.0), Triple(L, 16.0, 8.0), Triple(R, 16.0, 9.0)),
        )
        val b = s.history.entries.first { it.id == "b" }
        val d = Progress.setDiffs(s, b.exercises[0], b.dateMs, b.id)
        assertEquals(listOf(-1.0, 0.0, 0.0, 0.0), d.map { it!!.weight })
        assertEquals(listOf(0.0, 1.0, 0.0, 1.0), d.map { it!!.reps })
    }

    @Test fun pointsAreOldestFirstAndUseTheHeaviestSet() {
        val s = withHistory(bench("a", t0, 45.0 to 10.0, 50.0 to 6.0), bench("b", t0 + 30 * day, 52.5 to 8.0), bench("c", t0 + 60 * day, 55.0 to 5.0))
        val p = Progress.of(s, "bench")
        assertEquals(Metric.WEIGHT, p.metric)
        assertEquals(listOf(50.0, 52.5, 55.0), p.points.map { it.top })
        assertEquals(6.0, p.points[0].reps, 0.0)
        assertEquals(55.0, p.best, 0.0)
    }

    @Test fun todayIsComparedWithLastTime() {
        var s = withHistory(bench("a", t0 - 7 * day, 55.0 to 8.0))
        s = Logic.requestStart(s, StartSource.FromRoutine("w1"), t0)
        // Log one heavier bench set.
        s = Logic.activeCell(s, s.session.active!!.exercises[0].key, s.session.active!!.exercises[0].sets[0].id, app.gymcel.domain.FieldKey.WEIGHT, "60")
        s = Logic.complete(s, t0 + 1000)
        s = Logic.finish(s, t0 + 2000)
        val p = Progress.of(s, "bench", s.session.active)
        assertEquals(2, p.points.size)
        assertTrue(p.points.last().current)
        val dl = Progress.delta(p)!!
        assertEquals(5.0, dl.diff, 0.0)
        // Exercises without earlier history have nothing to compare to.
        assertNull(Progress.delta(Progress.of(s, "ohp", s.session.active)))
        assertEquals(55L * 8, Progress.lastVolume(s, s.session.active!!))
    }

    @Test fun historyEntryIsComparedWithTheSessionBeforeIt() {
        val s = withHistory(bench("a", t0, 50.0 to 8.0), bench("b", t0 + 7 * day, 52.5 to 8.0), bench("c", t0 + 14 * day, 55.0 to 8.0))
        val mid = Progress.of(s, "bench", currentHistId = "b")
        assertEquals(2.5, Progress.delta(mid)!!.diff, 0.0)
        assertNull(Progress.delta(Progress.of(s, "bench", currentHistId = "a")))
        assertNull(Logic.go(Logic.openExStats(Logic.openHistDetail(s, "b"), "bench"), Screen.HISTORY).ui.exStats)
    }

    @Test fun sessionsWithoutWeightDontDragTheWeightLineToZero() {
        val s = withHistory(bench("a", t0, 50.0 to 8.0), bench("b", t0 + day, 0.0 to 10.0), bench("c", t0 + 2 * day, 55.0 to 8.0))
        assertEquals(listOf(50.0, 55.0), Progress.of(s, "bench").points.map { it.top })
        val noWeight = Progress.of(s, "bench", currentHistId = "b")
        assertNull(noWeight.currentPoint)
        assertNull(Progress.delta(noWeight))
    }

    @Test fun sameWeightComparesReps() {
        val s = withHistory(bench("a", t0, 60.0 to 6.0), bench("b", t0 + day, 60.0 to 8.0))
        val dl = Progress.delta(Progress.of(s, "bench").let { it.copy(points = it.points.mapIndexed { i, p -> if (i == 1) p.copy(current = true) else p }) })!!
        assertEquals(0.0, dl.diff, 0.0)
        assertEquals(2.0, dl.repsDiff, 0.0)
    }

    @Test fun bodyweightTracksRepsAndCardioTracksMinutes() {
        val pull = HistoryEntry(name = "Pull", dateMs = t0, durSec = 60, sets = 1, vol = 0, kcal = 0,
            exercises = listOf(HistExercise(exId = "pullup", sets = listOf(HistSet(v = SetValues(weight = 0.0, reps = 9.0))))))
        val row = HistoryEntry(name = "Engine", dateMs = t0, durSec = 60, sets = 2, vol = 0, kcal = 90,
            exercises = listOf(HistExercise(exId = "rower", sets = listOf(HistSet(v = SetValues(min = 10.0)), HistSet(v = SetValues(min = 5.0))))))
        val s = withHistory(pull, row)
        assertEquals(Metric.REPS, Progress.of(s, "pullup").metric)
        val r = Progress.of(s, "rower")
        assertEquals(Metric.MINUTES, r.metric)
        assertEquals(15.0, r.points.single().minutes, 0.0)
    }

    @Test fun skippedAndUnloggedSetsDontCount() {
        val h = HistoryEntry(name = "Push Day", dateMs = t0, durSec = 60, sets = 0, vol = 0, kcal = 0, exercises = listOf(
            HistExercise(exId = "bench", skipped = true, sets = listOf(HistSet(v = SetValues(weight = 100.0, reps = 5.0)))),
            HistExercise(exId = "ohp", sets = listOf(HistSet(v = SetValues(weight = 40.0, reps = 5.0), done = false))),
        ))
        val s = withHistory(h)
        assertTrue(Progress.of(s, "bench").points.isEmpty())
        assertTrue(Progress.of(s, "ohp").points.isEmpty())
    }

    /** History saved by older versions (no ids, no sides, missing optional fields) must feed the charts as is. */
    @Test fun oldSavedHistoryWorksUnchanged() {
        val json = """
            {"version":1,"entries":[
              {"name":"Push Day","dateMs":${t0 + 20 * day},"durSec":2400,"sets":2,"vol":900,"kcal":0,
               "exercises":[{"exId":"bench","rest":150,"sets":[{"v":{"weight":50,"reps":9}},{"v":{"weight":45,"reps":10}}]}]},
              {"name":"Push Day","dateMs":$t0,"durSec":2400,"sets":1,"vol":450,"kcal":0,
               "exercises":[{"exId":"bench","sets":[{"v":{"weight":45,"reps":10,"rpe":8}}]}]}
            ]}
        """.trimIndent()
        val hist = StoreJson.decodeFromString(HistoryData.serializer(), json)
        val s = Logic.sanitize(AppState(library = demoLibrary(), history = hist))
        val p = Progress.of(s, "bench")
        assertEquals(listOf(45.0, 50.0), p.points.map { it.top })
        // Reopening an old workout replaces its own point instead of comparing it with itself.
        val reopened = Logic.reopen(s, s.history.entries[0].id, t0 + 30 * day)
        val p2 = Progress.of(reopened, "bench", reopened.session.active)
        assertEquals(2, p2.points.size)
        assertEquals(5.0, Progress.delta(p2)!!.diff, 0.0)
    }

    @Test fun sheetClosesWithBackAndWhenLeavingSummary() {
        var s = Logic.requestStart(withHistory(), StartSource.FromRoutine("w1"), t0)
        s = Logic.finish(s, t0 + 1000)
        s = Logic.openExStats(s, "bench")
        assertEquals("bench", s.ui.exStats)
        assertNull(Logic.back(s)!!.ui.exStats)
        assertEquals(Screen.SUMMARY, Logic.back(s)!!.session.screen)
        assertNull(Logic.doneSummary(s, t0 + 2000).ui.exStats)
        assertNull(Logic.continueWorkout(s).ui.exStats)
    }
}
