package app.subprism.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.subprism.data.Repository
import app.subprism.ui.kit.AppTheme
import app.subprism.ui.kit.Icon
import app.subprism.ui.kit.Icons
import app.subprism.ui.kit.Label
import app.subprism.ui.kit.LocalBottomBar
import app.subprism.ui.kit.LocalNavigator
import app.subprism.ui.kit.LocalOverlay
import app.subprism.ui.kit.NavHost
import app.subprism.ui.kit.Navigator
import app.subprism.ui.kit.Overlay
import app.subprism.ui.kit.OverlayHost
import app.subprism.ui.kit.Type
import app.subprism.ui.kit.palette
import app.subprism.ui.screens.RulesHome
import app.subprism.ui.screens.SettingsHome
import app.subprism.ui.screens.SubscriptionsHome

val LocalRepository = staticCompositionLocalOf<Repository> { error("no repository") }

@Composable
fun Root(repository: Repository) = AppTheme {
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
