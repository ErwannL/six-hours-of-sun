package com.erwannl.sixhours

import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import sixhours.AFTER_LUNCH
import sixhours.DayCount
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

    /** A day in the place of each bed that nobody knows yet. */
    private fun Game.sitInAll() = garden.beds.forEach { dayLived(it.id) }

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
    fun `only whoever sits in a bed knows how it fares, and two good days solve the garden`() {
        val game = Game().apply { open(byEye) }
        assertTrue(game.uncounted && game.happy.isEmpty())
        assertEquals("tomato", game.bedToLive?.id)
        game.arrange(game.level.solvedOnce())
        // It is right already, and nothing tells: neither the page, nor the plants, nor a star.
        assertTrue(game.uncounted && !game.solved && game.happy.isEmpty() && game.stars(byEye) == 0)
        assertTrue(game.garden.beds.all { game.fares(it) == null })
        assertTrue(game.dayLived("tomato"))
        assertEquals(Mood.HAPPY, game.fares(game.garden["tomato"]))
        assertEquals(setOf("tomato"), game.happyNow)
        assertTrue(game.uncounted && !game.solved && game.bedToLive?.id == "mint" && game.fares(game.garden["mint"]) == null)
        assertTrue(game.dayLived("mint"))
        assertTrue(game.solved && !game.uncounted && game.bedToLive == null)
        assertEquals(2, game.happy.size)
        assertEquals(3, game.stars(byEye))
        assertEquals("Right the first time", game.dayCount.inWords())
        // A second day in the same place says nothing new.
        assertFalse(game.dayLived("mint"))
    }

    @Test
    fun `what one bed has shown stays known while the other is moved`() {
        val game = Game().apply { open(byEye) }
        val there = game.level.solvedOnce()
        game.arrange(there)
        game.dayLived("tomato")
        game.drag("mint", -4.0, 0.0)
        assertEquals(Mood.HAPPY, game.fares(game.garden["tomato"]))
        assertNull(game.fares(game.garden["mint"]))
        game.dayLived("mint")
        // Moved to where nobody has sat, a bed keeps its look and is a question again.
        game.drag("tomato", -1.0, 1.0)
        assertTrue(game.fares(game.garden["tomato"]) == null && "tomato" in game.happyNow)
    }

    @Test
    fun `a wrong day costs a star and never the game`() {
        val game = Game().apply { open(byEye) }
        // How the beds were found may be looked at for nothing.
        game.sitInAll()
        assertTrue(game.uncounted && !game.solved)
        assertEquals(0, game.dayCount.wrong)
        assertEquals(Mood.TOO_LITTLE, game.fares(game.garden["tomato"]))
        for (x in listOf(-1.0, -0.5)) {
            game.drag("tomato", x, 1.0)
            assertTrue(game.dayLived("tomato"))
        }
        assertFalse(game.dayLived("tomato"))
        assertEquals(2, game.dayCount.wrong)
        // Undo shows what is known.
        game.undo()
        assertNotNull(game.fares(game.garden["tomato"]))
        game.arrange(game.level.solvedOnce())
        game.sitInAll()
        assertEquals(listOf(2, 2), listOf(game.dayCount.wrong, game.stars(byEye)))
        // Reset starts afresh. Taken back, the days are there again: nobody gets a star for that.
        val solved = game.garden
        game.restart()
        assertTrue(game.uncounted && game.dayCount == DayCount())
        game.undo()
        assertEquals(solved, game.garden)
        assertTrue(game.solved && game.dayCount.wrong == 2 && game.stars(byEye) == 2)
        game.restart()
        game.arrange(solved)
        assertTrue(game.uncounted)
        game.sitInAll()
        assertEquals(3, game.stars(byEye))
    }

    @Test
    fun `a garden that becomes right by going back is written down as well`() {
        val game = Game().apply { open(byEye) }
        game.arrange(game.level.solvedOnce())
        game.dayLived("tomato")
        game.drag("tomato", -1.0, 1.0)
        game.dayLived("mint")
        assertFalse(game.solved)
        game.undo()
        assertTrue(game.solved)
        assertEquals(3, game.stars(byEye))
    }

    @Test
    fun `whoever stays at the table is led there by the hints, for one star`() {
        val game = Game().apply { open(byEye) }
        // A day at the table says nothing, and the page says that.
        game.dayAtTable()
        assertTrue(game.onlyShadows && game.uncounted && game.dayCount == DayCount())
        game.drag("mint", 2.0, -4.0)
        assertFalse(game.onlyShadows)
        var asked = 0
        while (true) {
            assertTrue(asked++ < 6)
            runBlocking { game.hint() }
            val hint = game.hint ?: break
            repeat(2) {
                if (game.garden[hint.thingId].turned != hint.turned) game.turn(hint.thingId)
                game.drag(hint.thingId, hint.x, hint.z)
            }
        }
        assertTrue(game.nothingToMove && !game.solved)
        game.dayAtTable()
        assertTrue(game.solved)
        assertEquals(1, game.stars(byEye))
        assertNull(game.dayCount.inWords())
        for (first in listOf(false, true)) again(game, first).let { assertTrue(it.solved && it.stars(byEye) == 1) }
        // More stars are there for whoever goes in later.
        val there = game.garden
        game.restart()
        game.arrange(there)
        game.sitInAll()
        assertEquals(3, game.stars(byEye))
    }

    @Test
    fun `in every other garden a day in a bed counts nothing`() {
        for (i in LEVELS.indices - byEye) Game().run {
            open(i)
            assertFalse(dayLived(garden.beds.first().id) || uncounted)
            dayAtTable()
            assertTrue(!onlyShadows && dayCount == DayCount() && bedToLive == null && dayOnStrip() == null)
        }
    }

    @Test
    fun `the days are saved, and what is known stays known`() {
        val game = Game().apply { open(byEye) }
        game.drag("mint", -1.0, 1.75)
        game.dayLived("mint")
        val fares = assertNotNull(game.fares(game.garden["mint"]))
        for (first in listOf(false, true)) again(game, first).let {
            assertEquals(fares, it.fares(it.garden["mint"]))
            assertEquals(game.dayCount, it.dayCount)
            assertNull(it.fares(it.garden["tomato"]))
        }
        game.arrange(game.level.solvedOnce())
        for (first in listOf(false, true)) again(game, first).let {
            assertTrue(it.uncounted && !it.solved && it.dayCount.wrong == game.dayCount.wrong)
            assertEquals(0, it.stars(byEye))
            it.sitInAll()
            assertTrue(it.stars(byEye) >= 2)
            assertTrue(again(it, first).solved)
        }
    }

    @Test
    fun `a save of the version that counted whole days goes on`() {
        val level = LEVELS[byEye]
        val right = level.solvedOnce()
        for (first in listOf(false, true)) {
            fun left(progress: String, garden: Garden) =
                Game().apply {
                    if (first) resumeProgress(progress)
                    resume(save(level, garden))
                    if (!first) resumeProgress(progress)
                }
            left("solved 3 ${level.title}\nplaying 2 ${level.title}\ndays 2 true", right).let { assertTrue(it.solved && it.dayCount.wrong == 1 && it.stars(byEye) == 2) }
            left("playing 2 ${level.title}\ndays 1 false", right).let { assertTrue(it.uncounted && !it.solved && it.dayCount == DayCount(1)) }
            left("playing 0 ${level.title}\ndays 0 true", level.garden).let { assertTrue(it.uncounted && it.bedToLive == null && it.dayCount.wrong == 0) }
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
                game.sitInAll()
                assertEquals(stars, game.stars(byEye))
            }
        }
        // The shed stays where an older version had let it go.
        val moved = LEVELS[nap].solvedOnce()
        assertEquals(moved, Game().apply { resume(save(LEVELS[nap], moved)) }.garden)
    }

    @Test
    fun `a garden solved before, and right again, still waits for its days when the app was closed`() {
        val game = Game().apply { open(byEye) }
        game.arrange(game.level.solvedOnce())
        game.sitInAll()
        game.open(0)
        game.open(byEye)
        game.arrange(game.level.solvedOnce())
        for (first in listOf(false, true)) again(game, first).let { assertTrue(it.uncounted && !it.solved) }
    }

    @Test
    fun `the tour leaves the days alone`() {
        val game = Game().apply { open(byEye) }
        game.drag("mint", 2.0, -4.0)
        game.sitInAll()
        val known = game.garden
        val before = game.dayCount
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
        assertEquals(before, game.dayCount)
    }

    @Test
    fun `a tap turns a bed at once where there is nothing to ask for`() {
        val game = Game().apply { open(byEye) }
        val watch = RayWatch(game)
        assertTrue(watch.tapTurns("mint"))
        watch.tick(0.1f)
        assertEquals("mint", watch.bed)
        assertNull(watch.thieves)
        // The place of a bed tells more than rays do, until all is solved.
        game.sitInAll()
        assertNull(watch.thieves)
        game.arrange(game.level.solvedOnce())
        game.sitInAll()
        assertNotNull(watch.thieves)
    }

    @Test
    fun `the strip says what the rule asks for, in two short lines`() {
        val rule = AFTER_LUNCH
        assertNull(ruleOnStrip(null, 9.0))
        for (hour in listOf(9.0, 13.0, 14.5, 16.0)) {
            val words = ruleOnStrip(rule, hour)!!
            assertTrue(words.length <= 34, words)
            assertEquals(hour in rule.hours, "sleeps" in words)
            assertEquals(words, stripWords(false, null, LEVELS[nap].garden.things, null, Known.apply { pulled = true }, words))
        }
    }

    @Test
    fun `at full size it says which bed wants company and which another place`() {
        val game = Game().apply { open(byEye) }
        assertEquals("Spend a day with the tomatoes", game.dayOnStrip())
        game.dayLived("tomato")
        assertEquals("The tomatoes want another place", game.dayOnStrip())
        game.arrange(game.level.solvedOnce())
        game.dayLived("tomato")
        assertEquals("Spend a day with the mint", game.dayOnStrip())
        // Nobody has to pull at the sun first.
        assertEquals(game.dayOnStrip(), stripWords(false, null, game.garden.things, null, Known.apply { pulled = false }, game.dayOnStrip(), first = true))
        game.dayLived("mint")
        assertNull(game.dayOnStrip())
    }

    @Test
    fun `the page has room for what it says about the table`() {
        for (words in listOf(ONLY_SHADOWS, ALL_IN_PLACE)) assertTrue(words.length <= 90, words)
    }
}
