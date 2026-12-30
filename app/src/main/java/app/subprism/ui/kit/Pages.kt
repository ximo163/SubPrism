package app.subprism.ui.kit

import androidx.compose.animation.core.animate
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollDispatcher
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 页面内的左右分页。[inner] 是页内自己要左右拖动的内容：手势开始时按方向（向右为正）问一次，
 * 返回非空就整个手势都归它，返回空则翻页，中途不换手。
 */
@Stable
class Pages(val pager: PagerState, private val scope: CoroutineScope, private val inner: (page: Int, dx: Float) -> ScrollableState?) {
    private val dispatcher = NestedScrollDispatcher()
    private var moving: Job? = null

    /** 当前位置，可以是两页之间的小数。 */
    val position: Float get() = pager.currentPage + pager.currentPageOffsetFraction

    /** 停在某一页上；相差一个像素以内不算途中。 */
    private val resting: Boolean get() = abs(pager.currentPageOffsetFraction) < 0.001f

    fun select(page: Int) = move { glideTo(page, 0f) }

    private fun move(block: suspend () -> Unit) {
        moving?.cancel()
        moving = scope.launch { block() }
    }

    private fun drag(dx: Float) {
        val rest = dx - dispatcher.dispatchPreScroll(Offset(dx, 0f), NestedScrollSource.UserInput).x
        val used = -pager.dispatchRawDelta(-rest)
        dispatcher.dispatchPostScroll(Offset(used, 0f), Offset(rest - used, 0f), NestedScrollSource.UserInput)
    }

    /** 带着松手时的速度滑到 [page]。 */
    private suspend fun glideTo(page: Int, velocity: Float) {
        withContext(FullSpeed) {
            pager.scroll {
                val size = pager.layoutInfo.run { pageSize + pageSpacing }.toFloat()
                var last = position * size
                animate(last, page * size, -velocity, Motion.smooth()) { value, _ ->
                    val to = value.coerceIn(0f, (pager.pageCount - 1) * size)
                    scrollBy(to - last)
                    last = to
                }
            }
        }
        if (pager.currentPageOffsetFraction != 0f) pager.scrollToPage(page) // 抹掉取整留下的一两个像素
    }

    /**
     * 不用分页组件自带的手势：列表还在惯性滑动时，手指一按下就会被纵向滚动独占，要等它停稳才能翻页。
     * 这里抢在列表之前看到触摸（Initial），手指移动超过阈值后按主方向决定归属：横向就接管，纵向原样放行。
     */
    internal val gestures: Modifier = Modifier.nestedScroll(object : NestedScrollConnection {}, dispatcher).pointerInput(this) {
        val fast = 300.dp.toPx()
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            moving?.cancel()
            val tracker = VelocityTracker().apply { addPointerInputChange(down) }
            var moved = Offset.Zero
            var owned = false
            var target: ScrollableState? = null
            while (true) {
                val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
                tracker.addPointerInputChange(change)
                if (!change.pressed) break
                val delta = change.positionChange()
                if (!owned) {
                    moved += delta
                    if (moved.getDistance() < viewConfiguration.touchSlop) continue
                    if (abs(moved.x) <= abs(moved.y)) break
                    owned = true
                    target = if (resting) inner(pager.currentPage, moved.x) else null
                }
                target?.dispatchRawDelta(delta.x) ?: drag(delta.x)
                change.consume()
            }
            val velocity = if (owned) tracker.calculateVelocity().x else 0f
            val content = target
            when {
                content != null -> move { content.scroll { with(Glide) { performFling(velocity) } } }
                owned -> move {
                    // 拉开了橡皮筋的，先由它回弹，剩下的速度才用来翻页
                    val left = velocity - dispatcher.dispatchPreFling(Velocity(velocity, 0f)).x
                    glideTo(landing(position, left, fast, pager.pageCount - 1), left)
                }
                // 翻页途中被按住又松开
                !resting -> move { glideTo(landing(position, 0f, fast, pager.pageCount - 1), 0f) }
            }
        }
    }
}

/** [inner] 只在首次组合时取用，里面只能引用 remember 过的对象。 */
@Composable
fun rememberPages(count: Int, inner: (page: Int, dx: Float) -> ScrollableState?): Pages {
    val pager = rememberPagerState { count }
    val scope = rememberCoroutineScope()
    return remember(pager) { Pages(pager, scope, inner) }
}

/** 松手后停在哪一页：甩得够快就去那个方向的下一页，否则去最近的一页。[velocity] 是手指的速度，向右为正。 */
internal fun landing(position: Float, velocity: Float, fast: Float, last: Int): Int = when {
    velocity <= -fast -> floor(position).toInt() + 1
    velocity >= fast -> ceil(position).toInt() - 1
    else -> position.roundToInt()
}.coerceIn(0, last)
