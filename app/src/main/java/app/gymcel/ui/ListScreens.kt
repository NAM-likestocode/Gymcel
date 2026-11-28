package app.gymcel.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import app.gymcel.R
import app.gymcel.domain.AppState
import app.gymcel.domain.Effort
import app.gymcel.domain.Logic
import app.gymcel.data.Backup
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import app.gymcel.domain.Side
import app.gymcel.domain.StartSource
import app.gymcel.domain.WeightUnit
import app.gymcel.domain.fmtDate
import app.gymcel.domain.fmtW
import app.gymcel.domain.kcalOf
import app.gymcel.domain.namesLine
import app.gymcel.domain.num
import app.gymcel.domain.rmrDay
import app.gymcel.domain.SetValues
import app.gymcel.domain.thousands
import app.gymcel.domain.unitLabel
import kotlin.math.floor
import kotlin.math.roundToInt

// ---------------- Routines ----------------

@Composable
fun RoutinesScreen(s: AppState, d: Dispatch) {
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            MenuBar(d)
            LazyColumn(
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 130.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item(key = "head") {
                    Column(Modifier.padding(bottom = 6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            H1("Routines", Modifier.weight(1f))
                            TapRow({ d { Logic.openImport(it) } }, Modifier.height(36.dp), R8, pressed = C.tintPress, border = line(C.accent), gap = 6.dp) {
                                Ph(R.drawable.ph_download_simple, 15.dp, C.accent3, Modifier.padding(start = 12.dp))
                                Text("Import", Modifier.padding(end = 12.dp), style = ts(13, C.accent3, W5))
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Routines with a ", style = ts(13, C.muted))
                            Ph(R.drawable.ph_star, 14.dp, C.muted)
                            Text(" are on your home screen.", style = ts(13, C.muted))
                        }
                    }
                }
                if (s.library.workouts.isEmpty()) item(key = "empty") { EmptyNote("No routines yet", "Create one, import one a friend sent you, or finish a workout and save it as a routine.") }
                items(s.library.workouts, key = { it.id }) { w ->
                    val isDef = w.id in s.library.starred
                    Column(
                        Modifier.fillMaxWidth().background(C.card, R14).border(line(), R14).padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Text(w.name, Modifier.weight(1f, fill = false), style = ts(18, C.text, W5, (-0.01).em), maxLines = 1, ellipsis = true)
                                }
                                Text("${w.exercises.size} exercises · ${w.exercises.sumOf { app.gymcel.domain.countSets(it.sets, { x -> x.side }) }} sets", style = ts(12, C.muted), maxLines = 1)
                            }
                            Text(w.namesLine(), style = ts(13, C.text3, lineHeight = 18.85.sp), maxLines = 2, ellipsis = true)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TapRow({ d { Logic.requestStart(it, StartSource.FromRoutine(w.id), now()) } }, Modifier.weight(1f).height(44.dp), R8, pressed = C.tintPress, border = line(C.accent), gap = 6.dp) {
                                Ph(R.drawable.ph_play_fill, 14.dp, C.accent3)
                                Text("Start", style = ts(14, C.accent3, W5))
                            }
                            Tap({ d { Logic.editRoutine(it, w.id) } }, Modifier.width(76.dp).height(44.dp), R8, pressed = C.line2, border = line()) {
                                Text("Edit", style = ts(14, C.text2, W5))
                            }
                            Tap({ d { Logic.openShare(it, w.id) } }, Modifier.size(44.dp), R8, pressed = C.line2, border = line(), label = "Share ${w.name}") {
                                Ph(R.drawable.ph_share_network, 18.dp, C.text2)
                            }
                            Tap(
                                { d { Logic.toggleStar(it, w.id) } }, Modifier.size(44.dp), R8, pressed = C.line2,
                                border = line(if (isDef) C.accentDeep else C.line), label = if (isDef) "On the home screen" else "Show on the home screen",
                            ) {
                                Ph(if (isDef) R.drawable.ph_star_fill else R.drawable.ph_star, 18.dp, if (isDef) C.accent2 else C.muted)
                            }
                        }
                    }
                }
                // The routine a new install comes with is only there to get going.
                if (s.library.workouts.singleOrNull()?.id == app.gymcel.domain.STARTER_ID) item(key = "starter") {
                    Text("Full Body is a simple routine to get you started. Make your own to fit how you train.", Modifier.padding(horizontal = 4.dp), style = ts(13, C.muted, lineHeight = 19.5.sp))
                }
            }
        }
        BottomBar { PrimaryButton("New routine", R.drawable.ph_plus, { d { Logic.newDraft(it) } }) }
    }
}

