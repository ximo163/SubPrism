package app.subprism.core

import java.io.File
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.snakeyaml.engine.v2.nodes.MappingNode

class GeneratorTest {
    private val assets = File("src/main/assets")
    private val catalog = Json.decodeFromString<Catalog>(assets.resolve("catalog.json").readText())
    private val generator = Generator({ catalog.blocking }) { assets.resolve("rules/$it.list").readLines().filter(String::isNotEmpty) }
    private val samples = File("build/samples").apply { mkdirs() }

    private val airport = """
        port: 7890
        dns: {enable: true, nameserver: [223.5.5.5]}
        proxies:
          - {name: 🇭🇰 香港 01, type: ss, server: hk.example.com, port: 443, cipher: aes-128-gcm, password: 0123}
          - {name: "🇯🇵 日本 01", type: ss, server: jp.example.com, port: 443, cipher: aes-128-gcm, password: "1_000"}
          - {name: 🇭🇰 香港 01, type: ss, server: hk2.example.com, port: 443, cipher: aes-128-gcm, password: 1e5}
        proxy-groups:
          - {name: 机场, type: select, proxies: [🇭🇰 香港 01, 🇯🇵 日本 01]}
        rules:
          - 'DOMAIN-SUFFIX,example.org,DIRECT'
          - 'MATCH,机场'
    """.trimIndent()

    private fun template(id: String) = catalog.templates.first { it.id == id }
    private fun generate(config: RuleConfig, content: String = airport, sample: String? = null): MappingNode {
        val yaml = generator.generate(Source.parse(content), config).yaml
        sample?.let { samples.resolve("$it.yaml").writeText(yaml) }
        return Yaml.parseMapping(yaml)!!
    }
    private fun MappingNode.group(name: String) = items("proxy-groups").map { it as MappingNode }.firstOrNull { it.text("name") == name }
    private fun MappingNode.members(name: String) = Yaml.write(group(name)!!["proxies"]!!)

    /** 每条规则、每个分组成员都必须指向存在的策略，否则 Clash 拒绝加载。 */
    private fun assertConsistent(root: MappingNode) {
        val proxies = root.items("proxies").map { (it as MappingNode).text("name")!! }
        val groups = root.items("proxy-groups").map { it as MappingNode }
        val names = groups.map { it.text("name")!! }
        val all = proxies + names
        assertEquals("名称重复", all.size, all.toSet().size)
        val valid = all.toSet() + setOf("DIRECT", "REJECT")
        groups.forEach { g ->
            val members = g.items("proxies").map { (it as org.snakeyaml.engine.v2.nodes.ScalarNode).value }
            assertTrue("${g.text("name")} 为空", members.isNotEmpty())
            assertTrue("${g.text("name")} 引用了不存在的成员", valid.containsAll(members))
        }
        val rules = root.ruleLines
        assertEquals("本机直连必须排第一，否则 Clash 拉不到本机链接", Generator.LOOPBACK, rules.first())
        assertTrue(rules.last().startsWith("MATCH,"))
        rules.forEach { r ->
            val parts = r.removeSuffix(",no-resolve").split(',')
            assertTrue("规则 $r 的策略不存在", parts.last() in valid)
        }
    }

    @Test fun `every bundled template produces a consistent config`() {
        assertEquals("ACL4SSR_Online", catalog.templates.first().id)
        catalog.templates.forEach { t ->
            assertEquals("${t.id} 规则集重复", t.ruleSets.size, t.ruleSets.map { it.key }.toSet().size)
            val root = generate(Scheme.apply(RuleConfig(), t), sample = t.id)
            assertConsistent(root)
        }
    }

    @Test fun `original scheme keeps airport groups and rules, custom rules go first`() {
        val config = RuleConfig(customRules = listOf(
            CustomRule("1", "PROCESS-NAME", "org.telegram.messenger"),
            CustomRule("2", "DOMAIN-KEYWORD", "ads", Policy.REJECT, enabled = false),
            CustomRule("3", "IP-CIDR", "2001:db8::/32", Policy.DIRECT),
        ))
        val root = generate(config, sample = "original")
        assertConsistent(root)
        assertEquals(
            listOf(Generator.LOOPBACK, "PROCESS-NAME,org.telegram.messenger,机场", "IP-CIDR6,2001:db8::/32,DIRECT",
                "DOMAIN-SUFFIX,example.org,DIRECT", "MATCH,机场"),
            root.ruleLines,
        )
    }

