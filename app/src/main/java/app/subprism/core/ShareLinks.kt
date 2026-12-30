package app.subprism.core

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import java.io.ByteArrayOutputStream
import java.util.Base64

object ShareLinks {

    /** 把分享链接列表（可能整体是 base64）解析成 mihomo(Clash Meta) 的 proxies 条目；不认识或损坏的行跳过。不是链接列表时返回空表。*/
    fun parse(text: String): List<Map<String, Any>> {
        var input = text.trim()
        if (!input.contains("://")) {
            // 没有协议前缀时尝试整体 base64 解码（订阅常见的发布形式）
            val decoded = b64ToString(input) ?: return emptyList()
            if (!decoded.contains("://")) return emptyList()
            input = decoded
        }
        val result = ArrayList<Map<String, Any>>()
        for (raw in input.split('\n')) {
            val line = raw.trim()
            if (line.isEmpty()) continue
            try {
                val node = parseLine(line)
                if (node != null) result.add(node)
            } catch (e: Exception) {
                // 单行解析失败不影响其它行
            }
        }
        return result
    }

    private fun parseLine(line: String): Map<String, Any>? {
        val sep = line.indexOf("://")
        if (sep <= 0) return null
        val scheme = line.substring(0, sep).lowercase()
        val rest = line.substring(sep + 3)
        return when (scheme) {
            "ss" -> parseSs(rest)
            "ssr" -> parseSsr(rest)
            "vmess" -> parseVmess(rest)
            "vless" -> parseVless(rest)
            "trojan" -> parseTrojan(rest)
            "hysteria2", "hy2" -> parseHysteria2(rest)
            "tuic" -> parseTuic(rest)
            "anytls" -> parseAnytls(rest)
            else -> null
        }
    }

    // ---------- ss ----------

    private fun parseSs(rest: String): Map<String, Any>? {
        val hash = rest.indexOf('#')
        val fragment = if (hash >= 0) rest.substring(hash + 1) else null
        var body = if (hash >= 0) rest.substring(0, hash) else rest
        var query = ""
        val qm = body.indexOf('?')
        if (qm >= 0) {
            query = body.substring(qm + 1)
            body = body.substring(0, qm)
        }

        val method: String
        val password: String
        val hostPort: String
        if ('@' in body) {
            // SIP002：userinfo 是 base64(method:password) 或明文（明文需 percent-decode）
            val at = body.lastIndexOf('@')
            val userinfo = body.substring(0, at)
            hostPort = body.substring(at + 1).substringBefore('/') // 标准写法是 host:port/?plugin=
            val decoded = b64ToString(pctDecode(userinfo)) // 末尾的 = 可能写成 %3D
            // base64 字母表不含 ':'，解出来带冒号才认为真是 base64
            val plain = if (decoded != null && ':' in decoded) decoded else pctDecode(userinfo)
            val colon = plain.indexOf(':')
            if (colon < 0) return null
            method = plain.substring(0, colon)
            password = plain.substring(colon + 1)
        } else {
            // 旧格式：ss://base64(method:pass@host:port)
            val decoded = b64ToString(body) ?: return null
            val at = decoded.lastIndexOf('@')
            val colon = decoded.indexOf(':')
            if (at < 0 || colon < 0 || colon > at) return null
            method = decoded.substring(0, colon)
            password = decoded.substring(colon + 1, at)
            hostPort = decoded.substring(at + 1)
        }

        val hp = splitHostPort(hostPort) ?: return null
        val port = parsePort(hp.second) ?: return null
        if (hp.first.isEmpty() || method.isEmpty()) return null

        val m = node(linkName(fragment, hp.first, port), "ss", hp.first, port)
        m["cipher"] = method
        m["password"] = password

        val plugin = parseQuery(query)["plugin"]
        if (!plugin.isNullOrEmpty()) applySsPlugin(m, plugin)
        return m
    }

