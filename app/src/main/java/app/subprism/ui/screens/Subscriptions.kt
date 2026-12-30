package app.subprism.ui.screens

import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import app.subprism.core.text
import app.subprism.data.Clash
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
    val add = { nav.push { SubscriptionEdit(null) } }
    Screen(
        "订阅", large = true,
        add = AddButton("添加订阅", add),
    ) {
        linkStatus(context, repository, overlay, state, server)
        if (state.subscriptions.isEmpty()) {
            item { Empty(add) }
        } else {
            group(state.subscriptions, header = "我的订阅", key = { it.id }, inset = 78.dp) { sub ->
                Cell(
                    sub.name.ifBlank { "正在获取…" },
                    subtitle = sub.error ?: summary(sub),
                    subtitleColor = if (sub.error != null) palette.red else palette.secondary,
                    leading = { Avatar(sub.name, sub.id) },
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

private fun summary(sub: Subscription) = buildString {
    append("${sub.nodeCount} 个节点 · ${timeAgo(sub.fetchedAt)}更新")
    sub.traffic?.let { append("\n剩余 ${bytes((it.total - it.used).coerceAtLeast(0))}") }
}

@Composable
private fun Empty(add: () -> Unit) = Column(
    Modifier.fillMaxWidth().padding(start = 32.dp, end = 32.dp, top = 56.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally,
) {
    Box(Modifier.size(84.dp).clip(CircleShape).background(palette.accent.copy(alpha = 0.12f)), Alignment.Center) {
        Icon(Icons.Layers, palette.accent, size = 44.dp)
    }
    Label("还没有订阅", style = Type.title)
    Label("填入机场的订阅链接，配好分流规则，再把生成的链接交给 Clash。以后更新订阅，规则也不会丢。", style = Type.sub, color = palette.secondary, align = TextAlign.Center)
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
    // 删除后的退场动画期间，仍显示进入页面时的内容
    val initial = remember { repository.subscription(id) }
    val sub = state.subscriptions.firstOrNull { it.id == id } ?: initial ?: return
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

    fun import() {
        val lifecycle = (context as ComponentActivity).lifecycle
        var covered = false
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_STOP) covered = true }
        lifecycle.addObserver(observer)
        if (!Clash.import(context, sub, state.updateHours)) {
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

    val linked = sub.servedAt > 0
    val outdated = linked && state.rulesChangedAt > sub.servedAt

    Screen(if (telegram) "" else sub.name, onBack = { nav.pop() }, action = { TextAction("编辑") { nav.push { SubscriptionEdit(id) } } }) {
        item {
            ProfileHeader(sub.name, sub.id, sub.error ?: "${timeAgo(sub.fetchedAt)}更新", error = sub.error != null)
        }
        item {
            Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!linked) FilledButton("导入 Clash Meta", enabled = sub.fetchedAt > 0) { import() }
                else FilledButton(if (outdated) "规则有改动，去 Clash 更新" else "打开 Clash Meta", color = if (outdated) palette.orange else palette.accent) {
                    openClash()
                }
                Label(
                    if (!linked) "导入一次即可。之后在 Clash 里点更新，就会拿到最新节点和你的规则。"
                    else "Clash 上次取走配置：${timeAgo(sub.servedAt)}",
                    Modifier.fillMaxWidth(), style = Type.caption, color = palette.secondary, align = TextAlign.Center,
                )
            }
        }
        sub.traffic?.let { traffic ->
            rows({
                Column(Modifier.fillMaxWidth().padding(cellPadding, 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row {
                        Label("已用 ${bytes(traffic.used)}", Modifier.weight(1f))
                        Label("共 ${bytes(traffic.total)}", color = palette.secondary)
                    }
                    val ratio = if (traffic.total > 0) (traffic.used.toFloat() / traffic.total).coerceIn(0f, 1f) else 0f
                    Box(Modifier.fillMaxWidth().height(6.dp).clip(CircleShape).background(palette.fill)) {
                        Box(Modifier.fillMaxWidth(ratio).fillMaxHeight().background(if (ratio > 0.9f) palette.red else palette.accent))
                    }
                    if (traffic.expireAt > 0) Label("${date(traffic.expireAt)} 到期", style = Type.caption, color = palette.secondary)
                }
            }, header = "流量")
        }
        rows(
            {
                Cell(
                    "复制链接", subtitle = LinkServer.url(state.port, sub), subtitleLines = 1, leading = { Badge(Icons.Link, palette.purple) },
                    trailing = { Icon(Icons.Copy, palette.accent) },
                ) { copyLink(context, repository, overlay, sub, server) }
            },
            {
                Cell("立即更新", value = if (busy) "请稍候…" else null, leading = { Badge(Icons.Refresh, palette.accent) }) { refresh() }
            },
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
                { Cell("重新导入 Clash Meta", leading = { Badge(Icons.Send, palette.orange) }) { import() } }
            } else null,
            inset = 58.dp,
        )
        rows({
            Cell("删除订阅", titleColor = palette.red) {
                overlay.confirm("删除“${sub.name}”？", "Clash 里已导入的配置会保留，但无法再更新。", "删除", destructive = true) {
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
    val nodes by produceState<List<Pair<String, String>>?>(null) {
        val loaded = onIo {
            runCatching { repository.cached(id) }.getOrNull()?.proxies?.map { it.text("name")!! to it.text("type").orEmpty() }.orEmpty()
        }
        nav.awaitSettled()
        value = loaded
    }
    Screen("节点", onBack = { nav.pop() }, search = { SearchField(query, { query = it }, "搜索节点") }) {
        val shown = nodes.orEmpty().filter { it.first.contains(query.trim(), ignoreCase = true) }
        if (shown.isNotEmpty()) group(shown, key = { it.first }) { (name, type) -> Cell(name, value = type) }
        else if (nodes != null) item { EmptyText("没有节点") }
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
    val valid = url.trim().let { u ->
        (u.startsWith("http://") || u.startsWith("https://")) && !Uri.parse(u).host.isNullOrEmpty()
    }

    fun submit() {
        busy = true
        scope.launch {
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
        rows(
            {
                Field(
                    url, { url = it.filterNot(Char::isWhitespace) }, "https://…", Modifier.fillMaxWidth().padding(cellPadding, 12.dp),
                    singleLine = false, keyboard = KeyboardOptions(keyboardType = KeyboardType.Uri, autoCorrectEnabled = false),
                )
            },
            if (url.isEmpty()) {
                {
                    Cell("粘贴", titleColor = palette.accent) {
                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        val text = clipboard.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
                        url = text.filterNot(Char::isWhitespace)
                    }
                }
            } else null,
            header = "订阅链接",
        )
        rows(
            { Field(name, { name = it }, "不填则用机场提供的名称", Modifier.fillMaxWidth().padding(cellPadding, 12.dp)) },
            header = "名称",
        )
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
