package app.subprism.core

/** 分流方案的切换与校验。 */
object Scheme {
    const val ORIGINAL = "original"

    /**
     * 换方案：模板带来的分组和规则集整体替换，用户自己加的（我的规则、自建分组、自选规则集）全部保留。
     * [template] 为 null 表示保留机场原规则。
     */
    fun apply(current: RuleConfig, template: Template?): RuleConfig {
        val groups = template?.groups.orEmpty()
        val ruleSets = template?.ruleSets.orEmpty()
        val names = groups.map { it.name }.toSet()
        val mine = current.ruleSets.filter { it.userAdded }
        val mineKeys = mine.map { it.key }.toSet()
        return current.copy(
            templateId = template?.id ?: ORIGINAL,
            groups = groups + current.groups.filter { it.userCreated && it.name !in names },
            ruleSets = mine + ruleSets.filter { it.key !in mineKeys },
            finalPolicy = template?.final ?: Policy.PROXY,
        )
    }

    /** [policy] 指向的分组不在当前方案里：换了方案，或分组被删除。机场原规则方案下，机场仍可能有同名分组。 */
    fun isMissing(config: RuleConfig, policy: String): Boolean =
        policy !in Policy.builtIn && config.groups.none { it.name == policy }

    /** 用户自己加的规则和规则集里，有多少项因分组不在而暂时走主分组。拦截用的分组不算，它们仍按拦截处理。 */
    fun lost(config: RuleConfig, blocking: Set<String>): Int =
        (config.customRules.map { it.policy } + config.ruleSets.filter { it.userAdded }.map { it.policy })
            .count { it !in blocking && isMissing(config, it) }

    /** 批量改去向。[keys] 是规则的 id 或规则集的 key。 */
    fun setPolicy(config: RuleConfig, keys: Set<String>, policy: String): RuleConfig = config.copy(
        customRules = config.customRules.map { if (it.id in keys) it.copy(policy = policy) else it },
        ruleSets = config.ruleSets.map { if (it.key in keys) it.copy(policy = policy) else it },
    )

    /** 把 [group] 存进 [groups] 后会不会出现互相引用的环（Clash 会拒绝加载）。 */
    fun hasCycle(groups: List<PolicyGroup>, group: PolicyGroup): Boolean {
        val byName = (groups.filter { it.name != group.name } + group).associateBy { it.name }
        fun reaches(from: String, seen: MutableSet<String>): Boolean =
            byName[from]?.members.orEmpty().mapNotNull { it.ref }.any {
                it == group.name || (seen.add(it) && reaches(it, seen))
            }
        return reaches(group.name, mutableSetOf())
    }

    /** 策略组改名后，同步所有引用它的地方。 */
    fun renameGroup(config: RuleConfig, old: String, new: String): RuleConfig {
        fun String.renamed() = if (this == old) new else this
        return config.copy(
            groups = config.groups.map { g ->
                g.copy(name = g.name.renamed(), members = g.members.map { it.copy(ref = it.ref?.renamed()) })
            },
            ruleSets = config.ruleSets.map { it.copy(policy = it.policy.renamed()) },
            customRules = config.customRules.map { it.copy(policy = it.policy.renamed()) },
            finalPolicy = config.finalPolicy.renamed(),
        )
    }
}
