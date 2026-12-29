package sixhours

import kotlin.math.hypot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The garden in which the player wants shade at noon too. */
class SeatTest {
    private val level = LEVELS.single { it.seat != null }
    private val seat = level.seat!!
    private val sun = Sun(level.place.latitude, level.seasons[0].dayOfYear)

    private fun Garden.with(id: String, x: Double, z: Double, turned: Boolean = false) =
        Garden(things.map { if (it.id == id) it.copy(x = x, z = z, turned = turned) else it })

    /** Every garden that is one tree away from [garden]. */
    private fun trees(garden: Garden) = Solver(level).let { s -> s.steps(s.layout(garden)).filter { s.things[it.thing].id == "tree" }.map { s.garden(s.after(s.layout(garden), it)) }.toList() }

    @Test
    fun `the rule is where the story has it, and nowhere else`() {
        assertEquals("No shade at noon", level.title)
        assertTrue("put a chair for me under the tree" in letterOf(level)!!.sheets.joinToString())
        assertTrue("in your chair" in level.brief && "noon" in level.brief)
        assertTrue(TOUR_GARDEN.seat == null && OwnGarden().level.seat == null)
        for (other in LEVELS - level) assertTrue(other.seatShaded(other.garden) && other.garden.things.all(other::leavesSeat))
    }

    @Test
    fun `the seat is free when the garden opens, and lies in the noon sun`() {
        assertEquals(1.0, hypot(seat.lookX, seat.lookZ), 1e-9)
        assertTrue(level.garden.things.all { it.leavesRoom(seat) })
        assertFalse(level.seatShaded(level.garden))
        assertEquals(seat, level.arrival(level.garden, sun))
        // The player looks at the ferns, over open lawn, and has the other bed before them too.
        assertTrue(level.garden.firstLook(seat).isOpen)
        assertTrue(level.garden.beds.all { bed -> seat.around(Vec(bed.x, 0.0, bed.z)).let { it.z < 0 && kotlin.math.abs(it.x) < -it.z * 2 } })
    }

    @Test
    fun `at noon no wall helps, wherever it stands, and a tree does`() {
        val solver = Solver(level)
        for (step in solver.steps(solver.layout(level.garden))) {
            val garden = solver.garden(solver.after(solver.layout(level.garden), step))
            if (step.thing != level.garden.things.indexOfFirst { it.id == "tree" }) assertFalse(level.seatShaded(garden))
        }
        val shading = trees(level.garden).filter(level::seatShaded)
        println("SEAT ${shading.size} places for the tree")
        assertTrue(shading.size > 25)
        // Under its leaves, and never against its trunk. Neighbours of such a place are such places: no needle to thread.
        for (garden in shading) assertTrue(garden["tree"].let { hypot(it.x - seat.x, it.z - seat.z) } in 0.8..1.31)
        val light = sun.direction(SEAT_HOUR)
        for (garden in shading) assertTrue(garden.shadesPlayer(seat, light))
        // From ten to two the sun moves enough that the same tree does not serve all day.
        assertTrue(shading.any { !it.shadesPlayer(seat, sun.direction(9.0)) })
    }

    @Test
    fun `the player's own shadow lies at their feet when it matters`() {
        val own = OwnShadow()
        val eyes = Vec(seat.x, EYE_HEIGHT, seat.z)
        var figure: Figure? = null
        repeat(60) { figure = own.tick(eyes, Vec(seat.lookX, 0.0, seat.lookZ), sun.direction(SEAT_HOUR), stands = true, seconds = 0.1) }
        assertTrue(hypot(figure!!.at.x - seat.x, figure!!.at.z - seat.z) < 0.2)
        assertTrue(shadowLength(FIGURE_TALL, sun.direction(SEAT_HOUR)) < 0.05)
        // At ten it is one that one sees without looking down.
        assertTrue(shadowLength(FIGURE_TALL, sun.direction(10.0)) > 0.8)
    }

    @Test
    fun `beds alone are not enough, and neither is the seat`() {
        val alone = level.copy(seat = null)
        val solver = Solver(alone)
        val end = solver.plan(alone.garden).fold(alone.garden) { garden, hint -> garden.follow(hint) }
        assertTrue(alone.solvedBy(end))
        assertFalse(trees(level.garden).any(level::solvedBy))
        val both = Solver(level).plan(level.garden).fold(level.garden) { garden, hint -> garden.follow(hint) }
        assertTrue(level.solvedBy(both) && alone.solvedBy(both))
        assertEquals(2, level.leastMoves(both))
    }

    @Test
    fun `the solver keeps the seat free and gives it real shade`() {
        val solver = Solver(level)
        val random = kotlin.random.Random(3)
        repeat(300) {
            val garden = solver.garden(solver.anyLayout(random) ?: return@repeat)
            assertTrue(garden.things.all { it.leavesRoom(seat) }, "$garden")
        }
        val end = solver.plan(level.garden).fold(level.garden) { garden, hint -> garden.follow(hint) }
        // Not only just: a hand that lands beside the place is forgiven.
        for ((x, z) in listOf(0.1 to 0.0, -0.1 to 0.0, 0.0 to 0.1, 0.0 to -0.1)) assertTrue(level.seatShaded(end.with("tree", end["tree"].x + x, end["tree"].z + z)), "$end")
    }

    @Test
    fun `a hint speaks of the chair exactly when it gives it shade`() {
        val garden = level.garden
        val days = level.seasons.associateWith { garden.beds.map { bed -> bed to BedDay(garden, bed, sun) } }
        for (hint in Solver(level).plan(garden)) {
            val gives = level.seatShaded(garden.follow(hint))
            val words = level.clueOfSeat(hint, garden)
            assertEquals(gives, words != null, "$hint")
            assertTrue((words ?: hint.clue(garden, days)).length <= 125)
        }
        assertNotNull(level.clueOfSeat(Hint("tree", seat.x, seat.z - 1.0, false), garden))
        assertNull(level.clueOfSeat(Hint("shed", 2.0, -1.0, false), garden))
        assertNull(LEVELS[0].clueOfSeat(Hint("tomato", 3.0, 0.0, false), LEVELS[0].garden))
    }

    @Test
    fun `a garden from an older version with the shed on the seat is kept, and can be put right`() {
        val old = level.garden.with("shed", seat.x, seat.z)
        assertEquals(level to old, restore(save(level, old)))
        assertFalse(level.seatShaded(old))
        // The player gets another place, and a hint leads out of it.
        assertTrue(level.arrival(old, sun) != seat)
        var garden = old
        val solver = Solver(level)
        repeat(4) { solver.hint(garden)?.let { garden = garden.follow(it) } }
        assertTrue(level.solvedBy(garden), "$garden")
        assertTrue(garden.things.all { it.leavesRoom(seat) })
    }

    @Test
    fun `the hints for the garden as it opens do not put the trunk before the player's face`() {
        val tree = level.solvedOnce()["tree"]
        val from = seat.around(Vec(tree.x, 0.0, tree.z))
        assertTrue(-from.z <= 0.65 * hypot(from.x, from.z), "$tree")
    }
}
