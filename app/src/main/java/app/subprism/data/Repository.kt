package app.subprism.data

import android.content.Context
import android.net.Uri
import android.util.AtomicFile
import app.subprism.core.Catalog
import app.subprism.core.Generator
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

class Repository(private val context: Context) {
    private val json = Json { ignoreUnknownKeys = true }
    private val file = AtomicFile(File(context.filesDir, "state.json"))
    private val sources = File(context.filesDir, "sources").apply { mkdirs() }
    private val generator = Generator(::readRules)

    val catalog: Catalog by lazy {
        json.decodeFromString(context.assets.open("catalog.json").use { it.readBytes().decodeToString() })
    }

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

    fun delete(id: String) {
        update { s -> s.copy(subscriptions = s.subscriptions.filter { it.id != id }) }
        cache(id).delete()
    }

    /** 拉取订阅并缓存。失败时记录原因并抛出，已有缓存不受影响。 */
    fun refresh(id: String): Source {
        val sub = subscription(id) ?: throw IllegalArgumentException("订阅已删除")
        try {
            val response = Fetcher.fetch(sub.url, sub.userAgent, sub.ignoreCertificate)
            val source = Source.parse(response.body)
            val temp = File.createTempFile("fetch", null, context.cacheDir)
            temp.writeText(response.body)
            check(temp.renameTo(cache(id))) { "写入缓存失败" }
            updateSubscription(id) {
                it.copy(
                    name = it.name.ifBlank { response.title?.takeIf(String::isNotBlank) ?: hostOf(it.url) },
                    nodeCount = source.proxies.size, traffic = response.traffic,
                    fetchedAt = System.currentTimeMillis(), error = null,
                )
            }
            return source
        } catch (e: Exception) {
            val message = describe(e)
            updateSubscription(id) { it.copy(name = it.name.ifBlank { hostOf(it.url) }, error = message) }
            throw IllegalStateException(message, e)
        }
    }

    fun cached(id: String): Source? = cache(id).takeIf { it.exists() }?.let { Source.parse(it.readText()) }

    /**
     * 生成最终配置。拉取失败但有缓存时用缓存，这样机场临时不可用也不影响规则改动生效；
     * 失败原因已由 [refresh] 记在订阅上，界面会显示。
     */
    fun generate(id: String): String {
        val source = try {
            refresh(id)
        } catch (e: IllegalStateException) {
            cached(id) ?: throw e
        }
        return generator.generate(source, state.value.rules).yaml
    }

    /** 预览用：以缓存的订阅和当前规则生成，不联网；还没有缓存时才去拉取。 */
    fun preview(id: String): Generator.Result = generator.generate(cached(id) ?: refresh(id), state.value.rules)

    /** 供 Clash 读取。 */
    fun serve(token: String): String? {
        val sub = state.value.subscriptions.firstOrNull { it.token == token } ?: return null
        val startedAt = System.currentTimeMillis()
        val yaml = generate(sub.id)
        updateSubscription(sub.id) { it.copy(servedAt = startedAt) }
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
