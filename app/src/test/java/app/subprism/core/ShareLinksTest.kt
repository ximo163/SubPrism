package app.subprism.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64

class ShareLinksTest {

    private fun b64(s: String): String =
        Base64.getEncoder().encodeToString(s.toByteArray(Charsets.UTF_8))

    private fun b64UrlNoPad(s: String): String =
        Base64.getUrlEncoder().withoutPadding().encodeToString(s.toByteArray(Charsets.UTF_8))

    private fun parseOne(link: String): Map<String, Any> {
        val result = ShareLinks.parse(link)
        assertEquals("parse 应当恰好产出一个节点", 1, result.size)
        return result[0]
    }

    @Suppress("UNCHECKED_CAST")
    private fun nested(m: Map<String, Any>, key: String): Map<String, Any> =
        m[key] as Map<String, Any>

    // ---------- ss ----------

    @Test
    fun `ss SIP002 userinfo 为 base64`() {
        val userinfo = b64UrlNoPad("aes-256-gcm:pass+word/2")
        val m = parseOne("ss://$userinfo@example.com:8388#ss-node")
        assertEquals("ss-node", m["name"])
        assertEquals("ss", m["type"])
        assertEquals("example.com", m["server"])
        assertEquals(8388, m["port"])
        assertEquals("aes-256-gcm", m["cipher"])
        // 密码含 '+'：必须原样保留，不能变空格
        assertEquals("pass+word/2", m["password"])
        assertEquals(true, m["udp"])
    }

    @Test
    fun `ss SIP002 明文 userinfo percent 编码 且密码含加号和百分之二F`() {
        // method:password 明文做 percent-encode；密码 "ab+cd/ef" 里 '+' 原样出现、'/' 编成 %2F
        val m = parseOne("ss://chacha20-ietf-poly1305:ab+cd%2Fef@example.com:443")
        assertEquals("chacha20-ietf-poly1305", m["cipher"])
        assertEquals("ab+cd/ef", m["password"])
        // 没有 # 时名字回退 server:port
        assertEquals("example.com:443", m["name"])
    }

    @Test
    fun `ss 旧格式 整体 base64`() {
        val inner = "aes-128-gcm:secret@example.com:1080"
        val m = parseOne("ss://" + b64(inner) + "#old-ss")
        assertEquals("old-ss", m["name"])
        assertEquals("aes-128-gcm", m["cipher"])
        assertEquals("secret", m["password"])
        assertEquals("example.com", m["server"])
        assertEquals(1080, m["port"])
    }

    @Test
    fun `ss simple-obfs 插件`() {
        val userinfo = b64UrlNoPad("aes-256-gcm:pw")
        val link = "ss://$userinfo@example.com:8388?plugin=" +
            java.net.URLEncoder.encode("simple-obfs;obfs=http;obfs-host=cdn.example.com", "UTF-8")
        val m = parseOne(link)
        assertEquals("obfs", m["plugin"])
        val opts = nested(m, "plugin-opts")
        assertEquals("http", opts["mode"])
        assertEquals("cdn.example.com", opts["host"])
    }

    @Test
    fun `ss v2ray-plugin 插件`() {
        val userinfo = b64UrlNoPad("aes-256-gcm:pw")
        val link = "ss://$userinfo@example.com:8388?plugin=" +
            java.net.URLEncoder.encode("v2ray-plugin;host=h.example.com;path=/wsp;tls", "UTF-8")
        val m = parseOne(link)
        assertEquals("v2ray-plugin", m["plugin"])
        val opts = nested(m, "plugin-opts")
        assertEquals("websocket", opts["mode"])
        assertEquals("h.example.com", opts["host"])
        assertEquals("/wsp", opts["path"])
        assertEquals(true, opts["tls"])
    }

    // ---------- ssr ----------

