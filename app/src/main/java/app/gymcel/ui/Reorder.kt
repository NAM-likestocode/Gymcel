package app.gymcel.ui

import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * Hold-and-drag reordering. Long-press a [dragHandle], then pull: the item follows the finger and
 * swaps with a neighbour once it covers half of it. [keys] is the current order of the items that
 * can be moved; [onMove] puts the dragged item where the other one is.
 */
abstract class Reorder(private val onMove: (from: String, to: String) -> Unit) {
    var keys: List<String> = emptyList()
    var dragging by mutableStateOf<String?>(null)
        private set

    /** Where the dragged item sat when the drag began, and how far the finger has moved since. */
    private var startTop = 0f
    protected var distance by mutableFloatStateOf(0f)
    protected var fingerStart = 0f

    /** After a move, the layout lags a frame; don't move again until it has caught up. */
    private var waitFor: Pair<String, Int>? = null

    protected class Pos(val top: Float, val size: Int)

    protected abstract fun pos(key: String): Pos?

    fun offsetOf(key: String): Float {
        if (key != dragging) return 0f
        val p = pos(key) ?: return 0f
        return startTop + distance - p.top
    }

    fun start(key: String, fingerInWindow: Float) {
        val p = pos(key) ?: return
        dragging = key
        startTop = p.top
        distance = 0f
        fingerStart = fingerInWindow
        waitFor = null
    }

    fun drag(dy: Float) {
        distance += dy
        check()
    }

    fun end() {
        dragging = null
        distance = 0f
        waitFor = null
    }

    protected open fun beforeMove(fromIndex: Int, toIndex: Int) {}

    fun check() {
        val key = dragging ?: return
        val i = keys.indexOf(key)
        if (i < 0) return end()
        waitFor?.let { (k, idx) -> if (keys.indexOf(k) == idx) return else waitFor = null }
        val p = pos(key) ?: return
        val top = startTop + distance
        val bottom = top + p.size
        // Swap with the item below once our bottom edge passes its middle (and likewise above).
        keys.getOrNull(i + 1)?.let { nk ->
            val n = pos(nk) ?: return@let
            if (top > p.top && bottom > n.top + n.size / 2f) return move(key, i, nk, i + 1)
        }
        keys.getOrNull(i - 1)?.let { pk ->
            val n = pos(pk) ?: return@let
            if (top < p.top && top < n.top + n.size / 2f) return move(key, i, pk, i - 1)
        }
    }

    private fun move(key: String, from: Int, toKey: String, to: Int) {
        beforeMove(from, to)
        waitFor = key to from
        onMove(key, toKey)
    }

    /** For TalkBack: move one step without dragging. */
    fun step(key: String, dir: Int): Boolean {
        val i = keys.indexOf(key)
        val other = keys.getOrNull(i + dir) ?: return false
        if (i < 0) return false
        onMove(key, other)
        return true
    }
}

/** Reordering items of a LazyColumn, scrolling it when dragged towards an edge. */
class ListReorder(val list: LazyListState, private val scope: CoroutineScope, onMove: (String, String) -> Unit) : Reorder(onMove) {
    var containerTop = 0f

    override fun pos(key: String): Pos? =
        list.layoutInfo.visibleItemsInfo.firstOrNull { it.key == key }?.let { Pos(it.offset.toFloat(), it.size) }

    override fun beforeMove(fromIndex: Int, toIndex: Int) {
        // Moving the first visible item would drag the scroll position along with it; pin it.
        val first = list.firstVisibleItemIndex
        val off = list.firstVisibleItemScrollOffset
        val keyAtFirst = list.layoutInfo.visibleItemsInfo.firstOrNull()?.key
        if (keyAtFirst == keys.getOrNull(fromIndex) || keyAtFirst == keys.getOrNull(toIndex)) scope.launch { list.scrollToItem(first, off) }
    }

