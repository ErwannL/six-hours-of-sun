package sixhours

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class WayBackTest {
    private val frames = (0..100).map { it / 72.0 }

    @Test
    fun `the player never has neither the small garden nor the table, nor both of them whole`() {
        for (s in frames) {
            val garden = gardenLeft(s)
            val table = tableThere(s - TABLE_FOLLOWS)
            // One lets through what the other leaves.
            assertTrue(1 - (1 - garden) * (1 - table) > 0.6, "after $s s: $garden and $table")
            assertTrue(garden * table < 0.6, "after $s s: $garden and $table")
        }
        assertEquals(1.0, gardenLeft(0.0))
        assertEquals(0.0, gardenLeft(MELTS))
        assertEquals(1.0, tableThere(MELTS))
    }

    @Test
    fun `no table is ever seen that is much smaller than it is`() {
        assertEquals(MEETS_AT, fromMeeting(0.0))
        assertEquals(1.0, fromMeeting(1.0))
        for (waited in listOf(0.0, 0.7, 20.0)) assertTrue(toMeeting(sizeAfterWaiting(waited), 1.0) in 0.79..0.81)
    }

    @Test
    fun `the light is strongest while they change places, and nothing of it stays`() {
        assertEquals(0.0, farewell(0.0))
        assertTrue(farewell(0.3) > 0.8 && farewell(MELTS) > 0.8)
        assertEquals(0.0, farewell(MELTS + AFTERGLOW), 1e-9)
        assertEquals(0.0, welcome(0.0))
        assertEquals(0.0, welcome(WELCOMES), 1e-9)
        assertTrue(frames.zipWithNext().all { (a, b) -> kotlin.math.abs(farewell(a) - farewell(b)) < 0.1 && kotlin.math.abs(welcome(a) - welcome(b)) < 0.1 })
    }
}
