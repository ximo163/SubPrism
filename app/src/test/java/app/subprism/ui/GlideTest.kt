package app.subprism.ui

import androidx.compose.animation.core.calculateTargetValue
import app.subprism.ui.kit.Glide
import org.junit.Assert.assertEquals
import org.junit.Test

class GlideTest {
    /** iOS 的手感：滑行距离约为松手速度的一半，慢速轻划也一样。 */
    @Test fun `glides about half of the release velocity`() {
        for (velocity in listOf(1000f, 3000f, 8000f)) {
            assertEquals(velocity / 2, Glide.decay.calculateTargetValue(0f, velocity), velocity * 0.03f)
        }
    }
}
