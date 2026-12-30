package app.subprism.data

import android.annotation.SuppressLint
import app.subprism.core.Traffic
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLDecoder
import java.security.cert.X509Certificate
import javax.net.ssl.HostnameVerifier
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext
import javax.net.ssl.X509TrustManager

/** 以 Clash 客户端的身份拉取订阅，应对机场对请求头的校验。 */
object Fetcher {
    const val DEFAULT_USER_AGENT = "ClashForAndroid/2.5.12"

    /** 有的机场按客户端决定下发格式和节点种类，换一个标识可能拿到不同内容。 */
    val userAgents = listOf(
        DEFAULT_USER_AGENT, "ClashMetaForAndroid/2.11.39", "clash.meta", "clash-verge/v2.2.3", "v2rayN/7.8",
    )

    class Response(val body: String, val title: String?, val traffic: Traffic?)

    /** 每次往返都记进 [exchanges]，包括跳转和失败的。 */
    fun fetch(url: String, userAgent: String, ignoreCertificate: Boolean, exchanges: MutableList<Exchange> = mutableListOf()): Response {
        val headers = listOf(Header("User-Agent", userAgent), Header("Accept", "*/*"), Header("Connection", "close"))
        var current = URL(url)
        repeat(6) {
            val c = current.openConnection() as HttpURLConnection
            val started = System.nanoTime()
            var exchange = Exchange(current.toString(), headers)
            try {
                c.connectTimeout = 15_000
                c.readTimeout = 30_000
                c.instanceFollowRedirects = false // 系统实现不跟随 http 与 https 之间的跳转，这里自己处理
                headers.forEach { c.setRequestProperty(it.name, it.value) }
                if (ignoreCertificate && c is HttpsURLConnection) trustAll(c)
                val code = c.responseCode
                exchange = exchange.copy(
                    status = code, statusText = c.responseMessage.orEmpty(), responseHeaders = responseHeaders(c),
                    size = c.contentLengthLong.coerceAtLeast(0),
                )
                val location = c.getHeaderField("Location")
                if (code in 300..399 && location != null) {
                    current = URL(current, location)
                    return@repeat
                }
                if (code != 200) {
                    // 机场常在这里说明原因，例如订阅什么时候开放
                    val body = c.errorStream?.let(::readStart) ?: ByteArray(0)
                    exchange = exchange.copy(body = body.toString(Charsets.UTF_8), size = maxOf(exchange.size, body.size.toLong()))
                    throw IOException("机场返回 HTTP $code")
                }
                val bytes = c.inputStream.use { it.readBytes() }
                exchange = exchange.copy(size = bytes.size.toLong())
                return Response(
                    bytes.toString(Charsets.UTF_8),
                    title(c.getHeaderField("Content-Disposition")),
                    Traffic.parse(c.getHeaderField("Subscription-Userinfo")),
                )
            } finally {
                exchanges += exchange.copy(millis = (System.nanoTime() - started) / 1_000_000)
                c.disconnect()
            }
        }
        throw IOException("跳转次数过多")
    }

    /** 按服务器给的顺序，同名的各记一条。键为空的是状态行，X-Android- 开头的是系统自己加的，都不算。 */
    private fun responseHeaders(c: HttpURLConnection): List<Header> =
        generateSequence(0) { it + 1 }.map { c.getHeaderFieldKey(it) to c.getHeaderField(it) }.takeWhile { it.second != null }
            .mapNotNull { (name, value) -> name?.takeUnless { it.startsWith("X-Android-") }?.let { Header(it, value) } }.toList()

    /** 读错误内容的开头。可能很大，不全读进内存；中途断开就留下已读到的，不能盖过原来的错误。 */
    private fun readStart(input: InputStream): ByteArray {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(4096)
        runCatching {
            input.use {
                while (out.size() < BODY_LIMIT) {
                    val n = it.read(buffer, 0, minOf(buffer.size, BODY_LIMIT - out.size()))
                    if (n < 0) break
                    out.write(buffer, 0, n)
                }
            }
        }
        return out.toByteArray()
    }

    private fun title(disposition: String?): String? {
        val value = disposition ?: return null
        Regex("""filename\*=(?:UTF-8|utf-8)''([^;]+)""").find(value)?.let {
            return runCatching { URLDecoder.decode(it.groupValues[1].replace("+", "%2B"), "UTF-8") }.getOrNull()
        }
        return Regex("""filename="?([^";]+)""").find(value)?.groupValues?.get(1)
    }

    /** 仅在用户为某个订阅打开“忽略证书错误”时使用。 */
    private fun trustAll(c: HttpsURLConnection) {
        val manager = @SuppressLint("CustomX509TrustManager") object : X509TrustManager {
            @SuppressLint("TrustAllX509TrustManager")
            override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) = Unit
            @SuppressLint("TrustAllX509TrustManager")
            override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) = Unit
            override fun getAcceptedIssuers() = emptyArray<X509Certificate>()
        }
        c.sslSocketFactory = SSLContext.getInstance("TLS").apply { init(null, arrayOf(manager), null) }.socketFactory
        c.hostnameVerifier = @SuppressLint("BadHostnameVerifier") HostnameVerifier { _, _ -> true }
    }
}
