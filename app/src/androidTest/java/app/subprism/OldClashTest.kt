package app.subprism

import android.content.ClipboardManager
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.BySelector
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import app.subprism.data.Clash
import app.subprism.data.Fetcher
import app.subprism.data.LinkServer
import app.subprism.data.Style
import java.io.File
import kotlinx.coroutines.test.StandardTestDispatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** 2.11.28 之前的 Clash Meta 收到导入请求后直接退出。此时要改用链接，而不是毫无反应。 */
@RunWith(AndroidJUnit4::class)
class OldClashTest {
    // 默认的测试调度器会让动画在后台线程上继续执行并触发布局；换成严格按测试时钟、在主线程推进的
    @OptIn(ExperimentalTestApi::class)
    @get:Rule val rule = createAndroidComposeRule<MainActivity>(StandardTestDispatcher())

    @Test fun fallsBackToLinkWhenClashDoesNotOpen() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val version = Clash.installed(context)?.let { context.packageManager.getPackageInfo(it, 0).versionName.orEmpty() }.orEmpty()
        assumeTrue("只在装了旧版 Clash 时运行，当前是 $version", version.startsWith("2.11.22"))

        val repository = context.repository
        repository.state.value.subscriptions.forEach { repository.delete(it.id) }
        repository.update { it.copy(style = Style.IOS) }
        val id = repository.save(null, "Old", "http://127.0.0.1:1/", Fetcher.DEFAULT_USER_AGENT, false)
        repository.update { s -> s.copy(subscriptions = s.subscriptions.map { it.copy(fetchedAt = 1) }) }
        File(context.filesDir, "sources/$id").writeText(
            "proxies:\n  - {name: 🇭🇰 香港 01, type: ss, server: hk.example.com, port: 443, cipher: aes-128-gcm, password: test}\n",
        )

        fun tap(text: String) {
            rule.waitUntil(20_000) { rule.onAllNodesWithText(text).fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty() }
            rule.onAllNodesWithText(text).onLast().performClick()
            rule.waitForIdle()
        }
        tap("Old")
        tap("导入 Clash Meta")
        rule.waitUntil(30_000) { rule.onAllNodesWithText("Clash 没有打开导入页").fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty() }
        rule.waitForIdle()
        Thread.sleep(500)
        val device = UiDevice.getInstance(instrumentation)
        fun shot(name: String) = device.takeScreenshot(File(context.getExternalFilesDir(null), "shots/$name.png"))
        shot("28-old-clash")
        val clip = context.getSystemService(ClipboardManager::class.java).primaryClip!!.getItemAt(0).text.toString()
        assertEquals(LinkServer.url(repository.state.value.port, repository.subscription(id)!!), clip)

        // 照提示手动走一遍：配置 → 加号 → 从 URL 导入 → 粘贴 → 保存
        fun find(by: BySelector): UiObject2 {
            val found = device.wait(Until.findObjects(by), 30_000)
            if (found.isNullOrEmpty()) { shot("29-stuck"); throw AssertionError("Clash 界面上没有 $by") }
            return found.last()
        }
        tap("打开 Clash")
        find(By.text("Profile")).click()
        find(By.desc("New")).click()
        find(By.text("Import from URL")).click()
        find(By.text("URL")).click()
        find(By.clazz("android.widget.EditText")).text = clip
        find(By.text("OK")).click()
        device.wait(Until.gone(By.text("OK")), 10_000)
        shot("29-old-clash-url")
        val before = System.currentTimeMillis()
        find(By.desc("Save")).click()
        while (repository.subscription(id)!!.servedAt < before && System.currentTimeMillis() < before + 60_000) Thread.sleep(200)
        assertTrue("旧版 Clash 没有通过链接取走配置", repository.subscription(id)!!.servedAt >= before)
        assertTrue("旧版 Clash 没有接受这份配置", device.wait(Until.gone(By.text("Browse Files")), 60_000))
        find(By.desc("New"))
        shot("29a-old-clash-saved")
    }
}
