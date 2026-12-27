package sixhours

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot

/** What a gardener leaves on the path around the full-size garden, best first. Sizes in metres. */
enum class Prop(val width: Double, val height: Double, val depth: Double) {
    BENCH(1.4, 0.95, 0.66),
    WATERING_CAN(0.64, 0.36, 0.28),
    BARREL(0.62, 0.95, 0.75),
    PERGOLA(3.26, 2.67, 2.22),
    COLD_FRAME(1.2, 1.02, 0.8),
    STEPPING_STONES(3.0, 0.08, 0.7),
}

/** A [prop] outside the plot, its front turned [turn] degrees from south, which is towards the garden. */
data class PropAt(val prop: Prop, val x: Double, val z: Double, val turn: Double) {
    private val sideways = turn % 180 != 0.0
    val halfX = (if (sideways) prop.depth else prop.width) / 2
    val halfZ = (if (sideways) prop.width else prop.depth) / 2

    /** Does it stand in the way of what comes along [ray] (a unit vector) to [from]? */
    fun hides(from: Vec, ray: Vec) = Thing("", Kind.BED, x, z).hitsBox(from, ray, halfX, halfZ, prop.height)

    fun distance(x: Double, z: Double) = hypot((abs(x - this.x) - halfX).coerceAtLeast(0.0), (abs(z - this.z) - halfZ).coerceAtLeast(0.0))

    fun overlaps(o: PropAt, gap: Double) = abs(x - o.x) < halfX + o.halfX + gap && abs(z - o.z) < halfZ + o.halfZ + gap
}

/** One side of the plot: ([outX], [outZ]) points away from it, and [turn] makes a thing there face the garden. */
private enum class Side(val outX: Int, val outZ: Int, val turn: Double) {
    NORTH(0, -1, 0.0),
    EAST(1, 0, -90.0),
    SOUTH(0, 1, 180.0),
    WEST(-1, 0, 90.0);

    /** The place [along] metres to the right of the middle of this side, seen from the garden, and [out] from the middle of the plot. */
    fun at(along: Double, out: Double) = Vec(outX * out - outZ * along, 0.0, outZ * out + outX * along)
}

/** Behind the row of bricks around the plot. */
private const val BRICKS = 0.2
private const val ALONG = 0.25

/** How near a prop may be to the feet of the player, who can take a step or two. */
private const val PROP_ROOM = 1.3

/**
 * Where the props go: outside the plot, and near where the player looks first. None of them ever shades a
 * bed on any date of [suns], because the rules do not know them, or hides a bed or the sun's path from the player at [spot].
 */
fun Garden.propsAround(spot: Spot, vararg suns: Sun): List<PropAt> {
    val eye = Vec(spot.x, EYE_HEIGHT, spot.z)
    val rays = suns.flatMap { sun -> sun.moments().map { it.second } }
    val ground = beds.flatMap { it.bedPoints() }
    val sights = ground.map { (it + Vec(0.0, 0.3, 0.0) - eye).unit() }
    val done = mutableListOf<PropAt>()
    for (prop in Prop.entries) {
        val out = PLOT / 2 + BRICKS + prop.depth / 2
        val reach = PLOT / 2 - prop.width / 2
        val steps = (reach / ALONG).toInt()
        Side.entries
            .flatMap { side -> (-steps..steps).map { side.at(it * ALONG, out).let { at -> PropAt(prop, at.x, at.z, side.turn) } } }
            .filter { it.distance(spot.x, spot.z) >= if (prop == Prop.PERGOLA) 2 * PROP_ROOM else PROP_ROOM }
            .filter { at -> done.none { it.overlaps(at, 0.2) } }
            .map { it to spot.liking(this, it) }
            .filter { it.second > 0 }
            .sortedByDescending { it.second }
            .map { it.first }
            .firstOrNull { at ->
                sights.none { at.hides(eye, it) } && rays.none { ray -> at.hides(eye, ray) || ground.any { at.hides(it, ray) } }
            }
            ?.let { done += it }
    }
    return done
}

/** How good it is to have this here: ahead, near, and not behind a wall. 0 for what the player would never see. */
private fun Spot.liking(garden: Garden, at: PropAt): Double {
    val away = hypot(at.x - x, at.z - z)
    val ahead = ((at.x - x) * lookX + (at.z - z) * lookZ) / away
    val eye = Vec(x, EYE_HEIGHT, z)
    val seen =
        listOf(-0.8, 0.0, 0.8).count { side ->
            val ray = (Vec(at.x + side * at.halfX, at.prop.height * 0.7, at.z + side * at.halfZ) - eye).unit()
            garden.things.none { it.shades(eye, ray) }
        }
    return if (seen == 0) 0.0 else ahead + 1.2 + seen * 0.3 - away * 0.08
}

/** How far outside the plot the hedgehog walks, along the bricks. */
const val HEDGEHOG_OUT = 0.35

/**
 * The hedgehog's evening walk past the garden, from one end to the other: along the side where the
 * player sees most of it, and never through a prop or the player's feet.
 */
fun Garden.eveningWalk(spot: Spot, props: List<PropAt>): Pair<Vec, Vec>? {
    val eye = Vec(spot.x, EYE_HEIGHT, spot.z)
    fun seen(at: Vec) = (at - eye).unit().let { ray -> things.none { it.shades(eye, ray) } }
    fun free(at: Vec) = props.none { it.distance(at.x, at.z) < 0.25 } && hypot(at.x - spot.x, at.z - spot.z) > 1.0
    fun ahead(at: Vec) = ((at.x - spot.x) * spot.lookX + (at.z - spot.z) * spot.lookZ) / hypot(at.x - spot.x, at.z - spot.z)
    return Side.entries
        .flatMap { side ->
            val runs = mutableListOf(mutableListOf<Vec>())
            for (i in -19..19) {
                val at = side.at(i * ALONG, PLOT / 2 + HEDGEHOG_OUT)
                if (free(at)) runs.last() += at else runs += mutableListOf<Vec>()
            }
            runs
        }
        .filter { it.size >= 5 }
        .maxByOrNull { run -> run.sumOf { if (seen(it)) ahead(it) + 1.1 else 0.0 } }
        ?.let { it.first() to it.last() }
}

/** The corner of the plot that points at the player when the table is turned by [turn]: -1 or 1 each way. */
data class NearCorner(val x: Int, val z: Int, val alongX: Boolean) {
    companion object {
        fun of(turn: Double): NearCorner {
            val front = Stand(0.0, turn).toGarden(Vec(0.0, 0.0, 1.0))
            return NearCorner(if (front.x < 0) -1 else 1, if (front.z < 0) -1 else 1, abs(front.z) >= abs(front.x))
        }
    }

    /** On the side the player sees best, [from] the middle of it towards the corner, and [out] from the middle of the plot. */
    fun best(from: Double, out: Double) = if (alongX) Vec(x * from, 0.0, z * out) else Vec(x * out, 0.0, z * from)

    /** The same on the other side that ends in this corner. */
    fun other(from: Double, out: Double) = if (alongX) Vec(x * out, 0.0, z * from) else Vec(x * from, 0.0, z * out)

    /** Whether the other side is the one in the north, with the brass plate in its middle. */
    val otherIsNorth
        get() = !alongX && z < 0
}

/** The turn about the vertical, in degrees, that makes something that looks south look along ([x], [z]). */
fun facing(x: Double, z: Double) = atan2(x, z) * 180 / PI

