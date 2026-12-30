package app.subprism

import android.content.ClipboardManager
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import app.subprism.data.Clash
import app.subprism.data.Fetcher
import app.subprism.data.LinkServer
import app.subprism.data.Style
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** 2.11.28 之前的 Clash Meta 收到导入请求后直接退出。此时要改用链接，而不是毫无反应。 */
@RunWith(AndroidJUnit4::class)
class OldClashTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    @Test fun fallsBackToLinkWhenClashDoesNotOpen() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val version = Clash.installed(context)?.let { context.packageManager.getPackageInfo(it, 0).versionName.orEmpty() }.orEmpty()
        assumeTrue("只在装了旧版 Clash 时运行，当前是 $version", version.startsWith("2.11.27"))

        val repository = context.repository
        repository.state.value.subscriptions.forEach { repository.delete(it.id) }
        repository.update { it.copy(style = Style.IOS) }
        val id = repository.save(null, "Old", "http://127.0.0.1:1/", Fetcher.DEFAULT_USER_AGENT, false)
        repository.update { s -> s.copy(subscriptions = s.subscriptions.map { it.copy(fetchedAt = 1) }) }

        fun tap(text: String) {
            rule.waitUntil(20_000) { rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
            rule.onAllNodesWithText(text).onLast().performClick()
        }
        tap("Old")
        tap("导入 Clash Meta")
        rule.waitUntil(30_000) { rule.onAllNodesWithText("Clash 没有打开导入页").fetchSemanticsNodes().isNotEmpty() }
        rule.waitForIdle()
        Thread.sleep(500)
        UiDevice.getInstance(instrumentation).takeScreenshot(File(context.getExternalFilesDir(null), "shots/28-old-clash.png"))
        val clip = context.getSystemService(ClipboardManager::class.java).primaryClip!!.getItemAt(0).text.toString()
        assertEquals(LinkServer.url(repository.state.value.port, repository.subscription(id)!!), clip)
    }
}
