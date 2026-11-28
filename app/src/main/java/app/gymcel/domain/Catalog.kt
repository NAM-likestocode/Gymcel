package app.gymcel.domain

import kotlinx.serialization.Serializable
import java.math.BigDecimal
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToLong

@Serializable
enum class CalKind { RUN, BIKE, SEATED, ROW, ELLIP, STAIRS }

data class LibEx(
    val id: String,
    val name: String,
    val muscle: String,
    val eq: String,
    val cal: CalKind? = null,
    val custom: Boolean = false,
    /** Done one side at a time by default. */
    val uni: Boolean = false,
) {
    val isCardio get() = cal != null
}

private val UNILATERAL = setOf(
    "lunge", "bss", "reverse_lunge", "step_up", "sl_rdl", "db_row", "conc_curl", "kickback", "cable_kickback",
    "leg_ext_uni", "db_snatch", "tgu",
)

private fun ex(id: String, name: String, muscle: String, eq: String, cal: CalKind? = null) = LibEx(id, name, muscle, eq, cal, uni = id in UNILATERAL)

/** Built-in exercises. Ids are persisted and shared between phones: never change or reuse one. */
val LIB = listOf(
    // Chest
    ex("bench", "Bench Press", "Chest", "Barbell"),
    ex("incline", "Incline Dumbbell Press", "Chest", "Dumbbell"),
    ex("fly", "Cable Fly", "Chest", "Cable"),
    ex("dip", "Dip", "Chest", "Bodyweight"),
    ex("incline_bench", "Incline Bench Press", "Chest", "Barbell"),
    ex("decline_bench", "Decline Bench Press", "Chest", "Barbell"),
    ex("db_bench", "Dumbbell Bench Press", "Chest", "Dumbbell"),
    ex("db_fly", "Dumbbell Fly", "Chest", "Dumbbell"),
    ex("chest_press", "Chest Press", "Chest", "Machine"),
    ex("pec_deck", "Pec Deck", "Chest", "Machine"),
    ex("pushup", "Push-up", "Chest", "Bodyweight"),
    ex("smith_bench", "Smith Machine Bench Press", "Chest", "Smith machine"),
    ex("low_cable_fly", "Low-to-High Cable Fly", "Chest", "Cable"),
    // Shoulders
    ex("ohp", "Overhead Press", "Shoulders", "Barbell"),
    ex("lat", "Lateral Raise", "Shoulders", "Dumbbell"),
    ex("facepull", "Face Pull", "Shoulders", "Cable"),
    ex("db_shoulder", "Dumbbell Shoulder Press", "Shoulders", "Dumbbell"),
    ex("arnold", "Arnold Press", "Shoulders", "Dumbbell"),
    ex("shoulder_press_m", "Shoulder Press", "Shoulders", "Machine"),
    ex("cable_lat", "Cable Lateral Raise", "Shoulders", "Cable"),
    ex("machine_lat", "Lateral Raise Machine", "Shoulders", "Machine"),
    ex("front_raise", "Front Raise", "Shoulders", "Dumbbell"),
    ex("rear_fly", "Reverse Fly", "Shoulders", "Dumbbell"),
    ex("rear_delt_m", "Rear Delt Fly", "Shoulders", "Machine"),
    ex("upright_row", "Upright Row", "Shoulders", "Barbell"),
    ex("shrug", "Barbell Shrug", "Shoulders", "Barbell"),
    ex("db_shrug", "Dumbbell Shrug", "Shoulders", "Dumbbell"),
    ex("landmine_press", "Landmine Press", "Shoulders", "Barbell"),
    ex("push_press", "Push Press", "Shoulders", "Barbell"),
    // Arms
    ex("pushdown", "Triceps Pushdown", "Arms", "Cable"),
    ex("curl", "Barbell Curl", "Arms", "Barbell"),
    ex("hammer", "Hammer Curl", "Arms", "Dumbbell"),
    ex("db_curl", "Dumbbell Curl", "Arms", "Dumbbell"),
    ex("incline_curl", "Incline Dumbbell Curl", "Arms", "Dumbbell"),
    ex("preacher", "Preacher Curl", "Arms", "Barbell"),
    ex("ez_curl", "EZ Bar Curl", "Arms", "Barbell"),
    ex("cable_curl", "Cable Curl", "Arms", "Cable"),
    ex("conc_curl", "Concentration Curl", "Arms", "Dumbbell"),
    ex("reverse_curl", "Reverse Curl", "Arms", "Barbell"),
    ex("rope_pushdown", "Rope Pushdown", "Arms", "Cable"),
    ex("skull", "Skull Crusher", "Arms", "Barbell"),
    ex("oh_ext", "Overhead Cable Extension", "Arms", "Cable"),
    ex("db_oh_ext", "Dumbbell Overhead Extension", "Arms", "Dumbbell"),
    ex("cgbp", "Close-Grip Bench Press", "Arms", "Barbell"),
    ex("kickback", "Triceps Kickback", "Arms", "Dumbbell"),
    ex("bench_dip", "Bench Dip", "Arms", "Bodyweight"),
    ex("wrist_curl", "Wrist Curl", "Arms", "Dumbbell"),
    // Legs
    ex("squat", "Back Squat", "Legs", "Barbell"),
    ex("rdl", "Romanian Deadlift", "Legs", "Barbell"),
    ex("legpress", "Leg Press", "Legs", "Machine"),
    ex("lunge", "Walking Lunge", "Legs", "Dumbbell"),
    ex("calf", "Standing Calf Raise", "Legs", "Machine"),
    ex("front_squat", "Front Squat", "Legs", "Barbell"),
    ex("goblet", "Goblet Squat", "Legs", "Dumbbell"),
    ex("hack", "Hack Squat", "Legs", "Machine"),
    ex("smith_squat", "Smith Machine Squat", "Legs", "Smith machine"),
    ex("pendulum", "Pendulum Squat", "Legs", "Machine"),
    ex("belt_squat", "Belt Squat", "Legs", "Machine"),
    ex("bss", "Bulgarian Split Squat", "Legs", "Dumbbell"),
    ex("reverse_lunge", "Reverse Lunge", "Legs", "Dumbbell"),
    ex("step_up", "Step-up", "Legs", "Dumbbell"),
    ex("leg_ext", "Leg Extension", "Legs", "Machine"),
    ex("leg_curl", "Lying Leg Curl", "Legs", "Machine"),
    ex("seated_leg_curl", "Seated Leg Curl", "Legs", "Machine"),
    ex("nordic", "Nordic Curl", "Legs", "Bodyweight"),
    ex("db_rdl", "Dumbbell Romanian Deadlift", "Legs", "Dumbbell"),
    ex("sumo_dl", "Sumo Deadlift", "Legs", "Barbell"),
    ex("seated_calf", "Seated Calf Raise", "Legs", "Machine"),
    // Glutes
    ex("hip_thrust", "Hip Thrust", "Glutes", "Barbell"),
    ex("glute_bridge", "Glute Bridge", "Glutes", "Bodyweight"),
    ex("cable_kickback", "Cable Glute Kickback", "Glutes", "Cable"),
    ex("abductor", "Hip Abduction", "Glutes", "Machine"),
    ex("adductor", "Hip Adduction", "Glutes", "Machine"),
    ex("pull_through", "Cable Pull-Through", "Glutes", "Cable"),
    ex("sl_rdl", "Single-Leg Romanian Deadlift", "Glutes", "Dumbbell"),
    // Back
    ex("deadlift", "Deadlift", "Back", "Barbell"),
    ex("pullup", "Pull-up", "Back", "Bodyweight"),
    ex("row", "Barbell Row", "Back", "Barbell"),
    ex("latpd", "Lat Pulldown", "Back", "Cable"),
    ex("chinup", "Chin-up", "Back", "Bodyweight"),
    ex("assisted_pullup", "Assisted Pull-up", "Back", "Machine"),
    ex("close_pd", "Close-Grip Pulldown", "Back", "Cable"),
    ex("straight_pd", "Straight-Arm Pulldown", "Back", "Cable"),
    ex("db_row", "One-Arm Dumbbell Row", "Back", "Dumbbell"),
    ex("cable_row", "Seated Cable Row", "Back", "Cable"),
    ex("tbar", "T-Bar Row", "Back", "Barbell"),
    ex("pendlay", "Pendlay Row", "Back", "Barbell"),
    ex("chest_row", "Chest-Supported Row", "Back", "Machine"),
    ex("inverted_row", "Inverted Row", "Back", "Bodyweight"),
    ex("trap_dl", "Trap Bar Deadlift", "Back", "Barbell"),
    ex("rack_pull", "Rack Pull", "Back", "Barbell"),
    ex("good_morning", "Good Morning", "Back", "Barbell"),
    ex("back_ext", "Back Extension", "Back", "Bodyweight"),
    // Core
    ex("legraise", "Hanging Leg Raise", "Core", "Bodyweight"),
    ex("cablecrunch", "Cable Crunch", "Core", "Cable"),
    ex("knee_raise", "Captain’s Chair Knee Raise", "Core", "Bodyweight"),
    ex("crunch", "Crunch", "Core", "Bodyweight"),
    ex("situp", "Sit-up", "Core", "Bodyweight"),
    ex("decline_situp", "Decline Sit-up", "Core", "Bodyweight"),
    ex("ab_wheel", "Ab Wheel Rollout", "Core", "Other"),
    ex("russian", "Russian Twist", "Core", "Bodyweight"),
    ex("pallof", "Pallof Press", "Core", "Cable"),
    ex("woodchop", "Cable Woodchop", "Core", "Cable"),
    ex("side_bend", "Dumbbell Side Bend", "Core", "Dumbbell"),
    ex("dead_bug", "Dead Bug", "Core", "Bodyweight"),
    ex("v_up", "V-up", "Core", "Bodyweight"),
    // Full body
    ex("kb_swing", "Kettlebell Swing", "Full body", "Kettlebell"),
    ex("power_clean", "Power Clean", "Full body", "Barbell"),
    ex("clean_press", "Clean and Press", "Full body", "Barbell"),
    ex("snatch", "Snatch", "Full body", "Barbell"),
    ex("db_snatch", "Dumbbell Snatch", "Full body", "Dumbbell"),
    ex("thruster", "Thruster", "Full body", "Barbell"),
    ex("tgu", "Turkish Get-up", "Full body", "Kettlebell"),
    ex("wall_ball", "Wall Ball", "Full body", "Other"),
    ex("burpee", "Burpee", "Full body", "Bodyweight"),
    ex("box_jump", "Box Jump", "Full body", "Bodyweight"),
    // From the FBEOD program
    ex("shoulder_press_wide", "Shoulder Press Machine (Wide Grip/Top Half)", "Shoulders", "Machine"),
    ex("recline_curl", "Recline Curl", "Arms", "Cable"),
    ex("rear_delt_cable_fly", "Rear Delt Reverse Cable Fly", "Shoulders", "Cable"),
    ex("band_pressdown", "Tricep Band Pressdown", "Arms", "Band"),
    ex("hinge_bendover", "Hinge Bendover", "Back", "Bodyweight"),
    ex("wide_lat_pd", "Wide Grip Lat Pulldown", "Back", "Cable"),
    ex("leg_ext_uni", "Leg Extension Unilateral", "Legs", "Machine"),
    ex("atlantis_pec_deck", "Atlantis Pec Deck", "Chest", "Machine"),
    ex("kelso_shrug", "Chest Supported T-Bar Kelso Shrug", "Back", "Machine"),
    ex("ab_crunch_m", "Ab Crunch Machine", "Core", "Machine"),
    ex("tnf_incline", "TNF Incline Press", "Chest", "Machine"),
    ex("reverse_ez_curl", "Seated Reverse EZ-Bar Curl", "Arms", "Barbell"),
    ex("jm_press_m", "JM Press Machine Plate Loaded", "Arms", "Machine"),
    // Cardio
    ex("treadmill", "Treadmill", "Cardio", "Pace · incline", CalKind.RUN),
    ex("outdoor_run", "Outdoor Run", "Cardio", "Pace · incline", CalKind.RUN),
    ex("walk", "Walk", "Cardio", "Pace · incline", CalKind.RUN),
    ex("bike", "Upright Bike", "Cardio", "Speed · resistance", CalKind.BIKE),
    ex("spin", "Spin Bike", "Cardio", "Speed · resistance", CalKind.BIKE),
    ex("airbike", "Air Bike", "Cardio", "Speed · resistance", CalKind.BIKE),
    ex("seated", "Seated Bike", "Cardio", "Speed · resistance", CalKind.SEATED),
    ex("recumbent", "Recumbent Bike", "Cardio", "Speed · resistance", CalKind.SEATED),
    ex("rower", "Rowing Machine", "Cardio", "Split · damper", CalKind.ROW),
    ex("skierg", "SkiErg", "Cardio", "Split · damper", CalKind.ROW),
    ex("elliptical", "Elliptical", "Cardio", "Speed · resistance", CalKind.ELLIP),
    ex("arc", "Arc Trainer", "Cardio", "Speed · resistance", CalKind.ELLIP),
    ex("stairs", "Stair Climber", "Cardio", "Steps/min · level", CalKind.STAIRS),
)