    @Test
    fun `ssr 标准格式`() {
        val pass = b64UrlNoPad("ssr-pass")
        val remarks = b64UrlNoPad("ssr-节点")
        val obfsParam = b64UrlNoPad("obfs.example.com")
        val protoParam = b64UrlNoPad("proto-param-value")
        val inner = "example.com:443:origin:aes-256-cfb:http_simple:$pass/?" +
            "obfsparam=$obfsParam&protoparam=$protoParam&remarks=$remarks"
        val m = parseOne("ssr://" + b64UrlNoPad(inner))
        assertEquals("ssr-节点", m["name"])
        assertEquals("ssr", m["type"])
        assertEquals("example.com", m["server"])
        assertEquals(443, m["port"])
        assertEquals("aes-256-cfb", m["cipher"])
        assertEquals("ssr-pass", m["password"])
        assertEquals("http_simple", m["obfs"])
        assertEquals("origin", m["protocol"])
        assertEquals("obfs.example.com", m["obfs-param"])
        assertEquals("proto-param-value", m["protocol-param"])
    }

    // ---------- vmess ----------

    @Test
    fun `vmess ws 传输`() {
        val json = """{"v":"2","ps":"vmess-ws","add":"example.com","port":"443","id":"11111111-2222-3333-4444-555555555555","aid":"0","scy":"auto","net":"ws","type":"none","host":"cdn.example.com","path":"/ray","tls":"tls","sni":"cdn.example.com","alpn":"h2,http/1.1","fp":"chrome"}"""
        val m = parseOne("vmess://" + b64(json))
        assertEquals("vmess-ws", m["name"])
        assertEquals("vmess", m["type"])
        assertEquals(443, m["port"])
        assertEquals("11111111-2222-3333-4444-555555555555", m["uuid"])
        assertEquals(0, m["alterId"])
        assertEquals("auto", m["cipher"])
        assertEquals(true, m["tls"])
        assertEquals("cdn.example.com", m["servername"])
        assertEquals("chrome", m["client-fingerprint"])
        assertEquals(listOf("h2", "http/1.1"), m["alpn"])
        assertEquals("ws", m["network"])
        val ws = nested(m, "ws-opts")
        assertEquals("/ray", ws["path"])
        assertEquals("cdn.example.com", nested(ws, "headers")["Host"])
    }

    @Test
    fun `vmess tcp 加 type http 变 network http`() {
        val json = """{"ps":"vmess-http","add":"example.com","port":80,"id":"11111111-2222-3333-4444-555555555555","aid":0,"net":"tcp","type":"http","host":"a.example.com,b.example.com","path":"/v1","tls":""}"""
        val m = parseOne("vmess://" + b64(json))
        assertEquals("http", m["network"])
        val opts = nested(m, "http-opts")
        assertEquals(listOf("/v1"), opts["path"])
        assertEquals(listOf("a.example.com", "b.example.com"), nested(opts, "headers")["Host"])
        assertFalse(m.containsKey("tls"))
    }

    @Test
    fun `vmess h2 与 grpc`() {
        val h2json = """{"ps":"vmess-h2","add":"example.com","port":443,"id":"11111111-2222-3333-4444-555555555555","aid":0,"net":"h2","host":"h2.example.com","path":"/h2p","tls":"tls"}"""
        val h2 = parseOne("vmess://" + b64(h2json))
        assertEquals("h2", h2["network"])
        val h2opts = nested(h2, "h2-opts")
        assertEquals(listOf("h2.example.com"), h2opts["host"])
        assertEquals("/h2p", h2opts["path"])

        val grpcJson = """{"ps":"vmess-grpc","add":"example.com","port":443,"id":"11111111-2222-3333-4444-555555555555","aid":0,"net":"grpc","path":"svc-name","tls":"tls"}"""
        val grpc = parseOne("vmess://" + b64(grpcJson))
        assertEquals("grpc", grpc["network"])
        assertEquals("svc-name", nested(grpc, "grpc-opts")["grpc-service-name"])
    }

    // ---------- vless ----------

    @Test
    fun `vless reality 与 flow`() {
        val link = "vless://11111111-2222-3333-4444-555555555555@example.com:443" +
            "?security=reality&encryption=none&flow=xtls-rprx-vision&sni=www.example.com" +
            "&fp=chrome&pbk=publickey123&sid=ab12&type=tcp#vless-reality"
        val m = parseOne(link)
        assertEquals("vless-reality", m["name"])
        assertEquals("vless", m["type"])
        assertEquals(true, m["tls"])
        assertEquals("xtls-rprx-vision", m["flow"])
        assertEquals("www.example.com", m["servername"])
        assertEquals("chrome", m["client-fingerprint"])
        val ro = nested(m, "reality-opts")
        assertEquals("publickey123", ro["public-key"])
        assertEquals("ab12", ro["short-id"])
        // encryption=none 不应写出 encryption 键
        assertFalse(m.containsKey("encryption"))
    }

