package app.gymcel.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import app.gymcel.domain.AppState
import app.gymcel.domain.Logic
import app.gymcel.domain.Progress
import app.gymcel.R
import app.gymcel.domain.Logic.fieldsOf
import app.gymcel.domain.Screen
import app.gymcel.domain.WeightUnit
import app.gymcel.domain.byId
import app.gymcel.domain.fmtF
import app.gymcel.domain.fmtW
import app.gymcel.domain.hms
import app.gymcel.domain.isCardio
import app.gymcel.domain.kcalOf
import app.gymcel.domain.thousands
import app.gymcel.domain.unitLabel
import app.gymcel.domain.Side
import app.gymcel.domain.FieldKey
import app.gymcel.domain.sideOrder
import app.gymcel.domain.countSets
import kotlinx.coroutines.delay
import kotlin.math.roundToInt
import kotlin.math.roundToLong

private val CountEase = CubicBezierEasing(0.33f, 1f, 0.68f, 1f) // 1 - (1-t)^3

@Composable
fun SummaryScreen(s: AppState, d: Dispatch) {
    val a = s.session.active ?: return
    val st = Logic.stats(s, a)
    val settings = s.library.settings
    val unit = unitLabel(settings.unit)
    val end = s.session.endedAt ?: now()
    val t0 = s.ui.sumT0
    val p = remember { Animatable(if (t0 == null || now() - t0 > 1400) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (p.value < 1f) {
            delay(250)
            p.animateTo(1f, tween(1100, easing = CountEase))
        }
    }
    val k = p.value
    val dur = Logic.durationSec(a, end).toDouble()
    // Finishing without a single set logged saves nothing.
    val nothing = st.sets == 0 && a.histId == null

    Box(Modifier.fillMaxSize()) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, top = 22.dp, bottom = 130.dp),
            verticalArrangement = Arrangement.spacedBy(22.dp),
        ) {
            Column(Modifier.rise(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(if (nothing) "WORKOUT DISCARDED" else "WORKOUT COMPLETE", style = ts(11, if (nothing) C.muted else C.accent2, W5, 0.08.em))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    H1(a.name, Modifier.weight(1f))
                    ContinueButton { d { Logic.continueWorkout(it) } }
                }
            }
            if (nothing) Text("Nothing was logged, so this workout isn’t saved. Tap Continue to go back to it.", Modifier.rise(200), style = ts(14, C.text3, lineHeight = 21.sp))
            else SummaryStats(dur * k, (st.sets * k).roundToInt(), st.vol, k, st.kcal, Progress.lastVolume(s, a), unit)
            val progress = remember(s.history, a) { a.exercises.map { it.exId }.distinct().associateWith { Progress.of(s, it, a) } }
            val ups = progress.values.mapNotNull(Progress::delta).count { deltaText(it, unit).second == 1 }
            // Only what was done (or skipped on purpose) is listed; the rest is one line.
            val untouched = a.exercises.count { e -> !e.skipped && e.sets.none { it.done } }
            if (!nothing) Column(Modifier.rise(380)) {
                Row(Modifier.padding(bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("EXERCISES", Modifier.weight(1f), style = Eyebrow)
                    if (ups > 0) Text("$ups up from last time", style = ts(11, C.accent2, W5, 0.02.em))
                }
                a.exercises.forEachIndexed { i, e ->
                    val nm = byId(e.exId).name
                    val ds = e.sets.filter { it.done }
                    if (ds.isEmpty() && !e.skipped) return@forEachIndexed
                    val pr = progress[e.exId]
                    // Today's change since last time goes right next to the number that changed.
                    val mk = pr?.let { p -> Progress.mark(p, e.sets.map { it.v }, e.sets.map { it.done }) }
                    fun diffAt(x: app.gymcel.domain.ActiveSet, k: FieldKey) = mk?.takeIf { it.field == k && e.sets.getOrNull(it.setIndex) === x }?.diff
                    val lineText = when {
                        e.skipped || ds.isEmpty() -> AnnotatedString(if (e.skipped) "Skipped" else "Not logged")
                        isCardio(e.exId) -> {
                            val fsd = s.fieldsOf(e.exId)
                            buildAnnotatedString {
                                append("${fmtW(ds.sumOf { it.v.min ?: 0.0 })} min")
                                appendDiff(mk?.takeIf { it.field == FieldKey.MIN }?.diff)
                                append(" · ${fmtF(fsd[1], ds[0].v.pace)} ${fsd[1].h} · ≈ ${ds.sumOf { kcalOf(e.exId, it.v, settings.weightKg, settings.heightCm) }} kcal")
                            }
                        }
                        e.uni -> {
                            // Best set of each side, since left and right can differ.
                            val tops = settings.sideOrder().mapNotNull { sd -> ds.filter { it.side == sd }.maxWithOrNull(bestSet)?.let { sd to it } }
                            val marked = tops.firstOrNull { (_, t) -> mk != null && e.sets.getOrNull(mk.setIndex)?.let { b -> b.v.weight == t.v.weight && b.v.reps == t.v.reps } == true }?.second
                            buildAnnotatedString {
                                append(countSets(ds, { it.side }).let { n -> "$n ${if (n == 1) "set" else "sets"}" })
                                tops.forEach { (sd, t) ->
                                    append(" · ${sd.name} ")
                                    val m = if (t === marked) e.sets.getOrNull(mk!!.setIndex) else null
                                    append(prevText(s, t.v.weight, t.v.reps, t.v.rpe, m?.let { diffAt(it, FieldKey.WEIGHT) }, m?.let { diffAt(it, FieldKey.REPS) }))
                                }
                            }
                        }
                        else -> {
                            val top = ds.maxWith(bestSet)
                            val m = mk?.let { e.sets.getOrNull(it.setIndex) }?.takeIf { it.v.weight == top.v.weight && it.v.reps == top.v.reps }
                            buildAnnotatedString {
                                append("${ds.size} ${if (ds.size == 1) "set" else "sets"} · top ")
                                append(prevText(s, top.v.weight, top.v.reps, top.v.rpe, m?.let { diffAt(it, FieldKey.WEIGHT) }, m?.let { diffAt(it, FieldKey.REPS) }))
                            }
                        }
                    }
                    val logged = !e.skipped && ds.isNotEmpty()
                    val tappable = pr != null && pr.points.isNotEmpty()
                    TapRow(
                        { if (tappable) d { Logic.openExStats(it, e.exId) } }, Modifier.rise(450 + i * 80, 450).fillMaxWidth().underline(),
                        RoundedCornerShape(0.dp), pressed = if (tappable) C.card2 else null, gap = 10.dp, horizontal = Arrangement.spacedBy(10.dp),
                        label = if (tappable) "$nm progress" else null,
                    ) {
                        Column(Modifier.weight(1f).padding(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(nm, style = ts(15, C.text, W5), maxLines = 1, ellipsis = true)
                            Text(lineText, style = ts(13, C.muted, tnum = true))
                        }
                        if (logged && pr != null && pr.currentPoint != null) Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Sparkline(pr.points.takeLast(8).map { pr.value(it) })
                            FirstTimeTag(Progress.delta(pr))
                        }
                        if (tappable) Ph(R.drawable.ph_caret_right, 14.dp, C.faint)
                    }
                }
                if (untouched > 0) Text("$untouched ${if (untouched == 1) "exercise" else "exercises"} not done", Modifier.padding(top = 12.dp), style = ts(13, C.dim))
            }
            if (st.kcal > 0) {
                val lb = settings.unit == WeightUnit.LB
                val hIn = (settings.heightCm / 2.54).roundToInt()
                val bw = (if (lb) fmtW((settings.weightKg * 2.20462 * 2).roundToInt() / 2.0) + " lb" else fmtW(settings.weightKg) + " kg") +
                    ", " + (if (lb) "${hIn / 12}′${hIn % 12}″" else "${settings.heightCm} cm")
                Text(
                    buildAnnotatedString {
                        append("Calories are estimated from machine, duration, pace and incline/resistance for $bw. ")
                        withLink(LinkAnnotation.Clickable("edit", TextLinkStyles(SpanStyle(color = C.accent2, textDecoration = TextDecoration.Underline))) { d { Logic.go(it, Screen.PROFILE) } }) {
                            append("Edit")
                        }
                    },
                    Modifier.offset(y = (-10).dp),
                    style = ts(12, C.dim, lineHeight = 18.sp),
                )
            }
        }
        BottomBar(top = 24.dp) {
            Tap({ d { Logic.pressDone(it, now()) } }, Modifier.fillMaxWidth().height(50.dp), R8, C.primaryBg, C.tintPress, line(C.accent)) {
                Text("Done", style = ts(15, C.accent4, W5))
            }
        }
        if (s.ui.exStats != null) ExStatsSheet(s, d)
    }
}

