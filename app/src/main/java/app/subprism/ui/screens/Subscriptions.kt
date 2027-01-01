package app.subprism.ui.screens

import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import app.subprism.core.Expiry
import app.subprism.core.OwnNodes
import app.subprism.core.text
import app.subprism.data.Clash
import app.subprism.data.ConfigProvider
import app.subprism.data.Fetcher
import app.subprism.data.LinkServer
import app.subprism.data.Repository
import app.subprism.data.Subscription
import app.subprism.ui.LocalLinkServer
import app.subprism.ui.LocalRepository
import app.subprism.ui.observe
import app.subprism.ui.onIo
import app.subprism.ui.kit.AddButton
import app.subprism.ui.kit.Avatar
import app.subprism.ui.kit.Badge
import app.subprism.ui.kit.Cell
import app.subprism.ui.kit.Field
import app.subprism.ui.kit.FilledButton
import app.subprism.ui.kit.Icon
import app.subprism.ui.kit.Icons
import app.subprism.ui.kit.Label
import app.subprism.ui.kit.LocalNavigator
import app.subprism.ui.kit.LocalOverlay
import app.subprism.ui.kit.Option
import app.subprism.ui.kit.ProfileHeader
import app.subprism.ui.kit.Screen
import app.subprism.ui.kit.SearchField
import app.subprism.ui.kit.TextAction
import app.subprism.ui.kit.Toggle
import app.subprism.ui.kit.Type
import app.subprism.ui.kit.cellPadding
import app.subprism.ui.kit.fadePress
import app.subprism.ui.kit.group
import app.subprism.ui.kit.palette
import app.subprism.ui.kit.rows
import app.subprism.ui.kit.telegram
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.snakeyaml.engine.v2.nodes.MappingNode

private suspend fun Repository.refreshAsync(id: String): Result<Unit> =
    onIo { runCatching { refresh(id); Unit } }

@Composable
fun SubscriptionsHome() {
    val nav = LocalNavigator.current
    val repository = LocalRepository.current
    val context = LocalContext.current
    val overlay = LocalOverlay.current
    val state by repository.state.observe()
    val server by LocalLinkServer.current.state.observe()
    val lan = lanAddresses(state.listen && state.lan)
    val add = { nav.push { SubscriptionEdit(null) } }
    Screen(
        "订阅", large = true,
        add = AddButton("添加订阅", add),
    ) {
        linkStatus(context, repository, overlay, state, server, lan)
        if (state.subscriptions.isEmpty()) {
            item { Empty(add) }
        } else {
            group(state.subscriptions, header = "我的订阅", key = { it.id }, inset = 78.dp) { sub ->
                Cell(
                    sub.name.ifBlank { "正在获取…" },
                    subtitle = sub.error ?: summary(sub),
                    subtitleColor = if (sub.error != null) palette.red else palette.secondary,
                    leading = { Avatar(sub.name, sub.id) },
                    below = sub.traffic?.let { traffic -> { TrafficSummary(traffic) } },
                    trailing = {
                        Icon(
                            Icons.Copy, palette.accent, description = "复制链接",
                            modifier = Modifier.fadePress(scale = 0.8f) { copyLink(context, repository, overlay, sub, server) }.padding(8.dp),
                        )
                    },
                ) { nav.push { SubscriptionDetail(sub.id) } }
            }
        }
    }
}

private fun summary(sub: Subscription) =
    if (sub.own) "自建 · ${sub.nodeCount} 个节点" else "${sub.nodeCount} 个节点 · ${timeAgo(sub.fetchedAt)}更新"