    @Test
    fun `vless ws 与 httpupgrade 与 xhttp`() {
        val ws = parseOne(
            "vless://11111111-2222-3333-4444-555555555555@example.com:443" +
                "?security=tls&type=ws&host=h.example.com&path=%2Fws&sni=example.com#n"
        )
        assertEquals("ws", ws["network"])
        assertEquals("/ws", nested(ws, "ws-opts")["path"])

        val hu = parseOne(
            "vless://11111111-2222-3333-4444-555555555555@example.com:443" +
                "?type=httpupgrade&host=h.example.com&path=%2Fhu#n"
        )
        assertEquals("ws", hu["network"])
        val huOpts = nested(hu, "ws-opts")
        assertEquals(true, huOpts["v2ray-http-upgrade"])
        assertEquals("/hu", huOpts["path"])

        val xh = parseOne(
            "vless://11111111-2222-3333-4444-555555555555@example.com:443" +
                "?type=xhttp&path=%2Fxh&host=x.example.com&mode=auto#n"
        )
        assertEquals("xhttp", xh["network"])
        val xopts = nested(xh, "xhttp-opts")
        assertEquals("/xh", xopts["path"])
        assertEquals("x.example.com", xopts["host"])
        assertEquals("auto", xopts["mode"])
    }

    // ---------- trojan ----------

    @Test
    fun `trojan ws 密码 percent 解码`() {
        // 密码 "p+ss/1" 编码为 p%2Bss%2F1
        val m = parseOne(
            "trojan://p%2Bss%2F1@example.com:443?sni=t.example.com&alpn=h2%2Chttp%2F1.1" +
                "&type=ws&host=h.example.com&path=%2Ftr&allowInsecure=1#trojan-node"
        )
        assertEquals("trojan-node", m["name"])
        assertEquals("p+ss/1", m["password"])
        assertEquals("t.example.com", m["sni"])
        assertEquals(listOf("h2", "http/1.1"), m["alpn"])
        assertEquals(true, m["skip-cert-verify"])
        assertEquals("ws", m["network"])
        assertEquals("/tr", nested(m, "ws-opts")["path"])
    }

    // ---------- hysteria2 ----------

    @Test
    fun `hysteria2 obfs 与 insecure`() {
        val m = parseOne(
            "hysteria2://password123@example.com:443?sni=hy.example.com&insecure=1" +
                "&obfs=salamander&obfs-password=obfskey&alpn=h3#hy2"
        )
        assertEquals("hysteria2", m["type"])
        assertEquals("password123", m["password"])
        assertEquals("hy.example.com", m["sni"])
        assertEquals(true, m["skip-cert-verify"])
        assertEquals("salamander", m["obfs"])
        assertEquals("obfskey", m["obfs-password"])
        assertEquals(listOf("h3"), m["alpn"])
    }

    @Test
    fun `hy2 别名与多端口写法`() {
        val mport = parseOne("hy2://pw@example.com:443?mport=443,5000-6000#n")
        assertEquals("hysteria2", mport["type"])
        assertEquals("443,5000-6000", mport["ports"])
        assertEquals(443, mport["port"])

        val inline = parseOne("hy2://pw@example.com:443,5000-6000#n")
        assertEquals("443,5000-6000", inline["ports"])
        assertEquals(443, inline["port"])
    }

    // ---------- tuic ----------

    @Test
    fun `tuic v5`() {
        val m = parseOne(
            "tuic://11111111-2222-3333-4444-555555555555:tuic-pass@example.com:443" +
                "?sni=tuic.example.com&alpn=h3&congestion_controller=bbr&udp_relay_mode=native" +
                "&allow_insecure=1#tuic-node"
        )
        assertEquals("tuic", m["type"])
        assertEquals("11111111-2222-3333-4444-555555555555", m["uuid"])
        assertEquals("tuic-pass", m["password"])
        assertEquals("tuic.example.com", m["sni"])
        assertEquals(listOf("h3"), m["alpn"])
        assertEquals("bbr", m["congestion-controller"])
        assertEquals("native", m["udp-relay-mode"])
        assertEquals(true, m["skip-cert-verify"])
    }

