package app.subprism.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.unit.dp
import app.subprism.BuildConfig
import app.subprism.data.Appearance
import app.subprism.data.Style
import app.subprism.ui.LocalRepository
import app.subprism.ui.observe
import app.subprism.ui.kit.Badge
import app.subprism.ui.kit.Cell
import app.subprism.ui.kit.Icons
import app.subprism.ui.kit.LocalNavigator
import app.subprism.ui.kit.LocalOverlay
import app.subprism.ui.kit.Option
import app.subprism.ui.kit.Screen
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
    val state by repository.state.observe()
    val logs by repository.logs.state.observe()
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
