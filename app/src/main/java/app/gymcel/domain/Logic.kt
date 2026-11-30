package app.gymcel.domain

import kotlin.math.max

/** Where a new workout comes from. Resolved lazily so a confirm dialog never holds stale data. */
sealed interface StartSource {
    data class FromRoutine(val id: String) : StartSource
    data class FromProgram(val id: String) : StartSource
    data class FromHistory(val id: String) : StartSource
    data object Empty : StartSource
}

data class Stats(val sets: Int, val vol: Long, val kcal: Int)

/** The side unilateral sets start on. */
private val AppState.first get() = library.settings.firstSide

/**
 * Every state transition of the app as a pure function `(AppState, …) -> AppState`.
 * The UI layer only calls these; nothing here touches Android, so it can be fuzzed on the JVM.
 * All functions tolerate stale keys/ids (e.g. a double tap on an already removed row) by no-op'ing.
 */
object Logic {

    // ---------- small helpers ----------

    fun AppState.fieldsOf(exId: String) = fields(exId, library.settings.effort, library.settings.unit)

    private fun AppState.session(f: SessionData.() -> SessionData) = copy(session = session.f())
    private fun AppState.ui(f: UiState.() -> UiState) = copy(ui = ui.f())
    private fun AppState.library(f: LibraryData.() -> LibraryData) = copy(library = library.f())

    private fun <T> List<T>.moved(index: Int, dir: Int): List<T> {
        val j = index + dir
        if (index < 0 || j < 0 || j >= size) return this
        return toMutableList().also { val t = it[index]; it[index] = it[j]; it[j] = t }
    }

    /** Moves the item at [from] to [to], shifting the ones in between. */
    private fun <T> List<T>.movedTo(from: Int, to: Int): List<T> {
        if (from !in indices || to !in indices || from == to) return this
        return toMutableList().also { it.add(to, it.removeAt(from)) }
    }

    private inline fun <T> List<T>.replaceFirst(pred: (T) -> Boolean, f: (T) -> T): List<T> {
        val i = indexOfFirst(pred)
        if (i < 0) return this
        return toMutableList().also { it[i] = f(it[i]) }
    }

    fun liveActive(s: AppState): ActiveWorkout? = s.session.active?.takeIf { s.session.screen != Screen.SUMMARY }

    // ---------- starred routines (home screen) ----------

    /** When a routine was last done, going by the name of saved workouts; null if never. */
    private fun lastDone(s: AppState, r: Routine): Long? = s.history.entries.filter { it.name == r.name }.maxOfOrNull { it.dateMs }

    /**
     * The starred routines as the home screen lists them: with "next on top" the one not done for the
     * longest comes first (never done before anything else), otherwise in the order of the routine list.
     */
    fun homeRoutines(s: AppState): List<Routine> {
        val stars = s.library.workouts.filter { it.id in s.library.starred }
        return if (s.library.settings.homeNextFirst) stars.sortedBy { lastDone(s, it) ?: Long.MIN_VALUE } else stars
    }

    /** The starred routine done most recently (the one to mark "Last"), if any of them was ever done. */
    fun lastRoutine(s: AppState): Routine? =
        s.library.workouts.filter { it.id in s.library.starred }.mapNotNull { r -> lastDone(s, r)?.let { r to it } }.maxByOrNull { it.second }?.first

    /** What "Workout?" starts: the starred routine whose turn it is. */
    fun defaultRoutine(s: AppState): Routine? =
        s.library.workouts.filter { it.id in s.library.starred }.minByOrNull { lastDone(s, it) ?: Long.MIN_VALUE }

    fun toggleStar(s: AppState, id: String): AppState {
        if (s.library.workouts.none { it.id == id }) return s
        return s.library { copy(starred = if (id in starred) starred - id else starred + id) }
    }

    fun setHomeNextFirst(s: AppState, on: Boolean) = s.library { copy(settings = settings.copy(homeNextFirst = on)) }
    fun setHomeShowLast(s: AppState, on: Boolean) = s.library { copy(settings = settings.copy(homeShowLast = on)) }

    /** A new routine is starred when nothing else is, so "Workout?" always has something to start. */
    private fun LibraryData.starIfNone(id: String) = if (starred.any { st -> workouts.any { it.id == st } }) this else copy(starred = listOf(id))

    // ---------- navigation ----------

    fun go(s: AppState, screen: Screen): AppState {
        val ss = s.session
        val possible = when (screen) {
            Screen.ACTIVE -> ss.active != null
            Screen.SUMMARY -> ss.active != null && ss.endedAt != null
            Screen.EDIT -> ss.draft != null
            Screen.HIST_DETAIL -> s.history.entries.any { it.id == ss.histId }
            else -> true
        }
        if (!possible) return s
        return s.session { copy(screen = screen) }.ui { copy(drawer = false, menu = null, toast = null, exStats = null, durEdit = null) }
    }

    fun openDrawer(s: AppState, open: Boolean) = s.ui { copy(drawer = open) }

    fun openHistDetail(s: AppState, histId: String): AppState {
        if (s.history.entries.none { it.id == histId }) return s
        return s.session { copy(screen = Screen.HIST_DETAIL, histId = histId) }.ui { copy(toast = null, exStats = null) }
    }

    /** System back. Returns null when the app should be left (i.e. we're on Home with nothing open). */
    fun back(s: AppState): AppState? {
        val u = s.ui
        return when {
            u.confirm != null -> confirmCancel(s)
            u.exForm != null -> s.ui { copy(exForm = null) }
            u.importing != null -> s.ui { copy(importing = null) }
            u.share != null -> s.ui { copy(share = null) }
            u.durEdit != null -> s.ui { copy(durEdit = null) }
            u.exStats != null -> s.ui { copy(exStats = null) }
            u.sheet != null -> closeSheet(s)
            u.chooser -> s.ui { copy(chooser = false) }
            u.drawer -> s.ui { copy(drawer = false) }
            u.menu != null -> s.ui { copy(menu = null) }
            else -> when (s.session.screen) {
                Screen.HOME -> null
                Screen.EDIT -> cancelDraft(s)
                Screen.ACTIVE -> minimize(s)
                Screen.SUMMARY -> continueWorkout(s)
                Screen.HIST_DETAIL -> go(s, Screen.HISTORY)
                else -> go(s, Screen.HOME)
            }
        }
    }

    // ---------- settings ----------

    fun setEffort(s: AppState, e: Effort) = s.library { copy(settings = settings.copy(effort = e)) }

    /**
     * Switching kg ↔ lb converts every weight in routines, history and the running workout. With logged
     * workouts at stake it asks first, since rounding means switching back isn't always exact.
     */
    fun setUnit(s: AppState, u: WeightUnit, now: Long = 0): AppState {
        if (u == s.library.settings.unit) return s
        if (s.history.entries.isEmpty() && s.session.active == null) return convertUnit(s, u)
        val to = unitLabel(u)
        return s.ui {
            copy(confirm = Confirm("Switch to $to?", "Every weight in your routines and history is converted to $to, rounded to the nearest ${if (u == WeightUnit.LB) "0.5 lb" else "0.25 kg"}.",
                "Convert", ConfirmAction.ConvertUnit(u)))
        }
    }

    fun convertWeight(w: Double, to: WeightUnit): Double =
        if (to == WeightUnit.LB) Math.round(w * LB_PER_KG * 2) / 2.0 else Math.round(w / LB_PER_KG * 4) / 4.0

