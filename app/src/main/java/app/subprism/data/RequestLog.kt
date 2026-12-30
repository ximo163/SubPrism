package app.subprism.data

import app.subprism.core.ShareLinks
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/** 响应内容最多保留的开头长度（字符数）。 */
const val BODY_LIMIT = 8 * 1024

/** 最多保留的记录条数。 */
private const val KEEP = 100

@Serializable
data class Header(val name: String, val value: String)

/** 一次 HTTP 往返；跟随跳转时一次拉取有多个。没有收到响应时 status 为 null。 */
@Serializable
data class Exchange(
    val url: String,
    val requestHeaders: List<Header>,
    val status: Int? = null,
    val statusText: String = "",
    val responseHeaders: List<Header> = emptyList(),
    /** 响应内容的开头部分，最多 [BODY_LIMIT] 个字符。拉取成功的不保存，里面全是节点密码。 */
    val body: String = "",
    /** 响应内容的实际字节数。 */
    val size: Long = 0,
    val millis: Long = 0,
)

/** 一次拉取的记录。error 是给用户看的原因，成功时为 null；exception 是原始异常，便于深究。 */
@Serializable
data class RequestLog(
    val id: String,
    val time: Long,
    val subscriptionId: String,
    val subscription: String,
    val exchanges: List<Exchange>,
    val error: String? = null,
    val exception: String? = null,
)

/** 最后一次往返的状态码。 */
val RequestLog.status: Int? get() = exchanges.lastOrNull()?.status

class RequestLogs(private val file: File) {
    private val json = Json { ignoreUnknownKeys = true }
    private val serializer = ListSerializer(RequestLog.serializer())

    private val mutable = MutableStateFlow(load())
    val state: StateFlow<List<RequestLog>> = mutable.asStateFlow()

    /** 文件损坏或不存在时当作空，不能因为日志出问题影响拉取。 */
    private fun load(): List<RequestLog> = runCatching {
        if (!file.exists()) emptyList() else json.decodeFromString(serializer, file.readText())
    }.getOrDefault(emptyList())

    /** 先写临时文件再换上，中途失败不会损坏原来的内容；失败只丢这条日志。 */
    private fun write(list: List<RequestLog>) {
        runCatching {
            val temp = File.createTempFile(file.name, null, file.parentFile)
            temp.writeText(json.encodeToString(serializer, list))
            Files.move(temp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
    }

    @Synchronized
    private fun update(change: (List<RequestLog>) -> List<RequestLog>) {
        val list = change(mutable.value)
        write(list)
        mutable.value = list
    }

    fun add(log: RequestLog) = update { (listOf(log) + it).take(KEEP) }
    fun clear() = update { emptyList() }

    /** 订阅删除后，它的地址不该继续留在日志里。 */
    fun forget(subscriptionId: String) = update { all -> all.filter { it.subscriptionId != subscriptionId } }
}

/** 地址里的查询参数，名称和值做 percent-decode；没有查询参数时为空。 */
fun Exchange.params(): List<Header> =
    url.substringBefore('#').substringAfter('?', "").split('&').filter { it.isNotEmpty() }.map {
        Header(ShareLinks.pctDecode(it.substringBefore('=')), ShareLinks.pctDecode(it.substringAfter('=', "")))
    }

// ---------- 隐藏密钥 ----------

private val sensitiveHeaders = setOf("cookie", "set-cookie", "authorization")
private val urls = Regex("""https?://[^\s"'<>]+""", RegexOption.IGNORE_CASE)

/** 够长、又不像普通单词的一段，按密钥对待；带点的是为了盖住 JWT。宁可多藏，不可漏掉。 */
private val token = Regex("[A-Za-z0-9_.~=%+-]{16,}")

/** 隐藏一个地址（可以是相对地址）里的用户信息、参数值和像密钥的部分，域名和参数名保留。[hide] 登记原文并返回替代文字。 */
private fun maskUrl(url: String, hide: (String) -> String): String {
    fun maskIfToken(s: String) = if (token.matches(s)) hide(s) else s
    val address = url.substringBefore('#')
    val path = address.substringBefore('?')
    val scheme = if ("://" in path) path.substringBefore("://") + "://" else ""
    val masked = path.removePrefix(scheme).split('/').mapIndexed { i, part ->
        when {
            i > 0 || scheme.isEmpty() -> maskIfToken(part)
            '@' in part -> {
                val user = part.substringBeforeLast('@')
                user.split(':').forEach { hide(it) } // 密码单独出现在别处时也要盖住
                hide(user) + "@" + part.substringAfterLast('@')
            }
            else -> part
        }
    }.joinToString("/")
    val query = address.substringAfter('?', "").split('&').joinToString("&") {
        val value = it.substringAfter('=', "")
        if (value.isEmpty()) maskIfToken(it) else it.substringBefore('=') + "=" + hide(value)
    }
    return scheme + masked + (if ('?' in address) "?$query" else "") + url.removePrefix(address)
}

/**
 * 整条记录的纯文本，用于复制。
 * [hideSecrets] 时隐藏所有地址里的密钥、Cookie 等头的值，以及它们（长度不小于 6）在全文其它位置的出现；
 * 更短的只在原处隐藏，否则会误伤普通文字。
 */
fun RequestLog.text(hideSecrets: Boolean): String {
    val secrets = mutableSetOf<String>()
    fun hide(raw: String): String {
        secrets += raw
        secrets += ShareLinks.pctDecode(raw)
        return "***"
    }
    fun clean(s: String) = if (hideSecrets) urls.replace(s) { maskUrl(it.value, ::hide) } else s
    fun line(h: Header) = "${h.name}: " + when {
        !hideSecrets -> h.value
        h.name.lowercase() in sensitiveHeaders -> hide(h.value)
        h.name.equals("Location", ignoreCase = true) -> maskUrl(h.value, ::hide) // 可能是相对地址
        else -> clean(h.value)
    }
    val text = buildString {
        appendLine(subscription)
        appendLine("时间：" + SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.CHINA).format(Date(time)))
        appendLine("结果：" + (error ?: "成功"))
        if (exception != null) appendLine("异常：" + clean(exception))
        exchanges.forEachIndexed { i, e ->
            appendLine()
            if (exchanges.size > 1) appendLine("—— 第 ${i + 1} 次请求 ——")
            appendLine("GET " + clean(e.url))
            e.requestHeaders.forEach { appendLine(line(it)) }
            appendLine()
            appendLine(if (e.status == null) "没有收到响应" else "HTTP ${e.status} ${e.statusText}".trim() + "（${e.size} 字节，${e.millis} 毫秒）")
            e.responseHeaders.forEach { appendLine(line(it)) }
            if (e.body.isNotEmpty()) {
                appendLine()
                appendLine(clean(e.body))
            }
        }
    }
    // 收齐以后再统一盖一遍：密钥可能出现在比它的地址更早的地方。先换长的，免得被短的拆开
    return secrets.filter { it.length >= 6 }.sortedByDescending { it.length }.fold(text) { t, s -> t.replace(s, "***") }
}
