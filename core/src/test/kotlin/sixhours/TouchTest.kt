package sixhours

import kotlin.math.sqrt
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TouchTest {
    /** A second of a hand that is held still at 90 frames, never more than [noise] metres from its place. */
    private fun trembling(noise: Double, random: Random): List<Vec> {
        val places = List(90) { Vec(random.nextDouble(-1.0, 1.0), random.nextDouble(-1.0, 1.0), random.nextDouble(-1.0, 1.0)).unit() * noise }
        return places.zipWithNext { a, b -> b - a }
    }

    @Test
    fun `a hand that trembles for a second still taps`() {
        for (trembles in listOf(0.006, 0.009)) for (seed in 0..50) for (noise in listOf(0.001, 0.002)) {
            val steps = trembling(noise, Random(seed))
            // What made it a drag before: the way it makes is long.
            assertTrue(steps.sumOf { sqrt(it dot it) } > 0.03)
            val hand = TapOrDrag(trembles)
            steps.forEach(hand::add)
            assertFalse(hand.isDrag, "$noise, $seed: ${hand.farthest}")
        }
    }

    @Test
    fun `a centimetre is a drag, in one step or in many, also with a tremble`() {
        for (trembles in listOf(0.006, 0.009)) {
            assertTrue(TapOrDrag(trembles).apply { add(Vec(0.0, 0.01, 0.0)) }.isDrag)
            val hand = TapOrDrag(trembles)
            trembling(0.001, Random(1)).forEach { hand.add(it + Vec(0.012 / 89, 0.0, 0.0)) }
            assertTrue(hand.isDrag)
        }
    }

    @Test
    fun `a drag that comes back stays one until the next begins`() {
        val hand = TapOrDrag(0.006)
        repeat(10) { hand.add(Vec(0.002, 0.0, 0.0)) }
        repeat(10) { hand.add(Vec(-0.002, 0.0, 0.0)) }
        assertTrue(hand.isDrag)
        assertEquals(0.02, hand.farthest, 1e-9)
        hand.begin()
        assertFalse(hand.isDrag)
        assertEquals(0.0, hand.farthest)
    }

    @Test
    fun `what is far away trembles more, and what is near no less`() {
        // Three metres away it sweeps 3.3 times as far as the hand.
        assertFalse(TapOrDrag(0.009).apply { add(Vec(0.025, 0.0, 0.0), 3 / 0.9) }.isDrag)
        assertTrue(TapOrDrag(0.009).apply { add(Vec(0.035, 0.0, 0.0), 3 / 0.9) }.isDrag)
        assertFalse(TapOrDrag(0.009).apply { add(Vec(0.008, 0.0, 0.0), 0.5) }.isDrag)
    }
}
