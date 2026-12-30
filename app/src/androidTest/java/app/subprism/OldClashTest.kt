package app.subprism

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
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** 在有导入缺陷的旧版 Clash Meta 上，一键导入和手动粘贴链接都要能用。 */
@RunWith(AndroidJUnit4::class)
class OldClashTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    @Test fun importsIntoOldClash() {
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
        val device = UiDevice.getInstance(instrumentation)
        fun shot(name: String) = device.takeScreenshot(File(context.getExternalFilesDir(null), "shots/$name.png"))
        fun find(by: BySelector): UiObject2 {
            val found = device.wait(Until.findObjects(by), 30_000)
            if (found.isNullOrEmpty()) { shot("29-stuck"); throw AssertionError("Clash 界面上没有 $by") }
            return found.last()
        }
        /** Clash 切换页面时控件会失效，重新找一次再点。 */
        fun click(by: BySelector) {
            repeat(4) { if (runCatching { find(by).click() }.isSuccess) return else Thread.sleep(500) }
            find(by).click()
        }
        fun save(name: String) {
            shot(name)
            val before = System.currentTimeMillis()
            click(By.desc("Save"))
            while (repository.subscription(id)!!.servedAt < before && System.currentTimeMillis() < before + 60_000) Thread.sleep(200)
            assertTrue("旧版 Clash 没有取走配置", repository.subscription(id)!!.servedAt >= before)
            assertTrue("旧版 Clash 没有接受这份配置", device.wait(Until.gone(By.text("Browse Files")), 60_000))
        }

        // 一键导入
        tap("导入 Clash Meta")
        find(By.desc("Save"))
        save("28-old-clash-import")

        // 手动粘贴链接：配置 → 加号 → 从 URL 导入 → 粘贴 → 保存
        click(By.text("Profile"))
        click(By.desc("New"))
        click(By.text("Import from URL"))
        click(By.text("URL"))
        Thread.sleep(1000)
        find(By.clazz("android.widget.EditText")).text = LinkServer.url(repository.state.value.port, repository.subscription(id)!!)
        click(By.text("OK"))
        device.wait(Until.gone(By.text("OK")), 10_000)
        save("29-old-clash-url")
        find(By.desc("New"))
        shot("29a-old-clash-saved")
    }
}
