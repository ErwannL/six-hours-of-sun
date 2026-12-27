package sixhours

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class WindTest {
    private val winds = Land.entries.map { it to Wind.of(it) }
    private val minutes = (0 until 6000).map { it / 50.0 }

    @Test
    fun `whatever leans keeps its foot in its place and its length`() {
        for (degrees in listOf(0.0, 5.0, 26.0, 35.0)) {
            for (foot in listOf(-7.0, 0.0, 6.5)) {
                val (x, y) = Lean(degrees).of(foot, 0.0)
                assertEquals(foot, x, 1e-9)
                assertEquals(0.0, y, 1e-9)
                val (tipX, tipY) = Lean(degrees).of(foot, 0.8)
                assertEquals(0.8, hypot(tipX - foot, tipY), 1e-9)
                assertEquals(degrees, Math.toDegrees(kotlin.math.atan2(tipX - foot, tipY)), 1e-9)
            }
        }
    }

    @Test
    fun `a gust runs down the wind`() {
        for ((land, wind) in winds) {
            for (time in minutes) {
                val here = wind.strength(-4.0, time)
                assertEquals(here, wind.strength(4.0, time + 8 / Wind.GUST_SPEED), 1e-9, "$land")
            }
        }
    }

    @Test
    fun `it blows where the weather report says`() {
        val west = Wind(270.0, 1.0, 7.0)
        assertEquals(1.0, west.x, 1e-9)
        assertEquals(0.0, west.z, 1e-9)
        assertEquals(0.0, west.turn, 1e-9)
        // From the north to the south, which is +z.
        assertEquals(1.0, Wind(0.0, 1.0, 7.0).z, 1e-9)
        assertEquals(3.0, west.along(3.0, 5.0), 1e-9)
    }

    @Test
    fun `a lawn that cannot be bent is pressed down in a gust, and stands up again`() {
        for ((land, wind) in winds) {
            val all = minutes.map { pressed(wind.lean(0.0, it, GRASS_LEANS)) }
            assertTrue(all.min() in 0.6..0.9 && all.max() > 0.97 && all.max() <= 1.0, "$land: ${all.min()} to ${all.max()}")
        }
    }

    @Test
    fun `bamboo stakes hardly move`() {
        // 1.4 m tall, at their tips.
        for ((land, wind) in winds) for (time in minutes) assertTrue(abs(wind.lean(0.0, time, Crop.TOMATO.leans)) * Math.PI / 180 * 1.4 < 0.045, "$land")
    }

    @Test
    fun `there are gusts and lulls in every place, and never a storm`() {
        for ((land, wind) in winds) {
            val all = minutes.map { wind.lean(0.0, it, GRASS_LEANS) }
            assertTrue(all.max() in GRASS_LEANS * 0.45..GRASS_LEANS * 1.35, "$land: ${all.max()}")
            assertTrue(all.min() > -GRASS_LEANS * 0.12, "$land: ${all.min()}")
            // Within any ten seconds the grass moves enough to be seen.
            for (part in all.windowed(500, 250)) assertTrue(part.max() - part.min() > 4, "$land: ${part.max() - part.min()}")
        }
    }

    @Test
    fun `nothing jumps`() {
        for ((land, wind) in winds) {
            for (most in listOf(GRASS_LEANS, FLOWERS_LEAN, CROPS_LEAN, CROWN_LEANS)) {
                val steps = minutes.map { wind.lean(1.0, it, most) }.zipWithNext { a, b -> abs(a - b) }
                // A fiftieth of a second apart.
                assertTrue(steps.max() < most * 0.2, "$land, $most: ${steps.max()}")
            }
        }
    }

    @Test
    fun `no two places have the same wind`() {
        assertEquals(Land.entries.size, winds.map { (_, wind) -> wind.strength(0.0, 11.0) to wind.turn }.distinct().size)
    }
}
