package app.gymcel.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import app.gymcel.R
import app.gymcel.domain.AppState
import app.gymcel.domain.CARDIO_KINDS
import app.gymcel.domain.CUSTOM_EQUIPMENT
import app.gymcel.domain.CUSTOM_MUSCLES
import app.gymcel.domain.CalKind
import app.gymcel.domain.LibEx
import app.gymcel.domain.Logic
import app.gymcel.domain.MUSCLES

// ---------------- Exercises screen ----------------

@Composable
fun ExercisesScreen(s: AppState, d: Dispatch) {
    val items = remember(s.library.custom, s.ui.exQ, s.ui.exMuscle) { Logic.exerciseList(s, s.ui.exQ, s.ui.exMuscle) }
    val mine = s.library.custom.count { !it.archived }
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            MenuBar(d)
            Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    H1("Exercises")
                    Text("${items.size} shown · $mine of your own", style = ts(13, C.muted))
                }
                SearchBox(s.ui.exQ, "Search exercises") { q -> d { Logic.setExQuery(it, q) } }
                MuscleChips(s.ui.exMuscle, Modifier.padding(horizontal = 0.dp)) { m -> d { Logic.setExMuscle(it, m) } }
            }
            LazyColumn(contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 130.dp)) {
                if (s.ui.exQ.isNotBlank() && !Logic.nameTaken(s, s.ui.exQ)) item(key = "create") {
                    CreateRow(s.ui.exQ.trim()) { d { Logic.openExForm(it, null, s.ui.exQ) } }
                }
                items(items, key = { it.id }) { l ->
                    // Tapping shows how the exercise has gone; your own ones have a pencil to change them.
                    ExerciseRow(
                        l, trailing = if (l.custom) R.drawable.ph_pencil_simple else null,
                        onTrailing = if (l.custom) ({ d { Logic.editExercise(it, l.id) } }) else null, trailingLabel = "Edit ${l.name}",
                    ) { d { Logic.openExStats(it, l.id) } }
                }
                if (items.isEmpty()) item(key = "none") {
                    Text(if (s.ui.exMuscle == "Mine") "You haven’t made any exercises yet." else "No exercises match.", Modifier.padding(horizontal = 8.dp, vertical = 20.dp), style = ts(13, C.muted))
                }
            }
        }
        BottomBar { PrimaryButton("Create exercise", R.drawable.ph_plus, { d { Logic.openExForm(it, null) } }) }
        if (s.ui.exStats != null) ExStatsSheet(s, d)
    }
}

@Composable
fun ExerciseRow(l: LibEx, trailing: Int?, note: String? = null, onTrailing: (() -> Unit)? = null, trailingLabel: String? = null, onClick: (() -> Unit)?) {
    val body: @Composable () -> Unit = {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(start = 8.dp, top = 11.dp, bottom = 11.dp), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(l.name, Modifier.weight(1f, fill = false), style = ts(15, C.text, W5), maxLines = 1, ellipsis = true)
                    if (l.custom) Badge("Mine", C.line2, C.text3)
                    if (note != null) Badge(note, C.tint, C.accent3)
                }
                Text("${l.muscle} · ${l.eq}", style = ts(12, C.muted), maxLines = 1, ellipsis = true)
            }
            if (trailing != null && onTrailing != null) Tap(onTrailing, Modifier.size(44.dp), R8, pressed = C.tintPress, label = trailingLabel) { Ph(trailing, 16.dp, C.accent2) }
            else if (trailing != null) Ph(trailing, 16.dp, C.accent2, Modifier.padding(end = 8.dp))
        }
    }
    if (onClick != null) Tap(onClick, Modifier.fillMaxWidth(), R8, pressed = C.tint) { body() } else body()
}

/** Dashed "+ Create “name”" row offered when a search finds nothing exact. */
@Composable
fun CreateRow(name: String, onClick: () -> Unit) {
    TapRow(
        onClick, Modifier.padding(horizontal = 8.dp, vertical = 6.dp).fillMaxWidth().height(46.dp).dashedBorder(C.accentDeep, 8.dp), R8, pressed = C.tint,
    ) {
        Ph(R.drawable.ph_plus, 15.dp, C.accent2)
        Text("Create “$name”", style = ts(14, C.accent3, W5), maxLines = 1, ellipsis = true)
    }
}

@Composable
fun SearchBox(q: String, placeholder: String, modifier: Modifier = Modifier, onChange: (String) -> Unit) {
    Row(
        modifier.fillMaxWidth().height(42.dp).background(C.bg, R8).border(line(), R8).padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Ph(R.drawable.ph_magnifying_glass, 16.dp, C.dim)
        Input(q, onChange, Modifier.weight(1f), style = ts(15, C.text), placeholder = placeholder, align = Alignment.CenterStart)
        if (q.isNotEmpty()) Tap({ onChange("") }, Modifier.height(30.dp), R8, label = "Clear search") { Ph(R.drawable.ph_x, 14.dp, C.dim) }
    }
}

