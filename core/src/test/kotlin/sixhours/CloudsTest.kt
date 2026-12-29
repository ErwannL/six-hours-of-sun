package sixhours

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CloudsTest {
    @Test
    fun `every garden opens on another part of the clouds`() {
        val seen = LEVELS.map { level ->
            val spot = level.arrival(level.garden, Sun(level.place.latitude, level.seasons[0].dayOfYear))
            val clouds = cloudsOver(level.garden, level.place, spot)
            assertTrue(clouds.high in 0.7..1.0 && clouds.bright in 0.7..1.0)
            // The same wherever things were moved.
            val moved = level.garden.things.filter { it.movable }.fold(level.garden) { garden, it -> garden.move(it.id, it.x + 0.5, it.z) }
            assertEquals(clouds.high, cloudsOver(moved, level.place, spot).high)
            (clouds.turn + spot.turn).mod(360.0)
        }
        for (i in seen.indices) for (j in 0 until i) assertTrue(abs((seen[i] - seen[j] + 540).mod(360.0) - 180) > 20, "gardens ${j + 1} and ${i + 1}: $seen")
    }
}
