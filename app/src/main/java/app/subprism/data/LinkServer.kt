package app.subprism.data

import java.io.OutputStream
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URLEncoder
import java.util.concurrent.Executors
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 本机链接服务：http://127.0.0.1:<端口>/<口令>，每次访问都现套规则。
 * 默认只监听回环地址，局域网里的其它设备访问不到，要用户打开才行；口令与 content:// 用的是同一个。
 */
class LinkServer(private val repository: Repository) {
    sealed interface State {
        data object Off : State
        data class On(val port: Int, val lan: Boolean) : State
        /** 端口被占用等原因导致监听失败。 */
        data class Failed(val port: Int) : State
    }

    private val mutable = MutableStateFlow<State>(State.Off)
    val state: StateFlow<State> = mutable.asStateFlow()

    private var socket: ServerSocket? = null
    private val workers = Executors.newCachedThreadPool()

    @Synchronized
    fun start(port: Int, lan: Boolean) {
        if (mutable.value == State.On(port, lan)) return
        stop()
        val server = bind(port, lan)
        socket = server
        mutable.value = if (server != null) State.On(port, lan) else State.Failed(port)
        if (server != null) workers.execute {
            while (!server.isClosed) runCatching {
                val client = server.accept()
                workers.execute { client.use { c -> runCatching { handle(c) } } }
            }
        }
    }

    @Synchronized
    fun stop() {
        socket?.close()
        socket = null
        mutable.value = State.Off
    }

    private fun handle(client: Socket) {
        if (!Lan.allows(client.inetAddress)) return
        client.soTimeout = 10_000
        val lines = generateSequence(client.getInputStream().bufferedReader()::readLine).takeWhile { it.isNotEmpty() }.toList()
        val (method, path) = lines.firstOrNull()?.split(' ')?.takeIf { it.size >= 2 } ?: return
        val out = client.getOutputStream()
        if (method != "GET" && method != "HEAD") return out.reply("405 Method Not Allowed", "只支持 GET")
        val token = path.substringBefore('?').trim('/')
        val yaml = try {
            val host = client.localAddress.takeIf { it is Inet4Address && !it.isLoopbackAddress }?.hostAddress
            repository.serve(token, host) ?: return out.reply("404 Not Found", "这份订阅不存在或已被删除")
        } catch (e: Exception) {
            return out.reply("502 Bad Gateway", "SubPrism：${e.message}")
        }
        val state = repository.state.value
        val sub = state.subscriptions.firstOrNull { it.token == token }
        val headers = buildList {
            sub?.traffic?.let { add("Subscription-Userinfo: upload=0; download=${it.used}; total=${it.total}; expire=${it.expireAt / 1000}") }
            sub?.name?.let { add("Content-Disposition: attachment; filename*=UTF-8''${URLEncoder.encode(it, "UTF-8").replace("+", "%20")}") }
            if (state.updateHours > 0) add("Profile-Update-Interval: ${state.updateHours}")
        }
        out.reply("200 OK", if (method == "HEAD") "" else yaml, headers)
    }

    private fun OutputStream.reply(status: String, body: String, headers: List<String> = emptyList()) {
        val bytes = body.toByteArray()
        val head = listOf("HTTP/1.1 $status", "Content-Type: text/plain; charset=utf-8", "Content-Length: ${bytes.size}", "Connection: close") + headers
        write((head.joinToString("\r\n") + "\r\n\r\n").toByteArray())
        write(bytes)
        flush()
    }

    companion object {
        const val DEFAULT_PORT = 18910

        fun url(port: Int, sub: Subscription, host: String = "127.0.0.1") = "http://$host:$port/${sub.token}"

        private fun bind(port: Int, lan: Boolean): ServerSocket? = runCatching {
            ServerSocket().apply {
                reuseAddress = true
                bind(if (lan) InetSocketAddress(port) else InetSocketAddress(InetAddress.getByName("127.0.0.1"), port))
            }
        }.getOrNull()

        /** 从 [current] 往后找一个能用的端口。 */
        fun freePort(current: Int, lan: Boolean): Int =
            (current + 1..current + 200).firstOrNull { it <= 65535 && bind(it, lan)?.close() != null }
                ?: ServerSocket(0).use { it.localPort }
    }
}