val MUSCLES = listOf("All", "Mine", "Chest", "Back", "Legs", "Glutes", "Shoulders", "Arms", "Core", "Full body", "Cardio")

/** Muscle groups and equipment offered when creating an exercise. */
val CUSTOM_MUSCLES = listOf("Chest", "Back", "Legs", "Glutes", "Shoulders", "Arms", "Core", "Full body")
val CUSTOM_EQUIPMENT = listOf("Barbell", "Dumbbell", "Cable", "Machine", "Bodyweight", "Kettlebell", "Smith machine", "Band", "Other")

/** How each cardio "logs like" option is labelled in the create-exercise form. */
val CARDIO_KINDS = listOf(
    CalKind.RUN to "Treadmill / run", CalKind.BIKE to "Bike", CalKind.ROW to "Rower", CalKind.ELLIP to "Elliptical", CalKind.STAIRS to "Stairs",
)

fun cardioEq(k: CalKind) = when (k) {
    CalKind.RUN -> "Pace · incline"
    CalKind.ROW -> "Split · damper"
    CalKind.STAIRS -> "Steps/min · level"
    else -> "Speed · resistance"
}

private val LIB_BY_ID = LIB.associateBy { it.id }

fun isBuiltin(id: String) = id in LIB_BY_ID

/**
 * The user's own exercises, kept in sync with [LibraryData.custom] by [Logic.syncRegistry] so that
 * lookups by id work everywhere without threading state through every call.
 */
