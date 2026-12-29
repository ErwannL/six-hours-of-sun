package sixhours

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class LeavesTest {
    private val south = Vec(0.0, 0.6, 0.8)

    @Test
    fun `a bed looks the way its day was`() {
        assertEquals(Leaves.PALE, Crop.TOMATO.fares(1.3).look)
        assertEquals(Leaves.WELL, Crop.TOMATO.fares(6.0).look)
        assertEquals(Leaves.DRY, Crop.FERN.fares(7.0).look)
        assertEquals(Leaves.PALE, Crop.MINT.fares(2.0).look)
        assertEquals(Leaves.DRY, Crop.MINT.fares(9.0).look)
        for (crop in Crop.entries) for (tenth in 0..240) {
            val fares = crop.fares(tenth / 10.0)
            assertEquals(tenth / 10.0 in crop.hours, fares.look == Leaves.WELL)
            assertTrue(fares.off in 0.0..1.0)
            assertTrue(fares.look in crop.looks, "$crop has no model for $fares")
        }
    }

    @Test
    fun `the nearer a bed is to the light it asks for, the higher it stands`() {
        for (lit in listOf(0.0, 0.5, 1.0)) {
            val pale = (0..59).map { bearing(Crop.TOMATO.fares(it / 10.0), lit, south).high }
            assertEquals(pale.sorted(), pale)
            val dry = (41..90).map { bearing(Crop.FERN.fares(it / 10.0), lit, south).high }
            assertEquals(dry.sortedDescending(), dry)
        }
    }

    @Test
    fun `leaves rise and lean to the sun when it reaches them, and those that had too much turn away`() {
        for (hours in listOf(1.0, 7.0)) {
            val shade = bearing(Crop.TOMATO.fares(hours), 0.0, south)
            val sun = bearing(Crop.TOMATO.fares(hours), 1.0, south)
            assertTrue(sun.high > shade.high + 0.1 && sun.lean > shade.lean + 8)
            // Two centimetres at the top of a tomato on the table: to be seen from a chair.
            assertTrue(1.1 * METRE_ON_TABLE * Math.toRadians(bearing(Crop.TOMATO.fares(hours), 1.0, south, inHand = true).lean) > 0.018)
        }
        assertTrue(bearing(Crop.FERN.fares(8.0), 1.0, south).lean < 0)
        // To the south: the turn that brings east there.
        assertEquals(-90.0, bearing(Fares(Leaves.WELL), 1.0, south).towards, 1e-9)
        assertEquals(0.0, bearing(Fares(Leaves.WELL), 1.0, Vec(1.0, 0.2, 0.0)).towards, 1e-9)
    }

    @Test
    fun `the part of a bed in the sun is what the rules count`() {
        for (level in LEVELS) for (bed in level.garden.beds) {
            val sun = Sun(level.place.latitude, level.seasons[0].dayOfYear)
            val hours = sun.moments().sumOf { (_, light) -> level.garden.litPart(bed, light) } / 6
            assertEquals(BedDay(level.garden, bed, sun).hours, hours, 1e-6)
        }
        assertEquals(0.0, LEVELS[0].garden.litPart(LEVELS[0].garden.beds[0], Vec(0.0, -0.1, 1.0)))
    }

    @Test
    fun `every crop says what it likes without a number`() {
        for (crop in Crop.entries) assertTrue(crop.taste.none { it.isDigit() } && crop.taste.length <= 16)
        assertEquals(Crop.entries.size, Crop.entries.map { it.taste }.toSet().size)
    }
}
