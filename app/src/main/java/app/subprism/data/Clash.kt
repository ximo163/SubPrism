package app.subprism.data

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri

/** 与 Clash Meta for Android 的对接。 */
object Clash {
    private val packages = listOf("com.github.metacubex.clash.meta", "com.github.metacubex.clash.alpha")

    fun installed(context: Context): String? =
        packages.firstOrNull { context.packageManager.getLaunchIntentForPackage(it) != null }

    /** 打开 Clash 的导入页。没装 Clash Meta 时返回 false。 */
    fun import(context: Context, sub: Subscription, updateHours: Int): Boolean {
        val target = installed(context) ?: return false
        val link = Uri.parse("clash://install-config").buildUpon()
            .appendQueryParameter("url", ConfigProvider.uri(context, sub).toString())
            .appendQueryParameter("name", sub.name)
            .appendQueryParameter("update-interval", (updateHours * 60).toString())
            .build()
        val import = Intent(Intent.ACTION_VIEW, link).setPackage(target)
        if (!closesBeforeImport(context, target)) return start(context, import)
        val main = context.packageManager.getLaunchIntentForPackage(target)!!
        // 两个都用 NEW_TASK，导入页才会落在 Clash 自己的任务里、叠在主界面上
        return start(context, main, import.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    /**
     * 2.11.28 之前的版本收到导入请求后会先关掉自己，再去打开导入页，此时它已在后台，会被系统拦下，看上去毫无反应。
     * 先打开它的主界面垫在下面，它就仍算在前台，导入页能正常弹出。
     */
    private fun closesBeforeImport(context: Context, target: String): Boolean {
        val name = context.packageManager.getPackageInfo(target, 0).versionName.orEmpty()
        val (major, minor, patch) = Regex("""(\d+)\.(\d+)\.(\d+)""").find(name)?.destructured ?: return false
        return compareValuesBy(listOf(major, minor, patch).map(String::toInt), listOf(2, 11, 28), { it[0] }, { it[1] }, { it[2] }) < 0
    }

    fun open(context: Context): Boolean {
        val target = installed(context) ?: return false
        return start(context, context.packageManager.getLaunchIntentForPackage(target)!!)
    }

    private fun start(context: Context, vararg intents: Intent): Boolean = try {
        context.startActivities(intents)
        true
    } catch (_: ActivityNotFoundException) {
        false
    }
}