object Registry {
    @Volatile
    var custom: Map<String, LibEx> = emptyMap()
        private set
    private var source: List<CustomExercise>? = null

    fun sync(list: List<CustomExercise>) {
        if (list === source) return
        source = list
        custom = list.associate { it.id to LibEx(it.id, it.name, it.muscle, it.eq, it.cal, custom = true, uni = it.uni && it.cal == null) }
    }
}

fun byId(id: String): LibEx = LIB_BY_ID[id] ?: Registry.custom[id] ?: LibEx(id, id, "", "")
fun isCardio(id: String) = byId(id).isCardio

// ---------- Number helpers ----------

private val NUM_RE = Regex("^[+-]?(\\d+\\.?\\d*|\\.\\d+)([eE][+-]?\\d+)?")

/** parseFloat-like: reads the leading number, accepts a decimal comma, returns 0 for garbage. */
fun num(s: String?): Double {
    if (s == null) return 0.0
    val m = NUM_RE.find(s.trim().replace(',', '.')) ?: return 0.0
    val d = m.value.toDoubleOrNull() ?: return 0.0
    return if (d.isFinite()) d else 0.0
}

fun fmtW(w: Double): String {
    if (!w.isFinite()) return "0"
    val r = (w * 100).roundToLong() / 100.0
    return BigDecimal.valueOf(r).stripTrailingZeros().toPlainString().let { if (it == "-0") "0" else it }
}

