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

    /** 能不能显示本机链接附带的流量和到期时间。2.11.31 之前只对 https 地址读取，本机链接会被跳过。 */
    fun showsTraffic(context: Context): Boolean = installed(context)?.let { olderThan(context, it, 31) } == false

    /**
     * 打开 Clash 的导入页。没装 Clash Meta 时返回 false。
     * [url] 是交给它的配置地址：content:// 随时能取但带不了流量信息，本机链接则相反。
     */
    fun import(context: Context, sub: Subscription, url: String, updateHours: Int): Boolean {
        val target = installed(context) ?: return false
        val link = Uri.parse("clash://install-config").buildUpon()
            .appendQueryParameter("url", url)
            .appendQueryParameter("name", sub.name)
            .appendQueryParameter("update-interval", (updateHours * 60).toString())
            .build()
        val import = Intent(Intent.ACTION_VIEW, link).setPackage(target)
        if (olderThan(context, target, 28) != true) return start(context, import)
        // 2.11.28 之前的版本收到导入请求后会先关掉自己，再去打开导入页，此时它已在后台，会被系统拦下，看上去毫无反应。
        // 先打开它的主界面垫在下面，它就仍算在前台，导入页能正常弹出
        val main = context.packageManager.getLaunchIntentForPackage(target)!!
        // 两个都用 NEW_TASK，导入页才会落在 Clash 自己的任务里、叠在主界面上
        return start(context, main, import.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    /** 装的 Clash 是否早于 2.11.[patch]；版本号认不出时为 null。 */
    private fun olderThan(context: Context, target: String, patch: Int): Boolean? {
        val name = context.packageManager.getPackageInfo(target, 0).versionName.orEmpty()
        val version = Regex("""(\d+)\.(\d+)\.(\d+)""").find(name)?.groupValues?.drop(1)?.map(String::toInt) ?: return null
        return compareValuesBy(version, listOf(2, 11, patch), { it[0] }, { it[1] }, { it[2] }) < 0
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
