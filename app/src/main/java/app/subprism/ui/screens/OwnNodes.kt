package app.subprism.ui.screens

import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.subprism.core.OwnNodes
import app.subprism.core.text
import app.subprism.ui.LocalRepository
import app.subprism.ui.kit.Cell
import app.subprism.ui.kit.Field
import app.subprism.ui.kit.LocalNavigator
import app.subprism.ui.kit.LocalOverlay
import app.subprism.ui.kit.Screen
import app.subprism.ui.kit.TextAction
import app.subprism.ui.kit.cellPadding
import app.subprism.ui.kit.group
import app.subprism.ui.kit.palette
import app.subprism.ui.kit.rows
import app.subprism.ui.onIo
import kotlinx.coroutines.launch
import org.snakeyaml.engine.v2.nodes.MappingNode

private const val UNKNOWN =
    "还没认出节点。支持 ss、ssr、vmess、vless、trojan、hysteria2、tuic、anytls 的分享链接，每行一条；其它协议请粘贴 Clash 格式的节点。"

private fun clipboard(context: Context): String =
    (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager)
        .primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty().trim()

/** 粘贴订阅网址或节点的输入框，下方列出认出来的节点。[found] 为空表示内容是网址或还没填。 */
fun LazyListScope.sourceInput(
    context: Context, text: String, found: OwnNodes.Found?, header: String, hint: String, footer: String?, onChange: (String) -> Unit,
) {
    // 网址里的空白和换行都是复制时带进来的；节点则靠换行分隔
    fun change(value: String) = onChange(if (OwnNodes.isUrl(value)) value.filterNot(Char::isWhitespace) else value)
    val nodes = found?.proxies.orEmpty()
    rows(
        {
            Field(
                text, ::change, hint, Modifier.fillMaxWidth().padding(cellPadding, 12.dp),
                singleLine = false, keyboard = KeyboardOptions(keyboardType = KeyboardType.Uri, autoCorrectEnabled = false),
            )
        },
        when {
            text.isEmpty() -> { { Cell("粘贴", titleColor = palette.accent) { change(clipboard(context)) } } }
            nodes.isNotEmpty() -> { { Cell("再粘贴一条", titleColor = palette.accent) { change(text.trimEnd() + "\n" + clipboard(context)) } } }
            else -> null
        },
        header = header,
        footer = if (found != null && nodes.isEmpty()) UNKNOWN else footer,
    )
    if (nodes.isNotEmpty()) group(
        nodes, header = "认出 ${nodes.size} 个节点",
        footer = found?.skipped?.takeIf { it > 0 }?.let { "另有 $it 处没认出来，不会添加。" },
    ) { NodeCell(it) }
}

@Composable
fun NodeCell(node: MappingNode, onClick: (() -> Unit)? = null) =
    Cell(node.text("name")!!, subtitle = node.text("server"), subtitleLines = 1, value = node.text("type"), chevron = onClick != null, onClick = onClick)

/** 往自建订阅里加节点。 */
@Composable
fun NodeAdd(id: String) {
    val repository = LocalRepository.current
    val nav = LocalNavigator.current
    val overlay = LocalOverlay.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var text by rememberSaveable { mutableStateOf("") }
    val found = remember(text) { if (text.isBlank()) null else OwnNodes.read(text) }
    Screen(
        "添加节点", onBack = { nav.pop() },
        action = {
            TextAction("完成", enabled = !found?.proxies.isNullOrEmpty()) {
                scope.launch {
                    onIo { runCatching { repository.editNodes(id) { it + found!!.proxies } } }
                        .fold({ nav.pop() }, { overlay.alert("保存失败", it.message.orEmpty()) })
                }
            }
        },
    ) {
        sourceInput(context, text, found, "节点", "ss://… 或 vmess://…", "可以一次粘贴多条，不同协议混着也行。") { text = it }
    }
}

/** 换了服务器地址或端口时直接改；其余参数由服务端决定，变了就重新粘贴。 */
@Composable
fun NodeEdit(id: String, node: MappingNode) {
    val repository = LocalRepository.current
    val nav = LocalNavigator.current
    val overlay = LocalOverlay.current
    val scope = rememberCoroutineScope()
    val original = node.text("name")!!
    val oldPort = node.text("port")
    var name by remember { mutableStateOf(original) }
    var server by remember { mutableStateOf(node.text("server").orEmpty()) }
    var port by remember { mutableStateOf(oldPort.orEmpty()) }

    fun change(edit: (List<MappingNode>) -> List<MappingNode>) {
        scope.launch {
            onIo { runCatching { repository.editNodes(id, edit) } }.fold({ nav.pop() }, { overlay.alert("还不能保存", it.message.orEmpty()) })
        }
    }

    fun save() {
        val number = port.toIntOrNull()
        when {
            name.isBlank() -> overlay.alert("还不能保存", "请填写名称")
            server.isBlank() -> overlay.alert("还不能保存", "请填写服务器地址")
            oldPort != null && number !in 1..65535 -> overlay.alert("还不能保存", "端口应为 1 到 65535")
            else -> change { all ->
                require(name.trim() == original || all.none { it.text("name") == name.trim() }) { "已经有同名的节点了" }
                all.map { if (it.text("name") == original) OwnNodes.edit(it, name.trim(), server, if (oldPort == null) null else number) else it }
            }
        }
    }

    Screen("编辑节点", onBack = { nav.pop() }, action = { TextAction("完成") { save() } }) {
        rows(
            { Field(name, { name = it }, "例如：东京", Modifier.fillMaxWidth().padding(cellPadding, 12.dp)) },
            header = "名称",
            footer = "策略组按名称筛选节点。名称里带上地区，例如“日本”，就会归入方案里对应的地区分组。",
        )
        rows(
            {
                Field(
                    server, { v -> server = v.filterNot { it.isWhitespace() || it == '[' || it == ']' } }, "域名或 IP",
                    Modifier.fillMaxWidth().padding(cellPadding, 12.dp), keyboard = KeyboardOptions(keyboardType = KeyboardType.Uri, autoCorrectEnabled = false),
                )
            },
            header = "服务器",
        )
        if (oldPort != null) rows(
            {
                Field(
                    port, { v -> port = v.filter(Char::isDigit) }, "443", Modifier.fillMaxWidth().padding(cellPadding, 12.dp),
                    keyboard = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
            },
            header = "端口",
        )
        rows(
            { Cell("协议", value = node.text("type")) },
            footer = "密码、加密方式等有变化时，删除这个节点，再粘贴新的链接。",
        )
        rows({
            Cell("删除节点", titleColor = palette.red) {
                overlay.confirm("删除“$original”？", "节点信息只存在这台手机上，删除后要重新粘贴链接才能找回。", "删除", destructive = true) {
                    change { all ->
                        require(all.size > 1) { "这是最后一个节点。整个订阅都不要了，请在订阅详情里删除订阅。" }
                        all.filter { it.text("name") != original }
                    }
                }
            }
        })
    }
}

/** 自建订阅只有名称可改，节点在“节点”页里维护。 */
@Composable
fun OwnEdit(id: String) {
    val repository = LocalRepository.current
    val nav = LocalNavigator.current
    var name by rememberSaveable { mutableStateOf(repository.subscription(id)?.name.orEmpty()) }
    Screen(
        "编辑订阅", onBack = { nav.pop() },
        action = { TextAction("完成", enabled = name.isNotBlank()) { repository.rename(id, name.trim()); nav.pop() } },
    ) {
        rows({ Field(name, { name = it }, "名称", Modifier.fillMaxWidth().padding(cellPadding, 12.dp)) }, header = "名称")
    }
}
