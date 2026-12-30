package app.subprism.ui.kit

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp

@Composable
fun Label(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle = Type.body,
    color: Color = palette.text,
    maxLines: Int = Int.MAX_VALUE,
    align: TextAlign = TextAlign.Unspecified,
) = BasicText(text, modifier, style.copy(color = color, textAlign = align), maxLines = maxLines, overflow = TextOverflow.Ellipsis)

@Composable
fun Icon(icon: ImageVector, tint: Color, modifier: Modifier = Modifier, size: Dp = 24.dp, description: String? = null) =
    Image(icon, description, modifier.size(size), colorFilter = ColorFilter.tint(tint))

/** 按下时整块变色，松手后慢慢褪去；没有水波纹。 */
fun Modifier.pressable(
    normal: Color, enabled: Boolean = true, pressed: Color? = null, source: MutableInteractionSource? = null, onClick: () -> Unit,
): Modifier = composed {
    val source = source ?: remember { MutableInteractionSource() }
    val down by source.collectPressed()
    val color by animateColorAsState(if (down) pressed ?: palette.pressed else normal, tween(if (down) 40 else 320), label = "press")
    drawBehind { drawRect(color) }
        .clickable(source, indication = null, enabled = enabled, role = Role.Button, onClick = onClick)
}

/** 按下时变淡并略微缩小，松手弹回；用于按钮、文字和图标。 */
fun Modifier.fadePress(enabled: Boolean = true, scale: Float = 0.92f, dim: Float = 0.45f, onClick: () -> Unit): Modifier = composed {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectPressed()
    val alpha by animateFloatAsState(if (pressed) dim else 1f, tween(if (pressed) 40 else 260), label = "fade")
    pressScale(source, scale).graphicsLayer { this.alpha = alpha }
        .clickable(source, indication = null, enabled = enabled, role = Role.Button, onClick = onClick)
}

@Composable
fun Toggle(checked: Boolean, onChange: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    if (telegram) return TelegramToggle(checked, onChange, modifier)
    val source = remember { MutableInteractionSource() }
    val tick = rememberTick()
    val pressed by source.collectPressed()
    val track by animateColorAsState(if (checked) palette.green else palette.fill, tween(220), label = "track")
    // 按住时圆钮先向中间拉长，松手后带回弹滑到另一侧
    val width by animateDpAsState(if (pressed) 33.dp else 27.dp, Motion.smooth(), label = "width")
    val side by animateFloatAsState(if (checked) 1f else 0f, spring(0.7f, 420f), label = "side")
    Box(
        modifier.size(51.dp, 31.dp).clip(CircleShape).background(track)
            .toggleable(checked, source, null, role = Role.Switch) { tick(); onChange(it) },
    ) {
        Box(
            Modifier.offset { IntOffset((2.dp + (47.dp - width) * side).roundToPx(), 2.dp.roundToPx()) }
                .size(width, 27.dp).shadow(2.dp, CircleShape).background(Color.White, CircleShape),
        )
    }
}

/** 分段选择，滑块跟着 [pages] 的位置走：手指拖到哪就跟到哪，点击则带弹性地滑过去。 */
@Composable
fun Segmented(options: List<String>, pages: Pages, modifier: Modifier = Modifier) {
    val selected = pages.pager.currentPage
    val shape = RoundedCornerShape(if (telegram) 6.dp else 9.dp)
    val thumb = if (telegram) palette.accent else if (palette.text == Color.White) palette.tertiary else Color.White
    val tick = rememberTick()
    BoxWithConstraints(modifier.fillMaxWidth().clip(shape).background(palette.fill).padding(2.dp).height(32.dp)) {
        val width = maxWidth / options.size
        Box(
            Modifier.offset { IntOffset((width * pages.position).roundToPx(), 0) }.size(width, 32.dp)
                .background(thumb, RoundedCornerShape(if (telegram) 5.dp else 7.dp)),
        )
        Row(Modifier.fillMaxSize()) {
            options.forEachIndexed { i, text ->
                val source = remember { MutableInteractionSource() }
                Box(
                    Modifier.weight(1f).fillMaxSize().semantics { this.selected = i == selected }
                        .clickable(source, null, role = Role.Tab) { if (i != selected) tick(); pages.select(i) }.pressScale(source, 0.94f),
                    Alignment.Center,
                ) { Label(text, style = Type.sub.copy(fontWeight = FontWeight.Medium), color = if (telegram && i == selected) Color.White else palette.text) }
            }
        }
    }
}

