package app.subprism.ui.kit

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

class Option(val title: String, val selected: Boolean = false, val destructive: Boolean = false, val onPick: () -> Unit)

/** 全局浮层：底部选项单、确认框、轻提示。 */
@Stable
class Overlay {
    internal class Sheet(val title: String?, val options: List<Option>)
    internal class Alert(
        val title: String, val message: String, val confirm: String, val destructive: Boolean, val onConfirm: (() -> Unit)?,
    )

    internal var modal by mutableStateOf<Any?>(null)
    internal var toast by mutableStateOf<String?>(null)
    internal var toastId by mutableIntStateOf(0)

    fun sheet(title: String?, options: List<Option>) { modal = Sheet(title, options) }

    fun confirm(title: String, message: String, confirm: String, destructive: Boolean = false, onConfirm: () -> Unit) {
        modal = Alert(title, message, confirm, destructive, onConfirm)
    }

    fun alert(title: String, message: String) { modal = Alert(title, message, "好", false, null) }

    fun toast(text: String) { toast = text; toastId++ }
}

val LocalOverlay = staticCompositionLocalOf<Overlay> { error("no overlay") }

@Composable
fun OverlayHost(overlay: Overlay) {
    Box(Modifier.fillMaxSize()) {
        overlay.toast?.let { text ->
            LaunchedEffect(overlay.toastId) { delay(2600); overlay.toast = null }
            Box(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(start = 16.dp, end = 16.dp, bottom = 72.dp)) {
                Label(
                    text, Modifier.clip(RoundedCornerShape(12.dp)).background(Color(0xE6282A2E)).padding(16.dp, 11.dp),
                    style = Type.sub, color = Color.White,
                )
            }
        }
        overlay.modal?.let { modal -> key(modal) { Modal(modal) { if (overlay.modal === modal) overlay.modal = null } } }
    }
}

@Composable
private fun Modal(modal: Any, onGone: () -> Unit) {
    val visible = remember { MutableTransitionState(false).apply { targetState = true } }
    var after by remember { mutableStateOf<(() -> Unit)?>(null) }
    fun close(then: (() -> Unit)?) {
        if (!visible.targetState) return
        after = then
        visible.targetState = false
    }
    LaunchedEffect(visible.isIdle, visible.currentState) {
        if (visible.isIdle && !visible.currentState) { onGone(); after?.invoke() }
    }
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(Unit) { focus.clearFocus(); keyboard?.hide() }
    BackHandler { close(null) }
    AnimatedVisibility(visible, enter = fadeIn(tween(200)), exit = fadeOut(tween(200))) {
        Box(
            Modifier.fillMaxSize().background(Color(0x66000000))
                .clickable(remember { MutableInteractionSource() }, null) { close(null) },
        )
    }
    when (modal) {
        is Overlay.Sheet -> Box(Modifier.fillMaxSize(), Alignment.BottomCenter) {
            AnimatedVisibility(visible, enter = slideInVertically(spring(0.84f, 380f)) { it }, exit = slideOutVertically(tween(240, easing = Motion.push)) { it }) {
                if (telegram) TelegramSheet(modal, ::close) else SheetBody(modal, ::close)
            }
        }
        is Overlay.Alert -> Box(Modifier.fillMaxSize(), Alignment.Center) {
            AnimatedVisibility(visible, enter = fadeIn(tween(160)) + scaleIn(spring(0.72f, 520f), 1.14f), exit = fadeOut(tween(150)) + scaleOut(tween(150), 0.95f)) {
                if (telegram) TelegramAlert(modal, ::close) else AlertBody(modal, ::close)
            }
        }
    }
}

