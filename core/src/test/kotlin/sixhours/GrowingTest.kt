package sixhours

import kotlin.math.abs
import kotlin.math.sqrt
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class GrowingTest {
    private fun far(a: Vec, b: Vec) = (a - b).let { sqrt(it dot it) }

    private fun growing(level: Level, garden: Garden = level.garden, hour: Double = 10.0): Pair<Growing, Spot> {
        val spot = garden.standingSpot(Sun(level.place.latitude, level.seasons[0].dayOfYear), hour)
        return Growing(garden, spot, garden.bestTurn(TIPPED, level.place.latitude)) to spot
    }

    @Test
    fun `the garden ends at true size around the standing spot`() =
        LEVELS.forEach { level ->
            val (growing, spot) = growing(level)
            val end = growing.grow(1.0)
            assertEquals(1.0, end.scale, 1e-9)
            assertEquals(0.0, end.tip, 1e-9)
            assertEquals(0.0, (end.turn - spot.turn).mod(360.0).let { minOf(it, 360 - it) }, 1e-9)
            assertTrue(far(end.at, spot.around(Vec(0.0, 0.0, 0.0))) < 1e-9, "${level.title}: $end")
            assertTrue(far(growing.eyesInGarden(1.0), Vec(spot.x, EYE_HEIGHT, spot.z)) < 1e-9, level.title)
        }

    @Test
    fun `it starts as the model on the table`() {
        val (growing, _) = growing(LEVELS[0])
        val start = growing.straighten(0.0)
        assertEquals(METRE_ON_TABLE, start.scale, 1e-9)
        assertEquals(TIPPED, start.tip, 1e-9)
        assertTrue(far(start.at, Vec(0.0, EYE_HEIGHT, 0.0) - EYE) < 1e-9)
    }

    @Test
    fun `one part of the way goes over into the other without a jump`() =
        LEVELS.forEach { level ->
            val (growing, _) = growing(level)
            val up = growing.straighten(1.0)
            val first = growing.grow(0.0)
            assertTrue(far(up.at, first.at) < 1e-9 && abs(up.scale - first.scale) < 1e-9 && abs(up.turn - first.turn) < 1e-9, level.title)
        }

    @Test
    fun `it only grows, never turns, and never lurches`() =
        LEVELS.forEach { level ->
            val (growing, _) = growing(level)
            val frames = (0..252).map { growing.grow(it / 252.0) }
            frames.zipWithNext().forEach { (a, b) ->
                assertTrue(b.scale >= a.scale, level.title)
                assertTrue(b.scale / a.scale < 1.02, "${level.title}: too fast")
                assertEquals(a.turn, b.turn, 1e-9)
            }
            // The horizon never goes under the player: they always look at the garden from above its ground.
            (0..100).forEach { assertTrue(growing.eyesInGarden(it / 100.0).y >= EYE_HEIGHT - 1e-9, level.title) }
        }

    @Test
    fun `the eyes never pass through a wall in the gardens of the game`() =
        LEVELS.forEach { level ->
            val (growing, spot) = growing(level)
            val high = (0..100).maxOf { growing.eyesInGarden(0.5 + it / 200.0).y }
            println("${level.title}: inside ${growing.inside}, from $high m, at $spot")
            assertEquals(0.0, growing.inside, "${level.title}: through a wall")
        }

    @Test
    fun `nor nearly ever when the things were moved`() {
        var clear = 0
        var all = 0
        LEVELS.forEach { level ->
            val random = Random(3)
            repeat(25) { n ->
                var garden = level.garden
                garden.things.filter { it.movable }.forEach {
                    garden = garden.move(it.id, random.nextDouble(-5.0, 5.0), random.nextDouble(-5.0, 5.0))
                }
                val (growing, _) = growing(level, garden, listOf(6.0, 10.0, 17.0)[n % 3])
                if (growing.inside == 0.0) clear++
                assertTrue(growing.inside < 0.12, "${level.title}: ${growing.inside} of the time inside something")
                all++
            }
        }
        println("a clear way in $clear of $all")
        assertTrue(clear > all * 0.9, "$clear of $all")
    }

    @Test
    fun `on the way back the small garden never stands still, and ends as the seed from which the table grows`() {
        val waits = (0..600).map { sizeAfterWaiting(it / 72.0) }
        assertEquals(1.0, waits.first(), 1e-9)
        waits.zipWithNext().forEach { (a, b) -> assertTrue(b < a && a - b < 0.01, "$a, then $b") }
        // Within the half second that a table usually takes, one sees it move.
        assertTrue(sizeAfterWaiting(0.5) < 0.95)
        assertTrue(sizeAfterWaiting(20.0) > 0.5)
        for (seconds in listOf(0.0, 0.5, 20.0)) {
            val from = sizeAfterWaiting(seconds)
            assertEquals(from, toSeed(from, 0.0), 1e-9)
            assertEquals(fromSeed(0.0), toSeed(from, 1.0), 1e-9)
        }
        assertEquals(1.0, fromSeed(1.0), 1e-9)
    }

    @Test
    fun `it comes down over a house that stands in the player's back`() {
        // Looking north, with the house from 2.5 m to 5 m behind.
        val spot = Spot(0.0, -1.0, 0.0, -1.0)
        val garden = Garden(listOf(Thing("house", Kind.HOUSE, 0.0, 2.75)))
        val growing = Growing(garden, spot, 0.0)
        val over = (0..200).map { growing.eyesInGarden(it / 200.0) }.filter { garden["house"].distance(it.x, it.z) == 0.0 }
        println("over the roof at ${over.minOf { it.y }} m")
        assertTrue(over.isNotEmpty() && over.all { it.y > Kind.HOUSE.height })
        assertEquals(0.0, growing.inside)
    }
}
