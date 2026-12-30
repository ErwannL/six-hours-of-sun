package sixhours

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** How one garden on the table makes room for the next. */
class GardenChangeTest {
    private val change = GardenChange()

    private fun GardenChange.until(done: GardenChange.() -> Boolean): Double {
        var time = 0.0
        while (!done() && time < 60) {
            tick(FRAME)
            time += FRAME
        }
        return time
    }

    @Test
    fun `the old garden goes in the first frame after the press, and is gone soon`() {
        assertTrue(change.stands)
        change.leave()
        assertFalse(change.stands || change.comes)
        change.tick(FRAME)
        assertTrue(change.left < 1)
        assertEquals(SINKS, change.until { gone }, 0.03)
        assertEquals(0.0, change.left)
        // The next one may take its time, and nothing comes back meanwhile.
        repeat(600) { change.tick(FRAME) }
        assertTrue(change.gone && !change.comes)
    }

    @Test
    fun `the next one comes up from nothing`() {
        change.leave()
        change.until { gone }
        change.swap()
        assertTrue(change.comes && !change.stands)
        assertEquals(1.0, change.left)
        assertEquals(RISES, change.until { stands }, 0.03)
    }

    @Test
    fun `many presses are one change`() {
        repeat(5) {
            change.leave()
            repeat(4) { change.tick(FRAME) }
        }
        assertTrue(change.gone)
        change.swap()
        // And once more while that one rises.
        repeat(10) { change.tick(FRAME) }
        change.leave()
        assertFalse(change.comes)
        assertEquals(SINKS, change.until { gone }, 0.03)
        change.swap()
        change.until { stands }
        assertEquals(1.0, change.left)
    }

    @Test
    fun `whoever wants the old one after all has it back`() {
        change.leave()
        repeat(6) { change.tick(FRAME) }
        val left = change.left
        change.stay()
        assertEquals(left, change.left)
        assertFalse(change.comes)
        assertTrue(change.until { stands } < SINKS)
        assertEquals(1.0, change.left)
    }

    @Test
    fun `no page tells of another garden than the one that is there`() {
        assertTrue(pageTurned(there = -1, asked = 3))
        assertTrue(pageTurned(there = 3, asked = 3))
        assertFalse(pageTurned(there = 3, asked = 4))
        // A garden that does not come at all does not take the page along.
        assertTrue(pageTurned(there = 3, asked = 4, waited = LONGEST_BLANK))
    }

    private companion object {
        const val FRAME = 1 / 60.0
    }
}
