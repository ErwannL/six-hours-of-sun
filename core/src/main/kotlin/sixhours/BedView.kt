package sixhours

import kotlin.math.ceil
import kotlin.math.hypot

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

/**
 * The place of [bed], looking to where most of its sun is lost: at the middle of the longest shadow the sun stands
 * right behind the thief. A bed that nobody takes anything from looks to the sun of noon.
 */
fun Garden.placeOf(bed: Thing, sun: Sun): Spot {
    val longest = seenFrom(bed, sun).filter { it.thief != null }.maxByOrNull { it.length }
    val look = sun.direction(longest?.let { (it.from + it.to) / 2 } ?: 12.0)
    val flat = hypot(look.x, look.z)
    return if (flat < 1e-6) Spot(bed.x, bed.z, 0.0, -1.0) else Spot(bed.x, bed.z, look.x / flat, look.z / flat)
}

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
