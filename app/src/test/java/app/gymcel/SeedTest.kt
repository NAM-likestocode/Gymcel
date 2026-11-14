package app.gymcel

import app.gymcel.domain.BUILTIN
import app.gymcel.domain.LIB
import app.gymcel.domain.seedLibrary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import app.gymcel.domain.Side

class SeedTest {
    @Test fun newInstallStartsWithFullBodyAsDefault() {
        val lib = seedLibrary()
        assertEquals("full_body", lib.defaultId)
        val r = lib.workouts.first { it.id == lib.defaultId }
        assertEquals("Full Body", r.name)
        assertEquals(
            listOf("shoulder_press_m", "db_curl", "oh_ext", "rear_delt_m", "hinge_bendover", "lat", "cable_row", "chest_press", "latpd", "legpress", "incline"),
            r.exercises.map { it.exId },
        )
        assertTrue(r.exercises.all { it.sets.size == 2 && it.rest == 120 })
        // Unilateral ones get their two sets as 1L, 1R, 2L, 2R.
        val uni = lib.workouts.first { it.id == "fbeod" }.exercises.first { it.exId == "leg_ext_uni" }
        assertEquals(listOf(Side.L, Side.R, Side.L, Side.R), uni.sets.map { it.side })
        assertTrue(lib.workouts.any { it.id == "fbeod" })
    }

    @Test fun seedsOnlyUseKnownExercises() {
        val ids = LIB.map { it.id }.toSet()
        (seedLibrary().workouts + BUILTIN).forEach { r -> r.exercises.forEach { assertTrue(it.exId, it.exId in ids) } }
        assertTrue(BUILTIN.any { it.id == "p_full_body" })
    }
}
