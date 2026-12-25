package sixhours

import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt

/** Half the width and half the height of the name of a thief in the full-size garden, as the player sees it, in radians. */
const val NAME_HALF_WIDE = 0.14
const val NAME_HALF_HIGH = NAME_HALF_WIDE * 0.060 / 0.176

/** How far away a name may hang, in metres: nearer it is in the player's face, and further it is lost among the things. */
val NAME_AWAY = 1.0..5.5

/** What the models have around the walls that the rules know: shutters, lamps, the edge of a roof. In metres. */
private const val TRIMMINGS = 0.2

/** Between a name and whatever is behind it, in metres. */
private const val BEFORE_WALL = 0.2

/** The roof of a model is higher than its walls, by this many metres. */
private val Kind.roof
    get() = if (this == Kind.HOUSE) 0.9 else 0.3

/** Nobody likes to look up higher than this to read, in radians. A name rather hangs before the wall than over a high roof. */
private const val COMFORTABLE = 0.32

/** How far one sees from [eye] along [ray] (a unit vector) before anything solid, or leaves. */
internal fun Garden.openAlong(eye: Vec, ray: Vec): Double =
    things.minOfOrNull {
        when (it.kind) {
            Kind.BED -> Double.MAX_VALUE
            Kind.TREE -> it.crossed(eye, ray)?.start ?: Double.MAX_VALUE
            else -> it.reach(eye, ray, it.halfX + TRIMMINGS, it.halfZ + TRIMMINGS, it.kind.height + it.kind.roof)
        }
    } ?: Double.MAX_VALUE

/** How far one gets from [eye] along [ray] before the end of the plot. What lies about outside it is not known here. */
private fun toTheEdge(eye: Vec, ray: Vec): Double {
    val half = PLOT / 2
    if (abs(eye.x) >= half || abs(eye.z) >= half) return Double.MAX_VALUE
    fun side(p: Double, d: Double) = if (abs(d) < 1e-9) Double.MAX_VALUE else ((if (d > 0) half else -half) - p) / d
    return minOf(side(eye.x, ray.x), side(eye.z, ray.z))
}

/**
 * Where the names of [thieves] hang, around the feet of the player at [spot]: each above its thing or before it,
 * nearer than any wall, and never over a bed, one of the [signs] of the beds, the page with the hour at [control],
 * another name, or the sun of [light].
 */
fun Garden.namePlaces(spot: Spot, control: Pair<Double, Double>, signs: Collection<Vec>, thieves: List<String>, light: Vec): Map<String, Vec> {
    val eye = Vec(spot.x, EYE_HEIGHT, spot.z)
    val taken = beds.mapTo(mutableListOf(), spot::patchOf)
    listOf(0.0, HEAD_AHEAD).mapTo(taken) { controlPatch(control, it) }
    signs.mapTo(taken) { patch(atan2(it.x, -it.z) to atan2(it.y - EYE_HEIGHT, hypot(it.x, it.z)), SIGN_HALF_WIDE, SIGN_HALF_HIGH) }
    // The sun, and the hour above it.
    val sun = spot.around(light + Vec(spot.x, 0.0, spot.z))
    taken += patch(atan2(sun.x, -sun.z) to asin(sun.y.coerceIn(-1.0, 1.0)) + 0.05, 0.12, 0.11)

    /** How far away a name can hang that is seen at [look], or null if there is no room for it. */
    fun room(look: Pair<Double, Double>, most: Double): Double? {
        val own = namePatch(look)
        val sides = listOf(own.left, look.first, own.right)
        val rays = sides.flatMap { side -> listOf(own.low, look.second, own.high).map { lookingTo(side, it) } }.map(spot::toGarden)
        return minOf(most, rays.minOf { minOf(openAlong(eye, it) - BEFORE_WALL, toTheEdge(eye, it)) }).takeIf { it >= NAME_AWAY.start }
    }

    return thieves.associateWith { id ->
        val thing = this[id]
        val foot = spot.around(Vec(thing.x, 0.0, thing.z))
        val far = hypot(foot.x, foot.z)
        val side = atan2(foot.x, -foot.z)
        val up = (atan2(thing.kind.height + thing.kind.roof - EYE_HEIGHT, far) + NAME_HALF_HIGH + 0.03).coerceAtMost(COMFORTABLE)
        val most = far.coerceIn(NAME_AWAY)
        val (look, away) =
            (-15..15)
                .flatMap { i -> (-8..12).map { j -> side + i * 0.06 to up + j * 0.05 } }
                .sortedBy { (s, u) -> hypot(s - side, u - up) }
                .filter { look -> namePatch(look).let { own -> taken.none { it.meets(own) } } }
                .firstNotNullOfOrNull { look -> room(look, most)?.let { look to it } }
            // Shut in on all sides: before everything else, and above the beds.
            ?: ((side to 0.6) to NAME_AWAY.start)
        taken += namePatch(look)
        lookingTo(look.first, look.second) * away + Vec(0.0, EYE_HEIGHT, 0.0)
    }
}

