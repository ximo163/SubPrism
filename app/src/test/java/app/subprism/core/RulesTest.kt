package app.subprism.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RulesTest {
    @Test fun `normalizes user input`() {
        assertEquals("google.com", Rules.normalize(RuleType.SUFFIX, " *.Google.com "))
        assertEquals("www.google.com", Rules.normalize(RuleType.DOMAIN, "https://www.google.com:443/a?b"))
        assertEquals("8.8.8.8/32", Rules.normalize(RuleType.IP, "8.8.8.8"))
        assertEquals("10.0.0.0/8", Rules.normalize(RuleType.IP, "10.0.0.0/8"))
        assertEquals("2001:db8::1/128", Rules.normalize(RuleType.IP, "2001:db8::1"))
        assertEquals("CN", Rules.normalize(RuleType.GEOIP, "cn"))
        assertEquals("8000-9000", Rules.normalize(RuleType.PORT, "8000-9000"))
    }

    @Test fun `rejects input that would break the whole config`() {
        assertNull(Rules.normalize(RuleType.SUFFIX, "a,b"))
        assertNull(Rules.normalize(RuleType.SUFFIX, "a.*.com"))
        assertNull(Rules.normalize(RuleType.IP, "300.1.1.1"))
        assertNull(Rules.normalize(RuleType.IP, "10.0.0.0/33"))
        assertNull(Rules.normalize(RuleType.IP, "10.0.0.0/x"))
        assertNull(Rules.normalize(RuleType.IP, "1:2"))
        assertNull(Rules.normalize(RuleType.PORT, "70000"))
        assertNull(Rules.normalize(RuleType.PORT, "9-1"))
        assertNull(Rules.normalize(RuleType.PROCESS, ""))
    }

    @Test fun `preview search finds the rule that covers a full domain`() {
        assertTrue(Rules.matches("DOMAIN-SUFFIX,google.com,代理", "www.google.com"))
        assertTrue(Rules.matches("DOMAIN-KEYWORD,google,代理", "www.google.com"))
        assertTrue(Rules.matches("PROCESS-NAME,org.telegram.messenger,代理", "Telegram"))
        assertFalse(Rules.matches("DOMAIN-SUFFIX,google.com,代理", "notgoogle.com"))
        assertFalse(Rules.matches("DOMAIN,google.com,代理", "www.google.com"))
        assertFalse(Rules.matches("MATCH,代理", "www.google.com"))
    }

    @Test fun `finds whether an app or domain was already added`() {
        val app = CustomRule("1", "PROCESS-NAME", "org.telegram.messenger", label = "Telegram")
        listOf("telegram", "MESSENGER", "代理").forEach { assertTrue(it, Rules.matches(app, "走代理", it)) }
        assertFalse("规则类型不是内容，不参与搜索", Rules.matches(app, "走代理", "process"))
        val domain = CustomRule("2", "DOMAIN-SUFFIX", "google.com")
        assertTrue(Rules.matches(domain, "走代理", " www.google.com "))
        assertFalse(Rules.matches(domain, "走代理", "notgoogle.com"))
    }

    @Test fun `policy goes before no-resolve`() {
        assertEquals("IP-CIDR,1.1.1.0/24,DIRECT,no-resolve", Rules.withPolicy("IP-CIDR,1.1.1.0/24,no-resolve", "DIRECT"))
        assertEquals("GEOIP,CN,DIRECT", Rules.withPolicy("GEOIP,CN", "DIRECT"))
    }

    @Test fun `parses traffic header`() {
        assertEquals(Traffic(30, 100, 1700000000000), Traffic.parse("upload=10; download=20; total=100; expire=1700000000"))
        assertNull(Traffic.parse(null))
        assertEquals(0.25f, Traffic(75, 100).leftRatio)
        assertEquals("超额后余量为 0", 0f, Traffic(120, 100).leftRatio)
        assertNull("没给总量时不画余量条", Traffic(5, 0).leftRatio)
    }
}
