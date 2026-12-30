package app.subprism.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext

/** 数据会在后台线程更新（例如 Clash 来取配置时），统一回到主线程再通知界面。 */
@Composable
fun <T> StateFlow<T>.observe(): State<T> = collectAsState(Dispatchers.Main.immediate)

/** 在后台执行 [block]，并保证回到主线程后才继续。 */
suspend fun <T> onIo(block: suspend CoroutineScope.() -> T): T =
    withContext(Dispatchers.Main.immediate) { withContext(Dispatchers.IO, block) }
