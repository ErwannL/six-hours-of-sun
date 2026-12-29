package sixhours

import kotlin.math.abs
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SmoothTest {
    @Test
    fun `one thing in each frame, and none is forgotten`() {
        val turns = InTurn(3)
        assertNull(turns.next())
        val shown = IntArray(3)
        repeat(60) {
            for (i in 0..2) turns.ask(i)
            shown[turns.next()!!]++
        }
        assertEquals(listOf(20, 20, 20), shown.toList())
        // The sun stands still now: what was asked for last comes, and then nothing.
        assertEquals(setOf(0, 1), setOf(turns.next(), turns.next()))
        assertNull(turns.next())
    }

    @Test
    fun `who is alone has every frame`() {
        val turns = InTurn(3)
        repeat(10) {
            turns.ask(1)
            assertEquals(1, turns.next())
        }
    }

    @Test
    fun `an hour on the move is written some times a second, and right in the end`() {
        val reading = ToRead(1 / 12.0)
        var written = 6.0
        var count = 0
        for (frame in 1..120) {
            val hour = 6.0 + minOf(frame, 90) / 90.0 * 12
            reading.tick(hour, written, 1 / 60.0)?.let { written = it.also { count++ } }
        }
        assertEquals(18.0, written)
        assertTrue(count in 15..19, "$count")
        assertNull(reading.tick(18.0, written, 10.0))
        // After a rest the first step shows at once.
        assertEquals(18.1, reading.tick(18.1, written, 1 / 60.0))
    }

    @Test
    fun `a volume glides unheard and arrives`() {
        var told = 1f
        var volume = 1f
        var count = 0
        var steps = 0
        for (goal in listOf(0.3f, 0.32f, 0f)) repeat(100) {
            val step = (goal - volume) * 0.12f
            if (volume != goal) steps++
            volume = if (abs(step) < 0.0005f) goal else volume + step
            if (isHeard(told, volume, goal)) told = volume.also { count++ }
            assertTrue(abs(volume - told) <= maxOf(0.003f, told * 0.04f) + 1e-6f)
        }
        assertEquals(0f, told)
        assertTrue(count < steps * 0.8, "$count of $steps")
    }

    private fun head(turn: Double) = Head(Vec(0.0, 1.6, 0.0), turn)

    @Test
    fun `a sound is loaded while the player stands still, and not while they look around`() {
        val quiet = QuietMoment()
        // Somebody turns around, 30 degrees in a second.
        for (i in 1..150) assertFalse(quiet.tick(head(i * 0.5), true, 1 / 60.0), "frame $i")
        val still = QuietMoment()
        val first = (1..200).first { still.tick(head(0.02 * sin(it / 5.0)), true, 1 / 60.0) } / 60.0
        assertTrue(first in 0.6..0.8, "$first")
        // One moment for each sound.
        assertFalse(still.tick(head(0.0), true, 1 / 60.0))
    }

    @Test
    fun `whoever never stands still has the music all the same, but not in the middle of a pull`() {
        val quiet = QuietMoment()
        val came = (1..600).first { quiet.tick(head(it * 1.0), true, 1 / 60.0) } / 60.0
        assertTrue(came in LONGEST..LONGEST + 0.1, "$came")
        repeat(1200) { assertFalse(quiet.tick(head(0.0), false, 1 / 60.0)) }
        // No system that tells where the head is.
        assertTrue((1..60).any { quiet.tick(null, true, 1 / 60.0) })
    }

    @Test
    fun `the garden never waits longer than two seconds for its land`() {
        assertTrue(landHoldsUp(landed = false, met = false, seconds = 1.9))
        assertFalse(landHoldsUp(landed = false, met = false, seconds = 2.0))
        // One that has come at the last moment is met before it is seen.
        assertTrue(landHoldsUp(landed = true, met = false, seconds = 2.3))
        assertFalse(landHoldsUp(landed = true, met = false, seconds = 2.6))
        assertFalse(landHoldsUp(landed = true, met = true, seconds = 0.0))
    }

    @Test
    fun `a pull is held against the rest before it`() {
        val count = PullCount()
        repeat(300) { assertNull(count.frame(1 / 60.0, false, 40)) }
        repeat(100) { assertNull(count.frame(if (it == 50) 0.08 else 1 / 50.0, true, 20)) }
        val (rest, pull) = assertNotNull(count.frame(1 / 60.0, false, 40))
        assertEquals(60.0, rest.rate, 0.1)
        assertEquals(40.0, rest.callsEach)
        assertEquals(1, pull.late)
        assertEquals(0.08, pull.longest)
        assertTrue(pull.rate in 48.0..50.0)
        // A tap is no pull.
        repeat(5) { count.frame(1 / 60.0, true, 0) }
        assertNull(count.frame(1 / 60.0, false, 0))
    }
}
