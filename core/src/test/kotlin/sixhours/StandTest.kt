package sixhours

import kotlin.math.asin
import kotlin.math.sqrt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class StandTest {
    private fun near(a: Vec, b: Vec) = assertTrue((a - b).let { it dot it } < 1e-18, "$a is not $b")

    @Test
    fun `a hand movement and what it does to the garden look the same`() {
        for (turn in listOf(150.0, 240.0, -30.0, 60.0)) {
            val stand = Stand(32.0, turn)
            for (v in listOf(Vec(1.0, 0.0, 0.0), Vec(0.0, 1.0, 0.0), Vec(0.3, -0.2, 0.9))) {
                near(stand.toRoom(stand.toGarden(v)), v)
                near(stand.toGarden(stand.toRoom(v)), v)
            }
        }
    }

    @Test
    fun `half a turn sends east to the left`() = near(Stand(32.0, 180.0).toRoom(Vec(1.0, 0.0, 0.0)), Vec(-1.0, 0.0, 0.0))

    @Test
    fun `tipping shows the top of the garden to the player`() =
        assertTrue(Stand(32.0, 0.0).toRoom(Vec(0.0, 1.0, 0.0)).z > 0)
}
