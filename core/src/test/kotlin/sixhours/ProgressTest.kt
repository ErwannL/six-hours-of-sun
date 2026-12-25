package sixhours

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ProgressTest {
    @Test
    fun `it comes back as it was saved`() {
        val own = OwnGarden(-12.5, 300, OWN_START.add(Kind.SHED)!!.turn("shed"))
        val progress =
            Progress(playing = LEVELS[3].title to 4, own = own).solvedIn(LEVELS[0], 1).solvedIn(LEVELS[2], 5).opened(LEVELS[3]).read(LETTERS[3]).read(LAST_LETTER)
        assertEquals(progress, Progress.restore(progress.save()))
        assertEquals(Progress(), Progress.restore(Progress().save()))
    }

    @Test
    fun `nothing, or nonsense, is a fresh start, and a broken line spoils nothing else`() {
        for (text in listOf(null, "", "hello\nworld", "solved", "letter", "letter ", "solved x Behind the house", "solved -3 Behind the house"))
            assertEquals(Progress(), Progress.restore(text), "$text")
        val broken = "solved 2 ${LEVELS[1].title}\nsolved two ${LEVELS[2].title}\nown $OWN_TITLE\nfuture thing"
        assertEquals(Progress().solvedIn(LEVELS[1], 2), Progress.restore(broken))
    }

    @Test
    fun `only the best game counts`() {
        val level = LEVELS[2]
        val progress = Progress().solvedIn(level, 9)
        assertEquals(1, progress.stars(level))
        assertEquals(3, progress.solvedIn(level, 2).stars(level))
        assertEquals(3, progress.solvedIn(level, 2).solvedIn(level, 9).stars(level))
        assertEquals(0, progress.stars(LEVELS[0]))
    }

    @Test
    fun `each solved garden opens another, and an opened one stays open`() {
        fun Progress.open() = LEVELS.filter { unlocked(it) }.map { LEVELS.indexOf(it) }
        assertEquals(listOf(0, 1, 2), Progress().open())
        assertEquals(listOf(0, 1, 2, 3), Progress().solvedIn(LEVELS[1], 2).open())
        assertEquals((0..5).toList(), Progress().opened(LEVELS[5]).opened(LEVELS[1]).open())
        assertFalse(Progress().unlocked(OwnGarden().level))
        assertTrue(LEVELS.fold(Progress()) { p, l -> p.solvedIn(l, 1) }.open().size == LEVELS.size)
    }

    @Test
    fun `moves nobody counted are at least what changed`() {
        val level = LEVELS[1]
        assertEquals(0, level.leastMoves(level.garden))
        assertEquals(3, level.leastMoves(level.garden.turn("fern").move("fern", 3.0, -3.0).move("tomato", -3.0, -1.0)))
    }
}
