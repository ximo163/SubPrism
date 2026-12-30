package app.subprism.core

import kotlinx.serialization.Serializable

/** 策略名。除下面三个固定值外，其余都是策略组的名字。 */
object Policy {
    /** “走代理”：生成时换成当前方案的主策略组，因此换方案后仍然有效。 */
    const val PROXY = "@proxy"
    const val DIRECT = "DIRECT"
    const val REJECT = "REJECT"
    val builtIn = listOf(PROXY, DIRECT, REJECT)
}

/** 策略组成员：引用（别的组、DIRECT、REJECT）或按节点名匹配的正则，二选一。 */
@Serializable
data class Member(val ref: String? = null, val filter: String? = null)

@Serializable
data class PolicyGroup(
    val name: String,
    val type: String = "select",
    val members: List<Member> = emptyList(),
    val url: String? = null,
    val interval: Int? = null,
    val tolerance: Int? = null,
    val userCreated: Boolean = false,
)

/** 一个规则集条目：内置规则文件（path）或单条内联规则（inline，如 GEOIP,CN）。 */
@Serializable
data class RuleSetRef(
    val policy: String,
    val path: String? = null,
    val inline: String? = null,
    val enabled: Boolean = true,
    val userAdded: Boolean = false,
) {
    val key: String get() = path ?: "[]$inline"
}

@Serializable
data class CustomRule(
    val id: String,
    val type: String,
    val value: String,
    val policy: String = Policy.PROXY,
    val enabled: Boolean = true,
    /** 仅用于显示，例如按应用分流时的应用名。 */
    val label: String = "",
)

@Serializable
data class RuleConfig(
    /** 方案 id；[Scheme.ORIGINAL] 表示保留机场自带的分组和规则。 */
    val templateId: String = Scheme.ORIGINAL,
    val customRules: List<CustomRule> = emptyList(),
    val ruleSets: List<RuleSetRef> = emptyList(),
    val groups: List<PolicyGroup> = emptyList(),
    val finalPolicy: String = Policy.PROXY,
) {
    val keepsOriginal: Boolean get() = templateId == Scheme.ORIGINAL
}

@Serializable
data class Template(
    val id: String,
    val title: String,
    val tags: List<String>,
    val groups: List<PolicyGroup>,
    val ruleSets: List<RuleSetRef>,
    val final: String,
)

@Serializable
data class RuleSetInfo(
    val path: String,
    val name: String,
    val source: String,
    val count: Int,
    val note: String = "",
)

@Serializable
data class Catalog(val templates: List<Template>, val ruleSets: List<RuleSetInfo>) {
    /** 各方案里用来拦截的分组（默认成员最终是 REJECT），例如“🛑 广告拦截”。同名分组在各方案里含义一致。 */
    val blocking: Set<String> by lazy {
        templates.flatMap { t ->
            val groups = t.groups.associateBy { it.name }
            groups.keys.filter { name ->
                generateSequence(name) { groups[it]?.members?.firstOrNull()?.ref }.take(groups.size + 1).last() == Policy.REJECT
            }
        }.toSet()
    }
}

@Serializable
data class Traffic(val used: Long, val total: Long, val expireAt: Long = 0) {
    val left: Long get() = (total - used).coerceAtLeast(0)

    /** 剩余比例，0 到 1；机场没给总量时为 null，不画余量条。 */
    val leftRatio: Float? get() = if (total > 0) (left.toFloat() / total).coerceAtMost(1f) else null

    companion object {
        /** 解析 subscription-userinfo 响应头：upload=1; download=2; total=3; expire=秒 */
        fun parse(header: String?): Traffic? {
            val map = header.orEmpty().split(';').mapNotNull {
                val (k, v) = it.split('=', limit = 2).takeIf { p -> p.size == 2 } ?: return@mapNotNull null
                k.trim().lowercase() to (v.trim().toDoubleOrNull()?.toLong() ?: return@mapNotNull null)
            }.toMap()
            val total = map["total"] ?: return null
            return Traffic((map["upload"] ?: 0) + (map["download"] ?: 0), total, (map["expire"] ?: 0) * 1000)
        }
    }
}
