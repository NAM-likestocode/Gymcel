package app.gymcel.domain

/** What an exercise's progress is measured in. */
enum class Metric { WEIGHT, REPS, MINUTES }

/** One session of an exercise: its best set ([top] weight × [reps]), or total minutes for cardio. */
data class ExPoint(
    val dateMs: Long,
    val top: Double,
    val reps: Double,
    val vol: Double,
    val minutes: Double,
    /** True for the workout on the summary screen right now. */
    val current: Boolean = false,
)

data class ExProgress(val exId: String, val metric: Metric, val points: List<ExPoint>) {
    fun value(p: ExPoint) = when (metric) {
        Metric.WEIGHT -> p.top
        Metric.REPS -> p.reps
        Metric.MINUTES -> p.minutes
    }

    val currentPoint get() = points.lastOrNull { it.current }

    /** The most recent session before the current one (or before the last one if none is current). */
    val previous: ExPoint?
        get() {
            val cur = currentPoint ?: points.lastOrNull() ?: return null
            return points.lastOrNull { it !== cur && it.dateMs <= cur.dateMs }
        }

    val best get() = points.maxOfOrNull { value(it) } ?: 0.0
}

/** How today compares to last time, e.g. +5 kg, or the same weight for 2 more reps. */
data class Delta(val metric: Metric, val diff: Double, val repsDiff: Double = 0.0)

/** A change since last time shown next to one number: set [setIndex]'s [field] went up or down by [diff]. */
data class Mark(val setIndex: Int, val field: FieldKey, val diff: Double)

/** How one set differs from the same set last time; 0 where nothing changed. */
data class SetDiff(val weight: Double = 0.0, val reps: Double = 0.0, val min: Double = 0.0) {
    operator fun get(k: FieldKey): Double? = when (k) {
        FieldKey.WEIGHT -> weight
        FieldKey.REPS -> reps
        FieldKey.MIN -> min
        else -> null
    }
}

object Progress {
    private class Set3(val w: Double, val r: Double, val min: Double)

    private fun point(exId: String, sets: List<Set3>, dateMs: Long, current: Boolean): ExPoint? {
        if (sets.isEmpty()) return null
        return if (isCardio(exId)) {
            ExPoint(dateMs, 0.0, 0.0, 0.0, sets.sumOf { it.min }, current)
        } else {
            val top = sets.maxOf { it.w }
            val reps = sets.filter { it.w == top }.maxOf { it.r }
            ExPoint(dateMs, top, reps, sets.sumOf { it.w * it.r }, 0.0, current)
        }
    }

    private fun histPoint(e: HistExercise, dateMs: Long, current: Boolean) = if (e.skipped) null
    else point(e.exId, e.sets.filter { it.done }.map { Set3(it.v.weight ?: 0.0, it.v.reps ?: 0.0, it.v.min ?: 0.0) }, dateMs, current)

    private fun activePoint(e: ActiveExercise, dateMs: Long) = if (e.skipped) null
    else point(e.exId, e.sets.filter { it.done }.map { Set3(it.v.weight ?: 0.0, it.v.reps ?: 0.0, it.v.min ?: 0.0) }, dateMs, true)

    /**
     * Every logged session of [exId], oldest first. When [active] is given its sets count as the newest
     * session (replacing the history entry it reopened, if any); otherwise [currentHistId] marks which saved
     * workout is the one being looked at. If an exercise appears twice in one workout, its better showing counts.
     */
    fun of(s: AppState, exId: String, active: ActiveWorkout? = null, currentHistId: String? = null): ExProgress {
        val pts = ArrayList<ExPoint>()
        for (h in s.history.entries) {
            if (active != null && h.id == active.histId) continue
            h.exercises.filter { it.exId == exId }.mapNotNull { histPoint(it, h.dateMs, active == null && h.id == currentHistId) }.bestOf()?.let(pts::add)
        }
        if (active != null) {
            val date = active.histDate ?: active.start
            active.exercises.filter { it.exId == exId }.mapNotNull { activePoint(it, date) }.bestOf()?.let(pts::add)
        }
        pts.sortWith(compareBy<ExPoint> { it.dateMs }.thenBy { it.current })
        val metric = when {
            isCardio(exId) -> Metric.MINUTES
            pts.all { it.top == 0.0 } -> Metric.REPS
            else -> Metric.WEIGHT
        }
        // Sessions logged without a weight would read as a drop to 0, so a weight chart leaves them out.
        return ExProgress(exId, metric, if (metric == Metric.WEIGHT) pts.filter { it.top > 0 } else pts)
    }

