package sixhours

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ShadeTest {
    @Test
    fun `a bed is felt to be in the shade when its rays say so`() {
        for (level in LEVELS) for (season in level.seasons) {
            val sun = Sun(level.place.latitude, season.dayOfYear)
            for (bed in level.garden.beds) {
                val thieves = Thieves(level.garden, bed, sun)
                var hour = sun.sunrise + 0.01
                while (hour < sun.sunset) {
                    val light = sun.direction(hour)
                    val beam = thieves.beam(hour)
                    if (beam != null) assertEquals(beam.thief != null, level.garden.shadesBed(bed, light), "${level.title}, ${bed.id} at $hour")
                    hour += 0.17
                }
            }
        }
    }

    @Test
    fun `the player feels a shadow in some garden and the sun in all`() {
        var shadows = 0
        for (level in LEVELS) {
            val sun = Sun(level.place.latitude, level.seasons[0].dayOfYear)
            val spot = level.arrival(level.garden, sun)
            val day = (1..40).map { sun.direction(sun.sunrise + sun.dayLength * it / 41) }
            assertTrue(day.any { !level.garden.shadesPlayer(spot, it) }, level.title)
            if (day.any { level.garden.shadesPlayer(spot, it) }) shadows++
        }
        println("a shadow passes over the player in $shadows of ${LEVELS.size} gardens")
        assertTrue(shadows >= LEVELS.size / 2, "only $shadows")
    }

    @Test
    fun `only a change at the same place is felt`() {
        val watch = LightWatch()
        assertNull(watch.see("a", true, 0))
        assertNull(watch.see("a", true, 100))
        assertEquals(Felt.WARM, watch.see("a", false, 200))
        assertEquals(Felt.COOL, watch.see("a", true, 300))
        assertNull(watch.see("b", false, 9000), "another place")
        assertNull(watch.see(null, false, 9100))
        assertNull(watch.see("b", true, 9200), "back from the night")
        assertEquals(Felt.WARM, watch.see("b", false, 9300))
    }

    @Test
    fun `a sun that is shaken does not play a drum`() {
        val watch = LightWatch()
        watch.see("a", false, 0)
        val felt = (1..300).mapNotNull { watch.see("a", it % 2 == 1, it * 33L) }
        // Ten seconds, with one of each every two and a half.
        assertTrue(felt.size in 4..10, "${felt.size}")
    }

    @Test
    fun `each full hour ticks once`() {
        val hours = FullHours()
        fun ticks(vararg path: Double) = path.toList().zipWithNext().count { (a, b) -> hours.passed(a, b) }
        assertEquals(0, ticks(10.1, 10.5, 10.9))
        assertEquals(1, ticks(10.9, 11.02, 10.98, 11.01, 10.99, 11.05), "a hand that trembles")
        assertEquals(1, ticks(11.05, 11.5, 11.02, 10.95), "and the way back")
        assertEquals(1, ticks(10.95, 14.3), "a leap over several")
        assertEquals(1, ticks(23.9, 0.1), "midnight sun")
        assertEquals(1, FullHours().let { h -> listOf(0.1 to 23.9, 23.9 to 0.05).count { (a, b) -> h.passed(a, b) } })
    }

    @Test
    fun `a pace is kept however fast it is asked`() {
        val pace = Pace(250)
        assertEquals(4, (0L until 1000 step 10).count(pace::ready))
        assertFalse(pace.ready(999))
        assertTrue(pace.ready(5000))
    }

    @Test
    fun `what is far is softer, but never silent`() {
        assertEquals(1.0, nearness(0.0))
        assertEquals(1.0, nearness(3.0))
        assertEquals(0.75, nearness(4.0))
        assertEquals(0.5, nearness(40.0))
    }
}
