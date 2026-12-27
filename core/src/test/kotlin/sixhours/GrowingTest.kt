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
    fun `on the way back the small garden never stands still, and is as large as the table that comes`() {
        val waits = (0..600).map { sizeAfterWaiting(it / 72.0) }
        assertEquals(1.0, waits.first(), 1e-9)
        waits.zipWithNext().forEach { (a, b) -> assertTrue(b < a && a - b < 0.01, "$a, then $b") }
        // Within the half second that a table usually takes, one sees it move.
        assertTrue(sizeAfterWaiting(0.5) < 0.95)
        assertTrue(sizeAfterWaiting(20.0) > MEETS_AT)
        for (seconds in listOf(0.0, 0.5, 20.0)) {
            val from = sizeAfterWaiting(seconds)
            assertEquals(from, toMeeting(from, 0.0), 1e-9)
            assertEquals(fromMeeting(0.0), toMeeting(from, 1.0), 1e-9)
        }
        assertEquals(1.0, fromMeeting(1.0), 1e-9)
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

    @Test
    fun `whoever walked and turned finds the small garden before them as at first`() {
        val pose = growing(LEVELS[0]).first.straighten(0.0)
        val first = Head(Vec(0.0, 1.5, -0.2), 5.0)
        // One metre to the right and half a metre on, then a quarter turn to the left.
        val last = Head(Vec(1.0, 1.3, -0.7), 95.0)
        val walked = Walked.between(first, last)!!
        assertTrue(far(pose.at, walked.along(pose, 0.0).at) < 1e-9)
        val end = walked.along(pose, 1.0)
        val before = pose.at - first.at
        val after = end.at - last.at
        // What was ahead, at -z, is now at -x.
        assertEquals(before.z, after.x, 1e-9)
        assertEquals(-before.x, after.z, 1e-9)
        assertEquals(pose.at.y, end.at.y, 1e-9)
        // It leans towards them as before, so the turn comes after the tip.
        assertEquals(90.0, end.faced, 1e-9)
        assertEquals(pose.turn, end.turn)
        assertEquals(pose.tip, end.tip)
        assertEquals(pose.scale, end.scale)
        // The short way round, and nothing at all for whoever stood still.
        assertEquals(-20.0, Walked(Head(first.at, 170.0), Head(first.at, 150.0)).along(pose, 1.0).faced, 1e-9)
        assertEquals(20.0, Walked(Head(first.at, 170.0), Head(first.at, -170.0)).along(pose, 1.0).faced, 1e-9)
        assertTrue(far(Walked(last, last).along(pose, 1.0).at, pose.at) < 1e-9)
    }

    @Test
    fun `a head that nobody found moves nothing`() {
        val good = Head(Vec(0.0, 1.5, 0.0), 0.0)
        val nowhere = listOf(null, Head(Vec(0.0, 0.0, 0.0), 0.0), Head(Vec(Double.NaN, 1.5, 0.0), 0.0), Head(Vec(0.0, 1.5, 40.0), 0.0), Head(Vec(0.0, 1.5, 0.0), Double.NaN))
        for (bad in nowhere) {
            assertEquals(null, Walked.between(good, bad))
            assertEquals(null, Walked.between(bad, good))
        }
    }
}
