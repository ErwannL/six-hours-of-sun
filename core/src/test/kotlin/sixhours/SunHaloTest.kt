package sixhours

import kotlin.math.cos
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SunHaloTest {
    private fun at(height: Double) = Vec(0.0, sin(height), cos(height))

    @Test
    fun `the light around a high sun is never green, and around a low one it is gold`() {
        for (off in 0..40) {
            val high = skyColour(at(0.9 + off / 60.0), at(0.9))
            // Between blue and white. Gold over blue would leave more green than either.
            assertTrue(high.g < (high.r + high.b) / 2 + 0.06, "$off: $high")
        }
        val low = skyColour(at(0.12), at(0.08))
        assertTrue(low.r > low.g && low.g > low.b, "$low")
        assertTrue(haloColour(at(0.05)).b < 0.3 && haloColour(at(1.0)).b > 0.6)
    }

    @Test
    fun `the halo thins out evenly and has no edge`() {
        val steps = (0..100).map { sunHalo(it / 100.0) }
        assertTrue(steps.zipWithNext().all { (a, b) -> b < a })
        assertEquals(0.0, steps.last())
        assertTrue(steps[98] < 0.001)
        assertTrue(steps.first() > 0.9 && steps.max() <= 1.1)
    }
}
