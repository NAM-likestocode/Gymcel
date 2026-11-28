package app.gymcel.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Velocity
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import app.gymcel.R
import app.gymcel.domain.AppState
import app.gymcel.domain.BUILTIN
import app.gymcel.domain.Logic
import app.gymcel.domain.MUSCLES
import app.gymcel.domain.Screen
import app.gymcel.domain.SheetMode
import app.gymcel.domain.StartSource
import app.gymcel.domain.namesLine

private val TopSheet = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)

@Composable
fun Scrim(color: Color, onClick: () -> Unit, alpha: Float = 1f) {
    Box(
        Modifier.fillMaxSize().graphicsLayer { this.alpha = alpha }.background(color)
            .clickable(remember { MutableInteractionSource() }, null, onClick = onClick)
    )
}

/** Bottom sheet chrome: scrim, slide-up panel, grab handle, title row with close button. */
/**
 * Bottom sheet chrome: scrim, slide-up panel, grab handle, title row. Pull it down (by the header, or from
 * the content once it's scrolled to the top) to close it. [closeButton] adds an explicit × as well.
 */
@Composable
fun Sheet(
    title: String,
    onClose: () -> Unit,
    fixedFraction: Float?,
    maxFraction: Float,
    closeButton: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    val h = LocalConfiguration.current.screenHeightDp.dp
    val p = remember { Animatable(0f) }
    LaunchedEffect(Unit) { p.animateTo(1f, tween(300, easing = EaseOut)) }
    val drag = remember { Animatable(0f) }
    var panelH by remember { mutableFloatStateOf(1f) }
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val closeAt = with(density) { 110.dp.toPx() }
    val flingAt = with(density) { 900.dp.toPx() }
    fun settle(velocity: Float) {
        scope.launch {
            if (drag.value > closeAt || (velocity > flingAt && drag.value > 0f)) {
                drag.animateTo(panelH, tween(200, easing = EaseOut))
                onClose()
            } else drag.animateTo(0f, tween(220, easing = EaseOut))
        }
    }
    fun pull(dy: Float) { scope.launch { drag.snapTo((drag.value + dy).coerceAtLeast(0f)) } }
    // Lets the scrolling content hand an overscroll at its top to the sheet, and take it back on the way up.
    val nested = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (available.y < 0 && drag.value > 0f) {
                    val used = maxOf(available.y, -drag.value)
                    pull(used)
                    return Offset(0f, used)
                }
                return Offset.Zero
            }
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (available.y > 0 && source == NestedScrollSource.UserInput) {
                    pull(available.y)
                    return Offset(0f, available.y)
                }
                return Offset.Zero
            }
            override suspend fun onPreFling(available: Velocity): Velocity {
                if (drag.value > 0f) {
                    settle(available.y)
                    return available
                }
                return Velocity.Zero
            }
        }
    }
    val headerDrag = rememberDraggableState { pull(it) }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
        Scrim(C.scrim, onClose, p.value * (1f - (drag.value / panelH).coerceIn(0f, 1f)))
        Column(
            Modifier.fillMaxWidth()
                .then(if (fixedFraction != null) Modifier.height(h * fixedFraction) else Modifier)
                .heightIn(max = h * maxFraction)
                .onSizeChanged { panelH = it.height.toFloat().coerceAtLeast(1f) }
                .graphicsLayer { translationY = (1 - p.value) * size.height + drag.value }
                .imePadding()
                .background(C.card2, TopSheet).border(line(), TopSheet)
                .clickable(remember { MutableInteractionSource() }, null) {}
                .nestedScroll(nested),
        ) {
            Column(Modifier.fillMaxWidth().draggable(headerDrag, Orientation.Vertical, onDragStopped = { v -> settle(v) })) {
                Box(Modifier.align(Alignment.CenterHorizontally).padding(top = 8.dp, bottom = 4.dp).width(36.dp).height(4.dp).background(C.faint, RoundedCornerShape(2.dp)))
                Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 10.dp).heightIn(min = 34.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(title, Modifier.weight(1f), style = ts(20, C.text, W5, (-0.01).em))
                    if (closeButton) Tap(onClose, Modifier.size(34.dp), CircleShape, C.line2, C.line, label = "Close") { Ph(R.drawable.ph_x, 15.dp, C.text2) }
                }
            }
            content()
        }
    }
}