    private fun convertUnit(s: AppState, u: WeightUnit): AppState {
        if (u == s.library.settings.unit) return s
        fun cv(v: SetValues) = if (v.weight == null) v else v.copy(weight = convertWeight(v.weight, u))
        fun cvText(m: Map<FieldKey, String>) = m[FieldKey.WEIGHT]?.takeIf { hasText(it) }?.let { m + (FieldKey.WEIGHT to fmtW(convertWeight(num(it), u))) } ?: m
        val hist = s.history.entries.map { h ->
            val exs = h.exercises.map { e -> e.copy(sets = e.sets.map { it.copy(v = cv(it.v)) }) }
            val vol = exs.filter { !isCardio(it.exId) }.sumOf { e -> e.sets.filter { it.done }.sumOf { (it.v.weight ?: 0.0) * (it.v.reps ?: 0.0) } }
            h.copy(exercises = exs, vol = if (vol.isFinite()) Math.round(vol) else 0)
        }
        return s.copy(
            library = s.library.copy(
                settings = s.library.settings.copy(unit = u),
                workouts = s.library.workouts.map { w -> w.copy(exercises = w.exercises.map { e -> e.copy(sets = e.sets.map { it.copy(v = cv(it.v)) }) }) },
            ),
            history = s.history.copy(entries = hist),
            session = s.session.copy(
                active = s.session.active?.let { a -> a.copy(exercises = a.exercises.map { e -> e.copy(sets = e.sets.map { it.copy(v = cv(it.v), prev = it.prev?.let(::cv), inp = cvText(it.inp)) }) }) },
                draft = s.session.draft?.let { d -> d.copy(exercises = d.exercises.map { e -> e.copy(sets = e.sets.map { it.copy(orig = cv(it.orig), raw = cvText(it.raw)) }) }) },
            ),
        )
    }
    /** Which side goes first on unilateral exercises. Routines, the draft and a running workout are reordered to match. */
    fun setFirstSide(s: AppState, side: Side): AppState {
        if (side == s.first) return s
        return s.library { copy(settings = settings.copy(firstSide = side), workouts = workouts.map { w -> w.copy(exercises = w.exercises.map { it.copy(sets = it.sets.sideOrdered(side)) }) }) }
            .session { copy(draft = draft?.let { d -> d.copy(exercises = d.exercises.map { it.copy(sets = it.sets.sideOrdered(side)) }) }) }
            .updA { a -> a.exercises.fold(a) { acc, e -> acc.withSets(e.key, e.sets.sideOrdered(side)) } }
    }
    fun setWeightKg(s: AppState, kg: Double) =
        if (!kg.isFinite()) s else s.library { copy(settings = settings.copy(weightKg = kg.coerceIn(30.0, 300.0))) }
    fun setHeightCm(s: AppState, cm: Int) = s.library { copy(settings = settings.copy(heightCm = cm.coerceIn(120, 230))) }

    // ---------- drafts ----------

    fun toDraftEx(s: AppState, e: PlanExercise): DraftExercise {
        val fs = s.fieldsOf(e.exId)
        return DraftExercise(exId = e.exId, rest = e.rest, uni = e.uni, sets = e.sets.map { st ->
            DraftSet(raw = fs.associate { it.k to toRaw(it, st.v[it.k]) }, orig = st.v, side = st.side)
        })
    }

    fun fromDraftEx(s: AppState, e: DraftExercise): PlanExercise {
        val fs = s.fieldsOf(e.exId)
        return PlanExercise(key = e.key, exId = e.exId, rest = e.rest, uni = e.uni && !isCardio(e.exId), sets = e.sets.map { st ->
            PlanSet(st.id, fs.fold(st.orig) { v, f -> v.with(f.k, fromRaw(f, st.raw[f.k])) }, st.side)
        }).sidesFixed()
    }

    fun newEx(id: String): PlanExercise {
        val c = byId(id).cal
        val l = byId(id)
        return if (c != null) CDEF.getValue(c).let { (m, p, l) -> mkC(id, m, p, l) }
        else mkS(id, 3, if (l.eq == "Bodyweight") 0.0 else 20.0, 10.0, null, DEFAULT_REST).copy(uni = l.uni).sidesFixed()
    }

    /** The sets logged the last time [exId] was done, newest workout first; null if it never was. */
    private fun lastSets(s: AppState, exId: String): HistExercise? = s.history.entries.sortedByDescending { it.dateMs }
        .firstNotNullOfOrNull { h -> h.exercises.firstOrNull { it.exId == exId && !it.skipped && it.sets.any { x -> x.done } } }

    /**
     * A new exercise for a routine or workout. It starts from what was logged for it last time (the
     * exercise remembers its own weights and reps, whichever workout it was in), else from defaults.
     */
    fun newExFor(s: AppState, id: String): PlanExercise {
        val last = lastSets(s, id) ?: return newEx(id)
        val sets = if (last.uni) last.sets else last.sets.filter { it.done }
        return PlanExercise(exId = id, rest = last.rest ?: defRest(id), uni = last.uni && !isCardio(id), sets = sets.take(MAX_SETS).map { PlanSet(v = it.v, side = it.side) }).sidesFixed()
    }

    /** What set number [n] (0-based, counted per side) of [last] was logged with; later sets repeat the last one. */
    private fun remembered(last: HistExercise, side: Side?, n: Int): SetValues? {
        val done = last.sets.filter { it.done }
        val pool = done.filter { it.side == side }.ifEmpty { done }
        return (pool.getOrNull(n) ?: pool.lastOrNull())?.v
    }

    fun newDraft(s: AppState): AppState {
        val ss = s.session
        return s.session { copy(screen = Screen.EDIT, draft = Draft(), back = if (ss.screen == Screen.EDIT) ss.back else ss.screen) }
            .ui { copy(drawer = false) }
    }

    fun editRoutine(s: AppState, id: String): AppState {
        val w = s.library.workouts.firstOrNull { it.id == id } ?: return s
        return s.session { copy(screen = Screen.EDIT, back = Screen.ROUTINES, draft = Draft(w.id, w.name, w.exercises.map { toDraftEx(s, it) })) }
    }

    fun canSaveDraft(d: Draft?) = d != null && d.name.isNotBlank() && d.exercises.isNotEmpty()

    fun saveDraft(s: AppState): AppState {
        val d = s.session.draft ?: return s
        if (!canSaveDraft(d)) return s
        val clean = Routine(d.id ?: newId(), d.name.trim(), d.exercises.map { fromDraftEx(s, it) })
        val ws = s.library.workouts
        val next = if (ws.any { it.id == clean.id }) ws.map { if (it.id == clean.id) clean else it } else listOf(clean) + ws
        return s.library { copy(workouts = next).starIfNone(clean.id) }.session { copy(screen = Screen.ROUTINES, draft = null) }
    }

    fun cancelDraft(s: AppState): AppState {
        // Return where the draft was started from, unless that screen has lost its data meanwhile.
        return go(s.session { copy(draft = null, screen = Screen.HOME) }, s.session.back)
    }

    private fun AppState.updDraft(f: (Draft) -> Draft): AppState {
        val d = session.draft ?: return this
        return session { copy(draft = f(d)) }
    }

    private fun Draft.updEx(key: String, f: (DraftExercise) -> DraftExercise) = copy(exercises = exercises.replaceFirst({ it.key == key }, f))

    fun draftName(s: AppState, name: String) = s.updDraft { it.copy(name = name.take(80)) }

    fun useTemplate(s: AppState, t: Routine) = s.updDraft { d ->
        d.copy(name = d.name.ifEmpty { t.name }, exercises = t.exercises.map { toDraftEx(s, it) })
    }

    fun draftMove(s: AppState, key: String, dir: Int) = s.updDraft { d -> d.copy(exercises = d.exercises.moved(d.exercises.indexOfFirst { it.key == key }, dir)) }

    /** Drag and drop: puts exercise [key] where [toKey] is. */
    fun draftMoveTo(s: AppState, key: String, toKey: String) = s.updDraft { d ->
        d.copy(exercises = d.exercises.movedTo(d.exercises.indexOfFirst { it.key == key }, d.exercises.indexOfFirst { it.key == toKey }))
    }

    fun draftMoveSet(s: AppState, key: String, setId: String, toSetId: String) = s.updDraft { d ->
        d.updEx(key) { e -> e.copy(sets = e.sets.movedTo(e.sets.indexOfFirst { it.id == setId }, e.sets.indexOfFirst { it.id == toSetId })) }
    }

    /** Unilateral on: every set becomes a left and a right set. Off: each pair goes back to one set. */
    fun draftUni(s: AppState, key: String) = s.updDraft { d ->
        d.updEx(key) { e -> if (isCardio(e.exId)) e else e.copy(uni = !e.uni, sets = e.sets.withUni(!e.uni).sideOrdered(s.first)) }
    }
    fun draftRemove(s: AppState, key: String) = s.updDraft { d -> d.copy(exercises = d.exercises.filter { it.key != key }) }
    fun draftRest(s: AppState, key: String, delta: Int) = s.updDraft { d -> d.updEx(key) { it.copy(rest = (it.rest + delta).coerceIn(0, 600)) } }
    fun draftAddSet(s: AppState, key: String) = s.updDraft { d ->
        d.updEx(key) { e -> e.copy(sets = addedSet(e.sets, e.uni, s.first) { last, side -> last?.copy(id = newId(), side = side) ?: DraftSet(side = side) }) }
    }

    /** One more set copied from the last one — for a unilateral exercise a left and a right one. */
    private fun <T : Sided<T>> addedSet(sets: List<T>, uni: Boolean, first: Side, mk: (last: T?, side: Side?) -> T): List<T> {
        if (!uni) return if (sets.size >= MAX_SETS) sets else sets + mk(sets.lastOrNull(), null)
        if (sets.size + 2 > MAX_SETS) return sets
        return sets + mk(sets.lastOrNull { it.side == first }, first) + mk(sets.lastOrNull { it.side == first.other() }, first.other())
    }
    fun draftRemoveSet(s: AppState, key: String, setId: String) = s.updDraft { d ->
        d.updEx(key) { e -> if (e.sets.size > 1) e.copy(sets = e.sets.filter { it.id != setId }) else e }
    }
    fun draftCell(s: AppState, key: String, setId: String, k: FieldKey, value: String) = s.updDraft { d ->
        d.updEx(key) { e -> e.copy(sets = e.sets.replaceFirst({ it.id == setId }) { it.copy(raw = it.raw + (k to value.take(MAX_INPUT))) }) }
    }

