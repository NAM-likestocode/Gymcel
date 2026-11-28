package app.gymcel.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.key
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.clickable
import app.gymcel.domain.Progress
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import app.gymcel.R
import app.gymcel.domain.AppState
import app.gymcel.domain.BUILTIN
import app.gymcel.domain.Logic
import app.gymcel.domain.Logic.fieldsOf
import app.gymcel.domain.Screen
import app.gymcel.domain.SheetMode
import app.gymcel.domain.Side
import app.gymcel.domain.StartSource
import app.gymcel.domain.countSets
import app.gymcel.domain.setNumbers
import app.gymcel.domain.byId
import app.gymcel.domain.fmtDate
import app.gymcel.domain.fmtF
import app.gymcel.domain.fmtW
import androidx.compose.ui.text.buildAnnotatedString
import app.gymcel.domain.hms
import app.gymcel.domain.isCardio
import app.gymcel.domain.kcalOf
import app.gymcel.domain.mmss
import app.gymcel.domain.namesLine
import app.gymcel.domain.thousands
import app.gymcel.domain.unitLabel
import kotlinx.coroutines.delay

// ---------------- History detail ----------------

@Composable
fun HistDetailScreen(s: AppState, d: Dispatch) {
    val hh = s.history.entries.firstOrNull { it.id == s.session.histId } ?: return
    val t = rememberNow(60_000)
    val date = fmtDate(hh.dateMs, t)
    val match = Logic.matchRoutine(s, hh)
    val unit = unitLabel(s.library.settings.unit)
    val st = s.library.settings
    val progress = remember(s.history, hh.id) { hh.exercises.map { it.exId }.distinct().associateWith { Progress.of(s, it, currentHistId = hh.id) } }

    Box(Modifier.fillMaxSize().enter()) {
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().height(52.dp).padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                TapRow({ d { Logic.go(it, Screen.HISTORY) } }, Modifier.height(44.dp), R8, pressed = C.card, gap = 4.dp) {
                    Ph(R.drawable.ph_caret_left, 20.dp, C.text2, Modifier.padding(start = 6.dp))
                    Text("History", Modifier.padding(end = 10.dp), style = ts(15, C.text2))
                }
                Spacer(Modifier.weight(1f))
                Tap({ d { Logic.askDeleteHistory(it, hh.id, now()) } }, Modifier.size(44.dp), pressed = C.card, label = "Delete from history") {
                    Ph(R.drawable.ph_trash, 19.dp, C.muted)
                }
            }
            LazyColumn(
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 200.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                item(key = "head") {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        // The date can be corrected, e.g. for a workout written down a day late.
                        val ctx = androidx.compose.ui.platform.LocalContext.current
                        TapRow({
                            val zone = java.time.ZoneId.systemDefault()
                            val day = java.time.Instant.ofEpochMilli(hh.dateMs).atZone(zone).toLocalDate()
                            android.app.DatePickerDialog(ctx, { _, y, m, dd ->
                                val to = java.time.LocalDate.of(y, m + 1, dd).atStartOfDay(zone).toInstant().toEpochMilli()
                                d { Logic.setHistDate(it, to, day.atStartOfDay(zone).toInstant().toEpochMilli()) }
                            }, day.year, day.monthValue - 1, day.dayOfMonth).apply { datePicker.maxDate = System.currentTimeMillis() }.show()
                        }, Modifier.height(28.dp), R8, pressed = C.line2, gap = 6.dp, label = "Change date") {
                            Text(date.uppercase(), style = Eyebrow)
                            Ph(R.drawable.ph_pencil_simple, 11.dp, C.dim)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            H1(hh.name, Modifier.weight(1f))
                            ContinueButton { d { Logic.askContinue(it, hh.id, now()) } }
                        }
                    }
                }
                item(key = "tiles") {
                    Tiles(
                        listOfNotNull(
                            "Duration" to hms(hh.durSec.toDouble()), "Sets" to hh.sets.toString(),
                            if (hh.vol > 0) "Volume · $unit" to thousands(hh.vol) else null, if (hh.kcal > 0) "Calories" to "≈ ${hh.kcal}" else null,
                        ), valSize = 19, vpad = 10, onTap = { i -> if (i == 0) ({ d { Logic.openDurEdit(it) } }) else null },
                    )
                }
                items(hh.exercises, key = { it.key }) { e ->
                    val fs = s.fieldsOf(e.exId)
                    val c = isCardio(e.exId)
                    val dn = countSets(e.sets, { it.side }) { it.done }
                    val nums = setNumbers(e.sets.map { it.side })
                    val kc = if (c) e.sets.sumOf { kcalOf(e.exId, it.v, st.weightKg, st.heightCm) } else 0
                    val pr = progress[e.exId]
                    val tappable = pr != null && pr.points.isNotEmpty()
                    val logged = !e.skipped && e.sets.any { it.done }
                    // Today's change since last time goes right next to the number that changed.
                    val mk = if (logged && pr != null && pr.currentPoint != null) Progress.mark(pr, e.sets.map { it.v }, e.sets.map { it.done }) else null
                    Column(
                        Modifier.fillMaxWidth().clip(R14).background(C.card2, R14).border(line(C.line2), R14)
                            .then(if (tappable) Modifier.clickable { d { Logic.openExStats(it, e.exId) } } else Modifier).padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(byId(e.exId).name, style = ts(16, C.text, W5))
                                Text(
                                    buildAnnotatedString {
                                        append(if (e.skipped) "Skipped" else "$dn sets" + (if (e.uni) " · L/R" else ""))
                                        // Cardio over several sets changes in total minutes, which no single row shows.
                                        if (mk != null && mk.setIndex < 0) { append(" · ${fmtW(e.sets.filter { it.done }.sumOf { it.v.min ?: 0.0 })} min"); appendDiff(mk.diff) }
                                        if (c) append(" · ≈ $kc kcal")
                                    },
                                    style = ts(12, C.muted), maxLines = 1,
                                )
                            }
                            if (logged && pr != null && pr.currentPoint != null) FirstTimeTag(Progress.delta(pr))
                            if (tappable) Ph(R.drawable.ph_caret_right, 14.dp, C.faint)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("SET", Modifier.width(if (e.uni) 34.dp else 28.dp), style = ts(10.5, C.dim, W5, 0.06.em))
                            fs.forEach { f -> Text(f.h.uppercase(), Modifier.weight(1f), style = ts(10.5, C.dim, W5, 0.06.em).copy(textAlign = TextAlign.End), maxLines = 1) }
                        }
                        e.sets.forEachIndexed { i, x ->
                            Column(Modifier.fillMaxWidth().overline().padding(vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    SetLabel(nums[i], x.side, Modifier.width(if (e.uni) 34.dp else 28.dp).alignByBaseline(), 13)
                                    fs.forEach { f ->
                                        val col = if (!x.done || (f.opt && x.v[f.k] == null)) C.faint else C.text
                                        val diff = mk?.takeIf { it.setIndex == i && it.field == f.k }?.diff
                                        NumCell(fmtF(f, x.v[f.k]), diff, Modifier.weight(1f).alignByBaseline(), ts(14, col, W5, tnum = true), diffBefore = f === fs.last())
                                    }
                                }
                                if (x.note.isNotEmpty()) Row(Modifier.padding(start = 34.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Ph(R.drawable.ph_note_fill, 12.dp, C.accent2)
                                    Text(x.note, style = ts(12, C.accent2))
                                }
                            }
                        }
                    }
                }
            }
        }
        BottomBar(fadeStop = 0.3f) {
            PrimaryButton(if (match != null) "Save as new routine" else "Recover as routine", R.drawable.ph_plus, { d { Logic.askSaveHistory(it, hh.id, now()) } })
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (match != null) SecondaryButton("Restore version", R.drawable.ph_clock_counter_clockwise, Modifier.weight(1f)) { d { Logic.askRestore(it, hh.id, now()) } }
                SecondaryButton("Repeat now", R.drawable.ph_play_fill, Modifier.weight(1f)) { d { Logic.requestStart(it, StartSource.FromHistory(hh.id), now()) } }
            }
        }
        if (s.ui.exStats != null) ExStatsSheet(s, d)
        if (s.ui.durEdit != null) DurationSheet(s, d)
    }
}

