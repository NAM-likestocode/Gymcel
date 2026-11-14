package app.gymcel.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import app.gymcel.R
import app.gymcel.domain.AppState
import kotlinx.coroutines.delay

typealias Dispatch = ((AppState) -> AppState) -> Unit

fun now() = System.currentTimeMillis()

val EaseOut = CubicBezierEasing(0.2f, 0.8f, 0.2f, 1f)
val EasePop = CubicBezierEasing(0.3f, 1.6f, 0.5f, 1f)

/** Wall-clock that recomposes its readers every [periodMs]. */
@Composable
fun rememberNow(periodMs: Long = 250): Long {
    val t by produceState(now()) {
        while (true) {
            value = now()
            delay(periodMs - value % periodMs)
        }
    }
    return t
}

/** wt-rise: fade in while sliding up 14px. */
@Composable
fun Modifier.rise(delayMs: Int = 0, durationMs: Int = 500): Modifier {
    val p = remember { Animatable(0f) }
    LaunchedEffect(Unit) { p.animateTo(1f, tween(durationMs, delayMs, EaseOut)) }
    val dy = with(LocalDensity.current) { 14.dp.toPx() }
    return graphicsLayer { alpha = p.value; translationY = (1 - p.value) * dy }
}

/** wt-enter: fade in from 96% scale. */
@Composable
fun Modifier.enter(durationMs: Int = 350): Modifier {
    val p = remember { Animatable(0f) }
    LaunchedEffect(Unit) { p.animateTo(1f, tween(durationMs, easing = EaseOut)) }
    return graphicsLayer { alpha = p.value; val sc = 0.96f + 0.04f * p.value; scaleX = sc; scaleY = sc }
}

/** wt-pop: scale .3 → 1.3 → 1 when [key] becomes true. */
@Composable
fun Modifier.pop(active: Boolean, durationMs: Int = 400): Modifier {
    val p = remember { Animatable(if (active) 0f else 1f) }
    LaunchedEffect(active) {
        if (active) { p.snapTo(0f); p.animateTo(1f, tween(durationMs, easing = LinearEasing)) } else p.snapTo(1f)
    }
    return graphicsLayer {
        val t = p.value
        val (sc, a) = if (t < 0.6f) {
            val k = EasePop.transform(t / 0.6f)
            (0.3f + 1.0f * k) to (t / 0.6f).coerceIn(0f, 1f)
        } else {
            val k = (t - 0.6f) / 0.4f
            (1.3f - 0.3f * k) to 1f
        }
        scaleX = sc; scaleY = sc; alpha = a
    }
}

/** wt-ping: an expanding fading ring (infinite or once). */
@Composable
fun PingDot(color: Color, size: Dp) {
    val inf = rememberInfiniteTransition(label = "ping")
    val t by inf.animateFloat(0f, 1f, infiniteRepeatable(tween(1600, easing = CubicBezierEasing(0f, 0f, 0.58f, 1f)), RepeatMode.Restart), label = "p")
    Box(Modifier.size(size)) {
        Box(Modifier.matchParentSize().background(color, androidx.compose.foundation.shape.CircleShape))
        Box(
            Modifier.matchParentSize()
                .graphicsLayer { val sc = 1f + 1.2f * t; scaleX = sc; scaleY = sc; alpha = 0.7f * (1 - t) }
                .background(color, androidx.compose.foundation.shape.CircleShape)
        )
    }
}

fun Modifier.dashedBorder(color: Color, radius: Dp, width: Dp = 1.dp) = drawBehind {
    val w = width.toPx()
    drawRoundRect(
        color = color,
        topLeft = androidx.compose.ui.geometry.Offset(w / 2, w / 2),
        size = androidx.compose.ui.geometry.Size(size.width - w, size.height - w),
        cornerRadius = CornerRadius(radius.toPx()),
        style = Stroke(w, pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx()))),
    )
}

/** CSS `box-shadow: 0 1px 0 color` — a hairline under the element. */
fun Modifier.underline(color: Color = C.line2) = drawBehind {
    drawRect(color, topLeft = androidx.compose.ui.geometry.Offset(0f, size.height - 1.dp.toPx()), size = androidx.compose.ui.geometry.Size(size.width, 1.dp.toPx()))
}

