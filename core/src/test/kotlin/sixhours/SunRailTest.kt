package sixhours

import kotlin.math.abs
import kotlin.math.sqrt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SunRailTest {
    private val suns = listOf(-80.0, -37.8, 0.0, 43.1, 55.9, 69.6, 80.0).flatMap { lat -> listOf(91, 172, 264, 355).map { Sun(lat, it) } }

    private fun Vec.long() = sqrt(this dot this)

    @Test
    fun `the sun runs in the middle of the rail`() {
        for (sun in suns) {
            if (sun.dayLength == 0.0) continue
            val rail = sunRail(sun)
            for (i in 0..200) {
                val at = sun.direction(sun.sunrise + sun.dayLength * i / 200) * SUN_PATH
                // The brass is around it: its nearest corners are a few millimetres away, on all sides.
                val near = rail.points.map { it - at }.filter { it.long() < 0.02 }
                assertTrue(near.isNotEmpty(), "no rail at ${sun.latitude} on day ${sun.dayOfYear}")
            }
        }
    }

    @Test
    fun `nothing of it leaves the path but its arms, and they end on the box`() {
        for (sun in suns) for (at in sunRail(sun).points) {
            val off = abs(at.long() - SUN_PATH)
            // At 45 degrees the rail comes down on the lawn itself, a hand from its corner.
            val outside = maxOf(abs(at.x), abs(at.z)) > PLOT / 2 * METRE_ON_TABLE - 0.03
            assertTrue(off <= RAIL_REACH || outside && at.y < 0.1, "$off at $at, ${sun.latitude} on day ${sun.dayOfYear}")
        }
    }

    @Test
    fun `it is never cut, however the table is turned`() {
        for (sun in suns) {
            val points = sunRail(sun).points
            for (turn in 0 until 360 step 15) {
                val stand = Stand(TIPPED, turn.toDouble())
                assertTrue(points.all { roomAround(EASEL_AT + stand.toRoom(it)) > 0 }, "${sun.latitude} on day ${sun.dayOfYear}, turned $turn")
            }
        }
    }

    @Test
    fun `it is cheap, and all of its faces look out`() {
        for (sun in suns) {
            val rail = sunRail(sun)
            assertTrue(rail.triangles.size / 3 < 4500, "${rail.triangles.size / 3} triangles")
            assertEquals(rail.points.size, rail.normals.size)
            assertTrue(rail.normals.all { abs(it.long() - 1) < 1e-6 })
            for (t in rail.triangles.chunked(3)) {
                val (a, b, c) = t.map { rail.points[it] }
                val u = b - a
                val v = c - a
                val face = Vec(u.y * v.z - u.z * v.y, u.z * v.x - u.x * v.z, u.x * v.y - u.y * v.x)
                assertTrue(face dot rail.normals[t[0]] > -1e-12, "a face looks in at $a")
            }
        }
    }

    @Test
    fun `there is a mark for each hour of the day, and no rail without a day`() {
        assertTrue(sunRail(Sun(80.0, 355)).points.isEmpty())
        val rail = sunRail(Sun(43.1, 91))
        for (hour in 6..18) {
            val outer = Sun(43.1, 91).direction(hour.toDouble()) * SUN_PATH
            assertTrue(rail.points.any { (it - outer).long() in SCALE_OUT * 0.6..NOON }, "no mark at $hour")
        }
    }

    private companion object {
        const val NOON = 0.03
    }
}
