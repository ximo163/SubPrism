package app.subprism.ui.screens

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.LruCache
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import app.subprism.core.CustomRule
import app.subprism.core.RuleType
import app.subprism.data.AppInfo
import app.subprism.data.InstalledApps
import app.subprism.ui.LocalRepository
import app.subprism.ui.kit.Cell
import app.subprism.ui.kit.CheckCircle
import app.subprism.ui.kit.FilledButton
import app.subprism.ui.kit.Label
import app.subprism.ui.kit.LocalNavigator
import app.subprism.ui.kit.LocalOverlay
import app.subprism.ui.kit.RollingNumber
import app.subprism.ui.kit.Screen
import app.subprism.ui.kit.SearchField
import app.subprism.ui.kit.Toggle
import app.subprism.ui.kit.Type
import app.subprism.ui.kit.group
import app.subprism.ui.kit.palette
import app.subprism.ui.kit.rows
import app.subprism.ui.observe
import app.subprism.ui.onIo
import java.util.UUID
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

private val icons = LruCache<String, ImageBitmap>(300)

/** 应用图标，后台加载；应用已卸载时显示灰底。 */
@Composable
fun AppIcon(packageName: String) {
    val context = LocalContext.current
    val image by produceState(icons.get(packageName), packageName) {
        if (value != null) return@produceState
        value = onIo {
            runCatching { context.packageManager.getApplicationIcon(packageName).toBitmap(96, 96).asImageBitmap() }.getOrNull()
        }?.also { icons.put(packageName, it) }
    }
    Box(Modifier.size(38.dp).clip(RoundedCornerShape(9.dp)).background(if (image == null) palette.fill else palette.cell)) {
        image?.let { Image(it, null, Modifier.fillMaxSize()) }
    }
}

/** 显示真实的读取进度；拿到总数之前只显示文字。 */
@Composable
private fun Loading(progress: StateFlow<Pair<Int, Int>>) {
    val (done, total) = progress.observe().value
    Row(
        Modifier.fillMaxWidth().padding(vertical = 64.dp),
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
    ) {
        Label("正在读取应用列表…", color = palette.secondary)
        if (total > 0) {
            Spacer(Modifier.width(8.dp))
            RollingNumber(done, Type.title, palette.accent)
            Label(" / $total", color = palette.secondary)
        }
    }
}

/** 从已安装应用里多选，一次加入同一个去向。已有规则的应用再选一次就是改去向。 */
@Composable
fun AppPicker() {
    val context = LocalContext.current
    val repository = LocalRepository.current
    val nav = LocalNavigator.current
    val overlay = LocalOverlay.current
    val existing = remember {
        repository.state.value.rules.customRules.filter { it.type == RuleType.PROCESS.key }.associate { it.value to it.policy }
    }
    // 授权弹窗关闭、从系统设置返回时都要重读：授权之前系统只会返回空列表
    var reload by remember { mutableIntStateOf(0) }
    val progress = remember { MutableStateFlow(0 to 0) }
    val apps by produceState<List<AppInfo>?>(null, reload) {
        val loaded = onIo {
            InstalledApps.load(context) { done, total ->
                ensureActive() // 已经开始重读的，这一遍立即停下，否则两遍的进度会混在一起来回跳
                progress.value = done to total
            }
        }
        nav.awaitSettled()
        value = loaded
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { reload++ }
    LaunchedEffect(Unit) {
        if (InstalledApps.hasRuntimePermission(context) && !InstalledApps.granted(context)) permission.launch(InstalledApps.PERMISSION)
    }
    DisposableEffect(Unit) {
        val lifecycle = (context as ComponentActivity).lifecycle
        var registered = false
        val observer = LifecycleEventObserver { _, event ->
            if (registered && event == Lifecycle.Event.ON_RESUME && apps.isNullOrEmpty()) reload++
        }
        lifecycle.addObserver(observer) // 注册时会立即补发一次 ON_RESUME，那不是回到前台
        registered = true
        onDispose { lifecycle.removeObserver(observer) }
    }
    var query by remember { mutableStateOf("") }
    var showSystem by remember { mutableStateOf(false) }
    val selected = remember { mutableStateListOf<String>() }

    fun add(policy: String) {
        val labels = apps.orEmpty().associate { it.packageName to it.label }
        val picked = selected.toList()
        repository.updateRules { c ->
            c.copy(customRules = c.customRules.filterNot { it.type == RuleType.PROCESS.key && it.value in picked } +
                picked.map { CustomRule(UUID.randomUUID().toString(), RuleType.PROCESS.key, it, policy, label = labels[it].orEmpty()) })
        }
        overlay.toast("${picked.size} 个应用：${policyTitle(policy)}")
        nav.pop()
    }

    Screen(
        "选择应用", onBack = { nav.pop() },
        search = { SearchField(query, { query = it }, "搜索应用名或包名") },
        bottom = if (selected.isEmpty()) null else {
            {
                FilledButton("为这 ${selected.size} 个应用选择去向") {
                    overlay.pickPolicy(repository.state.value.rules, null, "这些应用的流量", ::add)
                }
            }
        },
    ) {
        val q = query.trim()
        // 搜索时总是包含系统应用，避免搜不到却不知道原因
        val shown = apps.orEmpty().filter {
            if (q.isEmpty()) showSystem || !it.system
            else it.label.contains(q, ignoreCase = true) || it.packageName.contains(q, ignoreCase = true)
        }
        if (q.isEmpty()) rows({ Cell("显示系统应用", trailing = { Toggle(showSystem, { showSystem = it }) }) })
        when {
            apps == null -> item { Loading(progress) }
            apps!!.isEmpty() -> {
                item { EmptyText("系统没有返回任何应用，通常是“读取应用列表”的权限没有生效。") }
                rows(
                    { Cell("重新读取", titleColor = palette.accent) { reload++ } },
                    {
                        Cell("去系统设置里授权", titleColor = palette.accent) {
                            context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)))
                        }
                    },
                    { Cell("手动填写包名", titleColor = palette.accent) { nav.replace { RuleEdit(null, RuleType.PROCESS) } } },
                    footer = "权限状态：" + when {
                        !InstalledApps.hasRuntimePermission(context) -> "系统没有这项权限"
                        InstalledApps.granted(context) -> "已允许"
                        else -> "未允许"
                    } + " · 安卓 ${Build.VERSION.RELEASE} · ${Build.MANUFACTURER} ${Build.MODEL}",
                )
            }
            shown.isEmpty() -> item { EmptyText(if (q.isEmpty()) "没有自己安装的应用。\n打开上面的开关可以看到系统应用。" else "没有匹配的应用") }
            else -> group(shown, key = { it.packageName }, inset = 66.dp) { app ->
                val policy = existing[app.packageName]
                Cell(
                    app.label, subtitle = app.packageName, subtitleLines = 1,
                    value = policy?.let(::policyTitle),
                    leading = { AppIcon(app.packageName) },
                    trailing = { CheckCircle(app.packageName in selected) },
                ) { if (!selected.remove(app.packageName)) selected += app.packageName }
            }
        }
    }
}