    private fun applySsPlugin(m: LinkedHashMap<String, Any>, plugin: String) {
        val segs = plugin.split(';').map { it.trim() }.filter { it.isNotEmpty() }
        if (segs.isEmpty()) return
        val kv = LinkedHashMap<String, String>()
        val flags = HashSet<String>()
        for (seg in segs.drop(1)) {
            val eq = seg.indexOf('=')
            if (eq >= 0) kv[seg.substring(0, eq)] = seg.substring(eq + 1) else flags.add(seg)
        }
        when (segs[0]) {
            "obfs-local", "simple-obfs" -> {
                m["plugin"] = "obfs"
                val opts = LinkedHashMap<String, Any>()
                kv["obfs"]?.takeIf { it.isNotEmpty() }?.let { opts["mode"] = it }
                kv["obfs-host"]?.takeIf { it.isNotEmpty() }?.let { opts["host"] = it }
                if (opts.isNotEmpty()) m["plugin-opts"] = opts
            }
            "v2ray-plugin" -> {
                m["plugin"] = "v2ray-plugin"
                val opts = LinkedHashMap<String, Any>()
                opts["mode"] = kv["mode"]?.takeIf { it.isNotEmpty() } ?: "websocket"
                kv["host"]?.takeIf { it.isNotEmpty() }?.let { opts["host"] = it }
                kv["path"]?.takeIf { it.isNotEmpty() }?.let { opts["path"] = it }
                if ("tls" in flags) opts["tls"] = true
                m["plugin-opts"] = opts
            }
        }
    }

    // ---------- ssr ----------

    private fun parseSsr(rest: String): Map<String, Any>? {
        // ssr 主体整体 base64；有些链接会在 base64 之后再拼 #name
        val hash = rest.indexOf('#')
        val fragment = if (hash >= 0) rest.substring(hash + 1) else null
        val body = if (hash >= 0) rest.substring(0, hash) else rest
        val decoded = b64ToString(body) ?: return null

        val slash = decoded.indexOf('/')
        val main = if (slash >= 0) decoded.substring(0, slash) else decoded
        val paramStr = if (slash >= 0) decoded.substring(slash + 1).removePrefix("?") else ""

        val parts = main.split(':')
        if (parts.size != 6) return null
        val host = parts[0]
        val port = parsePort(parts[1]) ?: return null
        val password = b64ToString(parts[5]) ?: return null
        if (host.isEmpty()) return null

        val rawParams = parseQuery(paramStr)
        // obfsparam/protoparam/remarks 的值各自还是一层 base64
        fun b64param(key: String): String? =
            rawParams[key]?.takeIf { it.isNotEmpty() }?.let { b64ToString(it) }

        val name = fragment?.let { pctDecode(it) }?.takeIf { it.isNotEmpty() }
            ?: b64param("remarks")?.takeIf { it.isNotEmpty() }
            ?: "$host:$port"

        val m = node(name, "ssr", host, port)
        m["cipher"] = parts[3]
        m["password"] = password
        m["obfs"] = parts[4]
        m["protocol"] = parts[2]
        b64param("obfsparam")?.takeIf { it.isNotEmpty() }?.let { m["obfs-param"] = it }
        b64param("protoparam")?.takeIf { it.isNotEmpty() }?.let { m["protocol-param"] = it }
        return m
    }

    // ---------- vmess ----------

