package app.subprism.ui.kit

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

private val barHeight = 48.dp
private val searchHeight = 50.dp

/** 底部标签栏占用的高度，页面据此留白。 */
val LocalBottomBar = compositionLocalOf { 0.dp }

/**
 * 页面骨架。[large] 为首页样式：大标题随内容滚走后，小标题在导航栏淡入。
 * [search] 固定在导航栏下方，[bottom] 固定在页面底部。
 */
@Composable
fun Screen(
    title: String,
    large: Boolean = false,
    onBack: (() -> Unit)? = null,
    action: (@Composable () -> Unit)? = null,
    search: (@Composable () -> Unit)? = null,
    bottom: (@Composable () -> Unit)? = null,
    content: LazyListScope.() -> Unit,
) {
    val list = rememberLazyListState()
    val threshold = if (large) 90 else 4
    val scrolled by remember {
        derivedStateOf { list.firstVisibleItemIndex > 0 || list.firstVisibleItemScrollOffset > threshold }
    }
    val barAlpha by animateFloatAsState(if (scrolled) 1f else 0f, label = "bar")
    val status = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val below = WindowInsets.navigationBars.union(WindowInsets.ime).asPaddingValues().calculateBottomPadding()

    Column(Modifier.fillMaxSize().background(palette.background)) {
        Box(Modifier.weight(1f)) {
            LazyColumn(
                Modifier.fillMaxSize(),
                state = list,
                contentPadding = PaddingValues(
                    top = status + barHeight + if (search != null) searchHeight else 0.dp,
                    bottom = 32.dp + if (bottom == null) maxOf(below, LocalBottomBar.current) else 0.dp,
                ),
            ) {
                if (large) item { Label(title, Modifier.padding(horizontal = 20.dp), style = Type.largeTitle) }
                content()
            }
            Box {
                if (!large) Box(Modifier.matchParentSize().background(palette.background))
                Box(Modifier.matchParentSize().alpha(barAlpha).background(palette.bar))
                Column(Modifier.fillMaxWidth().padding(top = status)) {
                    Box(Modifier.fillMaxWidth().height(barHeight)) {
                        Label(
                            title,
                            Modifier.align(Alignment.Center).padding(horizontal = 96.dp).alpha(if (large) barAlpha else 1f),
                            style = Type.title, maxLines = 1, align = TextAlign.Center,
                        )
                        if (onBack != null) {
                            Row(
                                Modifier.align(Alignment.CenterStart).fadePress(onClick = onBack).height(barHeight).padding(start = 8.dp, end = 16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(Icons.Back, palette.accent)
                                Label("返回", color = palette.accent)
                            }
                        }
                        if (action != null) Box(Modifier.align(Alignment.CenterEnd).padding(end = 16.dp)) { action() }
                    }
                    if (search != null) {
                        Box(Modifier.fillMaxWidth().height(searchHeight).padding(horizontal = 16.dp), Alignment.Center) { search() }
                    }
                    Box(Modifier.fillMaxWidth().height(0.5.dp).alpha(barAlpha).background(palette.separator))
                }
            }
        }
        if (bottom != null) {
            Column(Modifier.fillMaxWidth().background(palette.bar)) {
                Box(Modifier.fillMaxWidth().height(0.5.dp).background(palette.separator))
                Box(Modifier.padding(16.dp, 10.dp)) { bottom() }
                Box(Modifier.height(below))
            }
        }
    }
}

@Composable
fun TextAction(text: String, enabled: Boolean = true, onClick: () -> Unit) = Label(
    text, Modifier.alpha(if (enabled) 1f else 0.35f).fadePress(enabled, onClick).padding(vertical = 10.dp),
    style = Type.title, color = palette.accent,
)
