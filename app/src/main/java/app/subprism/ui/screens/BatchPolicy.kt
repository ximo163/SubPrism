package app.subprism.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp
import app.subprism.core.CustomRule
import app.subprism.core.Policy
import app.subprism.core.RuleType
import app.subprism.core.Scheme
import app.subprism.ui.LocalRepository
import app.subprism.ui.observe
import app.subprism.ui.kit.Cell
import app.subprism.ui.kit.CheckCircle
import app.subprism.ui.kit.FilledButton
import app.subprism.ui.kit.LocalNavigator
import app.subprism.ui.kit.LocalOverlay
import app.subprism.ui.kit.Screen
import app.subprism.ui.kit.Toggle
import app.subprism.ui.kit.group
import app.subprism.ui.kit.palette
import app.subprism.ui.kit.rows

private class Target(val key: String, val title: String, val detail: String, val policy: String, val isApp: Boolean = false)

/**
 * 批量调整去向：按当前去向分段，可以整段选中。直连和拦截的默认不列出，免得误改。
 * [belongs] 为空表示全部：我的规则，加上自己选的规则集。
 */
@Composable
fun BatchPolicy(belongs: ((CustomRule) -> Boolean)?) {
    val repository = LocalRepository.current
    val nav = LocalNavigator.current
    val overlay = LocalOverlay.current
    val state by repository.state.observe()
    val rules = state.rules
    val blocking = repository.catalog.blocking
    var showAll by rememberSaveable { mutableStateOf(false) }
    val selected = remember { mutableStateListOf<String>() }

    val targets = rules.customRules.filter { belongs == null || belongs(it) }.map {
        val isApp = it.type == RuleType.PROCESS.key
        Target(it.id, it.label.ifEmpty { it.value }, if (isApp) it.value else RuleType.of(it.type)?.title ?: it.type, it.policy, isApp)
    } + rules.ruleSets.filter { belongs == null && it.userAdded }.map { Target(it.key, repository.title(it), "规则集", it.policy) }
    val (quiet, active) = targets.partition { it.policy == Policy.DIRECT || it.policy == Policy.REJECT || it.policy in blocking }
    val shown = if (showAll) active + quiet else active
    val names = rules.groups.map { it.name }
    // 分组已经没有的排最前，其余按方案里的顺序，直连和拦截在最后
    val sections = shown.groupBy { it.policy }.toList().sortedBy { (policy, _) ->
        when {
            policy == Policy.DIRECT || policy == Policy.REJECT || policy in blocking -> Int.MAX_VALUE
            policy == Policy.PROXY -> 0
            else -> names.indexOf(policy).let { if (it < 0) -1 else it + 1 }
        }
    }
    // 关掉开关后，看不见的不算选中
    val chosen = shown.map { it.key }.filter { it in selected }

    Screen(
        "批量调整去向", onBack = { nav.pop() },
        bottom = if (chosen.isEmpty()) null else {
            {
                FilledButton("为这 ${chosen.size} 条选择去向") {
                    overlay.pickPolicy(rules, null, "这些流量") { policy ->
                        repository.updateRules { Scheme.setPolicy(it, chosen.toSet(), policy) }
                        overlay.toast("${chosen.size} 条：${policyTitle(policy)}")
                        selected.clear()
                    }
                }
            }
        },
    ) {
        if (quiet.isNotEmpty()) rows({
            Cell("也列出直连和拦截的", subtitle = "${quiet.size} 条", trailing = { Toggle(showAll, { showAll = it }) })
        })
        if (shown.isEmpty()) item { EmptyText("没有走代理的规则") }
        sections.forEach { (policy, list) ->
            val keys = list.map { it.key }
            val all = selected.containsAll(keys)
            val header = listOfNotNull(policyTitle(policy), missingNote(rules, policy, blocking)).joinToString(" · ")
            // 第一行用来整段选中
            group(listOf<Target?>(null) + list, header = header, key = { it?.key ?: "all:$policy" }, inset = if (list.any { it.isApp }) 66.dp else 16.dp) { target ->
                if (target == null) Cell("选中这 ${list.size} 条", titleColor = palette.accent, trailing = { CheckCircle(all) }) {
                    selected.removeAll(keys)
                    if (!all) selected.addAll(keys)
                } else Cell(
                    target.title, subtitle = target.detail, subtitleLines = 1,
                    leading = if (target.isApp) { { AppIcon(target.detail) } } else null,
                    trailing = { CheckCircle(target.key in selected) },
                ) { if (!selected.remove(target.key)) selected += target.key }
            }
        }
    }
}
