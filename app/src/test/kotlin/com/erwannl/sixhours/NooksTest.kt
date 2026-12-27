package com.erwannl.sixhours

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import sixhours.LEVELS

class NooksTest {
    private val garden = LEVELS[0].garden
    private val house = garden.things.first { it.id == "house" }

    @Test
    fun `it is dark at the foot of a wall and nowhere far from one`() {
        val beside = (0..12).map { garden.nook(house.x, house.z + house.halfZ + it * 0.05) }
        assertTrue(beside[0] > 0.5, "$beside")
        assertTrue(beside.zipWithNext().all { (near, far) -> far <= near }, "$beside")
        assertEquals(0.0, garden.copy(things = listOf(house)).nook(house.x, house.z + house.halfZ + 0.6))
        assertTrue(beside.all { it in 0.0..1.0 })
    }

    /** The picture of the lawn is kept for as long as nothing moves that casts a shadow. */
    @Test
    fun `a bed that moves leaves no dark patch behind`() {
        val moved = garden.move("tomato", -1.25, -2.5)
        assertTrue(moved != garden && moved.casting == garden.casting)
        for (i in 0 until 60 * 60) {
            val (x, z) = i % 60 / 6.0 - 5 to i / 60 / 6.0 - 5
            assertEquals(garden.nook(x, z), moved.nook(x, z))
        }
    }

    @Test
    fun `patches never look like shade`() {
        val all = (0 until 100 * 100).map { patch(it % 100 * 0.12 - 6, it / 100 * 0.12 - 6) }
        assertTrue(all.all { it in -0.05..0.05 })
        assertTrue(all.max() - all.min() > 0.06)
    }
}