@Composable
fun ChooserSheet(s: AppState, d: Dispatch) {
    Sheet("Start a workout", { d { it.copy(ui = it.ui.copy(chooser = false)) } }, null, 0.82f) {
        Column(
            Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(start = 12.dp, end = 12.dp, bottom = bottomGap()),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (s.library.workouts.isNotEmpty()) Column {
                Text("YOUR ROUTINES", Modifier.padding(start = 8.dp, end = 8.dp, top = 4.dp, bottom = 6.dp), style = Eyebrow)
                s.library.workouts.forEach { w -> ChooserRow(w.name, w.namesLine()) { d { Logic.requestStart(it, StartSource.FromRoutine(w.id), now()) } } }
            }
            Column {
                Text("PROGRAMS", Modifier.padding(start = 8.dp, end = 8.dp, top = 4.dp, bottom = 6.dp), style = Eyebrow)
                BUILTIN.forEach { w -> ChooserRow(w.name, w.namesLine()) { d { Logic.requestStart(it, StartSource.FromProgram(w.id), now()) } } }
            }
            TapRow(
                { d { Logic.requestStart(it, StartSource.Empty, now()) } },
                Modifier.padding(horizontal = 8.dp).fillMaxWidth().height(46.dp).dashedBorder(C.faint, 8.dp), R8, pressed = C.accentA08,
            ) {
                Ph(R.drawable.ph_plus, 15.dp, C.text2)
                Text("Empty workout", style = ts(14, C.text2, W5))
            }
        }
    }
}

@Composable
private fun ChooserRow(name: String, preview: String, onClick: () -> Unit) {
    TapRow(onClick, Modifier.fillMaxWidth(), R8, pressed = C.tint, gap = 12.dp, horizontal = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f).padding(start = 8.dp, top = 11.dp, bottom = 11.dp), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(name, style = ts(16, C.text, W5), maxLines = 1, ellipsis = true)
            Text(preview, style = ts(12, C.muted), maxLines = 1, ellipsis = true)
        }
        Ph(R.drawable.ph_play_fill, 15.dp, C.accent2, Modifier.padding(end = 8.dp))
    }
}

@Composable
fun LibrarySheet(s: AppState, d: Dispatch) {
    val sh = s.ui.sheet ?: return
    val taken = Logic.sheetTaken(s)
    val items = remember(s.ui.q, s.ui.muscle, s.library.custom, s.history, taken) { Logic.sheetItems(s) }
    Sheet(if (sh.mode == SheetMode.SWAP) "Swap exercise" else "Add exercise", { d { Logic.closeSheet(it) } }, 0.8f, 0.8f) {
        Column(Modifier.padding(start = 20.dp, end = 20.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                SearchBox(s.ui.q, "Search exercises", Modifier.weight(1f)) { q -> d { Logic.setQuery(it, q) } }
                // The big plus: make your own exercise right here.
                Tap(
                    { d { Logic.openExForm(it, sh.mode, it.ui.q) } }, Modifier.size(42.dp), R8, C.tint, C.tintPress, line(C.accent),
                    label = "Create exercise",
                ) { Ph(R.drawable.ph_plus, 22.dp, C.accent4) }
            }
            MuscleChips(s.ui.muscle) { m -> d { Logic.setMuscle(it, m) } }
        }
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = bottomGap(30.dp))) {
            if (s.ui.q.isNotBlank() && !Logic.nameTaken(s, s.ui.q)) item(key = "create") {
                CreateRow(s.ui.q.trim()) { d { Logic.openExForm(it, sh.mode, it.ui.q) } }
            }
            items(items, key = { it.id }) { l ->
                ExerciseRow(l, R.drawable.ph_plus, note = if (l.id in taken) "Added" else null) { d { Logic.pickFromSheet(it, l.id) } }
            }
            if (items.isEmpty()) item {
                Text(if (s.ui.muscle == "Mine") "You haven’t made any exercises yet. Tap + to create one." else "No exercises match.", Modifier.padding(horizontal = 8.dp, vertical = 20.dp), style = ts(13, C.muted))
            }
        }
    }
}

