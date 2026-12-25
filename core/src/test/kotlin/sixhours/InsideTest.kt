package sixhours

import kotlin.math.abs
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class InsideTest {
    private fun check(garden: Garden, latitude: Double, name: String) {
        val spot = garden.standingSpot(latitude)
        garden.things.forEach {
            assertTrue(it.distance(spot.x, spot.z) >= ELBOW_ROOM, "$name: inside or against the ${it.id} at $spot")
        }
        val bed = garden.beds.first()
        val at = spot.around(Vec(bed.x, 0.0, bed.z))
        assertEquals(0.0, at.x, 1e-9, "$name: the bed is straight ahead")
        assertTrue(at.z < 0, "$name: the bed is in front, not behind")
    }

    @Test
    fun `the player never starts inside a thing`() {
        LEVELS.forEach { level ->
            check(level.garden, level.place.latitude, level.title)
            val random = Random(7)
            repeat(300) { n ->
                var garden = level.garden
                repeat(4) {
                    garden.things.filter { it.movable }.forEach {
                        garden = garden.move(it.id, random.nextDouble(-5.0, 5.0), random.nextDouble(-5.0, 5.0))
                        if (random.nextBoolean()) garden = garden.turn(it.id)
                    }
                }
                check(garden, level.place.latitude, "${level.title}, garden $n")
            }
        }
    }

    @Test
    fun `every garden as it opens has a spot within reach of the first bed`() {
        LEVELS.forEach { level ->
            val spot = level.garden.standingSpot(level.place.latitude)
            assertTrue(level.garden.beds.first().distance(spot.x, spot.z) in REACH_OF_BED, "${level.title}: $spot")
        }
    }

    @Test
    fun `behind the house the player looks south over the bed`() {
        val spot = LEVELS[0].garden.standingSpot(43.1)
        assertTrue(spot.lookZ > 0.4, "$spot")
    }

    @Test
    fun `turning the garden keeps heights and lengths`() {
        val spot = Spot(1.0, -2.0, 0.6, 0.8)
        val p = spot.around(Vec(1.6, 0.5, -1.2))
        assertEquals(0.0, p.x, 1e-9)
        assertEquals(0.5, p.y, 1e-9)
        assertEquals(-1.0, p.z, 1e-9)
        val back = spot.toGarden(p)
        assertEquals(0.6, back.x, 1e-9)
        assertEquals(0.8, back.z, 1e-9)
    }

    @Test
    fun `a pinch from the middle of the day can bring the sun to both ends`() {
        LEVELS.forEach { level ->
            val sun = Sun(level.place.latitude, level.seasons[0].dayOfYear)
            for (end in listOf(sun.sunrise + 0.2, sun.sunset - 0.2)) {
                var hour = 12.0
                var hand = sun.direction(hour)
                repeat(400) {
                    // The hand draws towards the place where the sun should go, a few centimetres at a time.
                    hand = (hand + (sun.direction(end) - hand).let { if (it dot it < 1e-9) it else it.unit() * 0.03 }).unit()
                    hour = sun.follow(hand, hour, Vec(0.0, 0.0, 0.0))
                }
                assertEquals(end, hour, 0.3, level.title)
            }
        }
    }

    @Test
    fun `the sky is blue at noon and warm towards the rising sun`() {
        val noon = skyColour(Vec(0.0, 0.8, -0.6), Vec(0.0, 0.9, 0.436))
        assertTrue(noon.b > noon.r * 1.5, "$noon")
        // Beside the sun, not at it: there it is nearly white.
        val dawn = skyColour(Vec(1.0, 0.05, 0.6).unit(), Vec(1.0, 0.0, 0.0))
        assertTrue(dawn.r > dawn.b * 1.5, "$dawn")
        for (i in -20..20) for (j in 0..20) {
            val c = skyColour(Vec(i / 10.0, j / 10.0, 1.0).unit(), Vec(0.0, 0.2, 0.98).unit())
            assertTrue(listOf(c.r, c.g, c.b).all { it in 0.0..1.0 && !it.isNaN() }, "$c")
        }
        assertTrue(abs(daylight(Vec(0.0, 0.0, 1.0))) < 1e-9)
    }
}
