package sixhours

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class FirstMorningTest {
    private val sun = Sun(43.1, 105)

    /** Every hour that is seen, a frame each, if the garden stands after so many seconds. */
    private fun film(stands: Double) =
        buildList {
            val morning = FirstMorning(sun, 12.0)
            while (!morning.over) {
                add(morning.hour)
                morning.tick(1 / 60.0, stands = size / 60.0 >= stands)
            }
            add(morning.hour)
        }

    @Test
    fun `it climbs for as long as the garden needs, and hurries once that stands`() {
        assertEquals(5.0, film(stands = 60.0).size / 60.0, 0.1)
        for (stands in listOf(0.5, 1.5, 3.0)) assertTrue(film(stands).size / 60.0 - stands < 2.3, "$stands")
    }

    @Test
    fun `it only ever climbs, without a leap`() {
        for (stands in listOf(0.0, 2.0, 4.0, 60.0)) {
            val hours = film(stands)
            assertEquals(sun.sunrise, hours.first(), 1e-9)
            assertEquals(12.0, hours.last(), 1e-9)
            for ((a, b) in hours zip hours.drop(1)) assertTrue(b >= a && b - a < 0.12, "$a to $b")
            val steps = (hours zip hours.drop(1)).map { (a, b) -> b - a }
            for ((a, b) in steps zip steps.drop(1)) assertTrue(abs(a - b) < 0.01)
        }
    }
}