/** The direction, around the player, of what they see so many radians to the right and up. */
private fun lookingTo(side: Double, up: Double) = Vec(sin(side) * cos(up), sin(up), -cos(side) * cos(up))

private fun patch(look: Pair<Double, Double>, wide: Double, high: Double) =
    Patch(look.first - wide, look.first + wide, look.second - high, look.second + high)

/** What a name covers that is seen at [look]. Higher up, the same width takes more of the way around. */
internal fun namePatch(look: Pair<Double, Double>) = patch(look, NAME_HALF_WIDE / cos(look.second), NAME_HALF_HIGH)

/** Like [Patch.overlaps], also for two that were measured from different ways around the player. */
internal fun Patch.meets(o: Patch) = listOf(-2 * Math.PI, 0.0, 2 * Math.PI).any { overlaps(o.copy(left = o.left + it, right = o.right + it)) }

/** How long the light is drawn at true size, in metres. From here the end of it already lies next to the sun. */
const val LIGHT_LONG = 22.0

/** No ray may pass nearer to the player's eyes than this, in metres: it would fill the whole view. */
const val CLEAR_OF_EYES = 1.0

/** The parts of the line from [from] to [to] that keep away from [eyes]. One, two, or none. */
fun clearOfEyes(from: Vec, to: Vec, eyes: Vec): List<Pair<Vec, Vec>> {
    val line = to - from
    val length = sqrt(line dot line)
    if (length < 1e-6) return emptyList()
    val way = line * (1 / length)
    val along = (eyes - from) dot way
    val off = eyes - from - way * along
    val half = CLEAR_OF_EYES * CLEAR_OF_EYES - (off dot off)
    if (half <= 0) return listOf(from to to)
    val near = along - sqrt(half)
    val far = along + sqrt(half)
    if (near >= length || far <= 0) return listOf(from to to)
    return listOfNotNull(
        (from to from + way * near).takeIf { near > 0 },
        (from + way * far to to).takeIf { far < length },
    )
}

/**
 * Where to draw the end of the light that comes to [from] along [way] in the full-size garden. Here the rays are
 * parallel, as they are. One that would go past the player's [eyes] ends before them.
 */
fun lightEnd(from: Vec, way: Vec, eyes: Vec) =
    clearOfEyes(from, from + way * LIGHT_LONG, eyes).firstOrNull()?.takeIf { it.first == from }?.second ?: from

/** What to draw of the shade between a bed and its thief: all of it, or the longer part if it goes past the player's [eyes]. */
fun shadeEnds(from: Vec, stop: Vec, eyes: Vec) =
    clearOfEyes(from, stop, eyes).maxByOrNull { (a, b) -> (b - a) dot (b - a) } ?: (from to from)