@Composable
fun Badge(text: String, bg: androidx.compose.ui.graphics.Color, fg: androidx.compose.ui.graphics.Color, edge: androidx.compose.ui.graphics.Color? = null) {
    val sh = RoundedCornerShape(4.dp)
    Text(
        text,
        Modifier.background(bg, sh).then(if (edge != null) Modifier.border(line(edge), sh) else Modifier).padding(horizontal = 6.dp, vertical = 2.dp),
        style = ts(10.5, fg, W5),
    )
}

// ---------------- History ----------------

@Composable
fun HistoryScreen(s: AppState, d: Dispatch) {
    val unit = unitLabel(s.library.settings.unit)
    val t = rememberNow(60_000)
    Column(Modifier.fillMaxSize()) {
        MenuBar(d)
        LazyColumn(contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 40.dp)) {
            item(key = "head") { H1("History", Modifier.padding(start = 8.dp, bottom = 10.dp)) }
            if (s.history.entries.isEmpty()) item(key = "empty") {
                EmptyNote("No workouts yet", "Finished workouts show up here.", Modifier.padding(horizontal = 8.dp))
            }
            val routineNames = s.library.workouts.map { it.name }.toSet()
            val zone = java.time.ZoneId.systemDefault()
            var month: java.time.YearMonth? = null
            s.history.entries.forEach { h ->
                val ym = java.time.YearMonth.from(java.time.Instant.ofEpochMilli(h.dateMs).atZone(zone))
                if (ym != month) {
                    month = ym
                    item(key = "m-$ym") {
                        Text(ym.format(MONTH_FMT).uppercase(), Modifier.padding(start = 8.dp, top = 14.dp, bottom = 2.dp), style = Eyebrow)
                    }
                }
                item(key = h.id) {
                TapRow(
                    { d { Logic.openHistDetail(it, h.id) } },
                    Modifier.fillMaxWidth().underline(), R8, pressed = C.card2, gap = 12.dp, horizontal = Arrangement.spacedBy(12.dp),
                ) {
                    Column(Modifier.weight(1f).padding(start = 8.dp, top = 14.dp, bottom = 14.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(h.name, Modifier.weight(1f, fill = false).alignByBaseline(), style = ts(16, C.text, W5), maxLines = 1, ellipsis = true)
                            Text(fmtDate(h.dateMs, t), Modifier.alignByBaseline(), style = ts(12, C.muted), maxLines = 1)
                        }
                        Text(histStats(h.durSec, h.sets, h.vol, h.kcal, unit), style = ts(13, C.text3, tnum = true))
                        // A routine's name already says what was done; one-off workouts list their exercises.
                        if (h.name !in routineNames) Text(h.namesLine(), style = ts(12, C.dim), maxLines = 1, ellipsis = true)
                    }
                    TapRow({ d { Logic.requestStart(it, StartSource.FromHistory(h.id), now()) } }, Modifier.height(36.dp), R8, pressed = C.accentA08, border = line(), gap = 6.dp) {
                        Ph(R.drawable.ph_arrow_counter_clockwise, 14.dp, C.accent3, Modifier.padding(start = 12.dp))
                        Text("Repeat", Modifier.padding(end = 12.dp), style = ts(13, C.accent3, W5))
                    }
                    Ph(R.drawable.ph_caret_right, 15.dp, C.dim, Modifier.padding(end = 8.dp))
                }
                }
            }
        }
    }
}

