package app.subprism.ui

import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.runtime.snapshots.Snapshot
import app.subprism.ui.kit.Navigator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NavigatorTest {
    private val clock = BroadcastFrameClock()
    private val scope = CoroutineScope(Dispatchers.Unconfined + clock + SupervisorJob())
    private val nav = Navigator()
    private var now = 0L

    private fun frames(n: Int) = repeat(n) { now += 16_000_000; Snapshot.sendApplyNotifications(); clock.sendFrame(now) }

    private fun open(replace: Boolean = false) {
        if (replace) nav.replace {} else nav.push {}
        scope.launch { nav.enter(nav.stack.last()) }
    }

    private fun pop(count: Int = 1) {
        nav.pop(count)
        scope.launch { nav.leave() }
    }

    @Test fun `an interrupted exit still removes the page and allows the next back`() {
        repeat(2) { open(); frames(40) }
        pop()
        frames(5)
        val leaving = nav.stack.last()
        assertTrue("应当正在退出", leaving.offset.value in 0.01f..0.99f)
        scope.launch { leaving.offset.snapTo(0.09f) } // 任何原因打断了退出动画
        frames(40)
        assertEquals(1, nav.stack.size)
        assertEquals("否则之后所有返回都无效", 0, nav.popping)
        pop()
        frames(40)
        assertEquals(0, nav.stack.size)
    }

    @Test fun `a second back gesture during the exit does not grab the leaving page`() {
        repeat(2) { open(); frames(40) }
        pop()
        frames(5)
        val leaving = nav.stack.last()
        val before = leaving.offset.value
        scope.launch { nav.drag(0.09f) }
        frames(1)
        assertTrue("退出不受影响", leaving.offset.value >= before)
        scope.launch { nav.back() }
        frames(40)
        assertEquals("第一层退完后，接着退第二层", 1, nav.popping)
        scope.launch { nav.leave() }
        frames(40)
        assertEquals(0, nav.stack.size)
    }

    @Test fun `a cancelled gesture during the entrance finishes the entrance`() {
        open(); frames(40)
        open(replace = true); frames(5)
        scope.launch { nav.drag(0.5f) }
        scope.launch { nav.cancelBack() }
        frames(120)
        assertEquals("被替换的页面应当拿掉", 1, nav.stack.size)
        assertTrue(nav.stack.last().settled)
        assertEquals(0f, nav.stack.last().offset.value, 0f)
    }

    @Test fun `leaving before the replaced page is gone skips it`() {
        open(); frames(40)
        open(); frames(40)
        open(replace = true); frames(5)
        pop(); frames(40)
        assertEquals(1, nav.stack.size)
    }
}
