package sixhours

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.test.Test
import kotlin.test.assertTrue

class AskingPlaceTest {
    /** Whoever looks down at their shadow in a garden gets the question before them, wherever they have turned to. */
    @Test
    fun `a question stands upright before the player and hides neither a bed, nor a sign, nor the strip`() {
        var none = 0
        var all = 0
        for (level in LEVELS) {
            val spot = level.arrival(level.garden, Sun(level.place.latitude, level.seasons[0].dayOfYear))
            val control = level.garden.controlLook(spot)
            val signs = level.garden.signPlaces(spot, control).values
            for (turn in -180 until 180 step 15) {
                val eyes = Head(Vec(0.0, EYE_HEIGHT, 0.0), turn.toDouble(), -45.0)
                all++
                val at = level.garden.askingPlace(spot, eyes, signs, controlAt(control)) { true }
                if (at == null) {
                    none++
                    continue
                }
                val look = eyes.lookAt(at)
                assertTrue(abs(Math.toDegrees(look.side)) < 49 && Math.toDegrees(look.up) in -7.0..3.0, "$look")
                assertTrue(hypot(at.x, at.z) in 0.85..1.0)
                // No other corner of it, or of a bed, lies over the other.
                val half = QUESTION_HALF_WIDE / QUESTION_AWAY
                val low = look.up - QUESTION_HALF_HIGH / QUESTION_AWAY
                for (bed in level.garden.beds) {
                    val foot = eyes.lookAt(spot.around(Vec(bed.x, 0.0, bed.z)))
                    assertTrue(abs(foot.side - look.side) > half || foot.up < low, "${level.title}, $turn: over the ${bed.id}")
                }
                val strip = eyes.lookAt(controlAt(control))
                assertTrue(abs(strip.side - look.side) > half || strip.up < low - 0.1, "${level.title}, $turn: over the strip")
            }
        }
        // Then it waits for another look.
        assertTrue(none < all / 20, "$none of $all")
    }
}
