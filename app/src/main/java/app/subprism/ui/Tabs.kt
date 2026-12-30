package app.subprism.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.subprism.ui.kit.Icon
import app.subprism.ui.kit.Icons
import app.subprism.ui.kit.Label
import app.subprism.ui.kit.LocalBottomBar
import app.subprism.ui.kit.LocalHomeTabs
import app.subprism.ui.kit.Motion
import app.subprism.ui.kit.TelegramBar
import app.subprism.ui.kit.Type
import app.subprism.ui.kit.palette
import app.subprism.ui.kit.pressScale
import app.subprism.ui.kit.rememberTick
import app.subprism.ui.kit.rubberBand
import app.subprism.ui.kit.telegram
import app.subprism.ui.screens.RulesHome
import app.subprism.ui.screens.SettingsHome
import app.subprism.ui.screens.SubscriptionsHome
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlinx.coroutines.launch

private class Tab(val title: String, val icon: ImageVector, val content: @Composable () -> Unit)

private val tabs = listOf(
    Tab("订阅", Icons.Layers) { SubscriptionsHome() },
    Tab("分流", Icons.Branch) { RulesHome() },
    Tab("设置", Icons.Sliders) { SettingsHome() },
)

/** 当前位置，可以是两页之间的小数；所有指示效果都由它推动，因此手指拖到哪就跟到哪。 */
private val PagerState.position: Float get() = currentPage + currentPageOffsetFraction

/** 第 [i] 项的选中程度，0 到 1。 */
private fun PagerState.selection(i: Int) = (1f - abs(position - i)).coerceIn(0f, 1f)

/** 首页的三个分区：可以左右滑动，也可以点标签切换。 */
@Composable
fun Tabs() {
    val pager = rememberPagerState { tabs.size }
    val scope = rememberCoroutineScope()
    val tick = rememberTick()
    val below = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val select: (Int) -> Unit = { i ->
        if (i != pager.targetPage) tick()
        scope.launch { pager.animateScrollToPage(i, animationSpec = Motion.smooth()) }
    }

    Box(Modifier.fillMaxSize()) {
        CompositionLocalProvider(
            LocalBottomBar provides if (telegram) 0.dp else 56.dp + below,
            LocalHomeTabs provides telegram,
        ) {
            HorizontalPager(pager, Modifier.fillMaxSize().rubberBand(Orientation.Horizontal), beyondViewportPageCount = 1) { page ->
                tabs[page].content()
            }
        }
        if (telegram) TelegramBar("SubPrism", tabs = { TopTabs(pager, select) })
        else BottomTabs(pager, select, Modifier.align(Alignment.BottomCenter))
    }
}

/** iOS 风格：胶囊跟着页面滑动，图标颜色随之过渡，选中时弹一下。 */
@Composable
private fun BottomTabs(pager: PagerState, select: (Int) -> Unit, modifier: Modifier) {
    val pill = palette.accent.copy(alpha = 0.13f)
    Column(modifier.fillMaxWidth().background(palette.bar)) {
        Box(Modifier.fillMaxWidth().height(0.5.dp).background(palette.separator))
        Row(
            Modifier.fillMaxWidth().height(56.dp).drawBehind {
                val cell = size.width / tabs.size
                val width = 54.dp.toPx() + 26.dp.toPx() * pager.stretch()
                val height = 30.dp.toPx() - 4.dp.toPx() * pager.stretch()
                drawRoundRect(
                    pill, Offset((pager.position + 0.5f) * cell - width / 2, 20.dp.toPx() - height / 2),
                    Size(width, height), CornerRadius(height / 2),
                )
            },
        ) {
            tabs.forEachIndexed { i, tab ->
                val source = remember { MutableInteractionSource() }
                val bounce = remember { Animatable(1f) }
                val active = pager.targetPage == i
                LaunchedEffect(active) {
                    if (active) {
                        bounce.snapTo(0.8f)
                        bounce.animateTo(1f, Motion.bouncy())
                    }
                }
                val tint = lerp(palette.gray, palette.accent, pager.selection(i))
                Column(
                    Modifier.weight(1f).fillMaxHeight().semantics { selected = active }
                        .clickable(source, null, role = Role.Tab) { select(i) }.pressScale(source, 0.86f),
                    verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(Modifier.height(30.dp).graphicsLayer { scaleX = bounce.value; scaleY = bounce.value }, Alignment.Center) {
                        Icon(tab.icon, tint, size = 25.dp)
                    }
                    Label(tab.title, Modifier.padding(top = 2.dp), style = Type.tab, color = tint)
                }
            }
        }
        Box(Modifier.height(WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()))
    }
}

/** Telegram 风格：下划线跟着页面滑动，途中拉长，到位收回。 */
@Composable
private fun TopTabs(pager: PagerState, select: (Int) -> Unit) {
    val line = palette.onBar
    Row(
        Modifier.fillMaxSize().drawBehind {
            val cell = size.width / tabs.size
            val width = 40.dp.toPx() + 44.dp.toPx() * pager.stretch()
            val height = 3.dp.toPx()
            // 圆角矩形的下半部分落在顶栏之外，看上去只有上面两个角是圆的
            drawRoundRect(line, Offset((pager.position + 0.5f) * cell - width / 2, size.height - height), Size(width, height), CornerRadius(height / 2))
        },
    ) {
        tabs.forEachIndexed { i, tab ->
            val source = remember { MutableInteractionSource() }
            val active = pager.targetPage == i
            Box(
                Modifier.weight(1f).fillMaxHeight().semantics { selected = active }
                    .clickable(source, null, role = Role.Tab) { select(i) }.pressScale(source, 0.9f),
                Alignment.Center,
            ) { Label(tab.title, style = Type.title, color = line.copy(alpha = 0.65f + 0.35f * pager.selection(i))) }
        }
    }
}

/** 离整数页越远拉得越长，两页正中间最长。 */
private fun PagerState.stretch(): Float = sin(abs(currentPageOffsetFraction) * PI).toFloat()
