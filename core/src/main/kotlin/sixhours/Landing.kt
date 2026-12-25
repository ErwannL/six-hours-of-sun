package sixhours

import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.round
import kotlin.math.sqrt

/** Where a thing would stand if it were let go, and whether that place is [free]. */
data class Landing(val thing: Thing, val free: Boolean)

/** What [Garden.move] would do with [id], also when it refuses. */
fun Garden.landing(id: String, x: Double, z: Double) = tried(id) { it.move(id, x, z) }

/** What [Garden.turn] would do with [id], also when it refuses. */
fun Garden.turning(id: String) = tried(id) { it.turn(id) }

private fun Garden.tried(id: String, change: (Garden) -> Garden): Landing {
    // Alone on the plot nothing is in the way, so the same rules give the place that was asked for.
    val there = change(Garden(listOf(this[id])))[id]
    return Landing(there, things.none { it.id != id && it.overlaps(there) })
}

/** Hours of sun the bed has had from sunrise until [hour]. */
fun BedDay.until(hour: Double, sun: Sun): Double {
    var sum = 0.0
    for (h in byHour.indices) {
        val from = maxOf(h.toDouble(), sun.sunrise)
        val to = minOf(h + 1.0, sun.sunset)
        if (to > from) sum += byHour[h] * ((hour - from) / (to - from)).coerceIn(0.0, 1.0)
    }
    return sum
}

/** How far the plate of a bed's sign stands above the ground, clear of the plants, in garden metres. */
fun signHeight(bed: Thing) =
    when (bed.crop) {
        Crop.SUNFLOWER -> 1.9
        Crop.TOMATO -> 1.5
        else -> 0.8
    }

/** The width of the plate, in garden metres: 12.5 cm on the table, to be read from a chair. */
const val SIGN = 1.6

/** The middle of the plate of a sign whose foot stands at [foot], for a player who looks at the garden as in [stand]. */
fun signPlate(bed: Thing, foot: Vec, stand: Stand) = foot + Vec(0.0, signHeight(bed), 0.0) + stand.toGarden(Vec(0.0, SIGN * 0.48, 0.0))

/**
 * The foot of the sign of [bed]: beside the bed, where most of the plate can be seen and it covers no sign of
 * the beds before it. Behind the bed is best, since the plants then stay in view, and in front is the last resort.
 */
fun Garden.signSpot(bed: Thing, stand: Stand): Vec = signSpots(stand).getValue(bed.id)

/** The feet of all signs, by the id of the bed. */
fun Garden.signSpots(stand: Stand): Map<String, Vec> {
    val eye = stand.toGarden(EYE) * (1 / METRE_ON_TABLE)
    val taken = mutableListOf<Vec>()
    return beds.associate { bed ->
        val foot =
            besideBed(bed)
                .sortedBy { (it - Vec(bed.x, 0.0, bed.z)).unit() dot stand.sight }
                .maxBy { foot ->
                    val plate = signPlate(bed, foot, stand)
                    signSeen(plate, stand) - taken.maxOfOrNull { 6 * covered(plate, it, eye) }.let { it ?: 0.0 }
                }
        taken += signPlate(bed, foot, stand)
        bed.id to foot
    }
}

private fun besideBed(bed: Thing): List<Vec> {
    val x = bed.halfX + 0.12
    val z = bed.halfZ + 0.12
    // Its sides first, then its corners.
    return listOf(x to 0.0, -x to 0.0, 0.0 to z, 0.0 to -z, x to z, x to -z, -x to z, -x to -z).map { (dx, dz) -> Vec(bed.x + dx, 0.0, bed.z + dz) }
}

/** How many of five points of a [plate] nothing hides: its middle and its four ends. */
private fun Garden.signSeen(plate: Vec, stand: Stand): Int {
    val eye = stand.toGarden(EYE) * (1 / METRE_ON_TABLE)
    val right = stand.toGarden(Vec(SIGN * 0.45, 0.0, 0.0))
    val up = stand.toGarden(Vec(0.0, SIGN * 0.45, 0.0))
    return listOf(plate, plate + right, plate - right, plate + up, plate - up).count { isLit(it, (eye - it).unit()) }
}

/** How far the round plates [a] and [b] lie over each other as seen from [eye]: 0 not at all, 1 completely. */
fun covered(a: Vec, b: Vec, eye: Vec): Double {
    fun far(v: Vec) = (v - eye).let { sqrt(it dot it) }
    val apart = acos(((a - eye).unit() dot (b - eye).unit()).coerceIn(-1.0, 1.0))
    return (1 - apart / (SIGN / 2 / far(a) + SIGN / 2 / far(b))).coerceAtLeast(0.0)
}

/** Whether each sign can be read: nothing stands before the middle of any, and hardly one before another. */
fun Garden.signsRead(stand: Stand): Boolean {
    val eye = stand.toGarden(EYE) * (1 / METRE_ON_TABLE)
    val spots = signSpots(stand)
    val plates = beds.map { signPlate(it, spots.getValue(it.id), stand) }
    return plates.all { isLit(it, (eye - it).unit()) } &&
        plates.indices.all { i -> (0 until i).all { covered(plates[i], plates[it], eye) < 0.1 } }
}

/**
 * The way from here to [eye]: degrees to the right of straight ahead, which is +z, and degrees up. A sign
 * turned like this faces the player and stays upright.
 */
fun Vec.lookingAt(eye: Vec): Pair<Double, Double> {
    val way = eye - this
    return Math.toDegrees(atan2(way.x, way.z)) to Math.toDegrees(atan2(way.y, hypot(way.x, way.z)))
}

/** How far the hand swings the table about its middle, in degrees, on its way [from] one point [to] another. */
fun swing(from: Vec, to: Vec, tooClose: Double): Double {
    // Next to the middle the smallest move would spin the table.
    if (hypot(from.x, from.z) < tooClose || hypot(to.x, to.z) < tooClose) return 0.0
    val turn = Math.toDegrees(atan2(to.x, to.z) - atan2(from.x, from.z))
    return if (abs(turn) > 180) turn - 360 * round(turn / 360) else turn
}

/** The steps the table rests on, in degrees. */
fun nearestRest(degrees: Double) = round(degrees / 15) * 15

/** Each garden is celebrated once, and again only after it was put back as it was. */
class Celebrations {
    private val done = mutableSetOf<Int>()
    private var open: Int? = null

    /** To be told of every change. True when it is time to celebrate. */
    fun due(level: Int, solved: Boolean, untouched: Boolean): Boolean {
        // A garden that opens already solved was celebrated when the player solved it.
        val opened = level != open
        open = level
        if (untouched && !solved) done -= level
        return solved && done.add(level) && !opened
    }
}
