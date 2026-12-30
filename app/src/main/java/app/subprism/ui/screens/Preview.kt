package app.subprism.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.subprism.core.Generator
import app.subprism.core.Highlight
import app.subprism.core.Policy
import app.subprism.core.RuleType
import app.subprism.core.Rules
import app.subprism.data.Repository
import app.subprism.ui.LocalRepository
import app.subprism.ui.kit.Cell
import app.subprism.ui.kit.Glide
import app.subprism.ui.kit.Label
import app.subprism.ui.kit.LocalNavigator
import app.subprism.ui.kit.Navigator
import app.subprism.ui.kit.Option
import app.subprism.ui.kit.Overlay
import app.subprism.ui.kit.Palette
import app.subprism.ui.kit.Screen
import app.subprism.ui.kit.SearchField
import app.subprism.ui.kit.Segmented
import app.subprism.ui.kit.Type
import app.subprism.ui.kit.group
import app.subprism.ui.kit.palette
import app.subprism.ui.onIo
import kotlin.math.abs
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** 一条规则的显示内容，滚动到时才拆分。 */
private class RuleText(text: String) {
    private val parts = text.removeSuffix(",no-resolve").split(',')
    val policy = parts.last()
    val value = if (parts.size > 2) parts.drop(1).dropLast(1).joinToString(",") else "其余所有流量"
    val type = when (parts[0]) {
        "MATCH" -> "兜底"
        "IP-CIDR6" -> RuleType.IP.title
        else -> RuleType.of(parts[0])?.title ?: parts[0]
    }
}

/** 要显示的内容，连同它对应的搜索词。规则多时有几万条，一律在后台准备好再整体换上。 */
private class Shown(val query: String, val rows: List<IndexedValue<Generator.FinalRule>>, val lines: List<IndexedValue<String>>) {
    fun search(q: String) = Shown(
        q,
        rows.filter { Rules.matches(it.value.text, q) || it.value.from.contains(q, ignoreCase = true) },
        lines.filter { it.value.contains(q, ignoreCase = true) },
    )
}

/** 从分流页进入：只有一个订阅时直接打开，多个时先选。 */
fun openPreview(repository: Repository, nav: Navigator, overlay: Overlay) {
    val subs = repository.state.value.subscriptions
    when (subs.size) {
        0 -> overlay.alert("还没有订阅", "添加订阅后，才能生成最终的规则。")
        1 -> nav.push { RulesPreview(subs[0].id) }
        else -> overlay.sheet("预览哪个订阅", subs.map { s -> Option(s.name) { nav.push { RulesPreview(s.id) } } })
    }
}

/** 最终交给 Clash 的内容：逐条规则，或完整文件。与 Clash 取到的由同一段代码生成。 */
@Composable
fun RulesPreview(id: String) {
    val repository = LocalRepository.current
    val nav = LocalNavigator.current
    var query by rememberSaveable { mutableStateOf("") }
    var mode by rememberSaveable { mutableIntStateOf(0) }
    val pan = remember { Pan() }
    val measurer = rememberTextMeasurer()
    val loaded by produceState<Result<Shown>?>(null) {
        val all = onIo {
            runCatching { repository.preview(id).let { Shown("", it.rules.withIndex().toList(), it.yaml.lines().withIndex().toList()) } }
        }
        nav.awaitSettled()
        value = all
    }
    val q = query.trim()
    val filtered by produceState<Shown?>(null, loaded, q) {
        val all = loaded?.getOrNull() ?: return@produceState
        value = if (q.isEmpty()) all else onIo { all.search(q) }
    }
    // 列表内容会先于本函数重新执行，在里面直接读状态，可能拿到不配套的新旧数据；所以先取成普通变量
    val all = loaded?.getOrNull()
    val error = loaded?.exceptionOrNull()
    val shown = filtered

    // 搜索时横向移到第一处命中，否则命中的文字可能在屏幕外；清空搜索回到行首
    LaunchedEffect(shown, mode) {
        val word = shown?.query.orEmpty()
        val line = shown?.lines?.firstOrNull()?.value.orEmpty()
        val at = if (word.isEmpty()) -1 else line.indexOf(word, ignoreCase = true)
        if (at <= 0) return@LaunchedEffect pan.moveTo(0f)
        snapshotFlow { pan.viewport }.first { it > 0 } // 刚切到本页时还没有布局，等宽度量好
        val layout = measurer.measure(line, codeStyle, softWrap = false, maxLines = 1)
        pan.reveal(layout.getHorizontalPosition(at, usePrimaryDirection = true), layout.size.width)
    }
    // 行号栏按总行数的位数留宽度
    val gutter = 18.dp + 8.dp * (all?.lines?.size ?: 0).toString().length

    Screen(
        "最终规则", onBack = { nav.pop() },
        search = { SearchField(query, { query = it }, if (mode == 0) "搜索域名、应用、去向或来源" else "在文件里搜索") },
        listModifier = if (mode == 1) Modifier.panHorizontally(pan) else Modifier,
    ) {
        item { Segmented(listOf("规则", "完整文件"), mode, { mode = it }, Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp)) }
        when {
            error != null -> item { EmptyText(error.message ?: "生成失败") }
            all == null || shown == null -> item { EmptyText("正在生成…") }
            mode == 0 && shown.rows.isEmpty() -> item {
                EmptyText("没有匹配的规则。\n这类流量会走最后一条：${policyTitle(RuleText(all.rows.last().value.text).policy)}")
            }
            mode == 0 -> group(
                shown.rows, key = { it.index },
                header = if (shown.query.isEmpty()) "共 ${all.rows.size} 条，从上到下匹配" else "找到 ${shown.rows.size} 条，靠前的先生效",
            ) { (index, rule) ->
                val text = remember(rule) { RuleText(rule.text) }
                Cell(
                    text.value, subtitle = "${index + 1} · ${text.type} · ${rule.from}", subtitleLines = 1,
                    trailing = {
                        Label(policyTitle(text.policy), Modifier.widthIn(max = 150.dp), style = Type.sub, maxLines = 1,
                            color = policyColor(text.policy))
                    },
                )
            }
            shown.lines.isEmpty() -> item { EmptyText("文件里没有找到") }
            else -> {
                item { Spacer(Modifier.height(16.dp)) }
                val first = shown.lines.first().index
                val last = shown.lines.last().index
                items(shown.lines, key = { it.index }) { (i, line) ->
                    CodeLine(i + 1, line, shown.query, pan, gutter, first = i == first, last = i == last)
                }
            }
        }
    }
}