    /** Finger position relative to the top of the list. */
    fun finger() = fingerStart + distance - containerTop
}

/** Reordering rows of a plain Column (sets inside a card). */
class ColumnReorder(onMove: (String, String) -> Unit) : Reorder(onMove) {
    private val bounds = mutableStateMapOf<String, Pos>()

    override fun pos(key: String): Pos? = bounds[key]

    fun place(key: String, c: LayoutCoordinates) {
        val p = Pos(c.positionInParent().y, c.size.height)
        val old = bounds[key]
        if (old == null || old.top != p.top || old.size != p.size) bounds[key] = p
    }
}

@Composable
fun rememberListReorder(list: LazyListState, onMove: (String, String) -> Unit): ListReorder {
    val scope = rememberCoroutineScope()
    val move by rememberUpdatedState(onMove)
    val r = remember(list) { ListReorder(list, scope) { a, b -> move(a, b) } }
    val edge = with(LocalDensity.current) { 72.dp.toPx() }
    val maxStep = with(LocalDensity.current) { 14.dp.toPx() }
    LaunchedEffect(r.dragging) {
        if (r.dragging == null) return@LaunchedEffect
        while (r.dragging != null) {
            withFrameNanos { }
            val h = r.list.layoutInfo.viewportSize.height
            val f = r.finger()
            val step = when {
                f < edge -> -maxStep * ((edge - f) / edge).coerceIn(0f, 1f)
                f > h - edge -> maxStep * ((f - (h - edge)) / edge).coerceIn(0f, 1f)
                else -> 0f
            }
            if (step != 0f) {
                r.list.scrollBy(step)
                r.check()
            }
        }
    }
    return r
}

@Composable
fun rememberColumnReorder(onMove: (String, String) -> Unit): ColumnReorder {
    val move by rememberUpdatedState(onMove)
    return remember { ColumnReorder { a, b -> move(a, b) } }
}

/** Put on the LazyColumn a [ListReorder] works on. */
fun Modifier.reorderContainer(r: ListReorder) = onGloballyPositioned { r.containerTop = it.localToWindowY0() }

private fun LayoutCoordinates.localToWindowY0() = localToWindow(androidx.compose.ui.geometry.Offset.Zero).y

/** Put on each movable item: it follows the finger while dragged and floats above its neighbours. */
fun Modifier.reorderItem(r: Reorder, key: String, shape: androidx.compose.ui.graphics.Shape = R14): Modifier {
    val base = if (r is ColumnReorder) onPlaced { r.place(key, it) } else this
    return base.zIndex(if (r.dragging == key) 1f else 0f).graphicsLayer {
        val on = r.dragging == key
        translationY = r.offsetOf(key)
        val sc = if (on) 1.02f else 1f
        scaleX = sc
        scaleY = sc
        shadowElevation = if (on) 16.dp.toPx() else 0f
        this.shape = shape
        clip = false
    }
}

/** The part of an item you hold to drag it. Also offers move up / down to accessibility services. */
@Composable
fun Modifier.dragHandle(r: Reorder, key: String, what: String): Modifier {
    val haptic = LocalHapticFeedback.current
    val coords = remember { arrayOfNulls<LayoutCoordinates>(1) }
    return this
        .onGloballyPositioned { coords[0] = it }
        .semantics {
            customActions = listOf(
                CustomAccessibilityAction("Move $what up") { r.step(key, -1) },
                CustomAccessibilityAction("Move $what down") { r.step(key, 1) },
            )
        }
        .pointerInput(r, key) {
            detectDragGesturesAfterLongPress(
                onDragStart = { o ->
                    val y = coords[0]?.takeIf { it.isAttached }?.localToWindow(o)?.y ?: 0f
                    r.start(key, y)
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                },
                onDrag = { ch, d -> ch.consume(); r.drag(d.y) },
                onDragEnd = { r.end() },
                onDragCancel = { r.end() },
            )
        }
}
