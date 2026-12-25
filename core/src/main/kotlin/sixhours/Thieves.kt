package sixhours

import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.round
import kotlin.math.sqrt

/** A part of the day of a bed: in the sun, or in the shade of [thief]. */
data class Span(val from: Double, val to: Double, val thief: String?) {
    val length = to - from
}

/**
 * The light between a bed and the sun at one moment. It leaves the bed at [from] towards [way]. If [thief] is
 * in between, the shade begins [reach] metres from the bed, and [beyond] metres from it the sun shines again.
 */
class Beam(val from: Vec, val way: Vec, val thief: String?, val reach: Double, val beyond: Double) {
    /** Where the light stops, and where it was still light. Both at the bed if nothing is in between. */
    val stop = from + way * reach
    val lit = from + way * beyond
}

/** A shorter visit of a shadow, in hours, is not worth words when there are longer ones. */
private const val WORTH_TELLING = 0.4

/**
 * Who takes the light of [bed], and when. It asks the same spots of the bed at the same moments as [BedDay], so
 * the hours of sun and the hours that are taken always add up to the whole day.
 *
 * A spot in the shade of several things is put down to the one next to the bed: that is where its light stops.
 */
class Thieves(private val garden: Garden, private val bed: Thing, private val sun: Sun) {
    private val spots = bed.bedPoints()
    private val middle = Vec(bed.x, 0.0, bed.z)

    /** The day in one piece from sunrise to sunset, cut where another thing takes over or the sun comes through. */
    val spans: List<Span>

    /** Hours of sun that each thing takes, averaged over the bed. */
    val lost: Map<String, Double>

    init {
        val taken = IntArray(garden.things.size)
        val found = mutableListOf<Span>()
        val moments = sun.moments()
        moments.forEachIndexed { i, (_, ray) ->
            val counts = count(ray)
            counts.forEachIndexed { t, n -> taken[t] += n }
            val thief = most(counts, found.lastOrNull()?.thief)
            val from = found.lastOrNull()?.to ?: sun.sunrise
            // The moments lie in the middle of their ten minutes, and the last one lasts until sunset.
            val to = if (i == moments.lastIndex) sun.sunset else (moments[i].first + moments[i + 1].first) / 2
            if (found.isNotEmpty() && found.last().thief == thief) found += found.removeAt(found.lastIndex).copy(to = to)
            else found += Span(from, to, thief)
        }
        spans = found
        lost = garden.things.indices.filter { taken[it] > 0 }.associate { garden.things[it].id to hoursOf(taken[it]) }
    }

    /** For each thing, how many spots of the bed it keeps the light of [ray] from. */
    private fun count(ray: Vec): IntArray {
        val counts = IntArray(garden.things.size)
        for (spot in spots) nearest(spot, ray).let { if (it >= 0) counts[it]++ }
        return counts
    }

    private fun nearest(from: Vec, ray: Vec): Int {
        var best = -1
        var near = Double.MAX_VALUE
        garden.things.forEachIndexed { i, thing ->
            val at = thing.crossed(from, ray) ?: return@forEachIndexed
            if (at.start < near) {
                near = at.start
                best = i
            }
        }
        return best
    }

    /** The bed is in the shade when more than half of it is. Of two equal thieves it is still the [last] one. */
    private fun most(counts: IntArray, last: String?): String? {
        if (counts.sum() * 2 <= BED_POINTS) return null
        val top = counts.max()
        return garden.things.filterIndexed { i, _ -> counts[i] == top }.map { it.id }.let { ids -> ids.firstOrNull { it == last } ?: ids[0] }
    }

    /** The span of the day that [hour] falls in. */
    fun at(hour: Double) = spans.firstOrNull { hour < it.to } ?: spans.lastOrNull()

    /** The light on its way to the bed at [hour], or null at night. */
    fun beam(hour: Double): Beam? {
        val ray = sun.direction(hour)
        if (ray.y <= 0) return null
        val counts = count(ray)
        val thief = most(counts, at(hour)?.thief)
        // From the middle of the bed if it fares like the rest, or from the spot nearest to it that does.
        val from =
            (listOf(middle) + spots.sortedBy { (it - middle).let { d -> d dot d } }).firstOrNull { spot ->
                nearest(spot, ray).let { if (it < 0) thief == null else garden.things[it].id == thief }
            } ?: middle
        val crossed = garden.things.mapNotNull { it.crossed(from, ray) }
        if (thief == null || crossed.isEmpty()) return Beam(from, ray, null, 0.0, 0.0)
        return Beam(from, ray, thief, crossed.minOf { it.start }, crossed.maxOf { it.endInclusive })
    }

    /** What to call the thing with this [id] in a sentence: "shed". */
    fun nameOf(id: String) = garden[id].kind.label.lowercase()

