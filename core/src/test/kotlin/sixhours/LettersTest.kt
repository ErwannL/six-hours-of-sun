package sixhours

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class LettersTest {
    private fun words(text: String) = text.split(' ', '\n').size

    @Test
    fun `every garden has its letter, in the same order, and the last one goes with the player's own`() {
        assertEquals(LEVELS.map { it.title }, LETTERS.map { it.garden })
        assertEquals(OWN_TITLE, LAST_LETTER.garden)
        LEVELS.forEachIndexed { i, level -> assertEquals(LETTERS[i], letterOf(level)) }
    }

    @Test
    fun `the letters are short enough for their sheet, and the first is shorter than its lesson`() {
        assertTrue(words(LETTERS[0].sheets.single()) <= 20)
        LETTERS.drop(1).forEach { assertTrue(words(it.sheets.single()) in 25..55, "${it.garden}: ${words(it.sheets.single())} words") }
        LAST_LETTER.sheets.forEach { assertTrue(words(it) <= 75, "${words(it)} words") }
        // One line or two on the card of a solved garden.
        LETTERS.forEach { assertTrue(it.answer.length in 20..95, "${it.garden}: ${it.answer.length}") }
    }

    @Test
    fun `what is read at once is short, and together it is the whole letter`() {
        for (letter in LETTERS + LAST_LETTER) {
            assertEquals(letter.sheets.joinToString(" "), letter.passages.joinToString(" "))
            for (passage in letter.passages) assertTrue(passage.length <= 200 && passage.last() in ".?\"" || passage.endsWith(GARDENER), passage)
        }
        LETTERS.forEach { assertTrue(it.passages.size <= 2, "${it.garden}: ${it.passages.map(String::length)}") }
        // The first thing that anybody reads.
        assertEquals("My father's tomatoes grow behind the house, and he picks four a year. Please move them. Odile", LETTERS[0].passages.single())
    }

    @Test
    fun `what a solved garden tells is short enough to be written large`() =
        LEVELS.forEach { assertTrue(it.fact.length <= 105, "${it.title}: ${it.fact.length}") }

    @Test
    fun `a crop wants or want`() = assertEquals(listOf("want 6 h or more", "wants 3 to 6 h"), listOf(Crop.TOMATO, Crop.MINT).map { it.wants })

    @Test
    fun `a brief leaves the beds their room`() =
        LEVELS.forEach { assertTrue(it.brief.length <= 90, "${it.title}: ${it.brief.length}") }

    @Test
    fun `what the letters say about the sun is true`() {
        fun level(title: String) = LEVELS.first { it.title == title }
        fun hours(level: Level, id: String, season: Int = 0) =
            BedDay(level.garden, level.garden[id], Sun(level.place.latitude, level.seasons[season].dayOfYear)).hours
        // The tomatoes in Melbourne stand on the side of the house where Toulon has its noon sun.
        level("Upside down").let { assertTrue(it.garden["tomato"].z > it.garden["house"].z && hours(it, "tomato") < Crop.TOMATO.hours.start) }
        // The kitchen window in Toulon looks north, onto the bed behind the house.
        level("Behind the house").let { assertTrue(it.garden["tomato"].z < it.garden["house"].z) }
        // Brave are those who go on with too little sun.
        level("North of here").let { assertTrue(hours(it, "tomato") in 2.0..5.0 && hours(it, "fern") > Crop.FERN.hours.endInclusive) }
        // The shed has to move, whatever the father says.
        level("The shed in the way").let { level ->
            val kept = Garden(level.garden.things.map { if (it.id == "shed") it.copy(movable = false) else it })
            val end = Solver(level.copy(garden = kept)).plan(kept).fold(kept) { g, hint -> g.follow(hint) }
            assertTrue(!level.solvedBy(end))
        }
    }

    @Test
    fun `letters are found by reading them, or by a garden that was solved before there were any`() {
        assertEquals(emptyList(), Progress().found)
        val some = Progress().read(LETTERS[4]).solvedIn(LEVELS[1], 1)
        assertEquals(listOf(LETTERS[1], LETTERS[4]), some.found)
        val all = LEVELS.fold(Progress()) { p, level -> p.solvedIn(level, 9) }
        assertEquals(LETTERS + LAST_LETTER, all.found)
    }
}
