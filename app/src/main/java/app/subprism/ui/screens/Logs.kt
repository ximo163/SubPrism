package app.subprism.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import app.subprism.data.Exchange
import app.subprism.data.RequestLog
import app.subprism.data.params
import app.subprism.data.status
import app.subprism.data.text
import app.subprism.ui.LocalRepository
import app.subprism.ui.kit.Cell
import app.subprism.ui.kit.Label
import app.subprism.ui.kit.LocalNavigator
import app.subprism.ui.kit.LocalOverlay
import app.subprism.ui.kit.Option
import app.subprism.ui.kit.Screen
import app.subprism.ui.kit.TextAction
import app.subprism.ui.kit.Type
import app.subprism.ui.kit.cellPadding
import app.subprism.ui.kit.group
import app.subprism.ui.kit.palette
import app.subprism.ui.kit.rows
import app.subprism.ui.observe
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private fun second(time: Long): String = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.CHINA).format(Date(time))

/** 列表里用的一行结论。 */
private fun resultOf(log: RequestLog): String = when {
    log.error == null -> "成功"
    log.status == null -> "没有响应"
    log.status == 200 -> "内容有问题" // 收到了，但不完整或认不出节点
    else -> "HTTP ${log.status}"
}

/** 每次拉取的记录列表。 */
@Composable
fun Logs() {
    val repository = LocalRepository.current
    val nav = LocalNavigator.current
    val overlay = LocalOverlay.current
    val logs by repository.logs.state.observe()
    Screen(
        "请求日志", onBack = { nav.pop() },
        action = if (logs.isNotEmpty()) {
            {
                TextAction("清空") {
                    overlay.confirm("清空请求日志？", "所有拉取记录都会被删除。", "清空", destructive = true) { repository.logs.clear() }
                }
            }
        } else null,
    ) {
        if (logs.isEmpty()) {
            item { EmptyText("还没有记录。\n拉取订阅后，这里会显示每次请求的详细内容。") }
        } else {
            group(logs, key = { it.id }) { log ->
                Cell(
                    log.subscription,
                    subtitle = "${second(log.time)} · ${resultOf(log)}",
                    subtitleColor = if (log.error != null) palette.red else palette.secondary,
                    chevron = true,
                ) { nav.push { LogDetail(log.id) } }
            }
        }
    }
}

/** 名称小字在上、值在下，长值完整显示，可长按选择。 */
@Composable
private fun KeyValue(name: String, value: String, mono: Boolean = false) {
    Column(Modifier.fillMaxWidth().padding(cellPadding, 9.dp)) {
        Label(name, style = Type.caption, color = palette.secondary)
        SelectionContainer {
            Label(value, Modifier.padding(top = 1.dp), style = if (mono) Type.sub.copy(fontFamily = FontFamily.Monospace) else Type.sub)
        }
    }
}

/** 一次拉取的完整内容：请求和响应的全部细节。 */
@Composable
fun LogDetail(id: String) {
    val repository = LocalRepository.current
    val nav = LocalNavigator.current
    val overlay = LocalOverlay.current
    val context = LocalContext.current
    val logs by repository.logs.state.observe()
    // 详情打开期间记录被清空时，仍显示进入时的内容
    val initial = remember { repository.logs.state.value.firstOrNull { it.id == id } }
    val log = logs.firstOrNull { it.id == id } ?: initial ?: return

    fun copy(hideSecrets: Boolean) {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("SubPrism", log.text(hideSecrets)))
        overlay.toast("已复制")
    }

    Screen(
        "请求详情", onBack = { nav.pop() },
        action = {
            TextAction("复制") {
                overlay.sheet(
                    "订阅地址等同于密码，发给别人时请隐藏密钥。",
                    listOf(
                        Option("隐藏密钥后复制") { copy(true) },
                        Option("完整复制") { copy(false) },
                    ),
                )
            }
        },
    ) {
        val total = log.exchanges.sumOf { it.millis }
        rows(
            { KeyValue("订阅", log.subscription) },
            { KeyValue("时间", second(log.time)) },
            { KeyValue("耗时", "$total 毫秒") },
            { KeyValue("结果", log.error ?: "成功") },
            if (log.exception != null) { { KeyValue("异常", log.exception!!) } } else null,
        )
        log.exchanges.forEachIndexed { i, e ->
            exchangeRows(e, log.exchanges.size > 1, i, log.error == null)
        }
    }
}

private fun LazyListScope.exchangeRows(exchange: Exchange, numbered: Boolean, index: Int, success: Boolean) {
    val header = if (numbered) "第 ${index + 1} 次请求" else "请求"
    rows(
        { KeyValue("请求地址", "GET ${exchange.url}", mono = true) },
        header = header,
    )
    val params = exchange.params()
    if (params.isNotEmpty()) group(params, header = "参数") { KeyValue(it.name, it.value, mono = true) }
    group(exchange.requestHeaders, header = "请求头", footer = "系统还会自动加上 Host 和 Accept-Encoding。") { KeyValue(it.name, it.value, mono = true) }
    rows(
        {
            if (exchange.status == null) KeyValue("状态", "没有收到响应")
            else KeyValue("状态", "HTTP ${exchange.status} ${exchange.statusText}".trim())
        },
        if (exchange.status != null) { { KeyValue("大小", "${bytes(exchange.size)}（${exchange.size} 字节）") } } else null,
        { KeyValue("耗时", "${exchange.millis} 毫秒") },
        header = "响应",
    )
    if (exchange.responseHeaders.isNotEmpty()) group(exchange.responseHeaders, header = "响应头") { KeyValue(it.name, it.value, mono = true) }
    if (exchange.status != null) rows(
        {
            if (exchange.body.isNotEmpty()) {
                val truncated = exchange.size > exchange.body.toByteArray(Charsets.UTF_8).size.toLong()
                Column(Modifier.fillMaxWidth().padding(cellPadding, 9.dp)) {
                    if (truncated) {
                        Label("内容很长，只显示了开头", style = Type.caption, color = palette.secondary)
                    }
                    SelectionContainer {
                        BasicText(exchange.body, style = Type.caption.copy(fontFamily = FontFamily.Monospace, color = palette.text))
                    }
                }
            } else {
                KeyValue("内容", if (success) "拉取成功，内容含节点密码，没有保存" else "没有内容")
            }
        },
        header = "响应内容",
    )
}
