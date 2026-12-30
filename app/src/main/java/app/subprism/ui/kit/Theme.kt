package app.subprism.ui.kit

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/** iOS 系统色。 */
class Palette(
    val background: Color,
    val cell: Color,
    val pressed: Color,
    val text: Color,
    val secondary: Color,
    val tertiary: Color,
    val separator: Color,
    val fill: Color,
    val bar: Color,
    val accent: Color,
    val green: Color,
    val red: Color,
    val orange: Color,
    val purple: Color,
    val gray: Color,
)

private val light = Palette(
    background = Color(0xFFF2F2F7), cell = Color.White, pressed = Color(0xFFD9D9DE),
    text = Color.Black, secondary = Color(0xFF6D6D72), tertiary = Color(0xFFB4B4B9),
    separator = Color(0xFFC6C6C8), fill = Color(0xFFE4E4E9), bar = Color(0xF7F8F8FA),
    accent = Color(0xFF007AFF), green = Color(0xFF34C759), red = Color(0xFFFF3B30),
    orange = Color(0xFFFF9500), purple = Color(0xFFAF52DE), gray = Color(0xFF8E8E93),
)

private val dark = Palette(
    background = Color.Black, cell = Color(0xFF1C1C1E), pressed = Color(0xFF3A3A3C),
    text = Color.White, secondary = Color(0xFF98989F), tertiary = Color(0xFF5A5A5F),
    separator = Color(0xFF38383A), fill = Color(0xFF2C2C2E), bar = Color(0xF7161618),
    accent = Color(0xFF0A84FF), green = Color(0xFF30D158), red = Color(0xFFFF453A),
    orange = Color(0xFFFF9F0A), purple = Color(0xFFBF5AF2), gray = Color(0xFF8E8E93),
)

private val LocalPalette = staticCompositionLocalOf { light }

val palette: Palette @Composable get() = LocalPalette.current

object Type {
    val largeTitle = TextStyle(fontSize = 32.sp, fontWeight = FontWeight.Bold, lineHeight = 40.sp)
    val title = TextStyle(fontSize = 17.sp, fontWeight = FontWeight.SemiBold, lineHeight = 22.sp)
    val body = TextStyle(fontSize = 17.sp, lineHeight = 22.sp)
    val sub = TextStyle(fontSize = 14.sp, lineHeight = 19.sp)
    val caption = TextStyle(fontSize = 13.sp, lineHeight = 18.sp)
    val tab = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Medium, lineHeight = 13.sp)
}

@Composable
fun AppTheme(content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalPalette provides if (isSystemInDarkTheme()) dark else light, content = content)
}
