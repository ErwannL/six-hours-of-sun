package sixhours

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class BetweenTest {
    private val map = SunMap(LEVELS[0].garden, Sun(43.1, 91))

    @Test
    fun `the middle of a square has the light of that square`() {
        for ((column, row) in listOf(0 to 0, 20 to 10, 39 to 39)) {
            val u = (column + 0.5) / map.size
            val v = (row + 0.5) / map.size
            assertEquals(map.hours[row * map.size + column], map.between(u, v), 1e-9)
        }
    }

    @Test
    fun `the edges of the plot stay within what was measured`() {
        val range = map.hours.min()..map.hours.max()
        assertTrue(listOf(0.0 to 0.0, 1.0 to 1.0, 0.0 to 1.0, 0.5 to 1.0).all { (u, v) -> map.between(u, v) in range })
    }
}
