package sixhours

import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertTrue

/** What fills the first look into the full-size garden: how much of it is a wall close by, sky and grass in the sun. */
class FirstLookTest {
    private class Look(val near: Double, val sky: Double, val lawn: Double)

    /** Look by look over all that one sees at once, more finely than the spot was chosen. */
    private fun look(garden: Garden, spot: Spot, light: Vec): Look {
        val eye = Vec(spot.x, EYE_HEIGHT, spot.z)
        var near = 0
        var sky = 0
        var lawn = 0
        var all = 0
        for (side in -45..45 step 3) for (up in -34..34 step 4) {
            val a = Math.toRadians(side.toDouble())
            val b = Math.toRadians(up.toDouble())
            val ray = Vec((spot.lookX * cos(a) - spot.lookZ * sin(a)) * cos(b), sin(b), (spot.lookZ * cos(a) + spot.lookX * sin(a)) * cos(b))
            all++
            val walls = garden.things.filter { it.kind != Kind.BED && it.kind != Kind.TREE }
            if (walls.any { it.reach(eye, ray, it.halfX, it.halfZ, it.kind.height) < 5 }) near++
            else if (garden.things.none { it.shades(eye, ray) }) {
                if (ray.y > 0) sky++ else if (garden.isLit(eye + ray * (eye.y / -ray.y), light)) lawn++
            }
        }
        return Look(near.toDouble() / all, sky.toDouble() / all, lawn.toDouble() / all)
    }

    /** Every date and hour of [level] with a sun, from eight in the morning to six in the evening. */
    private fun looks(level: Level) =
        level.seasons.flatMap { season ->
            val sun = Sun(level.place.latitude, season.dayOfYear)
            (8..18).map { it.toDouble() }.filter(sun::isUp).map { hour ->
                val light = sun.direction(hour)
                look(level.garden, level.garden.standingSpot(sun, hour), light)
            }
        }

    @Test
    fun `no wall fills the first look, and there is sky in it, at any hour`() =
        LEVELS.forEachIndexed { i, level ->
            val looks = looks(level)
            fun worst(what: (Look) -> Double) = looks.maxOf(what) to looks.minOf(what)
            println("garden ${i + 1}: near wall up to %.2f, sky at least %.2f, sun on the grass %.2f to %.2f".format(worst(Look::near).first, worst(Look::sky).second, worst(Look::lawn).second, worst(Look::lawn).first))
            // The one bed of the first garden lies at the foot of a house: see below.
            if (i == 0) return@forEachIndexed
            assertTrue(looks.all { it.near < 0.36 }, "garden ${i + 1}: a wall fills the view")
            assertTrue(looks.all { it.sky > 0.12 }, "garden ${i + 1}: hardly any sky")
        }

    @Test
    fun `the first garden shows as little of its wall as it can with the bed in the middle of the view`() {
        val level = LEVELS[0]
        val bed = level.garden.beds.single()
        val light = Sun(level.place.latitude, level.seasons[0].dayOfYear).direction(10.0)
        val least =
            (-26..26).flatMap { i -> (-26..26).map { j -> i / 4.0 to j / 4.0 } }
                .filter { (x, z) -> hypot(bed.x - x, bed.z - z) in VIEW_OF_BED }
                .filter { (x, z) -> level.garden.things.all { it.distance(x, z) >= if (it.kind == Kind.BED) ELBOW_ROOM else CLEAR_AROUND } }
                .map { (x, z) -> hypot(bed.x - x, bed.z - z).let { Spot(x, z, (bed.x - x) / it, (bed.z - z) / it) } }
                .minOf { look(level.garden, it, light).near }
        val most = looks(level).maxOf { it.near }
        println("the first garden: $most of the view is wall, and $least is the least there is from anywhere")
        assertTrue(most < least + 0.08, "$most, and $least is possible")
    }

    @Test
    fun `the first and the seventh garden do not look alike`() {
        val (first, seventh) = listOf(0, 6).map { looks(LEVELS[it]) }
        assertTrue(first.minOf { it.near } - seventh.maxOf { it.near } > 0.3)
        assertTrue(seventh.minOf { it.sky } - first.maxOf { it.sky } > 0.05)
    }
}
