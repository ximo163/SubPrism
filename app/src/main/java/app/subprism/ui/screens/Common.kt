package app.subprism.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import app.subprism.core.Generator
import app.subprism.core.Policy
import app.subprism.core.RuleConfig
import app.subprism.ui.kit.Option
import app.subprism.ui.kit.Overlay
import app.subprism.ui.kit.palette
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

fun policyTitle(policy: String): String = when (policy) {
    Policy.PROXY -> "走代理"
    Policy.DIRECT -> "直连"
    Policy.REJECT -> "拦截"
    else -> policy
}

@Composable
fun policyColor(policy: String): Color = when (policy) {
    Policy.DIRECT -> palette.green
    Policy.REJECT -> palette.red
    else -> palette.accent
}

/** 选择流量去向：三个固定选项，加上当前方案里的分组。 */
fun Overlay.pickPolicy(config: RuleConfig, current: String?, title: String = "流量去向", onPick: (String) -> Unit) =
    sheet(title, (Policy.builtIn + config.groups.map { it.name }).map { p ->
        Option(policyTitle(p), selected = p == current) { onPick(p) }
    })

fun mainGroupName(config: RuleConfig): String =
    if (config.keepsOriginal) "机场的主分组"
    else config.groups.firstOrNull { !it.userCreated }?.name ?: Generator.DEFAULT_GROUP

fun timeAgo(time: Long): String {
    val minutes = (System.currentTimeMillis() - time) / 60_000
    return when {
        minutes < 1 -> "刚刚"
        minutes < 60 -> "$minutes 分钟前"
        minutes < 24 * 60 -> "${minutes / 60} 小时前"
        else -> SimpleDateFormat("M月d日 HH:mm", Locale.CHINA).format(Date(time))
    }
}

fun date(time: Long): String = SimpleDateFormat("yyyy-MM-dd", Locale.CHINA).format(Date(time))

fun bytes(n: Long): String {
    var value = n.toDouble()
    val units = listOf("B", "KB", "MB", "GB", "TB")
    var i = 0
    while (value >= 1024 && i < units.lastIndex) { value /= 1024; i++ }
    return String.format(Locale.ROOT, if (i < 3) "%.0f %s" else "%.1f %s", value, units[i])
}
