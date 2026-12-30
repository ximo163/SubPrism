package app.subprism.ui.kit

import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.clearAndSetSemantics
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** 页面栈，带 iOS 式横向推入；系统返回手势会跟手拖动页面。 */
@Stable
class Navigator {
    /** [offset] 是页面的水平位置：1 在屏幕右侧外，0 完全盖住。 */
    internal class Entry(val id: Int, val replaces: Boolean, val content: @Composable () -> Unit) {
        val offset = Animatable(1f)
        var settled by mutableStateOf(false)
    }

    internal val stack = mutableStateListOf<Entry>()
    internal var popping by mutableIntStateOf(0)
    private var next = 1

    fun push(content: @Composable () -> Unit) { stack += Entry(next++, false, content) }

    /** 推入新页面，动画结束后去掉原来的顶层页面，返回时直接回到更下一层。 */
    fun replace(content: @Composable () -> Unit) { stack += Entry(next++, true, content) }

    /** 等页面推入的动画走完。大块内容在这之后再换上，否则排版会让动画丢帧。 */
    suspend fun awaitSettled() {
        snapshotFlow { stack.lastOrNull()?.settled ?: true }.first { it }
    }

    /** 带动画返回 [count] 层。正在返回时再调用无效，避免连点两下退两层。 */
    fun pop(count: Int = 1) { if (popping == 0) popping = count.coerceAtMost(stack.size) }

    /** 页面被移除后调用，用来清掉它保存的状态。 */
    internal var onRemoved: (Int) -> Unit = {}

    private fun remove(entry: Entry) { if (stack.remove(entry)) onRemoved(entry.id) }
    private fun removeBelow(entry: Entry) { stack.getOrNull(stack.indexOf(entry) - 1)?.let(::remove) }

    /** 页面推入到位。中途被返回手势打断、手势又取消时，由 [cancelBack] 接着走完。 */
    internal suspend fun enter(entry: Entry, spec: AnimationSpec<Float> = tween(460, easing = Motion.push)) {
        entry.offset.animateTo(0f, spec)
        if (entry.settled) return
        if (entry.replaces) removeBelow(entry)
        entry.settled = true
    }

    /** 顶层页面退出。无论动画是走完还是被打断，页面都要拿掉、[popping] 都要归零，否则之后再也无法返回。 */
    internal suspend fun leave() {
        val leaving = stack.last()
        try {
            // 一次退多层时先拿掉中间层，动画露出的直接就是目标页；还没来得及被替换掉的旧页面也算中间层
            repeat(popping - 1 + if (leaving.replaces && !leaving.settled) 1 else 0) { removeBelow(leaving) }
            leaving.offset.animateTo(1f, tween(340, easing = Motion.push))
        } catch (e: CancellationException) {
            currentCoroutineContext().ensureActive() // 只是动画被打断，不是界面销毁
        } finally {
            remove(leaving)
            popping = 0
        }
    }

    /** 返回手势拖动顶层页面。已经在退出的页面不再受手势影响。 */
    internal suspend fun drag(progress: Float) { if (popping == 0) stack.lastOrNull()?.offset?.snapTo(progress) }

    /** 返回手势完成。上一次返回的动画还没走完时，等它结束再退下一层。 */
    internal suspend fun back() {
        snapshotFlow { popping }.first { it == 0 }
        pop()
    }

    internal suspend fun cancelBack() { if (popping == 0) stack.lastOrNull()?.let { enter(it, Motion.smooth()) } }
}

val LocalNavigator = staticCompositionLocalOf<Navigator> { error("no navigator") }

@Composable
fun NavHost(navigator: Navigator, root: @Composable () -> Unit) {
    val holder = rememberSaveableStateHolder()
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val scope = rememberCoroutineScope()
    val stack = navigator.stack
    val top = stack.lastOrNull()

    SideEffect { navigator.onRemoved = { holder.removeState(it) } }
    LaunchedEffect(top) {
        focus.clearFocus()
        keyboard?.hide()
        if (top != null) navigator.enter(top)
    }
    LaunchedEffect(navigator) {
        // 不用 popping 作 LaunchedEffect 的 key：同一帧内归零又置一，key 没变就不会重新执行
        while (true) {
            snapshotFlow { navigator.popping }.first { it > 0 }
            keyboard?.hide()
            navigator.leave()
        }
    }
    PredictiveBackHandler(enabled = top != null) { events ->
        try {
            events.collect { navigator.drag(it.progress) }
            scope.launch { navigator.back() }
        } catch (e: CancellationException) {
            scope.launch { navigator.cancelBack() }
            throw e
        }
    }

    Box(Modifier.fillMaxSize()) {
        // 只组合最上面两层；更深的页面由 SaveableStateHolder 记住滚动位置和输入内容
        if (stack.size <= 1) {
            Layer(top, top != null, { parallax(top) }) { holder.SaveableStateProvider(0, root) }
        }
        stack.takeLast(2).forEach { entry ->
            key(entry.id) {
                Layer(top, entry !== top, { if (entry === top) entry.offset.value else parallax(top) }) {
                    holder.SaveableStateProvider(entry.id, entry.content)
                }
            }
        }
    }
}

/** 上层页面滑动时，下层页面以三成的速度跟着移动。 */
private fun parallax(top: Navigator.Entry?) = if (top == null) 0f else (top.offset.value - 1f) * 0.3f

/** 空的 pointerInput 用来挡住点击，避免穿透到下层页面；被盖住的页面对读屏软件隐藏。 */
@Composable
private fun Layer(top: Navigator.Entry?, covered: Boolean, position: () -> Float, content: @Composable () -> Unit) = Box(
    Modifier.fillMaxSize().graphicsLayer { translationX = position() * size.width }.pointerInput(Unit) {}
        .then(if (covered) Modifier.clearAndSetSemantics {} else Modifier)
        // 被盖住的页面随滑动变暗，显出前后层次
        .drawWithContent {
            drawContent()
            if (covered && top != null) drawRect(Color.Black, alpha = 0.16f * (1f - top.offset.value).coerceIn(0f, 1f))
        },
) { content() }
