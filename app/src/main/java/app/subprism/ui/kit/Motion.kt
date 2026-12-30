package app.subprism.ui.kit

import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.AnimationState
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateDecay
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.exponentialDecay
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.FlingBehavior
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.ScrollScope
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.sign
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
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

/**
 * 松手后的惯性，用 iOS 的衰减：速度每毫秒乘以 0.998，滑行距离约等于速度的一半。
 * 安卓默认曲线在低速时衰减极快，轻轻一划几乎立刻停下。
 */
object Glide : FlingBehavior {
    /** 低于 20 像素/秒就停：再慢已看不出移动，却会让下一次点击变成“停止滚动”。 */
    val decay = exponentialDecay<Float>(frictionMultiplier = 0.477f, absVelocityThreshold = 20f)

    /** 惯性是操作手感，不跟随系统的“动画时长缩放”，否则关掉系统动画的手机会完全没有惯性。 */
    private object FullSpeed : MotionDurationScale {
        override val scaleFactor = 1f
    }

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
 * 用它的地方要关掉系统自带的拉伸效果。
 */
fun Modifier.rubberBand(orientation: Orientation): Modifier = composed {
    val limit = with(LocalDensity.current) { 260.dp.toPx() }
    val band = remember(orientation, limit) { RubberBand(orientation == Orientation.Vertical, limit) }
    nestedScroll(band).graphicsLayer { if (band.vertical) translationY = band.offset else translationX = band.offset }
}

private class RubberBand(val vertical: Boolean, private val limit: Float) : NestedScrollConnection {
    var offset by mutableFloatStateOf(0f)
        private set

    private fun Offset.main() = if (vertical) y else x
    private fun Velocity.main() = if (vertical) y else x
    private fun of(v: Float) = if (vertical) Offset(0f, v) else Offset(v, 0f)

    /** 已经拉开时反向滑动，先把橡皮筋收回来，再滚动内容。 */
    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
        val delta = available.main()
        if (source != NestedScrollSource.UserInput || offset == 0f || delta.sign == offset.sign) return Offset.Zero
        val before = offset
        offset = if (abs(delta) >= abs(before)) 0f else before + delta
        return of(offset - before)
    }

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        val delta = available.main()
        // 忽略不足半像素的舍入误差，否则会被当成“已拉开”，松手时把惯性吃掉
        if (source != NestedScrollSource.UserInput || abs(delta) < 0.5f) return Offset.Zero
        offset += delta * 0.55f * (1f - abs(offset) / limit).coerceIn(0f, 1f)
        return of(delta)
    }

    override suspend fun onPreFling(available: Velocity): Velocity {
        if (offset == 0f) return Velocity.Zero
        settle(0f)
        return if (vertical) Velocity(0f, available.y) else Velocity(available.x, 0f)
    }

    override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
        val v = available.main()
        if (abs(v) < 200f) return Velocity.Zero
        settle(v.coerceIn(-6000f, 6000f) * 0.3f)
        return if (vertical) Velocity(0f, v) else Velocity(v, 0f)
    }

    private suspend fun settle(velocity: Float) =
        animate(offset, 0f, velocity, spring(dampingRatio = 0.9f, stiffness = 210f)) { value, _ -> offset = value }
}
