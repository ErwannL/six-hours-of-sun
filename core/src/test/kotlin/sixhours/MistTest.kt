package sixhours

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class MistTest {
    private val rise = 1.0
    private val grow = 3.6

    /** All that the player sees of the land, so many seconds after the garden began to rise. */
    private fun land(seconds: Double): List<Double> {
        val part = (seconds - rise) / grow
        val spread = if (part <= 0) firstGrass(seconds / rise) else meadowSpread(firstGrass(1.0), part)
        val comes = landComes(part)
        return MEADOW_PIECES.map { it.size(spread) } + groundHigh(comes) + plantsHigh(comes) + landLow(comes) + meadowSinks(comes)
    }

    @Test
    fun `from the first grass to the last tree something always comes up, and nothing pops up`() {
        val step = 0.05
        val times = (0..((rise + grow) / step).toInt()).map { it * step }
        val moved = times.zipWithNext { a, b -> land(a).zip(land(b)).map { (x, y) -> kotlin.math.abs(y - x) } }
        for ((i, all) in moved.withIndex()) {
            val at = times[i]
            if (at in 0.62..rise + 0.75 * grow) assertTrue(all.max() > 0.01, "still at $at")
            // No piece of it takes less than a third of a second.
            assertTrue(all.max() < 0.16, "too fast at $at: ${all.max()}")
        }
        // Before the garden stands still, all is there.
        val end = land(rise + 0.81 * grow).takeLast(4)
        assertEquals(listOf(1.0, 1.0, 0.0), end.take(3))
    }

    @Test
    fun `the meadow leaves no gap, and none of it lies above the lawn`() {
        fun covered(x: Double, z: Double) = MEADOW_PIECES.any { hypot(it.x - x, it.z - z) < PIECES_HALF[it.ring] * 0.9 }
        for (r in 5..52) for (a in 0 until 120) assertTrue(covered(r * cos(a * PI / 60), r * sin(a * PI / 60)), "$r m, $a")
        assertEquals(1.0, MEADOW_PIECES.minOf { it.size(1.0) })
        assertEquals(0.0, MEADOW_PIECES.maxOf { it.size(0.0) })
    }

    @Test
    fun `it begins at the garden, ring after ring, and its edge is never a circle`() {
        val rings = MEADOW_PIECES.groupBy { it.ring }.toSortedMap().values
        assertTrue(rings.zipWithNext().all { (a, b) -> a.minOf { it.starts } < b.minOf { it.starts } })
        assertTrue(rings.all { ring -> ring.map { it.starts }.distinct().size == ring.size })
        assertTrue(MEADOW_PIECES.maxOf { it.starts } < 0.67)
        // The inner end of a piece lies on the ring before it, or under the lawn, from the start.
        for (it in MEADOW_PIECES) {
            val far = hypot(it.x, it.z) * outFor(0.0)
            assertTrue(far < if (it.ring == 0) PLOT / 2 else PIECES_HALF[it.ring - 1] * 2.7, "ring ${it.ring}")
        }
    }

    @Test
    fun `who waits for the country sees the meadow go on, and it never jumps when the garden grows after all`() {
        assertEquals(firstGrass(1.0), meadowWaiting(0.0), 1e-9)
        val waits = (0..50).map { meadowWaiting(it / 10.0) }
        assertTrue(waits.zipWithNext().all { (a, b) -> b > a })
        assertEquals(waits.last(), meadowSpread(waits.last(), 0.0))
        assertEquals(1.0, meadowSpread(waits.last(), 0.42))
        // On the way back it goes to nothing.
        assertEquals(0.0, meadowSpread(0.0, 0.0))
    }

    @Test
    fun `the ground comes up through the meadow, and that is gone below the water before the end`() {
        assertTrue(landLow(0.0) > 0.2)
        assertTrue(meadowSinks(0.0) == 0.0 && meadowSinks(1.0) > 1.7)
        val way = (0..100).map { it / 100.0 }
        assertTrue(way.all { plantsHigh(it) <= groundHigh(it) + 1e-9 })
    }

    @Test
    fun `the mist spreads from under the garden to the horizon`() {
        assertEquals(0.0, mistReach(0.0))
        assertEquals(1.0, mistReach(1.0))
        val way = (1..100).map { mistReach(it / 100.0) }
        assertTrue(way[0] * MIST_RINGS.last() < 0.5)
        assertTrue(way.zipWithNext().all { (a, b) -> b >= a })
    }

    @Test
    fun `it is green at the feet, pale far away, and nowhere cut`() {
        for (i in 0..20) {
            val near = mistColour(0.1, i / 20.0)
            assertTrue(near.g > near.r && near.g > near.b * 1.5)
        }
        assertTrue(mistColour(1.0, 0.3).b > 0.7)
        // Nearly all of it is far: whoever sees it spread, from its rim on, sees a meadow and no sky.
        for (i in 0..20) assertTrue(mistColour(0.88, i / 20.0).let { it.g > it.b * 1.25 })
        // The same land where the picture begins and ends.
        for (far in listOf(0.2, 0.5, 0.8)) assertEquals(mistColour(far, 0.0).g, mistColour(far, 1.0).g, 1e-9)
        assertTrue(MIST_RINGS.zipWithNext().all { (a, b) -> b > a })
    }
}
