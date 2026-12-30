package app.subprism.ui.screens

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import app.subprism.core.CustomRule
import app.subprism.core.Policy
import app.subprism.core.RuleConfig
import app.subprism.core.RuleType
import app.subprism.core.Rules
import app.subprism.core.Scheme
import app.subprism.core.Template
import app.subprism.ui.LocalRepository
import app.subprism.ui.observe
import app.subprism.ui.kit.Badge
import app.subprism.ui.kit.Cell
import app.subprism.ui.kit.Field
import app.subprism.ui.kit.Icon
import app.subprism.ui.kit.Icons
import app.subprism.ui.kit.LocalNavigator
import app.subprism.ui.kit.LocalOverlay
import app.subprism.ui.kit.Option
import app.subprism.ui.kit.Screen
import app.subprism.ui.kit.SearchField
import app.subprism.ui.kit.TextAction
import app.subprism.ui.kit.Toggle
import app.subprism.ui.kit.cellPadding
import app.subprism.ui.kit.group
import app.subprism.ui.kit.palette
import app.subprism.ui.kit.rows
import java.util.UUID

@Composable
fun RulesHome() {
    val repository = LocalRepository.current
    val nav = LocalNavigator.current
    val overlay = LocalOverlay.current
    val state by repository.state.observe()
    val rules = state.rules
    val template = repository.catalog.templates.firstOrNull { it.id == rules.templateId }
    Screen("分流", large = true) {
        rows(
            {
                Cell("应用", subtitle = "指定应用走代理、直连或拦截", leading = { Badge(Icons.Apps, palette.accent) },
                    value = count(rules.customRules.count { it.type == RuleType.PROCESS.key }), chevron = true) { nav.push { AppRules() } }
            },
            {
                Cell("域名和 IP", subtitle = "手动填写的规则", leading = { Badge(Icons.Globe, palette.green) },
                    value = count(rules.customRules.count { it.type != RuleType.PROCESS.key }), chevron = true) { nav.push { DomainRules() } }
            },
            header = "我的规则", footer = "优先级最高，换方案、更新订阅都会保留。", inset = 58.dp,
        )
        rows(
            {
                Cell("方案", leading = { Badge(Icons.Branch, palette.orange) }, value = template?.title ?: "机场原规则", chevron = true) {
                    nav.push { Schemes() }
                }
            },
            {
                Cell("规则集", leading = { Badge(Icons.Layers, palette.purple) },
                    value = count(rules.ruleSets.count { it.enabled }), chevron = true) { nav.push { RuleSets() } }
            },
            {
                Cell("策略组", leading = { Badge(Icons.Server, Color(0xFF5AC8FA)) }, value = count(rules.groups.size), chevron = true) {
                    nav.push { Groups() }
                }
            },
            if (rules.keepsOriginal) null else {
                {
                    Cell("其余流量", leading = { Badge(Icons.Flag, palette.gray) }, value = policyTitle(rules.finalPolicy), chevron = true) {
                        overlay.pickPolicy(rules, rules.finalPolicy, "没有命中任何规则的流量") { p ->
                            repository.updateRules { it.copy(finalPolicy = p) }
                        }
                    }
                }
            },
            header = "基础分流", inset = 58.dp,
        )
        rows(
            {
                Cell("预览最终规则", subtitle = "按生效顺序查看、搜索", leading = { Badge(Icons.Search, palette.red) }, chevron = true) {
                    openPreview(repository, nav, overlay)
                }
            },
            footer = "所有订阅共用这一套规则。改完后，到 Clash 里更新一次配置即可生效。",
        )
    }
}

private fun count(n: Int) = if (n == 0) "无" else "$n"

@Composable
private fun Schemes() {
    val repository = LocalRepository.current
    val nav = LocalNavigator.current
    val overlay = LocalOverlay.current
    val state by repository.state.observe()
    val current = state.rules.templateId

    fun choose(template: Template?) {
        if ((template?.id ?: Scheme.ORIGINAL) == current) return
        overlay.confirm(
            "换成“${template?.title ?: "机场原规则"}”？",
            "方案自带的规则集和策略组会被替换，对它们的调整会丢失。你自己添加的规则、规则集和策略组都会保留。", "更换",
        ) {
            repository.updateRules { Scheme.apply(it, template) }
            val rules = repository.state.value.rules
            val lost = Scheme.lost(rules, repository.catalog.blocking)
            if (lost == 0) nav.pop()
            else overlay.confirm(
                "$lost 条规则的分组不在新方案里",
                (if (rules.keepsOriginal) "机场也没有同名分组的，会暂时走机场的主分组。" else "它们会暂时走主分组“${mainGroupName(rules)}”。") +
                    "可以现在批量换成新方案里的分组；换回原来的方案则自动恢复。",
                "去调整",
            ) { nav.replace { BatchPolicy(null) } }
        }
    }

    @Composable
    fun Row(title: String, subtitle: String, selected: Boolean, onClick: () -> Unit) = Cell(
        title, subtitle = subtitle, trailing = { if (selected) Icon(Icons.Check, palette.accent, size = 20.dp, description = "已选") }, onClick = onClick,
    )

    Screen("方案", onBack = { nav.pop() }) {
        rows({ Row("机场原规则", "保留机场自带的分组和规则，只在前面插入你的规则", current == Scheme.ORIGINAL) { choose(null) } })
        val (classic, online) = repository.catalog.templates.partition { it.title.endsWith("（经典版）") }
        listOf(online to "ACL4SSR", classic to "ACL4SSR 经典版").forEach { (list, header) ->
            group(list, header = header, key = { it.id }) { t ->
                val detail = (listOf("${t.groups.size} 个分组") + t.tags.map { it.removePrefix("增强") }).joinToString(" · ")
                Row(t.title.removeSuffix("（经典版）"), detail, t.id == current) { choose(t) }
            }
        }
    }
}