/** 细轨道、白色圆点带描边，改版前 Telegram 的开关。 */
@Composable
private fun TelegramToggle(checked: Boolean, onChange: (Boolean) -> Unit, modifier: Modifier) {
    val source = remember { MutableInteractionSource() }
    val tick = rememberTick()
    val color by animateColorAsState(if (checked) Color(0xFF54B1EC) else palette.tertiary, tween(220), label = "track")
    val x by animateDpAsState(if (checked) 17.dp else 0.dp, spring(0.65f, 420f), label = "thumb")
    val cell = palette.cell
    Box(
        modifier.size(37.dp, 28.dp)
            .toggleable(checked, source, null, role = Role.Switch) { tick(); onChange(it) },
        Alignment.CenterStart,
    ) {
        Box(Modifier.padding(horizontal = 2.dp).fillMaxWidth().height(14.dp).background(color, CircleShape))
        Box(Modifier.offset { IntOffset(x.roundToPx(), 0) }.pressScale(source, 0.85f).size(20.dp).background(color, CircleShape).padding(2.dp).background(cell, CircleShape))
    }
}

@Composable
fun FilledButton(
    text: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    color: Color = palette.accent,
    onClick: () -> Unit,
) {
    Box(
        modifier.fillMaxWidth().alpha(if (enabled) 1f else 0.4f).fadePress(enabled, scale = 0.965f, dim = 0.8f, onClick = onClick)
            .clip(RoundedCornerShape(if (telegram) 6.dp else 12.dp)).background(color).heightIn(min = if (telegram) 46.dp else 50.dp),
        Alignment.Center,
    ) { Label(text, style = Type.title, color = Color.White) }
}

@Composable
fun Field(
    value: String,
    onChange: (String) -> Unit,
    hint: String,
    modifier: Modifier = Modifier,
    singleLine: Boolean = true,
    keyboard: KeyboardOptions = KeyboardOptions.Default,
    color: Color = palette.text,
    hintColor: Color = palette.tertiary,
    cursor: Color = palette.accent,
) = BasicTextField(
    value, onChange, modifier,
    singleLine = singleLine,
    maxLines = if (singleLine) 1 else 6,
    textStyle = Type.body.copy(color = color),
    cursorBrush = SolidColor(cursor),
    keyboardOptions = keyboard,
    decorationBox = { inner ->
        Box(contentAlignment = Alignment.CenterStart) {
            if (value.isEmpty()) Label(hint, color = hintColor, maxLines = if (singleLine) 1 else 3)
            inner()
        }
    },
)

@Composable
fun SearchField(value: String, onChange: (String) -> Unit, hint: String, modifier: Modifier = Modifier) {
    // Telegram 的搜索框在蓝色顶栏里，白字
    val soft = if (telegram) palette.onBar.copy(alpha = 0.7f) else palette.gray
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
            .background(if (telegram) Color(0x26FFFFFF) else palette.fill).padding(horizontal = 9.dp).heightIn(min = 38.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Search, soft, size = 18.dp)
        Field(
            value, onChange, hint, Modifier.weight(1f).padding(horizontal = 7.dp),
            color = if (telegram) palette.onBar else palette.text,
            hintColor = if (telegram) soft else palette.tertiary,
            cursor = if (telegram) palette.onBar else palette.accent,
        )
        if (value.isNotEmpty()) {
            Box(
                Modifier.fadePress { onChange("") }.size(18.dp).background(if (telegram) Color.Transparent else palette.gray, CircleShape),
                Alignment.Center,
            ) { Icon(Icons.Close, if (telegram) palette.onBar else palette.fill, size = if (telegram) 18.dp else 14.dp, description = "清空") }
        }
    }
}