fun mmss(sec: Double): String {
    val s = max(0.0, ceil(sec)).toLong()
    return "${s / 60}:${(s % 60).toString().padStart(2, '0')}"
}

fun hms(sec: Double): String {
    val s = max(0.0, floor(sec)).toLong()
    val h = s / 3600
    val m = s % 3600 / 60
    val x = s % 60
    return (if (h > 0) "$h:${m.toString().padStart(2, '0')}" else "$m") + ":" + x.toString().padStart(2, '0')
}

fun parseMS(str: String): Double {
    val t = str.trim()
    if (t.contains(':')) {
        val parts = t.split(':')
        return num(parts[0]) * 60 + num(parts.getOrNull(1))
    }
    val n = num(t)
    return if (n < 20) (n * 60).roundToLong().toDouble() else n
}

fun thousands(n: Long): String = String.format(Locale.US, "%,d", n)

private val DATE_FMT = DateTimeFormatter.ofPattern("EEE, MMM d", Locale.ENGLISH)
private val DATE_FMT_Y = DateTimeFormatter.ofPattern("EEE, MMM d, yyyy", Locale.ENGLISH)

fun sameDay(a: Long, b: Long, zone: ZoneId = ZoneId.systemDefault()): Boolean =
    Instant.ofEpochMilli(a).atZone(zone).toLocalDate() == Instant.ofEpochMilli(b).atZone(zone).toLocalDate()