@Composable
private fun Empty(add: () -> Unit) = Column(
    Modifier.fillMaxWidth().padding(start = 32.dp, end = 32.dp, top = 56.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally,
) {
    Box(Modifier.size(84.dp).clip(CircleShape).background(palette.accent.copy(alpha = 0.12f)), Alignment.Center) {
        Icon(Icons.Layers, palette.accent, size = 44.dp)
    }
    Label("还没有订阅", style = Type.title)
    Label("填入机场的订阅链接，或粘贴自己搭建的节点，配好分流规则，再把生成的链接交给 Clash。以后更新订阅，规则也不会丢。", style = Type.sub, color = palette.secondary, align = TextAlign.Center)
    FilledButton("添加订阅", Modifier.padding(top = 8.dp), onClick = add)
}

@Composable
fun SubscriptionDetail(id: String) {
    val repository = LocalRepository.current
    val nav = LocalNavigator.current
    val overlay = LocalOverlay.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val state by repository.state.observe()
    val server by LocalLinkServer.current.state.observe()
    val logs by repository.logs.state.observe()
    val lan = lanAddresses(state.lan)
    // 删除后的退场动画期间，仍显示进入页面时的内容
    val initial = remember { repository.subscription(id) }
    val sub = state.subscriptions.firstOrNull { it.id == id } ?: initial ?: return
    val latestLog = logs.firstOrNull { it.subscriptionId == id }
    var busy by remember { mutableStateOf(false) }

    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/yaml")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            busy = true
            val result = onIo {
                runCatching {
                    val yaml = repository.generate(id)
                    context.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(yaml.toByteArray()) }
                }
            }
            busy = false
            result.fold({ overlay.toast("已导出") }, { overlay.alert("导出失败", it.message.orEmpty()) })
        }
    }

    fun refresh() {
        if (busy) return
        busy = true
        scope.launch {
            val result = repository.refreshAsync(id)
            busy = false
            result.fold({ overlay.toast("订阅已更新") }, { overlay.alert("更新失败", it.message.orEmpty()) })
        }
    }

    fun openClash() {
        if (!Clash.open(context)) overlay.alert("没有找到 Clash Meta", "它可能没有安装，或装在别的空间里。复制链接后手动粘贴也可以用。")
    }

    fun import(url: String) {
        val lifecycle = (context as ComponentActivity).lifecycle
        var covered = false
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_STOP) covered = true }
        lifecycle.addObserver(observer)
        if (!Clash.import(context, sub, url, state.updateHours)) {
            lifecycle.removeObserver(observer)
            return openClash()
        }
        scope.launch {
            // 兜底：Clash 的页面打开时会完全盖住本页（ON_STOP）；一直没被盖住，说明它没有响应，改用链接
            onIo { delay(2500) }
            lifecycle.removeObserver(observer)
            if (covered || !lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) return@launch
            copyLink(context, repository, overlay, sub, server, silent = true)
            overlay.confirm(
                "Clash 没有打开导入页", "链接已经复制好了，可以手动添加：在 Clash 里点“配置”→ 右上角加号 →“从 URL 导入”，粘贴后保存。", "打开 Clash",
            ) { openClash() }
        }
    }

    fun chooseImport() {
        val content = ConfigProvider.uri(context, sub).toString()
        if (sub.traffic == null || !Clash.showsTraffic(context)) return import(content)
        overlay.sheet(
            "在 Clash 里显示流量和到期时间吗？\n要显示的话，以后在 Clash 里更新时需要开着 SubPrism。",
            listOf(
                Option("显示流量和到期时间") {
                    if (server is LinkServer.State.Failed) return@Option overlay.alert("端口被占用", "请先到首页换一个端口，再重新导入。")
                    startListening(context, repository)
                    import(LinkServer.url(state.port, sub))
                },
                Option("不显示，更新时不用开 SubPrism") { import(content) },
            ),
        )
    }

    val linked = sub.servedAt > 0
    // Clash 更新时会顺便拉取机场的，不用提醒
    val fetches = !sub.own && state.fetchOnServe
    val nodesChanged = linked && !fetches && sub.fetchedAt > sub.servedAt
    val outdated = nodesChanged || linked && state.rulesChangedAt > sub.servedAt

    Screen(if (telegram) "" else sub.name, onBack = { nav.pop() }, action = { TextAction("编辑") { nav.push { if (sub.own) OwnEdit(id) else SubscriptionEdit(id) } } }) {
        item {
            ProfileHeader(sub.name, sub.id, sub.error ?: if (sub.own) summary(sub) else "${timeAgo(sub.fetchedAt)}更新", error = sub.error != null)
        }
        item {
            Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!linked) FilledButton("导入 Clash Meta", enabled = sub.fetchedAt > 0) { chooseImport() }
                else FilledButton(
                    if (nodesChanged) "节点有改动，去 Clash 更新" else if (outdated) "规则有改动，去 Clash 更新" else "打开 Clash Meta",
                    color = if (outdated) palette.orange else palette.accent,
                ) {
                    openClash()
                }
                Label(
                    if (!linked) "导入一次即可。之后在 Clash 里点更新，就会拿到" +
                        if (fetches || sub.own) "最新节点和你的规则。" else "你的规则；想要最新节点，先在这里点“立即更新”。"
                    else "Clash 上次取走配置：${timeAgo(sub.servedAt)}",
                    Modifier.fillMaxWidth(), style = Type.caption, color = palette.secondary, align = TextAlign.Center,
                )
            }
        }
        sub.traffic?.let { traffic ->
            rows({
                Column(Modifier.fillMaxWidth().padding(cellPadding, 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row {
                        Label("剩余 ${bytes(traffic.left)}", Modifier.weight(1f))
                        Label("共 ${bytes(traffic.total)}", color = palette.secondary)
                    }
                    traffic.leftRatio?.let { TrafficBar(it) }
                    Expiry.of(traffic.expireAt)?.let { expiry ->
                        val date = date(traffic.expireAt)
                        Label(if (expiry.near) "$date，${expiry.text}" else "$date 到期", style = Type.caption, color = expiryColor(expiry))
                    }
                }
            }, header = "流量")
        }
        rows(
            {
                Cell(
                    "复制链接", subtitle = LinkServer.url(state.port, sub, state.linkHost(lan)), subtitleLines = 1, leading = { Badge(Icons.Link, palette.purple) },
                    trailing = { Icon(Icons.Copy, palette.accent) },
                ) { copyLink(context, repository, overlay, sub, server) }
            },
            if (sub.own) null else {
                { Cell("立即更新", value = if (busy) "请稍候…" else null, leading = { Badge(Icons.Refresh, palette.accent) }) { refresh() } }
            },
            if (sub.error != null && latestLog != null) {
                { Cell("查看请求日志", leading = { Badge(Icons.Doc, palette.orange) }, chevron = true) { nav.push { LogDetail(latestLog.id) } } }
            } else null,
            {
                Cell("预览最终规则", leading = { Badge(Icons.Search, palette.orange) }, chevron = true) { nav.push { RulesPreview(id) } }
            },
            {
                Cell("节点", value = "${sub.nodeCount}", leading = { Badge(Icons.Server, palette.green) }, chevron = true) {
                    nav.push { Nodes(id) }
                }
            },
            {
                Cell("导出配置文件", leading = { Badge(Icons.Doc, palette.gray) }) {
                    if (!busy) export.launch("${sub.name}.yaml")
                }
            },
            if (linked) {
                { Cell("重新导入 Clash Meta", leading = { Badge(Icons.Send, palette.orange) }) { chooseImport() } }
            } else null,
            inset = 58.dp,
        )
        rows({
            Cell("删除订阅", titleColor = palette.red) {
                val lost = if (sub.own) "节点信息只存在这台手机上，删除后要重新粘贴链接才能找回。" else ""
                overlay.confirm("删除“${sub.name}”？", lost + "Clash 里已导入的配置会保留，但无法再更新。", "删除", destructive = true) {
                    repository.delete(id)
                    nav.pop()
                }
            }
        })
    }
}

