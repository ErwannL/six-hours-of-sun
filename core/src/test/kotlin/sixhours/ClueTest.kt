package sixhours

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ClueTest {
    private fun days(level: Level, garden: Garden = level.garden) =
        level.seasons.associateWith { season -> Sun(level.place.latitude, season.dayOfYear).let { sun -> garden.beds.map { it to BedDay(garden, it, sun) } } }

    @Test
    fun `every hint of every plan first names its thing and what is wrong, and no place`() {
        for (level in LEVELS) {
            var garden = level.garden
            for (hint in Solver(level).plan(garden)) {
                val words = hint.clue(garden, days(level, garden))
                println("${level.title}: $words")
                val thing = garden[hint.thingId]
                val name = (thing.crop?.label ?: thing.kind.label).lowercase()
                assertTrue(words.startsWith("Look at the $name. "), words)
                assertFalse(listOf("north", "south", "east", "west", " m ", "turn").any { it in words }, words)
                // Three lines on the page.
                assertTrue(words.length <= 110, words)
                garden = garden.follow(hint)
            }
        }
    }

    @Test
    fun `the first garden blames the house`() {
        val level = LEVELS[0]
        val lost = days(level).values.first().first { it.first.id == "tomato" }.second.thieves.lost.getValue("house")
        assertEquals("Look at the tomatoes. The house takes %.1f h of their sun.".format(java.util.Locale.ROOT, lost), Hint("tomato", 3.0, 3.0, false).clue(level.garden, days(level)))
    }

    @Test
    fun `the shed is said to take what the tomatoes lose to it`() {
        val level = LEVELS[2]
        val today = days(level).getValue(level.seasons[0])
        val shed = level.garden.things.first { it.kind == Kind.SHED }
        val (bed, hours) = robbedMost(shed.id, today)!!
        assertTrue(today.all { (_, day) -> (day.thieves.lost[shed.id] ?: 0.0) <= hours })
        val words = shed.inWords(today)
        assertTrue(bed.crop!!.label.lowercase() in words && words.endsWith(" Tap it again to turn it."), words)
        // Far from everything, and a tree has no other side.
        val alone = Garden(listOf(Thing("tree", Kind.TREE, 4.0, 4.0, movable = true), Thing("fern", Kind.BED, -4.0, -4.0, crop = Crop.FERN)))
        val june = listOf(alone.beds[0] to BedDay(alone, alone.beds[0], Sun(0.0, 80)))
        assertEquals("The tree takes no sun from any bed.", alone["tree"].inWords(june))
    }

    @Test
    fun `the last scene asks once more, unless the ending is known`() {
        assertTrue(opensTheEnding(knows = true, asked = null, now = 5))
        assertFalse(opensTheEnding(knows = false, asked = null, now = 5000))
        // One hand that trembles is no answer.
        assertFalse(opensTheEnding(knows = false, asked = 5000, now = 5200))
        assertTrue(opensTheEnding(knows = false, asked = 5000, now = 5600))
    }
}
