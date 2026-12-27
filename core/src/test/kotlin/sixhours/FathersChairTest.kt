package sixhours

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FathersChairTest {
    private val level = LEVELS.first { it.title == CHAIR_GARDEN }
    private val solved = Solver(level).plan(level.garden).fold(level.garden) { g, hint -> g.follow(hint) }

    @Test
    fun `it is the garden with the ferns, and has room for a chair when it is solved`() {
        assertEquals("Company for the ferns", CHAIR_GARDEN)
        assertTrue(level.solvedBy(solved))
        val stand = Stand(TIPPED, level.garden.bestTurn(TIPPED, level.place.latitude))
        val spot = solved.standingSpot(Sun(level.place.latitude, level.seasons[0].dayOfYear))
        for (eye in listOf(stand.eye * (1 / METRE_ON_TABLE), Vec(spot.x, EYE_HEIGHT, spot.z))) {
            val chair = assertNotNull(solved.chairByFerns(eye))
            val ferns = solved.beds.first { it.crop == Crop.FERN }
            assertTrue(ferns.distance(chair.x, chair.z) < 1.2)
            assertTrue(solved.things.all { it.distance(chair.x, chair.z) > 0.35 }, "$chair")
            // Whoever sits there looks at them, and nothing hides it.
            val turn = facing(ferns.x - chair.x, ferns.z - chair.z)
            assertTrue(abs(((chair.turn - turn) + 540).mod(360.0) - 180) <= 30)
            val at = Vec(chair.x, 0.5, chair.z)
            assertTrue(solved.isLit(at, (eye - at).unit()), "$chair is hidden from $eye")
        }
    }

    @Test
    fun `without ferns there is no chair`() = assertNull(LEVELS[0].garden.chairByFerns(Vec(0.0, 10.0, 10.0)))
}