// ---------------- Settings ----------------

@Composable
fun ProfileScreen(s: AppState, d: Dispatch) {
    val st = s.library.settings
    val lb = st.unit == WeightUnit.LB
    val lbf = 2.20462
    Column(Modifier.fillMaxSize()) {
        MenuBar(d)
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = maxOf(40.dp, bottomGap())),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            H1("Settings")
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("EFFORT PER SET", style = Eyebrow)
                Segmented(listOf(Effort.OFF to "Off", Effort.RPE to "RPE", Effort.RIR to "RIR", Effort.BOTH to "Both"), st.effort) { e -> d { Logic.setEffort(it, e) } }
                Row(
                    Modifier.fillMaxWidth().background(C.card, R12).border(line(), R12).padding(horizontal = 14.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        when (st.effort) {
                            Effort.OFF -> "No effort column. Sets log weight and reps only."
                            Effort.RPE -> "Rate each set 5–10. 10 means you couldn’t do another rep."
                            Effort.RIR -> "Log how many more reps you had left in the tank."
                            Effort.BOTH -> "Type RPE. The matching reps in reserve show underneath (RIR = 10 − RPE)."
                        },
                        Modifier.weight(1f), style = ts(13, C.text3, lineHeight = 19.5.sp),
                    )
                    if (st.effort != Effort.OFF) {
                        Column(
                            Modifier.width(64.dp).height(42.dp).background(C.bg, R8).border(line(), R8),
                            verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(if (st.effort == Effort.RIR) "2" else "8", style = ts(16, C.text, W5, tnum = true))
                            if (st.effort == Effort.BOTH) Text("2 RIR", style = ts(9.5, C.muted, W5, 0.04.em))
                        }
                    }
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("UNITS", style = Eyebrow)
                Segmented(listOf(WeightUnit.KG to "kg", WeightUnit.LB to "lb"), st.unit) { u -> d { Logic.setUnit(it, u, now()) } }
                Text("Switching converts the weights in your routines and history.", style = ts(13, C.muted, lineHeight = 19.5.sp))
            }
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text("BODY", style = Eyebrow)
                Text("Used to estimate calories on cardio machines.", style = ts(13, C.muted, lineHeight = 19.5.sp))
            }
            Column(Modifier.padding(top = 0.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val wDisp = if (lb) fmtW((st.weightKg * lbf * 2).roundToInt() / 2.0) else fmtW(st.weightKg)
                val hIn = (st.heightCm / 2.54).roundToInt()
                val hDisp = if (lb) "${hIn / 12}′${hIn % 12}″" else st.heightCm.toString()
                BodyField(
                    "Weight", if (lb) "lb" else "kg", wDisp,
                    onText = { t -> val n = num(t); if (n >= 30 && n <= (if (lb) 660.0 else 300.0)) d { Logic.setWeightKg(it, if (lb) (n / lbf * 10).roundToInt() / 10.0 else n) } },
                    down = { d { Logic.setWeightKg(it, ((it.library.settings.weightKg - (if (lb) 0.5 / lbf else 0.5)) * 10).roundToInt() / 10.0) } },
                    up = { d { Logic.setWeightKg(it, ((it.library.settings.weightKg + (if (lb) 0.5 / lbf else 0.5)) * 10).roundToInt() / 10.0) } },
                )
                BodyField(
                    "Height", if (lb) "ft·in" else "cm", hDisp,
                    onText = { t ->
                        val cm = if (lb) Regex("(\\d+)\\D+(\\d+)").find(t)?.let { m -> ((m.groupValues[1].toInt() * 12 + m.groupValues[2].toInt()) * 2.54).roundToInt() }
                        else num(t).takeIf { it in 120.0..230.0 }?.roundToInt()
                        if (cm != null) d { Logic.setHeightCm(it, cm) }
                    },
                    down = { d { val h = it.library.settings.heightCm; Logic.setHeightCm(it, if (lb) (((h / 2.54).roundToInt() - 1) * 2.54).roundToInt() else h - 1) } },
                    up = { d { val h = it.library.settings.heightCm; Logic.setHeightCm(it, if (lb) (((h / 2.54).roundToInt() + 1) * 2.54).roundToInt() else h + 1) } },
                    keyboard = if (lb) KeyboardType.Text else KeyboardType.Decimal,
                )
            }
            Column {
                Text("WITH THESE NUMBERS", Modifier.padding(bottom = 6.dp), style = Eyebrow)
                val rows = listOf(
                    "Resting burn" to "≈ ${thousands(rmrDay(st.weightKg, st.heightCm))} kcal/day",
                    "30 min treadmill, 6:00/km" to "≈ ${kcalOf("treadmill", SetValues(min = 30.0, pace = 360.0, level = 1.0), st.weightKg, st.heightCm)} kcal",
                    "30 min seated bike, level 6" to "≈ ${kcalOf("seated", SetValues(min = 30.0, pace = 22.0, level = 6.0), st.weightKg, st.heightCm)} kcal",
                )
                rows.forEach { (k, v) ->
                    Row(Modifier.fillMaxWidth().underline().padding(vertical = 12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(k, style = ts(14, C.text2))
                        Text(v, style = ts(14, C.text, W5, tnum = true))
                    }
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("UNILATERAL EXERCISES", style = Eyebrow)
                Segmented(listOf(Side.L to "Left first", Side.R to "Right first"), st.firstSide) { sd -> d { Logic.setFirstSide(it, sd) } }
                Text("Order of the left and right sets on unilateral exercises.", style = ts(13, C.muted, lineHeight = 19.5.sp))
            }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("HOME SCREEN", style = Eyebrow)
                Text("With more than one starred routine, the home screen lists them.", style = ts(13, C.muted, lineHeight = 19.5.sp))
                ToggleRow("Next one on top", "The routine you haven’t done for the longest moves to the top.", st.homeNextFirst) { on -> d { Logic.setHomeNextFirst(it, on) } }
                ToggleRow("Show “Last”", "Marks the routine you did most recently.", st.homeShowLast) { on -> d { Logic.setHomeShowLast(it, on) } }
            }
            BackupSection(s, d)
            // Which build this is, for bug reports.
            val ctx = LocalContext.current
            val version = remember { runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull() }
            if (version != null) Text("Gymcel $version", Modifier.fillMaxWidth(), style = ts(12, C.dim).copy(textAlign = TextAlign.Center))
        }
    }
}