    // ---------- starting ----------

    /** Starts a workout, asking first if that would throw away one in progress. */
    fun requestStart(s: AppState, src: StartSource, now: Long): AppState {
        val live = liveActive(s)
        if (live != null) {
            return s.ui {
                copy(chooser = false, drawer = false, confirm = Confirm(
                    title = "Discard “${live.name}”?",
                    body = "Your workout in progress will be discarded and a new one started.",
                    ok = "Discard",
                    action = ConfirmAction.StartWorkout(src),
                ))
            }
        }
        return startFrom(s, src, now)
    }

    private fun startFrom(s: AppState, src: StartSource, now: Long): AppState = when (src) {
        is StartSource.FromRoutine -> s.library.workouts.firstOrNull { it.id == src.id }?.let { start(s, it.name, it.exercises, it.id, now) } ?: s
        is StartSource.FromProgram -> BUILTIN.firstOrNull { it.id == src.id }?.let { start(s, it.name, it.exercises, null, now) } ?: s
        is StartSource.FromHistory -> s.history.entries.firstOrNull { it.id == src.id }?.let { h ->
            start(s, h.name, h.exercises.map { e -> PlanExercise(exId = e.exId, rest = e.rest ?: defRest(e.exId), sets = e.sets.map { PlanSet(v = it.v, side = it.side) }, uni = e.uni) }, matchRoutine(s, h)?.id, now)
        } ?: s
        StartSource.Empty -> start(s, "Workout", emptyList(), null, now)
    }

    private fun defRest(exId: String) = if (isCardio(exId)) 60 else DEFAULT_REST

    private fun start(s: AppState, name: String, exs: List<PlanExercise>, workoutId: String?, now: Long): AppState {
        val ae = exs.map { e -> ActiveExercise(exId = e.exId, rest = e.rest, uni = e.uni, sets = e.sets.map { ActiveSet(v = it.v, prev = it.v, side = it.side) }.normSides(e.uni).sideOrdered(s.first)) }
        val a = ActiveWorkout(workoutId = workoutId, name = name, start = now, exercises = ae, focus = ae.firstOrNull()?.key, sel = 0)
        return s.session { copy(screen = Screen.ACTIVE, active = a, rest = null, endedAt = null) }
            .ui { copy(menu = null, chooser = false, drawer = false, launching = false, sumT0 = null) }
    }

    fun pressWorkout(s: AppState): AppState {
        if (s.ui.launching) return s
        if (liveActive(s) == null && defaultRoutine(s) == null) return s.ui { copy(chooser = true) }
        return s.ui { copy(launching = true, launchId = null) }
    }

    /** A starred routine tapped on the home screen. */
    fun pressRoutine(s: AppState, id: String): AppState {
        if (s.ui.launching || liveActive(s) != null || s.library.workouts.none { it.id == id }) return s
        return s.ui { copy(launching = true, launchId = id) }
    }

    /** Called when the launch animation ends. */
    fun launchComplete(s: AppState, now: Long): AppState {
        if (!s.ui.launching) return s
        val cleared = s.ui { copy(launching = false, launchId = null) }
        if (liveActive(s) != null) return cleared.session { copy(screen = Screen.ACTIVE) }
        val dw = s.library.workouts.firstOrNull { it.id == s.ui.launchId } ?: defaultRoutine(s) ?: return cleared.ui { copy(chooser = true) }
        return start(cleared, dw.name, dw.exercises, dw.id, now)
    }

    fun resume(s: AppState) = if (s.session.active != null) s.session { copy(screen = Screen.ACTIVE) }.ui { copy(drawer = false) } else s
    fun minimize(s: AppState) = s.session { copy(screen = Screen.HOME) }.ui { copy(menu = null) }

    // ---------- active workout ----------

    fun firstOpen(e: ActiveExercise): Int = e.sets.indexOfFirst { !it.done }.let { if (it < 0) max(0, e.sets.size - 1) else it }

    private fun ActiveWorkout.advance(): ActiveWorkout {
        val nx = exercises.firstOrNull { x -> !x.skipped && x.sets.any { !it.done } } ?: return this
        return copy(focus = nx.key, sel = nx.sets.indexOfFirst { !it.done })
    }

    /** Keeps focus/sel pointing at something real whatever happened before. */
    private fun ActiveWorkout.normalized(): ActiveWorkout {
        val fe = exercises.firstOrNull { it.key == focus } ?: return if (focus == null && sel == 0) this else copy(focus = null, sel = 0)
        val clamped = sel.coerceIn(0, max(0, fe.sets.size - 1))
        return if (clamped == sel) this else copy(sel = clamped)
    }

    private fun AppState.updA(f: (ActiveWorkout) -> ActiveWorkout): AppState {
        val a = session.active ?: return this
        val n = f(a).normalized()
        return if (n == a) this else session { copy(active = n) }
    }

    private fun ActiveWorkout.updEx(key: String, f: (ActiveExercise) -> ActiveExercise) = copy(exercises = exercises.replaceFirst({ it.key == key }, f))

    fun focusEx(s: AppState, key: String) = s.updA { a ->
        val e = a.exercises.firstOrNull { it.key == key } ?: return@updA a
        a.copy(focus = key, sel = firstOpen(e))
    }.ui { copy(menu = null) }

    fun selectSet(s: AppState, key: String, setId: String) = s.updA { a ->
        val i = a.exercises.firstOrNull { it.key == key }?.sets?.indexOfFirst { it.id == setId } ?: -1
        if (i < 0 || (a.focus == key && a.sel == i)) a else a.copy(focus = key, sel = i)
    }

    /** Ticks / unticks the selected set, filling in ghosted values, and starts the rest timer. */
    fun complete(s: AppState, now: Long): AppState {
        val a = s.session.active ?: return s
        val e = a.exercises.firstOrNull { it.key == a.focus } ?: return s
        val st = e.sets.getOrNull(a.sel) ?: return s
        val done = !st.done
        var v = st.v
        if (done) {
            val base = st.prev ?: st.v
            for (f in s.fieldsOf(e.exId)) {
                val t = st.inp[f.k]
                v = v.with(f.k, if (hasText(t)) fromRaw(f, t) else base[f.k])
            }
        }
        val ns = st.copy(done = done, doneAt = if (done) now else 0, v = v)
        val ne = e.copy(sets = e.sets.toMutableList().also { it[a.sel] = ns })
        var na = a.copy(exercises = a.exercises.map { if (it.key == e.key) ne else it })
        if (done) {
            val n = ne.sets.indexOfFirst { !it.done }
            na = if (n >= 0) na.copy(sel = n) else na.advance()
        }
        var out = s.session { copy(active = na.normalized()) }
        // Going straight from one side to the other is no time to rest.
        val next = ne.sets.indexOfFirst { !it.done }
        val switching = next >= 0 && next == partnerOf(ne.sets.map { it.side }, a.sel)
        if (done && e.rest > 0 && !switching) out = out.session { copy(rest = RestTimer(now + e.rest * 1000L, e.rest)) }
        return out
    }

    fun toggleSet(s: AppState, key: String, setId: String, now: Long): AppState {
        val i = s.session.active?.exercises?.firstOrNull { it.key == key }?.sets?.indexOfFirst { it.id == setId } ?: -1
        if (i < 0) return s
        return complete(s.updA { it.copy(focus = key, sel = i) }, now)
    }

    fun activeCell(s: AppState, key: String, setId: String, k: FieldKey, value: String): AppState {
        val v = value.take(MAX_INPUT)
        return s.updA { a ->
            val e = a.exercises.firstOrNull { it.key == key } ?: return@updA a
            val i = e.sets.indexOfFirst { it.id == setId }
            if (i < 0) return@updA a
            val f = s.fieldsOf(e.exId).firstOrNull { it.k == k } ?: return@updA a
            val t = e.sets[i]
            val nv = if (t.done) t.v.with(k, if (v.isBlank()) (t.prev ?: t.v)[k] else fromRaw(f, v)) else t.v
            val nt = t.copy(inp = t.inp + (k to v), v = nv)
            a.updEx(key) { x -> x.copy(sets = x.sets.toMutableList().also { it[i] = nt }) }.copy(focus = key, sel = i)
        }
    }

    fun selNote(s: AppState, note: String) = s.updA { a ->
        val e = a.exercises.firstOrNull { it.key == a.focus } ?: return@updA a
        if (a.sel !in e.sets.indices) return@updA a
        a.updEx(e.key) { x -> x.copy(sets = x.sets.toMutableList().also { it[a.sel] = it[a.sel].copy(note = note.take(200)) }) }
    }

