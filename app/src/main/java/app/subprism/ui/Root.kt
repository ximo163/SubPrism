package app.subprism.ui

import android.graphics.Color
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.subprism.data.Repository
import app.subprism.data.Style
import app.subprism.ui.kit.AppTheme
import app.subprism.ui.kit.Icon
import app.subprism.ui.kit.Icons
import app.subprism.ui.kit.Label
import app.subprism.ui.kit.LocalBottomBar
import app.subprism.ui.kit.LocalHomeTabs
import app.subprism.ui.kit.LocalNavigator
import app.subprism.ui.kit.LocalOverlay
import app.subprism.ui.kit.NavHost
import app.subprism.ui.kit.Navigator
import app.subprism.ui.kit.Overlay
import app.subprism.ui.kit.OverlayHost
import app.subprism.ui.kit.Type
import app.subprism.ui.kit.palette
import app.subprism.ui.kit.telegram
import app.subprism.ui.screens.RulesHome
import app.subprism.ui.screens.SettingsHome
import app.subprism.ui.screens.SubscriptionsHome

val LocalRepository = staticCompositionLocalOf<Repository> { error("no repository") }

@Composable
fun Root(repository: Repository) {
    val state by repository.state.collectAsState()
    SystemBars(state.style)
    AppTheme(state.style) {
        val navigator = remember { Navigator() }
        val overlay = remember { Overlay() }
        CompositionLocalProvider(
            LocalRepository provides repository, LocalNavigator provides navigator, LocalOverlay provides overlay,
        ) {
            Box(Modifier.fillMaxSize().background(palette.background)) {
                NavHost(navigator) { Tabs() }
                OverlayHost(overlay)
            }
        }
    }
}

/** 状态栏图标的颜色跟随风格和深浅色；切换时页面不会重建，所以在这里更新。 */
@Composable
private fun SystemBars(style: Style) {
    val activity = LocalContext.current as ComponentActivity
    val dark = isSystemInDarkTheme()
    LaunchedEffect(style, dark) {
        val onDark = SystemBarStyle.dark(Color.TRANSPARENT)
        val onLight = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
        activity.enableEdgeToEdge(
            statusBarStyle = if (dark || style == Style.TELEGRAM) onDark else onLight,
            navigationBarStyle = if (dark) onDark else onLight,
        )
    }
}

private class Tab(val title: String, val icon: ImageVector, val content: @Composable () -> Unit)

private val tabs = listOf(
    Tab("订阅", Icons.Layers) { SubscriptionsHome() },
    Tab("分流", Icons.Branch) { RulesHome() },
    Tab("设置", Icons.Sliders) { SettingsHome() },
)

@Composable
private fun Tabs() {
    var current by rememberSaveable { mutableIntStateOf(0) }
    val holder = rememberSaveableStateHolder()
    val below = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    if (telegram) {
        CompositionLocalProvider(LocalHomeTabs provides { TopTabs(current) { current = it } }) {
            holder.SaveableStateProvider(current) { tabs[current].content() }
        }
        return
    }
    Box(Modifier.fillMaxSize()) {
        CompositionLocalProvider(LocalBottomBar provides 52.dp + below) {
            holder.SaveableStateProvider(current) { tabs[current].content() }
        }
        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(palette.bar)) {
            Box(Modifier.fillMaxWidth().height(0.5.dp).background(palette.separator))
            Row(Modifier.fillMaxWidth().height(52.dp)) {
                tabs.forEachIndexed { i, tab ->
                    val tint = if (i == current) palette.accent else palette.gray
                    Column(
                        Modifier.weight(1f).fillMaxHeight()
                            .clickable(remember { MutableInteractionSource() }, null, role = Role.Tab) { current = i },
                        verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Icon(tab.icon, tint, size = 26.dp)
                        Label(tab.title, Modifier.padding(top = 2.dp), style = Type.tab, color = tint)
                    }
                }
            }
            Box(Modifier.height(below))
        }
    }
}

/** 顶栏里的分区标签，当前项下方有圆角横条，和 Telegram 的聊天分组一样。 */
@Composable
private fun TopTabs(current: Int, onSelect: (Int) -> Unit) = Row(Modifier.fillMaxSize()) {
    tabs.forEachIndexed { i, tab ->
        val selected = i == current
        Box(
            Modifier.weight(1f).fillMaxHeight()
                .clickable(remember { MutableInteractionSource() }, null, role = Role.Tab) { onSelect(i) },
            Alignment.Center,
        ) {
            Label(tab.title, style = Type.title, color = palette.onBar.copy(alpha = if (selected) 1f else 0.7f))
            if (selected) Box(
                Modifier.align(Alignment.BottomCenter).width(40.dp).height(3.dp)
                    .background(palette.onBar, RoundedCornerShape(topStart = 3.dp, topEnd = 3.dp)),
            )
        }
    }
}
