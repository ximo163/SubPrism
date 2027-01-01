package app.subprism.data

import android.content.Context
import android.net.Uri
import android.util.AtomicFile
import app.subprism.core.Catalog
import app.subprism.core.Generator
import app.subprism.core.OwnNodes
import app.subprism.core.RuleConfig
import app.subprism.core.Scheme
import app.subprism.core.Source
import java.io.File
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.UUID
import javax.net.ssl.SSLException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.Json
import org.snakeyaml.engine.v2.nodes.MappingNode

class Repository(private val context: Context) {
    private val json = Json { ignoreUnknownKeys = true }
    private val file = AtomicFile(File(context.filesDir, "state.json"))
    private val sources = File(context.filesDir, "sources").apply { mkdirs() }
    private val generator = Generator({ catalog.blocking }, ::readRules)

    val catalog: Catalog by lazy {
        json.decodeFromString(context.assets.open("catalog.json").use { it.readBytes().decodeToString() })
    }

    /** 每次联网拉取的详细记录，在“设置 → 请求日志”里查看。 */
    val logs by lazy { RequestLogs(File(context.filesDir, "requests.json")) }

    private val mutable = MutableStateFlow(load())
    val state: StateFlow<AppState> = mutable.asStateFlow()

    private fun load(): AppState =
        if (file.baseFile.exists()) json.decodeFromString(file.readFully().decodeToString())
        else AppState(rules = Scheme.apply(RuleConfig(), catalog.templates.first()))

    @Synchronized
    fun update(change: (AppState) -> AppState) {
        val old = mutable.value
        var new = change(old)
        if (new.rules != old.rules) new = new.copy(rulesChangedAt = System.currentTimeMillis())
        if (new == old) return
        val out = file.startWrite()
        try {
            out.write(json.encodeToString(AppState.serializer(), new).toByteArray())
            file.finishWrite(out)
        } catch (e: Exception) {
            file.failWrite(out)
            throw e
        }
        mutable.value = new
    }

    fun updateRules(change: (RuleConfig) -> RuleConfig) = update { it.copy(rules = change(it.rules)) }

    fun subscription(id: String) = state.value.subscriptions.firstOrNull { it.id == id }

    private fun updateSubscription(id: String, change: (Subscription) -> Subscription) =
        update { s -> s.copy(subscriptions = s.subscriptions.map { if (it.id == id) change(it) else it }) }

    /** 新增或保存订阅，返回 id。改了地址或标识时，旧的缓存仍保留到下次拉取成功。 */
    fun save(id: String?, name: String, url: String, userAgent: String, ignoreCertificate: Boolean): String {
        if (id != null) {
            updateSubscription(id) {
                it.copy(name = name, url = url, userAgent = userAgent, ignoreCertificate = ignoreCertificate)
            }
            return id
        }
        val sub = Subscription(newId(), newId() + newId(), name, url, userAgent, ignoreCertificate)
        update { it.copy(subscriptions = it.subscriptions + sub) }
        return sub.id
    }

    /** 新建自建订阅，返回 id。 */
    fun saveOwn(name: String, proxies: List<MappingNode>): String {
        val sub = Subscription(
            newId(), newId() + newId(), name.ifBlank { Source.freeName("自建节点", state.value.subscriptions.map { it.name }.toSet()) }, url = "",
            nodeCount = proxies.size, fetchedAt = System.currentTimeMillis(),
        )
        store(sub.id, OwnNodes.write(proxies))
        update { it.copy(subscriptions = it.subscriptions + sub) }
        return sub.id
    }

    /** 修改自建订阅的节点。[change] 抛出异常则什么都不改。 */
    @Synchronized
    fun editNodes(id: String, change: (List<MappingNode>) -> List<MappingNode>) {
        val proxies = change(checkNotNull(cached(id)) { "找不到这份订阅的节点" }.proxies)
        store(id, OwnNodes.write(proxies))
        updateSubscription(id) { it.copy(nodeCount = proxies.size, fetchedAt = System.currentTimeMillis()) }
    }

    fun rename(id: String, name: String) = updateSubscription(id) { it.copy(name = name) }

    fun delete(id: String) {
        update { s -> s.copy(subscriptions = s.subscriptions.filter { it.id != id }) }
        cache(id).delete()
        logs.forget(id)
    }

    /** 先写临时文件再改名，中途失败不会损坏原来的内容。 */
    private fun store(id: String, content: String) {
        val temp = File.createTempFile("fetch", null, context.cacheDir)
        temp.writeText(content)
        check(temp.renameTo(cache(id))) { "写入缓存失败" }
    }

