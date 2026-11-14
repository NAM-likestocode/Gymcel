package app.gymcel

import app.gymcel.domain.Effort
import app.gymcel.domain.FieldKey
import app.gymcel.domain.SetValues
import app.gymcel.domain.WeightUnit
import app.gymcel.domain.fields
import app.gymcel.domain.fmtF
import app.gymcel.domain.fmtW
import app.gymcel.domain.fromRaw
import app.gymcel.domain.hms
import app.gymcel.domain.kcalOf
import app.gymcel.domain.mmss
import app.gymcel.domain.num
import app.gymcel.domain.parseMS
import app.gymcel.domain.rmrDay
import app.gymcel.domain.toRaw
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Expected values were produced by running the prototype's own JavaScript (Workout Tracker.dc.html). */
class CatalogTest {
    @Test fun kcalMatchesPrototype() {
        val cases = listOf(
            Triple("treadmill", SetValues(min = 30.0, pace = 360.0, level = 1.0), 80.0) to 453,
            Triple("seated", SetValues(min = 30.0, pace = 22.0, level = 6.0), 80.0) to 248,
            Triple("rower", SetValues(min = 10.0, pace = 125.0, level = 5.0), 80.0) to 150,
            Triple("treadmill", SetValues(min = 20.0, pace = 330.0, level = 1.0), 72.5) to 298,
            Triple("bike", SetValues(min = 20.0, pace = 25.0, level = 8.0), 95.0) to 275,
            Triple("elliptical", SetValues(min = 15.0, pace = 8.0, level = 8.0), 60.0) to 104,
            Triple("stairs", SetValues(min = 15.0, pace = 70.0, level = 6.0), 80.0) to 139,
            Triple("treadmill", SetValues(min = 30.0, pace = 600.0, level = 12.0), 80.0) to 414,
            Triple("rower", SetValues(min = 0.0, pace = 0.0, level = 0.0), 80.0) to 0,
        )
        for ((c, want) in cases) assertEquals(c.toString(), want, kcalOf(c.first, c.second, c.third, 178))
        assertEquals(316, kcalOf("treadmill", SetValues(min = 30.0, pace = 360.0, level = 1.0), 55.0, 165))
        assertEquals(0, kcalOf("bench", SetValues(weight = 100.0, reps = 5.0), 80.0, 178))
    }

    @Test fun rmrMatchesPrototype() {
        assertEquals(1685, rmrDay(80.0, 178))
        assertEquals(822, rmrDay(30.0, 120))
        assertEquals(1358, rmrDay(55.5, 165))
    }

    @Test fun formattingMatchesPrototype() {
        assertEquals(listOf("57.5", "60", "0.3", "0.33", "100.01", "0"), listOf(57.5, 60.0, 0.1 + 0.2, 1 / 3.0, 100.005, -0.0).map(::fmtW))
        assertEquals(listOf("0:00", "1:00", "1:00", "5:30", "2:05", "0:00"), listOf(0.0, 59.2, 60.0, 330.0, 125.0, -5.0).map(::mmss))
        assertEquals(listOf("0:00", "0:59", "1:04:12", "1:00:00", "47:05"), listOf(0.0, 59.0, 3852.0, 3600.0, 2825.0).map(::hms))
        assertEquals(listOf(330.0, 330.0, 330.0, 125.0, 720.0, 60.0), listOf("5:30", "5.5", "330", "2:05", "12", "1:").map(::parseMS))
    }

    @Test fun numIsForgiving() {
        assertEquals(57.5, num("57,5"), 0.0) // German keyboards
        assertEquals(12.0, num(" 12kg"), 0.0)
        assertEquals(0.0, num("abc"), 0.0)
        assertEquals(0.0, num(""), 0.0)
        assertEquals(0.0, num("1e999"), 0.0)
        assertEquals(-3.0, num("-3"), 0.0)
        assertEquals(0.5, num(".5"), 0.0)
    }

    @Test fun rirIsStoredAsRpe() {
        val f = fields("bench", Effort.RIR, WeightUnit.KG).first { it.k == FieldKey.RPE }
        assertEquals(8.0, fromRaw(f, "2")!!, 0.0)
        assertEquals("2", toRaw(f, 8.0))
        assertEquals("2", fmtF(f, 8.0))
        assertNull(fromRaw(f, "  "))
    }

    @Test fun inputsAreClamped() {
        val w = fields("bench", Effort.RPE, WeightUnit.KG).first { it.k == FieldKey.WEIGHT }
        assertEquals(0.0, fromRaw(w, "-20")!!, 0.0)
        assertEquals(100_000.0, fromRaw(w, "99999999999")!!, 0.0)
        assertEquals("BW", fmtF(w, 0.0))
    }

    @Test fun fieldsFollowEffortSetting() {
        assertEquals(2, fields("bench", Effort.OFF, WeightUnit.KG).size)
        assertEquals("RPE·RIR", fields("bench", Effort.BOTH, WeightUnit.KG)[2].h)
        assertEquals("lb", fields("bench", Effort.RPE, WeightUnit.LB)[0].h)
        assertEquals(listOf("Min", "/500m", "Damp"), fields("rower", Effort.RPE, WeightUnit.KG).map { it.h })
    }
}
