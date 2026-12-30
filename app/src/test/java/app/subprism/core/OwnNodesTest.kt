package app.subprism.core

import java.io.File
import java.util.Base64
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.snakeyaml.engine.v2.nodes.MappingNode

class OwnNodesTest {
    private fun b64(s: String) = Base64.getEncoder().encodeToString(s.toByteArray())
    private val uuid = "b831381d-6324-4d53-ad4f-8cda48b30811"
    private val key = Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(32) { (it + 1).toByte() })

    private val ss = "ss://${b64("aes-256-gcm:pw")}@1.1.1.1:8388#Tokyo"
    private val vmess = "vmess://" + b64("""{"v":"2","ps":"LA","add":"2.2.2.2","port":"443","id":"$uuid","aid":"0","net":"ws","path":"/ws","host":"a.com","tls":"tls"}""")
    private val vless = "vless://$uuid@3.3.3.3:443?security=reality&flow=xtls-rprx-vision&sni=www.apple.com&fp=chrome&pbk=$key&sid=6ba85179#HK"

    private fun names(text: String) = OwnNodes.read(text).proxies.map { it.text("name") }

    @Test fun `mixed protocols, one link per line, notes around them`() {
        val found = OwnNodes.read("你的节点如下：\n$ss\n\n链接: $vmess\n  $vless\nfoo://bar\n")
        assertEquals(listOf("Tokyo", "LA", "HK"), found.proxies.map { it.text("name") })
        assertEquals(listOf("ss", "vmess", "vless"), found.proxies.map { it.text("type") })
        assertEquals("说明文字和不认识的链接各算一处", 2, found.skipped)
    }

    @Test fun `clash snippets in any shape`() {
        val one = "{name: a, type: snell, server: 1.1.1.1, port: 443, psk: 0123}"
        assertEquals(listOf("a"), names(one))
        assertEquals(listOf("a"), names("name: a\ntype: ss\nserver: 1.1.1.1\nport: 1"))
        assertEquals(listOf("a", "b"), names("  - $one\n  - {name: b, type: socks5, server: 2.2.2.2, port: 1080}"))
        assertEquals(listOf("a"), names("port: 7890\nproxies:\n  - $one\nrules: []"))
        assertEquals(1, OwnNodes.read("- $one\n- {name: 缺服务器, type: ss}").skipped)
        assertTrue("值原样保留", OwnNodes.write(OwnNodes.read(one).proxies).contains("psk: 0123"))
    }

    @Test fun `whole base64 and rubbish`() {
        assertEquals(listOf("Tokyo", "HK"), names(b64("$ss\n$vless")))
        listOf("你好", "https://example.com/sub\nhello", """{"outbounds": []}""", "- 1").forEach { assertTrue(it, names(it).isEmpty()) }
    }

    @Test fun `subscription address or nodes`() {
        assertTrue(OwnNodes.isUrl(" https://example.com/sub?token=1\n"))
        assertFalse(OwnNodes.isUrl(ss))
        assertFalse(OwnNodes.isUrl("https://example.com\n$ss"))
        assertFalse(OwnNodes.isUrl(""))
    }

    @Test fun `stored nodes read back, same names get numbered`() {
        val source = Source.parse(OwnNodes.write(OwnNodes.read("$ss\n$ss\n$vmess").proxies))
        assertEquals(listOf("Tokyo", "Tokyo 2", "LA"), source.names)
    }

    @Test fun `editing the address keeps everything else`() {
        val node = OwnNodes.read(vless).proxies.single()
        val moved = OwnNodes.edit(node, "HK 新", "4.4.4.4", 8443)
        assertEquals(listOf("HK 新", "4.4.4.4", "8443", uuid), listOf("name", "server", "port", "uuid").map { moved.text(it) })
        assertEquals(key, (moved["reality-opts"] as MappingNode).text("public-key"))
    }

    /** 每种协议各一个，写成样本，CI 上由 mihomo 内核校验。 */
    @Test fun `every protocol goes into one config`() {
        val links = listOf(
            ss, vmess, vless,
            "trojan://pw@4.4.4.4:443?sni=a.com#Trojan",
            "hysteria2://pw@5.5.5.5:443?insecure=1&obfs=salamander&obfs-password=x#HY2",
            "tuic://$uuid:pw@6.6.6.6:443?congestion_control=bbr&alpn=h3#TUIC",
            "anytls://pw@7.7.7.7:443?insecure=1#AnyTLS",
            "ssr://" + b64("8.8.4.4:443:origin:aes-256-cfb:plain:${b64("pw")}/?remarks=${b64("SSR")}"),
        ).joinToString("\n")
        val clash = "- {name: Snell, type: snell, server: 9.9.9.9, port: 443, psk: pw, version: 3}\n- {name: Socks, type: socks5, server: 9.9.9.9, port: 1080}"
        val proxies = OwnNodes.read(links).proxies + OwnNodes.read(clash).proxies
        assertEquals(10, proxies.size)

        val assets = File("src/main/assets")
        val catalog = Json.decodeFromString<Catalog>(assets.resolve("catalog.json").readText())
        val generator = Generator { assets.resolve("rules/$it.list").readLines().filter(String::isNotEmpty) }
        val config = Scheme.apply(RuleConfig(), catalog.templates.first { it.id == "ACL4SSR_Online" })
        val yaml = generator.generate(Source.parse(OwnNodes.write(proxies)), config).yaml
        File("build/samples").apply { mkdirs() }.resolve("own_nodes.yaml").writeText(yaml)
        val written = Yaml.parseMapping(yaml)!!.items("proxies").map { (it as MappingNode).text("type") }
        assertEquals(proxies.map { it.text("type") }, written)
    }
}