fun fmtDate(ms: Long, now: Long, zone: ZoneId = ZoneId.systemDefault()): String {
    if (sameDay(ms, now, zone)) return "Today"
    val d = Instant.ofEpochMilli(ms).atZone(zone)
    val n = Instant.ofEpochMilli(now).atZone(zone)
    return (if (d.year == n.year) DATE_FMT else DATE_FMT_Y).format(d)
}

// ---------- Fields ----------

data class Field(
    val k: FieldKey,
    val h: String,
    val l: String,
    val step: Double,
    val min: Double,
    val max: Double,
    val time: Boolean = false,
    val opt: Boolean = false,
    val inv: Boolean = false,
    val both: Boolean = false,
) {
    fun fmt(v: Double): String = if (time) mmss(v) else fmtW(v)
}

private object F {
    val min = Field(FieldKey.MIN, "Min", "Time · min", 1.0, 1.0, 300.0)
    val paceKm = Field(FieldKey.PACE, "/km", "Pace · per km", 5.0, 150.0, 1200.0, time = true)
    val pace500 = Field(FieldKey.PACE, "/500m", "Split · per 500 m", 1.0, 80.0, 240.0, time = true)
    val speed = Field(FieldKey.PACE, "km/h", "Speed · km/h", 0.5, 3.0, 60.0)
    val spm = Field(FieldKey.PACE, "Spm", "Steps · per min", 5.0, 30.0, 180.0)
    val incline = Field(FieldKey.LEVEL, "Incl%", "Incline · %", 0.5, 0.0, 15.0)
    val resist = Field(FieldKey.LEVEL, "Lvl", "Resistance", 1.0, 1.0, 20.0)
    val damper = Field(FieldKey.LEVEL, "Damp", "Damper", 1.0, 1.0, 10.0)
}