    private fun parseVmess(rest: String): Map<String, Any>? {
        val jsonStr = b64ToString(rest) ?: return null
        val obj = try {
            Json.parseToJsonElement(jsonStr).jsonObject
        } catch (e: Exception) {
            return null
        }
        fun str(key: String): String? =
            (obj[key] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotEmpty() }

        fun num(key: String): Int? {
            val p = obj[key] as? JsonPrimitive ?: return null
            // port/aid 可能是字符串或数字
            return if (p.isString) p.content.toIntOrNull() else p.intOrNull
        }

        val host = str("add") ?: return null
        val port = num("port")?.takeIf { it in 1..65535 } ?: return null
        val uuid = str("id") ?: return null

        val m = node(str("ps") ?: "$host:$port", "vmess", host, port)
        m["uuid"] = uuid
        m["alterId"] = num("aid") ?: 0
        m["cipher"] = str("scy") ?: "auto"
        if (str("tls") == "tls") m["tls"] = true
        str("sni")?.let { m["servername"] = it }
        alpnList(str("alpn"))?.let { m["alpn"] = it }
        str("fp")?.let { m["client-fingerprint"] = it }

        val net = str("net") ?: "tcp"
        val typeField = str("type") ?: ""
        val hostField = str("host")
        val pathField = str("path")
        when {
            net == "tcp" && typeField == "http" -> {
                m["network"] = "http"
                m["http-opts"] = httpOpts(hostField, pathField)
            }
            net == "ws" -> {
                m["network"] = "ws"
                val opts = wsOpts(pathField, hostField)
                if (opts.isNotEmpty()) m["ws-opts"] = opts
            }
            net == "h2" -> {
                m["network"] = "h2"
                val opts = LinkedHashMap<String, Any>()
                hostField?.let { h ->
                    val hosts = h.split(',').map { it.trim() }.filter { it.isNotEmpty() }
                    if (hosts.isNotEmpty()) opts["host"] = hosts
                }
                opts["path"] = pathField ?: "/"
                m["h2-opts"] = opts
            }
            net == "grpc" -> {
                m["network"] = "grpc"
                if (pathField != null) {
                    val opts = LinkedHashMap<String, Any>()
                    opts["grpc-service-name"] = pathField
                    m["grpc-opts"] = opts
                }
            }
            net == "http" -> {
                m["network"] = "http"
                m["http-opts"] = httpOpts(hostField, pathField)
            }
            // tcp 无 type=http 时省略 network（mihomo 默认 tcp）
        }
        return m
    }

    // ---------- vless ----------

    private fun parseVless(rest: String): Map<String, Any>? {
        val url = splitUrl(rest) ?: return null
        val uuid = url.userinfo?.let { pctDecode(it) }?.takeIf { it.isNotEmpty() } ?: return null
        val port = parsePort(url.portPart) ?: return null
        val params = parseQuery(url.query)

        val m = node(linkName(url.fragment, url.host, port), "vless", url.host, port)
        m["uuid"] = uuid
        params["flow"]?.takeIf { it.isNotEmpty() }?.let { m["flow"] = it }
        applySecurity(m, params, servernameKey = "servername")
        applyNetwork(m, params)
        alpnList(params["alpn"])?.let { m["alpn"] = it }
        if (isInsecure(params)) m["skip-cert-verify"] = true
        val enc = params["encryption"]
        if (!enc.isNullOrEmpty() && enc != "none") m["encryption"] = enc
        return m
    }

    // ---------- trojan ----------

    private fun parseTrojan(rest: String): Map<String, Any>? {
        val url = splitUrl(rest) ?: return null
        val password = url.userinfo?.let { pctDecode(it) }?.takeIf { it.isNotEmpty() } ?: return null
        val port = parsePort(url.portPart) ?: return null
        val params = parseQuery(url.query)

        val m = node(linkName(url.fragment, url.host, port), "trojan", url.host, port)
        m["password"] = password
        applySecurity(m, params, servernameKey = "sni")
        applyNetwork(m, params)
        alpnList(params["alpn"])?.let { m["alpn"] = it }
        if (isInsecure(params)) m["skip-cert-verify"] = true
        return m
    }

    // ---------- hysteria2 ----------

