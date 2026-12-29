package com.erwannl.sixhours

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import sixhours.LessonPart

class LessonWordsTest {
    @Test
    fun `the note says whose turn it is, and fits`() {
        for (part in LessonPart.entries - LessonPart.OVER) for (tried in listOf(false, true)) {
            val (who, what) = wordsOf(part, tried)
            assertTrue(what.length in 1..62, what)
            assertEquals(part == LessonPart.SHOWS_SUN || part == LessonPart.SHOWS_BED, who.startsWith("Watch, or take the "), "$part")
            if (part == LessonPart.SUN_IS_YOURS || part == LessonPart.BED_IS_YOURS && !tried) assertEquals("Your turn", who)
        }
    }

    @Test
    fun `whoever seems lost is told how to take things from afar, but not once a bed was moved`() {
        for (part in listOf(LessonPart.SUN_IS_YOURS, LessonPart.BED_IS_YOURS)) {
            val (who, what) = wordsOf(part, tried = false, lost = true)
            assertEquals("Too far to reach?", who)
            assertTrue("pinch" in what && "trigger" in what && what.length <= 62, what)
        }
        assertEquals("Almost", wordsOf(LessonPart.BED_IS_YOURS, tried = true, lost = true).first)
        assertEquals("Watch, or take the bed yourself", wordsOf(LessonPart.SHOWS_BED, tried = false, lost = true).first)
    }

    @Test
    fun `it waits for nobody to have moved a bed`() {
        val game = Game()
        assertEquals(false, game.garden.isMovedFrom(game.level.garden))
        game.grab(placing = true)
        game.move("tomato", 3.0, -1.5)
        game.release()
        assertTrue(game.garden.isMovedFrom(game.level.garden) && game.solved && game.stars(0) > 0)
    }
}
