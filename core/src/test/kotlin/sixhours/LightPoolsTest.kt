package sixhours

import kotlin.math.abs
import kotlin.system.measureNanoTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LightPoolsTest {
    private val level = LEVELS[0]
    private val sun = Sun(level.place.latitude, level.seasons[0].dayOfYear)
    private val map = SunMap(level.garden, sun)
    private val grass = IntArray(LAWN_DOTS * LAWN_DOTS) { 0x607040 }

    @Test
    fun `the light has no steps and stays within what was measured`() {
        val dots = map.smooth(256)
        assertTrue(dots.all { it in map.hours.min().toFloat() - 0.01f..map.hours.max().toFloat() + 0.01f })
        // The change from dot to dot never jumps: a crease would be seen as a line.
        val most = (1 until 255).maxOf { x -> (0 until 256).maxOf { y -> abs(dots[y * 256 + x - 1] - 2 * dots[y * 256 + x] + dots[y * 256 + x + 1]) } }
        val worst = (1 until 39).maxOf { x -> (0 until 40).maxOf { y -> abs(map.hours[y * 40 + x - 1] - 2 * map.hours[y * 40 + x] + map.hours[y * 40 + x + 1]) } }
        assertTrue(most < worst / 25, "$most of $worst")
    }

    @Test
    fun `where the rim lies a bed is happy, for every bed that can be moved`() {
        for (level in LEVELS) for (season in level.seasons) {
            val sun = Sun(level.place.latitude, season.dayOfYear)
            val map = SunMap(level.garden, sun)
            for (bed in level.garden.beds.filter { it.movable }) {
                val places = level.garden.happyPlaces(bed, map) ?: continue
                var right = 0
                var all = 0
                for (row in 0 until 40) for (column in 0 until 40) {
                    val (x, z) = -5 + 0.25 * column to -5 + 0.25 * row
                    val there = bed.copy(x = x, z = z)
                    if (!there.fits() || level.garden.things.any { it.id != bed.id && it.overlaps(there) }) continue
                    // The spot lies between four places.
                    val inside = listOf(-1, 0).sumOf { a -> listOf(-1, 0).sumOf { b -> places[(row * 2 + a).coerceIn(0, 79) * 80 + (column * 2 + b).coerceIn(0, 79)].toDouble() } } / 4 > 0.5
                    val happy = BedDay(level.garden.move(bed.id, x, z), there, sun).hours in bed.crop!!.hours
                    all++
                    if (inside == happy) right++
                }
                println("${level.title}, ${bed.id}: $right of $all")
                assertTrue(right > all * 0.93, "${level.title}, ${bed.id}: $right of $all")
            }
        }
    }

    @Test
    fun `no rim for what is no bed, and none where a bed cannot be happy`() {
        assertNull(level.garden.happyPlaces(level.garden["shed"], map))
        val dark = SunMap(level.garden, sun).also { it.hours.fill(0.0) }
        assertNull(level.garden.happyPlaces(level.garden.beds[0], dark))
        assertNotNull(level.garden.happyPlaces(level.garden.beds[0], map))
    }

    @Test
    fun `beds change nothing about the light`() {
        val bed = level.garden.beds[0]
        val moved = Garden(level.garden.things.map { if (it.id == bed.id) it.copy(x = 3.0, z = -1.0) else it })
        assertEquals(level.garden.casting, moved.casting)
        assertTrue(SunMap(moved, sun).hours.contentEquals(map.hours))
    }

    @Test
    fun `it is painted at once`() {
        val places = level.garden.happyPlaces(level.garden.beds[0], map)
        repeat(20) { poolPicture(map, grass, places) }
        val took = (1..10).minOf { measureNanoTime { poolPicture(map, grass, places) } } / 1e6
        println("pools: $took ms")
        assertTrue(took < 40, "$took ms")
    }
}
