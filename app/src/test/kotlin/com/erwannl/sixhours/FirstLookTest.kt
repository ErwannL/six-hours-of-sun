package com.erwannl.sixhours

import kotlin.test.Test
import kotlin.test.assertTrue
import sixhours.LEVELS

/** What the lawn on the table and the walls of a house wear. Their pictures are looked at in TurfTest, in core. */
class FirstLookTest {
    @Test
    fun `the lawn on the table is darkest at the foot of the house, and keeps its colours in the open`() {
        val garden = LEVELS[0].garden
        val ground = garden.tableGround(128)
        fun at(x: Double, z: Double) = ground[((z / 10 + 0.5) * 128).toInt() * 128 + ((x / 10 + 0.5) * 128).toInt()]
        // The north wall of the house stands at 1.0.
        assertTrue(at(-1.0, 0.95) < 0.65f, "${at(-1.0, 0.95)}")
        assertTrue(at(-1.0, 0.0) > 0.9f, "${at(-1.0, 0.0)}")
        assertTrue(ground.all { it in 0.15f..1.07f })
    }

    @Test
    fun `every house has a skin for its shade, on the table too`() {
        for (house in HOUSES) for (file in listOf(house, "table/$house")) {
            val skin = ModelFile(file).parts.single { it.name == WALL_SHADE }
            assertTrue(skin.triangles in 20..200, "$file: ${skin.triangles}")
        }
    }
}
