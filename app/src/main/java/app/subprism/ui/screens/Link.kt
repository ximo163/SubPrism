package app.subprism.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import app.subprism.data.AppState
import app.subprism.data.Lan
import app.subprism.data.LanAddress
import app.subprism.data.LinkServer
import app.subprism.data.LinkService
import app.subprism.data.Repository
import app.subprism.data.Subscription
import app.subprism.ui.kit.Cell
import app.subprism.ui.kit.Option
import app.subprism.ui.kit.Overlay
import app.subprism.ui.kit.Toggle
import app.subprism.ui.kit.palette
import app.subprism.ui.kit.rows
import kotlinx.coroutines.delay

/** 可供其它设备访问的地址；没有统一的变化通知，所以页面在前台时隔几秒看一次。 */
@Composable
fun lanAddresses(enabled: Boolean): List<LanAddress> {
    val lifecycle = (LocalContext.current as ComponentActivity).lifecycle
    val addresses by produceState(emptyList<LanAddress>(), enabled) {
        value = emptyList()
        if (enabled) lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                value = Lan.addresses()
                delay(3000)
            }
        }
    }
    return addresses
}

/** 首页顶部的链接服务状态：各个地址是否监听成功、开关、复制链接用哪个地址；失败时可一键换端口。 */
fun LazyListScope.linkStatus(
    context: Context, repository: Repository, overlay: Overlay, state: AppState, server: LinkServer.State, addresses: List<LanAddress>,
) {
    val on = server as? LinkServer.State.On
    val localFailed = state.listen && server is LinkServer.State.Failed
    val failed = localFailed || state.listen && !on?.failed.isNullOrEmpty()
    val lan = if (on != null && state.listen) addresses.filter(state::listensOn) else emptyList()
    fun changePort() {
        val port = LinkServer.freePort(state.port)
        repository.update { it.copy(port = port, listen = true) }
        LinkService.sync(context, repository.state.value)
        overlay.toast("已换到端口 $port，请重新复制链接")
    }
    fun chooseHost() = overlay.sheet(
        "复制链接时用哪个地址",
        listOf(Option("${LinkServer.LOCAL}（这台手机用）", state.linkHost(lan) == LinkServer.LOCAL) { repository.update { it.copy(linkNetwork = null) } }) +
            lan.map { a -> Option("${a.ip}（${a.title}，其它设备用）", state.linkHost(lan) == a.ip) { repository.update { it.copy(linkNetwork = a.network) } } },
    )
    val lanRows = lan.map<LanAddress, @Composable () -> Unit> { a ->
        {
            val (color, text) = when (a.ip) {
                in on!!.lan -> palette.green to "其它设备可以访问"
                in on.failed -> palette.red to "监听失败，端口被占用"
                else -> palette.orange to "正在启动…"
            }
            Cell(
                "${a.ip}:${state.port}", subtitle = "${a.title} · $text", subtitleColor = color,
                leading = { StatusDot(color, live = a.ip in on.lan) },
            )
        }
    }
    rows(
        {
            val (color, text) = when {
                !state.listen -> palette.gray to "已关闭"
                server is LinkServer.State.On -> palette.green to "监听成功"
                localFailed -> palette.red to "监听失败，端口被占用"
                else -> palette.orange to "正在启动…"
            }
            Cell(
                "127.0.0.1:${state.port}", subtitle = text, subtitleColor = color,
                leading = { StatusDot(color, live = state.listen && server is LinkServer.State.On) },
                trailing = {
                    Toggle(state.listen, { on ->
                        repository.update { it.copy(listen = on) }
                        LinkService.sync(context, repository.state.value)
                    })
                },
            ) { overlay.sheet("端口 ${state.port}。换端口后，原来的链接会失效", listOf(Option("换一个端口") { changePort() })) }
        },
        *lanRows.toTypedArray(),
        if (on != null && state.listen && state.lan && lan.isEmpty()) {
            {
                Cell(
                    "局域网", subtitle = if (addresses.isEmpty()) "没有连上 Wi-Fi，其它设备暂时访问不到" else "没有勾选要监听的地址",
                    subtitleColor = palette.orange, leading = { StatusDot(palette.orange, live = false) },
                )
            }
        } else null,
        if (lan.isNotEmpty()) { { Cell("复制链接使用", value = state.linkHost(lan), chevron = true) { chooseHost() } } } else null,
        if (failed) { { Cell("换一个端口", titleColor = palette.accent) { changePort() } } } else null,
        header = "本机链接",
        footer = when {
            !state.listen -> "打开后，可以把订阅的链接复制到 Clash 使用。"
            failed -> "换端口后，要在 Clash 里换成新链接。"
            else -> "Clash 更新订阅时，需要 SubPrism 开着；更新完就可以划掉。"
        },
        inset = 50.dp,
    )
}

/** 状态圆点；监听中时向外扩散一圈光晕。 */
@Composable
private fun StatusDot(color: Color, live: Boolean) {
    val tint by animateColorAsState(color, tween(300), label = "dot")
    Box(Modifier.size(22.dp), Alignment.Center) {
        if (live) {
            val pulse by rememberInfiniteTransition(label = "pulse")
                .animateFloat(0f, 1f, infiniteRepeatable(tween(1800, easing = LinearOutSlowInEasing)), label = "pulse")
            Box(
                Modifier.size(22.dp).graphicsLayer {
                    scaleX = 0.45f + 0.55f * pulse
                    scaleY = scaleX
                    alpha = 0.45f * (1f - pulse)
                }.background(tint, CircleShape),
            )
        }
        Box(Modifier.size(10.dp).background(tint, CircleShape))
    }
}

/** 要用到本机链接时，服务没开就打开。 */
fun startListening(context: Context, repository: Repository) {
    if (repository.state.value.listen) return
    repository.update { it.copy(listen = true) }
    LinkService.sync(context, repository.state.value)
}

/** 复制订阅的链接，地址用首页选定的那个；服务没开时顺便打开。[silent] 是给这台手机上的 Clash 兜底用的，总是本机地址。 */
fun copyLink(context: Context, repository: Repository, overlay: Overlay, sub: Subscription, server: LinkServer.State, silent: Boolean = false) {
    startListening(context, repository)
    val state = repository.state.value
    val host = if (silent || !state.lan) LinkServer.LOCAL else state.linkHost(Lan.addresses())
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    clipboard.setPrimaryClip(ClipData.newPlainText("SubPrism", LinkServer.url(state.port, sub, host)))
    if (silent) return
    if (server is LinkServer.State.Failed) overlay.alert("端口被占用", "链接已复制，但现在还不能用。请到首页换一个端口，再重新复制。")
    else if (host != LinkServer.LOCAL) overlay.toast("已复制 $host 的链接，给其它设备用")
    else overlay.toast("链接已复制，到 Clash 里新建 URL 配置粘贴")
}
