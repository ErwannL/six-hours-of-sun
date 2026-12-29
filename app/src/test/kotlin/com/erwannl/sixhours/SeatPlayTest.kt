package com.erwannl.sixhours

import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import sixhours.LEVELS
import sixhours.SEAT_HOUR
import sixhours.Solver
import sixhours.arrival
import sixhours.leavesRoom
import sixhours.save

/** The garden in which the player wants shade at noon too, as it is played. */
class SeatPlayTest {
    private val index = LEVELS.indexOfFirst { it.seat != null }
    private val level = LEVELS[index]
    private val seat = level.seat!!

    private fun Game.drag(id: String, x: Double, z: Double) {
        grab(placing = true, id)
        move(id, x, z)
        release()
    }

    @Test
    fun `happy beds alone do not solve it`() {
        val alone = level.copy(seat = null)
        val game = Game().apply { open(index) }
        for (hint in Solver(alone).plan(alone.garden)) {
            if (game.garden[hint.thingId].turned != hint.turned) game.turn(hint.thingId)
            game.drag(hint.thingId, hint.x, hint.z)
        }
        // Whatever the beds say, the garden and the chair always say the same.
        assertEquals(game.happy.size == 2 && game.seatShaded, game.solved)
        assertEquals(level.solvedBy(game.garden), game.solved)
    }

    @Test
    fun `whoever follows the hints wins three stars at the table, and never has to step in`() {
        val game = Game().apply { open(index) }
        repeat(4) {
            runBlocking { game.hint() }
            val hint = game.hint ?: return@repeat
            if (game.garden[hint.thingId].turned != hint.turned) game.turn(hint.thingId)
            game.drag(hint.thingId, hint.x, hint.z)
        }
        assertTrue(game.solved && game.seatShaded)
        assertEquals(3, game.stars(index))
        game.undo()
        assertFalse(game.solved)
        assertEquals(3, game.stars(index))
    }

    @Test
    fun `nothing can be put on the chair, and the hand is told before`() {
        val game = Game().apply { open(index) }
        for (id in listOf("tree", "shed", "fence")) {
            assertFalse(game.landing(id, seat.x, seat.z).free, id)
            game.drag(id, seat.x, seat.z)
            assertEquals(level.garden, game.garden, id)
        }
        assertEquals(0, game.moves)
        // What the hand is told is what happens, everywhere.
        for (id in listOf("tree", "shed", "fence")) for (x in -10..10) for (z in -10..10) {
            val landing = game.landing(id, x / 2.0, z / 2.0)
            game.grab(placing = true, id)
            game.move(id, x / 2.0, z / 2.0)
            assertEquals(if (landing.free) landing.thing else level.garden[id], game.garden[id])
            game.release()
            if (game.canUndo) game.undo()
        }
    }

    @Test
    fun `whoever stands elsewhere at full size is told that the chair is no place either`() {
        // The shed is on the chair, as an older version allowed it: then the player arrives somewhere else.
        val old = sixhours.Garden(level.garden.things.map { if (it.id == "shed") it.copy(x = seat.x, z = seat.z) else it })
        val game = Game().apply { open(index, old) }
        val spot = level.arrival(old, game.sun)
        assertTrue(spot != seat)
        game.drag("shed", 2.0, 3.5)
        val there = game.garden
        assertTrue(there != old)
        val landing = game.landing("tree", seat.x, seat.z, spot)
        assertTrue(landing.thing.leavesRoom(spot))
        assertFalse(landing.free)
        game.drag("tree", seat.x, seat.z)
        assertEquals(there, game.garden)
    }

    @Test
    fun `old stars stay, and an old garden opens as it was left`() {
        val alone = level.copy(seat = null)
        val old = Solver(alone).plan(alone.garden).fold(alone.garden) { g, h -> sixhours.Garden(g.things.map { if (it.id == h.thingId) it.copy(x = h.x, z = h.z, turned = h.turned) else it }) }
        for ((moves, stars) in listOf(2 to 3, 4 to 2, 9 to 1)) for (first in listOf(false, true)) {
            val progress = "solved $moves ${level.title}\nreached ${level.title}\nplaying $moves ${level.title}"
            val game = Game()
            if (first) game.resumeProgress(progress)
            game.resume(save(level, old))
            if (!first) game.resumeProgress(progress)
            assertEquals(old, game.garden)
            assertEquals(stars, game.stars(index))
            assertEquals(stars, Game().apply { resumeProgress(game.progress()) }.stars(index))
            assertTrue(game.unlocked(index))
        }
    }

    @Test
    fun `the strip tells of the seat in two short lines, and is quiet once there is shade`() {
        for (shaded in listOf(false, true)) for (hour in listOf(8.0, SEAT_HOUR, 15.0)) {
            val words = seatOnStrip(shaded, hour)
            if (words == null) assertTrue(shaded && hour != SEAT_HOUR) else assertTrue(words.length <= 34, words)
        }
        assertNull(seatOnStrip(true, 9.0))
        assertTrue(SEAT_HOUR in NOON)
    }
}
