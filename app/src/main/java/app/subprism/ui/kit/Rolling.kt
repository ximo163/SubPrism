package app.subprism.ui.kit

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextStyle
import kotlin.math.floor
import kotlin.math.pow

/** 里程表式滚动数字：个位连续转动，低位从 9 转到 0 时带动高一位。 */
@Composable
fun RollingNumber(target: Int, style: TextStyle, color: Color) {
    val value by animateFloatAsState(target.toFloat(), spring(stiffness = 120f), label = "rolling")
    val digits = target.toString().length
    Row(Modifier.clearAndSetSemantics { contentDescription = "$target" }) {
        for (place in digits - 1 downTo 0) {
            val turn = wheel(value.coerceAtLeast(0f), place)
            val digit = floor(turn).toInt()
            val part = turn - digit
            Box(Modifier.clipToBounds()) {
                val fixed = style.copy(fontFeatureSettings = "tnum") // 等宽数字，转动时不左右抖
                Label("${digit % 10}", Modifier.graphicsLayer { translationY = -part * size.height }, fixed, color)
                Label("${(digit + 1) % 10}", Modifier.graphicsLayer { translationY = (1f - part) * size.height }, fixed, color)
            }
        }
    }
}

/** 第 [place] 位（个位为 0）数字轮转到的位置；小数部分表示正在转向下一个数字。 */
internal fun wheel(value: Float, place: Int): Float {
    val scaled = value / 10f.pow(place)
    if (place == 0) return scaled % 10f
    val lower = wheel(value, place - 1)
    return floor(scaled) % 10f + (lower - 9f).coerceAtLeast(0f)
}
