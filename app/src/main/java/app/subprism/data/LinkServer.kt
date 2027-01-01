package app.subprism.data

import java.io.OutputStream
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URLEncoder
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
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
        /** 本机地址监听成功。[lan] 是同时在监听的局域网地址，[failed] 是端口被别的应用占用的。 */
        data class On(val port: Int, val lan: Set<String> = emptySet(), val failed: Set<String> = emptySet()) : State
        /** 端口被占用等原因导致监听失败。 */
        data class Failed(val port: Int) : State
    }

    private val mutable = MutableStateFlow<State>(State.Off)
    val state: StateFlow<State> = mutable.asStateFlow()

    private val listeners = mutableMapOf<String, Listener>()
    private val workers = Executors.newCachedThreadPool()
    private val timer = Executors.newSingleThreadScheduledExecutor()
    private var watch: ScheduledFuture<*>? = null

    /** 在一个地址上接收连接。 */
    private inner class Listener(private val socket: ServerSocket) {
        private val acceptor = thread(isDaemon = true) {
            while (!socket.isClosed) runCatching {
                val client = socket.accept()
                workers.execute { client.use { c -> runCatching { handle(c) } } }
            }
        }

        /** 要等接收线程退出才算关完：它还停在 accept 里时，系统仍认为端口被占用，马上重新监听会失败。 */
        fun close() {
            socket.close()
            acceptor.join(1000)
        }
    }

    /**
     * 按当前设置监听，可重复调用。每个地址各用一个套接字，增减局域网地址时不影响本机的；
     * 也因此不会监听到 IPv6 的公网地址。
     */
    @Synchronized
    fun start() {
        val settings = repository.state.value
        val port = settings.port
        if ((mutable.value as? State.On)?.port != port) stop()
        val wanted = setOf(LOCAL) + if (settings.lan) Lan.addresses().filter(settings::listensOn).map { it.ip } else emptyList()
        (listeners.keys - wanted).forEach { listeners.remove(it)?.close() }
        (wanted - listeners.keys).forEach { ip -> bind(ip, port)?.let { listeners[ip] = Listener(it) } }
        if (LOCAL !in listeners) {
            stop()
            mutable.value = State.Failed(port)
            return
        }
        mutable.value = State.On(port, listeners.keys - LOCAL, wanted - listeners.keys)
        // 换 Wi-Fi、开关热点没有统一的通知，隔几秒核对一次
        if (!settings.lan) stopWatching()
        else if (watch == null) watch = timer.scheduleWithFixedDelay({ runCatching { check() } }, 3, 3, TimeUnit.SECONDS)
    }

    @Synchronized
    private fun check() { if (mutable.value is State.On) start() }

    private fun stopWatching() {
        watch?.cancel(false)
        watch = null
    }

    @Synchronized
    fun stop() {
        stopWatching()
        listeners.values.forEach { it.close() }
        listeners.clear()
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

        /** 本机地址，只有这台手机自己能访问。 */
        const val LOCAL = "127.0.0.1"

        fun url(port: Int, sub: Subscription, host: String = LOCAL) = "http://$host:$port/${sub.token}"

        private fun bind(ip: String, port: Int): ServerSocket? {
            val socket = ServerSocket()
            return runCatching {
                socket.reuseAddress = true
                socket.bind(InetSocketAddress(InetAddress.getByName(ip), port))
                socket
            }.onFailure { socket.close() }.getOrNull()
        }

        /** 从 [current] 往后找一个在所有地址上都能用的端口。 */
        fun freePort(current: Int): Int =
            (current + 1..current + 200).firstOrNull { it <= 65535 && bind("0.0.0.0", it)?.close() != null }
                ?: ServerSocket(0).use { it.localPort }
    }
}
