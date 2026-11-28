package app.gymcel.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import app.gymcel.R
import app.gymcel.domain.AppState
import app.gymcel.domain.Logic
import app.gymcel.domain.fmtDate
import app.gymcel.domain.hms
import app.gymcel.domain.sameDay
import app.gymcel.domain.thousands
import app.gymcel.domain.unitLabel
import kotlinx.coroutines.delay

private val LaunchEase = CubicBezierEasing(0.6f, 0f, 0.3f, 1f)
private val BurstEase = CubicBezierEasing(0.7f, 0f, 0.2f, 1f)

@Composable
fun HomeScreen(s: AppState, d: Dispatch) {
    val act = Logic.liveActive(s)
    val dw = Logic.defaultRoutine(s)
    // Several starred routines are listed to pick from; a single one just starts from the big word.
    val stars = remember(s.library, s.history) { Logic.homeRoutines(s) }
    val last = remember(s.library, s.history) { if (s.library.settings.homeShowLast) Logic.lastRoutine(s) else null }
    val launching = s.ui.launching
    val nowDay = rememberNow(60_000)
    val today = remember(s.history, nowDay) { s.history.entries.filter { sameDay(it.dateMs, nowDay) } }

    LaunchedEffect(launching) {
        if (launching) {
            delay(680)
            d { Logic.launchComplete(it, now()) }
        }
    }

    Box(
        Modifier.fillMaxSize().drawBehind {
            // radial-gradient(120% 60% at 0% 52%, rgba(145,132,217,.10), transparent 60%)
            val cy = size.height * 0.52f
            val ry = size.height * 0.6f
            val rx = size.width * 1.2f
            scale(rx / ry, 1f, Offset(0f, cy)) {
                drawCircle(Brush.radialGradient(0f to C.accent.copy(alpha = 0.10f), 0.6f to C.accent.copy(alpha = 0f), center = Offset(0f, cy), radius = ry), ry, Offset(0f, cy))
            }
        }
    ) {
        Column(Modifier.fillMaxSize()) {
            MenuBar(d)
            Tap(
                { d { Logic.pressWorkout(it) } },
                Modifier.weight(1f).fillMaxWidth(),
                shape = androidx.compose.ui.graphics.RectangleShape,
                contentAlignment = Alignment.CenterStart,
                label = if (act != null) "Resume workout" else "Start workout",
            ) {
                Column(Modifier.padding(start = 28.dp, end = 28.dp, bottom = 90.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
                    BigWord(if (act != null) "Resume" else "Workout", launching)
                    SweepLine()
                    if (act == null && stars.size > 1) Column(Modifier.offset(x = (-10).dp, y = (-8).dp)) {
                        stars.forEach { r ->
                            TapRow(
                                { d { Logic.pressRoutine(it, r.id) } }, Modifier.height(42.dp), R8, pressed = C.tint, gap = 10.dp,
                                horizontal = Arrangement.spacedBy(10.dp), label = "Start ${r.name}",
                            ) {
                                Text(r.name, Modifier.padding(start = 10.dp).weight(1f, fill = false), style = ts(16, if (r.id == dw?.id) C.text else C.text3, W5), maxLines = 1, ellipsis = true)
                                if (r.id == last?.id) Text("LAST", style = ts(10.5, C.accent2, W5, 0.08.em))
                                Spacer(Modifier.width(10.dp))
                            }
                        }
                    } else Text(act?.name ?: dw?.name ?: "Choose a workout", style = ts(14, C.muted, W5))
                    if (act == null && s.history.entries.isEmpty()) Text("Tap to start", style = ts(13, C.dim))
                }
            }
            if (act != null || today.isNotEmpty()) {
                Column(Modifier.padding(start = 20.dp, end = 20.dp, bottom = bottomGap()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("TODAY", Modifier.rise(), style = Eyebrow)
                    if (act != null) ResumeCard(s, d, Modifier.rise(50))
                    today.forEachIndexed { i, h ->
                        val unit = unitLabel(s.library.settings.unit)
                        Row(
                            Modifier.rise(100 + i * 60).fillMaxWidth().background(C.card2, R14).padding(horizontal = 14.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Ph(R.drawable.ph_check_circle_fill, 20.dp, C.accent)
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(h.name, style = ts(15, C.text, W5), maxLines = 1, ellipsis = true)
                                Text(histStats(h.durSec, h.sets, h.vol, h.kcal, unit), style = ts(12, C.muted, tnum = true))
                            }
                        }
                    }
                }
            }
        }
        if (launching) Burst()
    }
}

fun histStats(durSec: Long, sets: Int, vol: Long, kcal: Int, unit: String) =
    listOfNotNull(hms(durSec.toDouble()), "$sets sets", if (vol > 0) thousands(vol) + " " + unit else null, if (kcal > 0) "≈ $kcal kcal" else null).joinToString(" · ")

@Composable
private fun BigWord(word: String, launching: Boolean) {
    val rise = remember { Animatable(0f) }
    LaunchedEffect(Unit) { rise.animateTo(1f, tween(700, easing = EaseOut)) }
    val launch = remember { Animatable(0f) }
    LaunchedEffect(launching) { if (launching) launch.animateTo(1f, tween(700, easing = LinearEasing)) else launch.snapTo(0f) }
    val inf = rememberInfiniteTransition(label = "breathe")
    val glow by inf.animateFloat(0f, 1f, infiniteRepeatable(tween(1600, easing = CubicBezierEasing(0.42f, 0f, 0.58f, 1f)), RepeatMode.Reverse), label = "g")
    val dy = with(LocalDensity.current) { 14.dp.toPx() }
    val blur = with(LocalDensity.current) { 22.dp.toPx() }
    val style = ts(68, C.text, W5, (-0.035).em, lineHeight = 68.sp)
    Row(
        Modifier.graphicsLayer {
            transformOrigin = TransformOrigin(0f, 0.5f)
            val l = launch.value
            if (l > 0f) {
                // wt-launch: 0 → .96 at 30% → 1.08 + fade at 100%
                val e = LaunchEase.transform(l)
                val sc = if (e < 0.3f) 1f - 0.04f * (e / 0.3f) else 0.96f + 0.12f * ((e - 0.3f) / 0.7f)
                scaleX = sc; scaleY = sc
                alpha = if (e < 0.3f) 1f else 1f - (e - 0.3f) / 0.7f
            } else {
                alpha = rise.value
                translationY = (1 - rise.value) * dy
            }
        }
    ) {
        Text(word, style = style)
        Text("?", style = style.copy(color = C.accent, shadow = Shadow(C.accent.copy(alpha = 0.75f * glow), Offset.Zero, blur * glow + 0.01f)))
    }
}

@Composable
private fun SweepLine() {
    val p = remember { Animatable(0f) }
    LaunchedEffect(Unit) { p.animateTo(1f, tween(900, easing = EaseOut)) }
    Box(
        Modifier.fillMaxWidth().height(1.dp)
            .graphicsLayer { transformOrigin = TransformOrigin(0f, 0.5f); scaleX = p.value }
            .background(Brush.horizontalGradient(0f to C.accent, 0.4f to C.accent.copy(alpha = 0.35f), 1f to C.accent.copy(alpha = 0f)))
    )
}

@Composable
private fun ResumeCard(s: AppState, d: Dispatch, modifier: Modifier) {
    val a = s.session.active ?: return
    val t = rememberNow(500)
    val prog = a.exercises.filter { !it.skipped }.map { Logic.setProgress(it) }
    TapRow(
        { d { Logic.resume(it) } },
        modifier.fillMaxWidth(), R14, C.card, C.tint, line(C.accentDeep), gap = 12.dp,
        horizontal = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.padding(start = 14.dp)) { PingDot(C.accent, 10.dp) }
        Column(Modifier.weight(1f).padding(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(a.name, style = ts(15, C.text, W5), maxLines = 1, ellipsis = true)
            Text("In progress · ${hms((t - a.start) / 1000.0)} · ${prog.sumOf { it.first }} of ${prog.sumOf { it.second }} sets", style = ts(12, C.text3, tnum = true), maxLines = 1, ellipsis = true)
        }
        Text("Resume", Modifier.padding(end = 14.dp), style = ts(13, C.accent3, W5))
    }
}

@Composable
private fun Burst() {
    val p = remember { Animatable(0f) }
    LaunchedEffect(Unit) { p.animateTo(1f, tween(700, easing = BurstEase)) }
    val r0 = with(LocalDensity.current) { 950.dp.toPx() }
    val x0 = with(LocalDensity.current) { 60.dp.toPx() }
    Canvas(Modifier.fillMaxSize()) {
        val r = r0 * p.value
        if (r < 1f) return@Canvas
        val c = Offset(x0, size.height * 0.46f)
        drawCircle(Brush.radialGradient(0f to C.tint, 0.35f to C.bgTop, 0.6f to C.bg, 1f to C.bg, center = c, radius = r), r, c)
    }
}
