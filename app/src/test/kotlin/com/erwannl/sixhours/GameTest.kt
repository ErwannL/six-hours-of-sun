package com.erwannl.sixhours

import kotlinx.coroutines.runBlocking
import sixhours.BedDay
import sixhours.Crop
import sixhours.Garden
import sixhours.Kind
import sixhours.LAST_LETTER
import sixhours.LETTERS
import sixhours.LEVELS
import sixhours.OWN_START
import sixhours.Progress
import sixhours.Sun
import sixhours.arrival
import sixhours.leavesRoom
import sixhours.save
import kotlin.math.hypot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class GameTest {
    private fun Game.drag(id: String, x: Double, z: Double) {
        grab(placing = true, id)
        move(id, x, z)
        release()
    }

    /** Does what the hints say until the garden is solved. */
    private fun Game.solve() {
        var asked = 0
        while (!solved) {
            assertTrue(asked++ < 10)
            runBlocking { hint() }
            if (nothingToMove) {
                garden.beds.forEach { dayLived(it.id) }
                continue
            }
            val hint = assertNotNull(hint)
            level.nap?.let { showHour(it.hours.start) }
            drag(hint.thingId, hint.x, hint.z)
            if (garden[hint.thingId].turned != hint.turned) turn(hint.thingId)
            // A spot that is only free for a turned thing.
            drag(hint.thingId, hint.x, hint.z)
        }
    }

    @Test
    fun `the place of a bed is offered once a garden is solved, until the player has been in one`() {
        val game = Game()
        assertNull(game.bedToOffer)
        game.solve()
        assertEquals("tomato", game.bedToOffer?.id)
        game.open(1)
        assertNull(game.bedToOffer)
        game.solve()
        assertNotNull(game.bedToOffer)
        game.satInBed = true
        assertNull(game.bedToOffer)
    }

    @Test
    fun `another date is shown without letting go of the bed in hand`() {
        val game = Game().apply { open(LEVELS.indexOfFirst { it.title == "Home for the winter" }) }
        val (first, second) = game.level.seasons
        game.showHour(17.5)
        game.grab(placing = true, "fern")
        game.move("fern", 3.5, -4.25)
        game.show(second)
        assertEquals(listOf(second, "fern", true, true), listOf(game.season, game.heldBed, game.placing, game.holding))
        assertEquals(3.5, game.garden["fern"].x)
        // The same garden under another sun, which has set earlier.
        assertEquals(second.dayOfYear, game.sun.dayOfYear)
        assertEquals(game.sun.sunset, game.hour)
        game.move("fern", 3.5, -4.0)
        game.release()
        game.show(first)
        assertEquals(1, game.moves)
        game.undo()
        assertEquals(game.level.garden, game.garden)
    }

    @Test
    fun `a garden is only solved once the thing is let go`() {
        val game = Game()
        runBlocking { game.hint() }
        val hint = game.hint!!
        game.grab(placing = true)
        game.move(hint.thingId, hint.x, hint.z)
        assertFalse(game.solved)
        assertEquals(0, game.stars(0))
        assertEquals(0, game.moves)
        game.release()
        assertTrue(game.solved)
        assertEquals(listOf(3, 1, 1), listOf(game.stars(0), game.best(0), game.moves))
        assertNull(game.hint)
    }

    @Test
    fun `dragging the sun is not a move and does not take the victory back`() {
        val game = Game().apply { solve() }
        game.grab(placing = false)
        assertTrue(game.solved)
        game.release()
        assertEquals(1, game.moves)
    }

    @Test
    fun `following the hints solves every garden, and opens them one after the other`() {
        val game = Game()
        for (i in LEVELS.indices) {
            assertTrue(game.unlocked(i))
            game.open(i)
            game.solve()
            assertTrue(game.stars(i) >= 2, "${LEVELS[i].title}: ${game.moves} moves")
            assertEquals(i == LEVELS.lastIndex, game.isLast)
        }
        assertFalse(game.unlocked(LEVELS.size))
        assertEquals(0, game.stars(99))
    }

    @Test
    fun `a hint goes away when something else is done`() {
        val game = Game().apply { open(1) }
        runBlocking { game.hint() }
        assertEquals("tomato", game.hint?.thingId)
        game.drag("fern", 3.5, -3.0)
        assertNull(game.hint)
        runBlocking { game.hint() }
        game.clearHint()
        assertNull(game.hint)
    }

    @Test
    fun `putting it back starts the count again and can be undone`() {
        val game = Game().apply { open(1) }
        game.drag("tomato", -3.0, -3.0)
        game.turn("fence")
        assertEquals(2, game.moves)
        game.restart()
        assertEquals(0, game.moves)
        assertEquals(LEVELS[1].garden, game.garden)
        game.undo()
        assertEquals(2, game.moves)
    }

    @Test
    fun `a new game takes up where the old one was, whichever text comes first`() {
        val old = Game().apply { solve() }
        old.open(1)
        repeat(3) { old.drag("tomato", if (it % 2 == 0) -3.0 else -2.0, -3.0) }
        val (saved, progress) = old.saved() to old.progress()
        for (progressFirst in listOf(false, true)) {
            val new = Game()
            if (progressFirst) new.resumeProgress(progress)
            new.resume(saved)
            if (!progressFirst) new.resumeProgress(progress)
            assertEquals(old.garden, new.garden)
            assertEquals(listOf(1, 3, 3, 1), listOf(new.levelIndex, new.moves, new.stars(0), new.best(0)))
            assertEquals(progress, new.progress())
        }
    }

    @Test
    fun `starting the game again does not make a clumsy victory a good one`() {
        val old = Game()
        repeat(4) { old.drag("tomato", if (it % 2 == 0) -1.0 else -1.5, 0.5) }
        old.solve()
        assertEquals(1, old.stars(0))
        val new = Game().apply { resumeProgress(old.progress()); resume(old.saved()) }
        assertTrue(new.solved)
        assertEquals(1, new.stars(0))
    }

    @Test
    fun `a save from before there was progress still opens, and keeps its gardens open`() {
        val game = Game()
        game.resume(save(LEVELS[5], LEVELS[5].garden.move("lettuce", 1.0, 0.0)))
        game.resumeProgress(null)
        assertEquals(5, game.levelIndex)
        assertEquals(1, game.moves)
        assertTrue(game.unlocked(5) && game.unlocked(2) && !game.unlocked(6))
        game.resume("nonsense")
        assertEquals(0, game.levelIndex)
    }

    @Test
    fun `a solved save from before there was progress counts`() {
        val solved = Game().apply { solve() }.saved()
        val game = Game().apply { resume(solved); resumeProgress(null) }
        assertEquals(3, game.stars(0))
    }

    @Test
    fun `the player's own garden has no goal, any place and any day`() {
        val game = Game().apply { openOwn() }
        assertTrue(game.own && game.canAdd)
        assertEquals(OWN_START, game.garden)
        for (latitude in listOf(-80.0, 0.0, 69.6, 80.0)) for (day in listOf(1, 172, 355)) {
            game.setLatitude(latitude)
            game.setDay(day)
            assertEquals(day, game.season.dayOfYear)
            assertEquals(latitude, game.level.place.latitude)
            assertTrue(game.days.getValue(game.season).isNotEmpty())
            assertFalse(game.solved)
        }
        runBlocking { game.hint() }
        assertNull(game.hint)
        assertTrue(game.add(Kind.BED, Crop.FERN))
        game.remove("house")
        assertEquals(listOf("tomato", "tree", "fern"), game.garden.things.map { it.id })
        game.undo()
        assertEquals(4, game.garden.things.size)
        while (game.canAdd) assertTrue(game.add(Kind.FENCE))
        assertFalse(game.add(Kind.FENCE))
    }

    @Test
    fun `the player's own garden is kept, when leaving it and when closing the game`() {
        val game = Game().apply { openOwn() }
        game.setLatitude(-33.9)
        game.setDay(100)
        game.remove("tree")
        val made = game.garden
        val closed = Game().apply { resume(game.saved()); resumeProgress(game.progress()) }
        assertTrue(closed.own)
        assertEquals(made, closed.garden)
        assertEquals(-33.9, closed.level.place.latitude)
        game.open(2)
        val later = Game().apply { resume(game.saved()); resumeProgress(game.progress()) }
        assertEquals(2, later.levelIndex)
        later.openOwn()
        assertEquals(made, later.garden)
        assertEquals("10 April", later.season.label)
    }

    @Test
    fun `things can only be added to one's own garden`() {
        val game = Game()
        assertFalse(game.canAdd || game.add(Kind.SHED))
        game.remove("tree")
        assertEquals(LEVELS[0].garden, game.garden)
    }

    @Test
    fun `the hour goes round the clock where the sun never sets`() {
        val game = Game().apply { open(LEVELS.indexOfFirst { it.title == "The sun that never sets" }) }
        game.showHour(24.5)
        assertEquals(0.5, game.hour, 1e-9)
        game.open(0)
        game.showHour(24.5)
        assertEquals(game.sun.sunset, game.hour)
    }

    @Test
    fun `a fresh game has nothing to tell`() =
        assertEquals(Progress(reached = LEVELS[0].title, playing = LEVELS[0].title to 0), Progress.restore(Game().apply { resume(null) }.progress()))

    @Test
    fun `the pages of the own garden find words for any day and any shelf`() {
        assertEquals("the noon sun is 89° high" to "13.4 h from sunrise to sunset", Sun(-22.9, 355).let { noonInWords(it) to dayInWords(it) })
        assertEquals("the noon sun stays down" to "the sun never rises", Sun(80.0, 355).let { noonInWords(it) to dayInWords(it) })
        assertEquals("the sun never sets", dayInWords(Sun(80.0, 172)))
        val all = Kind.entries.toSet()
        assertTrue("3 of 12" in shelfNote(3, all))
        assertTrue("pale" in shelfNote(7, all - Kind.HOUSE))
        assertTrue("first" in shelfNote(12, emptySet()))
    }

    @Test
    fun `a letter opens its garden until it is read, and can be read again`() {
        val game = Game().apply { resume(null) }
        assertTrue(game.reading)
        assertEquals(LETTERS[0], game.letter)
        // Nobody has to read it: whoever takes the sun puts it away too.
        game.grab(placing = false)
        assertFalse(game.reading)
        game.release()
        game.open(1)
        assertTrue(game.reading)
        game.drag("tomato", -3.0, -1.0)
        assertFalse(game.reading)
        assertEquals(LETTERS.take(2), game.found)
        game.openLetter()
        assertTrue(game.reading)
        game.putLetterAway()
        game.open(2)
        assertTrue(game.reading)
        game.open(1)
        assertFalse(game.reading)
        game.openOwn()
        game.openLetter()
        assertFalse(game.reading)
    }

    @Test
    fun `her answer comes when a garden is solved, and goes when the player goes on`() {
        val game = Game().apply { resume(null) }
        game.answerComes()
        assertFalse(game.answering)
        game.solve()
        assertFalse(game.answering)
        game.answerComes()
        assertTrue(game.answering && !game.reading)
        game.grab(placing = false)
        assertFalse(game.answering)
        game.release()
        game.answerComes()
        game.open(1)
        assertTrue(game.reading && !game.answering)
        // The player's own garden asks for nothing, and nobody answers.
        game.openOwn()
        game.answerComes()
        assertFalse(game.answering)
    }

    @Test
    fun `the game knows what is in hand, and that nothing is`() {
        val game = Game().apply { resume(null) }
        assertFalse(game.holding)
        game.grab(placing = true, "tomato")
        assertTrue(game.holding && game.heldBed == "tomato")
        game.release()
        assertTrue(!game.holding && game.heldBed == null)
        game.grab(placing = true, "shed")
        assertTrue(game.holding && game.heldBed == null)
        game.undo()
        assertFalse(game.holding)
        // A tour that is stopped with the bed in the air leaves nothing in hand.
        game.startTour()
        game.grab(placing = true, "tomato")
        game.endTour()
        assertTrue(!game.holding && game.heldBed == null)
    }

    @Test
    fun `asking for a hint puts the letter away`() {
        val game = Game().apply { open(2) }
        runBlocking { game.hint() }
        assertFalse(game.reading)
        assertNotNull(game.hint)
    }

    @Test
    fun `read letters stay read when the game starts again, whichever text comes first`() {
        val old = Game().apply { open(1); putLetterAway() }
        for (progressFirst in listOf(false, true)) {
            val new = Game()
            if (progressFirst) new.resumeProgress(old.progress())
            new.resume(old.saved())
            if (!progressFirst) new.resumeProgress(old.progress())
            assertFalse(new.reading)
            assertEquals(listOf(LETTERS[1]), new.found)
        }
        // A save from before there were letters: they arrive now, but not on top of a solved garden.
        val solved = Game().apply { solve() }
        val oldText = solved.progress().lines().filterNot { it.startsWith("letter") }.joinToString("\n")
        val new = Game().apply { resume(solved.saved()); resumeProgress(oldText) }
        assertTrue(new.solved && !new.reading)
        assertEquals(listOf(LETTERS[0]), new.found)
    }

    @Test
    fun `the last letter comes when every garden is solved, whichever was the last`() {
        val game = Game()
        for (i in LEVELS.indices.reversed()) {
            assertFalse(game.lastLetterWaits)
            game.open(i)
            game.solve()
        }
        assertTrue(game.lastLetterWaits)
        assertEquals(LETTERS + LAST_LETTER, game.found)
        game.read(LAST_LETTER)
        assertFalse(game.lastLetterWaits)
        assertEquals(LETTERS + LAST_LETTER, game.found)
    }

    @Test
    fun `the tour neither opens nor closes the letter of the player`() {
        val unread = Game().apply { resume(null) }
        unread.startTour()
        // The page goes away with its letter, and the tour takes a bed.
        unread.putLetterAway()
        unread.open(0)
        unread.drag("tomato", 3.0, -1.5)
        unread.endTour()
        assertTrue(unread.reading)
        unread.putLetterAway()
        assertEquals(listOf(LETTERS[0]), unread.found)
        // Stopped in a garden whose letter the player has not had yet.
        unread.startTour()
        unread.open(1)
        unread.endTour()
        assertFalse(unread.reading)
    }

    @Test
    fun `the lesson waits for a bed that moves, not for one that turns`() {
        val start = LEVELS[0].garden
        assertFalse(start.turn("tomato").isMovedFrom(start))
        assertTrue(start.move("tomato", 3.0, -1.5).isMovedFrom(start))
    }

    @Test
    fun `a garden that is solved in another way has no hint left`() {
        val game = Game()
        runBlocking { game.hint() }
        game.showPlace()
        val hint = game.hint!!
        val spots = (-16..16).flatMap { x -> (-16..16).map { z -> x / 4.0 to z / 4.0 } }.filter { (x, z) -> hypot(x - hint.x, z - hint.z) > 0.5 }
        // Its shape would stay on the lawn: a solved garden has no button that takes it away.
        val (x, z) = spots.first { (x, z) -> game.garden.move(hint.thingId, x, z).let { it != game.garden && game.level.solvedBy(it) } }
        game.drag(hint.thingId, x, z)
        assertTrue(game.solved)
        assertNull(game.hint)
        assertNull(game.hintPlace)
    }

    @Test
    fun `a hint lets go of a bed that is happy somewhere else`() {
        val game = Game().apply { open(1) }
        runBlocking { game.hint() }
        game.showPlace()
        val hint = game.hint!!
        assertEquals("tomato", hint.thingId)
        val spots = (-16..16).flatMap { x -> (-16..16).map { z -> x / 4.0 to z / 4.0 } }.filter { (x, z) -> hypot(x - hint.x, z - hint.z) > 0.5 }
        fun after(x: Double, z: Double) = game.garden.move(hint.thingId, x, z).takeIf { it != game.garden && !game.level.solvedBy(it) }
        fun hours(garden: Garden) = BedDay(garden, garden[hint.thingId], game.sun).hours
        val good = spots.first { (x, z) -> after(x, z)?.let { hours(it) > 6.5 } == true }
        val bad = spots.first { (x, z) -> after(x, z)?.let { hours(it) < 5.5 } == true }
        game.drag(hint.thingId, bad.first, bad.second)
        assertEquals(hint, game.hint)
        game.drag(hint.thingId, good.first, good.second)
        assertNull(game.hint)
        assertFalse(game.solved)
        // The next one is about whoever is not happy yet, or gives them room.
        runBlocking { game.hint() }
        assertTrue(game.hint != null && game.hint != hint)
    }

    @Test
    fun `nobody who stands where the hint wants its thing is shown that place`() {
        val game = Game().apply { open(2) }
        runBlocking { game.hint() }
        game.showPlace()
        val there = game.hintPlace!!
        val near = game.level.arrival(game.garden, game.sun, 15.0)
        assertFalse(there.leavesRoom(near) || game.landing(there.id, there.x, there.z, near).free)
        assertNull(game.hintPlace(near))
        assertEquals(there, game.hintPlace(game.level.arrival(game.garden, game.sun, 10.0)))
    }

    @Test
    fun `a hint first says what is wrong, and shows the place when asked again`() {
        val game = Game()
        game.showPlace()
        assertFalse(game.placeShown)
        runBlocking { game.hint() }
        assertNotNull(game.hint)
        assertFalse(game.placeShown)
        assertNull(game.hintPlace)
        game.showPlace()
        assertTrue(game.placeShown)
        val hint = game.hint!!
        assertEquals(game.garden[hint.thingId].copy(x = hint.x, z = hint.z, turned = hint.turned), game.hintPlace)
        game.clearHint()
        assertNull(game.hintPlace)
        assertFalse(game.placeShown)
        // The next one begins at the beginning again, whatever became of the last.
        runBlocking { game.hint() }
        game.showPlace()
        game.startTour()
        game.open(1)
        assertFalse(game.placeShown)
        game.endTour()
        assertTrue(game.placeShown)
        runBlocking { game.hint() }
        assertFalse(game.placeShown)
    }
}
