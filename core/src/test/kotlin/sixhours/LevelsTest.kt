package sixhours

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LevelsTest {
    @Test
    fun `every level starts on legal ground`() =
        LEVELS.forEach { level ->
            val things = level.garden.things
            things.forEach { assertTrue(it.fits(), "${level.title}: ${it.id} is off the plot") }
            for (a in things) for (b in things) {
                if (a !== b) assertFalse(a.overlaps(b), "${level.title}: ${a.id} on ${b.id}")
            }
        }

    @Test
    fun `no level starts solved`() =
        LEVELS.forEach { assertFalse(it.solvedBy(it.garden), it.title) }

    @Test
    fun `every level can be solved, and not by luck alone`() =
        LEVELS.map { it to tries(it, 3000).also { n -> println("${it.title}: $n of 3000 random gardens solve it") } }.forEachIndexed { i, (level, solved) ->
            assertTrue(solved > 0, "${level.title} looks impossible")
            // The first level teaches the drag, so nearly any move may do.
            if (i > 0) assertTrue(solved < 1200, "${level.title} solves itself")
        }

    private fun tries(level: Level, count: Int): Int {
        val random = Random(1)
        val movable = level.garden.things.filter { it.movable }.map { it.id }
        return (1..count).count {
            val garden =
                movable.fold(level.garden) { g, id ->
                    val turned = if (random.nextBoolean()) g.turn(id) else g
                    turned.move(id, random.nextDouble(-5.0, 5.0), random.nextDouble(-5.0, 5.0))
                }
            level.solvedBy(garden)
        }
    }
}