    fun activeRest(s: AppState, key: String, delta: Int) = s.updA { a -> a.updEx(key) { it.copy(rest = (it.rest + delta).coerceIn(0, 600)) } }

    /** Flips unilateral on an exercise in the running workout (strength only), splitting or joining its sets. */
    fun toggleUni(s: AppState, key: String) = s.updA { a ->
        val e = a.exercises.firstOrNull { it.key == key } ?: return@updA a
        if (isCardio(e.exId)) return@updA a
        // When joining a pair, keep the side that's been logged.
        a.withSets(key, e.sets.withUni(!e.uni) { l, r -> !l.done && r.done }.sideOrdered(s.first)).updEx(key) { it.copy(uni = !e.uni) }
    }

    /** Replaces the sets of [key], keeping the selected set selected when it survives. */
    private fun ActiveWorkout.withSets(key: String, sets: List<ActiveSet>): ActiveWorkout {
        val e = exercises.firstOrNull { it.key == key } ?: return this
        val selId = if (focus == key) e.sets.getOrNull(sel)?.id else null
        val na = updEx(key) { it.copy(sets = sets) }
        if (focus != key) return na
        val i = sets.indexOfFirst { it.id == selId }
        return na.copy(sel = if (i >= 0) i else firstOpen(na.exercises.first { it.key == key }))
    }

    fun toggleMenu(s: AppState, key: String) = s.ui { copy(menu = if (menu == key) null else key) }

    fun skipEx(s: AppState, key: String) = s.updA { a ->
        val na = a.updEx(key) { it.copy(skipped = !it.skipped) }
        if (na.exercises.firstOrNull { it.key == key }?.skipped == true) na.advance() else na
    }.ui { copy(menu = null) }

    fun removeEx(s: AppState, key: String) = s.updA { a ->
        val na = a.copy(exercises = a.exercises.filter { it.key != key })
        if (a.focus == key) na.copy(focus = null, sel = 0).advance() else na
    }.ui { copy(menu = null) }

    fun moveEx(s: AppState, key: String, dir: Int) = s.updA { a -> a.copy(exercises = a.exercises.moved(a.exercises.indexOfFirst { it.key == key }, dir)) }

    /** Drag and drop: puts exercise [key] where [toKey] is. */
    fun moveExTo(s: AppState, key: String, toKey: String) = s.updA { a ->
        a.copy(exercises = a.exercises.movedTo(a.exercises.indexOfFirst { it.key == key }, a.exercises.indexOfFirst { it.key == toKey }))
    }

    /** Drag and drop within an exercise: puts set [setId] where [toSetId] is. */
    fun moveSet(s: AppState, key: String, setId: String, toSetId: String) = s.updA { a ->
        val e = a.exercises.firstOrNull { it.key == key } ?: return@updA a
        a.withSets(key, e.sets.movedTo(e.sets.indexOfFirst { it.id == setId }, e.sets.indexOfFirst { it.id == toSetId }))
    }

    fun addSet(s: AppState, key: String) = s.updA { a ->
        val e = a.exercises.firstOrNull { it.key == key } ?: return@updA a
        val ne = e.copy(sets = addedSet(e.sets, e.uni, s.first) { last, side -> ActiveSet(v = last?.v ?: e.sets.lastOrNull()?.v ?: SetValues(), side = side) })
        if (ne.sets.size == e.sets.size) return@updA a
        a.updEx(key) { ne }.copy(focus = key, sel = firstOpen(ne))
    }

    /** Drops the last set (for a unilateral exercise the last left and the last right one). */
    fun removeSet(s: AppState, key: String) = s.updA { a ->
        val e = a.exercises.firstOrNull { it.key == key } ?: return@updA a
        val drop = if (!e.uni) setOf(e.sets.lastIndex)
        else setOf(e.sets.indexOfLast { it.side == Side.L }, e.sets.indexOfLast { it.side == Side.R }) - (-1)
        val left = e.sets.filterIndexed { i, _ -> i !in drop }
        if (left.isEmpty()) a else a.withSets(key, left)
    }

    /** "Bench Press · set 2" / "Lunge · set 1R" for the next set to do, or null when everything is logged. */
    fun nextUp(a: ActiveWorkout?): String? {
        val nx = a?.exercises?.firstOrNull { x -> !x.skipped && x.sets.any { !it.done } } ?: return null
        return byId(nx.exId).name + " · set " + setLabel(nx.sets.map { it.side }, nx.sets.indexOfFirst { !it.done })
    }

    /** Sets done and planned, a left + right pair counting as one. */
    fun setProgress(e: ActiveExercise) = countSets(e.sets, { it.side }) { it.done } to countSets(e.sets, { it.side })

    // ---------- rest timer ----------

    fun restAdj(s: AppState, d: Int, now: Long): AppState {
        val r = s.session.rest ?: return s
        val end = r.end + d * 1000L
        if (end <= now + 1000) return s.session { copy(rest = null) }
        return s.session { copy(rest = RestTimer(end = if (r.done) now + d * 1000L else end, total = if (r.done) d else max(r.total + d, 1), done = false)) }
    }

    fun restSkip(s: AppState) = s.session { copy(rest = null) }

    /** Advances time-driven state. Returns the same instance when nothing changed. */
    fun tick(s: AppState, now: Long): AppState {
        autoFinish(s, now)?.let { return it }
        askQuestion(s)?.let { return it }
        val r = s.session.rest ?: return s
        return when {
            !r.done && now >= r.end -> s.session { copy(rest = r.copy(done = true)) }
            r.done && now >= r.end + 2200 -> s.session { copy(rest = null) }
            else -> s
        }
    }

    // ---------- library sheet ----------

    fun openSheet(s: AppState, mode: SheetMode, key: String? = null) = s.ui { copy(sheet = SheetState(mode, key), menu = null) }
    fun closeSheet(s: AppState) = s.ui { copy(sheet = null, q = "", muscle = "All") }
    fun setQuery(s: AppState, q: String) = s.ui { copy(q = q.take(60)) }
    fun setMuscle(s: AppState, m: String) = s.ui { copy(muscle = m) }

    /** The add-exercise list: what was done most recently (and isn't in already) comes first, so the usual picks are at hand. */
    fun sheetItems(s: AppState): List<LibEx> {
        val recent = LinkedHashSet<String>()
        for (h in s.history.entries.sortedByDescending { it.dateMs }.take(30)) h.exercises.forEach { recent += it.exId }
        val order = recent.withIndex().associate { it.value to it.index }
        // What's already in the workout isn't what you're looking for, so it doesn't jump the queue.
        val taken = sheetTaken(s)
        return exerciseList(s, s.ui.q, s.ui.muscle).sortedBy { if (it.id in taken) Int.MAX_VALUE else order[it.id] ?: Int.MAX_VALUE }
    }

    /** Exercises already in whatever the add-exercise sheet adds to, to mark them in the list. */
    fun sheetTaken(s: AppState): Set<String> = when (s.ui.sheet?.mode) {
        SheetMode.DRAFT -> s.session.draft?.exercises?.map { it.exId }.orEmpty().toSet()
        SheetMode.ACTIVE, SheetMode.SWAP -> s.session.active?.exercises?.map { it.exId }.orEmpty().toSet()
        null -> emptySet()
    }

    /** Your own exercises first, then the built-in library, filtered by search text and muscle chip. */
    fun exerciseList(s: AppState, query: String, muscle: String): List<LibEx> {
        val q = query.trim().lowercase()
        val mine = s.library.custom.filter { !it.archived }.map { LibEx(it.id, it.name, it.muscle, it.eq, it.cal, custom = true) }
        val pool = when (muscle) {
            "All" -> mine + LIB
            "Mine" -> mine
            else -> (mine + LIB).filter { it.muscle == muscle }
        }
        return if (q.isEmpty()) pool else pool.filter { it.name.lowercase().contains(q) }
    }

    /** True when [name] is already used by a visible exercise (other than [exceptId]). */
    fun nameTaken(s: AppState, name: String, exceptId: String? = null): Boolean {
        val n = name.trim().lowercase()
        if (n.isEmpty()) return false
        return LIB.any { it.name.lowercase() == n } || s.library.custom.any { !it.archived && it.id != exceptId && it.name.lowercase() == n }
    }

    // ---------- custom exercises ----------

    private fun AppState.withCustom(list: List<CustomExercise>): AppState {
        Registry.sync(list)
        return library { copy(custom = list) }
    }

    fun openExForm(s: AppState, addTo: SheetMode? = null, name: String = ""): AppState {
        // Start from whatever muscle chip is selected in the list the form was opened from.
        val chip = if (addTo != null) s.ui.muscle else s.ui.exMuscle
        val muscle = chip.takeIf { it in CUSTOM_MUSCLES } ?: "Chest"
        val cardio = chip == "Cardio"
        return s.ui { copy(exForm = ExForm(name = name.trim().take(40), muscle = muscle, cardio = cardio, addTo = addTo), menu = null) }
    }

