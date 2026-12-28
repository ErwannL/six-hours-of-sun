package sixhours

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SteadyTest {
    /** Seconds until the next step, with [rate] frames a second, or null if none comes in [most]. */
    private fun Steady.next(rate: Double, most: Double = 60.0, calm: (Double) -> Boolean = { true }): Double? {
        var time = 0.0
        while (time < most) {
            time += 1 / rate
            if (tick(1 / rate, calm(time))) return time
        }
        return null
    }

    @Test
    fun `a garden that is fast enough keeps everything`() {
        for (rate in listOf(57.5, 59.9, 60.0, 72.0, 90.0)) {
            val steady = Steady()
            assertEquals(null, steady.next(rate, 600.0), "$rate")
            assertEquals(0, steady.step)
        }
    }

    @Test
    fun `a slow one is spared twice, one step after the other and never more`() {
        val steady = Steady()
        val first = steady.next(45.0)!!
        assertTrue(first in AFTER_STIR + LOOKS_FOR..AFTER_STIR + LOOKS_FOR + 0.1, "$first")
        val second = steady.next(45.0)!!
        assertTrue(second in AFTER_STIR + LOOKS_FOR..AFTER_STIR + LOOKS_FOR + 0.1, "$second")
        assertEquals(null, steady.next(20.0, 300.0))
        assertEquals(MOST_SPARED, steady.step)
    }

    @Test
    fun `when the first step was nearly enough the second does not come, and nothing comes back`() {
        val steady = Steady()
        assertTrue(steady.next(50.0) != null)
        assertEquals(null, steady.next(54.0, 300.0))
        assertEquals(null, steady.next(90.0, 300.0))
        assertEquals(1, steady.step)
    }

    @Test
    fun `nothing is decided while something happens, nor right after it`() {
        assertEquals(null, Steady().next(20.0, 300.0) { false })
        // Somebody who takes a thing in hand every six seconds.
        assertEquals(null, Steady().next(20.0, 300.0) { it % 6 > 0.1 })
        // Slow while the garden arrives, and fast from then on.
        val steady = Steady()
        assertEquals(null, steady.next(15.0, 12.0) { false })
        assertEquals(null, steady.next(72.0, 60.0))
    }

    @Test
    fun `one long frame is no slow garden`() {
        val steady = Steady()
        repeat(72 * 60) { assertFalse(steady.tick(if (it % 200 == 0) 0.1 else 1 / 72.0, true)) }
    }

    @Test
    fun `the next visit begins where the last one ended`() {
        val steady = Steady(1)
        assertTrue(steady.next(40.0) != null)
        assertEquals(2, steady.step)
        assertEquals(null, Steady(2).next(20.0))
    }

    @Test
    fun `what the headset is told of the wind is never seen to lag behind it`() {
        for (land in Land.entries) for (most in listOf(GRASS_LEANS, GRASS_LEANS * 0.7, FLOWERS_LEAN, CROPS_LEAN, 1.2, CROWN_LEANS)) {
            val wind = Wind.of(land)
            val hair = Hair(if (most == CROWN_LEANS) CROWN_BY_A_HAIR else LEANS_BY_A_HAIR)
            var told = 0.0
            var count = 0
            val frames = 50 * 60
            repeat(frames) {
                val now = wind.lean(1.0, it / 50.0, most)
                if (hair.moves(now)) told = now.also { count++ }
                assertTrue(abs(now - told) < LEANS_BY_A_HAIR)
            }
            println("$land, leans by $most: told ${count * 100 / frames} % of the time")
        }
    }

    @Test
    fun `while the air stands still nothing is told at all`() {
        val hair = Hair(LEANS_BY_A_HAIR)
        assertEquals(1, (0 until 180).count { hair.moves(0.0) })
        hair.forget()
        assertTrue(hair.moves(0.0))
    }

    @Test
    fun `nobody sees that the sky waits for the sun to go on a little`() {
        var painted = 0
        var steps = 0
        for (level in LEVELS) {
            val sun = Sun(level.place.latitude, level.seasons[0].dayOfYear)
            if (sun.dayLength <= 0) continue
            // The day goes by in 24 seconds: InsideGarden.kt.
            val frames = 24 * 60
            var last = sun.direction(sun.sunrise)
            for (i in 1..frames) {
                val now = sun.direction(sun.sunrise + sun.dayLength * i / frames)
                steps++
                if (sameAir(last, now)) {
                    if (i % 40 == 0) for (up in 0..10) for (around in 0 until 24) {
                        val a = Math.toRadians(around * 15.0)
                        val h = Math.toRadians(up * 9.0)
                        val look = Vec(kotlin.math.sin(a) * kotlin.math.cos(h), kotlin.math.sin(h), -kotlin.math.cos(a) * kotlin.math.cos(h))
                        val (was, isNow) = skyColour(look, last) to skyColour(look, now)
                        for (c in 0..2) assertTrue(abs(was[c] - isNow[c]) * 255 < 4, "${level.title}: ${(was[c] - isNow[c]) * 255}")
                    }
                    continue
                }
                last = now
                painted++
            }
        }
        println("a day that goes by paints the sky $painted times in $steps frames")
        assertTrue(painted < steps * 0.7, "$painted of $steps")
    }
}