    private fun parseHysteria2(rest: String): Map<String, Any>? {
        val url = splitUrl(rest) ?: return null
        val password = url.userinfo?.let { pctDecode(it) }?.takeIf { it.isNotEmpty() } ?: return null
        val params = parseQuery(url.query)

        // 多端口写法 host:443,5000-6000：首个端口作主端口，整段写进 ports
        var portPart = url.portPart
        var ports: String? = null
        if (portPart.contains(',') || portPart.contains('-')) {
            ports = portPart
            portPart = portPart.substringBefore(',').substringBefore('-')
        }
        val port = parsePort(portPart) ?: return null
        params["mport"]?.takeIf { it.isNotEmpty() }?.let { ports = it }

        val m = node(linkName(url.fragment, url.host, port), "hysteria2", url.host, port)
        m["password"] = password
        params["sni"]?.takeIf { it.isNotEmpty() }?.let { m["sni"] = it }
        if (isInsecure(params)) m["skip-cert-verify"] = true
        params["obfs"]?.takeIf { it.isNotEmpty() }?.let { m["obfs"] = it }
        params["obfs-password"]?.takeIf { it.isNotEmpty() }?.let { m["obfs-password"] = it }
        alpnList(params["alpn"])?.let { m["alpn"] = it }
        ports?.let { m["ports"] = it }
        return m
    }

    // ---------- tuic (v5) ----------

    private fun parseTuic(rest: String): Map<String, Any>? {
        val url = splitUrl(rest) ?: return null
        val userinfo = pctDecode(url.userinfo ?: return null) // 分隔用的冒号也可能被转义
        val colon = userinfo.indexOf(':')
        if (colon < 0) return null
        val uuid = userinfo.substring(0, colon)
        val password = userinfo.substring(colon + 1)
        if (uuid.isEmpty()) return null
        val port = parsePort(url.portPart) ?: return null
        val params = parseQuery(url.query)

        val m = node(linkName(url.fragment, url.host, port), "tuic", url.host, port)
        m["uuid"] = uuid
        m["password"] = password
        params["sni"]?.takeIf { it.isNotEmpty() }?.let { m["sni"] = it }
        alpnList(params["alpn"])?.let { m["alpn"] = it }
        (params["congestion_control"] ?: params["congestion_controller"] ?: params["congestion-controller"])
            ?.takeIf { it.isNotEmpty() }?.let { m["congestion-controller"] = it }
        (params["udp_relay_mode"] ?: params["udp-relay-mode"])
            ?.takeIf { it.isNotEmpty() }?.let { m["udp-relay-mode"] = it }
        if (isInsecure(params)) m["skip-cert-verify"] = true
        return m
    }

    // ---------- anytls ----------

    private fun parseAnytls(rest: String): Map<String, Any>? {
        val url = splitUrl(rest) ?: return null
        val password = url.userinfo?.let { pctDecode(it) }?.takeIf { it.isNotEmpty() } ?: return null
        val port = parsePort(url.portPart) ?: return null
        val params = parseQuery(url.query)

        val m = node(linkName(url.fragment, url.host, port), "anytls", url.host, port)
        m["password"] = password
        params["sni"]?.takeIf { it.isNotEmpty() }?.let { m["sni"] = it }
        if (isInsecure(params)) m["skip-cert-verify"] = true
        params["fp"]?.takeIf { it.isNotEmpty() }?.let { m["client-fingerprint"] = it }
        alpnList(params["alpn"])?.let { m["alpn"] = it }
        return m
    }

    // ---------- 公共：安全层 / 传输层 ----------

    /** vless/trojan 共用的 TLS/reality 参数，servername 键名两协议不同 */
    private fun applySecurity(m: LinkedHashMap<String, Any>, params: Map<String, String>, servernameKey: String) {
        val security = params["security"] ?: ""
        if (security == "tls" || security == "reality") m["tls"] = true
        params["sni"]?.takeIf { it.isNotEmpty() }?.let { m[servernameKey] = it }
        params["fp"]?.takeIf { it.isNotEmpty() }?.let { m["client-fingerprint"] = it }
        if (security == "reality") {
            val opts = LinkedHashMap<String, Any>()
            params["pbk"]?.takeIf { it.isNotEmpty() }?.let { opts["public-key"] = it }
            params["sid"]?.takeIf { it.isNotEmpty() }?.let { opts["short-id"] = it }
            if (opts.isNotEmpty()) m["reality-opts"] = opts
        }
    }

