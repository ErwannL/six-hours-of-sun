package sixhours

import kotlin.math.tan
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue

class GardenTest {
    private val shed = Thing("shed", Kind.SHED, 0.0, 0.0, movable = true)
    private val alone = Garden(listOf(shed))
    private val sun = Sun(43.1, 172)

    @Test
    fun `a shadow is as long as height over the tangent of the sun's height`() {
        val noon = Sun(43.1, 80).direction(12.0)
        val length = 2.4 / tan(kotlin.math.asin(noon.y))
        val wall = -shed.halfZ
        assertFalse(alone.isLit(Vec(0.0, 0.0, wall - length + 0.05), noon))
        assertTrue(alone.isLit(Vec(0.0, 0.0, wall - length - 0.05), noon))
    }

    @Test
    fun `nothing is lit at night`() =
        assertFalse(Garden(emptyList()).isLit(Vec(0.0, 0.0, 0.0), Vec(0.0, -1.0, 0.0)))

    @Test
    fun `an empty plot gets the whole day`() {
        val map = SunMap(Garden(emptyList()), sun, 4)
        map.hours.forEach { assertEquals(sun.dayLength, it, 0.17) }
    }

    @Test
    fun `the tree shades the ground under its crown at noon but not the ground beyond`() {
        val garden = Garden(listOf(Thing("tree", Kind.TREE, 0.0, 0.0)))
        val up = Vec(0.0, 1.0, 0.0)
        assertFalse(garden.isLit(Vec(1.0, 0.0, 0.0), up))
        assertTrue(garden.isLit(Vec(1.6, 0.0, 0.0), up))
    }

    @Test
    fun `things stay on the plot and never overlap`() {
        val garden = Garden(listOf(shed, Thing("house", Kind.HOUSE, 0.0, 3.5)))
        val corner = garden.move("shed", 99.0, -99.0)["shed"]
        assertTrue(corner.fits())
        assertEquals(4.0, corner.x)
        assertSame(garden, garden.move("shed", 0.0, 3.5))
        assertSame(garden, garden.move("house", 0.0, 0.0))
    }

    @Test
    fun `turning at the edge pushes back onto the plot`() {
        val garden = Garden(listOf(Thing("fence", Kind.FENCE, 0.0, 4.75, movable = true)))
        val turned = garden.turn("fence")["fence"]
        assertTrue(turned.turned && turned.fits())
    }

    @Test
    fun `a bed's hours add up`() {
        val bed = Thing("bed", Kind.BED, 0.0, -2.0, crop = Crop.TOMATO)
        val day = BedDay(Garden(listOf(shed, bed)), bed, sun)
        assertEquals(day.hours, day.byHour.sum(), 0.2)
        assertTrue(day.hours < sun.dayLength)
    }
}
