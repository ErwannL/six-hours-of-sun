package sixhours

import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.sqrt
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ThievesInsideTest {
    private fun Level.sun() = Sun(place.latitude, seasons[0].dayOfYear)

    private fun Vec.length() = sqrt(this dot this)

    private class Shown(val garden: Garden, val spot: Spot, val control: Pair<Double, Double>, val signs: Map<String, Vec>, val names: Map<String, Vec>)

    /** What the player sees who asks for the light of [bed], with the page and the signs where the app puts them. */
    private fun ask(garden: Garden, spot: Spot, bed: Thing, sun: Sun, hour: Double): Shown {
        val light = sun.direction(hour)
        val control = garden.controlLook(spot, light)
        val signs = garden.signPlaces(spot, control)
        val named = Thieves(garden, bed, sun).named.take(3)
        return Shown(garden, spot, control, signs, garden.namePlaces(spot, control, signs.values, named, light))
    }

    private fun look(at: Vec) = atan2(at.x, -at.z) to atan2(at.y - EYE_HEIGHT, hypot(at.x, at.z))

    /** What is wrong with the names, in words. Measured point by point over each plate, not as they were placed. */
    private fun Shown.faults(): List<String> = names.flatMap { (id, at) ->
        val eye = Vec(spot.x, EYE_HEIGHT, spot.z)
        val line = at - Vec(0.0, EYE_HEIGHT, 0.0)
        val far = line.length()
        val ahead = line.unit()
        val right = Vec(-ahead.z, 0.0, ahead.x).unit()
        val up = Vec(right.y * ahead.z - right.z * ahead.y, right.z * ahead.x - right.x * ahead.z, right.x * ahead.y - right.y * ahead.x)
        val points =
            (-6..6).flatMap { u -> (-3..3).map { v -> at + right * (far * NAME_HALF_WIDE * u / 6) + up * (far * NAME_HALF_HIGH * v / 3) } }
                .map { Vec(spot.x, 0.0, spot.z) + spot.toGarden(it) }
        val own = namePatch(look(at))
        listOfNotNull(
            "too near or far: $far".takeIf { far !in NAME_AWAY.start - 1e-6..NAME_AWAY.endInclusive + 1e-6 },
            "in a wall or under the ground".takeIf {
                points.any { p -> p.y < 0.1 || garden.things.any { it.kind != Kind.BED && it.kind != Kind.TREE && it.distance(p.x, p.z) < 0.1 && p.y < it.kind.height + 0.3 } }
            },
            "behind something".takeIf {
                points.any { p -> garden.things.any { t -> t.crossed(eye, (p - eye).unit())?.let { it.start < (p - eye).length() + 0.05 } == true } }
            },
            "before the page".takeIf {
                own.meets(Patch(control.first - CONTROL_HALF_WIDE, control.first + CONTROL_HALF_WIDE, control.second - CONTROL_HALF_HIGH, control.second + CONTROL_HALF_HIGH))
            },
            "over a bed".takeIf { garden.beds.any { spot.patchOf(it).meets(own) } },
            "over a sign".takeIf {
                signs.values.any { s -> look(s).let { (x, y) -> own.meets(Patch(x - SIGN_HALF_WIDE, x + SIGN_HALF_WIDE, y - SIGN_HALF_HIGH, y + SIGN_HALF_HIGH)) } }
            },
            "over another name".takeIf { names.any { (other, o) -> other != id && namePatch(look(o)).meets(own) } },
        ).map { "$id: $it" }
    }

    @Test
    fun `every name finds its place in all twelve gardens, at any hour`() {
        assertEquals(12, LEVELS.size)
        var asked = 0
        var behind = 0
        for (level in LEVELS) for (season in level.seasons) for (hour in listOf(8.0, 10.0, 12.0, 15.0, 18.0)) {
            val sun = Sun(level.place.latitude, season.dayOfYear)
            val spot = level.garden.standingSpot(sun, hour)
            for (bed in level.garden.beds) {
                val shown = ask(level.garden, spot, bed, sun, hour)
                assertEquals(emptyList(), shown.faults(), "${level.title}, ${bed.id} at $hour from $spot")
                for ((id, at) in shown.names) {
                    asked++
                    val (side, up) = look(at)
                    if (abs(side) > 1.6) behind++
                    val thing = spot.around(Vec(level.garden[id].x, 0.0, level.garden[id].z))
                    val aside = abs((side - atan2(thing.x, -thing.z) + 3 * Math.PI).mod(2 * Math.PI) - Math.PI)
                    assertTrue(aside < 0.6, "${level.title}, ${bed.id} at $hour: the name of the $id is $aside beside it")
                    assertTrue(up in -0.5..0.75, "${level.title}, ${bed.id} at $hour: the name of the $id is at $up")
                }
            }
        }
        println("$asked names, $behind of them behind the player")
        assertTrue(asked > 60)
    }

    @Test
    fun `names keep their place when things were moved`() {
        var good = 0
        var all = 0
        for (level in LEVELS) {
            val random = Random(5)
            val spot = level.garden.standingSpot(level.sun())
            repeat(30) {
                var garden = level.garden
                // As the player can move them inside: never onto their own toes.
                garden.things.filter { it.movable }.forEach { thing ->
                    val next = garden.move(thing.id, random.nextDouble(-5.0, 5.0), random.nextDouble(-5.0, 5.0))
                    if (next[thing.id].leavesRoom(spot)) garden = next
                }
                for (bed in garden.beds) {
                    all++
                    if (ask(garden, spot, bed, level.sun(), 10.0).faults().isEmpty()) good++
                }
            }
        }
        println("names without a fault in $good of $all")
        assertTrue(good > all * 0.97, "$good of $all")
    }

    @Test
    fun `light goes to the sun but never through the player's head`() {
        val eyes = Vec(0.0, EYE_HEIGHT, 0.0)
        val way = Vec(0.0, 1.0, 1.0).unit()
        assertEquals(LIGHT_LONG, (lightEnd(Vec(3.0, 0.0, 0.0), way, eyes) - Vec(3.0, 0.0, 0.0)).length(), 1e-9)
        val from = Vec(0.0, 0.0, -1.7)
        val end = lightEnd(from, way, eyes)
        assertEquals(CLEAR_OF_EYES, (end - eyes).length(), 1e-6)
        assertTrue((end - from).length() < 2.0)
        // Shade that goes past the player keeps the part at its thief, if that is the longer one.
        val (a, b) = shadeEnds(from, from + way * 9.0, eyes)
        assertEquals(CLEAR_OF_EYES, (a - eyes).length(), 1e-6)
        assertEquals(from + way * 9.0, b)
        assertEquals(from to from + way * 0.2, shadeEnds(from, from + way * 0.2, eyes))
    }

    @Test
    fun `no ray of any garden comes near the eyes, and light always leaves the bed`() {
        for (level in LEVELS) {
            val sun = level.sun()
            val spot = level.garden.standingSpot(sun)
            val eyes = Vec(spot.x, EYE_HEIGHT, spot.z)
            for (bed in level.garden.beds) {
                val thieves = Thieves(level.garden, bed, sun)
                for (hour in thieves.samples(12)) {
                    val beam = thieves.beam(hour)!!
                    val drawn = if (beam.thief == null) beam.from to lightEnd(beam.from, beam.way, eyes) else shadeEnds(beam.from, beam.stop, eyes)
                    for (i in 0..50) {
                        val p = drawn.first + (drawn.second - drawn.first) * (i / 50.0)
                        assertTrue((p - eyes).length() > CLEAR_OF_EYES - 1e-6, "${level.title}, ${bed.id} at $hour")
                    }
                    if (beam.thief == null) assertTrue((drawn.second - drawn.first).length() > 0.5, "${level.title}, ${bed.id} at $hour")
                    assertTrue(asin(beam.way.y) > 0)
                }
            }
        }
    }
}
