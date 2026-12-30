package de.luma.calendar.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toOffset
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.zIndex
import kotlinx.coroutines.*

internal class DragSlot(val key: Any, val area: Rect)

@Stable internal class DragOrder(private val scope: CoroutineScope, private val linear: Boolean, private val step: Float, private val slots: () -> List<DragSlot>, private val view: () -> ClosedFloatingPointRange<Float>,
    private val scroll: suspend (Float) -> Float, private val hold: () -> Unit) {
    var key by mutableStateOf<Any?>(null); private set
    var travelled = false; private set
    var accepts: (Any, Any) -> Boolean = { _, _ -> true }
    var onMove: (Any, Any) -> Unit = { _, _ -> }
    var onDrop: () -> Unit = {}
    private var origin = Rect.Zero
    private var moved by mutableStateOf(Offset.Zero)
    private var waiting: Offset? = null
    private var blocked: Any? = null
    private var scroller: Job? = null
    private var changed = false
    private val current get() = origin.translate(moved)
    fun start(item: Any) {
        origin = slots().firstOrNull { it.key == item }?.area ?: return
        moved = Offset.Zero; waiting = null; blocked = null; travelled = false; changed = false; key = item
    }
    fun drag(amount: Offset) {
        if (key == null) return
        moved += if (linear) amount.copy(x = 0f) else amount
        if (moved.getDistance() > step) travelled = true
        if (linear) blocked = null
        settle()
        if (speed() != 0f && scroller?.isActive != true) scroller = scope.launch {
            while (key != null) {
                val amount = speed()
                if (amount == 0f || scroll(amount) == 0f) break
                settle(); withFrameNanos { }
            }
        }
    }
    fun stop() {
        if (key == null) return
        key = null; scroller?.cancel(); scroller = null
        if (changed) onDrop()
    }
    fun release(resting: () -> Unit) { val still = key != null && !travelled; stop(); if (still) resting() }
    fun shift(item: Any): Offset = if (item != key) Offset.Zero else slots().firstOrNull { it.key == item }?.let { current.topLeft - it.area.topLeft } ?: Offset.Zero
    private fun speed(): Float { val range = view(); return if (current.top < range.start + step) -step else if (current.bottom > range.endInclusive - step) step else 0f }
    private fun settle() {
        val item = key ?: return
        val all = slots(); val own = all.firstOrNull { it.key == item }?.area ?: return
        if (waiting == own.topLeft) return
        waiting = null
        val others = all.filter { it.key != item && accepts(item, it.key) }
        val target = if (linear) others.filter { it.area.top > own.top && current.bottom > it.area.center.y }.maxByOrNull { it.area.top } ?: others.filter { it.area.top < own.top && current.top < it.area.center.y }.minByOrNull { it.area.top }
        else others.firstOrNull { it.area.contains(current.center) }.also { if (it?.key != blocked) blocked = null }?.takeIf { it.key != blocked }
        if (target == null || target.key == blocked) return
        waiting = own.topLeft; blocked = target.key; changed = true
        hold(); onMove(item, target.key)
        scope.launch { repeat(2) { withFrameNanos { } }; settle() }
    }
}

@Composable internal fun rememberDragOrder(state: LazyListState): DragOrder {
    val scope = rememberCoroutineScope(); val step = with(LocalDensity.current) { 10.dp.toPx() }
    return remember(state) { DragOrder(scope, true, step, { state.layoutInfo.visibleItemsInfo.map { DragSlot(it.key, Rect(0f, it.offset.toFloat(), 1f, (it.offset + it.size).toFloat())) } },
        { 0f..state.layoutInfo.viewportEndOffset.toFloat() }, state::scrollBy, { state.requestScrollToItem(state.firstVisibleItemIndex, state.firstVisibleItemScrollOffset) }) }
}
@Composable internal fun rememberDragOrder(state: LazyStaggeredGridState): DragOrder {
    val scope = rememberCoroutineScope(); val step = with(LocalDensity.current) { 10.dp.toPx() }
    return remember(state) { DragOrder(scope, false, step, { state.layoutInfo.visibleItemsInfo.map { DragSlot(it.key, Rect(it.offset.toOffset(), it.size.toSize())) } },
        { 0f..state.layoutInfo.viewportEndOffset.toFloat() }, state::scrollBy, { state.requestScrollToItem(state.firstVisibleItemIndex, state.firstVisibleItemScrollOffset) }) }
}

internal fun DragOrder.glide(item: Any): FiniteAnimationSpec<IntOffset>? = if (key == item) null else spring(stiffness = Spring.StiffnessMediumLow, visibilityThreshold = IntOffset.VisibilityThreshold)

internal fun Modifier.dragged(order: DragOrder, key: Any): Modifier = zIndex(if (order.key == key) 1f else 0f).graphicsLayer {
    val shift = order.shift(key)
    translationX = shift.x; translationY = shift.y
    if (order.key == key) { scaleX = 1.02f; scaleY = 1.02f; alpha = .94f }
}

@Composable internal fun Modifier.dragOnHold(order: DragOrder, key: Any, enabled: Boolean = true, onHold: () -> Unit = {}): Modifier {
    val haptic = LocalHapticFeedback.current
    val held by rememberUpdatedState(onHold)
    return if (!enabled) this else pointerInput(order, key) {
        detectDragGesturesAfterLongPress({ haptic.performHapticFeedback(HapticFeedbackType.LongPress); order.start(key) }, { order.release(held) }, { order.release(held) }) { change, amount -> change.consume(); order.drag(amount) }
    }
}
@Composable internal fun Modifier.dragHandle(order: DragOrder, key: Any, enabled: Boolean = true): Modifier {
    val haptic = LocalHapticFeedback.current
    return if (!enabled) this else pointerInput(Unit) { awaitEachGesture { awaitFirstDown(requireUnconsumed = false).consume() } }.pointerInput(order, key) {
        detectDragGestures({ haptic.performHapticFeedback(HapticFeedbackType.LongPress); order.start(key) }, { order.stop() }, { order.stop() }) { change, amount -> change.consume(); order.drag(amount) }
    }
}
