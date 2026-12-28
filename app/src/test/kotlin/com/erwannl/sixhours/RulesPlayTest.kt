package com.erwannl.sixhours

import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import sixhours.AFTER_LUNCH
import sixhours.Garden
import sixhours.LEVELS
import sixhours.save
import sixhours.solvedOnce

/** The gardens with a rule of their own, as they are played. */
class RulesPlayTest {
    private val nap = LEVELS.indexOfFirst { it.nap != null }
    private val byEye = LEVELS.indexOfFirst { it.byEye }

    private fun Game.drag(id: String, x: Double, z: Double) {
        grab(placing = true, id)
        move(id, x, z)
        release()
    }

    /** Puts every bed where it stands in [there]. */
    private fun Game.arrange(there: Garden) =
        repeat(2) {
            for (thing in there.things.filter { it.movable }) {
                if (garden[thing.id].turned != thing.turned) turn(thing.id)
                if (garden[thing.id] != thing) drag(thing.id, thing.x, thing.z)
            }
        }

    private fun again(game: Game, progressFirst: Boolean = false) =
        Game().apply {
            if (progressFirst) resumeProgress(game.progress())
            resume(game.saved())
            if (!progressFirst) resumeProgress(game.progress())
        }

    @Test
    fun `the shed stays until he sleeps, and everything else does not care`() {
        val game = Game().apply { open(nap) }
        assertTrue(game.guarded("shed") && !game.guarded("tree"))
        game.drag("shed", 3.0, 0.0)
        game.turn("shed")
        assertFalse(game.holding || game.placing || game.canUndo)
        assertEquals(game.level.garden to 0, game.garden to game.moves)
        game.drag("tree", 4.0, 0.0)
        assertEquals(1, game.moves)
        game.showHour(14.0)
        game.drag("shed", -4.0, 2.0)
        game.turn("shed")
        assertEquals(3, game.moves)
        // Taking back works at any hour, and so does going on.
        game.showHour(9.0)
        repeat(3) { game.undo() }
        assertEquals(game.level.garden, game.garden)
        // Only in this garden, and not in one's own.
        for (i in LEVELS.indices - nap) assertFalse(Game().apply { open(i) }.guarded("shed"))
        assertFalse(Game().apply { openOwn() }.guarded("shed"))
    }

    @Test
    fun `a hint about the shed says when, as long as he is awake`() {
        val game = Game().apply { open(nap) }
        assertEquals(" ${AFTER_LUNCH.refusal}", game.whenToMove("shed"))
        assertEquals("", game.whenToMove("tree"))
        game.showHour(13.5)
        assertEquals("", game.whenToMove("shed"))
    }

    @Test
    fun `nobody says how many hours it is, until the day has passed`() {
        val game = Game().apply { open(byEye) }
        assertTrue(game.uncounted)
        // How it was found may be looked at for nothing.
        game.dayPassed(game.garden)
        assertTrue(!game.uncounted && !game.solved && game.dayCount.days == 0)
        val plants = game.happy
        game.arrange(game.level.solvedOnce())
        // It is right already, and nothing tells: neither the page, nor the plants, nor a star.
        assertTrue(game.uncounted && !game.solved && game.happy == plants && game.stars(byEye) == 0)
        runBlocking { game.hint() }
        assertTrue(game.nothingToMove && game.hint == null)
        game.dayPassed(game.garden)
        assertTrue(game.solved && !game.uncounted && !game.nothingToMove)
        assertEquals(2, game.happy.size)
        assertEquals(3, game.stars(byEye))
        assertEquals(1, game.dayCount.days)
    }

    @Test
    fun `a wrong day costs a star and never the game`() {
        val game = Game().apply { open(byEye) }
        for (x in listOf(2.0, 3.0)) {
            game.drag("mint", x, -4.0)
            game.dayPassed(game.garden)
            assertFalse(game.uncounted || game.solved)
        }
        // The same garden a second time costs nothing, and undo shows what is known.
        game.dayPassed(game.garden)
        game.undo()
        assertFalse(game.uncounted)
        assertEquals(2, game.dayCount.days)
        // The day of another garden says nothing about this one.
        val before = game.garden
        game.drag("mint", 4.0, -4.0)
        game.dayPassed(before)
        assertTrue(game.uncounted)
        game.arrange(game.level.solvedOnce())
        game.dayPassed(game.garden)
        assertEquals(listOf(3, 2), listOf(game.dayCount.days, game.stars(byEye)))
        // Reset starts afresh. Taken back, the days are there again: nobody gets a star for that.
        val solved = game.garden
        game.restart()
        assertTrue(game.uncounted && game.dayCount.days == 0)
        game.undo()
        assertEquals(solved, game.garden)
        assertTrue(game.solved && game.dayCount.days == 3 && game.stars(byEye) == 2)
        game.restart()
        game.arrange(solved)
        assertTrue(game.uncounted)
        game.dayPassed(game.garden)
        assertEquals(3, game.stars(byEye))
    }

