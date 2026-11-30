package app.gymcel.domain

import kotlinx.serialization.Serializable
import kotlin.random.Random

/** Keys of the values a set can carry. Strength sets use WEIGHT/REPS/RPE, cardio sets MIN/PACE/LEVEL. */
@Serializable
enum class FieldKey { WEIGHT, REPS, RPE, MIN, PACE, LEVEL }

@Serializable
data class SetValues(
    val weight: Double? = null,
    val reps: Double? = null,
    val rpe: Double? = null,
    val min: Double? = null,
    val pace: Double? = null,
    val level: Double? = null,
) {
    operator fun get(k: FieldKey): Double? = when (k) {
        FieldKey.WEIGHT -> weight
        FieldKey.REPS -> reps
        FieldKey.RPE -> rpe
        FieldKey.MIN -> min
        FieldKey.PACE -> pace
        FieldKey.LEVEL -> level
    }

    fun with(k: FieldKey, v: Double?): SetValues = when (k) {
        FieldKey.WEIGHT -> copy(weight = v)
        FieldKey.REPS -> copy(reps = v)
        FieldKey.RPE -> copy(rpe = v)
        FieldKey.MIN -> copy(min = v)
        FieldKey.PACE -> copy(pace = v)
        FieldKey.LEVEL -> copy(level = v)
    }
}

@Serializable
enum class Effort { OFF, RPE, RIR, BOTH }

@Serializable
enum class WeightUnit { KG, LB }

@Serializable
enum class Screen { HOME, ROUTINES, EXERCISES, HISTORY, PROFILE, HIST_DETAIL, EDIT, ACTIVE, SUMMARY }

// ---------- Routines ----------

@Serializable
data class PlanSet(val id: String = newId(), val v: SetValues = SetValues(), override val side: Side? = null) : Sided<PlanSet> {
    override fun sided(side: Side?, fresh: Boolean) = copy(id = if (fresh) newId() else id, side = side)
}

@Serializable
data class PlanExercise(
    val key: String = newId(),
    val exId: String,
    val rest: Int = DEFAULT_REST,
    val sets: List<PlanSet> = emptyList(),
    /** Unilateral: every set is logged per side (see [Side]). */
    val uni: Boolean = false,
)

@Serializable
data class Routine(val id: String = newId(), val name: String, val exercises: List<PlanExercise> = emptyList())

// ---------- History ----------

@Serializable
data class HistSet(
    val id: String = newId(),
    val v: SetValues = SetValues(),
    val done: Boolean = true,
    val note: String = "",
    override val side: Side? = null,
) : Sided<HistSet> {
    override fun sided(side: Side?, fresh: Boolean) = copy(id = if (fresh) newId() else id, side = side)
}

@Serializable
data class HistExercise(
    val key: String = newId(),
    val exId: String,
    val rest: Int? = null,
    val skipped: Boolean = false,
    val sets: List<HistSet> = emptyList(),
    /** Unilateral: every set is logged per side (see [Side]). */
    val uni: Boolean = false,
)

@Serializable
data class HistoryEntry(
    val id: String = newId(),
    val name: String,
    /** Wall-clock time the workout belongs to (start of the original session). */
    val dateMs: Long,
    val durSec: Long,
    val sets: Int,
    val vol: Long,
    val kcal: Int,
    val exercises: List<HistExercise> = emptyList(),
)

// ---------- Active workout ----------

@Serializable
data class ActiveSet(
    val id: String = newId(),
    val v: SetValues = SetValues(),
    /** Raw text the user typed per field; overrides the ghosted previous value when the set is logged. */
    val inp: Map<FieldKey, String> = emptyMap(),
    val done: Boolean = false,
    val doneAt: Long = 0,
    val note: String = "",
    val prev: SetValues? = null,
    override val side: Side? = null,
) : Sided<ActiveSet> {
    override fun sided(side: Side?, fresh: Boolean) = copy(id = if (fresh) newId() else id, side = side)
}

