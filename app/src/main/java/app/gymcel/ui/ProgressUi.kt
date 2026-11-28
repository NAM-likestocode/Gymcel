package app.gymcel.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import app.gymcel.R
import app.gymcel.domain.AppState
import app.gymcel.domain.Delta
import app.gymcel.domain.ExPoint
import app.gymcel.domain.ExProgress
import app.gymcel.domain.Logic
import app.gymcel.domain.Metric
import app.gymcel.domain.Progress
import app.gymcel.domain.byId
import app.gymcel.domain.Screen
import app.gymcel.domain.sameDay
import app.gymcel.domain.fmtDate
import app.gymcel.domain.fmtW
import app.gymcel.domain.unitLabel
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow

private val SHORT_DATE = DateTimeFormatter.ofPattern("MMM d", Locale.ENGLISH)
private fun shortDate(ms: Long) = SHORT_DATE.format(Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()))

/** "55 kg", "12 reps", "20 min" — the headline value of a session. */
fun metricText(p: ExProgress, pt: ExPoint, unit: String): String = when (p.metric) {
    Metric.WEIGHT -> "${fmtW(pt.top)} $unit"
    Metric.REPS -> "${fmtW(pt.reps)} reps"
    Metric.MINUTES -> "${fmtW(pt.minutes)} min"
}

private fun metricUnit(m: Metric, unit: String) = when (m) { Metric.WEIGHT -> unit; Metric.REPS -> "reps"; Metric.MINUTES -> "min" }

/** "55 kg × 8" — the best set of a session. */
fun pointText(p: ExProgress, pt: ExPoint, unit: String): String = when (p.metric) {
    Metric.WEIGHT -> "${fmtW(pt.top)} $unit × ${fmtW(pt.reps)}"
    else -> metricText(p, pt, unit)
}

private fun signed(v: Double) = (if (v > 0) "+" else "−") + fmtW(abs(v))

/** Text and direction (1 up, 0 same, -1 down) of a change since last time. */
fun deltaText(dl: Delta, unit: String): Pair<String, Int> {
    fun reps(r: Double) = if (abs(r) == 1.0) "rep" else "reps"
    return when {
        dl.diff != 0.0 -> when (dl.metric) {
            Metric.WEIGHT -> "${signed(dl.diff)} $unit"
            Metric.REPS -> "${signed(dl.diff)} ${reps(dl.diff)}"
            Metric.MINUTES -> "${signed(dl.diff)} min"
        } to (if (dl.diff > 0) 1 else -1)
        dl.repsDiff != 0.0 -> "${signed(dl.repsDiff)} ${reps(dl.repsDiff)}" to (if (dl.repsDiff > 0) 1 else -1)
        else -> "Same as last" to 0
    }
}

/** " +1" / " −2.5" in the change colour, appended right after the number it belongs to. */
fun AnnotatedString.Builder.appendDiff(diff: Double?) {
    if (diff == null || diff == 0.0) return
    withStyle(SpanStyle(color = if (diff > 0) C.accent3 else C.muted, fontWeight = W5)) { append(" " + signed(diff)) }
}

/**
 * A right-aligned table number whose change since last time hangs beside it without moving it: after the
 * number, spilling into the gap before the next column, or before it ([diffBefore]) in the last column.
 */
@Composable
fun NumCell(text: String, diff: Double?, modifier: Modifier, style: TextStyle, diffBefore: Boolean = false) {
    Row(modifier, horizontalArrangement = Arrangement.End) {
        val show = diff != null && diff != 0.0
        val ds = style.copy(color = if ((diff ?: 0.0) > 0) C.accent3 else C.muted, fontSize = style.fontSize * 0.86f)
        if (show && diffBefore) Text(signed(diff) + " ", Modifier.alignByBaseline(), style = ds, maxLines = 1)
        Text(text, Modifier.alignByBaseline(), style = style, maxLines = 1)
        if (show && !diffBefore) Text(
            " " + signed(diff),
            // Takes no room, so the number stays under its column heading.
            Modifier.alignByBaseline().layout { m, c ->
                val pl = m.measure(c.copy(minWidth = 0, maxWidth = Constraints.Infinity))
                layout(0, pl.height) { pl.place(0, 0) }
            },
            style = ds, maxLines = 1,
        )
    }
}

/** "First time" where there's nothing to compare with; changes themselves sit next to the numbers. */
@Composable
fun FirstTimeTag(dl: Delta?, modifier: Modifier = Modifier) {
    if (dl == null) Text("First time", modifier, style = ts(12, C.dim, W5))
}

