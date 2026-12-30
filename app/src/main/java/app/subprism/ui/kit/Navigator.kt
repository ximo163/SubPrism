package app.subprism.ui.kit

import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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

    /** 带动画返回 [count] 层。 */
    fun pop(count: Int = 1) { if (popping == 0) popping = count.coerceAtMost(stack.size) }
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

    fun remove(index: Int) = holder.removeState(stack.removeAt(index).id)

    LaunchedEffect(top) {
        focus.clearFocus()
        keyboard?.hide()
        if (top == null) return@LaunchedEffect
        top.offset.animateTo(0f, tween(460, easing = Motion.push))
        if (top.replaces && !top.settled) remove(stack.lastIndex - 1)
        top.settled = true
    }
    LaunchedEffect(navigator.popping) {
        val count = navigator.popping
        if (count == 0) return@LaunchedEffect
        val leaving = stack.last()
        keyboard?.hide()
        // 一次退多层时先拿掉中间层，动画露出的直接就是目标页
        repeat(count - 1) { remove(stack.lastIndex - 1) }
        leaving.offset.animateTo(1f, tween(340, easing = Motion.push))
        remove(stack.lastIndex)
        navigator.popping = 0
    }
    PredictiveBackHandler(enabled = top != null) { events ->
        try {
            events.collect { top?.offset?.snapTo(it.progress) }
            navigator.pop()
        } catch (e: CancellationException) {
            scope.launch { top?.offset?.animateTo(0f, Motion.smooth()) }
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
