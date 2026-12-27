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
    fun `the quick picture has the colours of the finest, so that nobody sees them change`() {
        val random = kotlin.random.Random(2)
        val grass = IntArray(1024 * 1024) { (0xFF shl 24) or (random.nextInt(0x40, 0x80) shl 16) or (random.nextInt(0x50, 0x90) shl 8) or random.nextInt(0x20, 0x50) }
        val quarter = halved(halved(grass, 1024), 512)
        val finest = Sward(grass, 1024, map, level.garden)
        for ((wide, small) in listOf(QUICK to quarter, FINE to halved(grass, 1024))) {
            val sward = Sward(small, wide / 2, map, level.garden, wide)
            // Of squares of 16 cm along some lines across the garden: a lane of the mower is three of them wide.
            fun means(of: Sward, dots: Int, from: Int): List<Double> {
                val deep = dots / 64
                val rows = List(deep) { y -> IntArray(dots).also { of.row(from * deep + y, it) } }
                return (0 until 64 * 3).map { i -> rows.sumOf { row -> (0 until deep).sumOf { row[i / 3 * deep + it] shr (8 * (i % 3)) and 0xFF } } / (deep * deep).toDouble() }
            }
            for (from in listOf(3, 20, 41, 60)) means(finest, FINEST, from).zip(means(sward, wide, from)).forEachIndexed { i, (a, b) -> assertTrue(kotlin.math.abs(a - b) < 4, "$wide, line $from, square $i: $a and $b") }
        }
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
