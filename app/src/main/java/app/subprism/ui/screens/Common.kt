package app.subprism.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import app.subprism.core.Expiry
import app.subprism.core.Generator
import app.subprism.core.Policy
import app.subprism.core.RuleConfig
import app.subprism.core.Scheme
import app.subprism.core.Traffic
import app.subprism.ui.kit.Label
import app.subprism.ui.kit.Motion
import app.subprism.ui.kit.Option
import app.subprism.ui.kit.Overlay
import app.subprism.ui.kit.Type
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

/** 去向的名称；分组不在当前方案里时注明。 */
fun policyLabel(config: RuleConfig, policy: String): String =
    policyTitle(policy) + if (Scheme.isMissing(config, policy)) "（当前方案没有）" else ""

@Composable
fun policyColor(config: RuleConfig, policy: String): Color = if (Scheme.isMissing(config, policy)) palette.orange else policyColor(policy)

/** 分组不在当前方案里时，说明流量实际怎么走；正常时为 null。 */
fun missingNote(config: RuleConfig, policy: String, blocking: Set<String>): String? = when {
    !Scheme.isMissing(config, policy) -> null
    policy in blocking -> "当前方案没有，按拦截处理"
    config.keepsOriginal -> "当前方案没有，机场也没有同名分组时走主分组"
    else -> "当前方案没有，暂时走主分组"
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

/** 流量余量条：填充的是剩余部分，越用越短；快用完时变色。 */
@Composable
fun TrafficBar(ratio: Float, modifier: Modifier = Modifier) {
    val fill by animateFloatAsState(ratio, Motion.smooth(), label = "traffic")
    val color = if (ratio < 0.1f) palette.red else if (ratio < 0.2f) palette.orange else palette.accent
    Box(modifier.fillMaxWidth().height(5.dp).clip(CircleShape).background(palette.fill)) {
        Box(Modifier.fillMaxWidth(fill.coerceIn(0f, 1f)).fillMaxHeight().background(color, CircleShape))
    }
}

@Composable
fun expiryColor(expiry: Expiry): Color = when (expiry.level) {
    Expiry.Level.NORMAL -> palette.secondary
    Expiry.Level.SOON -> palette.orange
    Expiry.Level.URGENT -> palette.red
}

/** 首页订阅下方的一块：剩余流量、到期时间、余量条。机场没给的部分不显示。 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TrafficSummary(traffic: Traffic) {
    val ratio = traffic.leftRatio
    val expiry = Expiry.of(traffic.expireAt)
    // 一行放不下时（窄屏或大字体）换行，不截断
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        if (ratio != null) Label("剩余 ${bytes(traffic.left)}", Modifier.padding(end = 8.dp), style = Type.sub, color = palette.secondary, maxLines = 1)
        if (expiry != null) Label(expiry.text, style = Type.sub, color = expiryColor(expiry), maxLines = 1)
    }
    if (ratio != null) TrafficBar(ratio, Modifier.padding(top = 6.dp, bottom = 2.dp))
}
