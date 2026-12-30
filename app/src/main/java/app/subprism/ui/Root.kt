package app.subprism.ui

import android.graphics.Color
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.LocalOverscrollConfiguration
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import app.subprism.data.Appearance
import app.subprism.data.LinkServer
import app.subprism.data.Repository
import app.subprism.data.Style
import app.subprism.ui.kit.AppTheme
import app.subprism.ui.kit.LocalNavigator
import app.subprism.ui.kit.LocalOverlay
import app.subprism.ui.kit.NavHost
import app.subprism.ui.kit.Navigator
import app.subprism.ui.kit.Overlay
import app.subprism.ui.kit.OverlayHost
import app.subprism.ui.kit.palette

val LocalRepository = staticCompositionLocalOf<Repository> { error("no repository") }
val LocalLinkServer = staticCompositionLocalOf<LinkServer> { error("no link server") }

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Root(repository: Repository, linkServer: LinkServer) {
    val state by repository.state.observe()
    val dark = when (state.appearance) {
        Appearance.SYSTEM -> isSystemInDarkTheme()
        Appearance.LIGHT -> false
        Appearance.DARK -> true
    }
    SystemBars(state.style, dark)
    AppTheme(state.style, dark) {
        val navigator = remember { Navigator() }
        val overlay = remember { Overlay() }
        CompositionLocalProvider(
            // 滚动到头的效果由 Modifier.rubberBand 提供，关掉系统的拉伸
            LocalOverscrollConfiguration provides null, LocalLinkServer provides linkServer,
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
private fun SystemBars(style: Style, dark: Boolean) {
    val activity = LocalContext.current as ComponentActivity
    LaunchedEffect(style, dark) {
        val onDark = SystemBarStyle.dark(Color.TRANSPARENT)
        val onLight = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
        activity.enableEdgeToEdge(
            statusBarStyle = if (dark || style == Style.TELEGRAM) onDark else onLight,
            navigationBarStyle = if (dark) onDark else onLight,
        )
    }
}