/** 所有行共用的水平位置：拖任意一行，整个文件一起移动。最大宽度随看到的行逐渐确定。 */
@Stable
private class Pan {
    var offset by mutableFloatStateOf(0f)
        private set
    var content by mutableIntStateOf(0)
    var viewport by mutableIntStateOf(0)

    val state = ScrollableState { delta ->
        val before = offset
        offset = (before - delta).coerceIn(0f, (content - viewport).coerceAtLeast(0).toFloat())
        before - offset
    }

    fun moveTo(x: Float) {
        offset = x.coerceIn(0f, (content - viewport).coerceAtLeast(0).toFloat())
    }

    /** 让横坐标 [x] 处的文字落在可见范围偏左的位置；已经在行首就能看到的不移动。 */
    fun reveal(x: Float, lineWidth: Int) {
        content = maxOf(content, lineWidth)
        moveTo(if (x < viewport * 0.6f) 0f else x - viewport * 0.25f)
    }
}

private val codeStyle = Type.caption.copy(fontFamily = FontFamily.Monospace)

/**
 * 左右拖动。不能用普通的 scrollable：列表还在惯性滑动时，手指一按下就会被纵向滚动独占，横向要等它停稳才有机会。
 * 这里抢在列表之前看到触摸（Initial），手指移动超过阈值后按主方向决定归属：横向就接管，纵向原样放行。
 */
private fun Modifier.panHorizontally(pan: Pan): Modifier = composed {
    val scope = rememberCoroutineScope()
    pointerInput(pan) {
        var fling: Job? = null
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            fling?.cancel()
            val tracker = VelocityTracker().apply { addPointerInputChange(down) }
            var moved = Offset.Zero
            var owned = false
            while (true) {
                val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
                tracker.addPointerInputChange(change)
                if (!change.pressed) break
                val delta = change.positionChange()
                if (!owned) {
                    moved += delta
                    if (moved.getDistance() < viewConfiguration.touchSlop) continue
                    if (abs(moved.x) <= abs(moved.y)) return@awaitEachGesture
                    owned = true
                }
                pan.state.dispatchRawDelta(delta.x)
                change.consume()
            }
            if (owned) {
                val velocity = tracker.calculateVelocity().x
                fling = scope.launch { pan.state.scroll { with(Glide) { performFling(velocity) } } }
            }
        }
    }
}

/** 一行代码，不换行；行号固定在左侧。 */
@Composable
private fun CodeLine(number: Int, line: String, query: String, pan: Pan, gutter: Dp, first: Boolean, last: Boolean) {
    val colors = palette
    val text = remember(line, query, colors) { highlighted(line, query, colors) }
    Row(
        Modifier.fillMaxWidth().background(palette.cell)
            .padding(top = if (first) 12.dp else 0.dp, bottom = if (last) 12.dp else 0.dp),
    ) {
        Label("$number", Modifier.width(gutter).padding(end = 10.dp), style = codeStyle, color = palette.tertiary, maxLines = 1, align = TextAlign.End)
        Box(Modifier.weight(1f).clipToBounds().onSizeChanged { pan.viewport = it.width }) {
            BasicText(
                text,
                Modifier.wrapContentWidth(Alignment.Start, unbounded = true).graphicsLayer { translationX = -pan.offset }
                    .onSizeChanged { if (it.width > pan.content) pan.content = it.width }.padding(end = 16.dp),
                style = codeStyle.copy(color = palette.text), softWrap = false, maxLines = 1,
            )
        }
    }
}

private fun highlighted(line: String, query: String, colors: Palette) = buildAnnotatedString {
    append(line)
    Highlight.tokens(line).forEach { t ->
        val color = when (t.kind) {
            Highlight.Kind.KEY -> colors.accent
            Highlight.Kind.STRING -> colors.green
            Highlight.Kind.NUMBER -> colors.orange
            Highlight.Kind.LITERAL, Highlight.Kind.RULE_TYPE -> colors.purple
            Highlight.Kind.COMMENT, Highlight.Kind.PUNCTUATION -> colors.gray
            Highlight.Kind.POLICY -> when (line.substring(t.start, t.end)) {
                Policy.DIRECT -> colors.green
                Policy.REJECT -> colors.red
                else -> colors.accent
            }
        }
        addStyle(SpanStyle(color = color), t.start, t.end)
    }
    if (query.isNotEmpty()) {
        var at = line.indexOf(query, ignoreCase = true)
        while (at >= 0) {
            addStyle(SpanStyle(background = colors.orange.copy(alpha = 0.35f)), at, at + query.length)
            at = line.indexOf(query, at + query.length, ignoreCase = true)
        }
    }
}
