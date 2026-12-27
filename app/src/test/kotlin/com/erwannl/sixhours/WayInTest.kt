package com.erwannl.sixhours

import java.util.concurrent.CountDownLatch
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield
import sixhours.LEVELS

/** What happens between the press on "Step into the garden" and the first look at true size. */
class WayInTest {
    @Test
    fun `the table answers the press in its first frame`() {
        assertTrue(bloom(0f) > 0.25f)
        assertEquals(WAY_IN, bloom(0.3f), 1e-6f)
        assertEquals(WAY_IN, bloom(20f), 1e-6f)
        val steps = (0..30).map { bloom(it / 60f) }
        assertTrue(steps.zipWithNext().all { (a, b) -> b - a in 0f..0.05f })
    }

    @Test
    fun `whoever presses at once only waits for the country`() {
        for ((i, level) in LEVELS.withIndex()) {
            val all = level.garden.things.atFullSize(level.place) + MEADOW
            // The things come from the table, where they stand already.
            val now = listOf(level.place.country, MEADOW)
            assertEquals(level.place.country, all.first())
            val (before, after) = listOf(all, now).map { names -> names.sumOf { ModelFile(it).pictureBytes } }
            val things = level.garden.things.flatMap { modelsOf(it, level.place) }.distinct()
            println("garden ${i + 1}: ${all.size} models with ${before / 1_000_000} MB of pictures before, now ${now.size} with ${after / 1_000_000} MB")
            for (name in things) ModelFile("table/$name")
            assertTrue(after * 3 < before, "${level.title}: $after of $before")
        }
    }

    /** Leaves while something is being made, and tells whether whoever asked for it got it. */
    private fun leaveWhile(make: suspend (suspend () -> String) -> String): Boolean = runBlocking {
        var got = false
        val begun = CountDownLatch(1)
        val left = CountDownLatch(1)
        val job = launch {
            make {
                begun.countDown()
                left.await()
                "a picture"
            }
            got = true
        }
        yield()
        withContext(Dispatchers.IO) { begun.await() }
        job.cancel()
        left.countDown()
        job.join()
        got
    }

    @Test
    fun `what was made for somebody who has left is not lost`() {
        assertTrue(leaveWhile { make -> notLost { make() } })
        // The shorter way looks the same, and lost a picture of 16 MB each time.
        assertTrue(!leaveWhile { make -> withContext(Dispatchers.Default + NonCancellable) { make() } })
    }
}
