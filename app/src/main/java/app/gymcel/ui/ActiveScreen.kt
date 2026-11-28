package app.gymcel.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import app.gymcel.R
import app.gymcel.domain.ActiveExercise
import app.gymcel.domain.ActiveWorkout
import app.gymcel.domain.AppState
import app.gymcel.domain.Logic
import app.gymcel.domain.Logic.fieldsOf
import app.gymcel.domain.SheetMode
import app.gymcel.domain.byId
import app.gymcel.domain.fmtF
import app.gymcel.domain.fmtW
import app.gymcel.domain.fromRaw
import app.gymcel.domain.hasText
import app.gymcel.domain.hms
import app.gymcel.domain.isCardio
import app.gymcel.domain.kcalOf
import app.gymcel.domain.mmss
import app.gymcel.domain.num
import app.gymcel.domain.setNumbers
import app.gymcel.domain.toRaw
import kotlin.math.max

@Composable
fun ActiveScreen(s: AppState, d: Dispatch) {
    val a = s.session.active ?: return
    val counts = a.exercises.filter { !it.skipped }.map { Logic.setProgress(it) }
    val dn = counts.sumOf { it.first }
    val total = counts.sumOf { it.second }
    val progress by animateFloatAsState(if (total == 0) 0f else dn.toFloat() / total, tween(300), label = "progress")
    val listState = rememberLazyListState()
    val exR = rememberListReorder(listState) { k, to -> d { Logic.moveExTo(it, k, to) } }
    exR.keys = a.exercises.map { it.key }

    // While the keyboard is up the rest card would sit right on top of the set being typed in.
    val imeOpen = WindowInsets.ime.getBottom(LocalDensity.current) > 0

    Box(Modifier.fillMaxSize().enter(450)) {
        Column(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxWidth().underline().padding(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Bottom) {
                    Tap({ d { Logic.minimize(it) } }, Modifier.offset(x = (-10).dp).size(40.dp).align(Alignment.CenterVertically), pressed = C.tint, label = "Back to home") {
                        Ph(R.drawable.ph_caret_down, 20.dp, C.text2)
                    }
                    Column(Modifier.weight(1f).offset(x = (-10).dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(a.name.uppercase(), style = Eyebrow, maxLines = 1, ellipsis = true)
                        Elapsed(a.start, ts(30, C.text, W5, (-0.02).em, lineHeight = 33.sp, tnum = true))
                    }
                    if (s.session.rest != null && imeOpen) RestChip(s.session.rest, Modifier.align(Alignment.CenterVertically))
                    Tap({ d { Logic.askDiscard(it) } }, Modifier.size(34.dp).align(Alignment.CenterVertically), R8, pressed = C.line2, label = "Discard workout") {
                        Ph(R.drawable.ph_x, 15.dp, C.dim)
                    }
                    Tap({ d { Logic.finish(it, now()) } }, Modifier.height(38.dp), R8, pressed = C.tintPress, border = line(C.accent)) {
                        Text("Finish", Modifier.padding(horizontal = 16.dp), style = ts(14, C.accent3, W5))
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f).height(3.dp).background(C.line2, RoundedCornerShape(2.dp))) {
                        Box(Modifier.fillMaxHeight().fillMaxWidth(progress).background(C.accent, RoundedCornerShape(2.dp)))
                    }
                    Text("$dn of $total sets", style = ts(12, C.muted, tnum = true), maxLines = 1)
                }
            }
            LazyColumn(
                Modifier.weight(1f).reorderContainer(exR),
                state = listState,
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 170.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (a.exercises.isEmpty()) item(key = "empty") { EmptyNote("Nothing here yet", "Add your first exercise to start logging.") }
                items(a.exercises, key = { it.key }) { e ->
                    // Hold a card (the header of the open one) and pull to move the exercise.
                    val m = Modifier.then(if (exR.dragging == e.key) Modifier else Modifier.animateItem()).reorderItem(exR, e.key)
                    if (e.key == a.focus) FocusCard(s, d, a, e, exR, m) else CollapsedCard(s, d, e, exR, m)
                }
                item(key = "add") {
                    TapRow(
                        { d { Logic.openSheet(it, SheetMode.ACTIVE) } },
                        Modifier.fillMaxWidth().height(48.dp).dashedBorder(C.faint, 14.dp), R14, pressed = C.accentA08,
                    ) {
                        Ph(R.drawable.ph_plus, 15.dp, C.text2)
                        Text("Add exercise", style = ts(14, C.text2, W5))
                    }
                }
            }
        }
        if (s.session.rest != null && !imeOpen) RestCard(s, d)
    }
}

