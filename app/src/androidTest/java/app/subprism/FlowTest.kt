package app.subprism

import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import androidx.activity.BackEventCompat
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import app.subprism.core.CustomRule
import app.subprism.data.Appearance
import app.subprism.data.Clash
import app.subprism.data.ConfigProvider
import app.subprism.data.Lan
import app.subprism.data.LinkServer
import app.subprism.data.LinkService
import java.io.File
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.ServerSocket
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Locale
import kotlin.concurrent.thread
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * 从添加订阅到 Clash 取走配置的完整流程，每一步截图。
 * 设备上装了 Clash Meta 时，会真的走一遍导入，由它的内核校验配置。
 */
@RunWith(AndroidJUnit4::class)
class FlowTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val device = UiDevice.getInstance(instrumentation)
    private val shots = File(context.getExternalFilesDir(null), "shots").apply { mkdirs() }
    private val airport = FakeAirport()

    @After fun tearDown() {
        device.takeScreenshot(File(shots, "99-last.png")) // 失败时用来看停在哪里
        device.executeShellCommand("cmd uimode night no")
        airport.close()
    }

    private fun shot(name: String) {
        rule.waitForIdle()
        Thread.sleep(500)
        rule.waitForIdle() // 后台任务的结果要推进测试时钟才会显示出来
        Thread.sleep(100)
        device.takeScreenshot(File(shots, "$name.png"))
    }

    private fun node(text: String): SemanticsNodeInteraction = rule.onAllNodes(hasText(text) and !hasSetTextAction()).onLast()
    private fun await(text: String, substring: Boolean = false) = rule.waitUntil(20_000) {
        rule.onAllNodesWithText(text, substring).fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty()
    }
    /** 等页面退场完毕；输入框里的文字和下层页面上的可能相同，不能只看文字出现。 */
    private fun awaitGone(text: String) = rule.waitUntil(20_000) {
        rule.onAllNodesWithText(text).fetchSemanticsNodes(atLeastOneRootRequired = false).isEmpty()
    }
    private fun tap(text: String) { await(text); node(text).performClick(); rule.waitForIdle() }
    private fun type(text: String, index: Int = 0) { rule.onAllNodes(hasSetTextAction())[index].performTextInput(text); rule.waitForIdle() }

    @Test fun wholeFlow() {
        await("还没有订阅")
        shot("01-empty")

        tap("添加订阅")
        await("订阅链接或节点")
        type(airport.url)
        shot("02-add")
        tap("完成")
        await("导入 Clash Meta")
        await("Test Airport")
        shot("03-detail")
        tap("节点")
        await("🇯🇵 日本 01")
        shot("04-nodes")
        tap("返回")
        await("导入 Clash Meta")
        tap("返回")
        await("分流")

        tap("分流")
        shot("05-rules")
        tap("应用")
        await("添加")
        tap("添加")
        await("显示系统应用")
        rule.waitUntil(20_000) { rule.onAllNodesWithText("正在读取应用列表…").fetchSemanticsNodes(atLeastOneRootRequired = false).isEmpty() }
        rule.onNode(isToggleable()).performClick()
        shot("06-apps")
        type("com.android.settings")
        await("com.android.settings", substring = true)
        rule.waitUntil(20_000) { rule.onAllNodesWithText("Settings").fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty() }
        tap("Settings")
        shot("07-app-picked")
        tap("为这 1 个应用选择去向")
        await("直连")
        shot("08-policy")
        tap("直连")
        await("直连 · com.android.settings")
        shot("09-app-rules")
        tap("返回")

        tap("域名和 IP")
        tap("添加")
        await("匹配方式")
        tap("匹配方式")
        tap("域名关键词")
        await("DOMAIN-KEYWORD 规则")
        type("github")
        shot("10-rule-edit")
        tap("完成")
        await("github")
        await("批量调整去向") // 只有一条规则时也要有入口
        type("api.github.com")
        rule.onAllNodesWithText("批量调整去向").assertCountEquals(0)
        await("github")
        shot("10a-rule-search")
        rule.onAllNodes(hasSetTextAction())[0].performTextClearance()
        type("example.org")
        await("没有找到，说明还没加过。")
        rule.onAllNodes(hasSetTextAction())[0].performTextClearance()
        await("github")
        backTwiceQuickly()

        tap("方案")
        await("机场原规则")
        shot("11-schemes")
        node("完整").performScrollTo()
        tap("完整")
        await("更换")
        shot("12-confirm")
        tap("更换")
        await("我的规则")

        tap("规则集")
        await("添加")
        shot("13-rulesets")
        tap("添加")
        await("规则库")
        type("Discord")
        tap("Discord")
        shot("13a-library")
        tap("为这 1 个规则集选择去向")
        tap("走代理")
        await("规则集")
        tap("BanAD")
        await("移到最前")
        await("DOMAIN-KEYWORD,admarvel", substring = true)
        shot("13b-ruleset-detail")
        tap("返回")
        await("添加")
        tap("返回")

        tap("策略组")
        tap("新建")
        await("按名称筛选节点")
        type("我的日本", 0)
        type("日本|JP", 1)
        await("匹配到 1 个", substring = true)
        shot("14-group-edit")
        tap("完成")
        await("我新建的")
        shot("15-groups")
        tap("返回")
        await("其余流量")
        shot("16-rules-done")

        tap("预览最终规则")
        await("com.android.settings")
        shot("16a-preview")
        // 轻轻一划：手指只移动 150 像素，列表要靠惯性滑过前几行
        node("github").performTouchInput { swipe(center, center - Offset(0f, 150f), durationMillis = 60) }
        rule.waitForIdle()
        rule.onAllNodes(hasText("github") and !hasSetTextAction()).assertCountEquals(0)
        fastScroll()
        type("www.epicgames.com")
        await("靠前的先生效", substring = true)
        await("epicgames.com")
        shot("16b-preview-search")
        tap("完整文件")
        await("文件里没有找到")
        rule.onAllNodes(hasSetTextAction())[0].performTextClearance()
        await("proxies:")
        shot("16c-preview-file")
        swipeBetweenPages()
        // 长行不换行，左右拖动查看
        rule.onAllNodesWithText("server: s0.example.com", substring = true).onLast().performTouchInput { swipe(centerRight, centerLeft, 200) }
        shot("16d-preview-file-panned")
        panWhileFlinging()
        type("example.com")
        await("s4.example.com", substring = true)
        rule.waitForIdle()
        val line = rule.onAllNodesWithText("server: s0.example.com", substring = true).onLast().fetchSemanticsNode()
        assertTrue("命中的文字应移到可见范围", line.positionInRoot.x < 200f && line.boundsInRoot.width > 300f)
        shot("16e-preview-file-search")
        tap("返回")

        tap("设置")
        shot("17-settings")

        verifyServedConfig()
        verifyLinkServer()
        lanAccess()
        serveWithoutFetching()
        importLinkIntoClash()
        importIntoClash()

        device.executeShellCommand("cmd uimode night yes")
        Thread.sleep(2000)
        shot("22-dark-detail")
        tap("返回")
        shot("23-dark-home")
        tap("分流")
        shot("24-dark-rules")
        device.executeShellCommand("cmd uimode night no")
        Thread.sleep(2000)
        ownNodes()
        requestLog()
        batchPolicy()
        telegramStyle()
    }

    /** 机场返回错误时，能从订阅详情直接看到它说了什么；成功的记录不含节点密码。 */
    private fun requestLog() {
        fun scrollTo(text: String) =
            rule.onAllNodes(hasScrollToIndexAction()).onLast().performScrollToNode(hasText(text, substring = true))
        tap("Test Airport")
        airport.online = false
        tap("立即更新")
        await("更新失败")
        tap("好")
        tap("查看请求日志")
        await("请求详情")
        shot("70-log-detail")
        scrollTo("请求头")
        await("ClashForAndroid/2.5.12")
        scrollTo("订阅仅在 20:00 到 24:00 开放")
        shot("71-log-body")
        tap("复制")
        await("隐藏密钥后复制")
        shot("72-log-copy")
        tap("隐藏密钥后复制")
        tap("返回")
        airport.online = true
        tap("立即更新")
        rule.waitUntil(20_000) { context.repository.state.value.subscriptions.first().error == null }
        tap("返回")
        tap("设置")
        tap("请求日志")
        await("HTTP 403", substring = true)
        shot("73-logs")
        val logs = context.repository.logs.state.value
        assertEquals(null, logs.first().error)
        assertTrue("成功的不保存内容", logs.filter { it.error == null }.all { log -> log.exchanges.all { it.body.isEmpty() } })
        tap("返回")
    }

    /** 换方案后分组没了：提醒，按原去向整段选中，一次改掉；拦截的不列出，也不会变成走代理。 */
    private fun batchPolicy() {
        val repository = context.repository
        val saved = repository.state.value.rules
        repository.updateRules {
            it.copy(customRules = listOf(
                CustomRule("a", "PROCESS-NAME", "com.android.settings", "🎥 奈飞视频", label = "Settings"),
                CustomRule("b", "DOMAIN", "b.com", "🎥 奈飞视频"),
                CustomRule("c", "DOMAIN", "c.com", "🛑 广告拦截"),
                CustomRule("d", "DOMAIN", "d.com", "📹 油管视频"),
                CustomRule("e", "DOMAIN", "e.com", "DIRECT"),
            ))
        }
        tap("分流")
        tap("方案")
        tap("标准")
        tap("更换")
        await("3 条规则的分组不在新方案里")
        shot("60-batch-prompt")
        tap("去调整")
        await("选中这 2 条")
        rule.onAllNodesWithText("c.com").assertCountEquals(0)
        tap("选中这 2 条")
        shot("61-batch-selected")
        tap("为这 2 条选择去向")
        tap("🌍 国外媒体")
        rule.waitForIdle()
        fun policies() = repository.state.value.rules.customRules.associate { it.id to it.policy }
        assertEquals(mapOf("a" to "🌍 国外媒体", "b" to "🌍 国外媒体", "c" to "🛑 广告拦截", "d" to "📹 油管视频", "e" to "DIRECT"), policies())
        shot("62-batch-done")
        val yaml = repository.preview(repository.state.value.subscriptions.last().id).yaml
        assertTrue("拦截的必须继续拦截", yaml.contains("DOMAIN,c.com,REJECT"))
        assertTrue(yaml.contains("DOMAIN,d.com,🚀 节点选择"))
        tap("返回")
        tap("域名和 IP")
        await("批量调整去向")
        shot("63-rules-missing-group")
        tap("返回")
        repository.updateRules { saved }
    }

    /** 自己搭建的节点：不同协议混着粘贴，成为独立的订阅；之后能加节点、改地址，全程不联网。 */
    private fun ownNodes() {
        tap("订阅")
        rule.onAllNodes(hasContentDescription("添加订阅")).onLast().performClick()
        await("订阅链接或节点")
        type("ss://YWVzLTI1Ni1nY206cHc@vps1.example.com:8388#东京\ntrojan://pw@vps2.example.com:443#洛杉矶")
        await("认出 2 个节点")
        shot("50-own-add")
        type("我的服务器", 1)
        tap("完成")
        await("导入 Clash Meta")
        shot("51-own-detail")
        fun sub() = context.repository.state.value.subscriptions.last()
        assertEquals("我的服务器", sub().name)
        assertTrue(read(ConfigProvider.uri(context, sub())).contains("vps1.example.com"))

        tap("节点")
        await("洛杉矶")
        tap("添加")
        await("添加节点")
        type("hysteria2://pw@vps3.example.com:443?insecure=1#香港")
        await("认出 1 个节点")
        tap("完成")
        awaitGone("添加节点")
        await("vps3.example.com")
        shot("52-own-nodes")
        tap("东京")
        await("编辑节点")
        shot("53-own-node-edit")
        rule.onAllNodes(hasSetTextAction())[1].performTextClearance()
        type("moved.example.com", 1)
        tap("完成")
        awaitGone("编辑节点")
        await("moved.example.com")
        tap("返回")
        await("节点有改动，去 Clash 更新")
        shot("54-own-changed")
        val yaml = read(ConfigProvider.uri(context, sub()))
        assertTrue(yaml.contains("moved.example.com") && yaml.contains("vps3.example.com") && !yaml.contains("vps1.example.com"))
        tap("返回")
        await("自建 · 3 个节点")
        shot("55-own-home")
    }

    /** 切到 Telegram 风格，把主要界面走一遍。 */
    private fun telegramStyle() {
        tap("设置")
        tap("界面风格")
        shot("30-style-sheet")
        tap("Telegram")
        await("Telegram")
        shot("31-tg-settings")
        // 系统是浅色时，也能单独切成深色再切回来
        tap("深浅色")
        shot("31a-appearance-sheet")
        tap("深色")
        await("深色")
        shot("31b-tg-settings-dark")
        assertEquals(Appearance.DARK, context.repository.state.value.appearance)
        tap("深浅色")
        tap("跟随系统")
        await("跟随系统")
        tap("订阅")
        shot("32-tg-home")
        tap("Test Airport")
        await("立即更新")
        shot("33-tg-detail")
        tap("编辑")
        await("订阅链接")
        shot("34-tg-edit")
        back()
        await("立即更新")
        back()
        tap("分流")
        shot("35-tg-rules")
        tap("应用")
        await("添加")
        shot("36-tg-app-rules")
        tap("添加")
        rule.waitUntil(20_000) { rule.onAllNodesWithText("正在读取应用列表…").fetchSemanticsNodes(atLeastOneRootRequired = false).isEmpty() }
        rule.onNode(isToggleable()).performClick()
        shot("37-tg-apps")
        type("com.android.settings")
        tap("Settings")
        tap("为这 1 个应用选择去向")
        await("拦截")
        shot("38-tg-sheet")
        tap("拦截")
        await("拦截 · com.android.settings")
        back()
        tap("方案")
        await("机场原规则")
        tap("标准")
        await("更换")
        shot("39-tg-alert")
        tap("取消")
        back()
        tap("规则集")
        await("添加")
        shot("40-tg-rulesets")
        back()
        await("其余流量")
        device.executeShellCommand("cmd uimode night yes")
        Thread.sleep(2000)
        shot("41-tg-dark-rules")
        tap("订阅")
        shot("42-tg-dark-home")
        tap("Test Airport")
        await("立即更新")
        shot("43-tg-dark-detail")
    }

    private fun back() {
        rule.onAllNodes(hasContentDescription("返回")).onLast().performClick()
        rule.waitForIdle()
    }

    /** 返回动画还没走完又滑一次返回：两层都要退掉，不能卡在半路。 */
    private fun backTwiceQuickly() {
        tap("添加")
        await("匹配方式")
        val back = rule.activity.onBackPressedDispatcher
        fun event(progress: Float) = BackEventCompat(0f, 900f, progress, BackEventCompat.EDGE_LEFT)
        fun start(progress: Float) {
            rule.runOnUiThread { back.dispatchOnBackStarted(event(0f)); back.dispatchOnBackProgressed(event(progress)) }
            rule.mainClock.advanceTimeBy(64)
        }
        rule.mainClock.autoAdvance = false
        start(0.3f)
        rule.runOnUiThread { back.onBackPressed() }
        rule.mainClock.advanceTimeBy(100)
        start(0.09f)
        rule.runOnUiThread { back.onBackPressed() }
        rule.mainClock.autoAdvance = true
        await("基础分流")
        awaitGone("匹配方式")
        awaitGone("批量调整去向")
    }

    /** 按住右侧滑块，一下拖到底，再一下拖回顶部。 */
    private fun fastScroll() {
        fun thumb() = rule.onNode(hasContentDescription("快速滚动"))
        fun last() = rule.onAllNodesWithText("兜底 · 兜底", substring = true).fetchSemanticsNodes().size
        assertEquals(0, last())
        thumb().performTouchInput { down(center); moveBy(Offset(0f, 700f)) }
        shot("16g-preview-fast-scroll")
        thumb().performTouchInput { moveBy(Offset(0f, 5000f)) }
        rule.waitForIdle()
        assertEquals("应到最后一条", 1, last())
        shot("16h-preview-fast-scroll-end")
        thumb().performTouchInput { up() }
        thumb().performTouchInput { swipe(center, center - Offset(0f, 5000f), 300) }
        await("com.android.settings")
        rule.waitUntil(20_000) {
            rule.mainClock.advanceTimeBy(500)
            rule.onAllNodes(hasContentDescription("快速滚动")).fetchSemanticsNodes().isEmpty() // 停下后自己消失
        }
    }

    /** 左右滑动切换“规则”和“完整文件”；完整文件拖开以后，往右滑先回到行首，再滑才翻页。 */
    private fun swipeBetweenPages() {
        fun swipe(part: Float) {
            rule.onRoot().performTouchInput { Offset(width * part / 2, 0f).let { swipe(center - it, center + it, 150) } }
            rule.waitForIdle()
        }
        fun shows(page: String) = node(page).assertIsSelected()
        shows("完整文件")
        swipe(0.5f)
        shows("规则")
        shot("16f-preview-swiped-back")
        swipe(0.5f)
        shows("规则") // 第一页再往右只有橡皮筋
        swipe(-0.5f)
        shows("完整文件")
        swipe(-0.3f)
        shows("完整文件")
        swipe(0.5f)
        shows("完整文件") // 这一下用来回到行首
        swipe(0.5f)
        shows("规则")
        tap("完整文件")
        shows("完整文件")
    }

    /** 上下惯性还没停时左右拖，要立刻有反应。 */
    private fun panWhileFlinging() {
        val list = rule.onAllNodes(hasScrollToIndexAction()).onLast()
        fun lines() = rule.onAllNodesWithText("\"", substring = true).fetchSemanticsNodes().associate { it.id to it.positionInRoot }
        rule.mainClock.autoAdvance = false
        list.performTouchInput { swipe(center, center - Offset(0f, 600f), 80) }
        rule.mainClock.advanceTimeBy(100)
        val start = lines()
        rule.mainClock.advanceTimeBy(32)
        val moving = lines()
        assertTrue("此时应仍在上下滑动", moving.any { (id, p) -> start[id]?.let { it.y != p.y } == true })
        list.performTouchInput { swipe(center, center + Offset(250f, 0f), 100) }
        rule.mainClock.advanceTimeBy(32)
        val panned = lines()
        assertTrue("应立刻左右移动", panned.any { (id, p) -> moving[id]?.let { p.x - it.x > 150f } == true })
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
    }

    /** 像 Clash 那样通过 content:// 读取，检查内容。 */
    private fun verifyServedConfig() {
        val sub = context.repository.state.value.subscriptions.single()
        assertEquals("Test Airport", sub.name)
        val yaml = read(ConfigProvider.uri(context, sub))
        val rules = yaml.substringAfter("rules:\n").lines()
        assertEquals("  - 'IP-CIDR,127.0.0.1/32,DIRECT,no-resolve'", rules[0])
        assertEquals("  - 'PROCESS-NAME,com.android.settings,DIRECT'", rules[1])
        assertEquals("  - 'DOMAIN-KEYWORD,github,🚀 节点选择'", rules[2])
        assertTrue("自选规则集应排在方案之前", rules[3].contains("discord", ignoreCase = true))
        assertTrue(yaml.contains("我的日本"))
        assertTrue(context.repository.state.value.subscriptions.single().servedAt > 0)

        val wrong = runCatching { read(Uri.parse("content://${context.packageName}.config/wrong")) }
        assertTrue("口令不对必须读不到", wrong.isFailure)

        airport.online = false
        assertTrue("机场不可用时用缓存", read(ConfigProvider.uri(context, sub)).contains("日本 01"))
        assertTrue(context.repository.state.value.subscriptions.single().error != null)
        airport.online = true
        read(ConfigProvider.uri(context, sub))
        assertTrue("恢复后错误应清除", context.repository.state.value.subscriptions.single().error == null)
    }

    private fun read(uri: Uri): String = context.contentResolver.openInputStream(uri)!!.use { it.readBytes().decodeToString() }

    /** 本机链接：能取到配置、带流量信息；端口被占用时提示失败，换端口后恢复。 */
    private fun verifyLinkServer() {
        val app = context.applicationContext as App
        fun sub() = app.repository.state.value.subscriptions.single()
        fun open(path: String) = URL("http://127.0.0.1:${app.repository.state.value.port}/$path").openConnection() as HttpURLConnection
        tap("订阅")
        await("监听成功")
        shot("25-link-on")
        open(sub().token).let { c ->
            assertEquals(200, c.responseCode)
            assertTrue(c.getHeaderField("Subscription-Userinfo").contains("total=214748364800"))
            assertTrue(c.inputStream.readBytes().decodeToString().contains("proxy-groups:"))
        }
        assertEquals(404, open("wrong").responseCode)

        ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { busy ->
            app.repository.update { it.copy(port = busy.localPort) }
            LinkService.sync(context, app.repository.state.value)
            await("监听失败，端口被占用")
            shot("26-link-failed")
            tap("换一个端口")
            await("监听成功")
            assertTrue(app.repository.state.value.port != busy.localPort)
            assertEquals(200, open(sub().token).responseCode)
        }
    }

    private fun openLink(host: String): HttpURLConnection {
        val state = context.repository.state.value
        return (URL(LinkServer.url(state.port, state.subscriptions.single(), host)).openConnection() as HttpURLConnection).apply { connectTimeout = 3000 }
    }

    /** 默认局域网地址连不上；打开后能取到，可逐个地址勾选，复制链接用选定的地址；关掉又连不上。本机链接全程不受影响。 */
    private fun lanAccess() {
        val app = context.applicationContext as App
        val server = app.linkServer
        val lan = Lan.addresses().first { !it.vpn }.ip
        fun listening() = (server.state.value as? LinkServer.State.On)?.lan.orEmpty()
        fun reachable() = runCatching { openLink(lan).responseCode }.getOrNull() == 200
        fun toggle() { rule.onAllNodes(isToggleable())[1].performClick(); rule.waitForIdle() }
        assertTrue("默认只有本机能访问", !reachable())
        // 关掉立刻重开、来回切换，都不能误报端口被占用
        repeat(30) {
            app.repository.update { s -> s.copy(lan = !s.lan) }
            if (it % 3 == 0) server.stop()
            server.start()
            assertTrue("第 $it 次：${server.state.value}", (server.state.value as? LinkServer.State.On)?.failed?.isEmpty() == true)
        }
        assertTrue(!app.repository.state.value.lan)

        tap("设置")
        toggle()
        rule.waitUntil(20_000) { lan in listening() }
        await("监听哪些地址")
        shot("17b-settings-lan")
        val direct = "IP-CIDR,$lan/32,DIRECT,no-resolve"
        assertTrue(openLink(lan).inputStream.readBytes().decodeToString().contains(direct))
        assertTrue("本机用的不需要这一条", !openLink("127.0.0.1").inputStream.readBytes().decodeToString().contains(direct))
        tap(lan)
        rule.waitUntil(20_000) { lan !in listening() }
        assertTrue("没勾选的地址连不上", !reachable())
        assertEquals(200, openLink("127.0.0.1").responseCode)
        tap(lan)
        rule.waitUntil(20_000) { lan in listening() }

        tap("订阅")
        await("复制链接使用")
        shot("25a-lan-on")
        tap("复制链接使用")
        await("复制链接时用哪个地址")
        shot("25b-copy-choice")
        rule.onAllNodesWithText("$lan（", substring = true).onLast().performClick()
        rule.waitUntil(20_000) { app.repository.state.value.linkNetwork != null }
        rule.waitForIdle()
        rule.onAllNodes(hasContentDescription("复制链接")).onLast().performClick()
        rule.waitForIdle()
        shot("25c-lan-link-copied")
        val clipboard = context.getSystemService(ClipboardManager::class.java)
        var copied = ""
        rule.runOnUiThread { copied = clipboard.primaryClip?.getItemAt(0)?.text.toString() }
        assertTrue("应复制选定的地址，实际不是", copied.startsWith("http://$lan:"))

        tap("设置")
        toggle()
        rule.waitUntil(20_000) { listening().isEmpty() }
        assertTrue("关闭后局域网应立即连不上", !reachable())
        assertEquals(200, openLink("127.0.0.1").responseCode)
    }

    /** 关闭“更新时拉取机场”后，Clash 来取配置不访问机场，规则改动照样生效；手动更新后提示去 Clash 更新。 */
    private fun serveWithoutFetching() {
        val repository = context.repository
        fun toggle() { rule.onAllNodes(isToggleable())[0].performClick(); rule.waitForIdle() }
        toggle()
        assertTrue(!repository.state.value.fetchOnServe)
        shot("17c-settings-no-fetch")
        val before = airport.requests
        val saved = repository.state.value.rules
        repository.updateRules { it.copy(customRules = it.customRules + CustomRule("z", "DOMAIN", "nofetch.example.com", "DIRECT")) }
        listOf(openLink("127.0.0.1").inputStream, context.contentResolver.openInputStream(ConfigProvider.uri(context, repository.state.value.subscriptions.single()))!!)
            .forEach { assertTrue(it.readBytes().decodeToString().contains("DOMAIN,nofetch.example.com,DIRECT")) }
        assertEquals("不应访问机场", before, airport.requests)
        tap("订阅")
        tap("Test Airport")
        await("打开 Clash Meta")
        tap("立即更新")
        await("节点有改动，去 Clash 更新")
        assertEquals(before + 1, airport.requests)
        shot("20b-no-fetch-refreshed")
        tap("返回")
        tap("设置")
        toggle()
        openLink("127.0.0.1").inputStream.readBytes()
        assertEquals("打开后恢复每次拉取", before + 2, airport.requests)
        repository.updateRules { saved }
        tap("订阅")
    }

    /** 把本机链接交给真正的 Clash：此时 SubPrism 在后台，服务必须仍能应答。 */
    private fun importLinkIntoClash() {
        val clash = Clash.installed(context) ?: return
        val state = context.repository.state.value
        val link = Uri.parse("clash://install-config").buildUpon()
            .appendQueryParameter("url", LinkServer.url(state.port, state.subscriptions.single())).appendQueryParameter("name", "link").build()
        val before = System.currentTimeMillis()
        rule.activity.startActivity(Intent(Intent.ACTION_VIEW, link).setPackage(clash))
        saveInClash(before)
        shot("27-link-imported")
        trafficShownInClash(clash, 1)
        await("监听成功")
    }

    /** 用链接导入的 [count] 份配置，Clash 的列表里要显示流量和到期时间（2.11.31 起支持 http 链接）。 */
    private fun trafficShownInClash(clash: String, count: Int) {
        fun open(pkg: String) = context.startActivity(context.packageManager.getLaunchIntentForPackage(pkg))
        open(clash)
        device.wait(Until.findObject(By.text("Profile")), 8_000)?.click() // 上次停在列表页的，打开就是列表
        fun shown() = device.findObjects(By.textContains("200.00 GiB")).size
        val deadline = System.currentTimeMillis() + 30_000
        while (shown() < count && System.currentTimeMillis() < deadline) Thread.sleep(300)
        device.takeScreenshot(File(shots, "27a-clash-traffic-$count.png"))
        assertEquals("Clash 显示了流量的配置数", count, shown())
        val expire = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(context.repository.state.value.subscriptions.single().traffic!!.expireAt)
        assertTrue("Clash 没有显示到期时间", device.hasObject(By.textContains(expire)))
        open(context.packageName)
    }

    private fun saveInClash(before: Long) {
        val save = device.wait(Until.findObject(By.desc("Save")), 30_000)
        assertTrue("没有打开 Clash 的导入页", save != null)
        device.takeScreenshot(File(shots, "18-clash-import.png"))
        save.click()
        val deadline = before + 120_000
        fun served() = context.repository.state.value.subscriptions.single().servedAt >= before
        while (!served() && System.currentTimeMillis() < deadline) Thread.sleep(200)
        // 内核校验通过后 Clash 会关掉导入页；不通过则停在原地并提示
        val closed = device.wait(Until.gone(By.pkg(Clash.installed(context)!!)), 90_000)
        device.takeScreenshot(File(shots, "19-clash-saved.png"))
        assertTrue("Clash 没有来取配置", served())
        assertTrue("Clash 没有接受这份配置", closed)
    }

    private fun importIntoClash() {
        val before = System.currentTimeMillis()
        tap("订阅")
        shot("17a-home")
        tap("Test Airport")
        await("重新导入 Clash Meta")
        if (Clash.installed(context) == null) return
        tap("重新导入 Clash Meta")
        await("显示流量和到期时间")
        shot("20a-import-choice")
        tap("不显示，更新时不用开 SubPrism")
        saveInClash(before)

        context.startActivity(context.packageManager.getLaunchIntentForPackage(context.packageName))
        await("打开 Clash Meta")
        Thread.sleep(3000)
        rule.waitForIdle()
        assertTrue("导入成功后不该再提示没有打开", rule.onAllNodesWithText("Clash 没有打开导入页").fetchSemanticsNodes().isEmpty())
        shot("20-linked")
        val again = System.currentTimeMillis()
        tap("重新导入 Clash Meta")
        tap("显示流量和到期时间")
        saveInClash(again)
        trafficShownInClash(Clash.installed(context)!!, 2)
        await("打开 Clash Meta")
        context.repository.updateRules { it.copy(customRules = it.customRules.dropLast(1)) }
        await("规则有改动，去 Clash 更新")
        shot("21-outdated")
    }
}

