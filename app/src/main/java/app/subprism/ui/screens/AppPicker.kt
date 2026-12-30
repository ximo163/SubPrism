package app.subprism.ui.screens

import android.content.Context
import android.content.pm.ApplicationInfo
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import app.subprism.core.CustomRule
import app.subprism.core.RuleType
import app.subprism.ui.LocalRepository
import app.subprism.ui.kit.Cell
import app.subprism.ui.kit.CheckCircle
import app.subprism.ui.kit.FilledButton
import app.subprism.ui.kit.LocalNavigator
import app.subprism.ui.kit.LocalOverlay
import app.subprism.ui.kit.Screen
import app.subprism.ui.kit.SearchField
import app.subprism.ui.kit.Toggle
import app.subprism.ui.kit.group
import app.subprism.ui.kit.palette
import app.subprism.ui.kit.rows
import java.text.Collator
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private class AppInfo(val packageName: String, val label: String, val system: Boolean)

private fun installedApps(context: Context): List<AppInfo> {
    val pm = context.packageManager
    val collator = Collator.getInstance(Locale.CHINA)
    return pm.getInstalledApplications(0).filter { it.packageName != context.packageName }.map {
        val system = it.flags and ApplicationInfo.FLAG_SYSTEM != 0 && it.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP == 0
        AppInfo(it.packageName, it.loadLabel(pm).toString(), system)
    }.sortedWith(compareBy(collator) { it.label })
}

private val icons = LruCache<String, ImageBitmap>(300)

/** 应用图标，后台加载；应用已卸载时显示灰底。 */
@Composable
fun AppIcon(packageName: String) {
    val context = LocalContext.current
    val image by produceState(icons.get(packageName), packageName) {
        if (value != null) return@produceState
        value = withContext(Dispatchers.IO) {
            runCatching { context.packageManager.getApplicationIcon(packageName).toBitmap(96, 96).asImageBitmap() }.getOrNull()
        }?.also { icons.put(packageName, it) }
    }
    Box(Modifier.size(38.dp).clip(RoundedCornerShape(9.dp)).background(if (image == null) palette.fill else palette.cell)) {
        image?.let { Image(it, null, Modifier.fillMaxSize()) }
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
    val apps by produceState<List<AppInfo>?>(null) { value = withContext(Dispatchers.IO) { installedApps(context) } }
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
            apps == null -> item { EmptyText("正在读取应用列表…") }
            shown.isEmpty() -> item { EmptyText("没有匹配的应用") }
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
