package app.subprism.ui

import app.subprism.ui.kit.landing
import org.junit.Assert.assertEquals
import org.junit.Test

class PagesTest {
    private fun land(position: Float, velocity: Float) = landing(position, velocity, fast = 900f, last = 1)

    @Test fun `slow release goes to the nearest page`() {
        assertEquals(0, land(0.4f, -100f))
        assertEquals(1, land(0.6f, 100f))
    }

    @Test fun `a flick decides by direction, not distance`() {
        assertEquals("向左甩到下一页", 1, land(0.05f, -2000f))
        assertEquals("向右甩到上一页", 0, land(0.95f, 2000f))
        assertEquals("拖过去又甩回来", 0, land(0.7f, 2000f))
    }

    @Test fun `stays within the first and last page`() {
        assertEquals(0, land(0f, 2000f))
        assertEquals(1, land(1f, -2000f))
    }
}
