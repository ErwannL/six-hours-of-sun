package sixhours

import kotlin.math.hypot
import kotlin.math.tan
import kotlin.math.asin
import kotlin.test.Test
import kotlin.test.assertEquals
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
    fun `every title and every id is there once, and every garden has a fact`() {
        assertEquals(LEVELS.size, LEVELS.distinctBy { it.title }.size)
        LEVELS.forEach { level ->
            assertEquals(level.garden.things.size, level.garden.things.distinctBy { it.id }.size)
            level.garden.things.forEach { assertFalse(' ' in it.id, "${it.id} would break a save") }
            assertTrue(level.fact.isNotEmpty(), level.title)
        }
    }

    @Test
    fun `every level can be solved, takes as many moves as it says, and is harder than the one before`() {
        val ways =
            LEVELS.map { level ->
                val found = ways(level)
                println("WAYS ${level.title}: ${found.inOneMove} in one move, ${found.inTwoMoves} in two, ${"%.2f".format(found.perMille)} per mille of all gardens")
                assertTrue(found.perMille > 0, "${level.title} looks impossible")
                found
            }
        LEVELS.zip(ways).forEach { (level, ways) ->
            // Three is where counting ends: that three moves do is for the solver to show.
            assertEquals(level.par, if (ways.inOneMove > 0) 1 else if (ways.inTwoMoves > 0) 2 else 3, "par of ${level.title}")
        }
        // Where the player wants shade too, one glance says where the tree goes: so only its beds are compared.
        val shares = LEVELS.zip(ways).map { (level, ways) -> if (level.seat == null) ways.perMille else ways(level.copy(seat = null)).perMille }
        LEVELS.indices.drop(1).forEach { i ->
            assertTrue(shares[i] < shares[i - 1] * 1.1, "${LEVELS[i].title} is easier than the one before")
        }
        // From the second garden on, one move is never enough.
        LEVELS.drop(1).forEach { assertTrue(it.par > 1, it.title) }
    }

    @Test
    fun `the first garden is far from solved, and no nudge will do it`() {
        val level = LEVELS[0]
        val bed = level.garden["tomato"]
        assertTrue(BedDay(level.garden, bed, Sun(level.place.latitude, level.seasons[0].dayOfYear)).hours < 2)
        val solver = Solver(level)
        val nearest =
            solver.steps(solver.layout(level.garden))
                .filter { it.missed == 0.0 }
                .minOf { hypot(Solver.metres(it.x) - bed.x, Solver.metres(it.z) - bed.z) }
        assertTrue(nearest > 2, "solved by a nudge of $nearest m")
    }

    private fun noon(level: Level, season: Int = 0) = Sun(level.place.latitude, level.seasons[season].dayOfYear).direction(12.0)

    private fun height(direction: Vec) = Math.toDegrees(asin(direction.y))

    private fun level(title: String) = LEVELS.first { it.title == title }

    @Test
    fun `what the gardens say about the sun is true`() {
        assertEquals(34.0, height(noon(level("North of here"))), 1.0)
        assertTrue(noon(level("Upside down")).z < 0)
        level("Spring and summer").let { (_, _, place, seasons) ->
            val (april, june) = seasons.map { Sun(place.latitude, it.dayOfYear).dayLength }
            assertEquals(2.5, june - april, 0.25)
        }
        assertTrue(1 / tan(asin(noon(level("The shortest day")).y)) > 2)
        level("Both sides of the house").let {
            assertTrue(noon(it, 0).z < -0.3 && noon(it, 1).z > 0.3)
            for (season in it.seasons) assertEquals(12.0, Sun(it.place.latitude, season.dayOfYear).dayLength, 0.05)
        }
        assertTrue(height(noon(level("No shade at noon"))) > 89)
        level("The sun that never sets").let { level ->
            val days = (1..365).filter { Sun(level.place.latitude, it).neverSets }
            assertTrue(days.first() in 135..151 && days.last() in 196..212, "${days.first()} to ${days.last()}")
            val midnight = Sun(level.place.latitude, level.seasons[0].dayOfYear).direction(0.0)
            assertTrue(midnight.y > 0 && midnight.z < 0)
        }
    }

    @Test
    fun `the ferns on the equator are fine on one date only`() {
        val level = level("Both sides of the house")
        val (june, december) = level.seasons.map { BedDay(level.garden, level.garden["fern"], Sun(level.place.latitude, it.dayOfYear)).hours }
        assertTrue(december in Crop.FERN.hours)
        assertTrue(june > 8)
    }

    @Test
    fun `one tree is not enough for two beds unless it serves both`() {
        val level = level("One tree, two beds")
        val end = Solver(level).plan(level.garden).fold(level.garden) { g, hint -> g.follow(hint) }
        assertTrue(level.solvedBy(end))
        val without = end.remove("tree")
        val sun = Sun(level.place.latitude, level.seasons[0].dayOfYear)
        assertTrue(without.beds.none { BedDay(without, it, sun).hours in it.crop!!.hours })
    }

    @Test
    fun `every place has a house to show`() =
        assertEquals(Style.entries.toSet(), LEVELS.map { it.place.style }.toSet())

    @Test
    fun `stars reward few moves`() {
        val level = LEVELS[0].copy(par = 2)
        assertEquals(listOf(3, 3, 2, 2, 1), (1..5).map(level::starsFor))
        assertEquals(listOf(3, 2, 2, 1), (1..4).map(level.copy(par = 1)::starsFor))
    }
}