    private fun List<ExPoint>.bestOf() = maxWithOrNull(compareBy<ExPoint> { it.top }.thenBy { it.reps }.thenBy { it.minutes })

    /** Today against last time, or null when there's nothing to compare with. */
    fun delta(p: ExProgress): Delta? {
        val cur = p.currentPoint ?: return null
        val prev = p.previous ?: return null
        return when (p.metric) {
            Metric.WEIGHT -> Delta(Metric.WEIGHT, cur.top - prev.top, if (cur.top == prev.top) cur.reps - prev.reps else 0.0)
            Metric.REPS -> Delta(Metric.REPS, cur.reps - prev.reps)
            Metric.MINUTES -> Delta(Metric.MINUTES, cur.minutes - prev.minutes)
        }
    }

    /**
     * Where today's change since last time belongs: the logged set that is today's best (index into [sets])
     * and the field that changed. For cardio the change is in total minutes, so the index is -1 unless only
     * one set was done. Null when there's no change, nothing to compare with, or no set in [sets] is the best.
     */
    fun mark(p: ExProgress, sets: List<SetValues>, done: List<Boolean>): Mark? {
        val dl = delta(p) ?: return null
        val cur = p.currentPoint ?: return null
        val doneIdx = sets.indices.filter { done.getOrElse(it) { false } }
        if (dl.metric == Metric.MINUTES) {
            if (dl.diff == 0.0 || doneIdx.isEmpty()) return null
            return Mark(doneIdx.singleOrNull() ?: -1, FieldKey.MIN, dl.diff)
        }
        val i = doneIdx.firstOrNull { (sets[it].weight ?: 0.0) == cur.top && (sets[it].reps ?: 0.0) == cur.reps } ?: return null
        return when {
            dl.metric == Metric.WEIGHT && dl.diff != 0.0 -> Mark(i, FieldKey.WEIGHT, dl.diff)
            dl.metric == Metric.WEIGHT && dl.repsDiff != 0.0 -> Mark(i, FieldKey.REPS, dl.repsDiff)
            dl.metric == Metric.REPS && dl.diff != 0.0 -> Mark(i, FieldKey.REPS, dl.diff)
            else -> null
        }
    }

    /**
     * Every set of a saved workout's exercise against the same set the time before: set 2 against set 2,
     * 1L against 1L. The time before is the latest earlier workout ([beforeMs], not [exceptHistId]) in which
     * the exercise was logged. Null for sets that weren't done or have no counterpart.
     */
    fun setDiffs(s: AppState, e: HistExercise, beforeMs: Long, exceptHistId: String?): List<SetDiff?> {
        val none = List<SetDiff?>(e.sets.size) { null }
        if (e.skipped) return none
        val last = s.history.entries.filter { it.id != exceptHistId && it.dateMs <= beforeMs }.sortedByDescending { it.dateMs }
            .firstNotNullOfOrNull { h -> h.exercises.firstOrNull { it.exId == e.exId && !it.skipped && it.sets.any { x -> x.done } } } ?: return none
        val lastNums = setNumbers(last.sets.map { it.side })
        // A set finds its counterpart by side and number; if last time wasn't logged per side, by number alone.
        val sided = last.sets.any { it.side != null }
        val nums = setNumbers(e.sets.map { it.side })
        val cardio = isCardio(e.exId)
        return e.sets.mapIndexed { i, x ->
            if (!x.done) return@mapIndexed null
            val j = last.sets.indices.firstOrNull { lastNums[it] == nums[i] && (!sided || x.side == null || last.sets[it].side == x.side) }
            val was = j?.let { last.sets[it] }?.takeIf { it.done } ?: return@mapIndexed null
            if (cardio) SetDiff(min = (x.v.min ?: 0.0) - (was.v.min ?: 0.0))
            else {
                // A set logged without a weight isn't "0 kg": comparing with it would read as +55 kg.
                val w = x.v.weight ?: 0.0
                val ww = was.v.weight ?: 0.0
                SetDiff(if (w > 0 && ww > 0) w - ww else 0.0, (x.v.reps ?: 0.0) - (was.v.reps ?: 0.0))
            }
        }
    }

    /** Total volume of the last saved workout with the same name, for the "vs last time" line. */
    fun lastVolume(s: AppState, a: ActiveWorkout): Long? {
        val date = a.histDate ?: a.start
        return s.history.entries
            .filter { it.id != a.histId && it.name == a.name && it.dateMs <= date && it.vol > 0 }
            .maxByOrNull { it.dateMs }?.vol
    }
}
