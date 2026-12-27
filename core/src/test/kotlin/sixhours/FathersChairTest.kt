package sixhours

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FathersChairTest {
    private val level = LEVELS.first { it.title == CHAIR_GARDEN }
    private val sun = Sun(level.place.latitude, level.seasons.single().dayOfYear)

    /** As the hints solve it, and in 150 other ways that a player may find. */
    private val solved =
        Solver(level).let { solver ->
            val random = Random(3)
            val others = generateSequence { solver.anyLayout(random) }.filter { solver.judge(it).missed == 0.0 }.map(solver::garden)
            listOf(level.solvedOnce()) + others.take(150)
        }

    private fun Garden.places(player: Spot, step: Double = 0.2) =
        (-25..25).flatMap { i -> (-25..25).map { i * step to it * step } }.filter { (x, z) -> chairFits(x, z, player) }

    @Test
    fun `it is the garden with the ferns, and her words are as short as her answers`() {
        assertEquals("Company for the ferns", CHAIR_GARDEN)
        solved.take(20).forEach { assertTrue(level.solvedBy(it)) }
        assertTrue(CHAIR_ASKS.length <= 140 && CHAIR_THANKS.length <= 95)
        assertTrue(CHAIR_HOUR > 12 && CHAIR_HOUR < sun.sunset)
    }

    @Test
    fun `at first the sun is in his eyes, beside the ferns, where the player can take the chair`() {
        var inSight = 0
        for (garden in solved) {
            val spot = garden.standingSpot(sun)
            val props = garden.propsAround(spot, sun)
            val table = Stand(TIPPED, garden.bestTurn(TIPPED, level.place.latitude)).eye * (1 / METRE_ON_TABLE)
            for (eye in listOf(Vec(spot.x, EYE_HEIGHT, spot.z), table)) {
                val chair = assertNotNull(garden.chairByFerns(sun, eye, spot, props))
                assertTrue(garden.chairFits(chair.x, chair.z, spot))
                assertTrue(garden.beds.first { it.crop == Crop.FERN }.distance(chair.x, chair.z) < 1.6, "$chair")
                assertTrue(garden.fromChair(chair.x, chair.z, sun, props = props).sun != Seen.HIDDEN, "$chair")
                if (eye != table && garden.chairSeen(chair.x, chair.z, eye)) inSight++
            }
        }
        println("the chair is in sight in $inSight of ${solved.size} gardens")
        assertTrue(inSight >= solved.size * 0.85)
    }

    @Test
    fun `there is shade for him in every solved garden, and never everywhere`() {
        val shares =
            solved.map { garden ->
                val spot = garden.standingSpot(sun)
                val props = garden.propsAround(spot, sun)
                val places = garden.places(spot)
                assertNotNull(garden.bestShade(sun, spot, props))
                places.count { (x, z) -> garden.fromChair(x, z, sun, props = props).sun == Seen.HIDDEN }.toDouble() / places.size
            }
        val sorted = shares.sorted()
        println("shade at four: ${shares[0]} as the hints have it, ${sorted[0]} to ${sorted.last()}, half of them over ${sorted[sorted.size / 2]}, ${shares.count { it in 0.05..0.25 }} of ${shares.size} within 5 to 25 %")
        assertTrue(shares[0] in 0.05..0.25)
        assertTrue(sorted[sorted.size / 2] in 0.05..0.25)
        assertTrue(shares.count { it in 0.05..0.25 } >= shares.size * 0.8)
        assertTrue(sorted[0] > 0.004 && sorted.last() < 0.3)
    }

    @Test
    fun `what hides the sun is really before all of it, by the rules of light`() {
        val garden = solved[0]
        val way = sun.direction(CHAIR_HOUR)
        val spot = garden.standingSpot(sun)
        val said = mutableSetOf<Seen>()
        for ((x, z) in garden.places(spot)) {
            val look = garden.fromChair(x, z, sun)
            said += look.sun
            val lit = garden.isLit(Vec(x, EYES_IN_CHAIR, z), way)
            if (look.sun == Seen.HIDDEN) {
                assertTrue(!lit)
                assertTrue(garden.things.any { it.kind.label.lowercase() == look.by && it.shades(Vec(x, EYES_IN_CHAIR, z), way) })
            }
            if (look.sun == Seen.CLEAR) assertTrue(lit)
        }
        assertEquals(setOf(Seen.HIDDEN, Seen.OVER, Seen.UNDER, Seen.PAST, Seen.CLEAR), said)
        assertEquals(Seen.DOWN, garden.fromChair(0.0, 0.0, sun, sun.sunset + 0.1).sun)
    }

    @Test
    fun `the shade of noon is not the shade of four`() {
        val tree = Garden(listOf(Thing("tree", Kind.TREE, 0.0, 0.0)))
        // Right north of the trunk, where whoever tries it at noon is content.
        assertEquals(Seen.HIDDEN, tree.fromChair(0.0, -2.0, sun, 12.0).sun)
        assertEquals(FromChair(Seen.UNDER, "tree"), tree.fromChair(0.6, 0.6, sun))
        val way = sun.direction(CHAIR_HOUR)
        val shed = Garden(listOf(Thing("shed", Kind.SHED, 0.0, 0.0, turned = true)))
        fun behind(far: Double) = shed.fromChair(-way.x / hypot(way.x, way.z) * far, -way.z / hypot(way.x, way.z) * far, sun)
        assertEquals(FromChair(Seen.HIDDEN, "shed"), behind(1.6))
        assertEquals(FromChair(Seen.OVER, "shed"), behind(4.5))
    }

    @Test
    fun `whoever sits has the evening before them, and the ground where a chair would be`() {
        for (garden in solved.take(40)) {
            val spot = garden.standingSpot(sun)
            for ((x, z) in garden.places(spot, 0.5)) {
                val view = garden.chairAt(x, z, sun).view
                val at = view.around(sun.direction(CHAIR_HOUR) + Vec(x, 0.0, z))
                assertTrue(abs(Math.toDegrees(atan2(at.x, -at.z))) < IN_VIEW, "$view")
                assertEquals(EYE_HEIGHT - EYES_IN_CHAIR, view.sitting().at.y, 1e-9)
            }
        }
    }

    @Test
    fun `the chair goes into nothing, wherever a hand wants it`() {
        for (garden in solved.take(40)) {
            val spot = garden.standingSpot(sun)
            for (i in -8..8) for (j in -8..8) {
                val (x, z) = assertNotNull(garden.chairNear(i * 0.8, j * 0.8, spot))
                assertTrue(garden.chairFits(x, z, spot))
                assertTrue(maxOf(abs(x), abs(z)) <= PLOT / 2 && garden.things.all { it.distance(x, z) >= 0.4 })
                assertTrue(hypot(x - spot.x, z - spot.z) >= 0.8)
            }
            // What fits stays where the hand has it.
            garden.places(spot).take(50).forEach { (x, z) -> garden.chairNear(x, z, spot)!!.let { assertTrue(hypot(it.first - x, it.second - z) < 1e-6) } }
        }
    }

    @Test
    fun `it takes no light from any bed`() {
        val chair = Thing(CHAIR, Kind.BED, 0.0, 0.0)
        assertTrue((0 until 16).none { chair.shades(Vec(0.0, 0.0, 0.0), Vec(sin(it * PI / 8), 0.3, cos(it * PI / 8)).unit()) })
        assertTrue(LEVELS.none { level -> level.garden.things.any { it.id == CHAIR } })
    }

    @Test
    fun `without ferns there is no chair`() = assertNull(LEVELS[0].garden.chairByFerns(sun, Vec(0.0, 10.0, 10.0)))

    @Test
    fun `where it was given its shade is kept, and nonsense is not`() {
        val some = Progress(chair = 2.75 to -1.5)
        assertEquals(some, Progress.restore(some.save()))
        for (line in listOf("chair", "chair 1", "chair 1 x", "chair 7 0", "chair NaN 0", "chair 1 2 3")) assertNull(Progress.restore(line).chair, line)
        assertNull(Progress.restore("solved 2 Behind the house").chair)
    }
}
