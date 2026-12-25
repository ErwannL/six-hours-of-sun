package sixhours

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class InsideTest {
    /** Whether the spot keeps everything it promises. Outside the garden, over a wall, it cannot. */
    private fun check(garden: Garden, sun: Sun, name: String, hour: Double = 10.0): Boolean {
        val spot = garden.standingSpot(sun, hour)
        assertTrue(maxOf(abs(spot.x), abs(spot.z)) <= PLOT / 2 + 1.5, "$name: too far out at $spot")
        assertEquals(1.0, hypot(spot.lookX, spot.lookZ), 1e-9)
        garden.things.forEach {
            assertTrue(it.distance(spot.x, spot.z) >= ELBOW_ROOM, "$name: inside or against the ${it.id} at $spot")
        }
        val aim = garden.beds.map { spot.around(Vec(it.x, 0.0, it.z)) }
        assertTrue(aim.isEmpty() || aim.any { abs(it.x) < 1e-9 && it.z < 0 }, "$name: a bed is straight ahead")
        signsHideNothing(garden, spot, sun.direction(hour), name)
        if (maxOf(abs(spot.x), abs(spot.z)) > PLOT / 2 + 1.4) return false
        val far = aim.filter { abs(it.x) < 1e-9 }.maxOfOrNull { -it.z } ?: return true
        assertTrue(far in VIEW_OF_BED, "$name: $far m from the bed")
        for (wall in garden.things.filter { it.kind != Kind.BED && it.kind != Kind.TREE }) {
            assertTrue(wall.distance(spot.x, spot.z) >= CLEAR_AROUND, "$name: the ${wall.id} is in the player's back")
            // Measured another way than the spot was found: point by point along the wall.
            for (i in -20..20) for (side in listOf(-1, 1)) {
                val u = i / 20.0
                for (p in listOf(Vec(wall.x + u * wall.halfX, 0.0, wall.z + side * wall.halfZ), Vec(wall.x + side * wall.halfX, 0.0, wall.z + u * wall.halfZ))) {
                    val at = spot.around(p)
                    if (at.z < 0 && abs(at.x) < -at.z * 0.8) assertTrue(hypot(at.x, at.z) > CLEAR_AHEAD - 0.1, "$name: the ${wall.id} fills the view")
                }
            }
        }
        return true
    }

    /** Neither the page with the hour nor any sign covers a bed, except where there is no room for more. */
    private fun signsHideNothing(garden: Garden, spot: Spot, light: Vec, name: String) {
        val control = garden.controlLook(spot, light)
        val signs = garden.signPlaces(spot, control)
        assertEquals(garden.beds.map { it.id }.toSet(), signs.keys)
        for (at in signs.values) {
            val side = atan2(at.x, -at.z)
            val far = hypot(at.x, at.z)
            val up = atan2(at.y - EYE_HEIGHT, far)
            val sign = Patch(side - SIGN_HALF_WIDE, side + SIGN_HALF_WIDE, up - SIGN_HALF_HIGH, up + SIGN_HALF_HIGH)
            assertTrue(garden.beds.none { spot.patchOf(it).overlaps(sign) }, "$name: a sign hides a bed from $spot")
        }
    }

    private fun Level.sun() = Sun(place.latitude, seasons[0].dayOfYear)

    @Test
    fun `there is a free place for every sign of the first look`() {
        LEVELS.forEach { level ->
            val spot = level.garden.standingSpot(level.sun(), 10.0)
            val control = level.garden.controlLook(spot, level.sun().direction(10.0))
            level.garden.signPlaces(spot, control).forEach { (bed, at) ->
                val up = atan2(at.y - EYE_HEIGHT, hypot(at.x, at.z))
                assertTrue(up < 0.85, "${level.title}: the sign of $bed hangs in the sky")
            }
        }
    }

    @Test
    fun `every garden opens with a view`() {
        LEVELS.forEach { level ->
            assertTrue(check(level.garden, level.sun(), level.title), "${level.title}: only from outside")
            println("${level.title}: ${level.garden.standingSpot(level.sun())}")
        }
    }

    @Test
    fun `the player has room and a view wherever the things were put`() {
        var good = 0
        var all = 0
        LEVELS.forEach { level ->
            val random = Random(7)
            repeat(40) { n ->
                var garden = level.garden
                repeat(4) {
                    garden.things.filter { it.movable }.forEach {
                        garden = garden.move(it.id, random.nextDouble(-5.0, 5.0), random.nextDouble(-5.0, 5.0))
                        if (random.nextBoolean()) garden = garden.turn(it.id)
                    }
                }
                if (check(garden, level.sun(), "${level.title}, garden $n", listOf(6.0, 10.0, 17.0)[n % 3])) good++
                all++
            }
        }
        println("a full view in $good of $all")
        assertTrue(good > all * 0.95, "a full view in only $good of $all")
    }

    @Test
    fun `a garden of one's own without beds has a view too`() {
        val sun = Sun(43.1, 172)
        check(Garden(emptyList()), sun, "nothing at all")
        check(Garden(OWN_START.things.filter { it.kind != Kind.BED }), sun, "no beds")
        check(OWN_START, Sun(80.0, 355), "the polar night")
        check(Garden(listOf(Thing("shed", Kind.SHED, 0.0, 0.0))), sun, "a shed in the middle")
    }

    @Test
    fun `the way back is in view on arrival`() {
        for (hour in listOf(9.0, 10.0, 12.0, 16.0)) LEVELS.forEachIndexed { i, level ->
            val spot = level.garden.standingSpot(level.sun(), hour)
            val (side, up) = level.garden.controlLook(spot, level.sun().direction(hour))
            assertTrue(abs(side) <= Math.toRadians(42.5) && up > Math.toRadians(-30.5), "garden ${i + 1} at $hour: $side $up")
        }
    }

    @Test
    fun `a page and signs hide no bed`() {
        LEVELS.forEach { level ->
            val spot = level.garden.standingSpot(level.sun())
            val (side, up) = level.garden.controlLook(spot, level.sun().direction(10.0))
            val page = Patch(side - CONTROL_HALF_WIDE, side + CONTROL_HALF_WIDE, up - CONTROL_HALF_HIGH, up + CONTROL_HALF_HIGH)
            assertTrue(level.garden.beds.none { spot.patchOf(it).overlaps(page) }, "${level.title}: the page hides a bed")
        }
    }

    @Test
    fun `words lead to a sun that is out of sight`() {
        val spot = Spot(1.0, 2.0, 0.0, -1.0)
        assertEquals(null, spot.wayToSun(Vec(0.0, 0.2, -1.0).unit()))
        assertEquals("The sun is on your right", spot.wayToSun(Vec(1.0, 0.5, 0.0).unit()))
        assertEquals("The sun is on your left", spot.wayToSun(Vec(-1.0, 0.5, 0.1).unit()))
        assertEquals("Sun behind you, on the left", spot.wayToSun(Vec(-1.0, 0.5, 1.0).unit()))
        assertEquals("The sun is right behind you", spot.wayToSun(Vec(0.1, 0.5, 1.0).unit()))
        assertEquals(null, spot.wayToSun(Vec(0.0, -0.1, 1.0).unit()))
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