    fun editExercise(s: AppState, id: String): AppState {
        val c = s.library.custom.firstOrNull { it.id == id && !it.archived } ?: return s
        return s.ui {
            copy(exForm = ExForm(editId = c.id, name = c.name, muscle = c.muscle.takeIf { it in CUSTOM_MUSCLES } ?: "Chest",
                eq = c.eq.takeIf { it in CUSTOM_EQUIPMENT } ?: "Other", cardio = c.cal != null, cal = c.cal ?: CalKind.RUN, uni = c.uni))
        }
    }

    fun exForm(s: AppState, f: (ExForm) -> ExForm): AppState {
        val form = s.ui.exForm ?: return s
        return s.ui { copy(exForm = f(form).let { it.copy(name = it.name.take(40)) }) }
    }

    fun closeExForm(s: AppState) = s.ui { copy(exForm = null) }

    /** Why the form can't be saved yet, or null when it can. */
    fun exFormProblem(s: AppState): String? {
        val f = s.ui.exForm ?: return "No form"
        if (f.name.isBlank()) return "Give it a name"
        if (nameTaken(s, f.name, f.editId)) return "“${f.name.trim()}” already exists"
        return null
    }

    fun saveExForm(s: AppState): AppState {
        val f = s.ui.exForm ?: return s
        if (exFormProblem(s) != null) return s
        val name = f.name.trim()
        val list = s.library.custom
        val (next, id) = if (f.editId != null) {
            list.map { if (it.id == f.editId) it.copy(name = name, muscle = if (it.cal != null) "Cardio" else f.muscle, eq = if (it.cal != null) it.eq else f.eq, uni = f.uni && it.cal == null) else it } to f.editId
        } else {
            val cal = if (f.cardio) f.cal else null
            // Re-creating something you deleted brings the old one back instead of making a twin.
            val old = list.firstOrNull { it.archived && it.cal == cal && it.name.equals(name, ignoreCase = true) }
            val c = CustomExercise(
                id = old?.id ?: ("c_" + newId()), name = name,
                muscle = if (cal != null) "Cardio" else f.muscle, eq = if (cal != null) cardioEq(cal) else f.eq, cal = cal, uni = f.uni && cal == null,
            )
            (if (old != null) list.map { if (it.id == old.id) c else it } else list + c) to c.id
        }
        val saved = s.withCustom(next).ui { copy(exForm = null) }
        return if (f.addTo != null && saved.ui.sheet != null) pickFromSheet(saved, id) else saved
    }

    fun askDeleteExercise(s: AppState): AppState {
        val id = s.ui.exForm?.editId ?: return s
        val c = s.library.custom.firstOrNull { it.id == id } ?: return s
        return s.ui {
            copy(confirm = Confirm("Delete “${c.name}”?", "It disappears from your exercise list. Routines and history that use it keep it.", "Delete", ConfirmAction.DeleteExercise(id)))
        }
    }

    fun setExQuery(s: AppState, q: String) = s.ui { copy(exQ = q.take(60)) }
    fun setExMuscle(s: AppState, m: String) = s.ui { copy(exMuscle = m) }

    // ---------- sharing ----------

    fun openShare(s: AppState, routineId: String) = if (s.library.workouts.any { it.id == routineId }) s.ui { copy(share = routineId) } else s
    fun closeShare(s: AppState) = s.ui { copy(share = null) }

    fun openImport(s: AppState, text: String = ""): AppState = setImportText(s.ui { copy(importing = ImportState(), drawer = false, chooser = false) }, text)

    fun setImportText(s: AppState, text: String): AppState {
        val t = text.take(60_000)
        val preview = if (t.isBlank()) null else ShareCodec.decode(t)
        val error = when {
            t.isBlank() || preview != null -> null
            ShareCodec.hasCode(t) -> "This routine code is damaged. Ask for it to be sent again."
            else -> "That doesn’t contain a Gymcel routine."
        }
        return s.ui { copy(importing = ImportState(t, preview, error)) }
    }

    fun closeImport(s: AppState) = s.ui { copy(importing = null) }

    /** Adds the previewed routine, recreating any exercises this phone doesn't know yet. */
    fun confirmImport(s: AppState): AppState {
        val r = s.ui.importing?.preview ?: return s
        var custom = s.library.custom
        val exs = r.e.map { e ->
            val known = isBuiltin(e.x) || custom.any { it.id == e.x }
            val id = when {
                known -> e.x
                e.d != null -> {
                    val d = e.d
                    // Reuse an exercise with the same name and kind rather than creating a twin.
                    val match = custom.firstOrNull { it.cal == d.k && it.name.equals(d.n, ignoreCase = true) }?.id
                        ?: LIB.firstOrNull { it.cal == d.k && it.name.equals(d.n, ignoreCase = true) }?.id
                    match ?: CustomExercise(e.x, d.n, if (d.k != null) "Cardio" else d.m, if (d.k != null) cardioEq(d.k) else d.q, d.k)
                        .also { custom = custom + it }.id
                }
                else -> e.x
            }
            val cardio = LIB.firstOrNull { it.id == id }?.isCardio ?: custom.firstOrNull { it.id == id }?.let { it.cal != null } ?: (e.d?.k != null)
            PlanExercise(exId = id, rest = e.r, uni = e.u && !cardio, sets = e.s.mapIndexed { i, v ->
                PlanSet(v = if (cardio) SetValues(min = v[0]?.coerceAtLeast(0.0), pace = v[1]?.coerceAtLeast(0.0), level = v[2]?.coerceAtLeast(0.0))
                else SetValues(weight = v[0]?.coerceAtLeast(0.0), reps = v[1]?.coerceAtLeast(0.0), rpe = v[2]), side = ShareCodec.sideAt(e, i))
            }).sidesFixed()
        }
        val names = s.library.workouts.map { it.name.lowercase() }.toSet()
        var name = r.n
        var i = 2
        while (name.lowercase() in names) name = "${r.n} (${i++})"
        val routine = Routine(newId(), name, exs)
        return s.withCustom(custom)
            .library { copy(workouts = listOf(routine) + workouts).starIfNone(routine.id) }
            .session { copy(screen = Screen.ROUTINES) }
            .ui { copy(importing = null, drawer = false, toast = null) }
    }

    fun pickFromSheet(s: AppState, id: String): AppState {
        val sh = s.ui.sheet ?: return s
        val out = when (sh.mode) {
            SheetMode.DRAFT -> s.updDraft { d -> if (d.exercises.size >= MAX_EXERCISES) d else d.copy(exercises = d.exercises + toDraftEx(s, newExFor(s, id))) }
            SheetMode.ACTIVE -> s.updA { a ->
                if (a.exercises.size >= MAX_EXERCISES) return@updA a
                val n = newExFor(s, id)
                val e = ActiveExercise(exId = id, rest = n.rest, uni = n.uni, sets = n.sets.map { ActiveSet(v = it.v, prev = it.v, side = it.side) }.sideOrdered(s.first))
                a.copy(exercises = a.exercises + e, focus = e.key, sel = 0)
            }
            SheetMode.SWAP -> s.updA { a ->
                a.updEx(sh.key ?: return@updA a) { e ->
                    val sameKind = isCardio(e.exId) == isCardio(id) && (!isCardio(id) || byId(e.exId).cal == byId(id).cal)
                    val uni = byId(id).uni
                    val swapped = if (sameKind) e.copy(exId = id, uni = uni, sets = e.sets.map { it.copy(prev = null) }.withUni(uni) { l, r -> !l.done && r.done }.sideOrdered(s.first))
                    else {
                        val n = newEx(id)
                        e.copy(exId = id, rest = n.rest, uni = n.uni, sets = e.sets.map { it.copy(v = n.sets[0].v, inp = emptyMap(), prev = null) }.withUni(n.uni).sideOrdered(s.first))
                    }
                    // Sets still to do take the weights and reps this exercise was last logged with.
                    val last = lastSets(s, id) ?: return@updEx swapped
                    val nums = setNumbers(swapped.sets.map { it.side })
                    swapped.copy(sets = swapped.sets.mapIndexed { i, x ->
                        val v = if (x.done) null else remembered(last, x.side, nums[i] - 1)
                        if (v == null) x else x.copy(v = v, prev = v, inp = emptyMap())
                    })
                }
            }
        }
        return closeSheet(out).ui { copy(menu = null) }
    }

    // ---------- finishing ----------

    private fun shape(exId: String, uni: Boolean, sides: List<Side?>) = Triple(exId, uni, sides.groupingBy { it }.eachCount())