    // ---------- anytls ----------

    @Test
    fun `anytls`() {
        val m = parseOne(
            "anytls://anypass@example.com:8443?sni=a.example.com&insecure=1&fp=firefox&alpn=h2#at"
        )
        assertEquals("anytls", m["type"])
        assertEquals("anypass", m["password"])
        assertEquals(8443, m["port"])
        assertEquals("a.example.com", m["sni"])
        assertEquals(true, m["skip-cert-verify"])
        assertEquals("firefox", m["client-fingerprint"])
        assertEquals(listOf("h2"), m["alpn"])
    }

    // ---------- 通用行为 ----------

    @Test
    fun `整体 base64 包装的订阅`() {
        val inner = "ss://" + b64UrlNoPad("aes-256-gcm:pw1") + "@a.example.com:1001#n1\n" +
            "trojan://pw2@b.example.com:1002#n2\n"
        val result = ShareLinks.parse(b64(inner))
        assertEquals(2, result.size)
        assertEquals("n1", result[0]["name"])
        assertEquals("n2", result[1]["name"])
    }

    @Test
    fun `IPv6 主机去掉方括号`() {
        val m = parseOne("ss://" + b64UrlNoPad("aes-256-gcm:pw") + "@[::1]:443#v6")
        assertEquals("::1", m["server"])
        assertEquals(443, m["port"])
    }

    @Test
    fun `坏行跳过不影响好行`() {
        val good = "trojan://pw@example.com:443#good"
        val text = buildString {
            append("not-a-link-at-all\n")
            append("vmess://%%%invalid-base64%%%\n") // 解出来不是合法 JSON
            append("ss://only!!!method-no-colon\n") // base64 非法字符，旧格式解码必失败
            append("vless://uuid@example.com:notaport#bad-port\n")
            append(good).append("\n")
            append("unknown://whatever@example.com:1\n")
        }
        val result = ShareLinks.parse(text)
        assertEquals(1, result.size)
        assertEquals("good", result[0]["name"])
    }

    @Test
    fun `不是链接列表返回空表`() {
        assertTrue(ShareLinks.parse("").isEmpty())
        assertTrue(ShareLinks.parse("hello world, no links here").isEmpty())
        // 能 base64 解码但内容没有协议前缀也不是订阅
        assertTrue(ShareLinks.parse(b64("still no links")).isEmpty())
    }

    @Test
    fun `整体 base64 内含换行空白也能解`() {
        // 订阅整体 base64 常按 76 列折行，解码器要容忍空白
        val inner = b64("ss://" + b64UrlNoPad("aes-256-gcm:pw") + "@example.com:443#n1\n")
        val wrapped = inner.chunked(12).joinToString("\n")
        val result = ShareLinks.parse(wrapped)
        assertEquals(1, result.size)
        assertEquals("n1", result[0]["name"])
    }

    @Test
    fun `键顺序 name type server port 在前`() {
        val m = parseOne("trojan://pw@example.com:443#k")
        val keys = m.keys.toList()
        assertEquals(listOf("name", "type", "server", "port"), keys.subList(0, 4))
    }

    @Test
    fun acceptsCommonVariantsSeenInTheWild() {
        val userinfo = Base64.getEncoder().encodeToString("aes-128-gcm:pw12".toByteArray()).replace("=", "%3D")
        val nodes = ShareLinks.parse(
            """
            ss://$userinfo@a.example.com:443/?plugin=obfs-local%3Bobfs%3Dhttp%3Bobfs-host%3Dx.example.com#A
            trojan://p/w@b.example.com:443/?sni=b.example.com#B
            tuic://11111111-1111-1111-1111-111111111111%3Apw@c.example.com:443#C
            """.trimIndent(),
        )
        assertEquals(listOf("pw12", "p/w", "pw"), nodes.map { it["password"] })
        assertEquals(listOf(443, 443, 443), nodes.map { it["port"] })
        assertEquals("obfs", nodes[0]["plugin"])
        assertEquals(listOf(true, true, null), nodes.map { it["udp"] })
    }
}
