package sixhours

import java.util.stream.IntStream
import kotlin.math.cos
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** How hard each garden is for somebody who moves things without thinking, and that it gets harder from one to the next. */
class CurveTest {
    /**
     * All shares are in percent of the legal moves, a drag or a turn. [one]: a single move solves it. [last]: after all but the last step of
     * the hints, one more move solves it. [blind]: two moves in a row solve it, whatever they are. For the first garden, where
     * one is enough, that is after a first one in vain.
     */
    private class Row(val garden: Int, val moves: Int, val one: Double, val last: Double, val blind: Double)

    private val table =
        listOf(
            Row(1, 1, one = 81.9, last = 81.9, blind = 81.8),
            Row(2, 2, one = 0.0, last = 4.3, blind = 3.35),
            Row(3, 2, one = 0.0, last = 8.2, blind = 1.93),
            Row(4, 2, one = 0.0, last = 1.5, blind = 0.986),
            Row(5, 2, one = 0.0, last = 2.6, blind = 0.377),
            Row(6, 2, one = 0.0, last = 0.6, blind = 0.154),
            Row(7, 2, one = 0.0, last = 24.3, blind = 0.51),
            Row(8, 2, one = 0.0, last = 3.0, blind = 0.110),
            Row(9, 2, one = 0.0, last = 3.4, blind = 0.027),
            Row(10, 2, one = 0.0, last = 1.2, blind = 0.026),
            Row(11, 2, one = 0.0, last = 0.4, blind = 0.061),
            Row(12, 3, one = 0.0, last = 2.0, blind = 0.0),
        )

    private fun Solver.single(garden: Solver.Layout) = steps(garden).filter { it.moves == 1 }.toList()

    private fun List<Solver.Step>.share() = 100.0 * count { it.missed == 0.0 } / size

    private fun blind(level: Level): Double {
        val solver = Solver(level)
        val start = solver.layout(level.garden)
        val first = solver.single(start)
        val workers = 4
        return IntStream.range(0, workers).parallel().mapToDouble { worker ->
            val own = Solver(level)
            first.indices.filter { it % workers == worker }.sumOf { own.single(own.after(start, first[it])).share() }
        }.sum() / first.size
    }

    @Test
    fun `the table of the gardens is true`() {
        assertEquals(LEVELS.size, table.size)
        for ((level, row) in LEVELS.zip(table)) {
            val solver = Solver(level)
            val plan = solver.plan(level.garden)
            val before = plan.dropLast(1).fold(level.garden) { garden, hint -> garden.follow(hint) }
            val one = solver.single(solver.layout(level.garden)).share()
            val last = solver.single(solver.layout(before)).share()
            val blind = blind(level)
            println("CURVE ${row.garden}: ${level.par} moves, %.1f %% one, %.1f %% last, %.3f %% blind".format(one, last, blind))
            assertEquals(row.moves, level.par, level.title)
            assertEquals(row.one, one, 0.1, level.title)
            assertEquals(row.last, last, 0.1, level.title)
            assertEquals(row.blind, blind, maxOf(0.001, row.blind * 0.01), level.title)
        }
    }

    @Test
    fun `the gardens get harder, and only the first is solved by a push`() {
        assertTrue(table.drop(1).all { it.one == 0.0 && it.moves >= 2 })
        // The first six one after the other, each at least a quarter harder. The seventh is a rest, but harder than the fourth:
        // these shares are for somebody who sees the hours, and there nobody does until the day has passed.
        table.take(6).zipWithNext { a, b -> assertTrue(b.blind < a.blind * 0.75, "garden ${b.garden}") }
        table.drop(6).forEach { assertTrue(it.blind < table[3].blind * 0.75, "garden ${it.garden}") }
        table.drop(7).forEach { assertTrue(it.blind < table[5].blind, "garden ${it.garden}") }
        // In the gardens that everybody plays, the last move is no gift either.
        table.subList(1, 6).forEach { assertTrue(it.last < 20, "garden ${it.garden}") }
    }

    @Test
    fun `in the first seven gardens a hand may miss the place of a hint by 30 cm`() {
        for (level in LEVELS.take(7)) {
            val plan = Solver(level).plan(level.garden)
            val end = plan.fold(level.garden) { garden, hint -> garden.follow(hint) }
            for (id in plan.map { it.thingId }) for (way in 0 until 16) {
                val thing = end[id]
                val roomX = PLOT / 2 - thing.halfX
                val roomZ = PLOT / 2 - thing.halfZ
                val a = Math.PI * way / 8
                val missed = thing.copy(x = (thing.x + 0.3 * cos(a)).coerceIn(-roomX, roomX), z = (thing.z + 0.3 * sin(a)).coerceIn(-roomZ, roomZ))
                val garden = Garden(end.things.map { if (it.id == id) missed else it })
                // Where something else stands, the thing does not go.
                if (end.things.any { it.id != id && it.overlaps(missed) }) continue
                assertTrue(level.solvedBy(garden), "${level.title}: $id at ${missed.x}, ${missed.z}")
            }
        }
    }

    @Test
    fun `the second garden asks who takes the light, the fourth who has the shade`() {
        fun hours(level: Level, garden: Garden, id: String) = BedDay(garden, garden[id], Sun(level.place.latitude, level.seasons[0].dayOfYear)).hours
        val north = LEVELS.first { it.title == "North of here" }
        assertTrue(hours(north, north.garden, "tomato") < 4)
        assertTrue(hours(north, north.garden.remove("fence"), "tomato") > 6.5, "it is the fence alone")
        val south = LEVELS.first { it.title == "Upside down" }
        val fern = Solver(south).plan(south.garden).last()
        assertEquals("fern", fern.thingId)
        assertTrue(south.garden["fern"].copy(x = fern.x, z = fern.z, turned = fern.turned).overlaps(south.garden["tomato"]), "the tomatoes stand where the ferns belong")
    }
}