    /** vless/trojan 共用的 type 传输层参数 */
    private fun applyNetwork(m: LinkedHashMap<String, Any>, params: Map<String, String>) {
        val type = params["type"] ?: return
        val host = params["host"]?.takeIf { it.isNotEmpty() }
        val path = params["path"]?.takeIf { it.isNotEmpty() }
        when (type) {
            "ws" -> {
                m["network"] = "ws"
                val opts = wsOpts(path, host)
                if (opts.isNotEmpty()) m["ws-opts"] = opts
            }
            "httpupgrade" -> {
                // mihomo 没有独立 httpupgrade，落到 ws 并打标记
                m["network"] = "ws"
                m["ws-opts"] = wsOpts(path, host, httpUpgrade = true)
            }
            "grpc" -> {
                m["network"] = "grpc"
                val serviceName = params["serviceName"]?.takeIf { it.isNotEmpty() }
                if (serviceName != null) {
                    val opts = LinkedHashMap<String, Any>()
                    opts["grpc-service-name"] = serviceName
                    m["grpc-opts"] = opts
                }
            }
            "xhttp" -> {
                m["network"] = "xhttp"
                val opts = LinkedHashMap<String, Any>()
                path?.let { opts["path"] = it }
                host?.let { opts["host"] = it }
                params["mode"]?.takeIf { it.isNotEmpty() }?.let { opts["mode"] = it }
                if (opts.isNotEmpty()) m["xhttp-opts"] = opts
            }
            // tcp 等省略 network
        }
    }

    private fun wsOpts(path: String?, host: String?, httpUpgrade: Boolean = false): LinkedHashMap<String, Any> {
        val opts = LinkedHashMap<String, Any>()
        if (!path.isNullOrEmpty()) opts["path"] = path
        if (!host.isNullOrEmpty()) {
            val headers = LinkedHashMap<String, Any>()
            headers["Host"] = host
            opts["headers"] = headers
        }
        if (httpUpgrade) opts["v2ray-http-upgrade"] = true
        return opts
    }

    private fun httpOpts(host: String?, path: String?): LinkedHashMap<String, Any> {
        val opts = LinkedHashMap<String, Any>()
        opts["path"] = listOf(path?.takeIf { it.isNotEmpty() } ?: "/")
        if (!host.isNullOrEmpty()) {
            val hosts = host.split(',').map { it.trim() }.filter { it.isNotEmpty() }
            if (hosts.isNotEmpty()) {
                val headers = LinkedHashMap<String, Any>()
                headers["Host"] = hosts
                opts["headers"] = headers
            }
        }
        return opts
    }

    // ---------- 基础工具 ----------

    private fun node(name: String, type: String, server: String, port: Int): LinkedHashMap<String, Any> {
        val m = LinkedHashMap<String, Any>()
        m["name"] = name
        m["type"] = type
        m["server"] = server
        m["port"] = port
        // mihomo 对这些协议默认关闭 UDP；hysteria2 和 tuic 本身基于 UDP，没有这个开关
        if (type != "hysteria2" && type != "tuic") m["udp"] = true
        return m
    }

    private class UrlParts(
        val userinfo: String?,
        val host: String,
        val portPart: String,
        val query: String,
        val fragment: String?,
    )

    /** 手工切分 scheme 之后的部分，不用 java.net.URI（下划线主机名、未转义字符会让它抛异常） */
    private fun splitUrl(rest: String): UrlParts? {
        var s = rest
        var fragment: String? = null
        val hash = s.indexOf('#')
        if (hash >= 0) {
            fragment = s.substring(hash + 1)
            s = s.substring(0, hash)
        }
        var query = ""
        val qm = s.indexOf('?')
        if (qm >= 0) {
            query = s.substring(qm + 1)
            s = s.substring(0, qm)
        }
        var userinfo: String? = null
        val at = s.lastIndexOf('@')
        if (at >= 0) {
            userinfo = s.substring(0, at)
            s = s.substring(at + 1)
        }
        // 先取走 userinfo 再去掉路径，密码里可能有未转义的 /
        val hp = splitHostPort(s.substringBefore('/')) ?: return null
        if (hp.first.isEmpty()) return null
        return UrlParts(userinfo, hp.first, hp.second, query, fragment)
    }

