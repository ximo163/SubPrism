package app.subprism.data

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class RequestLogTest {

    @get:Rule
    val folder = TemporaryFolder()

    private fun file() = File(folder.root, "requests.json")

    private fun log(id: String) = RequestLog(id, 1_000_000L, "sub-$id", "订阅$id", emptyList())

    @Test
    fun `最多保留 100 条且新的在前`() {
        val logs = RequestLogs(file())
        repeat(120) { logs.add(log("l$it")) }
        val all = logs.state.value
        assertEquals(100, all.size)
        assertEquals("l119", all.first().id)
        assertEquals("l20", all.last().id)
    }

    @Test
    fun `重新打开文件后记录仍在`() {
        val f = file()
        RequestLogs(f).add(log("keep"))
        val reopened = RequestLogs(f)
        assertEquals(1, reopened.state.value.size)
        assertEquals("keep", reopened.state.value.single().id)
    }

    @Test
    fun `损坏的文件当作空`() {
        val f = file()
        f.writeText("这不是 json {")
        assertTrue(RequestLogs(f).state.value.isEmpty())
    }

    @Test
    fun `文件不存在时当作空`() {
        assertTrue(RequestLogs(File(folder.root, "没有.json")).state.value.isEmpty())
    }

    @Test
    fun `清空后记录为空且文件里也是空`() {
        val f = file()
        val logs = RequestLogs(f)
        logs.add(log("a"))
        logs.clear()
        assertTrue(logs.state.value.isEmpty())
        assertTrue(RequestLogs(f).state.value.isEmpty())
        assertTrue(f.exists())
    }

    @Test
    fun `删除订阅时只清掉它自己的记录`() {
        val logs = RequestLogs(file())
        logs.add(log("a"))
        logs.add(log("b"))
        logs.forget("sub-a")
        assertEquals(listOf("b"), logs.state.value.map { it.id })
    }

    private fun hidden(url: String, headers: List<Header> = emptyList(), body: String = "") = RequestLog(
        "x", 0, "s", "机场", listOf(Exchange(url, emptyList(), status = 302, responseHeaders = headers, body = body)),
    ).text(true)

    @Test
    fun `相对地址的跳转也要隐藏`() {
        val text = hidden("https://example.com/", listOf(Header("location", "/sub?token=ab12&type=clash")))
        assertTrue(text, text.contains("/sub?token=***&type=***"))
    }

    @Test
    fun `没有等号的密钥和带点的长令牌也要隐藏`() {
        val text = hidden("https://example.com/s/eyJhbGciOi.eyJzdWIiOjF9.c2ln/x?0123456789abcdef0123&clash")
        assertTrue(text, text.contains("https://example.com/s/***/x?***&clash"))
    }

    @Test
    fun `响应内容和其它响应头里的地址也要隐藏`() {
        val text = hidden(
            "https://example.com/", listOf(Header("Link", "<https://a.example.com/?k=xyz>; rel=next")),
            """<a href="https://user:pass12@b.example.com/?auth=q1">续费</a> 密码 pass12""",
        )
        assertTrue(text, text.contains("<https://a.example.com/?k=***>; rel=next"))
        assertTrue(text, text.contains("""<a href="https://***@b.example.com/?auth=***">续费</a> 密码 ***"""))
    }

    @Test
    fun `参数 percent 解码`() {
        val e = Exchange("https://example.com/sub?token=abc%20def&lang=%E4%B8%AD%E6%96%87", emptyList())
        assertEquals(listOf(Header("token", "abc def"), Header("lang", "中文")), e.params())
    }

    @Test
    fun `参数里的加号保持原样`() {
        val e = Exchange("https://example.com/?a=b+c", emptyList())
        assertEquals("b+c", e.params().single().value)
    }

    @Test
    fun `没有等号的参数值为空串`() {
        val e = Exchange("https://example.com/?flag&k=1", emptyList())
        assertEquals(listOf(Header("flag", ""), Header("k", "1")), e.params())
    }

    @Test
    fun `不合法的转义保持原文`() {
        val e = Exchange("https://example.com/?a=%zz%2&b=100%", emptyList())
        assertEquals("%zz%2", e.params()[0].value)
        assertEquals("100%", e.params()[1].value)
    }

    @Test
    fun `没有查询参数时为空`() {
        assertTrue(Exchange("https://example.com/path", emptyList()).params().isEmpty())
        assertTrue(Exchange("https://example.com", emptyList()).params().isEmpty())
        assertTrue(Exchange("https://example.com/#frag", emptyList()).params().isEmpty())
    }

    @Test
    fun `问号在片段里不算查询参数`() {
        assertTrue(Exchange("https://example.com/#a?b=c", emptyList()).params().isEmpty())
    }

    // ---------- 隐藏密钥 ----------

    private val url = "https://user%40x:pw%2B9@example.com/abcdefgh12345678/more?token=topsecret123456&lang=zh&empty=&flag"
    private val location = "https://example.com/redir/zzzzzzzzzzzzzzzz99?token=locsecret789"

    private fun secretLog(body: String = "") = RequestLog(
        id = "x", time = 1_704_067_200_000L, subscriptionId = "s", subscription = "机场A",
        exchanges = listOf(
            Exchange(
                url = url,
                requestHeaders = listOf(Header("User-Agent", "Clash"), Header("Cookie", "sessionid=cookiesecret999")),
                status = 302, statusText = "Found",
                responseHeaders = listOf(Header("Location", location), Header("Set-Cookie", "s=abc")),
                body = body, size = 100, millis = 12,
            ),
        ),
    )

    @Test
    fun `隐藏时查询参数的值全部换掉`() {
        val text = secretLog().text(true)
        assertFalse(text.contains("topsecret123456"))
        assertFalse(text.contains("locsecret789"))
        // 参数名保留，排查要用
        assertTrue(text.contains("token=***"))
        assertTrue(text.contains("lang=***"))
    }

    @Test
    fun `隐藏时用户信息换掉`() {
        val text = secretLog().text(true)
        assertFalse(text.contains("user%40x:pw%2B9"))
        assertTrue(text.contains("https://***@example.com"))
    }

    @Test
    fun `隐藏时像密钥的路径段换掉但域名和普通段保留`() {
        val text = secretLog().text(true)
        assertFalse(text.contains("abcdefgh12345678"))
        assertFalse(text.contains("zzzzzzzzzzzzzzzz99"))
        assertTrue(text.contains("example.com"))
        assertTrue(text.contains("/more"))
    }

    @Test
    fun `隐藏时 Cookie 和 Set-Cookie 的值换掉`() {
        val text = secretLog().text(true)
        assertFalse(text.contains("sessionid=cookiesecret999"))
        assertFalse(text.contains("s=abc"))
        assertTrue(text.contains("Cookie: ***"))
        assertTrue(text.contains("Set-Cookie: ***"))
    }

    @Test
    fun `密钥出现在响应内容里也换掉`() {
        val text = secretLog(body = "出错啦 token=topsecret123456 无效").text(true)
        assertFalse(text.contains("topsecret123456"))
        assertTrue(text.contains("出错啦 token=*** 无效"))
    }

    @Test
    fun `密钥出现在跳转地址里也换掉`() {
        val text = secretLog().text(true)
        assertFalse(text.contains("locsecret789"))
        // 跳转目标整体按地址隐藏，参数名保留
        assertTrue(text.contains("redir/***/?token=***") || text.contains("redir/***?token=***"))
    }

    @Test
    fun `解码后的密钥形式在其它位置也换掉`() {
        // user%40x:pw%2B9 解码后是 user@x:pw+9，出现在异常信息里也要盖住
        val withException = secretLog().copy(exception = "java.io.IOException: 用户 user@x:pw+9 被拒绝")
        val text = withException.text(true)
        assertFalse(text.contains("user@x:pw+9"))
        assertTrue(text.contains("用户 *** 被拒绝"))
    }

    @Test
    fun `密钥出现在订阅名里也换掉`() {
        val named = secretLog().copy(subscription = "我的 topsecret123456 机场")
        val text = named.text(true)
        assertFalse(text.contains("topsecret123456"))
        assertTrue(text.startsWith("我的 *** 机场"))
    }

    @Test
    fun `域名参数名和状态码不隐藏`() {
        val text = secretLog().text(true)
        assertTrue(text.contains("example.com"))
        assertTrue(text.contains("lang"))
        assertTrue(text.contains("302"))
    }

    @Test
    fun `不隐藏时内容完整`() {
        val log = secretLog(body = "响应原文")
        val text = log.text(false)
        assertTrue(text.contains(url))
        assertTrue(text.contains("topsecret123456"))
        assertTrue(text.contains("sessionid=cookiesecret999"))
        assertTrue(text.contains("响应原文"))
        assertTrue(text.contains(location))
    }

    @Test
    fun `短于六位的密钥不扩散但地址里照藏`() {
        val short = "abc1" // 4 位
        val log = RequestLog(
            id = "x", time = 0, subscriptionId = "s", subscription = "abc1",
            exchanges = listOf(Exchange("https://example.com/?k=$short", emptyList())),
        )
        val text = log.text(true)
        assertTrue(text.contains("k=***"))
        // 订阅名里的短密钥不替换——太短容易误伤普通文字
        assertTrue(text.startsWith("abc1"))
    }

    @Test
    fun `status 取最后一次往返的状态码`() {
        val log = RequestLog(
            id = "x", time = 0, subscriptionId = "s", subscription = "n",
            exchanges = listOf(
                Exchange("https://example.com/a", emptyList(), status = 302),
                Exchange("https://example.com/b", emptyList(), status = 400),
            ),
        )
        assertEquals(400, log.status)
        assertNull(log.copy(exchanges = emptyList()).status)
    }
}