@Composable
private fun Nodes(id: String) {
    val repository = LocalRepository.current
    val nav = LocalNavigator.current
    var query by rememberSaveable { mutableStateOf("") }
    val state by repository.state.observe()
    val sub = state.subscriptions.firstOrNull { it.id == id }
    val own = sub?.own == true
    val nodes by produceState<List<MappingNode>?>(null, sub?.fetchedAt) {
        val loaded = onIo { runCatching { repository.cached(id) }.getOrNull()?.proxies.orEmpty() }
        nav.awaitSettled()
        value = loaded
    }
    Screen(
        "节点", onBack = { nav.pop() }, search = { SearchField(query, { query = it }, "搜索节点") },
        action = if (own) { { TextAction("添加") { nav.push { NodeAdd(id) } } } } else null,
    ) {
        val shown = nodes.orEmpty().filter { it.text("name")!!.contains(query.trim(), ignoreCase = true) }
        if (shown.isNotEmpty()) group(shown, key = { it.text("name")!! }) { node ->
            if (own) NodeCell(node) { nav.push { NodeEdit(id, node) } } else Cell(node.text("name")!!, value = node.text("type"))
        } else if (nodes != null) item { EmptyText("没有节点") }
    }
}

@Composable
fun EmptyText(text: String) = Label(
    text, Modifier.fillMaxWidth().padding(32.dp, 64.dp), color = palette.secondary, align = TextAlign.Center,
)