/** Fixes the length of a saved workout, e.g. one that was left running. */
@Composable
fun DurationSheet(s: AppState, d: Dispatch) {
    val v = s.ui.durEdit ?: return
    Sheet("Workout duration", { d { Logic.closeDurEdit(it) } }, null, 0.7f, closeButton = false) {
        Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = bottomGap()), verticalArrangement = Arrangement.spacedBy(18.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.Bottom) {
                Text("${v / 3600}", Modifier.alignByBaseline(), style = ts(44, C.text, W5, tnum = true))
                Text(" h  ", Modifier.alignByBaseline(), style = ts(18, C.muted, W5))
                Text((v % 3600 / 60).toString().padStart(2, '0'), Modifier.alignByBaseline(), style = ts(44, C.text, W5, tnum = true))
                Text(" min", Modifier.alignByBaseline(), style = ts(18, C.muted, W5))
            }
            listOf(listOf("−1 h" to -3600L, "+1 h" to 3600L), listOf("−5 min" to -300L, "−1 min" to -60L, "+1 min" to 60L, "+5 min" to 300L)).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { (l, dv) ->
                        Tap({ d { Logic.durEditAdj(it, dv) } }, Modifier.weight(1f).height(44.dp), R8, C.card, C.line2, line()) {
                            Text(l, style = ts(14, C.text2, W5, tnum = true))
                        }
                    }
                }
            }
            PrimaryButton("Save", null, { d { Logic.saveDurEdit(it) } })
        }
    }
}

