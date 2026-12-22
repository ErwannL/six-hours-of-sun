package sixhours

import kotlin.math.asin
import kotlin.math.sqrt
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class StandTest {
    private fun near(a: Vec, b: Vec) = assertTrue((a - b).let { it dot it } < 1e-18, "$a is not $b")

    @Test
    fun `a hand movement and what it does to the garden look the same`() {
        for (turn in listOf(150.0, 240.0, -30.0, 60.0)) {
            val stand = Stand(32.0, turn)
            for (v in listOf(Vec(1.0, 0.0, 0.0), Vec(0.0, 1.0, 0.0), Vec(0.3, -0.2, 0.9))) {
                near(stand.toRoom(stand.toGarden(v)), v)
                near(stand.toGarden(stand.toRoom(v)), v)
            }
        }
    }

    @Test
    fun `half a turn sends east to the left`() = near(Stand(32.0, 180.0).toRoom(Vec(1.0, 0.0, 0.0)), Vec(-1.0, 0.0, 0.0))

    @Test
    fun `tipping shows the top of the garden to the player`() =
        assertTrue(Stand(32.0, 0.0).toRoom(Vec(0.0, 1.0, 0.0)).z > 0)

    @Test
    fun `what the hand points at stays on the ground and under the hand`() {
        val stand = Stand(32.0, 150.0)
        val moved = stand.followPointer(Vec(0.0, 0.1, 0.0))
        assertTrue(abs(moved.y) < 1e-12)
        val inRoom = stand.toRoom(moved)
        assertTrue(inRoom.z < 0, "pointing higher should push it away")
        assertTrue(inRoom.y > 0)
    }

    @Test
    fun `every garden opens with its beds in view`() =
        LEVELS.forEach { level ->
            val stand = Stand(32.0, level.garden.bestTurn(32.0, level.place.latitude))
            level.garden.beds.forEach { bed ->
                val seen = level.garden.seen(bed, stand)
                println("${level.title}, turned ${stand.turn}: ${bed.id} $seen")
                assertTrue(seen >= 0.75, "${level.title}: ${bed.id} is hidden")
            }
            val open = openness(level.place.latitude, stand)
            println("${level.title}: path open $open")
            assertTrue(open > 0.3, "${level.title}: the sun's path is a line")
        }

    @Test
    fun `everything stays inside the volume, however the table is turned`() =
        LEVELS.forEach { level ->
            // The volume is 0.9 m high and deep. The plot's middle is 14 cm low and 6 cm back in it.
            for (thing in level.garden.things) for (turn in 0 until 360 step 15) for (sx in listOf(-1, 1)) for (sz in listOf(-1, 1)) {
                val top = Vec(thing.x + sx * thing.halfX, thing.kind.height, thing.z + sz * thing.halfZ)
                val seen = Stand(32.0, turn.toDouble()).toRoom(top) * METRE_ON_TABLE + Vec(0.0, -0.14, -0.06)
                assertTrue(abs(seen.y) < 0.44 && abs(seen.z) < 0.44, "${level.title}: ${thing.id} is cut at $turn")
            }
        }
}
