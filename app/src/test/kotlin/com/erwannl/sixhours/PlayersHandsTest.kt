package com.erwannl.sixhours

import kotlin.math.abs
import kotlin.math.sqrt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import sixhours.Figure
import sixhours.HAND_POINTS
import sixhours.OwnArm
import sixhours.Vec

class PlayersHandsTest {
    @Test
    fun `the arms of the body are parts of their own, each on its side, and a piece of an arm measures one metre`() {
        val body = ModelFile(PLAYER)
        assertEquals(setOf("body", "arm_left", "arm_right"), body.parts.map { it.name }.toSet())
        assertTrue(body.corners("arm_left").all { it.first > 0.1 } && body.corners("arm_right").all { it.first < -0.1 })
        val piece = ModelFile(ARM_PIECE).corners("piece")
        assertEquals(-0.5f, piece.minOf { it.second }, 1e-4f)
        assertEquals(0.5f, piece.maxOf { it.second }, 1e-4f)
        assertEquals(1f, piece.maxOf { it.first } - piece.minOf { it.first }, 0.01f)
    }

    /** Else the shadow would jump in the moment when one takes the place of the other. */
    @Test
    fun `an arm that begins to move lies where that of the body hangs`() {
        val figure = Figure(Vec(0.0, 0.0, 0.0), 0.0, 1.0, 1.0)
        for (left in listOf(true, false)) {
            val side = if (left) 0.3 else -0.3
            val wrist = Vec(side, 1.5, 0.3)
            // A hand that is just seen for the first time.
            val seen = List(HAND_POINTS) { if (it == 0) wrist else wrist + Vec(0.03 - 0.005 * it, 0.09, 0.0) }
            val pieces = assertNotNull(OwnArm(left).tick(figure, seen, 1e-6))
            val hangs = ModelFile(PLAYER).corners(if (left) "arm_left" else "arm_right").map { (x, y, z) -> Vec(x.toDouble(), y.toDouble(), z.toDouble()) }
            fun nearest(p: Vec) = hangs.minOf { q -> (p - q).let { sqrt(it dot it) } }
            // The skin is 3 to 7 cm from the bone.
            for (it in pieces) assertTrue(nearest(it.at) < 0.11, "${it.at} is ${nearest(it.at)} m from the arm")
            val low = pieces.minOf { it.at.y - it.long / 2 }
            assertTrue(abs(low - hangs.minOf { it.y }) < 0.03, "$low")
        }
    }

    @Test
    fun `without a hand there is nothing but the body`() = assertNull(OwnArm(true).tick(Figure(Vec(0.0, 0.0, 0.0), 0.0, 1.0, 1.0), null, 0.02))
}
