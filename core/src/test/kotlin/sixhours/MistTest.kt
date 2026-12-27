package sixhours

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class MistTest {
    @Test
    fun `there is land below the garden from the moment on when the room is gone, until its country is there`() {
        // The sky is whole at 0.38: see InsideScene.
        assertTrue(mistThere(0.38, 0.0) > 0.99)
        assertTrue(mistThere(1.0, 0.0) == 1.0)
        assertEquals(0.0, mistThere(0.05, 0.0))
        assertEquals(0.0, mistThere(0.9, 1.0))
        assertEquals(0.5, mistThere(0.9, 0.5), 1e-9)
    }

    @Test
    fun `it is green at the feet, pale far away, and ends without an edge`() {
        for (i in 0..20) {
            val near = mistColour(0.1, i / 20.0)
            assertTrue(near.g > near.r && near.g > near.b * 1.5)
        }
        assertEquals(1.0, mistSolid(0.5))
        assertEquals(0.0, mistSolid(1.0), 1e-9)
        assertTrue(mistColour(0.95, 0.3).b > 0.8)
        // The same land where the picture begins and ends.
        for (far in listOf(0.2, 0.5, 0.8)) assertEquals(mistColour(far, 0.0).g, mistColour(far, 1.0).g, 1e-9)
        assertTrue(MIST_RINGS.zipWithNext().all { (a, b) -> b > a })
    }
}
