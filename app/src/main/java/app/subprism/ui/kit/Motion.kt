package app.subprism.ui.kit

import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.AnimationState
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateDecay
import androidx.compose.animation.core.calculateTargetValue
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.exponentialDecay
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.FlingBehavior
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.ScrollScope
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.abs
import kotlin.math.sign
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 全局动效参数。原则：跟手的用位移，松手的用弹簧，不用匀速或固定时长的硬切。 */
object Motion {
    /** 页面推入推出，iOS 的先快后慢曲线。 */
    val push = CubicBezierEasing(0.32f, 0.72f, 0f, 1f)

    /** 位置变化：略带回弹。 */
    fun <T> smooth(): FiniteAnimationSpec<T> = spring(dampingRatio = 0.82f, stiffness = 340f)

    /** 松手、选中：明显的回弹。 */
    fun <T> bouncy(): FiniteAnimationSpec<T> = spring(dampingRatio = 0.48f, stiffness = 520f)
}

/** 惯性和回弹是操作手感，不跟随系统的“动画时长缩放”，否则关掉系统动画的手机上会完全没有。 */
internal object FullSpeed : MotionDurationScale {
    override val scaleFactor = 1f
}

/**
 * 松手后的惯性，用 iOS 的衰减：速度每毫秒乘以 0.998，滑行距离约等于速度的一半。
 * 安卓默认曲线在低速时衰减极快，轻轻一划几乎立刻停下。
 */
object Glide : FlingBehavior {
    /** 低于 20 像素/秒就停：再慢已看不出移动，却会让下一次点击变成“停止滚动”。 */
    val decay = exponentialDecay<Float>(frictionMultiplier = 0.477f, absVelocityThreshold = 20f)

    override suspend fun ScrollScope.performFling(initialVelocity: Float): Float = withContext(FullSpeed) {
        var left = initialVelocity
        var last = 0f
        AnimationState(0f, initialVelocity).animateDecay(decay) {
            val delta = value - last
            val consumed = scrollBy(delta)
            last = value
            left = velocity
            // 滚到头了，剩下的速度交给橡皮筋回弹
            if (abs(delta - consumed) > 0.5f) cancelAnimation()
        }
        left
    }
}

/** 轻微的触感反馈，用于切换和选中。 */
@Composable
fun rememberTick(): () -> Unit {
    val view = LocalView.current
    return remember(view) { { view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK) } }
}

/** 按下状态。快速轻点时也至少保持一小会儿，否则动画来不及被看见。 */
@Composable
fun InteractionSource.collectPressed(): State<Boolean> {
    val pressed = remember { mutableStateOf(false) }
    LaunchedEffect(this) {
        var since = 0L
        interactions.collectLatest {
            when (it) {
                is PressInteraction.Press -> {
                    since = System.currentTimeMillis()
                    pressed.value = true
                }
                is PressInteraction.Release, is PressInteraction.Cancel -> {
                    delay((90 - (System.currentTimeMillis() - since)).coerceAtLeast(0))
                    pressed.value = false
                }
            }
        }
    }
    return pressed
}

/** 按下时缩小，松手时弹回来。 */
fun Modifier.pressScale(source: InteractionSource, to: Float): Modifier = composed {
    val pressed by source.collectPressed()
    val scale by animateFloatAsState(
        if (pressed) to else 1f, if (pressed) spring(stiffness = 1400f) else Motion.bouncy(), label = "press",
    )
    graphicsLayer { scaleX = scale; scaleY = scale }
}

/**
 * 橡皮筋：滚到尽头还能继续拉，越拉越紧，松手弹回；惯性撞到尽头也会轻弹一下。
 * 回弹途中按下就停住，接着跟手。用它的地方要关掉系统自带的拉伸效果。
 */
fun Modifier.rubberBand(orientation: Orientation): Modifier = composed {
    val limit = with(LocalDensity.current) { 260.dp.toPx() }
    val scope = rememberCoroutineScope()
    val band = remember(orientation, limit) { RubberBand(orientation == Orientation.Vertical, limit) }
    pointerInput(band) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            band.hold()
            do {
                val event = awaitPointerEvent(PointerEventPass.Final)
            } while (event.changes.any { it.pressed })
            // 拖动过的，松手后由 onPreFling 带着速度收尾；只是按住又松开的，在这里收尾
            if (!band.dragged) scope.launch { band.settle(0f) }
        }
    }.nestedScroll(band).graphicsLayer { if (band.vertical) translationY = band.offset else translationX = band.offset }
}

