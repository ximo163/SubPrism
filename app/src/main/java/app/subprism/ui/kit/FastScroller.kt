package app.subprism.ui.kit

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.stopScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val thumbHeight = 56.dp
private val touchWidth = 40.dp

/**
 * 超长列表的快速滚动条：滑动时出现，停下片刻后淡出；按住滑块可直接拖到任意位置，旁边的气泡显示 [label]。
 * 不足十屏的列表不显示。隐藏时不接收触摸，不会挡住下面的内容。
 */
@Composable
fun BoxScope.FastScroller(list: LazyListState, top: Dp, bottom: Dp, label: (index: Int) -> String?) {
    val long by remember(list) {
        derivedStateOf { list.layoutInfo.run { visibleItemsInfo.isNotEmpty() && totalItemsCount > visibleItemsInfo.size * 10 } }
    }
    var dragging by remember(list) { mutableStateOf(false) }
    // 拖动时滑块以手指为准；由列表反推的位置只精确到条目，会抖
    var held by remember(list) { mutableFloatStateOf(0f) }
    var shown by remember(list) { mutableStateOf(false) }
    LaunchedEffect(list, long, dragging, list.isScrollInProgress) {
        shown = long // 内容刚出来时也露一下，让人知道可以拖
        if (dragging || list.isScrollInProgress) return@LaunchedEffect
        delay(1500)
        shown = false
    }
    val visibility by animateFloatAsState(if (shown) 1f else 0f, tween(if (shown) 120 else 350), label = "scroller")
    val grip by animateFloatAsState(if (dragging) 1f else 0f, Motion.smooth(), label = "grip")
    if (!long) return

    val scope = rememberCoroutineScope()
    val tick = rememberTick()
    BoxWithConstraints(Modifier.matchParentSize().padding(top = top + 4.dp, bottom = bottom + 8.dp)) {
        val range = constraints.maxHeight - with(LocalDensity.current) { thumbHeight.toPx() }
        if (range <= 0f) return@BoxWithConstraints
        fun y() = ((if (dragging) held else list.fraction()) * range).roundToInt()

        val touch = if (!shown) Modifier else Modifier.semantics { contentDescription = "快速滚动" }.systemGestureExclusion()
            .pointerInput(list, range) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    down.consume()
                    var y = list.fraction() * range
                    held = y / range
                    dragging = true
                    tick()
                    scope.launch { list.stopScroll() }
                    try {
                        while (true) {
                            val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) break
                            val dy = change.positionChange().y
                            change.consume()
                            if (dy == 0f) continue
                            y += dy // 不截断：手指拖过头再往回，滑块仍在手指下
                            held = (y / range).coerceIn(0f, 1f)
                            list.jumpTo(held)
                        }
                    } finally {
                        dragging = false
                    }
                }
            }
        Box(
            Modifier.align(Alignment.TopEnd).offset { IntOffset(0, y()) }.graphicsLayer { alpha = visibility }
                .then(touch).size(touchWidth, thumbHeight),
            Alignment.CenterEnd,
        ) {
            Box(
                Modifier.padding(end = 3.dp).size(5.dp + 4.dp * grip.coerceAtLeast(0f), thumbHeight - 8.dp)
                    .background(lerp(palette.gray, palette.accent, grip.coerceIn(0f, 1f)), CircleShape),
            )
        }
        if (dragging) Box(
            Modifier.align(Alignment.TopEnd).offset { IntOffset(-touchWidth.roundToPx(), y()) }.height(thumbHeight),
            Alignment.CenterEnd,
        ) { Bubble(list, label) }
    }
}

/** 单独一个函数，拖动时只有它随位置重组。 */
@Composable
private fun Bubble(list: LazyListState, label: (index: Int) -> String?) {
    val text = label(list.firstVisibleItemIndex) ?: return
    Box(Modifier.shadow(6.dp, CircleShape).background(palette.accent, CircleShape).padding(horizontal = 14.dp, vertical = 8.dp)) {
        Label(text, Modifier.widthIn(max = 230.dp), style = Type.sub, color = Color.White, maxLines = 1)
    }
}

/** 滚到底时排在最上面的条目序号，也就是可滚动的总行程（以条目计）。 */
private fun LazyListState.travel(): Int = layoutInfo.run { totalItemsCount - visibleItemsInfo.count { it.offset >= 0 } }.coerceAtLeast(1)

private fun LazyListState.firstSize(): Int = layoutInfo.visibleItemsInfo.firstOrNull { it.index == firstVisibleItemIndex }?.size ?: 0

/** 当前滚到了哪里，0 到 1。按条目序号算，不必量出每一条的高度。 */
private fun LazyListState.fraction(): Float {
    if (!canScrollForward) return 1f
    val size = firstSize()
    val part = if (size > 0) firstVisibleItemScrollOffset.toFloat() / size else 0f
    return ((firstVisibleItemIndex + part) / travel()).coerceIn(0f, 1f)
}

private fun LazyListState.jumpTo(fraction: Float) {
    if (fraction >= 1f) return requestScrollToItem(layoutInfo.totalItemsCount - 1)
    val at = fraction * travel()
    requestScrollToItem(at.toInt(), ((at - at.toInt()) * firstSize()).toInt())
}
