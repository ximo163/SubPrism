package app.subprism.ui.kit

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

private val searchHeight = 50.dp
private val segmentsHeight = 52.dp

/** 底部标签栏占用的高度，页面据此留白。 */
val LocalBottomBar = compositionLocalOf { 0.dp }

/** Telegram 风格的首页：顶栏和分区标签由外层统一绘制，切换时不跟着页面走，这里只留出高度。 */
val LocalHomeTabs = compositionLocalOf { false }
val homeTabsHeight = 46.dp

/** 首页的“新增”按钮：iOS 放在导航栏右侧，Telegram 是右下角的圆形按钮。 */
class AddButton(val description: String, val onClick: () -> Unit)

/**
 * 页面骨架。[large] 表示首页：iOS 用大标题，随内容滚走后小标题淡入；Telegram 在顶栏里放分区标签。
 * [search] 固定在导航栏下方，[bottom] 固定在页面底部。
 * 内容分成几页时传 [pages] 和固定在顶部的 [segments]，每页各有一个列表，[content] 的参数是页码。
 * 可能有几万条的列表传 [position]：显示快速滚动条，拖动时用它说明滚到了哪里（参数是页码和条目序号）。
 */
@Composable
fun Screen(
    title: String,
    large: Boolean = false,
    onBack: (() -> Unit)? = null,
    action: (@Composable () -> Unit)? = null,
    add: AddButton? = null,
    search: (@Composable () -> Unit)? = null,
    bottom: (@Composable () -> Unit)? = null,
    pages: Pages? = null,
    segments: (@Composable () -> Unit)? = null,
    position: ((page: Int, index: Int) -> String?)? = null,
    content: LazyListScope.(page: Int) -> Unit,
) {
    val lists = List(pages?.pager?.pageCount ?: 1) { rememberLazyListState() }
    val status = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val below = WindowInsets.navigationBars.union(WindowInsets.ime).asPaddingValues().calculateBottomPadding()
    val sharedBar = large && LocalHomeTabs.current
    val top = status + (if (telegram) 56.dp else 48.dp) +
        (if (search != null) searchHeight else 0.dp) + (if (segments != null) segmentsHeight else 0.dp) + (if (sharedBar) homeTabsHeight else 0.dp)

    Column(Modifier.fillMaxSize().background(palette.background)) {
        Box(Modifier.weight(1f)) {
            val largeTitle = large && !telegram
            val fabSpace = if (telegram && add != null) 72.dp else 0.dp
            val list: @Composable (Int) -> Unit = { page ->
                LazyColumn(
                    Modifier.fillMaxSize().rubberBand(Orientation.Vertical),
                    state = lists[page],
                    flingBehavior = Glide,
                    contentPadding = PaddingValues(
                        top = top,
                        bottom = 32.dp + fabSpace + if (bottom == null) maxOf(below, LocalBottomBar.current) else 0.dp,
                    ),
                ) {
                    if (largeTitle) item { Label(title, Modifier.padding(horizontal = 20.dp), style = Type.largeTitle) }
                    content(page)
                }
            }
            if (pages == null) list(0)
            else HorizontalPager(
                pages.pager, Modifier.fillMaxSize().rubberBand(Orientation.Horizontal).then(pages.gestures),
                beyondViewportPageCount = 1, userScrollEnabled = false,
            ) { list(it) }
            if (position != null) {
                val page = pages?.pager?.currentPage ?: 0
                FastScroller(lists[page], top, if (bottom == null) below else 0.dp) { position(page, it) }
            }
            if (telegram) {
                if (segments != null) Box(Modifier.padding(top = top - segmentsHeight).background(palette.background)) { Segments(segments) }
                if (!sharedBar) TelegramBar(title, onBack, action, search)
                if (add != null) Fab(add, Modifier.align(Alignment.BottomEnd).padding(end = 16.dp, bottom = 16.dp + below))
            } else {
                val threshold = if (large) 90 else 4
                val scrolled by remember {
                    derivedStateOf { lists[pages?.pager?.currentPage ?: 0].run { firstVisibleItemIndex > 0 || firstVisibleItemScrollOffset > threshold } }
                }
                IosBar(title, large, scrolled, status, onBack, action, add, search, segments)
            }
        }
        if (bottom != null) {
            Column(Modifier.fillMaxWidth().background(if (telegram) palette.cell else palette.bar)) {
                Box(Modifier.fillMaxWidth().height(0.5.dp).background(palette.separator))
                Box(Modifier.padding(16.dp, 10.dp)) { bottom() }
                Box(Modifier.height(below))
            }
        }
    }
}

