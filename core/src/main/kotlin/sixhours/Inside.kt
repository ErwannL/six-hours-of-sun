package sixhours

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.hypot
import kotlin.math.max

/** The height of a standing player's eyes, in metres. */
const val EYE_HEIGHT = 1.6

/** The room a standing person needs on every side. */
const val ELBOW_ROOM = 0.45

/** Where the player stands in the full-size garden, and where they look first: ([lookX], [lookZ]) is a unit vector. */
data class Spot(val x: Double, val z: Double, val lookX: Double, val lookZ: Double) {
    /** The turn about the vertical that brings what they look at straight ahead, to -z. In degrees. */
    val turn = Math.toDegrees(atan2(lookX, -lookZ))

    private val stand = Stand(0.0, turn)

    /** A place in the garden as the player finds it around their feet. */
    fun around(v: Vec) = stand.toRoom(v - Vec(x, 0.0, z))

    /** A movement of the player's hand, as seen from the garden. */
    fun toGarden(movement: Vec) = stand.toGarden(movement)
}

/** How far ([x], [z]) is from what stands on the ground here. 0 inside it. */
fun Thing.distance(x: Double, z: Double): Double {
    val tree = kind == Kind.TREE
    val overX = abs(x - this.x) - if (tree) Thing.TRUNK else halfX
    val overZ = abs(z - this.z) - if (tree) Thing.TRUNK else halfZ
    return hypot(max(overX, 0.0), max(overZ, 0.0))
}

private const val GRID = 0.25

/** How far from the bed one still stands beside it. */
val REACH_OF_BED = 0.6..1.6

/** One may stand a little outside the plot: there is a meadow around it. */
private const val OUTSIDE = 1.5

/**
 * A free spot beside the first bed, near enough to bend over it, with nothing in the way of the eyes.
 * Of those, the best has room all around and open sky in view, not only a wall, and faces the side where
 * the sun goes by at noon: then the player sees it, and the shadows come towards them.
 */
fun Garden.standingSpot(latitude: Double): Spot {
    val noon = if (latitude >= 0) 1.0 else -1.0
    // One's own garden may have no beds: then from the side, with all of it in view.
    val bed = beds.firstOrNull() ?: return Spot(0.0, -noon * (PLOT / 2 + OUTSIDE), 0.0, noon)
    val steps = ceil((PLOT / 2 + OUTSIDE) / GRID).toInt()
    val spots =
        (-steps..steps).flatMap { i -> (-steps..steps).map { j -> i * GRID to j * GRID } }
            .filter { (x, z) -> bed.distance(x, z) in REACH_OF_BED }
            .filter { (x, z) -> things.all { it.distance(x, z) >= ELBOW_ROOM } }
            .filter { (x, z) -> sees(x, z, bed) }
    val (x, z) =
        spots.maxByOrNull { (x, z) ->
            val room = things.filter { it !== bed }.minOfOrNull { it.distance(x, z) } ?: 2.0
            val far = hypot(bed.x - x, bed.z - z)
            val (aheadX, aheadZ) = (bed.x - x) / far to (bed.z - z) / far
            minOf(room, 2.0) * 0.5 + aheadZ * noon + openSky(x, z, aheadX, aheadZ) * 2.5 + if (inPlot(x, z)) 0.3 else 0.0
        }
            // A bed walled in on every side: look at it over the wall, from outside the garden.
            ?: (0.0 to -noon * (PLOT / 2 + OUTSIDE))
    val far = hypot(bed.x - x, bed.z - z)
    return Spot(x, z, (bed.x - x) / far, (bed.z - z) / far)
}

private fun inPlot(x: Double, z: Double) = max(abs(x), abs(z)) <= PLOT / 2 - ELBOW_ROOM

private fun Garden.sees(x: Double, z: Double, bed: Thing): Boolean {
    val eye = Vec(x, EYE_HEIGHT, z)
    val look = (Vec(bed.x, 0.0, bed.z) - eye).unit()
    return things.none { it.shades(eye, look) }
}

/** The share of the sky ahead, a quarter turn wide, that nothing hides from ([x], [z]). */
private fun Garden.openSky(x: Double, z: Double, aheadX: Double, aheadZ: Double): Double {
    val eye = Vec(x, EYE_HEIGHT, z)
    val rays =
        listOf(-0.8, -0.5, -0.2, 0.2, 0.5, 0.8).flatMap { side ->
            listOf(0.2, 0.5, 0.9).map { up -> Vec(aheadX - aheadZ * side, up, aheadZ + aheadX * side).unit() }
        }
    return rays.count { ray -> things.none { it.shades(eye, ray) } } / rays.size.toDouble()
}
