package app.subprism.data

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import java.text.Collator
import java.util.Locale

class AppInfo(val packageName: String, val label: String, val system: Boolean)

object InstalledApps {
    /**
     * 国行系统在标准的 QUERY_ALL_PACKAGES 之外另设了这项运行时权限。没授权时系统不报错，只返回空列表；
     * 授权后也要重新读取才有数据。
     */
    const val PERMISSION = "com.android.permission.GET_INSTALLED_APPS"

    /** 这台手机有没有上面那项权限；原生系统没有。 */
    fun hasRuntimePermission(context: Context): Boolean =
        runCatching { context.packageManager.getPermissionInfo(PERMISSION, 0) }.isSuccess

    fun granted(context: Context): Boolean = context.checkSelfPermission(PERMISSION) == PackageManager.PERMISSION_GRANTED

    /**
     * 两种方式取并集：有的系统只限制其中一种。单个应用读取失败不影响其它。
     * 逐个取应用名最耗时，[onProgress] 在这期间报告（已读，总数）。
     */
    fun load(context: Context, onProgress: (Int, Int) -> Unit = { _, _ -> }): List<AppInfo> {
        val pm = context.packageManager
        val all = runCatching { pm.getInstalledApplications(0) }.getOrDefault(emptyList())
        val launchable = runCatching {
            pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0).map { it.activityInfo.applicationInfo }
        }.getOrDefault(emptyList())
        val collator = Collator.getInstance(Locale.CHINA)
        val found = (all + launchable).distinctBy { it.packageName }.filter { it.packageName != context.packageName }
        return found.mapIndexed { i, it ->
            onProgress(i + 1, found.size)
            val system = it.flags and ApplicationInfo.FLAG_SYSTEM != 0 && it.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP == 0
            AppInfo(it.packageName, runCatching { it.loadLabel(pm).toString() }.getOrDefault(it.packageName), system)
        }.sortedWith(compareBy(collator) { it.label })
    }
}