    @Test fun `airport rules pointing at missing groups are repaired`() {
        val content = airport.replace("MATCH,机场", "IP-CIDR,1.1.1.0/24,Netflix,no-resolve'\n  - 'MATCH,Final")
        assertEquals(
            listOf(Generator.LOOPBACK, "DOMAIN-SUFFIX,example.org,DIRECT", "IP-CIDR,1.1.1.0/24,机场,no-resolve", "MATCH,机场"),
            generate(RuleConfig(), content).ruleLines,
        )
    }

    @Test fun `scalars from the airport are passed through untouched`() {
        val yaml = generator.generate(Source.parse(airport), RuleConfig()).yaml
        assertTrue(yaml.contains("password: 0123"))
        assertTrue(yaml.contains("password: \"1_000\""))
        assertTrue(yaml.contains("password: 1e5"))
        assertTrue(yaml.contains("🇭🇰 香港 01 2"))
        assertFalse("不应输出 YAML 标签", yaml.contains("!!"))
        assertTrue(yaml.contains("dns:"))
    }

    @Test fun `groups without matching nodes are dropped instead of falling back to DIRECT`() {
        val root = generate(Scheme.apply(RuleConfig(), template("ACL4SSR_Online_Full")))
        assertTrue(root.group("🇭🇰 香港节点") != null)
        assertTrue(root.group("🇺🇲 美国节点") == null)
        assertFalse(root.members("🚀 节点选择").contains("美国节点"))
    }

    @Test fun `node sharing a name with a group is renamed`() {
        val content = airport.replace("🇯🇵 日本 01", "🐟 漏网之鱼")
        assertConsistent(generate(Scheme.apply(RuleConfig(), template("ACL4SSR_Online")), content))
    }

    @Test fun `rules pointing at a missing group fall back to the main group`() {
        val config = Scheme.apply(RuleConfig(), template("ACL4SSR_Online"))
            .copy(customRules = listOf(CustomRule("1", "DOMAIN", "a.com", "已删除的分组")))
        assertEquals("DOMAIN,a.com,🚀 节点选择", generate(config).ruleLines[1])
    }

    @Test fun `switching scheme keeps what the user added`() {
        val mine = PolicyGroup("我的日本", "url-test", listOf(Member(filter = "日本")), userCreated = true)
        val picked = RuleSetRef("我的日本", path = "ACL4SSR/Clash/Telegram", userAdded = true)
        val start = RuleConfig(customRules = listOf(CustomRule("1", "DOMAIN", "a.com", "我的日本")), groups = listOf(mine), ruleSets = listOf(picked))
        val config = Scheme.apply(Scheme.apply(start, template("ACL4SSR_Online_Full")), template("ACL4SSR_Online_Mini"))
        assertEquals(picked, config.ruleSets.first())
        assertEquals(1, config.groups.count { it.userCreated })
        assertEquals("自选规则集和方案自带的不能重复", config.ruleSets.size, config.ruleSets.map { it.key }.toSet().size)
        val root = generate(config, sample = "custom_group")
        assertConsistent(root)
        assertEquals("DOMAIN,a.com,我的日本", root.ruleLines[1])
        assertTrue(Scheme.apply(config, null).let { it.keepsOriginal && it.groups == listOf(mine) && it.ruleSets == listOf(picked) })
    }

    @Test fun `rules on a blocking group keep blocking after the scheme changes`() {
        assertEquals(setOf("🛑 广告拦截", "🛑 全球拦截", "🍃 应用净化", "🆎 AdBlock", "🛡️ 隐私防护"), catalog.blocking)
        val rules = listOf(
            CustomRule("1", "DOMAIN", "ad.com", "🛑 广告拦截"), CustomRule("2", "DOMAIN", "video.com", "🎥 奈飞视频"), CustomRule("3", "DOMAIN", "a.com"),
        )
        val full = Scheme.apply(RuleConfig(customRules = rules), template("ACL4SSR_Online_Full"))
        assertEquals(0, Scheme.lost(full, catalog.blocking))
        assertEquals("DOMAIN,ad.com,🛑 广告拦截", generate(full).ruleLines[1])

        val mini = Scheme.apply(full, template("ACL4SSR_Online_Mini"))
        assertEquals("只有奈飞那条需要调整", 1, Scheme.lost(mini, catalog.blocking))
        assertEquals(
            listOf("DOMAIN,ad.com,REJECT", "DOMAIN,video.com,🚀 节点选择", "DOMAIN,a.com,🚀 节点选择"), generate(mini).ruleLines.subList(1, 4),
        )
        assertEquals("换回来自动恢复", generate(full).ruleLines, generate(Scheme.apply(mini, template("ACL4SSR_Online_Full"))).ruleLines)
    }