private val CF = mapOf(
    CalKind.RUN to listOf(F.min, F.paceKm, F.incline),
    CalKind.BIKE to listOf(F.min, F.speed, F.resist),
    CalKind.SEATED to listOf(F.min, F.speed, F.resist),
    CalKind.ROW to listOf(F.min, F.pace500, F.damper),
    CalKind.ELLIP to listOf(F.min, F.speed, F.resist),
    CalKind.STAIRS to listOf(F.min, F.spm, F.resist),
)

/** Default min / pace / level for a freshly added cardio machine. */
val CDEF = mapOf(
    CalKind.RUN to Triple(20.0, 330.0, 1.0),
    CalKind.BIKE to Triple(20.0, 25.0, 8.0),
    CalKind.SEATED to Triple(20.0, 22.0, 6.0),
    CalKind.ROW to Triple(10.0, 125.0, 5.0),
    CalKind.ELLIP to Triple(20.0, 8.0, 8.0),
    CalKind.STAIRS to Triple(15.0, 70.0, 6.0),
)

fun unitLabel(u: WeightUnit) = if (u == WeightUnit.LB) "lb" else "kg"

fun fields(exId: String, effort: Effort, unit: WeightUnit): List<Field> {
    byId(exId).cal?.let { return CF.getValue(it) }
    val u = unitLabel(unit)
    val base = listOf(
        Field(FieldKey.WEIGHT, u, "Weight · $u", 2.5, 0.0, 999.0),
        Field(FieldKey.REPS, "Reps", "Reps", 1.0, 0.0, 200.0),
    )
    if (effort == Effort.OFF) return base
    val r = effort == Effort.RIR
    return base + Field(
        FieldKey.RPE,
        h = if (effort == Effort.BOTH) "RPE·RIR" else if (r) "RIR" else "RPE",
        l = if (r) "Reps in reserve" else "RPE",
        step = 0.5, min = 5.0, max = 10.0, opt = true, inv = r, both = effort == Effort.BOTH,
    )
}

/** Hard bounds for anything typed, so a fat-fingered value can't poison stats or layout. */
private const val MAX_VALUE = 100_000.0

fun fmtF(f: Field, v: Double?): String {
    if (v == null) return "—"
    if (f.k == FieldKey.WEIGHT && v == 0.0) return "BW"
    if (f.time) return mmss(v)
    if (f.inv) return fmtW(10 - v)
    return fmtW(v)
}

fun toRaw(f: Field, v: Double?): String {
    if (v == null) return ""
    if (f.time) return mmss(v)
    if (f.inv) return fmtW(10 - v)
    return fmtW(v)
}

fun fromRaw(f: Field, str: String?): Double? {
    val t = str?.trim().orEmpty()
    if (t.isEmpty()) return if (f.opt) null else 0.0
    val v = if (f.time) parseMS(t) else num(t).let { if (f.inv) 10 - it else it }
    return v.coerceIn(-MAX_VALUE, MAX_VALUE).let { if (f.k == FieldKey.RPE) it else max(0.0, it) }
}

fun hasText(s: String?) = s != null && s.trim().isNotEmpty()

// ---------- Calories ----------

fun rmrDay(w: Double, h: Int): Long = max(800.0, 10 * w + 6.25 * h - 5 * 30 - 78).roundToLong()

