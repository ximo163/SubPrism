package app.subprism.data

import android.annotation.SuppressLint
import app.subprism.core.Traffic
import java.io.IOException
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

    fun fetch(url: String, userAgent: String, ignoreCertificate: Boolean): Response {
        var current = URL(url)
        repeat(6) {
            val c = current.openConnection() as HttpURLConnection
            try {
                c.connectTimeout = 15_000
                c.readTimeout = 30_000
                c.instanceFollowRedirects = false // 系统实现不跟随 http 与 https 之间的跳转，这里自己处理
                c.setRequestProperty("User-Agent", userAgent)
                c.setRequestProperty("Accept", "*/*")
                c.setRequestProperty("Connection", "close")
                if (ignoreCertificate && c is HttpsURLConnection) trustAll(c)
                val code = c.responseCode
                val location = c.getHeaderField("Location")
                if (code in 300..399 && location != null) {
                    current = URL(current, location)
                    return@repeat
                }
                if (code != 200) throw IOException("机场返回 HTTP $code")
                return Response(
                    c.inputStream.use { it.readBytes() }.toString(Charsets.UTF_8),
                    title(c.getHeaderField("Content-Disposition")),
                    Traffic.parse(c.getHeaderField("Subscription-Userinfo")),
                )
            } finally {
                c.disconnect()
            }
        }
        throw IOException("跳转次数过多")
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
