package sixhours

import kotlin.random.Random
import kotlin.system.measureNanoTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SolverTest {
    /** Gardens a player may be stuck in: everything put down somewhere, anywhere. */
    private fun Solver.somewhere(count: Int) = Random(11).let { random -> generateSequence { anyLayout(random) }.take(count).map(::garden).toList() }

    @Test
    fun `it counts the same light as the game does`() =
        LEVELS.forEach { level ->
            val solver = Solver(level)
            (solver.somewhere(25) + level.garden).forEach { garden ->
                val missed =
                    level.seasons.sumOf { season ->
                        garden.beds.sumOf { bed ->
                            val hours = BedDay(garden, bed, Sun(level.place.latitude, season.dayOfYear)).hours
                            val wish = bed.crop!!.hours
                            maxOf(0.0, wish.start - hours, hours - wish.endInclusive)
                        }
                    }
                // And what the player's own seat lacks, in the garden that has one.
                val seat = if (level.seat == null) 0.0 else garden.things.minOf(level::seatMisses).also { assertEquals(level.seatShaded(garden), it == 0.0) }
                assertEquals(missed + seat, solver.judge(solver.layout(garden)).missed, 1e-9, level.title)
            }
        }

    @Test
    fun `its plan from the start solves the garden at par`() =
        LEVELS.forEach { level ->
            val plan = Solver(level).plan(level.garden)
            println("PLAN ${level.title}: $plan")
            val end = plan.fold(level.garden) { garden, hint -> garden.follow(hint).also { assertTrue(it.isLegal()) } }
            assertTrue(level.solvedBy(end), level.title)
            assertEquals(level.par, level.leastMoves(end), level.title)
        }

    @Test
    fun `hints lead out of any muddle, and come fast`() {
        for (level in LEVELS) {
            var slowest = 0.0
            var longest = 0
            Solver(level).somewhere(12).forEach { muddle ->
                // As in the game: the solver is new when the first hint is asked for.
                val solver = Solver(level)
                var garden = muddle
                var steps = 0
                while (!level.solvedBy(garden)) {
                    assertTrue(steps++ < 8, "${level.title}: going round in circles from $muddle")
                    var hint: Hint? = null
                    slowest = maxOf(slowest, measureNanoTime { hint = solver.hint(garden) } / 1e6)
                    garden = garden.follow(assertNotNull(hint, "${level.title}: no hint for $garden"))
                    assertTrue(garden.isLegal())
                }
                longest = maxOf(longest, steps)
            }
            println("HINT ${level.title}: at most ${slowest.toInt()} ms, $longest steps")
            // Far below what a player waits for, because a headset is slower than this machine.
            assertTrue(slowest < 3000, "${level.title}: $slowest ms")
        }
    }

    @Test
    fun `there is nothing to say about a solved garden`() {
        val level = LEVELS[0]
        val solver = Solver(level)
        assertNull(solver.hint(level.garden.follow(assertNotNull(solver.hint(level.garden)))))
    }

    @Test
    fun `a hint helps until its thing is there or something else moves`() {
        val garden = LEVELS[1].garden
        val hint = Hint("fern", 4.0, -3.0, true)
        val turned = garden.turn("fern")
        assertTrue(hint.stillHelps(garden, turned))
        assertTrue(hint.stillHelps(turned, turned.move("fern", 3.0, -3.0)))
        assertFalse(hint.stillHelps(turned, turned.move("fern", 4.0, -3.25)))
        assertFalse(hint.stillHelps(garden, garden.move("tomato", -3.0, -3.0)))
        assertFalse(hint.stillHelps(garden, garden.remove("fern")))
    }
}
