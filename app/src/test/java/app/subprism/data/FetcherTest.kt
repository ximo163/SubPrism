package app.subprism.data

import java.io.IOException
import java.net.ServerSocket
import kotlin.concurrent.thread
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class FetcherTest {

    /** 本机假服务器：逐个处理连接，[respond] 按请求路径给出响应原文。 */
    private class Server(respond: (String) -> String) {
        val socket = ServerSocket(0)
        val url = "http://127.0.0.1:${socket.localPort}"

        init {
            thread(isDaemon = true) {
                while (!socket.isClosed) {
                    val client = runCatching { socket.accept() }.getOrNull() ?: break
                    runCatching {
                        client.use { c ->
                            c.soTimeout = 5_000
                            val reader = c.getInputStream().bufferedReader()
                            val request = generateSequence { reader.readLine() }.takeWhile { it.isNotEmpty() }.toList()
                            val path = request.firstOrNull()?.split(' ')?.getOrNull(1).orEmpty()
                            val bytes = respond(path).toByteArray()
                            c.getOutputStream().apply {
                                write(bytes)
                                flush()
                            }
                        }
                    }
                }
            }
        }

        fun close() = socket.close()
    }

    private fun reply(status: String, body: String, headers: List<String> = emptyList()): String {
        val head = listOf("HTTP/1.1 $status", "Content-Length: ${body.toByteArray().size}", "Connection: close") + headers
        return head.joinToString("\r\n") + "\r\n\r\n" + body
    }

    private fun withServer(respond: (String) -> String, block: (Server) -> Unit) {
        val server = Server(respond)
        try {
            block(server)
        } finally {
            server.close()
        }
    }

    private fun fetchThrows(url: String, exchanges: MutableList<Exchange>): IOException {
        return assertThrows(IOException::class.java) { Fetcher.fetch(url, Fetcher.DEFAULT_USER_AGENT, false, exchanges) }
    }

    @Test
    fun `错误状态码记录说明内容`() {
        withServer({ reply("400 Bad Request", "订阅已关闭，请联系机场", listOf("Content-Type: text/plain; charset=utf-8")) }) { server ->
            val exchanges = mutableListOf<Exchange>()
            val e = fetchThrows(server.url, exchanges)
            assertEquals("机场返回 HTTP 400", e.message)
            val exchange = exchanges.single()
            assertEquals(400, exchange.status)
            assertEquals("Bad Request", exchange.statusText)
            assertEquals("订阅已关闭，请联系机场", exchange.body)
            assertEquals("订阅已关闭，请联系机场".toByteArray().size.toLong(), exchange.size)
            assertTrue(exchange.responseHeaders.any { it.name.equals("Content-Type", ignoreCase = true) })
            assertTrue(exchange.requestHeaders.any { it.name == "User-Agent" && it.value == Fetcher.DEFAULT_USER_AGENT })
        }
    }

    @Test
    fun `跳转两次的往返都有记录`() {
        withServer({ path ->
            when (path) {
                "/" -> reply("302 Found", "", listOf("Location: /second"))
                "/second" -> reply("302 Found", "", listOf("Location: /final"))
                else -> reply("200 OK", "节点内容")
            }
        }) { server ->
            val exchanges = mutableListOf<Exchange>()
            val response = Fetcher.fetch(server.url, Fetcher.DEFAULT_USER_AGENT, false, exchanges)
            assertEquals("节点内容", response.body)
            assertEquals(3, exchanges.size)
            assertEquals(listOf(302, 302, 200), exchanges.map { it.status })
            assertEquals("${server.url}/second", exchanges[1].url)
            // 跳转的 Location 头完整记录
            assertTrue(exchanges[0].responseHeaders.any { it.name.equals("Location", ignoreCase = true) && it.value == "/second" })
        }
    }

    @Test
    fun `连不上时有一条 status 为 null 的记录`() {
        val port = ServerSocket(0).use { it.localPort } // 拿到一个空闲端口再放开，连它必失败
        val exchanges = mutableListOf<Exchange>()
        fetchThrows("http://127.0.0.1:$port/sub", exchanges)
        val exchange = exchanges.single()
        assertNull(exchange.status)
        assertTrue(exchange.requestHeaders.isNotEmpty())
    }

    @Test
    fun `成功的返回值不变`() {
        val body = "ss://example#节点"
        withServer({ reply("200 OK", body, listOf("Subscription-Userinfo: upload=0; download=100; total=1000; expire=2000000000")) }) { server ->
            val exchanges = mutableListOf<Exchange>()
            val response = Fetcher.fetch(server.url, "clash-verge/v2.2.3", false, exchanges)
            assertEquals(body, response.body)
            assertEquals(1000L, response.traffic?.total)
            val exchange = exchanges.single()
            assertEquals(200, exchange.status)
            // 成功的内容不保存，但大小要记
            assertEquals("", exchange.body)
            assertEquals(body.toByteArray().size.toLong(), exchange.size)
        }
    }

    @Test
    fun `响应头同名多值各记一条`() {
        withServer({ reply("400 Bad Request", "x", listOf("X-Dup: 1", "X-Dup: 2")) }) { server ->
            val exchanges = mutableListOf<Exchange>()
            fetchThrows(server.url, exchanges)
            val dup = exchanges.single().responseHeaders.filter { it.name.equals("X-Dup", ignoreCase = true) }
            assertEquals(2, dup.size)
        }
    }

    @Test
    fun `读到一半断开也有记录`() {
        withServer({ "HTTP/1.1 200 OK\r\nTransfer-Encoding: chunked\r\n\r\n10\r\nabc" }) { server ->
            val exchanges = mutableListOf<Exchange>()
            fetchThrows(server.url, exchanges)
            assertEquals(200, exchanges.single().status)
        }
    }

    @Test
    fun `错误内容很长时只读开头`() {
        val big = "x".repeat(BODY_LIMIT * 2)
        withServer({ reply("500 Internal Server Error", big) }) { server ->
            val exchanges = mutableListOf<Exchange>()
            fetchThrows(server.url, exchanges)
            val exchange = exchanges.single()
            assertTrue(exchange.body.length <= BODY_LIMIT)
            assertEquals(big.toByteArray().size.toLong(), exchange.size) // Content-Length 给出真实大小
        }
    }
}