/** Saves everything to a file the user picks, and brings such a file back. */
@Composable
private fun BackupSection(s: AppState, d: Dispatch) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val text = Backup.encode(s, now())
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching { ctx.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(text.toByteArray(Charsets.UTF_8)) } }.isSuccess
            }
            d { Logic.toast(it, if (ok) "Backup saved" else "Couldn’t save the backup there.", now()) }
        }
    }
    val import = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val backup = withContext(Dispatchers.IO) {
                runCatching {
                    ctx.contentResolver.openInputStream(uri)!!.use { inp ->
                        val bytes = inp.readNBytes(Backup.MAX_BYTES + 1)
                        if (bytes.size > Backup.MAX_BYTES) null else Backup.decode(String(bytes, Charsets.UTF_8))
                    }
                }.getOrNull()
            }
            d { Logic.askRestoreBackup(it, backup, now()) }
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("BACKUP", style = Eyebrow)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SecondaryButton("Export", R.drawable.ph_share_network, Modifier.weight(1f)) {
                export.launch("gymcel-backup-${java.time.LocalDate.now()}.json")
            }
            SecondaryButton("Import", R.drawable.ph_download_simple, Modifier.weight(1f)) { import.launch(arrayOf("application/json", "text/*", "application/octet-stream")) }
        }
        Text("Export saves your routines, exercises, settings and history to a file. Import replaces everything here with such a file.", style = ts(13, C.muted, lineHeight = 19.5.sp))
    }
}