@Composable
fun MuscleChips(sel: String, modifier: Modifier = Modifier, pick: (String) -> Unit) {
    Row(modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        MUSCLES.forEach { m -> Chip(m, sel == m) { pick(m) } }
    }
}

@Composable
fun Chip(label: String, on: Boolean, onClick: () -> Unit) {
    Tap(onClick, Modifier.height(30.dp), RoundedCornerShape(15.dp), if (on) C.tint else Color.Transparent, border = line(if (on) C.accent else C.line)) {
        Text(label, Modifier.padding(horizontal = 12.dp), style = ts(13, if (on) C.accent4 else C.text3, W5))
    }
}

// ---------------- Create / edit exercise ----------------

@Composable
fun ExerciseFormSheet(s: AppState, d: Dispatch) {
    val f = s.ui.exForm ?: return
    val problem = Logic.exFormProblem(s)
    val editing = f.editId != null
    Sheet(if (editing) "Edit exercise" else "New exercise", { d { Logic.closeExForm(it) } }, null, 0.92f) {
        Column(
            Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, bottom = bottomGap()),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                val fr = remember { FocusRequester() }
                var focused by remember { mutableStateOf(false) }
                LaunchedEffect(Unit) { if (f.name.isEmpty()) runCatching { fr.requestFocus() } }
                Input(
                    f.name, { v -> d { Logic.exForm(it) { x -> x.copy(name = v) } } },
                    Modifier.fillMaxWidth().focusRequester(fr).underline(if (focused) C.accent else C.line).padding(top = 4.dp, bottom = 10.dp),
                    style = ts(24, C.text, W5, (-0.015).em), placeholder = "Exercise name", align = Alignment.CenterStart,
                    onFocus = { focused = it },
                )
                if (problem != null && f.name.isNotBlank()) Text(problem, style = ts(12, C.accent2))
            }
            if (!editing) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("TYPE", style = Eyebrow)
                    Segmented(listOf(false to "Weight & reps", true to "Cardio machine"), f.cardio) { c -> d { Logic.exForm(it) { x -> x.copy(cardio = c) } } }
                }
            }
            if (f.cardio) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("LOGS LIKE", style = Eyebrow)
                    if (editing) Text("The way a cardio exercise is logged can’t change once it exists.", style = ts(13, C.muted))
                    else ChipFlow(CARDIO_KINDS.map { it.second }, CARDIO_KINDS.first { it.first == f.cal }.second) { label ->
                        val k = CARDIO_KINDS.first { it.second == label }.first
                        d { Logic.exForm(it) { x -> x.copy(cal = k) } }
                    }
                    Text(cardioHint(f.cal), style = ts(13, C.muted, lineHeight = 19.5.sp))
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("MUSCLE GROUP", style = Eyebrow)
                    ChipFlow(CUSTOM_MUSCLES, f.muscle) { m -> d { Logic.exForm(it) { x -> x.copy(muscle = m) } } }
                }
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("EQUIPMENT", style = Eyebrow)
                    ChipFlow(CUSTOM_EQUIPMENT, f.eq) { q -> d { Logic.exForm(it) { x -> x.copy(eq = q) } } }
                }
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("SIDES", style = Eyebrow)
                    Segmented(listOf(false to "Both at once", true to "One side at a time"), f.uni) { u -> d { Logic.exForm(it) { x -> x.copy(uni = u) } } }
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PrimaryButton(
                    if (editing) "Save" else if (f.addTo != null) "Create and add" else "Create exercise",
                    if (editing) null else R.drawable.ph_plus,
                    { d { Logic.saveExForm(it) } },
                    Modifier.alpha(if (problem == null) 1f else 0.4f),
                )
                if (editing) TapRow({ d { Logic.askDeleteExercise(it) } }, Modifier.fillMaxWidth().height(44.dp), R8, pressed = C.line2, gap = 6.dp) {
                    Ph(R.drawable.ph_trash, 15.dp, C.muted)
                    Text("Delete exercise", style = ts(14, C.muted, W5))
                }
            }
        }
    }
}

private fun cardioHint(k: CalKind) = when (k) {
    CalKind.RUN -> "Logs minutes, pace per km and incline. Calories from pace and incline."
    CalKind.ROW -> "Logs minutes, split per 500 m and damper. Calories from the split."
    CalKind.STAIRS -> "Logs minutes, steps per minute and level."
    else -> "Logs minutes, speed in km/h and resistance level."
}

@Composable
private fun ChipFlow(options: List<String>, sel: String, pick: (String) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        options.forEach { o -> Chip(o, o == sel) { pick(o) } }
    }
}
