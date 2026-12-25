package sixhours

import kotlin.math.abs
import kotlin.math.max
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AroundTest {
    private fun check(garden: Garden, level: Level, name: String): List<PropAt> {
        val spot = garden.standingSpot(level.place.latitude)
        val sun = Sun(level.place.latitude, level.seasons[0].dayOfYear)
        val props = garden.propsAround(spot, sun)
        for (at in props) {
            assertTrue(max(abs(at.x) - at.halfX, abs(at.z) - at.halfZ) >= PLOT / 2, "$name: $at stands in the plot")
            assertTrue(at.distance(spot.x, spot.z) > 1, "$name: $at is at the player's feet")
            for (bed in garden.beds) for (point in bed.bedPoints()) {
                assertTrue(sun.moments().none { at.hides(point, it.second) }, "$name: $at shades the ${bed.id}")
            }
        }
        props.forEachIndexed { i, a -> props.drop(i + 1).forEach { b -> assertTrue(!a.overlaps(b, 0.1), "$name: $a in $b") } }
        garden.eveningWalk(spot, props)?.let { (from, to) ->
            assertTrue((from - to).let { it dot it } >= 1)
            for (part in 0..20) {
                val at = from + (to - from) * (part / 20.0)
                assertTrue(max(abs(at.x), abs(at.z)) > PLOT / 2 && props.none { it.distance(at.x, at.z) < 0.1 }, "$name: the hedgehog is at $at")
            }
        }
        return props
    }

    @Test
    fun `props stay outside the plot and never shade a bed`() {
        LEVELS.forEach { level ->
            val props = check(level.garden, level, level.title)
            assertTrue(props.any { it.prop == Prop.BENCH }, "${level.title}: nowhere to sit")
            assertTrue(props.size >= 4, "${level.title}: $props")
            val random = Random(3)
            repeat(15) { n ->
                var garden = level.garden
                garden.things.filter { it.movable }.forEach {
                    garden = garden.move(it.id, random.nextDouble(-5.0, 5.0), random.nextDouble(-5.0, 5.0))
                }
                check(garden, level, "${level.title}, garden $n")
            }
        }
    }

    @Test
    fun `the near corner is the one in front of the player`() {
        for (turn in 0 until 360 step 15) {
            val corner = NearCorner.of(turn.toDouble())
            val stand = Stand(0.0, turn.toDouble())
            val near = stand.toRoom(Vec(corner.x * 5.0, 0.0, corner.z * 5.0)).z
            listOf(-1, 1).forEach { x -> listOf(-1, 1).forEach { z -> assertTrue(stand.toRoom(Vec(x * 5.0, 0.0, z * 5.0)).z <= near + 1e-9) } }
            assertTrue(stand.toRoom(corner.best(0.0, 5.0)).z >= stand.toRoom(corner.other(0.0, 5.0)).z - 1e-9)
        }
    }

    @Test
    fun `what looks south turns to where it goes`() {
        assertEquals(0.0, facing(0.0, 1.0), 1e-9)
        assertEquals(90.0, facing(1.0, 0.0), 1e-9)
        assertEquals(-90.0, facing(-1.0, 0.0), 1e-9)
    }
}
