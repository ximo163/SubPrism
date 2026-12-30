package app.subprism.ui.screens

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.subprism.core.RuleSetInfo
import app.subprism.core.RuleSetRef
import app.subprism.data.Repository
import app.subprism.ui.LocalRepository
import app.subprism.ui.kit.Cell
import app.subprism.ui.kit.CheckCircle
import app.subprism.ui.kit.FilledButton
import app.subprism.ui.kit.Label
import app.subprism.ui.kit.LocalNavigator
import app.subprism.ui.kit.LocalOverlay
import app.subprism.ui.kit.Screen
import app.subprism.ui.kit.SearchField
import app.subprism.ui.kit.TextAction
import app.subprism.ui.kit.Toggle
import app.subprism.ui.kit.Type
import app.subprism.ui.kit.group
import app.subprism.ui.kit.palette
import app.subprism.ui.kit.rows
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private fun Repository.info(ref: RuleSetRef): RuleSetInfo? = catalog.ruleSets.firstOrNull { it.path == ref.path }

private fun title(ref: RuleSetRef, info: RuleSetInfo?): String = info?.name ?: when (ref.inline) {
    "GEOIP,CN" -> "中国大陆 IP"
    else -> ref.inline ?: ref.path.orEmpty()
}

@Composable
fun RuleSets() {
    val repository = LocalRepository.current
    val nav = LocalNavigator.current
    val state by repository.state.collectAsState()
    val list = state.rules.ruleSets
    Screen("规则集", onBack = { nav.pop() }, action = { TextAction("添加") { nav.push { RuleSetLibrary() } } }) {
        if (list.isEmpty()) item { EmptyText("还没有规则集。\n点右上角，从内置的规则库里选。") }
        else group(
            list, key = { it.key },
            header = "已启用 ${list.filter { it.enabled }.sumOf { r -> repository.info(r)?.count ?: 1 }} 条规则",
            footer = "从上到下匹配，先命中的生效。点一项可以改去向、调整顺序。",
        ) { ref ->
            val info = repository.info(ref)
            Cell(
                title(ref, info),
                subtitle = "${policyTitle(ref.policy)} · ${info?.count ?: 1} 条",
                subtitleColor = if (ref.enabled) policyColor(ref.policy) else palette.secondary, subtitleLines = 1,
                trailing = {
                    Toggle(ref.enabled, { on ->
                        repository.updateRules { c -> c.copy(ruleSets = c.ruleSets.map { if (it.key == ref.key) it.copy(enabled = on) else it }) }
                    })
                },
            ) { nav.push { RuleSetDetail(ref.key) } }
        }
    }
}

@Composable
private fun RuleSetDetail(key: String) {
    val repository = LocalRepository.current
    val nav = LocalNavigator.current
    val overlay = LocalOverlay.current
    val state by repository.state.collectAsState()
    val initial = remember { state.rules.ruleSets.firstOrNull { it.key == key } }
    val index = state.rules.ruleSets.indexOfFirst { it.key == key }
    val ref = state.rules.ruleSets.getOrNull(index) ?: initial ?: return
    val info = repository.info(ref)

    fun move(to: Int) = repository.updateRules { c ->
        c.copy(ruleSets = c.ruleSets.toMutableList().apply { add(to, removeAt(index)) })
    }

    Screen(title(ref, info), onBack = { nav.pop() }) {
        rows(
            {
                Cell("流量去向", value = policyTitle(ref.policy), chevron = true) {
                    overlay.pickPolicy(state.rules, ref.policy) { p ->
                        repository.updateRules { c -> c.copy(ruleSets = c.ruleSets.map { if (it.key == key) it.copy(policy = p) else it }) }
                    }
                }
            },
            header = info?.let { listOf(it.source, it.note).filter(String::isNotEmpty).joinToString(" · ") },
        )
        val last = state.rules.ruleSets.lastIndex
        if (index >= 0) rows(
            if (index > 0) { { Cell("移到最前", titleColor = palette.accent) { move(0) } } } else null,
            if (index > 0) { { Cell("上移一位", titleColor = palette.accent) { move(index - 1) } } } else null,
            if (index in 0 until last) { { Cell("下移一位", titleColor = palette.accent) { move(index + 1) } } } else null,
            header = "顺序", footer = "当前第 ${index + 1} 位，共 ${last + 1} 位",
        )
        rows({
            Cell("移除", titleColor = palette.red) {
                nav.pop()
                repository.updateRules { c -> c.copy(ruleSets = c.ruleSets.filter { it.key != key }) }
            }
        })
        ref.path?.let { path -> item { RulePreview(path) } }
    }
}

private const val PREVIEW = 200

@Composable
private fun RulePreview(path: String) {
    val repository = LocalRepository.current
    val lines by produceState(emptyList<String>(), path) { value = withContext(Dispatchers.IO) { repository.readRules(path) } }
    val more = if (lines.size > PREVIEW) "\n……另有 ${lines.size - PREVIEW} 条" else ""
    Label(
        lines.take(PREVIEW).joinToString("\n") + more,
        Modifier.fillMaxWidth().padding(start = 32.dp, end = 32.dp, top = 24.dp), style = Type.caption, color = palette.secondary,
    )
}

/** 内置规则库：可多选，一次加到同一个去向。 */
@Composable
private fun RuleSetLibrary() {
    val repository = LocalRepository.current
    val nav = LocalNavigator.current
    val overlay = LocalOverlay.current
    val used = remember { repository.state.value.rules.ruleSets.mapNotNull { it.path }.toSet() }
    var query by remember { mutableStateOf("") }
    val selected = remember { mutableStateListOf<String>() }

    fun add(policy: String) {
        val picked = selected.map { RuleSetRef(policy, path = it, userAdded = true) }
        repository.updateRules { it.copy(ruleSets = picked + it.ruleSets) }
        overlay.toast("已添加 ${picked.size} 个规则集")
        nav.pop()
    }

    Screen(
        "规则库", onBack = { nav.pop() },
        search = { SearchField(query, { query = it }, "搜索，如 Netflix、Steam") },
        bottom = if (selected.isEmpty()) null else {
            {
                FilledButton("为这 ${selected.size} 个规则集选择去向") {
                    overlay.pickPolicy(repository.state.value.rules, null, "这些规则的流量", ::add)
                }
            }
        },
    ) {
        val q = query.trim()
        val shown = repository.catalog.ruleSets.filter {
            it.name.contains(q, ignoreCase = true) || it.note.contains(q, ignoreCase = true)
        }
        if (shown.isEmpty()) item { EmptyText("没有匹配的规则集") }
        shown.groupBy { it.source }.forEach { (source, list) ->
            group(list, header = source, key = { it.path }) { info ->
                val added = info.path in used
                val note = info.note.takeIf { it != info.name }.orEmpty()
                Cell(
                    info.name, subtitle = listOf("${info.count} 条", note).filter(String::isNotEmpty).joinToString(" · "),
                    value = if (added) "已添加" else null,
                    trailing = if (added) null else { { CheckCircle(info.path in selected) } },
                    onClick = if (added) null else { { if (!selected.remove(info.path)) selected += info.path } },
                )
            }
        }
    }
}