@Serializable
data class ActiveExercise(
    val key: String = newId(),
    val exId: String,
    val rest: Int = DEFAULT_REST,
    val skipped: Boolean = false,
    val sets: List<ActiveSet> = emptyList(),
    /** Unilateral: every set is logged per side (see [Side]). */
    val uni: Boolean = false,
)

@Serializable
data class ActiveWorkout(
    val workoutId: String? = null,
    val name: String = "Workout",
    val start: Long,
    val histId: String? = null,
    val histDate: Long? = null,
    val exercises: List<ActiveExercise> = emptyList(),
    val focus: String? = null,
    val sel: Int = 0,
    /** When a saved workout was reopened; [start] is then backdated by the time it already had. */
    val since: Long? = null,
)

/**
 * The routine question of a workout that was finished on its own: whether the routine should take over
 * its [exercises] (or, without a routine, become one). Kept until the user is back to answer it.
 */
@Serializable
data class RoutineQuestion(val workoutId: String? = null, val name: String, val exercises: List<PlanExercise> = emptyList(), val changes: List<String> = emptyList())

@Serializable
data class RestTimer(val end: Long, val total: Int, val done: Boolean = false)

// ---------- Draft (create / edit) ----------

@Serializable
data class DraftSet(
    val id: String = newId(),
    val raw: Map<FieldKey, String> = emptyMap(),
    /** Values of fields that aren't shown with the current settings, preserved on save. */
    val orig: SetValues = SetValues(),
    override val side: Side? = null,
) : Sided<DraftSet> {
    override fun sided(side: Side?, fresh: Boolean) = copy(id = if (fresh) newId() else id, side = side)
}

@Serializable
data class DraftExercise(val key: String = newId(), val exId: String, val rest: Int = DEFAULT_REST, val sets: List<DraftSet> = emptyList(), val uni: Boolean = false)

@Serializable
data class Draft(val id: String? = null, val name: String = "", val exercises: List<DraftExercise> = emptyList())

// ---------- Persisted slices ----------

@Serializable
data class Settings(
    /** Off for new installs: most people log weight and reps and nothing else. */
    val effort: Effort = Effort.OFF,
    val unit: WeightUnit = WeightUnit.KG,
    val weightKg: Double = 80.0,
    val heightCm: Int = 178,
    /** Which side of a unilateral exercise is done first. */
    val firstSide: Side = Side.L,
    /** Home with several starred routines: the one not done for the longest comes first. */
    val homeNextFirst: Boolean = true,
    /** Home with several starred routines: the one done most recently is marked "Last". */
    val homeShowLast: Boolean = true,
)

/** Both sides, the one done first first. */
fun Settings.sideOrder() = listOf(firstSide, firstSide.other())

@Serializable
data class LibraryData(
    val version: Int = 1,
    val workouts: List<Routine> = emptyList(),
    /** Older saves starred a single routine; [Logic.sanitize] moves it into [starred]. */
    val defaultId: String? = null,
    /** Routines shown on the home screen. One starts straight from "Workout?", several are listed to pick from. */
    val starred: List<String> = emptyList(),
    val settings: Settings = Settings(),
    val custom: List<CustomExercise> = emptyList(),
)

/** An exercise the user created (or imported with a friend's routine). Deleting only archives it, so history keeps its name. */
@Serializable
data class CustomExercise(
    val id: String,
    val name: String,
    val muscle: String,
    val eq: String,
    val cal: CalKind? = null,
    val archived: Boolean = false,
    /** Done one side at a time by default. */
    val uni: Boolean = false,
)

/** Everything worth keeping, as one file the user can save somewhere and bring back later. */
@Serializable
data class BackupFile(val app: String = "", val format: Int = 1, val exportedAt: Long = 0, val library: LibraryData = LibraryData(), val history: HistoryData = HistoryData())

