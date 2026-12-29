package com.erwannl.sixhours

import androidx.compose.runtime.snapshots.Snapshot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import sixhours.DOTS_PER_METRE
import sixhours.INTO_THE_LIGHT
import sixhours.LEVELS

class ShortVisitTest {
    private fun Game.all() = listOf(saved(), progress(), levelIndex, garden, moves, canUndo, hint, hour, season, tableTurn, reading, answering, satInBed, LEVELS.indices.map { listOf(stars(it), best(it), unlocked(it)) })

    private fun Game.carry(id: String, x: Double, z: Double) {
        grab(placing = true, id)
        move(id, x, z)
        release()
    }

    /** Plays [steps] at a table that follows the visit, and lets that catch up after each. */
    private fun atTable(visit: ShortVisit, away: () -> Boolean = { false }, vararg steps: () -> Unit) = runBlocking {
        val job = launch { visit.follow(away) }
        suspend fun settle() = repeat(6) {
            Snapshot.sendApplyNotifications()
            yield()
        }
        settle()
        for (step in steps) {
            step()
            settle()
        }
        job.cancelAndJoin()
    }

    private fun Game.pullSun(to: Double) {
        grab(placing = false)
        showHour(to)
        release()
    }

    /** A player in the middle of garden 4, and one who has just begun. */
    private fun players() = listOf(
        Game().apply { resume(null) },
        Game().apply {
            resume(null)
            carry("tomato", 3.0, -1.5)
            open(3)
            carry("tomato", 3.0, 2.0)
            showHour(15.2)
        },
    )

    @Test
    fun `the player's own acts lead through it, and their game is as it was`() {
        for (game in players()) {
            val before = game.all()
            val visit = ShortVisit(game)
            visit.start()
            assertTrue(visit.on && game.touring && game.visiting && !game.reading)
            assertEquals(LEVELS[0].garden, game.garden)
            atTable(visit, steps = arrayOf(
                { assertEquals(VisitStep.SUN, visit.step); game.grab(placing = false); game.showHour(15.0) },
                // Not while it is in hand.
                { assertEquals(VisitStep.SUN, visit.step); game.release() },
                { assertEquals(VisitStep.BED, visit.step); game.carry("tomato", -1.5, 0.75) },
                { assertEquals(VisitStep.BED, visit.step); game.carry("tomato", INTO_THE_LIGHT.x, INTO_THE_LIGHT.z) },
                { assertEquals(VisitStep.PLACE, visit.step); game.answerComes(); assertFalse(game.answering) },
            ))
            // From the place of the bed on to the next garden, which only comes with the next table.
            var inside = true
            visit.steppingInside()
            visit.arrived(theEnd = false)
            visit.goOn()
            assertEquals(0, game.levelIndex)
            assertEquals(before.take(2), listOf(game.saved(), game.progress()))
            inside = false
            atTable(visit, { inside })
            assertEquals(VisitStep.DAY, visit.step)
            assertTrue(game.level.byEye && game.levelIndex == 6)
            game.dayLived(game.garden.beds.first().id)
            visit.goOn()
            assertEquals(VisitStep.ENDING, visit.step)
            // Only the last scene is the end of it, not the garden once more.
            visit.arrived(theEnd = false)
            assertEquals(VisitStep.ENDING, visit.step)
            visit.arrived(theEnd = true)
            assertEquals(VisitStep.OVER, visit.step)
            visit.tidyUp()
            assertFalse(game.touring || game.visiting)
            assertEquals(before, game.all())
        }
    }

    @Test
    fun `left at any step, it leaves nothing behind, and begins anew`() {
        for (game in players()) for (after in 0..4) {
            val before = game.all()
            val visit = ShortVisit(game)
            visit.start()
            if (after > 0) atTable(visit, steps = arrayOf({ game.pullSun(17.0) }))
            repeat(after - 1) { visit.goOn(); atTable(visit) }
            visit.tidyUp()
            assertEquals(before, game.all(), "after $after")
            visit.start()
            assertEquals(VisitStep.SUN, visit.step)
            // The sun of the last visit counts for nothing.
            atTable(visit)
            assertEquals(VisitStep.SUN, visit.step)
            visit.tidyUp()
        }
    }

    @Test
    fun `whoever leaves on the way into the garden has called it off, and later nobody has`() {
        val visit = ShortVisit(Game())
        visit.start()
        visit.steppingInside()
        assertFalse(visit.calledOff)
        visit.stop()
        assertTrue(visit.calledOff)
        visit.steppedBack()
        assertFalse(visit.calledOff)
        visit.start()
        visit.steppingInside()
        visit.arrived(theEnd = false)
        visit.stop()
        assertFalse(visit.calledOff)
    }

    @Test
    fun `left while the garden opens, the table has the player at once, but not on the way back`() {
        val visit = Visit.short
        try {
            visit.start()
            assertEquals(Visit.game.level.garden to LEVELS[0].place, Visit.game.waiting)
            visit.steppingInside()
            Visit.inside = true
            assertFalse(Visit.inVain)
            visit.stop()
            assertTrue(Visit.inVain)
            assertFalse(Visit.arrive())
            Visit.shrinking = true
            assertFalse(Visit.inVain)
        } finally {
            Visit.inside = false
            Visit.shrinking = false
            visit.tidyUp()
            visit.steppedBack()
        }
        assertNull(Visit.game.waiting)
    }

    @Test
    fun `whoever leaves after a garden did not open calls off nothing`() {
        val visit = ShortVisit(Game())
        visit.start()
        visit.steppingInside()
        visit.steppedBack()
        visit.stop()
        assertFalse(visit.calledOff)
    }

    @Test
    fun `what it says fits, and warns of the ending before it comes`() {
        for (step in VisitStep.entries) for (tried in listOf(false, true)) {
            val words = visitWords(step, tried)
            if (step < VisitStep.ENDING) assertTrue(words.length <= 90, words)
            assertTrue(visitButton(step).length <= 28)
        }
        assertTrue("tells how the story ends" in visitWords(VisitStep.ENDING, false))
    }

    /** At full size a sign hangs as large as its distance makes it: 0.85 of a radian for so many dots as a metre has. */
    @Test
    fun `the verdict on a sign at full size is read at a glance`() {
        fun degrees(size: Int) = Math.toDegrees(size * 0.71 * 0.85 / DOTS_PER_METRE)
        assertTrue(degrees(VERDICT) >= 1.0, "${degrees(VERDICT)}")
        assertTrue(degrees(SIGN_NOTE) >= 0.6 && degrees(SIGN_WISH) >= 0.6)
    }

    @Test
    fun `with something in hand nothing is known to be solved, and the number comes when it is let go`() {
        val game = Game()
        game.grab(placing = true, "tomato")
        game.move("tomato", INTO_THE_LIGHT.x, INTO_THE_LIGHT.z)
        assertTrue(game.placing && !game.solved)
        game.release()
        assertTrue(!game.placing && game.solved)
        assertNull(game.heldBed)
    }
}
