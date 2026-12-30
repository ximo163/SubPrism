package app.subprism.ui

import app.subprism.ui.kit.wheel
import org.junit.Assert.assertEquals
import org.junit.Test

class RollingTest {
    private fun wheels(value: Float) = listOf(2, 1, 0).map { wheel(value, it) }

    @Test fun `whole numbers rest exactly on their digits`() {
        for (n in listOf(0, 7, 10, 99, 100, 342, 909)) {
            assertEquals("$n".padStart(3, '0').map { (it - '0').toFloat() }, wheels(n.toFloat()))
        }
    }

    @Test fun `higher digits turn only while the lower one passes nine`() {
        assertEquals(listOf(1f, 2f, 5.5f), wheels(125.5f))
        assertEquals(listOf(1f, 2.5f, 9.5f), wheels(129.5f))
        assertEquals(listOf(1.5f, 9.5f, 9.5f), wheels(199.5f))
    }
}