/** Compact rest countdown shown in the header while the keyboard hides the rest card. */
@Composable
private fun RestChip(r: app.gymcel.domain.RestTimer, modifier: Modifier = Modifier) {
    val t = rememberNow(250)
    val left = (r.end - t) / 1000.0
    Row(
        modifier.height(30.dp).background(C.tint, RoundedCornerShape(15.dp)).border(line(C.accentDeep), RoundedCornerShape(15.dp)).padding(horizontal = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Ph(if (r.done) R.drawable.ph_lightning_fill else R.drawable.ph_timer, 14.dp, C.accent2)
        Text(if (r.done) "Go" else mmss(left), style = ts(13, C.accent4, W5, tnum = true), maxLines = 1)
    }
}

@Composable
private fun Elapsed(start: Long, style: androidx.compose.ui.text.TextStyle) {
    val t = rememberNow(500)
    FitText(hms((t - start) / 1000.0), style = style, minSize = 18f)
}

private fun statusText(s: AppState, e: ActiveExercise): String {
    val st = s.library.settings
    val (done, total) = Logic.setProgress(e)
    val tail = if (isCardio(e.exId)) "≈ ${e.sets.sumOf { kcalOf(e.exId, it.v, st.weightKg, st.heightCm) }} kcal" else byId(e.exId).muscle
    return "$done / $total sets · $tail" + if (e.uni) " · L/R" else ""
}

@Composable
private fun CollapsedCard(s: AppState, d: Dispatch, e: ActiveExercise, exR: Reorder, modifier: Modifier) {
    val allDone = e.sets.isNotEmpty() && e.sets.all { it.done } && !e.skipped
    TapRow(
        { d { Logic.focusEx(it, e.key) } }, modifier.fillMaxWidth().dragHandle(exR, e.key, "exercise"), R14, C.card2, C.card,
        line(if (exR.dragging == e.key) C.accent else C.line2), gap = 12.dp,
        horizontal = Arrangement.spacedBy(12.dp),
    ) {
        Ph(R.drawable.ph_dots_six_vertical, 14.dp, C.faint, Modifier.padding(start = 8.dp))
        Column(Modifier.weight(1f).padding(top = 14.dp, bottom = 14.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(byId(e.exId).name, Modifier.alpha(if (e.skipped) 0.5f else 1f), style = ts(15, C.text, W5))
            Text(statusText(s, e), style = ts(12, C.muted))
        }
        Box(Modifier.padding(end = 16.dp)) {
            when {
                allDone -> Ph(R.drawable.ph_check_circle_fill, 22.dp, C.accent, Modifier.pop(true, 450))
                e.skipped -> Text("Skipped", Modifier.background(C.line2, RoundedCornerShape(4.dp)).padding(horizontal = 8.dp, vertical = 3.dp), style = ts(11, C.text3, W5))
                else -> Ph(R.drawable.ph_caret_right, 16.dp, C.dim)
            }
        }
    }
}

@Composable
private fun FocusCard(s: AppState, d: Dispatch, a: ActiveWorkout, e: ActiveExercise, exR: Reorder, modifier: Modifier) {
    val fs = s.fieldsOf(e.exId)
    val menuOpen = s.ui.menu == e.key
    val st = s.library.settings
    val setR = rememberColumnReorder { id, to -> d { Logic.moveSet(it, e.key, id, to) } }
    setR.keys = e.sets.map { it.id }
    val sides = e.sets.map { it.side }
    val nums = setNumbers(sides)
    val lw = if (e.uni) 32.dp else 24.dp
    Column(
        modifier.fillMaxWidth()
            .shadow(30.dp, R14, ambientColor = Color.Black.copy(alpha = 0.35f), spotColor = Color.Black.copy(alpha = 0.35f))
            .background(C.card, R14).border(line(if (exR.dragging == e.key) C.accent else C.accentDeep), R14).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(Modifier.dragHandle(exR, e.key, "exercise"), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(byId(e.exId).name, style = ts(19, C.text, W5, (-0.01).em))
                Text(statusText(s, e), style = ts(12, C.muted))
            }
            Tap({ d { Logic.toggleMenu(it, e.key) } }, Modifier.size(36.dp), R8, if (menuOpen) C.line else C.line2, C.line, label = "Exercise options") {
                Ph(R.drawable.ph_dots_three, 20.dp, C.text2)
            }
        }
        if (menuOpen) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                MenuChip(R.drawable.ph_arrows_left_right, "Swap") { d { Logic.openSheet(it, SheetMode.SWAP, e.key) } }
                if (!isCardio(e.exId)) UniToggle(e.uni) { d { Logic.toggleUni(it, e.key) } }
                MenuChip(R.drawable.ph_skip_forward, if (e.skipped) "Unskip" else "Skip") { d { Logic.skipEx(it, e.key) } }
                MenuChip(R.drawable.ph_trash, "Remove") { d { Logic.removeEx(it, e.key) } }
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(Modifier.padding(start = 4.dp, end = 4.dp, bottom = 2.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("SET", Modifier.width(lw), style = ts(10, C.dim, W5, 0.05.em))
                fs.forEach { f -> Text(f.h.uppercase(), Modifier.weight(1f), style = ts(10, C.dim, W5, 0.05.em).copy(textAlign = TextAlign.Center), maxLines = 1) }
                Spacer(Modifier.width(40.dp))
            }
            e.sets.forEachIndexed { si, set -> key(set.id) {
                val sel = si == a.sel
                val held = setR.dragging == set.id
                val justDone = set.done && rememberRecent(set.doneAt, 900)
                val rowBg by animateColorAsState(if (set.done) C.accentA08 else C.accentA08.copy(alpha = 0f), tween(250), label = "row")
                Box(
                    Modifier.reorderItem(setR, set.id, R10).fillMaxWidth().background(if (held) C.card2 else Color.Transparent, R10)
                        .background(rowBg, R10).then(if (held) Modifier.border(line(C.accent), R10) else Modifier),
                ) {
                    if (justDone) Flash()
                    Row(Modifier.padding(horizontal = 4.dp, vertical = 3.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        // Hold the set number and pull to move the set.
                        Row(
                            Modifier.width(lw).height(42.dp).dragHandle(setR, set.id, "set"),
                            horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically,
                        ) {
                            SetLabel(nums[si], set.side)
                            if (set.note.isNotEmpty()) Ph(R.drawable.ph_note_fill, 11.dp, C.accent2)
                        }
                        fs.forEach { f ->
                            val base = set.prev ?: set.v
                            val t = set.inp[f.k]
                            val raw = if (set.done) (if (hasText(t)) t!! else toRaw(f, set.v[f.k])) else t.orEmpty()
                            val sub = if (!f.both) null else {
                                val tv = if (hasText(t)) num(t) else if (set.done) set.v[f.k] else base[f.k]
                                tv?.let { "${fmtW(max(0.0, 10 - it))} RIR" to (if (hasText(t) || set.done) C.muted else C.faint) }
                            }
                            var focused by remember { mutableStateOf(false) }
                            val edge = when {
                                focused -> C.accent
                                set.done -> null
                                sel -> C.accentDeep
                                else -> C.line
                            }
                            val bgc by animateColorAsState(if (set.done && !focused) C.bg.copy(alpha = 0f) else C.bg, tween(200), label = "cell")
                            Box(Modifier.weight(1f)) {
                                Input(
                                    raw, { v -> d { Logic.activeCell(it, e.key, set.id, f.k, v) } },
                                    Modifier.fillMaxWidth().height(42.dp).background(bgc, R8).then(if (edge != null) Modifier.border(line(edge), R8) else Modifier)
                                        .padding(bottom = if (sub != null) 11.dp else 0.dp),
                                    style = ts(16, if (set.done) C.muted else C.text, W5, tnum = true).copy(textAlign = TextAlign.Center),
                                    placeholder = if (base[f.k] == null) "—" else toRaw(f, base[f.k]),
                                    placeholderColor = C.faint,
                                    keyboard = if (f.time) KeyboardType.Ascii else KeyboardType.Decimal,
                                    onFocus = { fo -> focused = fo; if (fo) d { Logic.selectSet(it, e.key, set.id) } },
                                )
                                if (sub != null) Text(
                                    sub.first, Modifier.align(Alignment.BottomCenter).padding(bottom = 4.dp),
                                    style = ts(9.5, sub.second, W5, 0.04.em, tnum = true),
                                )
                            }
                        }
                        CheckButton(set.done, justDone) { d { Logic.toggleSet(it, e.key, set.id, now()) } }
                    }
                }
            } }
        }
        val fsel = e.sets.getOrNull(a.sel)
        Row(
            Modifier.fillMaxWidth().height(40.dp).background(C.field, R8).border(line(C.line2), R8).padding(horizontal = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            Ph(R.drawable.ph_note_pencil, 16.dp, C.dim)
            Input(
                fsel?.note.orEmpty(), { v -> d { Logic.selNote(it, v) } }, Modifier.weight(1f),
                style = ts(14, C.text), placeholder = if (fsel != null) "Note for set ${nums.getOrElse(a.sel) { a.sel + 1 }}${fsel.side?.name.orEmpty()}" else "Note", align = Alignment.CenterStart,
            )
            if (fsel != null && isCardio(e.exId)) {
                var ev = if (fsel.done) fsel.v else (fsel.prev ?: fsel.v)
                if (!fsel.done) fs.forEach { f -> val t = fsel.inp[f.k]; if (hasText(t)) ev = ev.with(f.k, fromRaw(f, t)) }
                Text("≈ ${kcalOf(e.exId, ev, st.weightKg, st.heightCm)} kcal", style = ts(12, C.text2, tnum = true), maxLines = 1)
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            TapRow({ d { Logic.addSet(it, e.key) } }, Modifier.height(34.dp), R8, pressed = C.tint, gap = 5.dp) {
                Ph(R.drawable.ph_plus, 13.dp, C.accent2, Modifier.padding(start = 8.dp))
                Text("Set", Modifier.padding(end = 8.dp), style = ts(13, C.accent2, W5))
            }
            Spacer(Modifier.width(2.dp))
            TapRow({ d { Logic.removeSet(it, e.key) } }, Modifier.height(34.dp), R8, pressed = C.line2, gap = 5.dp) {
                Ph(R.drawable.ph_minus, 13.dp, C.muted, Modifier.padding(start = 8.dp))
                Text("Set", Modifier.padding(end = 8.dp), style = ts(13, C.muted, W5))
            }
            Spacer(Modifier.weight(1f))
            RestControl(e.rest, { d { Logic.activeRest(it, e.key, -15) } }, { d { Logic.activeRest(it, e.key, 15) } })
        }
    }
}

@Composable
private fun MenuChip(icon: Int, label: String, onClick: () -> Unit) {
    TapRow(onClick, Modifier.height(32.dp), R8, C.chip, C.tint, line(), gap = 6.dp) {
        Ph(icon, 14.dp, Color(0xFFE4E7F5), Modifier.padding(start = 10.dp))
        Text(label, Modifier.padding(end = 10.dp), style = ts(13, Color(0xFFE4E7F5)))
    }
}

@Composable
private fun androidx.compose.foundation.layout.BoxScope.Flash() {
    val p = remember { Animatable(0f) }
    LaunchedEffect(Unit) { p.animateTo(1f, tween(800, easing = CubicBezierEasing(0f, 0f, 0.58f, 1f))) }
    Box(
        Modifier.matchParentSize().graphicsLayer { alpha = 0.35f * (1 - p.value) }
            .background(Brush.horizontalGradient(listOf(C.accent, C.accent.copy(alpha = 0f))), R10)
    )
}

@Composable
private fun CheckButton(done: Boolean, justDone: Boolean, onClick: () -> Unit) {
    val bg by animateColorAsState(if (done) C.accent else C.accent.copy(alpha = 0f), tween(200), label = "cb")
    val fg by animateColorAsState(if (done) C.bg else C.dim, tween(200), label = "cf")
    Box(Modifier.width(40.dp).height(42.dp)) {
        Tap(onClick, Modifier.matchParentSize(), R8, bg, border = if (done) null else line(C.faint), label = if (done) "Undo set" else "Log set") {
            Ph(R.drawable.ph_check, 17.dp, fg, Modifier.pop(justDone))
        }
        if (justDone) {
            val p = remember { Animatable(0f) }
            LaunchedEffect(Unit) { p.animateTo(1f, tween(600, easing = CubicBezierEasing(0f, 0f, 0.58f, 1f))) }
            Box(
                Modifier.matchParentSize().graphicsLayer { val sc = 1f + 1.2f * p.value; scaleX = sc; scaleY = sc; alpha = 0.7f * (1 - p.value) }
                    .border(androidx.compose.foundation.BorderStroke(2.dp, C.accent), R8)
            )
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.BoxScope.RestCard(s: AppState, d: Dispatch) {
    val r = s.session.rest ?: return
    val t = rememberNow(100)
    val left = (r.end - t) / 1000.0
    val done = r.done
    val frac = (left / max(1, r.total)).coerceIn(0.0, 1.0).toFloat()
    val fracAnim by animateFloatAsState(if (done) 0f else frac, tween(1000, easing = LinearEasing), label = "rest")
    val slide = remember { Animatable(0f) }
    LaunchedEffect(Unit) { slide.animateTo(1f, tween(400, easing = CubicBezierEasing(0.2f, 0.9f, 0.3f, 1.1f))) }
    val pulsing = done || left <= 5.5
    val inf = rememberInfiniteTransition(label = "pulse")
    val pulse by inf.animateFloat(0f, 1f, infiniteRepeatable(tween(if (done) 350 else 500), RepeatMode.Reverse), label = "pp")
    val glow by animateFloatAsState(if (done) 1f else 0f, tween(400), label = "glow")
    val density = LocalDensity.current

    Column(
        Modifier.align(Alignment.BottomCenter).padding(start = 12.dp, end = 12.dp, bottom = bottomGap(28.dp))
            .graphicsLayer { translationY = (1 - slide.value) * size.height * 1.3f }
            .shadow(40.dp, R16, ambientColor = if (done) C.accent else Color.Black, spotColor = if (done) C.accent else Color.Black)
            .fillMaxWidth().clip(R16).background(C.card, R16).border(line(androidx.compose.ui.graphics.lerp(C.faint, C.accent, glow)), R16),
    ) {
        Column(Modifier.padding(start = 14.dp, end = 14.dp, top = 14.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            // On narrow phones the buttons get their own row so the countdown never gets squeezed.
            androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth()) {
                val wide = maxWidth >= 330.dp
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(52.dp), contentAlignment = Alignment.Center) {
                            Canvas(Modifier.matchParentSize()) {
                                val sw = with(density) { 3.dp.toPx() }
                                val rr = with(density) { 23.dp.toPx() }
                                val c = Offset(size.width / 2, size.height / 2)
                                drawCircle(C.line, rr, c, style = Stroke(sw))
                                rotate(-90f, c) {
                                    drawArc(C.accent, 0f, 360f * fracAnim, false, Offset(c.x - rr, c.y - rr), androidx.compose.ui.geometry.Size(rr * 2, rr * 2), style = Stroke(sw, cap = StrokeCap.Round))
                                }
                            }
                            Ph(if (done) R.drawable.ph_lightning_fill else R.drawable.ph_timer, 20.dp, C.accent2)
                        }
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                            Text(if (done) "REST OVER" else "REST", style = ts(11, C.accent2, W5, 0.08.em))
                            val sc = if (pulsing) 1f + 0.1f * pulse else 1f
                            FitText(
                                if (done) "Go" else mmss(left),
                                Modifier.graphicsLayer { transformOrigin = TransformOrigin(0f, 0.5f); scaleX = sc; scaleY = sc },
                                style = ts(28, if (pulsing) androidx.compose.ui.graphics.lerp(C.text, C.accent3, pulse) else C.text, W5, (-0.02).em, lineHeight = 30.8.sp, tnum = true),
                                minSize = 16f,
                            )
                        }
                        if (wide) RestButtons(d, Modifier)
                    }
                    if (!wide) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { RestButtons(d, Modifier.weight(1f)) }
                }
            }
            Text("Next: " + (Logic.nextUp(s.session.active) ?: "All sets logged"), style = ts(12, C.muted), maxLines = 1, ellipsis = true)
        }
        Box(Modifier.fillMaxWidth(if (done) 0f else fracAnim).height(2.dp).background(C.accent))
    }
}

/** −15s / +15s / Skip. [each] lets them share a row evenly on narrow screens. */
@Composable
private fun RestButtons(d: Dispatch, each: Modifier) {
    Tap({ d { Logic.restAdj(it, -15, now()) } }, each.widthIn(min = 52.dp).height(40.dp), R8, pressed = C.line2, border = line()) { Text("−15s", style = ts(13, C.text2, W5), maxLines = 1) }
    Tap({ d { Logic.restAdj(it, 15, now()) } }, each.widthIn(min = 52.dp).height(40.dp), R8, pressed = C.line2, border = line()) { Text("+15s", style = ts(13, C.text2, W5), maxLines = 1) }
    Tap({ d { Logic.restSkip(it) } }, each.height(40.dp), R8, pressed = C.accentA12, border = line(C.accent)) { Text("Skip", Modifier.padding(horizontal = 14.dp), style = ts(13, C.accent3, W5), maxLines = 1) }
}