    @Test
    fun `a bed that was moved or turned while the day went by is told, until the next day or change`() {
        val game = Game().apply { open(byEye) }
        val whole = game.garden
        game.turn("mint")
        assertFalse(game.dayLost)
        game.dayPassed(whole)
        assertTrue(game.dayLost && game.uncounted && game.dayCount.days == 0)
        game.dayPassed(game.garden)
        assertFalse(game.dayLost)
        // Taken in the hand, the day stops at once.
        game.grab(placing = true, "mint")
        game.dayBroken()
        game.move("mint", 2.0, -4.0)
        game.release()
        assertTrue(game.dayLost)
        game.turn("mint")
        assertFalse(game.dayLost)
        // Nobody says so where the numbers are there anyway.
        game.open(0)
        game.dayBroken()
        assertFalse(game.dayLost)
    }

    @Test
    fun `the days are saved, and what is known stays known`() {
        val game = Game().apply { open(byEye) }
        game.drag("mint", 2.0, -4.0)
        game.dayPassed(game.garden)
        for (first in listOf(false, true)) again(game, first).let { assertTrue(!it.uncounted && it.dayCount.days == 1) }
        game.arrange(game.level.solvedOnce())
        for (first in listOf(false, true)) again(game, first).let {
            assertTrue(it.uncounted && !it.solved && it.dayCount.days == 1)
            assertEquals(0, it.stars(byEye))
            it.dayPassed(it.garden)
            assertEquals(2, it.stars(byEye))
            assertTrue(again(it, first).solved)
        }
    }

    @Test
    fun `an older save keeps its stars and its solved garden`() {
        val level = LEVELS[byEye]
        for ((moves, stars) in listOf(2 to 3, 4 to 2, 7 to 1)) {
            val old = "solved $moves ${level.title}\nreached ${level.title}\nplaying $moves ${level.title}"
            for (first in listOf(false, true)) {
                val game = Game()
                if (first) game.resumeProgress(old)
                game.resume(save(level, level.solvedOnce()))
                if (!first) game.resumeProgress(old)
                assertTrue(game.solved && !game.uncounted)
                // Looking at it is no new victory.
                game.grab(placing = false)
                game.release()
                game.dayPassed(game.garden)
                assertEquals(stars, game.stars(byEye))
            }
        }
        // The shed stays where an older version had let it go.
        val moved = LEVELS[nap].solvedOnce()
        assertEquals(moved, Game().apply { resume(save(LEVELS[nap], moved)) }.garden)
    }

    @Test
    fun `a garden solved before, and right again, still waits for its day when the app was closed`() {
        val game = Game().apply { open(byEye) }
        game.arrange(game.level.solvedOnce())
        game.dayPassed(game.garden)
        game.open(0)
        game.open(byEye)
        game.arrange(game.level.solvedOnce())
        for (first in listOf(false, true)) again(game, first).let { assertTrue(it.uncounted && !it.solved) }
    }

    @Test
    fun `the tour leaves the days alone`() {
        val game = Game().apply { open(byEye) }
        game.drag("mint", 2.0, -4.0)
        game.dayPassed(game.garden)
        val known = game.garden
        game.restart()
        val (count, text) = game.dayCount to game.progress()
        game.startTour()
        game.open(0)
        assertFalse(game.uncounted)
        game.endTour()
        assertEquals(count, game.dayCount)
        assertEquals(text, game.progress())
        // What a reset had put away waits too.
        game.undo()
        assertEquals(known, game.garden)
        assertTrue(!game.uncounted && game.dayCount.days == 1)
    }

    @Test
    fun `a tap turns a bed at once where there is nothing to ask for`() {
        val game = Game().apply { open(byEye) }
        val watch = RayWatch(game)
        assertTrue(watch.tapTurns("mint"))
        watch.tick(0.1f)
        assertEquals("mint", watch.bed)
        assertNull(watch.thieves)
        game.dayPassed(game.garden)
        assertNotNull(watch.thieves)
    }

    @Test
    fun `the strip says what the rule asks for, in two short lines`() {
        val rule = AFTER_LUNCH
        assertEquals("Read the shadows, then press Play", ruleOnStrip(null, 9.0, true))
        assertNull(ruleOnStrip(null, 9.0, false))
        for (hour in listOf(9.0, 13.0, 14.5, 16.0)) {
            val words = ruleOnStrip(rule, hour, false)!!
            assertTrue(words.length <= 34, words)
            assertEquals(hour in rule.hours, "sleeps" in words)
            assertEquals(words, stripWords(false, null, LEVELS[nap].garden.things, null, Known.apply { pulled = true }, words))
        }
    }
}