@Composable
fun SubscriptionEdit(id: String?) {
    val repository = LocalRepository.current
    val nav = LocalNavigator.current
    val overlay = LocalOverlay.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val old = remember { id?.let(repository::subscription) }
    var name by rememberSaveable { mutableStateOf(old?.name.orEmpty()) }
    var url by rememberSaveable { mutableStateOf(old?.url.orEmpty()) }
    var agent by rememberSaveable { mutableStateOf(old?.userAgent ?: Fetcher.DEFAULT_USER_AGENT) }
    var ignore by rememberSaveable { mutableStateOf(old?.ignoreCertificate ?: false) }
    var busy by remember { mutableStateOf(false) }
    // 新建时也可以直接粘贴节点，成为一份自建订阅；刚开始输入时还看不出是什么，先不下结论
    val found = remember(url) { if (id != null || url.length < 8 || OwnNodes.isUrl(url)) null else OwnNodes.read(url) }
    val own = !found?.proxies.isNullOrEmpty()
    val valid = own || url.trim().let { u ->
        (u.startsWith("http://") || u.startsWith("https://")) && !Uri.parse(u).host.isNullOrEmpty()
    }

    fun submit() {
        busy = true
        scope.launch {
            if (own) {
                val result = onIo { runCatching { repository.saveOwn(name.trim(), found!!.proxies) } }
                busy = false
                result.fold({ saved -> nav.replace { SubscriptionDetail(saved) } }, { overlay.alert("保存失败", it.message.orEmpty()) })
                return@launch
            }
            val saved = repository.save(id, name.trim(), url.trim(), agent.trim().ifEmpty { Fetcher.DEFAULT_USER_AGENT }, ignore)
            val result = repository.refreshAsync(saved)
            busy = false
            result.onFailure { overlay.alert("已保存，但拉取失败", it.message.orEmpty()) }
            if (id == null && result.isSuccess) nav.replace { SubscriptionDetail(saved) } else nav.pop()
        }
    }

    Screen(
        if (id == null) "添加订阅" else "编辑订阅", onBack = { nav.pop() },
        action = { TextAction(if (busy) "拉取中…" else "完成", enabled = valid && !busy) { submit() } },
    ) {
        if (id != null) sourceInput(context, url, null, "订阅链接", "https://…", null) { url = it }
        else sourceInput(
            context, url, found, "订阅链接或节点", "https://… 或 ss://…",
            "自己搭建的节点直接粘贴分享链接，每行一条，不同协议可以混着，会成为一份独立的订阅。",
        ) { url = it }
        rows(
            { Field(name, { name = it }, if (own) "不填则叫“自建节点”" else "不填则用机场提供的名称", Modifier.fillMaxWidth().padding(cellPadding, 12.dp)) },
            header = "名称",
        )
        if (own) return@Screen // 下面是拉取机场订阅用的选项
        rows(
            { Field(agent, { agent = it }, Fetcher.DEFAULT_USER_AGENT, Modifier.fillMaxWidth().padding(cellPadding, 12.dp)) },
            {
                Cell("选择常用标识", titleColor = palette.accent) {
                    overlay.sheet("客户端标识", Fetcher.userAgents.map { ua -> Option(ua, ua == agent) { agent = ua } })
                }
            },
            header = "客户端标识（User-Agent）",
            footer = "有的机场只认特定客户端，或按客户端下发不同节点。拉取失败、节点偏少时换一个试试。",
        )
        rows(
            { Cell("忽略证书错误", trailing = { Toggle(ignore, { ignore = it }) }) },
            footer = "只在机场证书过期或无效时打开。打开后，网络中间人可能看到或篡改订阅内容。",
        )
    }
}
