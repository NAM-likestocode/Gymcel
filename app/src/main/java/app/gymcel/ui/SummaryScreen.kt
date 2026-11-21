package app.gymcel.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.animateColorAsState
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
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
    val dur = Logic.durationSec(a.start, end).toDouble()
    val changed = Logic.summaryChanged(s)

    Box(Modifier.fillMaxSize()) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, top = 22.dp, bottom = 130.dp),
            verticalArrangement = Arrangement.spacedBy(22.dp),
        ) {
            Column(Modifier.rise(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("WORKOUT COMPLETE", style = ts(11, C.accent2, W5, 0.08.em))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    H1(a.name, Modifier.weight(1f))
                    ContinueButton { d { Logic.continueWorkout(it) } }
                }
            }
            SummaryStats(dur * k, (st.sets * k).roundToInt(), st.vol, k, st.kcal, Progress.lastVolume(s, a), unit)
            val progress = remember(s.history, a) { a.exercises.map { it.exId }.distinct().associateWith { Progress.of(s, it, a) } }
            val ups = progress.values.mapNotNull(Progress::delta).count { deltaText(it, unit).second == 1 }
            Column(Modifier.rise(380)) {
                Row(Modifier.padding(bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("EXERCISES", Modifier.weight(1f), style = Eyebrow)
                    if (ups > 0) Text("$ups up from last time", style = ts(11, C.accent2, W5, 0.02.em))
                }
                a.exercises.forEachIndexed { i, e ->
                    val nm = byId(e.exId).name
                    val ds = e.sets.filter { it.done }
                    val lineText = when {
                        e.skipped || ds.isEmpty() -> if (e.skipped) "Skipped" else "Not logged"
                        isCardio(e.exId) -> {
                            val fsd = s.fieldsOf(e.exId)
                            "${fmtW(ds.sumOf { it.v.min ?: 0.0 })} min · ${fmtF(fsd[1], ds[0].v.pace)} ${fsd[1].h} · ≈ ${ds.sumOf { kcalOf(e.exId, it.v, settings.weightKg, settings.heightCm) }} kcal"
                        }
                        e.uni -> {
                            // Best set of each side, since left and right can differ.
                            val tops = listOf(Side.L, Side.R).mapNotNull { sd -> ds.filter { it.side == sd }.maxByOrNull { it.v.weight ?: 0.0 }?.let { sd to it } }
                            "${countSets(ds, { it.side })} sets · " + tops.joinToString(" · ") { (sd, t) -> "${sd.name} ${prevText(s, t.v.weight, t.v.reps, t.v.rpe)}" }
                        }
                        else -> {
                            val top = ds.maxBy { it.v.weight ?: 0.0 }
                            "${ds.size} sets · top ${prevText(s, top.v.weight, top.v.reps, top.v.rpe)}"
                        }
                    }
                    val pr = progress[e.exId]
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
                            DeltaChip(Progress.delta(pr), unit)
                        }
                        if (tappable) Ph(R.drawable.ph_caret_right, 14.dp, C.faint)
                    }
                }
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
            if (changed) {
                val on = s.session.saveBack
                val track by animateColorAsState(if (on) C.track else C.line2, tween(200), label = "track")
                val knob by animateDpAsState(if (on) 21.dp else 3.dp, tween(200), label = "knob")
                TapRow(
                    { d { Logic.toggleSaveBack(it) } }, Modifier.rise(550 + a.exercises.size * 80).fillMaxWidth(), R14, C.card2, null, line(C.tintPress), gap = 14.dp,
                    horizontal = Arrangement.spacedBy(14.dp),
                ) {
                    Column(Modifier.weight(1f).padding(start = 16.dp, top = 14.dp, bottom = 14.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(if (a.workoutId != null) "Update “${a.name}”" else "Save as a routine", style = ts(15, C.text, W5))
                        Text(
                            if (a.workoutId != null) "Use today’s exercises, sets, weights and rest times next time." else "Add this workout to your routines.",
                            style = ts(12, C.muted, lineHeight = 17.4.sp),
                        )
                    }
                    Box(Modifier.padding(end = 16.dp).width(44.dp).height(26.dp).background(track, RoundedCornerShape(13.dp)).border(line(C.faint), RoundedCornerShape(13.dp))) {
                        Box(Modifier.offset(x = knob, y = 3.dp).size(20.dp).background(C.text, CircleShape))
                    }
                }
            }
        }
        BottomBar(top = 24.dp) {
            Tap({ d { Logic.doneSummary(it, now()) } }, Modifier.fillMaxWidth().height(50.dp), R8, C.primaryBg, C.tintPress, line(C.accent)) {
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
fun prevText(s: AppState, weight: Double?, reps: Double?, rpe: Double?): String {
    val ef = s.library.settings.effort
    val w = weight ?: 0.0
    val base = (if (w != 0.0) fmtW(w) else "BW") + " × " + fmtW(reps ?: 0.0)
    if (rpe == null || ef == app.gymcel.domain.Effort.OFF) return base
    return base + when (ef) {
        app.gymcel.domain.Effort.RIR -> " · ${fmtW(10 - rpe)} RIR"
        app.gymcel.domain.Effort.BOTH -> " @${fmtW(rpe)} (${fmtW(10 - rpe)} RIR)"
        else -> " @${fmtW(rpe)}"
    }
}