    @Test fun `policies change in batch, others stay`() {
        val set = RuleSetRef("旧分组", path = "ACL4SSR/Clash/Telegram", userAdded = true)
        val config = RuleConfig(
            customRules = listOf(CustomRule("1", "DOMAIN", "a.com", "旧分组"), CustomRule("2", "DOMAIN", "b.com", Policy.REJECT)), ruleSets = listOf(set),
        )
        val changed = Scheme.setPolicy(config, setOf("1", set.key), "新分组")
        assertEquals(listOf("新分组", Policy.REJECT), changed.customRules.map { it.policy })
        assertEquals("新分组", changed.ruleSets.single().policy)
    }

    @Test fun `subscription with only share links gets a default group`() {
        val links = "trojan://pw@hk.example.com:443?sni=hk.example.com#HK\ntrojan://pw@jp.example.com:443#JP"
        val root = generate(RuleConfig(), links, sample = "links")
        assertConsistent(root)
        assertEquals(listOf(Generator.LOOPBACK, "MATCH,🚀 节点选择"), root.ruleLines)
    }

    @Test fun `proxy providers are referenced by template groups`() {
        val content = "proxy-providers:\n  p1: {type: http, url: 'https://example.com', path: ./p1.yaml}\n"
        val yaml = generator.generate(Source.parse(content), Scheme.apply(RuleConfig(), template("ACL4SSR_Online"))).yaml
        assertTrue(yaml.contains("use:"))
    }

    @Test fun `a device on the local network reaches this phone directly`() {
        val rules = generator.generate(Source.parse(airport), RuleConfig(), host = "192.168.1.5").rules.map { it.text }
        assertEquals(listOf(Generator.LOOPBACK, "IP-CIDR,192.168.1.5/32,DIRECT,no-resolve"), rules.take(2))
    }

    @Test fun `cycle detection and rename`() {
        val a = PolicyGroup("a", members = listOf(Member(ref = "b")))
        val b = PolicyGroup("b", members = listOf(Member(ref = "DIRECT")))
        assertFalse(Scheme.hasCycle(listOf(b), a))
        assertTrue(Scheme.hasCycle(listOf(a, b), b.copy(members = listOf(Member(ref = "a")))))
        assertTrue(Scheme.hasCycle(emptyList(), PolicyGroup("s", members = listOf(Member(ref = "s")))))
        val renamed = Scheme.renameGroup(RuleConfig(groups = listOf(a, b), finalPolicy = "b"), "b", "c")
        assertEquals(listOf("a", "c"), renamed.groups.map { it.name })
        assertEquals("c", renamed.groups[0].members[0].ref)
        assertEquals("c", renamed.finalPolicy)
    }

    @Test fun `emoji at any offset parses`() {
        for (pad in 1015..1030) assertTrue("offset $pad", Yaml.parseMapping("a: ${"x".repeat(pad)}🇭🇰🎯\nb: 1") != null)
    }

    @Test fun `preview lists exactly the rules written to the file, with their origin`() {
        val config = Scheme.apply(RuleConfig(customRules = listOf(CustomRule("1", "DOMAIN", "a.com"))), template("ACL4SSR_Online"))
        val result = generator.generate(Source.parse(airport), config)
        assertEquals(Yaml.parseMapping(result.yaml)!!.ruleLines, result.rules.map { it.text })
        assertEquals(listOf("SubPrism", "我的规则", "LocalAreaNetwork"), result.rules.map { it.from }.distinct().take(3))
        assertEquals("兜底", result.rules.last().from)
    }

    @Test fun `html error page is rejected with a readable message`() {
        val e = runCatching { Source.parse("<html><body>403</body></html>") }.exceptionOrNull()
        assertTrue(e is IllegalArgumentException)
    }

    /** 用本机的真实订阅验证：SUBPRISM_SAMPLE=文件路径。CI 上没有这个文件，自动跳过。 */
    @Test fun `real subscription sample`() {
        val file = System.getenv("SUBPRISM_SAMPLE")?.let(::File)
        org.junit.Assume.assumeTrue(file?.exists() == true)
        val source = Source.parse(file!!.readText())
        assertTrue(source.proxies.isNotEmpty())
        (catalog.templates + null).forEach { t ->
            assertConsistent(generate(Scheme.apply(RuleConfig(), t), file.readText()))
        }
    }
}
