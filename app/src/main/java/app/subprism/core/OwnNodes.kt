package app.subprism.core

import org.snakeyaml.engine.v2.nodes.MappingNode
import org.snakeyaml.engine.v2.nodes.SequenceNode

/** 自己搭建的节点。保存成只有 proxies 的 Clash 配置，与机场订阅的缓存同一格式，后面的流程完全共用。 */
object OwnNodes {
    /** [skipped] 是没认出来的行数（或 Clash 格式里不完整的节点数）。 */
    class Found(val proxies: List<MappingNode>, val skipped: Int)

    private val link = Regex("(vmess|vless|trojan|hysteria2|hy2|tuic|anytls|ssr|ss)://.*", RegexOption.IGNORE_CASE)

    /** 是一个订阅网址，而不是节点。 */
    fun isUrl(text: String): Boolean {
        val lines = text.lines().filter { "://" in it }
        return lines.size == 1 && lines[0].trim().let { it.startsWith("http://", true) || it.startsWith("https://", true) }
    }

    /** 从粘贴的内容里找节点：分享链接（每行一条，协议可以混着，前面可以带说明文字）、整体 base64，或 Clash 格式的节点。 */
    fun read(text: String): Found {
        clash(text)?.let { all ->
            val good = all.filter { n -> listOf("name", "type", "server").all { !n.text(it).isNullOrBlank() } }
            return Found(good, all.size - good.size)
        }
        val lines = text.lines().map(String::trim).filter(String::isNotEmpty)
        if (lines.none { "://" in it }) {
            val all = ShareLinks.parse(text)
            return Found(all.map(::node), if (all.isEmpty()) lines.size else 0)
        }
        val each = lines.map { ShareLinks.parse(link.find(it)?.value ?: it) }
        return Found(each.flatten().map(::node), each.count { it.isEmpty() })
    }

    /** 完整配置、proxies 片段、节点列表或单个节点都认；不是 Clash 格式时返回空。 */
    private fun clash(text: String): List<MappingNode>? = when (val root = Yaml.parse(text)) {
        is MappingNode -> when {
            root["proxies"] != null -> root.items("proxies").filterIsInstance<MappingNode>()
            root["type"] != null && root["server"] != null -> listOf(root)
            else -> null
        }
        is SequenceNode -> root.value.filterIsInstance<MappingNode>().ifEmpty { null }
        else -> null
    }

    private fun node(link: Map<String, Any>) = Yaml.of(link) as MappingNode

    fun write(proxies: List<MappingNode>): String = Yaml.write(Yaml.of(mapOf("proxies" to Yaml.block(Source.unique(proxies)))))

    /** 改名称、服务器或端口，其余参数原样保留。 */
    fun edit(node: MappingNode, name: String, server: String, port: Int?): MappingNode {
        val renamed = Yaml.replace(Yaml.replace(node, "name", Yaml.of(name)), "server", Yaml.of(server))
        return if (port == null) renamed else Yaml.replace(renamed, "port", Yaml.of(port))
    }
}