fun Modifier.overline(color: Color = C.line2) = drawBehind {
    drawRect(color, size = androidx.compose.ui.geometry.Size(size.width, 1.dp.toPx()))
}

/** A text input styled by the caller; shows [placeholder] when empty. */
@Composable
fun Input(
    value: String,
    onChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    style: TextStyle,
    placeholder: String = "",
    placeholderColor: Color = C.faint,
    keyboard: KeyboardType = KeyboardType.Text,
    align: Alignment = Alignment.Center,
    onFocus: ((Boolean) -> Unit)? = null,
    singleLine: Boolean = true,
    decoration: @Composable BoxScope.(@Composable () -> Unit) -> Unit = { it() },
) {
    BasicTextField(
        value = value,
        onValueChange = onChange,
        modifier = if (onFocus != null) modifier.onFocusChanged { onFocus(it.isFocused) } else modifier,
        textStyle = style,
        singleLine = singleLine,
        cursorBrush = SolidColor(C.accent),
        keyboardOptions = KeyboardOptions(keyboardType = keyboard, imeAction = ImeAction.Done),
        decorationBox = { inner ->
            Box(contentAlignment = align) {
                if (value.isEmpty() && placeholder.isNotEmpty()) {
                    Text(placeholder, style = style.copy(color = placeholderColor), maxLines = 1, modifier = if (style.textAlign == TextAlign.Center) Modifier.fillMaxWidth() else Modifier)
                }
                decoration(inner)
            }
        },
    )
}

/** 52dp bar holding the hamburger button. */
@Composable
fun MenuBar(d: Dispatch) {
    Row(Modifier.fillMaxWidth().height(52.dp).padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Tap({ d { app.gymcel.domain.Logic.openDrawer(it, true) } }, Modifier.size(44.dp), pressed = C.tint, label = "Menu") {
            Ph(R.drawable.ph_list, 24.dp, C.text)
        }
    }
}

/** The big outlined primary button used in sticky bottom bars. */
@Composable
fun PrimaryButton(text: String, icon: Int?, onClick: () -> Unit, modifier: Modifier = Modifier) {
    TapRow(onClick, modifier.fillMaxWidth().height(50.dp), R8, C.primaryBg, C.tintPress, line(C.accent)) {
        if (icon != null) Ph(icon, 16.dp, C.accent4)
        Text(text, style = ts(15, C.accent4, W5))
    }
}

/** Sticky bottom area fading the list out behind it. */
@Composable
fun BoxScope.BottomBar(top: Dp = 28.dp, fadeStop: Float = 0.35f, content: @Composable () -> Unit) {
    Column(
        Modifier.align(Alignment.BottomCenter).fillMaxWidth()
            .background(Brush.verticalGradient(0f to C.bg.copy(alpha = 0f), fadeStop to C.bg))
            .padding(start = 20.dp, end = 20.dp, top = top, bottom = bottomGap()),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) { content() }
}

@Composable
fun H1(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier, style = ts(32, C.text, W5, (-0.015).em, lineHeight = 35.2.sp))
}

@Composable
fun EmptyNote(title: String, body: String, modifier: Modifier = Modifier) {
    Column(
        modifier.fillMaxWidth().dashedBorder(C.line, 14.dp).padding(horizontal = 20.dp, vertical = 28.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(title, style = ts(15, C.text, W5))
        Text(body, style = ts(13, C.muted))
    }
}

/** Keeps a toggled boolean for [ms] after [trigger] changes to a new non-zero value. */
@Composable
fun rememberRecent(trigger: Long, ms: Long): Boolean {
    var on by remember { mutableStateOf(false) }
    var seen by remember { mutableLongStateOf(trigger) }
    LaunchedEffect(trigger) {
        if (trigger != 0L && trigger != seen && now() - trigger < ms) {
            on = true
            delay(ms - (now() - trigger))
            on = false
        }
        seen = trigger
    }
    return on
}

