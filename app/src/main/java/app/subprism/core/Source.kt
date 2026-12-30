package app.subprism.core

import org.snakeyaml.engine.v2.nodes.MappingNode
import org.snakeyaml.engine.v2.nodes.ScalarNode

/** 解析后的机场订阅。[root] 是机场给的完整配置；分享链接类订阅没有配置，为空映射。 */
class Source(val root: MappingNode, val proxies: List<MappingNode>, val providers: List<String>) {
    val names: List<String> get() = proxies.map { it.text("name")!! }

    companion object {
        /** 内容不是有效订阅时抛出 [IllegalArgumentException]，消息可直接给用户看。 */
        fun parse(content: String): Source {
            val text = content.removePrefix("\uFEFF")
            val root = Yaml.parseMapping(text)
            if (root != null) {
                val proxies = root.items("proxies").filterIsInstance<MappingNode>().filter { it.text("name") != null }
                val providers = root.keys("proxy-providers")
                if (proxies.isNotEmpty() || providers.isNotEmpty()) return Source(root, unique(proxies), providers)
            }
            val links = ShareLinks.parse(text).map { Yaml.of(it) as MappingNode }
            require(links.isNotEmpty()) {
                if (text.isBlank()) "机场返回了空内容" else "机场返回的内容里没有节点，可以换一个客户端标识再试"
            }
            return Source(Yaml.of(emptyMap<String, Any>()) as MappingNode, unique(links), emptyList())
        }

        /** 重名节点会让 Clash 拒绝整份配置，从第二个起加序号。 */
        internal fun unique(proxies: List<MappingNode>): List<MappingNode> {
            val used = mutableSetOf<String>()
            return proxies.map { p ->
                val name = p.text("name")!!
                val free = freeName(name, used)
                used += free
                if (free == name) p else Yaml.replace(p, "name", Yaml.of(free))
            }
        }

        fun freeName(name: String, used: Set<String>): String =
            if (name !in used) name else generateSequence(2) { it + 1 }.map { "$name $it" }.first { it !in used }
    }
}

internal val MappingNode.ruleLines: List<String>
    get() = items("rules").mapNotNull { (it as? ScalarNode)?.value?.trim()?.takeIf(String::isNotEmpty) }
