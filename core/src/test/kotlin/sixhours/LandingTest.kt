package sixhours

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LandingTest {
    private val garden =
        Garden(
            listOf(
                Thing("shed", Kind.SHED, 3.0, 3.0, movable = true),
                Thing("bed", Kind.BED, 0.0, 0.0, movable = true, crop = Crop.TOMATO),
                Thing("fence", Kind.FENCE, 0.0, 0.8, movable = true),
            )
        )

    @Test
    fun `a landing says what a move will do`() {
        for (x in -6..6) for (z in -6..6) {
            val landing = garden.landing("bed", x * 1.03, z * 1.03)
            val moved = garden.move("bed", x * 1.03, z * 1.03)
            assertEquals(if (landing.free) landing.thing else garden["bed"], moved["bed"])
        }
    }

    @Test
    fun `a blocked place is shown, not hidden`() {
        val landing = garden.landing("bed", 3.0, 3.0)
        assertFalse(landing.free)
        assertEquals(3.0, landing.thing.x)
    }

    @Test
    fun `a turn against a neighbour is blocked`() {
        assertFalse(garden.turning("fence").free)
        assertTrue(garden.turning("shed").free)
        assertTrue(garden.turning("shed").thing.turned)
    }

    @Test
    fun `the hours of a bed add up over the day`() {
        for (level in LEVELS) for (season in level.seasons) {
            val sun = Sun(level.place.latitude, season.dayOfYear)
            for (bed in level.garden.beds) {
                val day = BedDay(level.garden, bed, sun)
                assertEquals(0.0, day.until(sun.sunrise, sun), 1e-9)
                assertEquals(day.hours, day.until(sun.sunset, sun), 0.1)
                val steps = (0..48).map { day.until(it / 2.0, sun) }
                assertEquals(steps.sorted(), steps)
            }
        }
    }

    @Test
    fun `every sign can be seen when its garden opens`() {
        for (level in LEVELS) {
            val stand = Stand(32.0, level.garden.bestTurn(32.0, level.place.latitude))
            val eye = stand.toGarden(EYE) * (1 / METRE_ON_TABLE)
            for (bed in level.garden.beds) {
                val plate = level.garden.signSpot(bed, stand) + Vec(0.0, signHeight(bed) + SIGN / 2, 0.0)
                assertTrue(level.garden.isLit(plate, (eye - plate).unit()), "${level.title}: ${bed.id}")
            }
            assertTrue(level.garden.signsRead(stand), "${level.title}: a sign covers another")
        }
    }

    @Test
    fun `a sign turned to the player looks the player in the eye`() {
        for (from in listOf(Vec(-0.2, 0.1, 0.1), Vec(0.25, 0.3, -0.2))) {
            val (yaw, pitch) = from.lookingAt(EYE).let { Math.toRadians(it.first) to Math.toRadians(it.second) }
            val look = Vec(sin(yaw) * cos(pitch), sin(pitch), cos(yaw) * cos(pitch))
            assertEquals(1.0, look dot (EYE - from).unit(), 1e-9)
        }
    }

    @Test
    fun `the table follows the hand around its middle`() {
        val front = Vec(0.0, 0.0, 1.0)
        val right = Vec(1.0, 0.0, 0.0)
        assertEquals(90.0, swing(front, right, 0.1), 1e-9)
        assertEquals(-90.0, swing(right, front, 0.1), 1e-9)
        val back = Vec(0.01, 0.0, -1.0)
        assertTrue(abs(swing(back, Vec(-0.01, 0.0, -1.0), 0.1)) < 2)
        assertEquals(0.0, swing(front, Vec(0.0, 0.0, -0.01), 0.1))
        assertEquals(165.0, nearestRest(160.0))
    }

    @Test
    fun `a garden is celebrated once until it is put back`() {
        val all = Celebrations()
        assertFalse(all.due(0, solved = false, untouched = true))
        assertTrue(all.due(0, solved = true, untouched = false))
        assertFalse(all.due(0, solved = false, untouched = false))
        assertFalse(all.due(0, solved = true, untouched = false))
        assertFalse(all.due(0, solved = false, untouched = true))
        assertTrue(all.due(0, solved = true, untouched = false))
        assertFalse(all.due(1, solved = true, untouched = false), "opened as solved")
    }
}
