package app.gymcel

import app.gymcel.domain.BUILTIN
import app.gymcel.domain.LIB
import app.gymcel.domain.seedLibrary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import app.gymcel.domain.Side

class SeedTest {
    @Test fun newInstallStartsWithOneBasicStarredRoutine() {
        val lib = seedLibrary()
        val r = lib.workouts.single()
        assertEquals(listOf(r.id), lib.starred)
        assertEquals("Full Body", r.name)
        assertEquals(listOf("legpress", "chest_press", "latpd", "shoulder_press_m", "cable_row", "leg_curl", "db_curl", "pushdown"), r.exercises.map { it.exId })
        assertTrue(r.exercises.all { it.sets.size == 3 && it.rest == 120 && it.sets.all { s -> s.v.weight == null && s.v.reps == 10.0 } })
        // Effort rating is something to switch on, not something a newcomer has to figure out.
        assertEquals(app.gymcel.domain.Effort.OFF, lib.settings.effort)
        // The FBEOD template stays available; its unilateral exercises get their sets as 1L, 1R, 2L, 2R.
        val uni = BUILTIN.first { it.id == "p_fbeod" }.exercises.first { it.exId == "leg_ext_uni" }
        assertEquals(listOf(Side.L, Side.R, Side.L, Side.R), uni.sets.map { it.side })
    }

    @Test fun seedsOnlyUseKnownExercises() {
        val ids = LIB.map { it.id }.toSet()
        (seedLibrary().workouts + BUILTIN).forEach { r -> r.exercises.forEach { assertTrue(it.exId, it.exId in ids) } }
        assertTrue(BUILTIN.any { it.id == "p_full_body" })
    }
}