@Composable
fun ContinueButton(onClick: () -> Unit) {
    TapRow(onClick, Modifier.height(36.dp), R8, pressed = C.tintPress, border = line(C.accent), gap = 6.dp) {
        Ph(R.drawable.ph_play_fill, 13.dp, C.accent3, Modifier.padding(start = 12.dp))
        Text("Continue?", Modifier.padding(end = 12.dp), style = ts(13, C.accent3, W5))
    }
}

@Composable
fun SecondaryButton(text: String, icon: Int, modifier: Modifier = Modifier, onClick: () -> Unit) {
    TapRow(onClick, modifier.height(44.dp), R8, pressed = C.line2, border = line(), gap = 6.dp) {
        Ph(icon, 15.dp, C.text2)
        Text(text, style = ts(14, C.text2, W5))
    }
}

@Composable
fun Tiles(
    tiles: List<Pair<String, String>>, valSize: Int, vpad: Int,
    tileModifier: @Composable (Int) -> Modifier = { Modifier },
    onTap: (Int) -> (() -> Unit)? = { null },
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val per = if (tiles.size == 3) 3 else 2
        tiles.chunked(per).forEachIndexed { r, row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEachIndexed { c, (label, value) ->
                    val tap = onTap(r * per + c)
                    Column(
                        tileModifier(r * per + c).weight(1f).clip(R12).background(C.card, R12).border(line(), R12)
                            .then(if (tap != null) Modifier.clickable(onClick = tap) else Modifier)
                            .padding(horizontal = 14.dp, vertical = vpad.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(label, Modifier.weight(1f, fill = false), style = ts(12, C.muted), maxLines = 1)
                            if (tap != null) Ph(R.drawable.ph_pencil_simple, 11.dp, C.dim)
                        }
                        FitText(value, style = ts(valSize, C.text, W5, tnum = true), minSize = 12f)
                    }
                }
            }
        }
    }
}

// ---------------- Create / edit ----------------