    /** Those who take enough to be named, the greediest first. */
    val named: List<String>
        get() =
            lost.keys
                .filter { id -> spans.any { it.thief == id && it.length >= WORTH_TELLING } }
                .sortedByDescending { lost.getValue(it) }

    /** When [thief] takes the light, in words: "sunrise to 9:30". */
    fun told(thief: String): String {
        var mine = spans.filter { it.thief == thief }
        val first = spans.firstOrNull()
        val last = spans.lastOrNull()
        // Under the midnight sun a shadow does not end at midnight.
        if (sun.neverSets && spans.size > 1 && first?.thief == thief && last?.thief == thief) {
            mine = mine.drop(1).dropLast(1) + Span(last.from, first.to + 24, thief)
        }
        mine = mine.filter { it.length >= WORTH_TELLING }.ifEmpty { mine }
        return when {
            mine.isEmpty() -> ""
            spans.size == 1 -> "the whole day"
            mine.size <= 2 -> mine.joinToString(" and ") { words(it.from, it.to) }
            else -> words(mine.first().from, mine.last().to) + ", on and off"
        }
    }

    private fun words(from: Double, to: Double): String {
        val start = if (!sun.neverSets && from <= sun.sunrise + 1e-6) "sunrise" else toFive(from)
        val end = if (!sun.neverSets && to >= sun.sunset - 1e-6) "sunset" else toFive(to)
        return "$start to $end"
    }

    /** To five minutes: the shadows are not measured any closer. */
    private fun toFive(hour: Double): String {
        val minutes = (round(hour * 12) * 5).toInt().mod(24 * 60)
        return "${minutes / 60}:${(minutes % 60).toString().padStart(2, '0')}"
    }

    /**
     * The hours whose light is worth drawing, spread evenly over the day, never much more than [most]. Every span
     * that is long enough to be told gets one, so that no thief goes unseen.
     */
    fun samples(most: Int): List<Double> {
        val step = maxOf(1.0, sun.dayLength / most)
        return spans
            .filter { it.length >= WORTH_TELLING }
            .flatMap { span ->
                val rays = maxOf(1, round(span.length / step).toInt())
                (0 until rays).map { span.from + span.length * (it + 0.5) / rays }
            }
    }
}

/** From where to where the light along [ray] (a unit vector) from [from] is inside this thing. Null if [Thing.shades] says no. */
internal fun Thing.crossed(from: Vec, ray: Vec): ClosedFloatingPointRange<Double>? {
    if (!shades(from, ray)) return null
    if (kind != Kind.TREE) return throughBox(from, ray, halfX, halfZ, kind.height)
    val to = Vec(x, Thing.CROWN_HEIGHT, z) - from
    val along = to dot ray
    val half = Thing.CROWN * Thing.CROWN - ((to dot to) - along * along)
    // Not every ray that the tree stops goes through its crown: some meet only the trunk.
    val crown = if (half < 0 || along + sqrt(half) < 0) null else (along - sqrt(half)).coerceAtLeast(0.0)..along + sqrt(half)
    val trunk = throughBox(from, ray, Thing.TRUNK, Thing.TRUNK, Thing.CROWN_HEIGHT)
    return when {
        crown == null -> trunk
        trunk == null -> crown
        else -> minOf(crown.start, trunk.start)..maxOf(crown.endInclusive, trunk.endInclusive)
    }
}

private fun Thing.throughBox(from: Vec, ray: Vec, hx: Double, hz: Double, height: Double): ClosedFloatingPointRange<Double>? {
    var near = 0.0
    var far = Double.MAX_VALUE
    fun slab(p: Double, d: Double, low: Double, high: Double) {
        if (abs(d) < 1e-12) {
            if (p !in low..high) far = -1.0
            return
        }
        near = maxOf(near, minOf((low - p) / d, (high - p) / d))
        far = minOf(far, maxOf((low - p) / d, (high - p) / d))
    }
    slab(from.x, ray.x, x - hx, x + hx)
    slab(from.y, ray.y, 0.0, height)
    slab(from.z, ray.z, z - hz, z + hz)
    return if (near <= far) near..far else null
}

/** How far from the middle of the plot the little sun travels, in garden metres. */
private const val PATH = SUN_PATH / METRE_ON_TABLE

/**
 * Where to draw the end of the light that comes to [from] along [way]. The real sun is so far away that its rays
 * are parallel, but the one on the table hangs a hand's breadth above the garden, and a ray that misses it looks
 * wrong. So a ray leans over to the little sun, as far as it can without touching anything on the way: what is
 * drawn in the light never goes through a wall.
 */
fun Garden.skyEnd(from: Vec, way: Vec): Vec {
    val sun = way * PATH
    val straight = from + way * insideBall(from, way, PATH)
    // Light that has just passed a thing still touches it.
    val clear = from + way * 0.02
    return (LEANS downTo 1).map { straight + (sun - straight) * (it / LEANS.toDouble()) }.firstOrNull { isOpen(clear, it) } ?: straight
}