    /** 拉取订阅并缓存。失败时记录原因并抛出，已有缓存不受影响。自建订阅直接返回本机的节点。 */
    fun refresh(id: String): Source {
        val sub = subscription(id) ?: throw IllegalArgumentException("订阅已删除")
        if (sub.own) return checkNotNull(cached(id)) { "找不到这份订阅的节点" }
        val exchanges = mutableListOf<Exchange>()
        var received = ""
        try {
            val response = Fetcher.fetch(sub.url, sub.userAgent, sub.ignoreCertificate, exchanges)
            received = response.body
            val source = Source.parse(response.body)
            received = "" // 里面是节点密码，认出来以后就不能再进日志
            store(id, response.body)
            updateSubscription(id) {
                it.copy(
                    name = it.name.ifBlank { response.title?.takeIf(String::isNotBlank) ?: hostOf(it.url) },
                    nodeCount = source.proxies.size, traffic = response.traffic,
                    fetchedAt = System.currentTimeMillis(), error = null,
                )
            }
            logRequest(id, exchanges.map { it.copy(body = "") }, null)
            return source
        } catch (e: Exception) {
            val message = describe(e)
            updateSubscription(id) { it.copy(name = it.name.ifBlank { hostOf(it.url) }, error = message) }
            // 收到了内容却认不出节点时，内容开头是判断原因的关键
            logRequest(id, exchanges.map { if (it.status == 200) it.copy(body = received.take(BODY_LIMIT)) else it }, e)
            throw IllegalStateException(message, e)
        }
    }

    private fun logRequest(id: String, exchanges: List<Exchange>, error: Exception?) {
        val name = subscription(id)?.name ?: return // 拉取途中被删除了
        // 连同起因逐层记下，例如证书错误的真正原因在里层
        val exception = error?.let { e -> generateSequence<Throwable>(e) { it.cause }.joinToString("\n") { "${it.javaClass.name}: ${it.message}" } }
        logs.add(RequestLog(newId(), System.currentTimeMillis(), id, name, exchanges, error?.let(::describe), exception))
    }

    fun cached(id: String): Source? = cache(id).takeIf { it.exists() }?.let { Source.parse(it.readText()) }

    /**
     * 生成配置要用的节点。拉取失败但有缓存时用缓存，这样机场临时不可用也不影响规则改动生效；
     * 失败原因已由 [refresh] 记在订阅上，界面会显示。用户关闭了拉取时直接用缓存，还没有缓存才去拉取。
     */
    private fun nodesToServe(id: String): Source {
        if (!state.value.fetchOnServe) cached(id)?.let { return it }
        return try {
            refresh(id)
        } catch (e: IllegalStateException) {
            cached(id) ?: throw e
        }
    }

    /** 生成最终配置，与 Clash 取到的一致。 */
    fun generate(id: String): String = generator.generate(nodesToServe(id), state.value.rules).yaml

    /** 预览用：以缓存的订阅和当前规则生成，不联网；还没有缓存时才去拉取。 */
    fun preview(id: String): Generator.Result = generator.generate(cached(id) ?: refresh(id), state.value.rules)

    /** 供 Clash 读取。[host] 见 [Generator.generate]。 */
    fun serve(token: String, host: String? = null): String? {
        val sub = state.value.subscriptions.firstOrNull { it.token == token } ?: return null
        val source = nodesToServe(sub.id)
        val servedAt = System.currentTimeMillis() // 晚于拉取、早于读规则：之后再有改动，才算 Clash 还没取到
        val yaml = generator.generate(source, state.value.rules, host).yaml
        updateSubscription(sub.id) { it.copy(servedAt = servedAt) }
        return yaml
    }

    fun readRules(path: String): List<String> =
        context.assets.open("rules/$path.list").bufferedReader().useLines { l -> l.filter(String::isNotEmpty).toList() }

    private fun cache(id: String) = File(sources, id)
    private fun newId() = UUID.randomUUID().toString().replace("-", "")
    private fun hostOf(url: String) = Uri.parse(url).host ?: "未命名订阅"

    private fun describe(e: Exception): String = when (e) {
        is UnknownHostException -> "找不到机场的服务器，请检查网络或订阅地址"
        is SocketTimeoutException -> "连接机场超时"
        is ConnectException -> "连不上机场的服务器"
        is SSLException -> "机场的证书有问题，可在编辑页打开“忽略证书错误”"
        else -> e.message ?: e.javaClass.simpleName
    }
}
