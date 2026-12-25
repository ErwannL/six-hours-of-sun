package com.erwannl.sixhours

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import sixhours.LEVELS
import sixhours.PLOT
import sixhours.Sun
import sixhours.SunMap

class SwardTest {
    private val level = LEVELS[0]
    private val map = SunMap(level.garden, Sun(level.place.latitude, level.seasons[0].dayOfYear))
    private val sward = Sward(IntArray(64 * 64) { 0x607040 }, 64, map, level.garden)
    private val dots = 2048

    private fun green(row: IntArray, x: Int) = row[x] shr 8 and 0xFF

    @Test
    fun `grass in the sun is lighter than grass in the shade`() {
        // The spots with the most and the least sun of those that nobody treads.
        val spots = (0 until 40 * 40).map { (it % 40 + 0.5) / 40 to (it / 40 + 0.5) / 40 }.filter { (u, v) -> level.garden.wear((u - 0.5) * PLOT, (v - 0.5) * PLOT) == 0.0 }
        fun level(at: Pair<Double, Double>) = IntArray(dots).also { sward.row((at.second * dots).toInt(), it) }.let { green(it, (at.first * dots).toInt()) }
        val sunny = level(spots.maxBy { map.between(it.first, it.second) })
        val dark = level(spots.minBy { map.between(it.first, it.second) })
        assertTrue(sunny > dark * 1.2, "sunny $sunny, dark $dark")
    }

    @Test
    fun `every dot is solid`() {
        val row = IntArray(dots).also { sward.row(700, it) }
        assertTrue(row.all { it ushr 24 == 0xFF })
    }

    @Test
    fun `the grass is worn before the doors and nowhere else`() {
        val house = level.garden.things.first { it.id == "house" }
        assertTrue(level.garden.wear(house.x, house.z - house.halfZ - 0.2) > 0.4)
        assertTrue(level.garden.wear(house.x, house.z + house.halfZ + 0.2) > 0.4)
        assertEquals(0.0, level.garden.wear(house.x, house.z + house.halfZ + 2.5))
        assertEquals(0.0, level.garden.wear(house.x + 2.5, house.z + house.halfZ + 0.2))
    }
}