private const val LEANS = 12

private fun Garden.isOpen(from: Vec, to: Vec): Boolean {
    val line = to - from
    val length = sqrt(line dot line)
    return length < 1e-6 || line.y >= 0 && things.none { it.shades(from, line * (1 / length)) }
}

/** How far a ray from [from] along [way] gets before it leaves the ball of [radius] around the middle of the plot. */
internal fun insideBall(from: Vec, way: Vec, radius: Double): Double {
    val along = from dot way
    val room = along * along - (from dot from) + radius * radius
    return if (room <= 0) 0.0 else (sqrt(room) - along).coerceAtLeast(0.0)
}

/**
 * The turn, as x, y, z and w, for a flat ribbon that runs along +y and is seen from +z: it then runs along [way]
 * (a unit vector), and shows as much of its face as it can to somebody who looks from [toEye].
 */
fun ribbonTurn(way: Vec, toEye: Vec): DoubleArray {
    fun across(v: Vec) = v - way * (v dot way)
    // Seen exactly from its end a ribbon has no better side.
    val face = listOf(toEye.unit(), Vec(1.0, 0.0, 0.0), Vec(0.0, 0.0, 1.0)).map(::across).first { (it dot it) > 1e-6 }.unit()
    val side = Vec(way.y * face.z - way.z * face.y, way.z * face.x - way.x * face.z, way.x * face.y - way.y * face.x)
    // The columns of the turning matrix are side, way and face. The largest of the four is safe to divide by.
    val w = 1 + side.x + way.y + face.z
    val x = 1 + side.x - way.y - face.z
    val y = 1 - side.x + way.y - face.z
    val z = 1 - side.x - way.y + face.z
    val q =
        when (maxOf(w, x, y, z)) {
            w -> doubleArrayOf(way.z - face.y, face.x - side.z, side.y - way.x, w)
            x -> doubleArrayOf(x, way.x + side.y, face.x + side.z, way.z - face.y)
            y -> doubleArrayOf(way.x + side.y, y, face.y + way.z, face.x - side.z)
            else -> doubleArrayOf(face.x + side.z, face.y + way.z, z, side.y - way.x)
        }
    val size = sqrt(q.sumOf { it * it })
    return DoubleArray(4) { q[it] / size }
}

/** Something flat that faces the player: its middle, and half its width and height, in metres. */
data class Plate(val middle: Vec, val halfX: Double, val halfY: Double)

private const val PLATE_STEP = 0.006

/**
 * [middle] moved straight up until a plate of this size covers none of [others] as seen from [eye], but never
 * above [top]. If there is no such place it stays where it was.
 */
fun Plate.clearOf(others: List<Plate>, eye: Vec, top: Double): Plate {
    // Everything as it looks at the distance of this plate.
    fun covers(at: Vec, other: Plate): Boolean {
        val zoom = (eye.z - at.z) / (eye.z - other.middle.z)
        val seen = eye + (other.middle - eye) * zoom
        return abs(seen.x - at.x) < halfX + other.halfX * zoom && abs(seen.y - at.y) < halfY + other.halfY * zoom
    }
    return generateSequence(middle) { it + Vec(0.0, PLATE_STEP, 0.0) }
        .takeWhile { it.y + halfY <= top }
        .firstOrNull { at -> others.none { covers(at, it) } }
        ?.let { copy(middle = it) } ?: copy(middle = middle.copy(y = minOf(middle.y, top - halfY)))
}

/** How high above the lawn, in garden metres, a finger that points at a bed may still be aiming at it. */
private const val PLANTS = 0.9

/** The bed the player means who points at [spot] of the lawn. The line of sight goes past its plants before it gets there. */
fun Garden.bedUnder(spot: Vec, sight: Vec): Thing? {
    if (sight.y <= 0) return null
    val steps = 6
    for (i in 0..steps) {
        val at = spot + sight * (PLANTS * i / steps / sight.y)
        beds.firstOrNull { abs(at.x - it.x) <= it.halfX + 0.1 && abs(at.z - it.z) <= it.halfZ + 0.1 }?.let { return it }
    }
    return null
}

/** The free part of a span on a strip of the day, where the columns of sun are low enough to write over. */
fun BedDay.roomToWrite(span: Span): ClosedFloatingPointRange<Double>? {
    var from = span.from
    var to = span.to
    fun sunny(hour: Int) = byHour[hour.coerceIn(0, 23)] > 0.25
    while (from < to && sunny(floor(from).toInt())) from = floor(from) + 1
    while (from < to && sunny(floor(to - 1e-9).toInt())) to = floor(to - 1e-9)
    return if (from < to) from..to else null
}