@Composable
fun ConfirmDialog(s: AppState, d: Dispatch) {
    val cf = s.ui.confirm ?: return
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Scrim(C.scrimStrong, { d { Logic.confirmCancel(it) } })
        Column(
            Modifier.padding(horizontal = 24.dp).enter(250)
                .shadow(40.dp, R16, ambientColor = Color.Black, spotColor = Color.Black)
                .fillMaxWidth().background(C.card, R16).border(line(C.muted), R16).padding(20.dp)
                .clickable(remember { MutableInteractionSource() }, null) {},
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(cf.title, style = ts(19, C.text, W5, (-0.01).em))
                Text(cf.body, style = ts(14, C.text3, lineHeight = 21.sp))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Tap({ d { Logic.confirmAlt(it, now()) } }, Modifier.weight(1f).height(46.dp), R8, pressed = C.line2, border = line()) { Text(cf.alt ?: "Cancel", style = ts(15, C.text2, W5)) }
                Tap({ d { Logic.confirmOk(it, now()) } }, Modifier.weight(1f).height(46.dp), R8, C.tint, C.tintPress, line(C.accent)) { Text(cf.ok, style = ts(15, C.accent4, W5)) }
            }
        }
    }
}

@Composable
fun Drawer(s: AppState, d: Dispatch) {
    val open = s.ui.drawer
    val p by animateFloatAsState(if (open) 1f else 0f, tween(280, easing = EaseOut), label = "drawer")
    if (p == 0f && !open) return
    val scr = s.session.screen
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    Box(Modifier.fillMaxSize()) {
        Scrim(C.scrim, { d { Logic.openDrawer(it, false) } }, p)
        Column(
            Modifier.fillMaxHeight().width(290.dp)
                .graphicsLayer { translationX = -(1 - p) * size.width * 1.05f }
                .shadow(50.dp, androidx.compose.ui.graphics.RectangleShape, ambientColor = Color.Black, spotColor = Color.Black)
                .background(C.drawer)
                .clickable(remember { MutableInteractionSource() }, null) {}
                .padding(start = 12.dp, end = 12.dp, top = top + 12.dp, bottom = bottomGap()),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp, bottom = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("MENU", Modifier.weight(1f), style = Eyebrow)
                Tap({ d { Logic.openDrawer(it, false) } }, Modifier.size(40.dp), R8, pressed = C.line2, label = "Close menu") { Ph(R.drawable.ph_x, 18.dp, C.text2) }
            }
            listOf(
                Triple(Screen.HOME, "Workout?", R.drawable.ph_play_circle),
                Triple(Screen.ROUTINES, "Routines", R.drawable.ph_barbell),
                Triple(Screen.EXERCISES, "Exercises", R.drawable.ph_list_bullets),
                Triple(Screen.HISTORY, "History", R.drawable.ph_clock_counter_clockwise),
                Triple(Screen.PROFILE, "Settings", R.drawable.ph_gear_six),
            ).forEach { (id, label, icon) ->
                val on = scr == id
                TapRow(
                    { d { Logic.go(it, id) } }, Modifier.fillMaxWidth().height(48.dp), R8, if (on) C.tint else Color.Transparent, C.line2,
                    gap = 12.dp, horizontal = Arrangement.spacedBy(12.dp, Alignment.Start), contentAlignment = Alignment.CenterStart,
                ) {
                    Spacer(Modifier.width(0.dp))
                    Ph(icon, 20.dp, if (on) C.accent2 else C.muted)
                    Text(label, style = ts(16, if (on) C.accent4 else C.text2, W5))
                }
            }
            Box(Modifier.padding(horizontal = 12.dp, vertical = 10.dp).fillMaxWidth().height(1.dp).background(Brush.horizontalGradient(listOf(C.line, Color.Transparent))))
            TapRow(
                { d { Logic.newDraft(it) } }, Modifier.fillMaxWidth().height(48.dp), R8, pressed = C.tint,
                gap = 12.dp, horizontal = Arrangement.spacedBy(12.dp, Alignment.Start), contentAlignment = Alignment.CenterStart,
            ) {
                Spacer(Modifier.width(0.dp))
                Ph(R.drawable.ph_plus, 20.dp, C.accent3)
                Text("New routine", style = ts(16, C.accent3, W5))
            }
        }
    }
}
