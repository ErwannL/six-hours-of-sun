package com.erwannl.sixhours

import androidx.compose.runtime.BroadcastFrameClock
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield

class PlayTheDayTest {
    /** Thirty frames a second, with a pause of an hour after two seconds if [pause]. Gives the seconds seen, and the answer. */
    private fun play(game: Game, pause: Boolean, each: (Int) -> Unit = {}): Pair<Double, Boolean> = runBlocking {
        val clock = BroadcastFrameClock()
        val job = async(clock) { playTheDay(game) }
        yield()
        var frames = 0
        while (job.isActive && frames < 3000) {
            frames++
            val away = if (pause && frames > 60) 3600_000_000_000L else 0L
            if (clock.hasAwaiters) clock.sendFrame(frames * 33_333_333L + away)
            repeat(3) { yield() }
            each(frames)
        }
        frames / 30.0 to job.await()
    }

    @Test
    fun `a pause does not end the day`() {
        val whole = play(Game(), pause = false)
        val halted = Game()
        var before = 0.0
        val (seconds, seen) = play(halted, pause = true) {
            // Nor does the sun leap when the app comes back.
            if (it > 1) assertTrue(halted.hour - before < 0.3, "from $before to ${halted.hour}")
            before = halted.hour
        }
        assertTrue(whole.second && seen)
        assertEquals(whole.first, seconds, 0.11)
        assertEquals(halted.sun.sunset, halted.hour, 1e-6)
    }

    @Test
    fun `whoever takes the sun has it`() {
        val game = Game()
        val (_, seen) = play(game, pause = false) { if (it == 40) game.showHour(12.0) }
        assertFalse(seen)
        assertEquals(12.0, game.hour, 1e-9)
    }
}
