package app.subprism.ui.screens

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import app.subprism.core.Generator
import app.subprism.core.RuleType
import app.subprism.core.Rules
import app.subprism.data.Repository
import app.subprism.ui.LocalRepository
import app.subprism.ui.onIo
import app.subprism.ui.kit.Cell
import app.subprism.ui.kit.Label
import app.subprism.ui.kit.LocalNavigator
import app.subprism.ui.kit.Navigator
import app.subprism.ui.kit.Option
import app.subprism.ui.kit.Overlay
import app.subprism.ui.kit.Screen
import app.subprism.ui.kit.SearchField
import app.subprism.ui.kit.Segmented
import app.subprism.ui.kit.Type
import app.subprism.ui.kit.group
import app.subprism.ui.kit.palette

/** 拆开的规则，[index] 是它在最终配置里的位置，从 1 开始。 */
private class Row(val index: Int, val rule: Generator.FinalRule) {
    private val parts = rule.text.removeSuffix(",no-resolve").split(',')
    val policy = parts.last()
    val value = if (parts.size > 2) parts.drop(1).dropLast(1).joinToString(",") else "其余所有流量"
    val type = when (parts[0]) {
        "MATCH" -> "兜底"
        "IP-CIDR6" -> RuleType.IP.title
        else -> RuleType.of(parts[0])?.title ?: parts[0]
    }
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
    val loaded by produceState<Result<Generator.Result>?>(null) {
        value = onIo { runCatching { repository.preview(id) } }
    }
    // 列表内容会先于本函数重新执行，在里面直接读状态，会拿到新结果配旧的 rows；所以先取成普通变量
    val result = loaded
    val rows = remember(result) { result?.getOrNull()?.rules.orEmpty().mapIndexed { i, r -> Row(i + 1, r) } }
    val lines = remember(result) { result?.getOrNull()?.yaml.orEmpty().lines() }
    val q = query.trim()
    val shownRows = remember(rows, q) { rows.filter { Rules.matches(it.rule.text, q) || it.rule.from.contains(q, ignoreCase = true) } }
    val shownLines = remember(lines, q) { lines.withIndex().filter { it.value.contains(q, ignoreCase = true) } }

    Screen(
        "最终规则", onBack = { nav.pop() },
        search = { SearchField(query, { query = it }, if (mode == 0) "搜索域名、应用、去向或来源" else "在文件里搜索") },
    ) {
        item { Segmented(listOf("规则", "完整文件"), mode, { mode = it }, Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp)) }
        val error = result?.exceptionOrNull()
        when {
            result == null -> item { EmptyText("正在生成…") }
            error != null -> item { EmptyText(error.message ?: "生成失败") }
            mode == 0 && shownRows.isEmpty() -> item { EmptyText("没有匹配的规则。\n这类流量会走最后一条：${policyTitle(rows.last().policy)}") }
            mode == 0 -> group(
                shownRows, key = { it.index },
                header = if (q.isEmpty()) "共 ${rows.size} 条，从上到下匹配" else "找到 ${shownRows.size} 条，靠前的先生效",
            ) { row ->
                Cell(
                    row.value, subtitle = "${row.index} · ${row.type} · ${row.rule.from}", subtitleLines = 1,
                    trailing = {
                        Label(policyTitle(row.policy), Modifier.widthIn(max = 150.dp), style = Type.sub, maxLines = 1,
                            color = policyColor(row.policy))
                    },
                )
            }
            shownLines.isEmpty() -> item { EmptyText("文件里没有找到") }
            else -> items(shownLines, key = { it.index }) { (i, line) ->
                Label(
                    "${i + 1}  $line", Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 1.dp),
                    style = Type.caption.copy(fontFamily = FontFamily.Monospace), color = palette.secondary,
                )
            }
        }
    }
}
