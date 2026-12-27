package sixhours

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class LetterFoldTest {
    private val way = (0..200).map { letterAt(it / 200.0) }

    /** The four outer corners of both halves, and the two ends of the fold. */
    private fun corners(pose: LetterPose) =
        listOf(-1.0, 1.0).flatMap { side -> listOf(pose.edge(pose.front, side), pose.edge(pose.back, side)).let { ends -> ends + (ends[0] + ends[1]) * 0.5 } }

    @Test
    fun `it is folded at first and lies flat in the end`() {
        way.first().let { assertTrue(it.front < 0 && it.back > 0 && it.back < 45 && it.ink == 0.0) }
        way.last().let { assertEquals(listOf(0.0, 180.0, 1.0, 1.0), listOf(it.front, it.back, it.size, it.ink)) }
        assertTrue(way.zipWithNext().all { (a, b) -> b.back >= a.back && b.size >= a.size && b.back - a.back < 3 })
        // Nothing is written on paper that still moves much.
        assertTrue(way.all { it.ink == 0.0 || it.back > 150 })
    }

    @Test
    fun `it is never cut by the volume`() {
        for (pose in way) for (corner in corners(pose)) assertTrue(roomAround(corner) > 0.005, "$pose: $corner")
    }

    @Test
    fun `it never comes between the player and the garden or its sun, however the table is turned`() {
        for (eye in EYES + EYE) {
            fun side(at: Vec) = (at - EASEL_AT - eye).let { atan2(it.x, -it.z) }
            val letter = way.minOf { pose -> corners(pose).minOf(::side) }
            for (turn in 0 until 360 step 5) {
                val stand = Stand(TIPPED, turn.toDouble())
                val tray = listOf(-1, 1).flatMap { x -> listOf(-1, 1).map { z -> EASEL_AT + stand.toRoom(Vec(x * PLOT / 2, 0.0, z * PLOT / 2) * METRE_ON_TABLE) } }
                for (corner in tray) assertTrue(side(corner) < letter, "turned by $turn: $corner")
            }
        }
        // The sun of the evening, with the light of its ball.
        val sun = EASEL_AT.x + SUN_PATH + SUN_RADIUS
        assertTrue(way.minOf { pose -> corners(pose).minOf { it.x } } > sun)
    }

    @Test
    fun `it lies open upright before the player, and wide enough for large writing`() {
        val open = way.last()
        val low = open.edge(open.front, 0.0)
        val high = open.edge(open.back, 0.0)
        assertTrue(high.y - low.y > 0.5 && abs(high.x - low.x) < 0.05)
    }
}
