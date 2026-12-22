package sixhours

import kotlin.math.asin
import kotlin.math.abs
import kotlin.math.sqrt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SunTest {
    private fun noonHeight(latitude: Double, day: Int) =
        Math.toDegrees(asin(Sun(latitude, day).direction(12.0).y))

    @Test
    fun `noon height is 90 minus latitude plus declination`() {
        assertEquals(90 - 43.1 + 23.44, noonHeight(43.1, 172), 0.2)
        assertEquals(90 - 43.1 - 23.44, noonHeight(43.1, 355), 0.2)
        assertEquals(90 - 43.1, noonHeight(43.1, 80), 1.0)
    }

    @Test
    fun `the day is twelve hours at the equator and long in a northern june`() {
        assertEquals(12.0, Sun(0.0, 30).dayLength, 1e-9)
        assertEquals(15.2, Sun(43.1, 172).dayLength, 0.2)
        assertEquals(24.0, Sun(80.0, 172).dayLength, 1e-9)
        assertEquals(0.0, Sun(80.0, 355).dayLength, 1e-9)
    }

    @Test
    fun `it rises in the east, sets in the west and touches the horizon at both ends`() {
        val sun = Sun(43.1, 91)
        assertTrue(sun.direction(sun.sunrise).x > 0.9)
        assertTrue(sun.direction(sun.sunset).x < -0.9)
        assertEquals(0.0, sun.direction(sun.sunrise).y, 1e-9)
    }

    @Test
    fun `at noon it is south of Toulon and north of Melbourne`() {
        assertTrue(Sun(43.1, 172).direction(12.0).z > 0)
        assertTrue(Sun(-37.8, 355).direction(12.0).z < 0)
    }

    @Test
    fun `directions are unit vectors`() {
        val d = Sun(55.9, 264).direction(9.3)
        assertEquals(1.0, sqrt(d dot d), 1e-9)
    }

    private val inFront = Stand(32.0, 150.0).sight

    @Test
    fun `dragging finds the hour back and stops at the horizon`() {
        val sun = Sun(43.1, 172)
        assertEquals(15.5, sun.follow(sun.direction(15.5), 15.0, inFront), 0.03)
        val below = sun.direction(sun.sunset) + Vec(0.0, -0.5, 0.0)
        assertEquals(sun.sunset, sun.follow(below, sun.sunset - 0.3, inFront), 0.3)
    }

    @Test
    fun `a drag along the path takes the sun through the whole day in every garden, without a jump`() =
        LEVELS.forEach { level ->
            val sight = Stand(32.0, level.garden.bestTurn(32.0, level.place.latitude)).sight
            val sun = Sun(level.place.latitude, level.seasons[0].dayOfYear)
            var hour = sun.sunrise
            // The hand moves in a plane facing the player: it never knows how deep the sun is.
            val start = sun.direction(sun.sunrise)
            for (step in 0..400) {
                val wanted = sun.sunrise + sun.dayLength * step / 400
                val hand = sun.direction(wanted).let { it - sight * ((it - start) dot sight) }
                val next = sun.follow(hand, hour, sight)
                assertTrue(abs(next - hour) < 0.6, "${level.title}: jumps from $hour to $next")
                hour = next
                assertEquals(wanted, hour, 0.75, level.title)
            }
        }
}
