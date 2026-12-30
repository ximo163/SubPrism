package app.subprism.ui.kit

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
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

/** 按下时整块变色，没有水波纹。 */
fun Modifier.pressable(normal: Color, enabled: Boolean = true, onClick: () -> Unit): Modifier = composed {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    background(if (pressed) palette.pressed else normal)
        .clickable(source, indication = null, enabled = enabled, role = Role.Button, onClick = onClick)
}

/** 按下时变淡，用于文字和图标按钮。 */
fun Modifier.fadePress(enabled: Boolean = true, onClick: () -> Unit): Modifier = composed {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    alpha(if (pressed) 0.4f else 1f)
        .clickable(source, indication = null, enabled = enabled, role = Role.Button, onClick = onClick)
}

@Composable
fun Toggle(checked: Boolean, onChange: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    val track by animateColorAsState(if (checked) palette.green else palette.fill, label = "track")
    val x by animateDpAsState(if (checked) 22.dp else 2.dp, label = "thumb")
    Box(
        modifier.size(51.dp, 31.dp).clip(CircleShape).background(track)
            .toggleable(checked, remember { MutableInteractionSource() }, null, role = Role.Switch, onValueChange = onChange),
    ) {
        Box(Modifier.offset { IntOffset(x.roundToPx(), 2.dp.roundToPx()) }.size(27.dp).shadow(2.dp, CircleShape).background(Color.White, CircleShape))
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
        modifier.fillMaxWidth().alpha(if (enabled) 1f else 0.4f).fadePress(enabled, onClick)
            .clip(RoundedCornerShape(12.dp)).background(color).heightIn(min = 50.dp),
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
) = BasicTextField(
    value, onChange, modifier,
    singleLine = singleLine,
    maxLines = if (singleLine) 1 else 6,
    textStyle = Type.body.copy(color = palette.text),
    cursorBrush = SolidColor(palette.accent),
    keyboardOptions = keyboard,
    decorationBox = { inner ->
        Box(contentAlignment = Alignment.CenterStart) {
            if (value.isEmpty()) Label(hint, color = palette.tertiary, maxLines = if (singleLine) 1 else 3)
            inner()
        }
    },
)

@Composable
fun SearchField(value: String, onChange: (String) -> Unit, hint: String, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(palette.fill)
            .padding(horizontal = 9.dp).heightIn(min = 38.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Search, palette.gray, size = 18.dp)
        Field(value, onChange, hint, Modifier.weight(1f).padding(horizontal = 7.dp))
        if (value.isNotEmpty()) {
            Box(
                Modifier.fadePress { onChange("") }.size(18.dp).background(palette.gray, CircleShape),
                Alignment.Center,
            ) { Icon(Icons.Close, palette.fill, size = 14.dp, description = "清空") }
        }
    }
}