    /**
     * True when the finished workout isn't built like its routine any more: other exercises, another
     * order, a different number of sets or unilateral switched. New weights, reps and rest times don't
     * count: those are saved to the routine anyway. A workout without a routine counts once it has exercises.
     */
    fun summaryChanged(s: AppState): Boolean {
        val a = s.session.active ?: return false
        if (a.exercises.isEmpty()) return false
        val w = s.library.workouts.firstOrNull { it.id == a.workoutId } ?: return true
        return w.exercises.map { e -> shape(e.exId, e.uni, e.sets.map { it.side }) } != a.exercises.map { e -> shape(e.exId, e.uni, e.sets.map { it.side }) }
    }

    /** What's different from the routine, in words, for the question asked when finishing. */
    fun routineChanges(s: AppState): List<String> {
        val a = s.session.active ?: return emptyList()
        val w = s.library.workouts.firstOrNull { it.id == a.workoutId } ?: return emptyList()
        fun names(ids: List<String>) = ids.take(3).joinToString(", ") { byId(it).name } + (if (ids.size > 3) " and ${ids.size - 3} more" else "")
        val was = w.exercises.map { it.exId }
        val now = a.exercises.map { it.exId }
        val added = now.toMutableList().also { l -> was.forEach { l.remove(it) } }
        val removed = was.toMutableList().also { l -> now.forEach { l.remove(it) } }
        val out = ArrayList<String>()
        if (added.isNotEmpty()) out += "Added: ${names(added)}"
        if (removed.isNotEmpty()) out += "Removed: ${names(removed)}"
        val sets = pairs(w, a).filter { (pe, ae) -> pe.uni != ae.uni || countSets(pe.sets, { it.side }) != countSets(ae.sets, { it.side }) }
            .map { (pe, ae) -> if (pe.uni != ae.uni) "${byId(ae.exId).name}: one side at a time ${if (ae.uni) "on" else "off"}"
                else "${byId(ae.exId).name}: ${countSets(ae.sets, { it.side })} sets instead of ${countSets(pe.sets, { it.side })}" }
        out += sets
        if (out.isEmpty() && was != now) out += "The exercises are in a different order"
        return out
    }

    /** Each routine exercise with today's exercise of the same kind: the first with the first, the second with the second … */
    private fun pairs(w: Routine, a: ActiveWorkout): List<Pair<PlanExercise, ActiveExercise>> {
        val seen = HashMap<String, Int>()
        return w.exercises.mapNotNull { pe ->
            val n = seen.merge(pe.exId, 1, Int::plus)!! - 1
            a.exercises.filter { it.exId == pe.exId }.getOrNull(n)?.let { pe to it }
        }
    }

    /**
     * The routine with today's numbers: every set that was logged hands its weight, reps (…) to the same
     * set of the same exercise, and rest times carry over. Which exercises and how many sets stays as it was.
     */
    private fun withLogged(w: Routine, a: ActiveWorkout): Routine {
        val today = pairs(w, a).associate { (pe, ae) -> pe.key to ae }
        val exs = w.exercises.map { pe ->
            val ae = today[pe.key]?.takeIf { !it.skipped && it.uni == pe.uni } ?: return@map pe
            val nums = setNumbers(pe.sets.map { it.side })
            val sets = pe.sets.mapIndexed { i, ps ->
                val x = ae.sets.filter { it.side == ps.side }.getOrNull(nums[i] - 1)
                if (x != null && x.done && x.v != ps.v) ps.copy(v = x.v) else ps
            }
            if (sets == pe.sets && ae.rest == pe.rest) pe else pe.copy(sets = sets, rest = ae.rest)
        }
        return if (exs == w.exercises) w else w.copy(exercises = exs)
    }

    /**
     * "Done" on the summary. A workout built differently from its routine (or one without a routine) first
     * asks whether the routine should follow; everything else is saved straight away.
     */
    fun pressDone(s: AppState, now: Long): AppState {
        val a = s.session.active ?: return go(s, Screen.HOME)
        if (!summaryChanged(s) || stats(s, a).sets == 0) return doneSummary(s, now)
        val w = s.library.workouts.firstOrNull { it.id == a.workoutId }
        return s.ui { copy(confirm = routineConfirm(w, a.name, routineChanges(s), left = false)) }
    }

    /**
     * The question whether routine [w] should follow a workout built differently (without a routine:
     * whether the workout should become one). [left] is the workout that was left running and finished
     * on its own: it is saved already and the question comes later.
     */
    private fun routineConfirm(w: Routine?, name: String, changes: List<String>, left: Boolean): Confirm {
        val yes = if (left) ConfirmAction.AnswerQuestion(true) else ConfirmAction.Finish(true)
        val no = if (left) ConfirmAction.AnswerQuestion(false) else ConfirmAction.Finish(false)
        if (w == null) return Confirm(
            "Save as a routine?",
            if (left) "“$name” was left running, so it was finished and saved. Add it to your routines so you can start it again."
            else "Add “$name” to your routines so you can start it again.",
            "Save", yes, "Not now", no,
        )
        val list = (changes.take(4).map { "• $it" } + listOfNotNull("• and ${changes.size - 4} more".takeIf { changes.size > 4 })).joinToString("") { "\n$it" }
        return Confirm(
            "Update “${w.name}”?",
            (if (left) "This workout was left running, so it was finished and saved. It wasn’t the routine as saved." else "Today wasn’t the routine as saved.") + list +
                "\n\nUpdate the routine to match ${if (left) "it" else "today"}, or keep it as it was? Your weights and reps are saved either way.",
            "Update", yes, "Keep as it was", no,
        )
    }

    /** Puts the question of a workout that finished on its own on screen, once nothing else is being asked. */
    private fun askQuestion(s: AppState): AppState? {
        val q = s.session.question ?: return null
        if (s.ui.confirm != null) return null
        val w = s.library.workouts.firstOrNull { it.id == q.workoutId }
        return s.ui { copy(confirm = routineConfirm(w, q.name, q.changes, left = true)) }
    }

    /** The answer: the routine takes over the workout's exercises and sets (or is created), or stays as it is. */
    private fun answerQuestion(s: AppState, updateRoutine: Boolean): AppState {
        val q = s.session.question ?: return s
        val out = s.session { copy(question = null) }
        if (!updateRoutine || q.exercises.isEmpty()) return out
        val ws = s.library.workouts
        return if (ws.any { it.id == q.workoutId }) out.library { copy(workouts = ws.map { if (it.id == q.workoutId) it.copy(exercises = q.exercises) else it }) }
        else Routine(newId(), q.name, q.exercises).let { r -> out.library { copy(workouts = listOf(r) + ws).starIfNone(r.id) } }
    }

    private fun planOf(a: ActiveWorkout) = a.exercises.map { e -> PlanExercise(exId = e.exId, rest = e.rest, uni = e.uni, sets = e.sets.map { PlanSet(v = it.v, side = it.side) }) }

    fun stats(s: AppState, a: ActiveWorkout): Stats {
        val st = s.library.settings
        var sets = 0
        var vol = 0.0
        var kcal = 0L
        for (e in a.exercises) {
            sets += countSets(e.sets, { it.side }) { it.done }
            for (x in e.sets) {
                if (!x.done) continue
                if (isCardio(e.exId)) kcal += kcalOf(e.exId, x.v, st.weightKg, st.heightCm)
                else vol += (x.v.weight ?: 0.0) * (x.v.reps ?: 0.0)
            }
        }
        return Stats(sets, if (vol.isFinite()) Math.round(vol) else 0, kcal.coerceAtMost(Int.MAX_VALUE.toLong()).toInt())
    }

    fun finish(s: AppState, now: Long): AppState {
        if (s.session.active == null) return s
        return s.session { copy(screen = Screen.SUMMARY, rest = null, endedAt = now) }.ui { copy(sumT0 = now, menu = null) }
    }

    /** Throws the running workout away after asking. A reopened one keeps its saved version. */
    fun askDiscard(s: AppState): AppState {
        val a = s.session.active ?: return s
        return s.ui {
            copy(menu = null, confirm = Confirm("Discard “${a.name}”?",
                if (a.histId != null) "What you changed since reopening it is dropped. The saved workout stays in your history." else "Nothing from this workout will be saved.",
                "Discard", ConfirmAction.DiscardWorkout))
        }
    }

    fun continueWorkout(s: AppState): AppState {
        if (s.session.active == null) return go(s, Screen.HOME)
        return s.session { copy(screen = Screen.ACTIVE, endedAt = null) }.ui { copy(sumT0 = null, exStats = null) }
    }

    fun openExStats(s: AppState, exId: String) = s.ui { copy(exStats = exId) }
    fun closeExStats(s: AppState) = s.ui { copy(exStats = null) }

