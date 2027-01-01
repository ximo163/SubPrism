package app.subprism.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.subprism.BuildConfig
import app.subprism.data.Appearance
import app.subprism.data.LinkService
import app.subprism.data.Style
import app.subprism.ui.LocalRepository
import app.subprism.ui.observe
import app.subprism.ui.kit.Badge
import app.subprism.ui.kit.Cell
import app.subprism.ui.kit.CheckCircle
import app.subprism.ui.kit.Icons
import app.subprism.ui.kit.LocalNavigator
import app.subprism.ui.kit.LocalOverlay
import app.subprism.ui.kit.Option
import app.subprism.ui.kit.Screen
import app.subprism.ui.kit.Toggle
import app.subprism.ui.kit.group
import app.subprism.ui.kit.palette
import app.subprism.ui.kit.rows

private fun styleTitle(style: Style) = when (style) {
    Style.IOS -> "iOS"
    Style.TELEGRAM -> "Telegram"
}

private fun appearanceTitle(appearance: Appearance) = when (appearance) {
    Appearance.SYSTEM -> "跟随系统"
    Appearance.LIGHT -> "浅色"
    Appearance.DARK -> "深色"
}

private fun hours(n: Int) = if (n == 0) "关闭" else "每 $n 小时"

@Composable
fun SettingsHome() {
    val repository = LocalRepository.current
    val overlay = LocalOverlay.current
    val nav = LocalNavigator.current
    val context = LocalContext.current
    val state by repository.state.observe()
    val logs by repository.logs.state.observe()
    val addresses = lanAddresses(state.lan)
    Screen("设置", large = true) {
        rows(
            {
                Cell("界面风格", leading = { Badge(Icons.Palette, palette.purple) }, value = styleTitle(state.style), chevron = true) {
                    overlay.sheet("界面风格", Style.entries.map { s ->
                        Option(styleTitle(s), s == state.style) { repository.update { it.copy(style = s) } }
                    })
                }
            },
            {
                Cell("深浅色", leading = { Badge(Icons.Contrast, palette.gray) }, value = appearanceTitle(state.appearance), chevron = true) {
                    overlay.sheet("深浅色", Appearance.entries.map { a ->
                        Option(appearanceTitle(a), a == state.appearance) { repository.update { it.copy(appearance = a) } }
                    })
                }
            },
            inset = 58.dp,
        )
        rows(
            {
                Cell("自动更新", leading = { Badge(Icons.Clock, palette.accent) }, value = hours(state.updateHours), chevron = true) {
                    overlay.sheet("Clash 自动更新配置", listOf(0, 6, 12, 24, 72).map { h ->
                        Option(hours(h), h == state.updateHours) { repository.update { it.copy(updateHours = h) } }
                    })
                }
            },
            footer = "导入 Clash 时使用。已经导入的配置，请在 Clash 的配置属性里修改。", inset = 58.dp,
        )
        rows(
            {
                Cell("更新时拉取机场", leading = { Badge(Icons.Refresh, palette.green) }, trailing = {
                    Toggle(state.fetchOnServe, { on -> repository.update { it.copy(fetchOnServe = on) } })
                })
            },
            footer = if (state.fetchOnServe) "Clash 来更新时，先去机场拉取最新节点。关闭后直接用上次保存的节点，规则改动照样生效。"
            else "Clash 来更新时不访问机场，用上次保存的节点和流量信息。想要最新节点，在订阅详情里点“立即更新”。",
            inset = 58.dp,
        )
        rows(
            {
                Cell("允许局域网访问", leading = { Badge(Icons.Globe, palette.accent) }, trailing = {
                    Toggle(state.lan, { on ->
                        repository.update { it.copy(lan = on, listen = it.listen || on) }
                        LinkService.sync(context, repository.state.value)
                    })
                })
            },
            footer = "打开后，同一 Wi-Fi 里的其它设备也能用链接取配置，需要 SubPrism 开着。链接等同于密码，在公共 Wi-Fi 下请关闭。",
            inset = 58.dp,
        )
        if (state.lan && addresses.isNotEmpty()) group(
            addresses, header = "监听哪些地址", footer = "默认全部监听，VPN 除外。按网络记住，换了 Wi-Fi、地址变了也有效。",
        ) { a ->
            val checked = state.listensOn(a)
            Cell(a.ip, subtitle = "${a.title} · ${a.network}", trailing = { CheckCircle(checked) }) {
                repository.update { it.copy(lanNetworks = it.lanNetworks + (a.network to !checked)) }
                LinkService.sync(context, repository.state.value)
            }
        }
        rows(
            {
                Cell("请求日志", leading = { Badge(Icons.Doc, palette.gray) }, value = if (logs.isEmpty()) "无" else "${logs.size}", chevron = true) {
                    nav.push { Logs() }
                }
            },
            header = "排查问题", footer = "记录每次拉取订阅的请求和响应，失败时可以看机场返回了什么。", inset = 58.dp,
        )
        rows(
            { Cell("版本", leading = { Badge(Icons.Info, palette.gray) }, value = BuildConfig.VERSION_NAME) },
            {
                Cell("规则来源", leading = { Badge(Icons.Doc, palette.orange) }, chevron = true) {
                    overlay.alert(
                        "规则来源",
                        "内置 ${repository.catalog.ruleSets.size} 个规则集、${repository.catalog.templates.size} 个方案，取自 subconverter（GPL-3.0），" +
                            "其中包含 ACL4SSR（CC BY-SA 4.0）、DivineEngine、lhie1、NobyDa 的规则。",
                    )
                }
            },
            header = "关于", inset = 58.dp,
        )
    }
}
