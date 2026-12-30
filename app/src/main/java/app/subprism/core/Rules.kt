package app.subprism.core

/** 用户手写规则支持的类型。 */
enum class RuleType(val key: String, val title: String, val hint: String) {
    PROCESS("PROCESS-NAME", "应用", "应用包名，如 org.telegram.messenger"),
    SUFFIX("DOMAIN-SUFFIX", "域名后缀", "google.com，匹配它和所有子域名"),
    KEYWORD("DOMAIN-KEYWORD", "域名关键词", "google，域名里包含就匹配"),
    DOMAIN("DOMAIN", "完整域名", "www.google.com，完全一致才匹配"),
    IP("IP-CIDR", "IP 段", "8.8.8.8 或 10.0.0.0/8"),
    GEOIP("GEOIP", "IP 归属地", "国家代码，如 CN、JP"),
    GEOSITE("GEOSITE", "域名合集", "GeoSite 分类，如 youtube"),
    PORT("DST-PORT", "目标端口", "443 或 8000-9000");

    companion object {
        fun of(key: String) = entries.firstOrNull { it.key == key }
    }
}

object Rules {
    private val ipv4 = Regex("""\d{1,3}(\.\d{1,3}){3}""")

    /**
     * 整理用户输入；不合法时返回 null。一条坏规则会让 Clash 拒绝整份配置，所以必须在入口拦住。
     */
    fun normalize(type: RuleType, input: String): String? {
        val v = input.trim()
        if (v.isEmpty() || v.any { it == ',' || it.isWhitespace() }) return null
        return when (type) {
            RuleType.PROCESS -> v
            RuleType.SUFFIX, RuleType.DOMAIN, RuleType.KEYWORD -> host(v).takeIf { it.isNotEmpty() }
            RuleType.IP -> cidr(v)
            RuleType.GEOIP -> v.uppercase().takeIf { it.all { c -> c.isLetterOrDigit() || c == '-' } }
            RuleType.GEOSITE -> v.lowercase()
            RuleType.PORT -> v.takeIf { portRange(it) }
        }
    }

    /** 允许直接粘贴网址或 “*.example.com”。 */
    private fun host(v: String): String {
        val h = if ("://" in v) v.substringAfter("://").substringBefore('/').substringBefore('?').substringBefore(':') else v
        return h.removePrefix("*").trim('.').lowercase().takeIf { '/' !in it && '*' !in it }.orEmpty()
    }

    private fun cidr(v: String): String? {
        val address = v.substringBefore('/')
        val v6 = ':' in address
        if (v6) {
            if (!address.all { it in "0123456789abcdefABCDEF:." }) return null
            // 含冒号的纯地址字面量，不会触发 DNS 查询
            if (runCatching { java.net.InetAddress.getByName(address) }.isFailure) return null
        } else if (!ipv4.matches(address) || address.split('.').any { it.toInt() > 255 }) return null
        val max = if (v6) 128 else 32
        val bits = if ('/' in v) v.substringAfter('/').toIntOrNull() ?: return null else max
        return if (bits in 0..max) "$address/$bits" else null
    }

    private fun portRange(v: String): Boolean {
        val ports = v.split('-').map { it.toIntOrNull() ?: return false }
        return ports.size in 1..2 && ports.all { it in 1..65535 } && ports.first() <= ports.last()
    }

    fun line(rule: CustomRule, policy: String): String {
        val v6 = rule.type == RuleType.IP.key && ':' in rule.value
        return withPolicy("${if (v6) "IP-CIDR6" else rule.type},${rule.value}", policy)
    }

    /** "类型,值[,no-resolve]" → "类型,值,策略[,no-resolve]" */
    fun withPolicy(rule: String, policy: String): String {
        val base = rule.removeSuffix(",no-resolve")
        return if (base.length == rule.length) "$rule,$policy" else "$base,$policy,no-resolve"
    }

    /**
     * 预览里的搜索：文字包含，或者 [query] 是完整域名且会被这条域名规则匹配。
     * 后者必不可少：搜 www.google.com 时，真正生效的是 DOMAIN-SUFFIX,google.com，光比对文字找不到。
     */
    fun matches(rule: String, query: String): Boolean {
        val q = query.trim().lowercase()
        if (q.isEmpty() || rule.lowercase().contains(q)) return true
        val (type, value) = rule.split(',').takeIf { it.size >= 3 } ?: return false
        return covers(type, value, q)
    }

    /** 在自己加的规则里搜索，看某个应用或域名加过没有：名称、内容、去向的文字包含，或完整域名会被它匹配。 */
    fun matches(rule: CustomRule, policyTitle: String, query: String): Boolean {
        val q = query.trim().lowercase()
        return listOf(rule.value, rule.label, policyTitle).any { q in it.lowercase() } || covers(rule.type, rule.value, q)
    }

    /** 完整域名 [domain] 会不会被这条域名规则匹配。 */
    private fun covers(type: String, value: String, domain: String): Boolean {
        if ('.' !in domain) return false
        val v = value.lowercase()
        return when (type) {
            "DOMAIN-SUFFIX" -> domain == v || domain.endsWith(".$v")
            "DOMAIN-KEYWORD" -> v in domain
            else -> false
        }
    }
}
