package sixhours

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.sqrt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class FlightTest {
    private class Case(val name: String, val garden: Garden, val land: Land, val eye: Vec, val ahead: Vec) {
        val flight = Flight(land, garden, eye, ahead)

        fun moments(step: Double = 0.05) = (0..(flight.lasts / step).toInt()).map { it * step }
    }

    /** Every garden, from where the player arrives, with a look to all four sides, and every land. */
    private val cases =
        LEVELS.flatMap { level ->
            val spot = level.arrival(level.garden, Sun(level.place.latitude, level.seasons[0].dayOfYear))
            val eye = Vec(spot.x, EYE_HEIGHT, spot.z)
            listOf(Vec(spot.lookX, 0.0, spot.lookZ), Vec(-spot.lookX, 0.0, -spot.lookZ), Vec(-spot.lookZ, 0.0, spot.lookX), Vec(spot.lookZ, 0.0, -spot.lookX)).mapIndexed { i, ahead ->
                Case("${level.title}, look $i", level.garden, level.place.land, eye, ahead)
            }
        }

    private fun Vec.far() = sqrt(this dot this)

    @Test
    fun `nobody touches the player, the ground or a wall`() {
        for (c in cases) for (i in 0 until c.flight.count) for (t in c.moments()) {
            val at = c.flight.at(i, t).at
            assertTrue((at - c.eye).far() >= ARMS_LENGTH, "${c.name}: bird $i at $t s is ${(at - c.eye).far()} m from the eyes")
            assertTrue(at.y >= 0.25, "${c.name}: bird $i at $t s is ${at.y} m high")
            for (it in c.garden.things) {
                if (it.kind == Kind.BED || it.kind == Kind.TREE) continue
                assertTrue(it.distance(at.x, at.z) > 0 || at.y > it.kind.height, "${c.name}: bird $i at $t s is in the ${it.kind}")
            }
        }
    }

    @Test
    fun `they come from nowhere and leave nothing behind`() {
        for (c in cases) for (i in 0 until c.flight.count) {
            assertEquals(0.0, c.flight.at(i, 0.0).size)
            assertEquals(0.0, c.flight.at(i, c.flight.lasts).size)
            assertEquals(1.0, c.flight.at(i, c.flight.lasts / 2).size)
        }
    }

    @Test
    fun `nobody jumps, and nobody flies faster than such a bird can`() {
        for (c in cases) for (i in 0 until c.flight.count) {
            val fastest = c.moments().zipWithNext().maxOf { (a, b) -> (c.flight.at(i, b).at - c.flight.at(i, a).at).far() / (b - a) }
            assertTrue(fastest < 38, "${c.name}: bird $i flies $fastest m/s")
        }
    }

    @Test
    fun `they come into view of somebody who only looks where it is open`() {
        for (c in cases) {
            // Seen: within 40 degrees of some way that is at most 90 degrees from the look, not hidden, and near enough.
            val seen = c.moments().count { t ->
                (0 until c.flight.count).any { i ->
                    val to = c.flight.at(i, t).at - c.eye
                    val flat = hypot(to.x, to.z)
                    val ray = to.unit()
                    flat < 32 && (to.x * c.ahead.x + to.z * c.ahead.z) / flat > -0.2 && c.garden.things.none { it.shades(c.eye, ray) && it.distance(c.eye.x, c.eye.z) < flat }
                }
            } * 0.05
            assertTrue(seen > 5, "${c.name}: seen for $seen s only")
        }
    }

    @Test
    fun `a bird looks where it flies, and leans into its turns`() {
        val c = cases.first { it.land == Land.TROMSO }
        for (t in listOf(15.0, 20.0, 25.0)) {
            val a = c.flight.at(0, t)
            val way = c.flight.at(0, t + 0.05).at - a.at
            assertTrue(abs((facing(way.x, way.z) - a.turn + 540).mod(360.0) - 180) < 5)
            // It wheels to one side all the time.
            assertTrue(abs(a.bank) > 8, "bank ${a.bank}")
            assertEquals(c.flight.at(0, 20.0).bank > 0, a.bank > 0)
        }
    }

    @Test
    fun `the hummingbird looks the player in the face`() {
        val all = cases.filter { it.land == Land.QUITO }
        assertTrue(all.isNotEmpty())
        for (c in all) {
            val long = c.moments().count { t ->
                val it = c.flight.at(0, t)
                val to = c.eye - it.at
                to.far() < 1.4 && abs((facing(to.x, to.z) - it.turn + 540).mod(360.0) - 180) < 12
            } * 0.05
            assertTrue(long > 1.5, "${c.name}: only $long s")
        }
    }

    @Test
    fun `somebody comes when the player stands still for a while, by day, and not all the time`() {
        fun visits(seconds: Int, moved: Double, light: Boolean) = Quiet().let { q -> (0 until seconds * 50).filter { q.tick(0.02, moved, light) }.map { it * 0.02 } }
        val still = visits(200, 0.001, true)
        assertEquals(3, still.size)
        assertTrue(still[0] in 5.9..6.1)
        assertTrue(still[1] - still[0] >= 74.9)
        assertEquals(0, visits(200, 0.02, true).size)
        assertEquals(0, visits(200, 0.001, false).size)
        assertFalse(Quiet().tick(0.02, 0.0, true))
    }
}