@Serializable
data class HistoryData(val version: Int = 1, val entries: List<HistoryEntry> = emptyList())

@Serializable
data class SessionData(
    val version: Int = 1,
    val screen: Screen = Screen.HOME,
    val back: Screen = Screen.HOME,
    val active: ActiveWorkout? = null,
    val rest: RestTimer? = null,
    val draft: Draft? = null,
    val endedAt: Long? = null,
    val histId: String? = null,
    /** Still to be asked about a workout that finished on its own. */
    val question: RoutineQuestion? = null,
)

// ---------- Transient UI state (not persisted) ----------

enum class SheetMode { DRAFT, ACTIVE, SWAP }

data class SheetState(val mode: SheetMode, val key: String? = null)

sealed interface ConfirmAction {
    data class StartWorkout(val src: StartSource) : ConfirmAction
    data class SaveHistoryAsRoutine(val histId: String, val name: String) : ConfirmAction
    data class RestoreRoutine(val histId: String, val routineId: String) : ConfirmAction
    data class ContinueHistory(val histId: String) : ConfirmAction
    data class DeleteRoutine(val routineId: String) : ConfirmAction
    data class DeleteHistory(val histId: String) : ConfirmAction
    data class DeleteExercise(val id: String) : ConfirmAction
    /** Saves the finished workout; [updateRoutine] also makes the routine match it (or creates one). */
    data class Finish(val updateRoutine: Boolean) : ConfirmAction
    /** The answer to [SessionData.question]: the same choice, for a workout that is already saved. */
    data class AnswerQuestion(val updateRoutine: Boolean) : ConfirmAction
    data object DiscardWorkout : ConfirmAction
    data class ConvertUnit(val unit: WeightUnit) : ConfirmAction
    data class RestoreBackup(val backup: BackupFile) : ConfirmAction
}

/** A question with "Cancel" and [ok]. With [alt] the second button is another answer ([altAction]) instead of Cancel. */
data class Confirm(val title: String, val body: String, val ok: String, val action: ConfirmAction, val alt: String? = null, val altAction: ConfirmAction? = null)

/** A short notice. [routines] adds a "View" button that opens Routines. */
data class Toast(val text: String, val id: Long, val routines: Boolean = false)

/** The create / edit exercise form. [addTo] is set when it was opened from the add-exercise sheet. */
data class ExForm(
    val editId: String? = null,
    val name: String = "",
    val muscle: String = "Chest",
    val eq: String = "Barbell",
    val cardio: Boolean = false,
    val cal: CalKind = CalKind.RUN,
    val addTo: SheetMode? = null,
    val uni: Boolean = false,
)

data class ImportState(val text: String = "", val preview: SharedRoutine? = null, val error: String? = null)

data class UiState(
    val drawer: Boolean = false,
    val chooser: Boolean = false,
    val sheet: SheetState? = null,
    val q: String = "",
    val muscle: String = "All",
    val menu: String? = null,
    val confirm: Confirm? = null,
    val toast: Toast? = null,
    val launching: Boolean = false,
    /** The starred routine picked on the home screen; null starts the next one in line. */
    val launchId: String? = null,
    val sumT0: Long? = null,
    val exForm: ExForm? = null,
    val share: String? = null,
    val importing: ImportState? = null,
    val exQ: String = "",
    val exMuscle: String = "All",
    /** Exercise whose progress chart is open on the summary screen. */
    val exStats: String? = null,
    /** Duration (seconds) being edited for the history entry on screen. */
    val durEdit: Long? = null,
)

data class AppState(
    val library: LibraryData = LibraryData(),
    val history: HistoryData = HistoryData(),
    val session: SessionData = SessionData(),
    val ui: UiState = UiState(),
)

const val DEFAULT_REST = 120

fun newId(): String {
    val chars = "abcdefghijklmnopqrstuvwxyz0123456789"
    return buildString(12) { repeat(12) { append(chars[Random.nextInt(chars.length)]) } }
}
