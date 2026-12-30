package app.subprism.ui.kit

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.subprism.data.Style

class Palette(
    val background: Color,
    val cell: Color,
    val pressed: Color,
    val text: Color,
    val secondary: Color,
    val tertiary: Color,
    val separator: Color,
    val fill: Color,
    /** 导航栏底色。 */
    val bar: Color,
    /** 导航栏上的标题和按钮。 */
    val onBar: Color,
    val barAction: Color,
    val accent: Color,
    val green: Color,
    val red: Color,
    val orange: Color,
    val purple: Color,
    val gray: Color,
)

/** iOS 系统色。 */
private val iosLight = Palette(
    background = Color(0xFFF2F2F7), cell = Color.White, pressed = Color(0xFFD9D9DE),
    text = Color.Black, secondary = Color(0xFF6D6D72), tertiary = Color(0xFFB4B4B9),
    separator = Color(0xFFC6C6C8), fill = Color(0xFFE4E4E9),
    bar = Color(0xF7F8F8FA), onBar = Color.Black, barAction = Color(0xFF007AFF),
    accent = Color(0xFF007AFF), green = Color(0xFF34C759), red = Color(0xFFFF3B30),
    orange = Color(0xFFFF9500), purple = Color(0xFFAF52DE), gray = Color(0xFF8E8E93),
)

private val iosDark = Palette(
    background = Color.Black, cell = Color(0xFF1C1C1E), pressed = Color(0xFF3A3A3C),
    text = Color.White, secondary = Color(0xFF98989F), tertiary = Color(0xFF5A5A5F),
    separator = Color(0xFF38383A), fill = Color(0xFF2C2C2E),
    bar = Color(0xF7161618), onBar = Color.White, barAction = Color(0xFF0A84FF),
    accent = Color(0xFF0A84FF), green = Color(0xFF30D158), red = Color(0xFFFF453A),
    orange = Color(0xFFFF9F0A), purple = Color(0xFFBF5AF2), gray = Color(0xFF8E8E93),
)

/** 改版前 Telegram 安卓版的经典蓝。 */
private val telegramLight = Palette(
    background = Color(0xFFF0F0F0), cell = Color.White, pressed = Color(0xFFE8E8E8),
    text = Color(0xFF222222), secondary = Color(0xFF7A7E83), tertiary = Color(0xFFA8ACB0),
    separator = Color(0xFFDDDDDD), fill = Color(0xFFDADDE0),
    bar = Color(0xFF527DA3), onBar = Color.White, barAction = Color.White,
    accent = Color(0xFF3A8CCF), green = Color(0xFF3FA648), red = Color(0xFFCC2929),
    orange = Color(0xFFE08A2C), purple = Color(0xFF8E85EE), gray = Color(0xFF8A8F94),
)

/** 改版前 Telegram 的深蓝夜间主题。 */
private val telegramDark = Palette(
    background = Color(0xFF151E27), cell = Color(0xFF1D2733), pressed = Color(0xFF2A3744),
    text = Color.White, secondary = Color(0xFF7D8B99), tertiary = Color(0xFF586675),
    separator = Color(0xFF111A22), fill = Color(0xFF35424F),
    bar = Color(0xFF242D39), onBar = Color.White, barAction = Color.White,
    accent = Color(0xFF64B5F6), green = Color(0xFF6CC27A), red = Color(0xFFEC7E7E),
    orange = Color(0xFFE9A35B), purple = Color(0xFFA79CF5), gray = Color(0xFF8291A0),
)

private val LocalPalette = staticCompositionLocalOf { iosLight }
private val LocalStyle = staticCompositionLocalOf { Style.IOS }

val palette: Palette @Composable get() = LocalPalette.current
val telegram: Boolean @Composable get() = LocalStyle.current == Style.TELEGRAM

/** 列表行的左右留白。 */
val cellPadding: Dp @Composable get() = if (telegram) 21.dp else 16.dp

object Type {
    val largeTitle = TextStyle(fontSize = 32.sp, fontWeight = FontWeight.Bold, lineHeight = 40.sp)
    private val iosTitle = TextStyle(fontSize = 17.sp, fontWeight = FontWeight.SemiBold, lineHeight = 22.sp)
    private val iosBody = TextStyle(fontSize = 17.sp, lineHeight = 22.sp)
    private val telegramTitle = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.Medium, lineHeight = 21.sp)
    private val telegramBody = TextStyle(fontSize = 16.sp, lineHeight = 21.sp)
    val title: TextStyle @Composable get() = if (telegram) telegramTitle else iosTitle
    val body: TextStyle @Composable get() = if (telegram) telegramBody else iosBody
    /** Telegram 顶栏和对话框的标题。 */
    val barTitle = TextStyle(fontSize = 20.sp, fontWeight = FontWeight.Medium, lineHeight = 26.sp)
    val sub = TextStyle(fontSize = 14.sp, lineHeight = 19.sp)
    val caption = TextStyle(fontSize = 13.sp, lineHeight = 18.sp)
    val tab = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Medium, lineHeight = 13.sp)
}

@Composable
fun AppTheme(style: Style, content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val colors = when (style) {
        Style.IOS -> if (dark) iosDark else iosLight
        Style.TELEGRAM -> if (dark) telegramDark else telegramLight
    }
    CompositionLocalProvider(LocalPalette provides colors, LocalStyle provides style, content = content)
}
