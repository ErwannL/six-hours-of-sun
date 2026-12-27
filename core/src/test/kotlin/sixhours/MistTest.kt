package sixhours

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class MistTest {
    @Test
    fun `it spreads from under the garden and is at the horizon before the sky is whole`() {
        assertEquals(0.0, mistReach(0.0))
        // The sky is whole at 0.38: see InsideScene.
        assertEquals(1.0, mistReach(0.38))
        val way = (1..100).map { mistReach(it / 100.0) }
        assertTrue(way[0] * MIST_RINGS.last() < 0.5)
        assertTrue(way.zipWithNext().all { (a, b) -> b >= a })
        assertTrue(mistReach(MIST_WAITS) in 0.05..0.5)
    }

    @Test
    fun `it is green at the feet, pale far away, and nowhere cut`() {
        for (i in 0..20) {
            val near = mistColour(0.1, i / 20.0)
            assertTrue(near.g > near.r && near.g > near.b * 1.5)
        }
        assertTrue(mistColour(1.0, 0.3).b > 0.7)
        // Nearly all of it is far: whoever sees it spread, from its rim on, sees a meadow and no sky.
        for (i in 0..20) assertTrue(mistColour(0.88, i / 20.0).let { it.g > it.b * 1.25 })
        // The same land where the picture begins and ends.
        for (far in listOf(0.2, 0.5, 0.8)) assertEquals(mistColour(far, 0.0).g, mistColour(far, 1.0).g, 1e-9)
        assertTrue(MIST_RINGS.zipWithNext().all { (a, b) -> b > a })
    }
}