/** Volume as the headline (calories if there's no lifting), then duration and sets. Empty values are left out. */
@Composable
private fun SummaryStats(durSec: Double, sets: Int, vol: Long, k: Float, kcal: Int, lastVol: Long?, unit: String) {
    val small = buildList {
        add("Duration" to hms(durSec))
        add("Sets" to sets.toString())
        if (vol > 0 && kcal > 0) add("Calories" to "≈ ${(kcal * k).roundToInt()}")
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (vol > 0 || kcal > 0) {
            val isVol = vol > 0
            Column(
                Modifier.rise(100).fillMaxWidth().background(Brush.linearGradient(listOf(C.tint, C.card)), R14).border(line(C.accentDeep), R14)
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(if (isVol) "Total volume" else "Calories", style = ts(12, C.accent3))
                Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(if (isVol) thousands((vol * k).roundToLong()) else "≈ ${(kcal * k).roundToInt()}", Modifier.alignByBaseline(), style = ts(34, C.text, W5, (-0.015).em, tnum = true), maxLines = 1)
                    Text(if (isVol) unit else "kcal", Modifier.alignByBaseline(), style = ts(15, C.muted, W5))
                }
                if (isVol && lastVol != null) {
                    val diff = vol - lastVol
                    val txt = when {
                        diff > 0 -> "+${thousands(diff)} $unit more than last time"
                        diff < 0 -> "${thousands(-diff)} $unit less than last time"
                        else -> "Same as last time"
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (diff != 0L) Ph(if (diff > 0) R.drawable.ph_arrow_up else R.drawable.ph_arrow_down, 12.dp, if (diff > 0) C.accent2 else C.muted)
                        Text(txt, style = ts(13, if (diff > 0) C.accent2 else C.muted, W5, tnum = true))
                    }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            small.forEachIndexed { i, (label, value) ->
                Column(
                    Modifier.rise(170 + i * 70).weight(1f).background(C.card, R12).border(line(), R12).padding(horizontal = 14.dp, vertical = 11.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(label, style = ts(12, C.muted))
                    Text(value, style = ts(20, C.text, W5, tnum = true), maxLines = 1)
                }
            }
        }
    }
}

/** "60 × 8 @8", "BW × 8 · 2 RIR", … following the effort setting. */
fun prevText(s: AppState, weight: Double?, reps: Double?, rpe: Double?, weightDiff: Double? = null, repsDiff: Double? = null): AnnotatedString = buildAnnotatedString {
    val ef = s.library.settings.effort
    val w = weight ?: 0.0
    append(if (w != 0.0) fmtW(w) else "BW")
    appendDiff(weightDiff)
    append(" × " + fmtW(reps ?: 0.0))
    appendDiff(repsDiff)
    if (rpe == null || ef == app.gymcel.domain.Effort.OFF) return@buildAnnotatedString
    append(when (ef) {
        app.gymcel.domain.Effort.RIR -> " · ${fmtW(10 - rpe)} RIR"
        app.gymcel.domain.Effort.BOTH -> " @${fmtW(rpe)} (${fmtW(10 - rpe)} RIR)"
        else -> " @${fmtW(rpe)}"
    })
}

/** Heaviest set, then most reps at that weight — the same "best set" progress is measured on. */
val bestSet = compareBy<app.gymcel.domain.ActiveSet> { it.v.weight ?: 0.0 }.thenBy { it.v.reps ?: 0.0 }
