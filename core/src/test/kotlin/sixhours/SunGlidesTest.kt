package sixhours

import kotlin.math.acos
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SunGlidesTest {
    @Test
    fun `from one date to the other the sun goes in small steps, and stays above the ground`() {
        for (level in LEVELS.filter { it.seasons.size > 1 }) {
            val (a, b) = level.seasons.map { Sun(level.place.latitude, it.dayOfYear).direction(10.0) }
            val steps = (0..40).map { a.between(b, it / 40.0) }
            assertEquals(0.0, (steps.first() - a).let { it dot it }, 1e-12)
            assertEquals(0.0, (steps.last() - b).let { it dot it }, 1e-12)
            for ((one, next) in steps.zipWithNext()) {
                assertTrue(Math.toDegrees(acos((one dot next).coerceIn(-1.0, 1.0))) < 5)
                assertTrue(next.y >= minOf(a.y, b.y) - 1e-9)
            }
        }
    }

    @Test
    fun `props that stand in a garden with two dates shade no bed on either`() {
        for (level in LEVELS.filter { it.seasons.size > 1 }) {
            val suns = level.seasons.map { Sun(level.place.latitude, it.dayOfYear) }.toTypedArray()
            val spot = level.arrival(level.garden, suns[0])
            assertEquals(emptyList(), level.garden.spoiledBy(level.garden.propsAround(spot, *suns), *suns))
        }
    }
}