@Composable
private fun AppRules() {
    val nav = LocalNavigator.current
    RuleList(
        "应用", { it.type == RuleType.PROCESS.key }, hint = "搜索应用名、包名或去向",
        empty = "还没有应用规则。\n点右上角，从已安装的应用里选。", onAdd = { nav.push { AppPicker() } },
        footer = "按应用包名识别。",
    )
}

@Composable
private fun DomainRules() {
    val nav = LocalNavigator.current
    RuleList(
        "域名和 IP", { it.type != RuleType.PROCESS.key }, hint = "搜索域名、IP 或去向",
        empty = "还没有规则。\n可以按域名、关键词、IP 段或端口添加。", onAdd = { nav.push { RuleEdit(null) } },
        footer = "从上到下匹配，先命中的生效。",
    )
}

@Composable
private fun RuleList(title: String, belongs: (CustomRule) -> Boolean, hint: String, empty: String, footer: String, onAdd: () -> Unit) {
    val repository = LocalRepository.current
    val nav = LocalNavigator.current
    val state by repository.state.observe()
    var query by rememberSaveable { mutableStateOf("") }
    val q = query.trim()
    val list = state.rules.customRules.filter(belongs)
    val shown = if (q.isEmpty()) list else list.filter { Rules.matches(it, policyTitle(it.policy), q) }
    Screen(
        title, onBack = { nav.pop() }, action = { TextAction("添加", onClick = onAdd) },
        search = if (list.isEmpty()) null else { { SearchField(query, { query = it }, hint) } },
    ) {
        if (list.isNotEmpty() && q.isEmpty()) {
            val lost = list.count { it.policy !in repository.catalog.blocking && Scheme.isMissing(state.rules, it.policy) }
            rows({
                Cell(
                    "批量调整去向", subtitle = if (lost > 0) "$lost 条的分组不在当前方案里，暂时走主分组" else null, subtitleColor = palette.orange,
                    titleColor = palette.accent, chevron = true,
                ) { nav.push { BatchPolicy(belongs) } }
            })
        }
        if (list.isEmpty()) item { EmptyText(empty) }
        else if (shown.isEmpty()) item { EmptyText("没有找到，说明还没加过。") }
        else group(shown, key = { it.id }, footer = footer, inset = if (list.first().type == RuleType.PROCESS.key) 66.dp else 16.dp) { rule ->
            val isApp = rule.type == RuleType.PROCESS.key
            Cell(
                rule.label.ifEmpty { rule.value },
                subtitle = "${policyLabel(state.rules, rule.policy)} · " + if (isApp) rule.value else RuleType.of(rule.type)?.title ?: rule.type,
                subtitleColor = if (rule.enabled) policyColor(state.rules, rule.policy) else palette.secondary,
                subtitleLines = 1,
                leading = if (isApp) { { AppIcon(rule.value) } } else null,
                trailing = {
                    Toggle(rule.enabled, { on ->
                        repository.updateRules { c -> c.copy(customRules = c.customRules.map { if (it.id == rule.id) it.copy(enabled = on) else it }) }
                    })
                },
            ) { nav.push { RuleEdit(rule.id) } }
        }
    }
}

@Composable
fun RuleEdit(id: String?, initialType: RuleType = RuleType.SUFFIX) {
    val repository = LocalRepository.current
    val nav = LocalNavigator.current
    val overlay = LocalOverlay.current
    val state by repository.state.observe()
    val old = remember { state.rules.customRules.firstOrNull { it.id == id } }
    var type by rememberSaveable { mutableStateOf(RuleType.of(old?.type ?: "") ?: initialType) }
    var value by rememberSaveable { mutableStateOf(old?.value.orEmpty()) }
    var policy by rememberSaveable { mutableStateOf(old?.policy ?: Policy.PROXY) }
    val normalized = Rules.normalize(type, value)

    fun save() {
        val rule = CustomRule(
            old?.id ?: UUID.randomUUID().toString(), type.key, normalized ?: return, policy, old?.enabled ?: true,
            if (old?.type == type.key && old.value == normalized) old.label else "",
        )
        repository.updateRules { c ->
            if (old == null) c.copy(customRules = c.customRules.filterNot { it.type == rule.type && it.value == rule.value } + rule)
            else c.copy(customRules = c.customRules.map { if (it.id == rule.id) rule else it })
        }
        nav.pop()
    }

    Screen(
        if (old == null) "添加规则" else "编辑规则", onBack = { nav.pop() },
        action = { TextAction("完成", enabled = normalized != null) { save() } },
    ) {
        rows({
            Cell("匹配方式", value = type.title, chevron = true) {
                overlay.sheet("匹配方式", RuleType.entries.map { t -> Option(t.title, t == type) { type = t } })
            }
        })
        rows(
            { Field(value, { value = it }, type.hint, Modifier.fillMaxWidth().padding(cellPadding, 12.dp), singleLine = type != RuleType.PROCESS) },
            footer = if (value.isNotBlank() && normalized == null) "格式不对，应该是：${type.hint}" else "${type.key} 规则",
        )
        rows(
            { Cell("流量去向", value = policyTitle(policy), chevron = true) { overlay.pickPolicy(state.rules, policy) { policy = it } } },
            footer = if (policy == Policy.PROXY) "跟随当前方案的主分组：${mainGroupName(state.rules)}"
            else missingNote(state.rules, policy, repository.catalog.blocking),
        )
        if (old != null) {
            rows({
                Cell("删除规则", titleColor = palette.red) {
                    repository.updateRules { c: RuleConfig -> c.copy(customRules = c.customRules.filter { it.id != id }) }
                    nav.pop()
                }
            })
        }
    }
}
