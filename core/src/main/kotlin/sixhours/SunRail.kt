package sixhours

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

// What the player sees of the sun's path on the table: a rail of brass, bent by hand, with a mark for each hour. It is only
// seen. Where the sun is, and how a hand pulls it, is decided in Sun.kt, and the middle of the rail is exactly that path.

/** A shape as the headset wants it, in metres from the middle of the plot. Three [triangles] numbers for each face. */
class Shape(val points: List<Vec>, val normals: List<Vec>, val triangles: List<Int>)

/** Half as wide and half as thick as the rail, in metres: thin enough to hide nothing. */
private const val WIDE = 0.0026
private const val THICK = 0.0015

/** The scale outside of it: a wire at this distance, which the marks reach. */
const val SCALE_OUT = 0.013
private const val WIRE = 0.0009

/** The marks of the hours are so wide. That of noon goes on beyond the wire, and ends in a point. */
private const val MARK = 0.0011
private const val NOON_OUT = 0.026

/** The most that anything of the rail is away from the sun's path. */
const val RAIL_REACH = NOON_OUT + 0.001

/** Where the arms of the rail are screwed to the box, from the middle of the plot and up from the lawn, in garden metres. */
private const val ARMS_FROM = 5.5
private const val ARMS_HIGH = -0.1

private const val STEPS_ROUND = 96

private infix fun Vec.x(o: Vec) = Vec(y * o.z - z * o.y, z * o.x - x * o.z, x * o.y - y * o.x)

/** Puts a shape together from prisms: each of their sides is flat, so that brass shows its edges. */
private class Smith {
    val points = mutableListOf<Vec>()
    val normals = mutableListOf<Vec>()
    val triangles = mutableListOf<Int>()

    fun face(a: Vec, b: Vec, c: Vec, d: Vec, na: Vec, nb: Vec = na, nc: Vec = na, nd: Vec = na) {
        val s = points.size
        points += listOf(a, b, c, d)
        normals += listOf(na, nb, nc, nd)
        // Seen from where the normal points to.
        if (((b - a) x (c - a)) dot na > 0) triangles += listOf(s, s + 1, s + 2, s, s + 2, s + 3) else triangles += listOf(s, s + 2, s + 1, s, s + 3, s + 2)
    }

    /** A bar through [line], with half its thickness [out] and [side] at each of its points. The sides run on smoothly. */
    fun bar(line: List<Vec>, out: List<Vec>, side: List<Vec>, thick: Double, wide: Double, closed: Boolean) {
        for (i in 0 until line.size - 1) for ((n, across) in listOf(out to side, side to out)) for (s in listOf(-1.0, 1.0)) {
            val (deep, half) = if (n === out) thick to wide else wide to thick
            fun corner(k: Int, t: Double) = line[k] + n[k] * (s * deep) + across[k] * (t * half)
            face(corner(i, -1.0), corner(i, 1.0), corner(i + 1, 1.0), corner(i + 1, -1.0), n[i] * s, n[i] * s, n[i + 1] * s, n[i + 1] * s)
        }
        if (closed) return
        for ((k, s) in listOf(0 to -1.0, line.size - 1 to 1.0)) {
            fun corner(a: Double, b: Double) = line[k] + out[k] * (a * thick) + side[k] * (b * wide)
            face(corner(-1.0, -1.0), corner(1.0, -1.0), corner(1.0, 1.0), corner(-1.0, 1.0), (out[k] x side[k]).unit().let { if (it dot (line[k] - line[if (k == 0) 1 else k - 1]) > 0) it else it * -1.0 } * abs(s))
        }
    }

    fun ball(at: Vec, radius: Double, rows: Int = 6, sides: Int = 10) {
        val s = points.size
        for (i in 0..rows) for (j in 0..sides) {
            val a = PI * i / rows
            val b = 2 * PI * j / sides
            val n = Vec(sin(a) * cos(b), cos(a), sin(a) * sin(b))
            points += at + n * radius
            normals += n
        }
        for (i in 0 until rows) for (j in 0 until sides) {
            val a = s + i * (sides + 1) + j
            if (i > 0) triangles += listOf(a, a + 1, a + sides + 2)
            if (i < rows - 1) triangles += listOf(a, a + sides + 2, a + sides + 1)
        }
    }
}

