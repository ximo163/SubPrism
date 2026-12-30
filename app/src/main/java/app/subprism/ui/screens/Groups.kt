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
import app.subprism.core.Member
import app.subprism.core.Policy
import app.subprism.core.PolicyGroup
import app.subprism.core.Scheme
import app.subprism.ui.LocalRepository
import app.subprism.ui.kit.Cell
import app.subprism.ui.kit.CheckCircle
import app.subprism.ui.kit.Field
import app.subprism.ui.kit.LocalNavigator
import app.subprism.ui.kit.LocalOverlay
import app.subprism.ui.kit.Option
import app.subprism.ui.kit.Screen
import app.subprism.ui.kit.TextAction
import app.subprism.ui.kit.cellPadding
import app.subprism.ui.kit.group
import app.subprism.ui.kit.palette
import app.subprism.ui.kit.rows
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val types = listOf(
    "select" to "手动选择", "url-test" to "自动选最快", "fallback" to "故障转移", "load-balance" to "负载均衡",
)

private fun typeTitle(type: String) = types.firstOrNull { it.first == type }?.second ?: type

@Composable
fun Groups() {
    val repository = LocalRepository.current
    val nav = LocalNavigator.current
    val state by repository.state.collectAsState()
    val rules = state.rules
    Screen("策略组", onBack = { nav.pop() }, action = { TextAction("新建") { nav.push { GroupEdit(null) } } }) {
        val (mine, builtIn) = rules.groups.partition { it.userCreated }
        if (mine.isNotEmpty()) group(mine, header = "我新建的", key = { it.name }) { GroupCell(it) }
        if (builtIn.isNotEmpty()) {
            group(builtIn, header = "方案自带", key = { it.name }, footer = "匹配不到节点的分组不会写进配置。") { GroupCell(it) }
        }
        if (rules.keepsOriginal) item {
            EmptyText("当前保留机场原规则，机场自带的分组会原样使用。\n\n想把某些流量固定到一部分节点，可以新建分组，例如只含日本节点。")
        }
    }
}

@Composable
private fun GroupCell(group: PolicyGroup) {
    val nav = LocalNavigator.current
    Cell(group.name, value = typeTitle(group.type), chevron = true) { nav.push { GroupEdit(group.name) } }
}

@Composable
private fun GroupEdit(original: String?) {
    val repository = LocalRepository.current
    val nav = LocalNavigator.current
    val overlay = LocalOverlay.current
    val state by repository.state.collectAsState()
    val rules = state.rules
    val old = remember { rules.groups.firstOrNull { it.name == original } }
    var name by remember { mutableStateOf(old?.name.orEmpty()) }
    var type by remember { mutableStateOf(old?.type ?: "select") }
    var filter by remember { mutableStateOf(old?.members?.mapNotNull { it.filter }?.joinToString("|") ?: "") }
    val refs = remember { mutableStateListOf<String>().apply { addAll(old?.members.orEmpty().mapNotNull { it.ref }) } }
    val regex = runCatching { Regex(filter) }.getOrNull()

    val nodes by produceState(emptyList<String>()) {
        value = withContext(Dispatchers.IO) {
            state.subscriptions.flatMap { s -> runCatching { repository.cached(s.id) }.getOrNull()?.names.orEmpty() }.distinct()
        }
    }
    val matched = if (filter.isEmpty() || regex == null) emptyList() else nodes.filter { regex.containsMatchIn(it) }

    fun problem(group: PolicyGroup): String? = when {
        group.name.isEmpty() -> "请填写名称"
        ',' in group.name -> "名称里不能有逗号"
        group.name in Policy.builtIn -> "这个名称是保留字，换一个吧"
        group.name != original && rules.groups.any { it.name == group.name } -> "已经有同名的分组了"
        regex == null -> "节点筛选的正则写错了"
        group.members.isEmpty() -> "至少填写节点筛选，或勾选一个成员"
        Scheme.hasCycle(rules.groups.filter { it.name != original }, group) -> "分组之间不能互相包含"
        else -> null
    }

    fun save() {
        // 原有成员保持原来的先后顺序（决定默认选中谁），新增的接在后面
        val wanted = refs.map { Member(ref = it) } + listOfNotNull(filter.takeIf { it.isNotEmpty() }?.let { Member(filter = it) })
        val group = (old ?: PolicyGroup(name.trim(), userCreated = true)).copy(name = name.trim(), type = type, members = wanted)
        problem(group)?.let { return overlay.alert("还不能保存", it) }
        repository.updateRules { c ->
            if (old == null) c.copy(groups = c.groups + group)
            else Scheme.renameGroup(c, old.name, group.name).let { r -> r.copy(groups = r.groups.map { if (it.name == group.name) group else it }) }
        }
        nav.pop()
    }

    Screen(
        if (old == null) "新建策略组" else "编辑策略组", onBack = { nav.pop() }, action = { TextAction("完成") { save() } },
    ) {
        rows(
            { Field(name, { name = it }, "例如：日本节点", Modifier.fillMaxWidth().padding(cellPadding, 12.dp)) },
            {
                Cell("选择方式", value = typeTitle(type), chevron = true) {
                    overlay.sheet("选择方式", types.map { (id, title) -> Option(title, id == type) { type = id } })
                }
            },
        )
        rows(
            { Field(filter, { filter = it }, "例如：日本|JP|东京", Modifier.fillMaxWidth().padding(cellPadding, 12.dp)) },
            if (filter != ".*") { { Cell("全部节点", titleColor = palette.accent) { filter = ".*" } } } else null,
            header = "按名称筛选节点",
            footer = when {
                regex == null -> "正则写错了"
                filter.isEmpty() -> "用竖线分隔多个关键词，支持正则。"
                nodes.isEmpty() -> "添加订阅后，这里会显示匹配到的节点。"
                else -> "匹配到 ${matched.size} 个：" + matched.take(5).joinToString("、") + if (matched.size > 5) "…" else ""
            },
        )
        val choices = (refs + listOf(Policy.DIRECT, Policy.REJECT) + rules.groups.map { it.name }).distinct().filter { it != original }
        group(choices, header = "其它可选项") { ref ->
            Cell(policyTitle(ref), trailing = { CheckCircle(ref in refs) }) { if (!refs.remove(ref)) refs += ref }
        }
        if (old != null) {
            rows({
                Cell("删除策略组", titleColor = palette.red) {
                    overlay.confirm("删除“${old.name}”？", "指向它的规则会改走主分组。", "删除", destructive = true) {
                        nav.pop()
                        repository.updateRules { c -> c.copy(groups = c.groups.filter { it.name != old.name }) }
                    }
                }
            })
        }
    }
}