/** 本机假机场：像真机场一样校验 User-Agent，并返回流量信息。 */
private class FakeAirport {
    private val server = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
    @Volatile var online = true
    @Volatile var requests = 0
    val url = "http://127.0.0.1:${server.localPort}/sub?token=abc"

    private val names = listOf("🇭🇰 香港 01", "🇭🇰 香港 02", "🇯🇵 日本 01", "🇸🇬 新加坡 01", "🇺🇸 美国 01")
    private val body = buildString {
        append("port: 7890\nproxies:\n")
        names.forEachIndexed { i, n ->
            append("  - {name: $n, type: ss, server: s$i.example.com, port: 443, cipher: aes-128-gcm, password: test}\n")
        }
        append("proxy-groups:\n  - {name: 机场, type: select, proxies: [${names.joinToString()}]}\n")
        append("rules:\n  - MATCH,机场\n")
    }.toByteArray()

    init {
        thread(isDaemon = true) {
            while (!server.isClosed) runCatching {
                server.accept().use { socket ->
                    val request = generateSequence(socket.getInputStream().bufferedReader()::readLine).takeWhile { it.isNotEmpty() }.toList()
                    requests++
                    val allowed = online && request.any { it.startsWith("User-Agent: ClashForAndroid/") }
                    val expire = System.currentTimeMillis() / 1000 + 90 * 86400
                    val head = if (allowed) "HTTP/1.1 200 OK\r\n" +
                        "Subscription-Userinfo: upload=5368709120; download=48318382080; total=214748364800; expire=$expire\r\n" +
                        "Content-Disposition: attachment; filename*=UTF-8''Test%20Airport\r\n"
                    else "HTTP/1.1 403 Forbidden\r\nContent-Type: text/plain; charset=utf-8\r\n"
                    val content = if (allowed) body else "订阅仅在 20:00 到 24:00 开放".toByteArray()
                    socket.getOutputStream().apply {
                        write("${head}Content-Length: ${content.size}\r\nConnection: close\r\n\r\n".toByteArray())
                        write(content)
                        flush()
                    }
                }
            }
        }
    }

    fun close() = server.close()
}