@Composable
private fun Segments(content: @Composable () -> Unit) =
    Box(Modifier.fillMaxWidth().height(segmentsHeight).padding(horizontal = 16.dp), Alignment.Center) { content() }

@Composable
private fun IosBar(
    title: String, large: Boolean, scrolled: Boolean, status: Dp,
    onBack: (() -> Unit)?, action: (@Composable () -> Unit)?, add: AddButton?, search: (@Composable () -> Unit)?,
    segments: (@Composable () -> Unit)?,
) {
    val barAlpha by animateFloatAsState(if (scrolled) 1f else 0f, label = "bar")
    Box {
        if (!large) Box(Modifier.matchParentSize().background(palette.background))
        Box(Modifier.matchParentSize().alpha(barAlpha).background(palette.bar))
        Column(Modifier.fillMaxWidth().padding(top = status)) {
            Box(Modifier.fillMaxWidth().height(48.dp)) {
                Label(
                    title,
                    Modifier.align(Alignment.Center).padding(horizontal = 96.dp).alpha(if (large) barAlpha else 1f),
                    style = Type.title, maxLines = 1, align = TextAlign.Center,
                )
                if (onBack != null) {
                    Row(
                        Modifier.align(Alignment.CenterStart).fadePress(onClick = onBack).fillMaxHeight().padding(start = 8.dp, end = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Back, palette.accent)
                        Label("返回", color = palette.accent)
                    }
                }
                Box(Modifier.align(Alignment.CenterEnd).padding(end = 16.dp)) {
                    action?.invoke()
                    if (add != null) Icon(Icons.Plus, palette.accent, Modifier.fadePress(onClick = add.onClick).padding(8.dp), 28.dp, add.description)
                }
            }
            if (search != null) {
                Box(Modifier.fillMaxWidth().height(searchHeight).padding(horizontal = 16.dp), Alignment.Center) { search() }
            }
            if (segments != null) Segments(segments)
            Box(Modifier.fillMaxWidth().height(0.5.dp).alpha(barAlpha).background(palette.separator))
        }
    }
}

/** 实色顶栏：标题靠左，状态栏区域略深。 */
@Composable
fun TelegramBar(
    title: String, onBack: (() -> Unit)? = null, action: (@Composable () -> Unit)? = null,
    search: (@Composable () -> Unit)? = null, tabs: (@Composable () -> Unit)? = null,
) {
    val status = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    // 没有标题的是详情页，顶栏和下方的蓝色头部连成一片，中间不能有阴影
    Column(Modifier.fillMaxWidth().shadow(if (title.isEmpty()) 0.dp else 3.dp).background(palette.bar)) {
        Box(Modifier.fillMaxWidth().height(status).background(Color(0x26000000)))
        Row(Modifier.fillMaxWidth().height(56.dp).padding(end = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            if (onBack != null) {
                Box(Modifier.fadePress(onClick = onBack).size(56.dp), Alignment.Center) {
                    Icon(Icons.Arrow, palette.barAction, description = "返回")
                }
            }
            Label(
                title, Modifier.weight(1f).padding(start = if (onBack != null) 16.dp else 21.dp, end = 12.dp),
                style = Type.barTitle, color = palette.onBar, maxLines = 1,
            )
            action?.invoke()
        }
        if (search != null) {
            Box(Modifier.fillMaxWidth().height(searchHeight).padding(horizontal = 16.dp), Alignment.TopCenter) { search() }
        }
        if (tabs != null) Box(Modifier.fillMaxWidth().height(homeTabsHeight)) { tabs() }
    }
}

@Composable
private fun Fab(add: AddButton, modifier: Modifier) {
    val source = remember { MutableInteractionSource() }
    Box(
        modifier.pressScale(source, 0.88f).shadow(6.dp, CircleShape)
            .pressable(Color(0xFF65A9E0), pressed = Color(0xFF5794C7), source = source, onClick = add.onClick).size(56.dp),
        Alignment.Center,
    ) { Icon(Icons.Plus, Color.White, description = add.description) }
}

/** 导航栏右侧的文字按钮。 */
@Composable
fun TextAction(text: String, enabled: Boolean = true, onClick: () -> Unit) = Label(
    text, Modifier.alpha(if (enabled) 1f else 0.4f).fadePress(enabled, onClick = onClick).padding(vertical = 10.dp),
    style = Type.title, color = palette.barAction,
)
