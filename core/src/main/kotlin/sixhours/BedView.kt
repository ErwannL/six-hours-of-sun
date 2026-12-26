package sixhours

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.round
import kotlin.math.sign
import kotlin.math.sin

/** So many times larger is the garden for whoever stands in the place of a bed: the house towers, and a fence is a wall. */
const val BED_LARGER = 3.0

/** How high the soil lies in the model of a bed, in metres. It comes to lie where the player's own floor is. */
private const val SOIL = 0.215

/** How high the player's eyes are in the garden then, in its own metres: among the leaves. */
const val EYES_IN_BED = SOIL + EYE_HEIGHT / BED_LARGER

/** The part of the day after which somebody who sits in a bed looks at the sun again, in hours: five minutes. */
private const val LOOK = 1 / 12.0

/**
 * The day as it is seen by whoever has the place of [bed]: when the sun is there, and what hides it otherwise. The rules
 * ask six spots on the soil, so this can be a little different, but here the sun really is behind what it says.
 */
fun Garden.seenFrom(bed: Thing, sun: Sun): List<Span> {
    val eyes = Vec(bed.x, EYES_IN_BED, bed.z)
    val looks = ceil(sun.dayLength / LOOK).toInt()
    val found = mutableListOf<Span>()
    for (i in 0 until looks) {
        val (from, to) = listOf(i, i + 1).map { sun.sunrise + sun.dayLength * it / looks }
        val way = sun.direction((from + to) / 2)
        val thief = things.filter { it.crossed(eyes, way) != null }.minByOrNull { it.crossed(eyes, way)!!.start }?.id
        if (found.isNotEmpty() && found.last().thief == thief) found += found.removeAt(found.lastIndex).copy(to = to)
        else found += Span(from, to, thief)
    }
    return found
}

/** The edge of the thief is at most this far from the middle of the first view, in radians: a wall alone tells nothing. */
internal val EDGE_IN_VIEW = Math.toRadians(25.0)

/**
 * Whether the leaves of [bed] are in the sun at [hour] while most of its soil is not: the sun skims the roof. The rules
 * count on the soil, so the hours stand still although the sun is in sight.
 */
fun Garden.onlyLeavesLit(bed: Thing, sun: Sun, hour: Double): Boolean {
    val way = sun.direction(hour)
    return isLit(Vec(bed.x, EYES_IN_BED, bed.z), way) && bed.bedPoints().count { isLit(it, way) } * 2 < BED_POINTS
}

/**
 * The place of [bed], looking to where most of its sun is lost: at the middle of the longest shadow the sun stands
 * right behind the thief. If that is so wide that the player would see nothing else, they look nearer to its edge,
 * where the sun goes or comes. A bed that nobody takes anything from looks to the sun of noon.
 */
fun Garden.placeOf(bed: Thing, sun: Sun): Spot {
    val day = seenFrom(bed, sun)
    val longest = day.filter { it.thief != null }.maxByOrNull { it.length }
    val middle = sun.around(longest?.let { (it.from + it.to) / 2 } ?: 12.0) ?: return Spot(bed.x, bed.z, 0.0, -1.0)
    // A shadow that lasts from sunrise to sunset has no such hour. Then it is the end of the wall.
    val edges = longest?.let { day.edgesOf(it) }.orEmpty().mapNotNull(sun::around).ifEmpty { longest?.thief?.let { this[it].endsFrom(bed) }.orEmpty() }
    val edge = edges.map { turnBetween(middle, it) }.minByOrNull { abs(it) } ?: 0.0
    val look = middle + if (abs(edge) > EDGE_IN_VIEW) edge - EDGE_IN_VIEW * sign(edge) else 0.0
    return Spot(bed.x, bed.z, sin(look), -cos(look))
}

/** The hours at which the sun goes behind the thief of [shadow], or comes out again. */
private fun List<Span>.edgesOf(shadow: Span): List<Double> {
    val i = indexOf(shadow)
    return listOfNotNull(shadow.from.takeIf { getOrNull(i - 1)?.thief == null && i > 0 }, shadow.to.takeIf { i < lastIndex && this[i + 1].thief == null })
}

/** In which directions the two ends of this thing are seen from [bed], as the sun's are given. */
private fun Thing.endsFrom(bed: Thing): List<Double> {
    val (wide, deep) = if (turned) kind.depth to kind.width else kind.width to kind.depth
    val middle = atan2(x - bed.x, bed.z - z)
    val corners = listOf(-1, 1).flatMap { a -> listOf(-1, 1).map { b -> turnBetween(middle, atan2(x + a * wide / 2 - bed.x, bed.z - (z + b * deep / 2))) } }
    return listOf(middle + corners.min(), middle + corners.max())
}

/** In which direction the sun stands at [hour], from north by east. None if it is right overhead. */
private fun Sun.around(hour: Double) = direction(hour).let { if (hypot(it.x, it.z) < 1e-6) null else atan2(it.x, -it.z) }

/** The shorter way from one direction to another. */
private fun turnBetween(from: Double, to: Double) = (to - from).let { it - 2 * PI * round(it / (2 * PI)) }

/** How the garden stands around somebody who has the place of a bed. The eyes stay where they are in the room. */
fun Spot.inBed() = Pose((around(Vec(0.0, 0.0, 0.0)) - Vec(0.0, EYES_IN_BED, 0.0)) * BED_LARGER + Vec(0.0, EYE_HEIGHT, 0.0), BED_LARGER, turn, 0.0)

/** The garden at its true size, around somebody who stands here. */
fun Spot.standing() = Pose(around(Vec(0.0, 0.0, 0.0)), 1.0, turn, 0.0)

/** The bed whose place is offered to the player at [spot]: the one [asked] about, or else the nearest. */
fun Garden.bedToTry(spot: Spot, asked: String?): Thing? =
    beds.firstOrNull { it.id == asked } ?: beds.minByOrNull { it.distance(spot.x, spot.z) }

/** What the button says that leads there. */
val Crop.invitation
    get() = "See it as the ${label.lowercase()} ${if (label.endsWith("s")) "do" else "does"}"
