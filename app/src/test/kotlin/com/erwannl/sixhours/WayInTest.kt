package com.erwannl.sixhours

import java.util.concurrent.CountDownLatch
import kotlin.math.abs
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
        val steps = (0..30).map { bloom(it / 60f) }
        assertTrue(steps.zipWithNext().all { (a, b) -> b - a in 0f..0.05f })
    }

    @Test
    fun `the light of a table that waits longer never stands still, and never leaps`() {
        val steps = (0..20 * 60).map { bloom(it / 60f) }
        assertTrue(steps.all { it in 0.3f..WAY_IN + 1e-6f })
        assertTrue(steps.drop(20).zipWithNext().all { (a, b) -> abs(b - a) < 0.02f })
        for (second in 1..19) assertTrue(steps.subList(second * 60, second * 60 + 60).distinct().size > 3, "second $second")
        // Not in every frame either.
        assertTrue(steps.zipWithNext().count { (a, b) -> a != b } < steps.size / 2)
    }

    @Test
    fun `the land that the headset gets to know before it grows is hidden in the soil`() {
        for (place in LEVELS.map { it.place }.distinct()) for (file in listOf(MEADOW, place.country, place.border)) {
            for (part in ModelFile(file).parts.filter { file == place.border || it.name in COUNTRY }) {
                val corners = ModelFile(file).corners(part.name)
                assertTrue(corners.maxOf { (x, _, z) -> maxOf(abs(x), abs(z)) } * IN_SOIL < EDGING, "$file ${part.name} is too wide")
                assertTrue(corners.maxOf { (_, y, _) -> abs(y) } * IN_SOIL < SOIL_DEEP / 2, "$file ${part.name} is too high")
            }
        }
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