    /** Seconds from [start] to [end]; a workout over [AUTO_FINISH_MS] was left running and counts as [AUTO_DURATION_SEC]. */
    fun durationSec(start: Long, end: Long): Long {
        val ms = max(0L, end - start)
        return if (ms > AUTO_FINISH_MS) AUTO_DURATION_SEC else ms / 1000
    }

    /**
     * Length of [a] when it ends at [end]. A reopened workout keeps the time it already had and adds what
     * was spent since reopening; only that new stretch can count as "left running".
     */
    fun durationSec(a: ActiveWorkout, end: Long): Long {
        val since = a.since ?: return durationSec(a.start, end)
        val added = max(0L, end - since)
        return (max(0L, since - a.start) / 1000 + if (added > AUTO_FINISH_MS) 0 else added / 1000).coerceAtMost(MAX_DURATION_SEC)
    }

    /**
     * A workout left running for over 5 hours (or a summary left open that long) is finished on its own:
     * saved with a 2 hour duration (a reopened one keeps the duration it had), or dropped if nothing was
     * logged. The routine keeps its exercises; logged weights and reps reach it as always. Where "Done"
     * would have asked whether the routine should follow, that question is kept and asked right away:
     * it is on screen when the user is back, also after the app was closed in between.
     * Returns null when nothing needs to happen.
     */
    fun autoFinish(s: AppState, now: Long): AppState? {
        val a = s.session.active ?: return null
        val ended = s.session.endedAt
        val stale = now - (ended ?: a.since ?: a.start) > AUTO_FINISH_MS
        if (!stale) return null
        val screen = s.session.screen
        val prepared = s.session { copy(endedAt = ended ?: a.since ?: (a.start + AUTO_DURATION_SEC * 1000)) }
        val question = if (summaryChanged(s) && stats(s, a).sets > 0) RoutineQuestion(a.workoutId, a.name, planOf(a), routineChanges(s)) else null
        val saved = doneSummary(prepared, now)
        val kept = saved.history.entries.size > s.history.entries.size || a.histId != null
        val sheet = s.ui.sheet?.takeIf { it.mode == SheetMode.DRAFT }
        return saved
            .session { copy(screen = if (screen == Screen.ACTIVE || screen == Screen.SUMMARY) Screen.HOME else screen, question = question ?: this.question) }
            .ui {
                copy(sheet = sheet, confirm = confirm?.takeIf { it.action !is ConfirmAction.Finish },
                    toast = if (kept) Toast("“${a.name}” was still running, so it was finished and saved. Change its time in History.", now) else toast)
            }
            .let { askQuestion(it) ?: it }
    }

    // ---------- editing a saved workout's duration ----------

    /** Moves the saved workout on screen to another day ([dayStartMs]: that day's midnight), keeping its time of day. */
    fun setHistDate(s: AppState, dayStartMs: Long, oldDayStartMs: Long): AppState {
        val id = s.session.histId
        val h = s.history.entries.firstOrNull { it.id == id } ?: return s
        val moved = h.copy(dateMs = dayStartMs + (h.dateMs - oldDayStartMs).coerceIn(0, 86_399_000))
        return s.copy(history = s.history.copy(entries = s.history.entries.map { if (it.id == id) moved else it }.sortedByDescending { it.dateMs }))
    }

    fun openDurEdit(s: AppState): AppState {
        val h = s.history.entries.firstOrNull { it.id == s.session.histId } ?: return s
        return s.ui { copy(durEdit = h.durSec - h.durSec % 60) }
    }

    fun durEditAdj(s: AppState, deltaSec: Long): AppState {
        val v = s.ui.durEdit ?: return s
        return s.ui { copy(durEdit = (v + deltaSec).coerceIn(60, MAX_DURATION_SEC)) }
    }

    fun closeDurEdit(s: AppState) = s.ui { copy(durEdit = null) }

    fun saveDurEdit(s: AppState): AppState {
        val v = s.ui.durEdit ?: return s
        val id = s.session.histId
        return s.copy(history = s.history.copy(entries = s.history.entries.map { if (it.id == id) it.copy(durSec = v) else it })).ui { copy(durEdit = null) }
    }

    /**
     * Saves the finished workout to history. Logged weights, reps and rest times always go to the routine;
     * with [updateRoutine] the routine also takes over today's exercises and sets (or is created).
     */
    fun doneSummary(s: AppState, now: Long, updateRoutine: Boolean = false): AppState {
        val a = s.session.active ?: return go(s, Screen.HOME)
        val st = stats(s, a)
        val endedAt = s.session.endedAt ?: now
        val ex = planOf(a)
        val hex = a.exercises.map { e -> HistExercise(exId = e.exId, rest = e.rest, skipped = e.skipped, uni = e.uni, sets = e.sets.map { HistSet(v = it.v, done = it.done, note = it.note, side = it.side) }) }
        val existing = a.histId?.let { id -> s.history.entries.firstOrNull { it.id == id } }
        val hist = HistoryEntry(
            id = existing?.id ?: newId(), name = a.name, dateMs = existing?.dateMs ?: a.histDate ?: a.start,
            durSec = durationSec(a, endedAt), sets = st.sets, vol = st.vol, kcal = st.kcal, exercises = hex,
        )

        var lib = s.library
        val ws = lib.workouts
        val linked = ws.any { it.id == a.workoutId }
        lib = when {
            linked && updateRoutine && summaryChanged(s) -> lib.copy(workouts = ws.map { if (it.id == a.workoutId) it.copy(exercises = ex) else it })
            linked -> lib.copy(workouts = ws.map { if (it.id == a.workoutId) withLogged(it, a) else it })
            updateRoutine && a.exercises.isNotEmpty() -> Routine(newId(), a.name, ex).let { r -> lib.copy(workouts = listOf(r) + ws).starIfNone(r.id) }
            else -> lib
        }
        val entries = when {
            existing != null -> s.history.entries.map { if (it.id == existing.id) hist else it }
            st.sets == 0 -> s.history.entries // nothing logged: don't litter history with an empty session
            else -> listOf(hist) + s.history.entries
        }
        return s.copy(
            library = lib,
            history = s.history.copy(entries = entries),
            session = s.session.copy(screen = Screen.HOME, active = null, rest = null, endedAt = null),
            ui = s.ui.copy(sumT0 = null, menu = null, exStats = null, durEdit = null),
        )
    }

    // ---------- history ----------

    fun matchRoutine(s: AppState, h: HistoryEntry) = s.library.workouts.firstOrNull { it.name == h.name }

    private fun tmpl(h: HistoryEntry) = h.exercises.filter { !it.skipped }.map { e ->
        PlanExercise(exId = e.exId, rest = e.rest ?: defRest(e.exId), uni = e.uni, sets = e.sets.map { PlanSet(v = it.v, side = it.side) })
    }

    fun askSaveHistory(s: AppState, histId: String, now: Long): AppState {
        val h = s.history.entries.firstOrNull { it.id == histId } ?: return s
        val match = matchRoutine(s, h)
        val date = fmtDate(h.dateMs, now)
        val nm = if (match != null) "${h.name} ($date)" else h.name
        return s.ui {
            copy(confirm = Confirm("Save “$nm”?", "This adds a new routine with the exercises, sets and rest times from $date." +
                (if (match != null) " Your current “${match.name}” stays as it is." else ""), "Save", ConfirmAction.SaveHistoryAsRoutine(histId, nm)))
        }
    }

    fun askRestore(s: AppState, histId: String, now: Long): AppState {
        val h = s.history.entries.firstOrNull { it.id == histId } ?: return s
        val m = matchRoutine(s, h) ?: return s
        val date = fmtDate(h.dateMs, now)
        return s.ui {
            copy(confirm = Confirm("Restore “${m.name}”?", "Your current “${m.name}” routine will be replaced with the version from $date. This can’t be undone.",
                "Restore", ConfirmAction.RestoreRoutine(histId, m.id)))
        }
    }

    fun askContinue(s: AppState, histId: String, now: Long): AppState {
        val h = s.history.entries.firstOrNull { it.id == histId } ?: return s
        val live = liveActive(s) != null
        return s.ui {
            copy(confirm = Confirm("Continue “${h.name}”?", "This reopens the workout from ${fmtDate(h.dateMs, now)} so you can log more sets. The timer picks up at ${hms(h.durSec.toDouble())}." +
                (if (live) " Your workout in progress will be discarded." else ""), "Continue", ConfirmAction.ContinueHistory(histId)))
        }
    }

    fun askDeleteHistory(s: AppState, histId: String, now: Long): AppState {
        val h = s.history.entries.firstOrNull { it.id == histId } ?: return s
        return s.ui {
            copy(confirm = Confirm("Delete “${h.name}”?", "The workout from ${fmtDate(h.dateMs, now)} will be removed from your history. This can’t be undone.",
                "Delete", ConfirmAction.DeleteHistory(histId)))
        }
    }

