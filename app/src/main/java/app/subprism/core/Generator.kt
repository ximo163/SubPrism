package app.subprism.core

import org.snakeyaml.engine.v2.nodes.MappingNode
import org.snakeyaml.engine.v2.nodes.Node
import org.snakeyaml.engine.v2.nodes.ScalarNode

/** 订阅 + 分流规则 → Clash 配置。[loadRules] 按路径读取内置规则文件，[blocking] 是各方案里用来拦截的分组名。 */
class Generator(private val blocking: () -> Set<String> = { emptySet() }, private val loadRules: (String) -> List<String>) {

    /** 最终配置里的一条规则。[from] 说明它的来历，供预览时核对。 */
    class FinalRule(val text: String, val from: String)

    class Result(val yaml: String, val rules: List<FinalRule>)

    /** [host] 是局域网里来取配置的设备所访问的本机地址。 */
    fun generate(source: Source, config: RuleConfig, host: String? = null): Result {
        val original = if (config.keepsOriginal) source.root.items("proxy-groups").filterIsInstance<MappingNode>() else emptyList()
        val originalNames = original.mapNotNull { it.text("name") }

        // 和分组撞名的节点要改名；机场自己的分组引用着节点名，保留原规则时机场已保证不撞
        val wanted = config.groups.filter { it.name !in originalNames }
        val reserved = wanted.map { it.name }.toSet() + setOf("DIRECT", "REJECT")
        val taken = (reserved + source.names).toMutableSet()
        val renamed = mutableMapOf<String, String>()
        val proxies = source.proxies.map { p ->
            val name = p.text("name")!!
            if (name !in reserved) p else {
                val free = Source.freeName(name, taken).also { taken += it }
                renamed[name] = free
                Yaml.replace(p, "name", Yaml.of(free))
            }
        }
        val nodeNames = proxies.map { it.text("name")!! }

        val main = when {
            originalNames.isNotEmpty() -> originalMain(source.root, originalNames)
            else -> config.groups.firstOrNull { !it.userCreated }?.name ?: DEFAULT_GROUP
        }
        val needsDefault = main == DEFAULT_GROUP && wanted.none { it.name == DEFAULT_GROUP } && originalNames.isEmpty()
        val candidates = if (needsDefault) {
            listOf(PolicyGroup(DEFAULT_GROUP, members = listOf(Member(filter = ".*")))) + wanted
        } else wanted

        val resolved = resolve(candidates, nodeNames, source.providers.isNotEmpty(), originalNames.toSet(), main)
        val groups = original.map { g -> if (renamed.isEmpty()) g else renameMembers(g, renamed) } +
            resolved.map { groupNode(it, source.providers) }
        require(groups.isNotEmpty()) { "当前方案的分组在这份订阅里都匹配不到节点" }

        val policies = originalNames.toSet() + resolved.map { it.group.name } + setOf(Policy.DIRECT, Policy.REJECT)
        val fallback = if (main in policies) main else resolved.first().group.name
        // 换方案后，指向旧拦截分组的规则必须继续拦截，不能变成走代理
        fun policy(name: String) = if (name in policies) name else if (name in blocking()) Policy.REJECT else fallback

        val rules = arrayListOf(FinalRule(LOOPBACK, "SubPrism"))
        // 那台设备的 Clash 下次更新还要访问这个地址，同样不能送去代理节点
        if (host != null) rules += FinalRule("IP-CIDR,$host/32,DIRECT,no-resolve", "SubPrism")
        config.customRules.filter { it.enabled }.forEach { rules += FinalRule(Rules.line(it, policy(it.policy)), "我的规则") }
        config.ruleSets.filter { it.enabled }.forEach { set ->
            val target = policy(set.policy)
            val lines = set.inline?.let(::listOf) ?: loadRules(set.path!!)
            val from = set.path?.substringAfterLast('/') ?: "方案"
            lines.forEach { rules += FinalRule(Rules.withPolicy(it, target), from) }
        }
        val known = policies + nodeNames + EXTRA_POLICIES
        val kept = if (config.keepsOriginal) source.root.ruleLines.map { repair(it, known, fallback) } else emptyList()
        kept.forEach { rules += FinalRule(it, "机场") }
        if (kept.none { it.startsWith("MATCH,") }) rules += FinalRule("MATCH,${policy(config.finalPolicy)}", "兜底")

        // 机场的其它设置（dns、hosts、rule-providers……）原样保留，只换节点、分组和规则
        val head = Yaml.edit(
            source.root,
            drop = setOf("proxies", "proxy-groups", "rules", "Proxy", "Proxy Group", "Rule"),
            put = buildList {
                if (source.root["mode"] == null) add("mode" to Yaml.of("rule"))
                if (proxies.isNotEmpty()) add("proxies" to Yaml.block(proxies))
                add("proxy-groups" to Yaml.block(groups))
            },
        )
        val yaml = buildString {
            append(Yaml.write(head))
            append("rules:\n")
            rules.forEach { append("  - '").append(it.text.replace("'", "''")).append("'\n") }
        }
        return Result(yaml, rules)
    }