@Composable
fun EditScreen(s: AppState, d: Dispatch) {
    val dr = s.session.draft ?: return
    val canSave = Logic.canSaveDraft(dr)
    val imeOpen = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    val listState = rememberLazyListState()
    val exR = rememberListReorder(listState) { a, b -> d { Logic.draftMoveTo(it, a, b) } }
    exR.keys = dr.exercises.map { it.key }
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().height(48.dp).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.width(80.dp)) {
                    Tap({ d { Logic.cancelDraft(it) } }, Modifier.height(36.dp)) { Text("Cancel", Modifier.padding(horizontal = 8.dp), style = ts(15, C.text3)) }
                }
                Text(if (dr.id != null) "Edit routine" else "New routine", Modifier.weight(1f), style = ts(15, C.text, W5).copy(textAlign = TextAlign.Center))
                Box(Modifier.width(80.dp), contentAlignment = Alignment.CenterEnd) {
                    Tap({ d { Logic.saveDraft(it) } }, Modifier.height(34.dp).alpha(if (canSave) 1f else 0.4f), R8, pressed = C.accentA12, border = line(C.accent)) {
                        Text("Save", Modifier.padding(horizontal = 14.dp), style = ts(14, C.accent3, W5))
                    }
                }
            }
            LazyColumn(
                Modifier.reorderContainer(exR),
                state = listState,
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 120.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                item(key = "name") {
                    var focused by remember { mutableStateOf(false) }
                    Input(
                        dr.name, { v -> d { Logic.draftName(it, v) } },
                        Modifier.fillMaxWidth().underline(if (focused) C.accent else C.line).padding(top = 4.dp, bottom = 10.dp),
                        style = ts(28, C.text, W5, (-0.015).em),
                        placeholder = "Routine name", align = Alignment.CenterStart,
                        onFocus = { focused = it },
                    )
                }
                if (dr.exercises.isEmpty()) item(key = "templates") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("START FROM A TEMPLATE", style = Eyebrow)
                        val tps = BUILTIN.map { it to true } + s.library.workouts.map { it to false }
                        tps.forEach { (t, prog) ->
                            TapRow(
                                { d { Logic.useTemplate(it, t) } }, Modifier.fillMaxWidth(), R12, C.card2, C.card, line(C.line2), gap = 12.dp,
                                horizontal = Arrangement.spacedBy(12.dp),
                            ) {
                                Column(Modifier.weight(1f).padding(start = 14.dp, top = 12.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Text(t.name, Modifier.weight(1f, fill = false), style = ts(15, C.text, W5), maxLines = 1, ellipsis = true)
                                        if (prog) Badge("Program", C.tint, C.accent3) else Badge("Mine", C.line2, C.text3)
                                    }
                                    Text(t.namesLine(), style = ts(12, C.muted), maxLines = 1, ellipsis = true)
                                }
                                Ph(R.drawable.ph_caret_right, 16.dp, C.dim, Modifier.padding(end = 14.dp))
                            }
                        }
                        Text("Or add exercises one by one from the library.", Modifier.padding(top = 4.dp), style = ts(13, C.dim))
                    }
                }
                items(dr.exercises, key = { it.key }) { e ->
                    val ei = dr.exercises.indexOf(e)
                    val lib = byId(e.exId)
                    val fs = s.fieldsOf(e.exId)
                    val setR = rememberColumnReorder { a, b -> d { Logic.draftMoveSet(it, e.key, a, b) } }
                    setR.keys = e.sets.map { it.id }
                    val nums = setNumbers(e.sets.map { it.side })
                    val lw = if (e.uni) 34.dp else 26.dp
                    Column(
                        Modifier.then(if (exR.dragging == e.key) Modifier else Modifier.animateItem()).reorderItem(exR, e.key)
                            .fillMaxWidth().background(C.card, R14).border(line(if (exR.dragging == e.key) C.accent else C.line), R14)
                            .padding(start = 14.dp, end = 14.dp, top = 14.dp, bottom = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        // Hold the header (or the grip) and pull to move the exercise.
                        Row(Modifier.dragHandle(exR, e.key, "exercise"), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(24.dp).background(C.tint, RoundedCornerShape(6.dp)), contentAlignment = Alignment.Center) {
                                Text("${ei + 1}", style = ts(12, C.accent3, androidx.compose.ui.text.font.FontWeight.SemiBold))
                            }
                            Column(Modifier.weight(1f)) {
                                Text(lib.name, style = ts(16, C.text, W5))
                                Text("${lib.muscle} · ${lib.eq}", style = ts(12, C.muted))
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
                                IconBtn(R.drawable.ph_trash, "Remove") { d { Logic.draftRemove(it, e.key) } }
                                Box(Modifier.size(28.dp, 32.dp), contentAlignment = Alignment.Center) { Ph(R.drawable.ph_dots_six_vertical, 18.dp, C.dim) }
                            }
                        }
                        if (!lib.isCardio) UniToggle(e.uni) { d { Logic.draftUni(it, e.key) } }
                        Row(Modifier.padding(horizontal = 2.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("SET", Modifier.width(lw), style = ts(10.5, C.dim, W5, 0.06.em))
                            fs.forEach { f -> Text(f.h.uppercase(), Modifier.weight(1f), style = ts(10.5, C.dim, W5, 0.06.em).copy(textAlign = TextAlign.Center), maxLines = 1) }
                            Spacer(Modifier.width(28.dp))
                        }
                        e.sets.forEachIndexed { si, st -> key(st.id) {
                            val held = setR.dragging == st.id
                            Row(
                                Modifier.reorderItem(setR, st.id, R8).background(if (held) C.card2 else Color.Transparent, R8)
                                    .border(line(if (held) C.accent else Color.Transparent), R8).padding(horizontal = 2.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically,
                            ) {
                                // Hold the set number and pull to move the set.
                                Box(Modifier.width(lw).height(38.dp).dragHandle(setR, st.id, "set"), contentAlignment = Alignment.CenterStart) {
                                    SetLabel(nums[si], st.side, Modifier, 14, C.text3)
                                }
                                fs.forEach { f ->
                                    var focused by remember { mutableStateOf(false) }
                                    Input(
                                        st.raw[f.k].orEmpty(), { v -> d { Logic.draftCell(it, e.key, st.id, f.k, v) } },
                                        Modifier.weight(1f).height(38.dp).background(C.bg, R8).border(line(if (focused) C.accent else C.line), R8),
                                        style = ts(15, C.text, W5, tnum = true).copy(textAlign = TextAlign.Center),
                                        placeholder = if (f.opt) "—" else if (f.k == app.gymcel.domain.FieldKey.WEIGHT && byId(e.exId).eq == "Bodyweight") "BW" else "", keyboard = if (f.time) KeyboardType.Ascii else KeyboardType.Decimal,
                                        onFocus = { focused = it },
                                    )
                                }
                                Tap({ d { Logic.draftRemoveSet(it, e.key, st.id) } }, Modifier.width(28.dp).height(32.dp), pressed = C.line2, label = "Remove set") {
                                    Ph(R.drawable.ph_x, 15.dp, C.dim)
                                }
                            }
                        } }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            TapRow({ d { Logic.draftAddSet(it, e.key) } }, Modifier.padding(start = 0.dp).height(34.dp), R8, pressed = C.tint, gap = 6.dp) {
                                Ph(R.drawable.ph_plus, 14.dp, C.accent2, Modifier.padding(start = 6.dp))
                                Text("Add set", Modifier.padding(end = 10.dp), style = ts(13, C.accent2, W5))
                            }
                            Spacer(Modifier.weight(1f))
                            RestControl(e.rest, { d { Logic.draftRest(it, e.key, -15) } }, { d { Logic.draftRest(it, e.key, 15) } })
                        }
                    }
                }
                if (dr.id != null) item(key = "delete") {
                    TapRow({ d { Logic.askDeleteRoutine(it) } }, Modifier.fillMaxWidth().height(44.dp), R8, pressed = C.line2, gap = 6.dp) {
                        Ph(R.drawable.ph_trash, 15.dp, C.muted)
                        Text("Delete routine", style = ts(14, C.muted, W5))
                    }
                }
            }
        }
        if (!imeOpen) BottomBar(top = 24.dp) { PrimaryButton("Add exercise", R.drawable.ph_plus, { d { Logic.openSheet(it, SheetMode.DRAFT) } }) }
    }
}

