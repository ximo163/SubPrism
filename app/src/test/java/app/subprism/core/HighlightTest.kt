package app.subprism.core

import app.subprism.core.Highlight.Kind
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HighlightTest {
    private fun parse(line: String) = Highlight.tokens(line).filter { it.kind != Kind.PUNCTUATION }.map { it.kind to line.substring(it.start, it.end) }

    @Test fun `flow mapping`() = assertEquals(
        listOf(
            Kind.KEY to "name", Kind.STRING to "\"🇭🇰 香港, 01\"", Kind.KEY to "server", Kind.KEY to "port", Kind.NUMBER to "443",
            Kind.KEY to "udp", Kind.LITERAL to "true", Kind.KEY to "password", Kind.NUMBER to "0123",
        ),
        parse("- {name: \"🇭🇰 香港, 01\", server: a.example.com, port: 443, udp: true, password: 0123}"),
    )

    @Test fun `block mapping and comment`() {
        assertEquals(listOf(Kind.KEY to "url", Kind.STRING to "\"http://a.com/b\"", Kind.COMMENT to "# 测速"), parse("  url: \"http://a.com/b\" # 测速"))
        assertEquals(listOf(Kind.KEY to "server"), parse("server: http://a.com:80/x"))
    }

    @Test fun `rule line`() {
        assertEquals(listOf(Kind.RULE_TYPE to "DOMAIN-SUFFIX", Kind.POLICY to "🚀 节点选择"), parse("  - 'DOMAIN-SUFFIX,google.com,🚀 节点选择'"))
        assertEquals(listOf(Kind.RULE_TYPE to "IP-CIDR", Kind.POLICY to "DIRECT"), parse("  - 'IP-CIDR,127.0.0.1/32,DIRECT,no-resolve'"))
        assertEquals(listOf(Kind.RULE_TYPE to "MATCH", Kind.POLICY to "🐟 漏网之鱼"), parse("  - 'MATCH,🐟 漏网之鱼'"))
    }

    /** 任意内容都不能越界、重叠或卡死。 */
    @Test fun `tokens stay in bounds for odd input`() {
        val odd = listOf("", " ", "-", ":", "- - a", "\"未闭合", "'", "a: \"\\", "}]", "{[", "# x", "a:b", "- 'A,'", "key: | ")
        val sample = File("build/samples").listFiles().orEmpty().firstOrNull { it.name == "original.yaml" }?.readLines().orEmpty()
        for (line in odd + sample) {
            var last = 0
            Highlight.tokens(line).forEach { t ->
                assertTrue("$line", t.start >= last && t.end > t.start && t.end <= line.length)
                last = t.end
            }
        }
    }
}