@Composable
fun DeltaChip(dl: Delta?, unit: String, modifier: Modifier = Modifier) {
    if (dl == null) {
        Text("First time", modifier, style = ts(12, C.dim, W5))
        return
    }
    val (txt, dir) = deltaText(dl, unit)
    val col = when (dir) { 1 -> C.accent3; -1 -> C.muted; else -> C.dim }
    Row(
        modifier.then(if (dir == 1) Modifier.background(C.tint, RoundedCornerShape(6.dp)) else Modifier)
            .padding(horizontal = if (dir == 1) 7.dp else 0.dp, vertical = 3.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        if (dir != 0) Ph(if (dir > 0) R.drawable.ph_arrow_up else R.drawable.ph_arrow_down, 11.dp, col)
        Text(txt, style = ts(12, col, W5, tnum = true), maxLines = 1)
    }
}

/** A tiny trend line for list rows; the last point is marked. */
@Composable
fun Sparkline(values: List<Double>, modifier: Modifier = Modifier) {
    if (values.size < 2) return
    Canvas(modifier.width(52.dp).height(20.dp)) {
        val lo = values.min()
        val hi = values.max()
        val span = (hi - lo).takeIf { it > 0 } ?: 1.0
        val pad = 3.dp.toPx()
        fun at(i: Int) = Offset(
            pad + (size.width - 2 * pad) * i / (values.size - 1),
            size.height - pad - ((values[i] - lo) / span).toFloat() * (size.height - 2 * pad) * (if (hi > lo) 1f else 0.5f),
        )
        val path = Path().apply { values.indices.forEach { i -> at(i).let { if (i == 0) moveTo(it.x, it.y) else lineTo(it.x, it.y) } } }
        drawPath(path, C.accent, style = Stroke(1.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawCircle(C.accent3, 2.5.dp.toPx(), at(values.size - 1))
    }
}

/** Rounds a value range to 3–4 tidy gridlines. */
private fun niceTicks(lo: Double, hi: Double): List<Double> {
    val raw = (hi - lo) / 3
    val mag = 10.0.pow(floor(log10(raw)))
    val step = listOf(1.0, 2.0, 2.5, 5.0, 10.0).map { it * mag }.first { it >= raw }
    val start = floor(lo / step) * step
    val end = ceil(hi / step) * step
    return generateSequence(start) { it + step }.takeWhile { it <= end + step / 2 }.toList()
}

/**
 * The progress line of one exercise. Points are spaced by date, so a long break looks like one.
 * Tap anywhere to read a session; the newest (or today's) is selected at first.
 */
@Composable
fun ProgressChart(p: ExProgress, unit: String, modifier: Modifier = Modifier) {
    val pts = p.points
    val vals = pts.map { p.value(it) }
    var sel by remember(p) { mutableIntStateOf(pts.indexOfLast { it.current }.takeIf { it >= 0 } ?: pts.lastIndex) }
    val anim = remember(p.exId) { Animatable(0f) }
    LaunchedEffect(p.exId) { anim.animateTo(1f, tween(900, 120, EaseOut)) }
    val measurer = rememberTextMeasurer()
    val label = ts(10.5, C.dim, tnum = true)

    val lo0 = vals.min()
    val hi0 = vals.max()
    val ticks = if (hi0 > lo0) niceTicks(lo0, hi0) else niceTicks((lo0 - 5).coerceAtLeast(0.0), lo0 + 5)
    val lo = ticks.first()
    val hi = ticks.last()
    val t0 = pts.first().dateMs
    val tSpan = (pts.last().dateMs - t0).toDouble()

    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        val cur = pts[sel.coerceIn(pts.indices)]
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(pointText(p, cur, unit), style = ts(15, C.text, W5, tnum = true))
            Text(fmtDate(cur.dateMs, now()) + if (cur.current) " · this workout" else "", style = ts(12, C.muted))
        }
        Canvas(
            Modifier.fillMaxWidth().height(180.dp).pointerInput(p) {
                detectTapGestures { o ->
                    val left = 34.dp.toPx()
                    val w = size.width - left - 8.dp.toPx()
                    sel = pts.indices.minBy { i -> abs(left + xFrac(pts, i, t0, tSpan) * w - o.x) }
                }
            },
        ) {
            val left = 34.dp.toPx()
            val right = size.width - 8.dp.toPx()
            val top = 8.dp.toPx()
            val bottom = size.height - 22.dp.toPx()
            fun y(v: Double) = bottom - ((v - lo) / (hi - lo)).toFloat() * (bottom - top)
            fun x(i: Int) = left + xFrac(pts, i, t0, tSpan) * (right - left)

            // Recessive grid with value labels.
            ticks.forEach { t ->
                val yy = y(t)
                drawLine(C.line2, Offset(left, yy), Offset(right, yy), 1.dp.toPx())
                val m = measurer.measure(fmtW(t), label)
                drawText(m, topLeft = Offset(left - 8.dp.toPx() - m.size.width, yy - m.size.height / 2))
            }
            // First and last date under the axis.
            val d0 = measurer.measure(shortDate(pts.first().dateMs), label)
            drawText(d0, topLeft = Offset(left, bottom + 7.dp.toPx()))
            if (pts.size > 1 && pts.last().dateMs != pts.first().dateMs) {
                val d1 = measurer.measure(if (sameDay(pts.last().dateMs, now())) "Today" else shortDate(pts.last().dateMs), label)
                drawText(d1, topLeft = Offset(right - d1.size.width, bottom + 7.dp.toPx()))
            }

            val line = Path()
            pts.indices.forEach { i -> if (i == 0) line.moveTo(x(i), y(vals[i])) else line.lineTo(x(i), y(vals[i])) }
            val area = Path().apply {
                addPath(line)
                lineTo(x(pts.lastIndex), bottom)
                lineTo(x(0), bottom)
                close()
            }
            clipRect(right = left + (right - left + 8.dp.toPx()) * anim.value) {
                drawPath(area, Brush.verticalGradient(listOf(C.accent.copy(alpha = 0.28f), C.accent.copy(alpha = 0f)), top, bottom))
                drawPath(line, C.accent2, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                // Crosshair on the selected session.
                val sx = x(sel.coerceIn(pts.indices))
                drawLine(C.line, Offset(sx, top), Offset(sx, bottom), 1.dp.toPx())
                pts.indices.forEach { i ->
                    val c = Offset(x(i), y(vals[i]))
                    val chosen = i == sel
                    val r = if (chosen) 5.dp.toPx() else 4.dp.toPx()
                    drawCircle(C.card2, r + 2.dp.toPx(), c) // surface ring
                    drawCircle(if (chosen || pts[i].current) C.accent3 else C.accent, r, c)
                }
            }
        }
    }
}

private fun xFrac(pts: List<ExPoint>, i: Int, t0: Long, tSpan: Double): Float = when {
    pts.size == 1 -> 0.5f
    tSpan <= 0 -> i.toFloat() / pts.lastIndex
    else -> ((pts[i].dateMs - t0) / tSpan).toFloat()
}

/** Bottom sheet with one exercise's history: chart, key numbers and recent sessions. */
@Composable
fun ExStatsSheet(s: AppState, d: Dispatch) {
    val exId = s.ui.exStats ?: return
    // On the summary the open workout is "this one"; in history it's the entry on screen.
    val inHistory = s.session.screen == Screen.HIST_DETAIL
    val p = remember(s.history, s.session.active, s.session.histId, exId, inHistory) {
        if (inHistory) Progress.of(s, exId, currentHistId = s.session.histId) else Progress.of(s, exId, s.session.active)
    }
    val unit = unitLabel(s.library.settings.unit)
    val t = now()
    Sheet(byId(exId).name, { d { Logic.closeExStats(it) } }, null, 0.9f, closeButton = false) {
        Column(
            Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, bottom = bottomGap()),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            if (p.points.isEmpty()) {
                EmptyNote("Nothing logged yet", "Finish a set of this exercise and its progress shows up here.")
                return@Column
            }
            val first = p.points.first()
            val last = p.currentPoint ?: p.points.last()
            val best = p.best
            val since = p.value(last) - p.value(first)
            val tiles = buildList {
                add(Triple("Best", when (p.metric) { Metric.WEIGHT -> "${fmtW(best)} $unit"; Metric.REPS -> "${fmtW(best)} reps"; Metric.MINUTES -> "${fmtW(best)} min" }, null))
                if (p.points.size > 1) add(Triple("Since ${shortDate(first.dateMs)}", (if (since == 0.0) "±0" else signed(since)) + " " + metricUnit(p.metric, unit), null))
                add(Triple("Sessions", p.points.size.toString(), null))
            }
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(if (p.currentPoint != null) fmtDate(last.dateMs, t).uppercase() else "LAST TIME", style = Eyebrow)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(pointText(p, last, unit), Modifier.weight(1f), style = ts(26, C.text, W5, (-0.01).em, tnum = true), maxLines = 1)
                    DeltaChip(Progress.delta(p), unit)
                }
            }
            if (p.points.size > 1) {
                Column(Modifier.fillMaxWidth().background(C.card, R14).border(line(C.line2), R14).padding(14.dp)) {
                    ProgressChart(p, unit)
                }
            } else {
                EmptyNote("Your first session", "Log this exercise again and you’ll see a line of how it’s going.")
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                tiles.forEach { (l, v, _) ->
                    Column(Modifier.weight(1f).background(C.card, R12).border(line(), R12).padding(horizontal = 12.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(l, style = ts(12, C.muted), maxLines = 1, ellipsis = true)
                        Text(v, style = ts(17, C.text, W5, tnum = true), maxLines = 1)
                    }
                }
            }
            Column {
                Text("SESSIONS", Modifier.padding(bottom = 4.dp), style = Eyebrow)
                val rows = p.points.withIndex().reversed().take(12)
                rows.forEach { (i, pt) ->
                    val prev = p.points.getOrNull(i - 1)
                    Row(Modifier.fillMaxWidth().underline().padding(vertical = 11.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(fmtDate(pt.dateMs, t), Modifier.weight(1f), style = ts(14, if (pt.current) C.accent3 else C.text2))
                        Text(pointText(p, pt, unit), style = ts(14, C.text, W5, tnum = true).copy(textAlign = TextAlign.End), maxLines = 1)
                        val dv = if (prev != null) p.value(pt) - p.value(prev) else 0.0
                        Text(
                            if (prev == null || dv == 0.0) "" else signed(dv),
                            Modifier.width(44.dp),
                            style = ts(12, if (dv > 0) C.accent2 else C.dim, W5, tnum = true).copy(textAlign = TextAlign.End), maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}
