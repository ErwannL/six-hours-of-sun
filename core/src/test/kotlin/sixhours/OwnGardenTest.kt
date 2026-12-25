package sixhours

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class OwnGardenTest {
    @Test
    fun `a day of the year has a date`() {
        for (season in listOf(APRIL, JUNE, SEPTEMBER, DECEMBER)) assertEquals(season, seasonOf(season.dayOfYear))
        assertEquals("1 January", seasonOf(1).label)
        assertEquals("28 February", seasonOf(59).label)
        assertEquals("31 December", seasonOf(365).label)
        assertEquals(seasonOf(365), seasonOf(999))
    }

    @Test
    fun `a latitude has a name and a house`() {
        assertEquals(Place("43° N", 43.1, Style.TOULON), placeAt(43.1))
        assertEquals(Place("38° S", -37.8, Style.MELBOURNE), placeAt(-37.8))
        assertEquals("The equator, 0°", placeAt(-0.2).label)
        assertEquals(Style.EDINBURGH, placeAt(65.0).style)
        assertEquals(80.0, placeAt(90.0).latitude)
    }

    @Test
    fun `things are added on free ground until the garden is full`() {
        for (kind in Kind.entries) {
            var garden = Garden(emptyList())
            while (true) garden = garden.add(kind)?.also { assertTrue(it.isLegal(), "$kind") } ?: break
            println("$kind: room for ${garden.things.size}")
            assertTrue(garden.things.size in 3..MOST_THINGS, "$kind")
            assertEquals(garden.things.size, garden.things.distinctBy { it.id }.size)
        }
    }

    @Test
    fun `a new thing stands in the middle if it can, and its name is free again once it is gone`() {
        val one = assertNotNull(Garden(emptyList()).add(Kind.BED, Crop.FERN))
        assertEquals(Thing("fern", Kind.BED, 0.0, 0.0, movable = true, crop = Crop.FERN), one["fern"])
        val two = assertNotNull(one.add(Kind.BED, Crop.FERN))
        assertEquals(listOf("fern", "fern-2"), two.things.map { it.id })
        assertEquals(two["fern-2"], two.remove("fern")["fern-2"])
        assertEquals(setOf("fern", "fern-2"), two.remove("fern").add(Kind.BED, Crop.FERN)!!.things.map { it.id }.toSet())
        assertEquals(Crop.TOMATO, one.add(Kind.BED)!!["tomato"].crop)
    }

    @Test
    fun `it comes back as it was saved, even empty`() {
        val full = OWN_START.add(Kind.BED, Crop.LETTUCE)!!.add(Kind.FENCE)!!.turn("fence")
        for (own in listOf(OwnGarden(), OwnGarden(-80.0, 1, full), OwnGarden(0.0, 365, Garden(emptyList()))))
            assertEquals(own, OwnGarden.restore(own.save()))
    }

    @Test
    fun `text that is not a legal garden restores nothing`() {
        val text = OwnGarden().save()
        for (bad in listOf("", OWN_TITLE, text.replace("43.1", "143.1"), text.replace("43.1", "NaN"), text.replace("172", "400"), text.replace("HOUSE", "CASTLE"), text.replace("0.0 3.0", "9.0 3.0"), text.replace("TOMATO", "-"), text.dropLast(3), text + "\n" + text.lines().last()))
            assertNull(OwnGarden.restore(bad), bad)
        assertNull(OwnGarden.restore(save(LEVELS[0], LEVELS[0].garden)))
    }

    @Test
    fun `the garden to begin with is legal, and light can be worked out anywhere on any day`() {
        assertTrue(OWN_START.isLegal())
        for (latitude in listOf(-80.0, -66.6, 0.0, 66.6, 80.0)) for (day in listOf(1, 80, 172, 355)) {
            val sun = Sun(latitude, day)
            val hours = BedDay(OWN_START, OWN_START["tomato"], sun).hours
            assertTrue(hours in 0.0..sun.dayLength + 0.2, "$latitude on day $day: $hours")
            OWN_START.bestTurn(32.0, latitude)
        }
        Garden(emptyList()).bestTurn(32.0, 43.1)
    }
}