internal class RubberBand(val vertical: Boolean, private val limit: Float) : NestedScrollConnection {
    var offset by mutableFloatStateOf(0f)
        private set

    /** 这次按下之后有没有沿本方向拖动过。 */
    var dragged = false
        private set

    /** 每次触摸或开始新的回弹都加一，旧的回弹发现编号变了就让位。 */
    private var turn = 0

    private fun Offset.main() = if (vertical) y else x
    private fun Velocity.main() = if (vertical) y else x
    private fun of(v: Float) = if (vertical) Offset(0f, v) else Offset(v, 0f)
    private fun velocity(v: Float) = if (vertical) Velocity(0f, v) else Velocity(v, 0f)

    /** 手指按下：停住正在进行的回弹。 */
    fun hold() {
        turn++
        dragged = false
    }

    /** 已经拉开时反向滑动，先把橡皮筋收回来，再滚动内容。 */
    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
        val delta = available.main()
        if (source != NestedScrollSource.UserInput || delta == 0f) return Offset.Zero
        dragged = true
        if (offset == 0f || delta.sign == offset.sign) return Offset.Zero
        val before = offset
        offset = if (abs(delta) >= abs(before)) 0f else before + delta
        return of(offset - before)
    }

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        val delta = available.main()
        // 忽略不足半像素的舍入误差，否则会被当成“已拉开”，松手时把惯性吃掉
        if (source != NestedScrollSource.UserInput || abs(delta) < 0.5f) return Offset.Zero
        offset += delta * RESISTANCE * (1f - abs(offset) / limit).coerceIn(0f, 1f)
        return of(delta)
    }

    /** 拉开状态下松手。往外甩会再冲出去一点；用力往回推则顺势滑过原位，剩下的速度交给列表。 */
    override suspend fun onPreFling(available: Velocity): Velocity {
        if (offset == 0f) return Velocity.Zero
        val v = available.main()
        val inward = v != 0f && v.sign != offset.sign
        if (inward && Glide.decay.calculateTargetValue(offset, v).sign != offset.sign) return velocity(v - glideHome(v))
        settle(if (inward) v else (v * RESISTANCE).coerceIn(-MAX_BOUNCE, MAX_BOUNCE))
        return available
    }

    override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
        val v = available.main()
        if (abs(v) < 200f) return Velocity.Zero
        settle((v * 0.3f).coerceIn(-MAX_BOUNCE, MAX_BOUNCE))
        return velocity(v)
    }

    /** 弹回原位。途中被手指按住就立即让位，位置停在原处。 */
    suspend fun settle(initialVelocity: Float) {
        if (offset == 0f && initialVelocity == 0f) return
        val mine = ++turn
        stoppable {
            animate(offset, 0f, initialVelocity, spring(dampingRatio = 0.9f, stiffness = 210f)) { value, _ ->
                if (turn != mine) throw Stop()
                offset = value
            }
        }
    }

    /** 以和列表惯性相同的曲线滑回原位，返回到达时剩余的速度；被手指按住则返回 0。 */
    private suspend fun glideHome(initialVelocity: Float): Float {
        val mine = ++turn
        val side = offset.sign
        var left = 0f
        stoppable {
            AnimationState(offset, initialVelocity).animateDecay(Glide.decay) {
                if (turn != mine) throw Stop()
                if (value.sign != side) {
                    offset = 0f
                    left = velocity
                    throw Stop()
                }
                offset = value
            }
        }
        return left
    }

    private suspend fun stoppable(block: suspend () -> Unit) {
        try {
            withContext(FullSpeed) { block() }
        } catch (_: Stop) {
            // 提前结束，属于正常情况
        }
    }

    private class Stop : CancellationException("settled")

    private companion object {
        const val RESISTANCE = 0.55f
        const val MAX_BOUNCE = 1800f
    }
}