fun kcalOf(exId: String, v: SetValues, bw: Double, heightCm: Int): Int {
    val c = byId(exId).cal ?: return 0
    val m = v.min ?: 0.0
    val p = v.pace ?: 0.0
    val lv = v.level ?: 0.0
    var pm = when (c) {
        CalKind.RUN -> {
            val s = if (p != 0.0) 60000 / p else 0.0
            val g = lv / 100
            val vo2 = if (s > 134) 0.2 * s + 0.9 * s * g + 3.5 else 0.1 * s + 1.8 * s * g + 3.5
            vo2 * bw / 1000 * 5
        }
        CalKind.ROW -> {
            val w = if (p != 0.0) 2.8 / (p / 500).pow(3) else 0.0
            (3.44 * w + 300 * bw / 80) / 60
        }
        else -> {
            val met = when (c) {
                CalKind.BIKE -> 2 + p * 0.18 + lv * 0.25
                CalKind.SEATED -> 1.8 + p * 0.14 + lv * 0.2
                CalKind.ELLIP -> 3 + p * 0.25 + lv * 0.2
                else -> 2 + p * 0.06 + lv * 0.1
            }
            met * 3.5 * bw / 200
        }
    }
    val rmr = max(800.0, 10 * bw + 6.25 * heightCm - 5 * 30 - 78) / 1440
    pm = pm - 3.5 * bw / 200 + rmr
    val r = (max(0.0, pm) * m)
    return if (r.isFinite()) r.roundToLong().coerceIn(0, Int.MAX_VALUE.toLong()).toInt() else 0
}

// ---------- Seeds ----------

fun mkS(id: String, n: Int, weight: Double, reps: Double, rpe: Double?, rest: Int = DEFAULT_REST) =
    PlanExercise(exId = id, rest = rest, sets = List(n) { PlanSet(v = SetValues(weight = weight, reps = reps, rpe = rpe)) })

fun mkC(id: String, min: Double, pace: Double, level: Double, n: Int = 1) =
    PlanExercise(exId = id, rest = 60, sets = List(n) { PlanSet(v = SetValues(min = min, pace = pace, level = level)) })

/** The FBEOD (full body every other day) program, in order. Weights start empty so you fill in your own. */
private val FBEOD_EXERCISES = listOf(
    "shoulder_press_wide", "recline_curl", "rear_delt_cable_fly", "band_pressdown", "hinge_bendover",
    "machine_lat", "wide_lat_pd", "leg_ext_uni", "atlantis_pec_deck", "kelso_shrug",
    "pendulum", "ab_crunch_m", "tnf_incline", "reverse_ez_curl", "jm_press_m",
)

/**
 * The routine a new install starts with: one day, the plainest exercise for each part of the body.
 * It's a placeholder to get going with; people are nudged to build their own.
 */
private val FULL_BODY_EXERCISES = listOf("legpress", "chest_press", "latpd", "shoulder_press_m", "cable_row", "leg_curl", "db_curl", "pushdown")

/** [n] sets of 10 per exercise with a 2-minute rest timer. Weights start empty so you fill in your own. */
private fun setsOf10(id: String, name: String, exIds: List<String>, n: Int) = Routine(id, name, exIds.map { exId ->
    PlanExercise(exId = exId, rest = DEFAULT_REST, sets = List(n) { PlanSet(v = SetValues(reps = 10.0)) }, uni = byId(exId).uni).sidesFixed()
})

/** Gives the sets of a unilateral exercise their left/right side (and takes it away from the rest). */
fun PlanExercise.sidesFixed() = copy(sets = sets.normSides(uni))

private fun fbeod(id: String) = setsOf10(id, "FBEOD", FBEOD_EXERCISES, 2)
private fun fullBody(id: String) = setsOf10(id, "Full Body", FULL_BODY_EXERCISES, 3)

/** Id of the routine a new install starts with (see [seedLibrary]). */
const val STARTER_ID = "full_body"

/** Built-in templates (Programs). */
val BUILTIN: List<Routine> = listOf(fullBody("p_full_body"), fbeod("p_fbeod"))

/** What a brand-new install starts with. */
fun seedLibrary() = LibraryData(workouts = listOf(fullBody(STARTER_ID)), starred = listOf(STARTER_ID))

fun names(exIds: List<String>) = exIds.joinToString(" · ") { byId(it).name }
fun Routine.namesLine() = names(exercises.map { it.exId })
fun HistoryEntry.namesLine() = names(exercises.map { it.exId })