    /** 机场规则指向不存在的分组时改走主分组，否则 Clash 会拒绝整份配置。 */
    private fun repair(rule: String, known: Set<String>, fallback: String): String {
        val parts = rule.split(',').map(String::trim).toMutableList()
        if (parts[0] in LOGIC_RULES) return rule
        val i = if (parts[0] == "MATCH") 1 else 2
        if (i > parts.lastIndex || parts[i] in known) return rule
        parts[i] = fallback
        return parts.joinToString(",")
    }

    private class Resolved(val group: PolicyGroup, val names: List<String>, val providerFilter: String?)

    /**
     * 展开成员。匹配不到任何节点的分组会被整组去掉，引用它的地方也一并去掉，直到稳定；
     * 不学 subconverter 往空分组里塞 DIRECT，那会让本该走代理的流量悄悄直连。
     */
    private fun resolve(
        groups: List<PolicyGroup>, nodes: List<String>, hasProviders: Boolean, external: Set<String>, main: String,
    ): List<Resolved> {
        var alive = groups
        while (true) {
            val known = external + alive.map { it.name } + setOf(Policy.DIRECT, Policy.REJECT)
            val resolved = alive.mapNotNull { g ->
                val names = LinkedHashSet<String>()
                val filters = mutableListOf<String>()
                g.members.forEach { m ->
                    m.ref?.let { r -> (if (r == Policy.PROXY) main else r).takeIf { it in known && it != g.name }?.let(names::add) }
                    m.filter?.let { f ->
                        val regex = runCatching { Regex(f) }.getOrNull() ?: return@let
                        names += nodes.filter { regex.containsMatchIn(it) }
                        filters += f
                    }
                }
                val providerFilter = if (hasProviders && filters.isNotEmpty()) filters.joinToString("|") else null
                if (names.isEmpty() && providerFilter == null) null else Resolved(g, names.toList(), providerFilter)
            }
            if (resolved.size == alive.size) return resolved
            alive = resolved.map { it.group }
        }
    }

    private fun groupNode(r: Resolved, providers: List<String>): Node = Yaml.of(buildMap {
        put("name", r.group.name)
        put("type", r.group.type)
        if (r.names.isNotEmpty()) put("proxies", r.names)
        r.providerFilter?.let {
            put("use", providers)
            if (it != ".*") put("filter", it)
        }
        if (r.group.type != "select") {
            put("url", r.group.url ?: TEST_URL)
            put("interval", r.group.interval ?: 300)
            r.group.tolerance?.takeIf { r.group.type == "url-test" }?.let { put("tolerance", it) }
        }
    })

    private fun renameMembers(group: MappingNode, renamed: Map<String, String>): MappingNode {
        val members = group.items("proxies").map { n -> (n as? ScalarNode)?.value?.let(renamed::get)?.let(Yaml::of) ?: n }
        return if (group["proxies"] == null) group else Yaml.replace(group, "proxies", Yaml.block(members))
    }

    /** 机场的主分组：兜底规则指向的分组；没有就取第一个。 */
    private fun originalMain(root: MappingNode, names: List<String>): String =
        root.ruleLines.lastOrNull { it.startsWith("MATCH,") }?.split(',')?.getOrNull(1)?.trim()?.takeIf { it in names }
            ?: names.first()

    companion object {
        const val DEFAULT_GROUP = "🚀 节点选择"
        private val EXTRA_POLICIES = setOf("REJECT-DROP", "PASS", "COMPATIBLE", "GLOBAL")
        private val LOGIC_RULES = setOf("AND", "OR", "NOT", "SUB-RULE")
        /** Clash 拉取本机链接时也走自己的规则；没有这一条，请求会被送去代理节点而失败。 */
        const val LOOPBACK = "IP-CIDR,127.0.0.1/32,DIRECT,no-resolve"
        const val TEST_URL = "http://www.gstatic.com/generate_204"
    }
}