@Composable
private fun SheetBody(sheet: Overlay.Sheet, close: ((() -> Unit)?) -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    Column(Modifier.navigationBarsPadding().padding(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 460.dp).clip(shape).background(palette.cell), flingBehavior = Glide) {
            sheet.title?.let { title ->
                item {
                    Label(
                        title, Modifier.fillMaxWidth().padding(16.dp, 13.dp),
                        style = Type.caption, color = palette.secondary, align = TextAlign.Center,
                    )
                    Line()
                }
            }
            items(sheet.options) { o ->
                Box(
                    Modifier.fillMaxWidth().pressable(palette.cell) { close(o.onPick) }.heightIn(min = 54.dp).padding(horizontal = 16.dp),
                    Alignment.Center,
                ) {
                    Label(
                        o.title, Modifier.padding(horizontal = 32.dp),
                        color = if (o.destructive) palette.red else palette.accent, maxLines = 1,
                    )
                    if (o.selected) Icon(Icons.Check, palette.accent, Modifier.align(Alignment.CenterEnd), 20.dp, "已选")
                }
                if (o !== sheet.options.last()) Line()
            }
        }
        Box(Modifier.fillMaxWidth().clip(shape).pressable(palette.cell) { close(null) }.height(54.dp), Alignment.Center) {
            Label("取消", style = Type.title, color = palette.accent)
        }
    }
}

@Composable
private fun AlertBody(alert: Overlay.Alert, close: ((() -> Unit)?) -> Unit) {
    Column(Modifier.width(280.dp).clip(RoundedCornerShape(14.dp)).background(palette.cell)) {
        Column(
            Modifier.fillMaxWidth().padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp), horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Label(alert.title, style = Type.title, align = TextAlign.Center)
            Label(alert.message, style = Type.sub, align = TextAlign.Center)
        }
        Line()
        Row(Modifier.fillMaxWidth().height(46.dp)) {
            if (alert.onConfirm != null) {
                Box(Modifier.weight(1f).fillMaxHeight().pressable(palette.cell) { close(null) }, Alignment.Center) {
                    Label("取消", color = palette.accent)
                }
                Box(Modifier.width(0.5.dp).fillMaxHeight().background(palette.separator))
            }
            Box(Modifier.weight(1f).fillMaxHeight().pressable(palette.cell) { close(alert.onConfirm) }, Alignment.Center) {
                Label(alert.confirm, style = Type.title, color = if (alert.destructive) palette.red else palette.accent)
            }
        }
    }
}

/** 通栏底部菜单，选项靠左。 */
@Composable
private fun TelegramSheet(sheet: Overlay.Sheet, close: ((() -> Unit)?) -> Unit) {
    LazyColumn(
        Modifier.fillMaxWidth().background(palette.cell).navigationBarsPadding().heightIn(max = 480.dp),
        contentPadding = PaddingValues(vertical = 8.dp),
        flingBehavior = Glide,
    ) {
        sheet.title?.let { title ->
            item { Label(title, Modifier.fillMaxWidth().padding(21.dp, 12.dp), style = Type.sub, color = palette.secondary) }
        }
        items(sheet.options) { o ->
            Row(
                Modifier.fillMaxWidth().pressable(palette.cell) { close(o.onPick) }.height(50.dp).padding(horizontal = 21.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Label(
                    o.title, Modifier.weight(1f), maxLines = 1,
                    color = if (o.destructive) palette.red else if (o.selected) palette.accent else palette.text,
                )
                if (o.selected) Icon(Icons.Check, palette.accent, size = 20.dp, description = "已选")
            }
        }
    }
}

/** 标题和正文靠左，文字按钮在右下角。 */
@Composable
private fun TelegramAlert(alert: Overlay.Alert, close: ((() -> Unit)?) -> Unit) {
    Column(Modifier.width(312.dp).clip(RoundedCornerShape(4.dp)).background(palette.cell)) {
        Column(Modifier.padding(start = 24.dp, end = 24.dp, top = 20.dp, bottom = 10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Label(alert.title, style = Type.barTitle)
            Label(alert.message)
        }
        Row(Modifier.fillMaxWidth().padding(8.dp), horizontalArrangement = Arrangement.End) {
            @Composable
            fun Button(text: String, color: Color, then: (() -> Unit)?) = Label(
                text, Modifier.clip(RoundedCornerShape(3.dp)).pressable(palette.cell) { close(then) }.padding(16.dp, 9.dp),
                style = Type.title, color = color,
            )
            if (alert.onConfirm != null) Button("取消", palette.accent, null)
            Button(alert.confirm, if (alert.destructive) palette.red else palette.accent, alert.onConfirm)
        }
    }
}

@Composable
private fun Line() = Box(Modifier.fillMaxWidth().height(0.5.dp).background(palette.separator))
