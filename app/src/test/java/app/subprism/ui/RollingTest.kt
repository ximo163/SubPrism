package app.subprism.ui

import app.subprism.ui.kit.paced
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RollingTest {
    @Test fun `fast changes are thinned out but the last value always arrives`() = runBlocking {
        val start = System.nanoTime()
        val shown = flow { for (n in 1..100) { emit(n); delay(5) } }.paced(100).toList()
        val most = (System.nanoTime() - start) / 100_000_000 + 1 // 按实际耗时算，各系统的 delay 精度不同
        assertTrue("应当跳过中间值，实际 $shown", shown.size in 3..most)
        assertEquals(1, shown.first())
        assertEquals(100, shown.last())
        assertEquals("只增不减", shown.sorted(), shown)
    }
}