    fun askDeleteRoutine(s: AppState): AppState {
        val id = s.session.draft?.id ?: return s
        val w = s.library.workouts.firstOrNull { it.id == id } ?: return s
        return s.ui { copy(confirm = Confirm("Delete “${w.name}”?", "The routine will be removed. Your history stays as it is.", "Delete", ConfirmAction.DeleteRoutine(id))) }
    }

    /** Closes the question unanswered. For one about a workout that finished on its own that means "keep as it was". */
    fun confirmCancel(s: AppState): AppState {
        val out = s.ui { copy(confirm = null) }
        return if (s.ui.confirm?.action is ConfirmAction.AnswerQuestion) answerQuestion(out, false) else out
    }

    /** The dialog's second button: plain "Cancel" unless the question has a second answer. */
    fun confirmAlt(s: AppState, now: Long): AppState {
        val alt = s.ui.confirm?.altAction ?: return confirmCancel(s)
        return confirmOk(s.ui { copy(confirm = confirm?.copy(action = alt)) }, now)
    }

    // ---------- backup ----------

    fun toast(s: AppState, text: String, now: Long) = s.ui { copy(toast = Toast(text, now)) }

    /** Asks before a backup file replaces everything on this phone. [b] is null when the file couldn't be read as one. */
    fun askRestoreBackup(s: AppState, b: BackupFile?, now: Long): AppState {
        if (b == null) return toast(s, "That file isn’t a Gymcel backup.", now)
        val live = liveActive(s) != null
        return s.ui {
            copy(confirm = Confirm("Restore this backup?", "Everything on this phone (routines, exercises, settings and history) is replaced with the backup from ${fmtDate(b.exportedAt, now)}: " +
                "${b.library.workouts.size} routines and ${b.history.entries.size} workouts." + (if (live) " Your workout in progress will be discarded." else "") + " This can’t be undone.",
                "Replace", ConfirmAction.RestoreBackup(b)))
        }
    }

    fun confirmOk(s: AppState, now: Long): AppState {
        val c = s.ui.confirm ?: return s
        val s0 = s.ui { copy(confirm = null) }
        return when (val act = c.action) {
            is ConfirmAction.StartWorkout -> startFrom(s0, act.src, now)
            is ConfirmAction.SaveHistoryAsRoutine -> {
                val h = s0.history.entries.firstOrNull { it.id == act.histId } ?: return s0
                val r = Routine(newId(), act.name, tmpl(h))
                s0.library { copy(workouts = listOf(r) + workouts).starIfNone(r.id) }
                    .ui { copy(toast = Toast("Saved “${act.name}” to Routines", now, routines = true)) }
            }
            is ConfirmAction.RestoreRoutine -> {
                val h = s0.history.entries.firstOrNull { it.id == act.histId } ?: return s0
                val m = s0.library.workouts.firstOrNull { it.id == act.routineId } ?: return s0
                s0.library { copy(workouts = workouts.map { if (it.id == m.id) it.copy(exercises = tmpl(h)) else it }) }
                    .ui { copy(toast = Toast("“${m.name}” restored to ${fmtDate(h.dateMs, now)}’s version", now, routines = true)) }
            }
            is ConfirmAction.ContinueHistory -> reopen(s0, act.histId, now)
            is ConfirmAction.Finish -> doneSummary(s0, now, act.updateRoutine)
            is ConfirmAction.AnswerQuestion -> answerQuestion(s0, act.updateRoutine)
            ConfirmAction.DiscardWorkout -> if (s0.session.active == null) s0 else s0
                .session { copy(screen = if (screen == Screen.ACTIVE || screen == Screen.SUMMARY) Screen.HOME else screen, active = null, rest = null, endedAt = null) }
                .ui { copy(sumT0 = null, menu = null, sheet = sheet?.takeIf { it.mode == SheetMode.DRAFT }, exStats = null, toast = Toast("Workout discarded", now)) }
            is ConfirmAction.ConvertUnit -> convertUnit(s0, act.unit)
            is ConfirmAction.RestoreBackup -> sanitize(AppState(
                library = act.backup.library, history = act.backup.history, session = SessionData(screen = Screen.PROFILE),
                ui = UiState(toast = Toast("Backup restored", now)),
            ))
            is ConfirmAction.DeleteHistory -> {
                val next = s0.history.entries.filter { it.id != act.histId }
                val back = if (s0.session.screen == Screen.HIST_DETAIL && s0.session.histId == act.histId) go(s0, Screen.HISTORY) else s0
                // A reopened session pointing at the deleted entry becomes a fresh one.
                back.copy(history = s0.history.copy(entries = next)).updA { a -> if (a.histId == act.histId) a.copy(histId = null, histDate = null) else a }
            }
            is ConfirmAction.DeleteExercise -> s0.withCustom(s0.library.custom.map { if (it.id == act.id) it.copy(archived = true) else it })
                .ui { copy(exForm = null) }
            is ConfirmAction.DeleteRoutine -> s0.library {
                copy(workouts = workouts.filter { it.id != act.routineId }, starred = starred - act.routineId)
            }.session { copy(screen = Screen.ROUTINES, draft = null) }
        }
    }

    fun reopen(s: AppState, histId: String, now: Long): AppState {
        val h = s.history.entries.firstOrNull { it.id == histId } ?: return s
        val match = matchRoutine(s, h)
        val exs = h.exercises.map { e ->
            ActiveExercise(exId = e.exId, rest = e.rest ?: defRest(e.exId), skipped = e.skipped, uni = e.uni,
                sets = e.sets.map { ActiveSet(v = it.v, done = it.done, note = it.note, prev = it.v, side = it.side) }.normSides(e.uni))
        }
        val fe = exs.firstOrNull { e -> !e.skipped && e.sets.any { !it.done } } ?: exs.firstOrNull()
        val a = ActiveWorkout(match?.id, h.name, now - h.durSec * 1000, h.id, h.dateMs, exs, fe?.key, fe?.let { firstOpen(it) } ?: 0, since = now)
        return s.session { copy(screen = Screen.ACTIVE, active = a, rest = null, endedAt = null) }
            .ui { copy(menu = null, toast = null, sumT0 = null) }
    }

    fun clearToast(s: AppState, id: Long) = if (s.ui.toast?.id == id) s.ui { copy(toast = null) } else s

    /** Repairs anything inconsistent in freshly loaded data (e.g. written by an older build). */
    fun sanitize(s: AppState): AppState {
        Registry.sync(s.library.custom)
        var out = s
        val ss = out.session
        if (ss.screen in setOf(Screen.ACTIVE, Screen.SUMMARY) && ss.active == null) out = out.session { copy(screen = Screen.HOME) }
        if (out.session.screen == Screen.EDIT && out.session.draft == null) out = out.session { copy(screen = Screen.HOME) }
        if (out.session.screen == Screen.HIST_DETAIL && out.history.entries.none { it.id == out.session.histId }) out = out.session { copy(screen = Screen.HISTORY) }
        if (out.session.screen == Screen.SUMMARY && out.session.endedAt == null) out = out.session { copy(endedAt = active?.start) }
        // One starred routine used to be "the default"; stars for routines that no longer exist are dropped.
        val stars = (out.library.starred + listOfNotNull(out.library.defaultId)).distinct().filter { id -> out.library.workouts.any { it.id == id } }
        if (out.library.defaultId != null || stars != out.library.starred) out = out.library { copy(defaultId = null, starred = stars) }
        out = fixSides(out)
        out = out.updA { it }
        return out
    }

    /**
     * Unilateral sets used to be one set meaning "the same on both sides"; they're now a left and a
     * right set each. Splits old data that way (keeping its volume) and drops sides where they don't belong.
     */
    private fun fixSides(s: AppState): AppState {
        val lib = s.library.workouts.map { w -> w.copy(exercises = w.exercises.map { it.sidesFixed() }) }
        val hist = s.history.entries.map { h -> h.copy(exercises = h.exercises.map { it.copy(sets = it.sets.normSides(it.uni)) }) }
        val draft = s.session.draft?.let { d -> d.copy(exercises = d.exercises.map { it.copy(sets = it.sets.normSides(it.uni)) }) }
        val active = s.session.active?.let { a ->
            a.exercises.fold(a) { acc, e -> acc.withSets(e.key, e.sets.normSides(e.uni)) }
        }
        val out = s.copy(
            library = s.library.copy(workouts = lib),
            history = s.history.copy(entries = hist),
            session = s.session.copy(draft = draft, active = active),
        )
        return if (out == s) s else out
    }

    const val LB_PER_KG = 2.20462
    const val AUTO_FINISH_MS = 5 * 3600_000L
    const val AUTO_DURATION_SEC = 2 * 3600L
    const val MAX_DURATION_SEC = 12 * 3600L
    const val MAX_SETS = 50
    const val MAX_EXERCISES = 60
    const val MAX_INPUT = 12
}