    /** 拆分 host:port，兼容 IPv6 写法 [::1]:443（返回的 host 不含方括号） */
    private fun splitHostPort(s: String): Pair<String, String>? {
        if (s.startsWith("[")) {
            val close = s.indexOf(']')
            if (close < 0) return null
            val host = s.substring(1, close)
            val tail = s.substring(close + 1)
            val port = if (tail.startsWith(":")) tail.substring(1) else ""
            return host to port
        }
        val colon = s.lastIndexOf(':')
        return if (colon >= 0) s.substring(0, colon) to s.substring(colon + 1) else s to ""
    }

    private fun parsePort(s: String): Int? = s.toIntOrNull()?.takeIf { it in 1..65535 }

    private fun linkName(fragment: String?, host: String, port: Int): String =
        fragment?.let { pctDecode(it) }?.takeIf { it.isNotEmpty() } ?: "$host:$port"

    /** base64 兼容：标准/URL-safe、有无 padding、内含换行空白；失败返回 null */
    private fun b64ToString(s: String): String? {
        var clean = s.filter { !it.isWhitespace() }.replace('-', '+').replace('_', '/')
        if (clean.isEmpty()) return null
        val rem = clean.length % 4
        if (rem == 1) return null
        if (rem != 0) clean += "=".repeat(4 - rem)
        return try {
            String(Base64.getDecoder().decode(clean), Charsets.UTF_8)
        } catch (e: Exception) {
            null
        }
    }

    /** percent-decode，但保留 '+' 原样（URLDecoder 会把 '+' 变成空格，不能用） */
    internal fun pctDecode(s: String): String {
        if ('%' !in s) return s
        val out = StringBuilder()
        val buf = ByteArrayOutputStream()
        fun flush() {
            if (buf.size() > 0) {
                out.append(buf.toString(Charsets.UTF_8.name()))
                buf.reset()
            }
        }
        fun hex(c: Char): Int = when (c) {
            in '0'..'9' -> c - '0'
            in 'a'..'f' -> c - 'a' + 10
            in 'A'..'F' -> c - 'A' + 10
            else -> -1
        }
        var i = 0
        while (i < s.length) {
            val c = s[i]
            if (c == '%' && i + 2 < s.length && hex(s[i + 1]) >= 0 && hex(s[i + 2]) >= 0) {
                buf.write(hex(s[i + 1]) * 16 + hex(s[i + 2]))
                i += 3
            } else {
                flush()
                out.append(c)
                i++
            }
        }
        flush()
        return out.toString()
    }

    private fun parseQuery(q: String): Map<String, String> {
        val map = LinkedHashMap<String, String>()
        if (q.isEmpty()) return map
        for (pair in q.split('&')) {
            if (pair.isEmpty()) continue
            val eq = pair.indexOf('=')
            val key = if (eq >= 0) pair.substring(0, eq) else pair
            val value = if (eq >= 0) pair.substring(eq + 1) else ""
            if (key.isNotEmpty()) map[pctDecode(key)] = pctDecode(value)
        }
        return map
    }

    private fun alpnList(value: String?): List<String>? {
        if (value.isNullOrEmpty()) return null
        val list = value.split(',').map { it.trim() }.filter { it.isNotEmpty() }
        return list.takeIf { it.isNotEmpty() }
    }

    private fun isInsecure(params: Map<String, String>): Boolean {
        for (key in listOf("allowInsecure", "allow_insecure", "insecure", "skip-cert-verify")) {
            val v = params[key] ?: continue
            if (v == "1" || v.equals("true", ignoreCase = true)) return true
        }
        return false
    }
}
