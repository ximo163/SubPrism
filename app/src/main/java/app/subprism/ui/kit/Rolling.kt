package app.subprism.ui.kit

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextStyle
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.transform

/**
 * 滚动数字：只有变了的那几位向上滚一格，滚完停住让人看清，再换下一个。
 * [target] 变得再快，也按固定节奏取最新值；逐个数字地转只会是一团虚影。
 */
@Composable
fun RollingNumber(target: Int, style: TextStyle, color: Color) {
    val latest by rememberUpdatedState(target)
    val shown by remember { snapshotFlow { latest }.paced(300) }.collectAsState(target)
    val fixed = style.copy(fontFeatureSettings = "tnum") // 等宽数字，滚动时不左右抖
    val text = "$shown"
    Row(Modifier.clearAndSetSemantics { contentDescription = text }) {
        text.forEachIndexed { i, digit ->
            // 从个位数起编号，位数增加时原来的各位不错位
            key(text.length - i) {
                AnimatedContent(
                    digit, label = "digit",
                    transitionSpec = {
                        (slideInVertically(tween(180)) { it } + fadeIn(tween(180))) togetherWith
                            (slideOutVertically(tween(180)) { -it } + fadeOut(tween(120))) using SizeTransform(clip = true)
                    },
                ) { Label("$it", style = fixed, color = color) }
            }
        }
    }
}

/** 每隔 [millis] 毫秒最多放行一个值，中间的跳过，最后一个一定会到。 */
internal fun <T> Flow<T>.paced(millis: Long): Flow<T> = conflate().transform { emit(it); delay(millis) }