/**
 * The rail of [sun], [reach] metres from the middle of the plot, for a garden of which a metre is [metre] on the table. Where the
 * day ends it stands on two arms, which grow out of the box. Under the midnight sun it is a ring, and one arm holds it at midnight.
 */
fun sunRail(sun: Sun, reach: Double = SUN_PATH, metre: Double = METRE_ON_TABLE): Shape {
    val smith = Smith()
    if (sun.dayLength == 0.0) return Shape(emptyList(), emptyList(), emptyList())
    // The axis of the sky: the path is a circle around it, so this is the way across the rail all along it.
    val lat = Math.toRadians(sun.latitude)
    val axis = Vec(0.0, sin(lat), -cos(lat))
    fun at(hour: Double, out: Double = 0.0) = sun.direction(hour).let { it * reach + (it - axis * (it dot axis)).unit() * out }
    fun outwards(hour: Double) = sun.direction(hour).let { (it - axis * (it dot axis)).unit() }
    val steps = max(24, (STEPS_ROUND * sun.dayLength / 24).toInt())
    val hours = (0..steps).map { sun.sunrise + sun.dayLength * it / steps }
    val out = hours.map(::outwards)
    val side = hours.map { axis }
    smith.bar(hours.map { at(it) }, out, side, THICK, WIDE, closed = sun.neverSets)
    smith.bar(hours.map { at(it, SCALE_OUT) }, out, side, WIRE, WIRE, closed = sun.neverSets)
    for (half in 0 until 48) {
        val hour = half / 2.0
        if (!sun.isUp(hour)) continue
        val along = (axis x outwards(hour)).unit()
        val whole = half % 2 == 0
        val noon = hour == 12.0
        // A half hour is only a notch on the wire.
        val from = if (whole) THICK else SCALE_OUT * 0.62
        val to = if (noon) NOON_OUT * 0.72 else SCALE_OUT
        val wide = if (noon) 2.0 * MARK else if (half % 6 == 0) 1.6 * MARK else if (whole) MARK else 0.6 * MARK
        smith.bar(listOf(at(hour, from), at(hour, to)), List(2) { along }, List(2) { axis }, wide, wide, closed = false)
        if (noon) smith.ball(at(hour, NOON_OUT * 0.72 + 0.0035), 0.0045)
        else if (half % 6 == 0) smith.ball(at(hour, SCALE_OUT + 0.0008), 0.0026, 5, 8)
    }
    for (end in if (sun.neverSets) listOf(0.0) else listOf(sun.sunrise, sun.sunset)) {
        val foot = at(end)
        smith.ball(foot, 0.0055)
        arm(smith, foot, metre)
    }
    return Shape(smith.points, smith.normals, smith.triangles)
}

/** From the end of the rail at [foot] to the edge of the box, in a bow like that of a lamp on a wall. */
private fun arm(smith: Smith, foot: Vec, metre: Double) {
    val far = sqrt(foot.x * foot.x + foot.z * foot.z)
    val way = Vec(foot.x / far, 0.0, foot.z / far)
    val edge = ARMS_FROM * metre / max(abs(way.x), abs(way.z))
    // Towards a corner of the box its edge is further out than the rail: there it stands on the wood, or on the lawn.
    val wood = foot.x.let { max(abs(it), abs(foot.z)) } > 5.1 * metre
    val from = if (edge < far) way * edge + Vec(0.0, ARMS_HIGH * metre, 0.0) else Vec(foot.x, if (wood) ARMS_HIGH * metre else 0.0, foot.z)
    val along = if (edge < far) far - edge else 0.0
    val line =
        (0..8).map { i ->
            val t = i / 8.0
            // It leaves the wood flat, dips, and comes up under the rail.
            from + (foot - from) * t + Vec(0.0, -0.28 * along * sin(PI * t), 0.0)
        }
    val side = Vec(-way.z, 0.0, way.x)
    val up = line.indices.map { i -> ((line[minOf(i + 1, 8)] - line[maxOf(i - 1, 0)]) x side).let { if ((it dot it) < 1e-12) way else it.unit() } }
    smith.bar(line, up, line.map { side }, 0.0014, 0.0032, closed = false)
    // A button where it is screwed on.
    smith.ball(from, 0.0055, 5, 9)
}

/** How high the sun stands at the end of a day that has no end, in radians: how far the ring is from the lawn there. */
internal fun Sun.lowest() = asin(direction(0.0).y)