/** Unilateral switch: on, every set is logged as a left and a right set (1L, 1R, 2L, 2R …). */
@Composable
fun UniToggle(on: Boolean, onClick: () -> Unit) {
    val sh = RoundedCornerShape(14.dp)
    TapRow(
        onClick, Modifier.height(28.dp), sh, if (on) C.tint else Color.Transparent, C.tintPress, line(if (on) C.accent else C.line), gap = 6.dp,
        label = if (on) "Unilateral is on: left and right are logged separately" else "Unilateral is off",
    ) {
        Box(Modifier.padding(start = 10.dp).size(14.dp).background(if (on) C.accent else Color.Transparent, RoundedCornerShape(4.dp)).border(line(if (on) C.accent else C.faint), RoundedCornerShape(4.dp)), contentAlignment = Alignment.Center) {
            if (on) Ph(R.drawable.ph_check, 10.dp, C.bg)
        }
        Text("Unilateral", style = ts(12.5, if (on) C.accent4 else C.text3, W5))
        Text("L / R", Modifier.padding(end = 10.dp), style = ts(11, if (on) C.accent2 else C.dim, W5, 0.04.em))
    }
}

/** A set's number, with a coloured L or R after it for a unilateral exercise. */
@Composable
fun SetLabel(n: Int, side: Side?, modifier: Modifier = Modifier, size: Int = 14, color: Color = C.muted) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Text("$n", style = ts(size, color, tnum = true))
        if (side != null) Text(side.name, Modifier.padding(start = 1.dp), style = ts(size - 2, C.accent2, androidx.compose.ui.text.font.FontWeight.SemiBold))
    }
}

@Composable
fun IconBtn(icon: Int, label: String, size: Int = 32, iconSize: Int = 16, onClick: () -> Unit) {
    Tap(onClick, Modifier.size(size.dp), R8, pressed = C.line2, label = label) { Ph(icon, iconSize.dp, C.text3) }
}

@Composable
fun RestControl(rest: Int, down: () -> Unit, up: () -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
        Ph(R.drawable.ph_timer, 15.dp, C.muted, Modifier.padding(end = 4.dp))
        Text("Rest", style = ts(13, C.muted))
        Tap(down, Modifier.size(30.dp), R8, pressed = C.line2, label = "Less rest") { Ph(R.drawable.ph_minus, 13.dp, C.text2) }
        Text(mmss(rest.toDouble()), Modifier.width(36.dp), style = ts(13, C.text, W5, tnum = true).copy(textAlign = TextAlign.Center))
        Tap(up, Modifier.size(30.dp), R8, pressed = C.line2, label = "More rest") { Ph(R.drawable.ph_plus, 13.dp, C.text2) }
    }
}
