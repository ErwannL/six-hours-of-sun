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

    private val inFront = Stand(32.0, 150.0).eye * (1 / ARC)

    @Test
    fun `dragging finds the hour back and stops at the horizon`() {
        val sun = Sun(43.1, 172)
        assertEquals(15.5, sun.follow(sun.direction(15.5), 15.0, inFront), 0.03)
        val below = sun.direction(sun.sunset) + Vec(0.0, -0.5, 0.0)
        assertEquals(sun.sunset, sun.follow(below, sun.sunset - 0.3, inFront), 0.3)
    }

    @Test
    fun `under the midnight sun a drag goes on past midnight, both ways`() {
        val sun = Sun(69.6, 172)
        assertTrue(sun.neverSets && sun.isUp(0.0) && sun.isUp(23.9))
        val eye = Stand(32.0, 30.0).eye * (1 / ARC)
        assertEquals(24.3, sun.follow(sun.direction(0.3), 23.8, eye), 0.05)
        assertEquals(-0.3, sun.follow(sun.direction(23.7), 0.2, eye), 0.05)
        assertEquals(0.3, sun.within(24.3), 1e-9)
        assertEquals(23.7, sun.within(-0.3), 1e-9)
    }

    @Test
    fun `elsewhere the hour stays within the day`() {
        val sun = Sun(43.1, 355)
        assertEquals(sun.sunrise, sun.within(2.0))
        assertEquals(sun.sunset, sun.within(23.0))
        assertTrue(!sun.neverSets && !sun.isUp(2.0) && sun.isUp(12.0))
    }

    @Test
    fun `aiming along the path takes the sun through the day and back, without a jump`() =
        LEVELS.forEach { level ->
            val stand = Stand(32.0, level.garden.bestTurn(32.0, level.place.latitude))
            val sun = Sun(level.place.latitude, level.seasons[0].dayOfYear)
            // The player may sit a little off the place the game takes the eye to be in.
            for (off in listOf(Vec(0.0, 0.0, 0.0), Vec(0.1, 0.1, 0.1), Vec(-0.1, 0.1, -0.1), EYES[0] - EYE, EYES[1] - EYE))
                for (back in listOf(false, true)) {
                    val eye = stand.toGarden(EYE + off) * (1 / ARC)
                    val front = stand.toGarden(Vec(0.0, 0.0, 1.0))
                    val hours = (0..400).map { sun.sunrise + sun.dayLength * it / 400 }.let { if (back) it.reversed() else it }
                    val start = sun.direction(hours[0])
                    var hour = hours[0]
                    for (wanted in hours) {
                        // The hand moves in an upright plane: it never knows how deep the sun is.
                        val ray = sun.direction(wanted) - eye
                        val hand = eye + ray * (((start - eye) dot front) / (ray dot front))
                        val next = sun.follow(hand, hour, stand.eye * (1 / ARC))
                        assertTrue(abs(next - hour) < 0.9, "${level.title}: jumps from $hour to $next")
                        hour = next
                        assertEquals(wanted, hour, if (off.z == 0.0) 0.1 else 1.5, "${level.title}, back $back, off $off")
                    }
                }
        }

    @Test
    fun `the sun climbs every step to noon and comes down them again`() {
        val up = (0..7).toList()
        for (level in LEVELS) for (season in level.seasons) {
            val sun = Sun(level.place.latitude, season.dayOfYear)
            val steps = (0..1000).map { sun.step(sun.sunrise + sun.dayLength * it / 1000, 8) }
            assertEquals(up + up.reversed().drop(1), steps.zipWithNext().filter { it.first != it.second }.map { it.second }.let { listOf(steps[0]) + it })
        }
    }
}

/** The length of the sun's path on the table, in metres. */
private const val ARC = SUN_PATH