private val MONTH_FMT = java.time.format.DateTimeFormatter.ofPattern("MMMM yyyy", java.util.Locale.ENGLISH)

/** A setting that is on or off. */
@Composable
private fun ToggleRow(title: String, note: String, on: Boolean, set: (Boolean) -> Unit) {
    val track by animateColorAsState(if (on) C.track else C.line2, tween(200), label = "track")
    val knob by androidx.compose.animation.core.animateDpAsState(if (on) 21.dp else 3.dp, tween(200), label = "knob")
    TapRow(
        { set(!on) }, Modifier.fillMaxWidth(), R12, C.card, C.cardHover, line(), gap = 14.dp, horizontal = Arrangement.spacedBy(14.dp),
        label = "$title, ${if (on) "on" else "off"}",
    ) {
        Column(Modifier.weight(1f).padding(start = 16.dp, top = 12.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = ts(15, C.text, W5))
            Text(note, style = ts(12, C.muted, lineHeight = 17.4.sp))
        }
        Box(Modifier.padding(end = 16.dp).width(44.dp).height(26.dp).background(track, RoundedCornerShape(13.dp)).border(line(C.faint), RoundedCornerShape(13.dp))) {
            Box(Modifier.offset(x = knob, y = 3.dp).size(20.dp).background(C.text, androidx.compose.foundation.shape.CircleShape))
        }
    }
}

@Composable
fun <T> Segmented(opts: List<Pair<T, String>>, sel: T, pick: (T) -> Unit) {
    Row(
        Modifier.fillMaxWidth().background(C.field, R10).border(line(), R10).padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        opts.forEach { (id, label) ->
            val on = id == sel
            val bg by animateColorAsState(if (on) C.tint else C.field.copy(alpha = 0f), tween(200), label = "bg")
            val fg by animateColorAsState(if (on) C.accent4 else C.muted, tween(200), label = "fg")
            val sh = RoundedCornerShape(7.dp)
            Tap({ pick(id) }, Modifier.weight(1f).height(38.dp), sh, bg, border = if (on) line(C.accentDeep) else null) {
                Text(label, style = ts(14, fg, W5))
            }
        }
    }
}

/** Weight / height row: label, −, editable value, +. Typing only commits values in range. */
@Composable
private fun BodyField(label: String, unit: String, display: String, onText: (String) -> Unit, down: () -> Unit, up: () -> Unit, keyboard: KeyboardType = KeyboardType.Decimal) {
    var raw by remember { mutableStateOf<String?>(null) }
    Row(
        Modifier.fillMaxWidth().height(60.dp).background(C.card, R12).border(line(), R12).padding(start = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(label, style = ts(15, C.text, W5))
            Text(unit, style = ts(12, C.muted))
        }
        Tap({ raw = null; down() }, Modifier.width(44.dp).height(60.dp), pressed = C.tintPress, label = "Decrease $label") { Ph(R.drawable.ph_minus, 17.dp, C.text2) }
        var focused by remember { mutableStateOf(false) }
        Input(
            raw ?: display, { raw = it; onText(it) },
            Modifier.width(72.dp).height(40.dp).background(C.bg, R8).border(line(if (focused) C.accent else C.line), R8),
            style = ts(18, C.text, W5, tnum = true).copy(textAlign = TextAlign.Center),
            keyboard = keyboard,
            onFocus = { f -> focused = f; if (!f) raw = null },
        )
        Tap({ raw = null; up() }, Modifier.width(44.dp).height(60.dp), pressed = C.tintPress, label = "Increase $label") { Ph(R.drawable.ph_plus, 17.dp, C.text2) }
    }
}
