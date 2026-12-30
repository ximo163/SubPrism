package app.subprism.ui

import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.unit.Velocity
import app.subprism.ui.kit.RubberBand
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RubberBandTest {
    private val clock = BroadcastFrameClock()
    private val scope = CoroutineScope(Dispatchers.Unconfined + clock)
    private val band = RubberBand(vertical = true, limit = 700f)
    private var now = 0L

    private fun frames(n: Int) = repeat(n) { now += 16_000_000; clock.sendFrame(now) }

    private fun drag(dy: Float) {
        val pre = band.onPreScroll(Offset(0f, dy), NestedScrollSource.UserInput)
        band.onPostScroll(Offset.Zero, Offset(0f, dy) - pre, NestedScrollSource.UserInput) // 列表已到头，自己不消耗
    }

    @Test fun `touching during the bounce takes over immediately`() {
        band.hold(); drag(200f)
        val stretched = band.offset
        scope.launch { band.onPreFling(Velocity.Zero) }
        frames(5)
        val caught = band.offset
        assertTrue("应当正在回弹", caught > 0f && caught < stretched)

        band.hold()
        frames(3)
        assertEquals("按住后不能再动", caught, band.offset, 0f)
        drag(60f)
        val pulled = band.offset
        assertTrue("要立刻跟手", pulled > caught + 10f)
        frames(5)
        assertEquals("旧的回弹不能把位置写回去", pulled, band.offset, 0f)

        scope.launch { band.onPreFling(Velocity.Zero) }
        frames(120)
        assertEquals("松手后要回到原位", 0f, band.offset, 0f)
    }

    @Test fun `release velocity carries into the bounce`() {
        band.hold(); drag(100f)
        val released = band.offset
        scope.launch { band.onPreFling(Velocity(0f, 3000f)) }
        frames(3)
        assertTrue("往外甩应再冲出去一点", band.offset > released)
        frames(120)
        assertEquals(0f, band.offset, 0f)
    }

    @Test fun `flicking back hands the remaining velocity to the list`() {
        band.hold(); drag(100f)
        var consumed: Velocity? = null
        scope.launch { consumed = band.onPreFling(Velocity(0f, -3000f)) }
        frames(30)
        assertEquals(0f, band.offset, 0f)
        assertTrue("应剩下绝大部分速度给列表，实际消耗 $consumed", consumed!!.y > -300f)
    }

    @Test fun `press and release without dragging still settles`() {
        band.hold(); drag(150f)
        scope.launch { band.onPreFling(Velocity.Zero) }
        frames(4)
        band.hold()
        assertTrue(!band.dragged && band.offset > 0f)
        scope.launch { band.settle(0f) }
        frames(120)
        assertEquals(0f, band.offset, 0f)
    }
}
