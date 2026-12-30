package app.subprism.ui.kit

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

private val radius = 12.dp
private val margin = 16.dp

/**
 * 分组列表：iOS 是带边距的圆角卡片，Telegram 是通栏白底、灰带分隔、蓝色小标题。
 * 每行是独立的惰性条目，几百行也不卡。
 */
fun <T> LazyListScope.group(
    items: List<T>,
    header: String? = null,
    footer: String? = null,
    key: ((T) -> Any)? = null,
    inset: Dp = 16.dp,
    row: @Composable (T) -> Unit,
) {
    item { GroupHeader(header) }
    items(items.size, key?.let { k -> { i: Int -> k(items[i]) } }) { i ->
        val last = i == items.lastIndex
        if (telegram) {
            Column(Modifier.fillMaxWidth().background(palette.cell)) {
                row(items[i])
                Line(if (last) 0.dp else if (inset == 16.dp) 21.dp else inset + 8.dp)
            }
        } else {
            val top = if (i == 0) radius else 0.dp
            val bottom = if (last) radius else 0.dp
            Column(
                Modifier.padding(horizontal = margin).fillMaxWidth()
                    .clip(RoundedCornerShape(top, top, bottom, bottom)).background(palette.cell),
            ) {
                row(items[i])
                if (!last) Line(inset)
            }
        }
    }
    if (footer != null) item {
        val side = if (telegram) 21.dp else margin * 2
        Label(footer, Modifier.padding(start = side, end = side, top = 7.dp), style = Type.caption, color = palette.secondary)
    }
}

/** 固定几行的分组；传 null 的行不显示。 */
fun LazyListScope.rows(
    vararg rows: (@Composable () -> Unit)?,
    header: String? = null,
    footer: String? = null,
    inset: Dp = 16.dp,
) = group(rows.filterNotNull(), header, footer, inset = inset) { it() }

@Composable
private fun GroupHeader(text: String?) = when {
    telegram -> Column(Modifier.fillMaxWidth()) {
        Spacer(Modifier.height(12.dp))
        Line(0.dp)
        if (text != null) Label(
            text, Modifier.fillMaxWidth().background(palette.cell).padding(start = 21.dp, end = 21.dp, top = 14.dp, bottom = 6.dp),
            style = Type.title.copy(fontSize = Type.sub.fontSize * 1.07f), color = palette.accent,
        )
    }
    text != null -> Label(
        text, Modifier.padding(start = margin * 2, end = margin * 2, top = 22.dp, bottom = 7.dp),
        style = Type.caption, color = palette.secondary,
    )
    else -> Spacer(Modifier.height(22.dp))
}

@Composable
private fun Line(inset: Dp) =
    Box(Modifier.padding(start = inset).fillMaxWidth().height(0.5.dp).background(palette.separator))

@Composable
fun Cell(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    value: String? = null,
    titleColor: Color = palette.text,
    subtitleColor: Color = palette.secondary,
    subtitleLines: Int = 2,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    chevron: Boolean = false,
    below: (@Composable () -> Unit)? = null,
    onClick: (() -> Unit)? = null,
) {
    Row(
        modifier.fillMaxWidth()
            .then(if (onClick != null) Modifier.pressable(palette.cell, onClick = onClick) else Modifier)
            .heightIn(min = if (telegram) 50.dp else 46.dp).padding(horizontal = cellPadding, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(if (telegram) 15.dp else 12.dp),
    ) {
        leading?.invoke()
        Column(Modifier.weight(1f)) {
            Label(title, color = titleColor, maxLines = 2)
            if (!subtitle.isNullOrEmpty()) Label(subtitle, style = Type.sub, color = subtitleColor, maxLines = subtitleLines)
            below?.invoke()
        }
        // Telegram 用蓝字表示可改的值，不画箭头
        if (value != null) Label(
            value, Modifier.widthIn(max = 190.dp), color = if (telegram && onClick != null) palette.accent else palette.secondary, maxLines = 1,
        )
        trailing?.invoke()
        if (chevron && !telegram) Icon(Icons.Chevron, palette.tertiary, size = 16.dp)
    }
}

/** 行首图标：iOS 设置页的彩色方块；Telegram 是灰色线条图标。 */
@Composable
fun Badge(icon: ImageVector, color: Color) =
    if (telegram) Box(Modifier.size(30.dp), Alignment.CenterStart) { Icon(icon, palette.gray) }
    else Box(Modifier.size(30.dp).clip(RoundedCornerShape(7.dp)).background(color), Alignment.Center) {
        Icon(icon, Color.White, size = 19.dp)
    }

private val avatarColors = listOf(
    0xFFFF885E to 0xFFFF516A, 0xFFFFCD6A to 0xFFFFA85C, 0xFF82B1FF to 0xFF665FFF,
    0xFFA0DE7E to 0xFF54CB68, 0xFF53EDD6 to 0xFF28C9B7, 0xFF72D5FD to 0xFF2A9EF1, 0xFFE0A2F3 to 0xFFD669ED,
)

/** Telegram 式渐变头像。 */
@Composable
fun Avatar(name: String, seed: String, size: Dp = 50.dp) {
    val (from, to) = avatarColors[Math.floorMod(seed.hashCode(), avatarColors.size)]
    val initial = name.firstOrNull { it.isLetterOrDigit() }?.uppercase() ?: "#"
    Box(
        Modifier.size(size).clip(CircleShape).background(Brush.verticalGradient(listOf(Color(from), Color(to)))),
        Alignment.Center,
    ) { Label(initial, style = Type.title.copy(fontSize = Type.title.fontSize * (size / 42.dp)), color = Color.White) }
}

/** 详情页头部：iOS 居中大头像；Telegram 是顶栏向下延伸的蓝色区域，头像在左。 */
@Composable
fun ProfileHeader(name: String, seed: String, status: String, error: Boolean) {
    if (telegram) Row(
        Modifier.fillMaxWidth().background(palette.bar).padding(start = 21.dp, end = 21.dp, top = 6.dp, bottom = 18.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        Avatar(name, seed, 64.dp)
        Column(Modifier.weight(1f)) {
            Label(name, style = Type.barTitle, color = palette.onBar, maxLines = 2)
            Label(status, Modifier.padding(top = 2.dp), style = Type.sub, color = if (error) Color(0xFFFFD2CC) else Color(0xFFD5E8F7))
        }
    } else Column(
        Modifier.fillMaxWidth().padding(top = 16.dp, start = 32.dp, end = 32.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp), horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Avatar(name, seed, 84.dp)
        Label(name, Modifier.padding(top = 8.dp), style = Type.largeTitle.copy(fontSize = Type.title.fontSize * 1.4f), align = TextAlign.Center)
        Label(status, style = Type.sub, align = TextAlign.Center, color = if (error) palette.red else palette.secondary)
    }
}

@Composable
fun CheckCircle(checked: Boolean) {
    val fill by animateFloatAsState(if (checked) 1f else 0f, if (checked) Motion.bouncy() else tween(140), label = "check")
    Box(
        Modifier.size(24.dp).clip(CircleShape)
            .then(if (telegram) Modifier.border(1.5.dp, palette.tertiary, CircleShape) else Modifier.background(palette.fill)),
        Alignment.Center,
    ) {
        Box(
            Modifier.fillMaxSize().graphicsLayer { scaleX = fill; scaleY = fill }.background(palette.accent, CircleShape),
            Alignment.Center,
        ) { Icon(Icons.Check, Color.White, size = 16.dp) }
    }
}
