package app.subprism.core

import org.snakeyaml.engine.v2.api.DumpSettings
import org.snakeyaml.engine.v2.api.LoadSettings
import org.snakeyaml.engine.v2.api.lowlevel.Compose
import org.snakeyaml.engine.v2.api.lowlevel.Present
import org.snakeyaml.engine.v2.api.lowlevel.Serialize
import org.snakeyaml.engine.v2.common.FlowStyle
import org.snakeyaml.engine.v2.common.ScalarStyle
import org.snakeyaml.engine.v2.nodes.MappingNode
import org.snakeyaml.engine.v2.nodes.Node
import org.snakeyaml.engine.v2.nodes.NodeTuple
import org.snakeyaml.engine.v2.nodes.ScalarNode
import org.snakeyaml.engine.v2.nodes.SequenceNode
import org.snakeyaml.engine.v2.nodes.Tag

/**
 * 全程在节点树上操作，不转成 Kotlin 对象：机场写的 `password: 0123`、`short-id: 1e5` 这类值
 * 一旦按类型解析再写回就会变样，保留原节点才能原样透传。
 */
object Yaml {
    // 缓冲区必须装得下全文：snakeyaml-engine 2.9 在 emoji 恰好跨越缓冲区边界时会数组越界
    private fun settings(text: String) =
        LoadSettings.builder().setCodePointLimit(64 * 1024 * 1024).setBufferSize(text.length + 16).build()
    private val dump = DumpSettings.builder().setWidth(1_000_000).build()

    fun parse(text: String): Node? = runCatching { Compose(settings(text)).composeString(text).orElse(null) }.getOrNull()

    fun parseMapping(text: String): MappingNode? = parse(text) as? MappingNode

    fun write(node: Node): String = Present(dump).emitToString(Serialize(dump).serializeOne(node).iterator())

    fun of(value: Any): Node = when (value) {
        is Node -> value
        // 字符串一律加双引号，避免像 1_000 这样的密码被 Clash 当成数字
        is String -> ScalarNode(Tag.STR, value, ScalarStyle.DOUBLE_QUOTED)
        is Int -> ScalarNode(Tag.INT, value.toString(), ScalarStyle.PLAIN)
        is Boolean -> ScalarNode(Tag.BOOL, value.toString(), ScalarStyle.PLAIN)
        is List<*> -> SequenceNode(Tag.SEQ, value.map { of(it!!) }, FlowStyle.AUTO)
        is Map<*, *> -> mapping(value.map { (k, v) -> key(k as String) to of(v!!) })
        else -> error("unsupported ${value::class}")
    }

    private fun key(name: String) = ScalarNode(Tag.STR, name, ScalarStyle.PLAIN)

    private fun mapping(entries: List<Pair<Node, Node>>, style: FlowStyle = FlowStyle.BLOCK) =
        MappingNode(Tag.MAP, entries.map { NodeTuple(it.first, it.second) }, style)

    /** 复制映射：去掉 [drop] 里的键，再把 [put] 追加到末尾。 */
    fun edit(node: MappingNode, drop: Set<String>, put: List<Pair<String, Node>> = emptyList()): MappingNode {
        val kept = node.value.filter { (it.keyNode as? ScalarNode)?.value !in drop }.map { it.keyNode to it.valueNode }
        return mapping(kept + put.map { key(it.first) to it.second }, node.flowStyle)
    }

    /** 替换某个键的值，保持键的顺序。 */
    fun replace(node: MappingNode, name: String, value: Node): MappingNode =
        mapping(node.value.map { it.keyNode to if ((it.keyNode as? ScalarNode)?.value == name) value else it.valueNode }, node.flowStyle)

    fun block(items: List<Node>) = SequenceNode(Tag.SEQ, items, FlowStyle.BLOCK)
}

/** 取值时会顺着 `<<` 合并键查找。 */
operator fun MappingNode.get(name: String): Node? {
    value.firstOrNull { (it.keyNode as? ScalarNode)?.value == name }?.let { return it.valueNode }
    return value.filter { (it.keyNode as? ScalarNode)?.value == "<<" }.firstNotNullOfOrNull { t ->
        when (val v = t.valueNode) {
            is MappingNode -> v[name]
            is SequenceNode -> v.value.filterIsInstance<MappingNode>().firstNotNullOfOrNull { it[name] }
            else -> null
        }
    }
}

fun MappingNode.text(name: String): String? = (this[name] as? ScalarNode)?.value
fun MappingNode.items(name: String): List<Node> = (this[name] as? SequenceNode)?.value.orEmpty()
fun MappingNode.keys(name: String): List<String> =
    (this[name] as? MappingNode)?.value.orEmpty().mapNotNull { (it.keyNode as? ScalarNode)?.value }
