package sixhours

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.pow

/** A spot in the sun this long or longer is as bright as the lawn gets. */
const val FULL_SUN = 10.0

/** The places for a bed are looked at in squares of 12.5 cm: a hand puts it down every 25. */
private const val PLACES = 80

/** The light that full sun adds to the grass, and the shine around the places where the bed in hand would be happy. */
private val GOLD = Tint(0.57, 0.465, 0.15)
private val RIM = Tint(0.56, 0.50, 0.30)

/** What is left of the colours of the lawn while the light lies on it: cool and clear, like the shade of a tree. */
val DUSK = Tint(0.74, 0.84, 0.95)

/**
 * The same at true size. There the house stands over the grass and takes most of its light, so that a dusk like the one on
 * the table would be night: the lawn keeps nearly all its colours, and a little light lies on every tuft of it.
 */
val DUSK_LARGE = Tint(0.90, 0.96, 1.0)
val GLIMMER = Tint(0.16, 0.21, 0.14)

/** How much more than the grass itself the light on it differs from blade to blade. */
private const val LIVELY = 1.7f

/** How strong the light of so many [hours] of sun is, from 0 to 1. Every hour more is lighter: that alone says it. */
fun poolLight(hours: Double) = (hours / FULL_SUN).coerceIn(0.0, 1.0).pow(1.25)

/** The colour that so many [hours] make of [grass], as the headset adds it up, for a key to the lawn. */
fun litGrass(grass: Tint, hours: Double): Tint {
    fun one(green: Double, dusk: Double, gold: Double) =
        ((green * dusk).pow(2.2) + (gold * poolLight(hours)).pow(2.2)).coerceAtMost(1.0).pow(1 / 2.2)
    return Tint(one(grass.r, DUSK.r, GOLD.r), one(grass.g, DUSK.g, GOLD.g), one(grass.b, DUSK.b, GOLD.b))
}

/**
 * The hours of [map] as a picture to be added to the lawn, [dots] each way from the north-west: pools of gold without a
 * step or a line. The light falls on [grass], a picture of [LAWN_DOTS] each way, and every tuft of it takes its share. With
 * [happy], from [happyPlaces], a soft rim of light lies around those places. The [glimmer] lies everywhere.
 */
fun poolPicture(map: SunMap, grass: IntArray, happy: FloatArray? = null, dots: Int = LAWN_DOTS, glimmer: Tint? = null): IntArray {
    val light = map.smooth(dots)
    val places = happy?.let { smoothly(it, PLACES, dots) }
    val step = LAWN_DOTS / dots
    fun bright(i: Int) = grass[i].let { (it shr 16 and 0xFF) + 2 * (it shr 8 and 0xFF) + (it and 0xFF) } / 4f
    val usual = grass.indices.sumOf { bright(it).toDouble() }.toFloat() / grass.size
    // The headset adds light, and not the numbers that stand for it: these are looked up, not worked out for each dot.
    val gold = Array(3) { c -> FloatArray(SHADES + 1) { (GOLD[c] * poolLight(FULL_SUN * it / SHADES)).pow(2.2).toFloat() } }
    val least = FloatArray(3) { c -> glimmer?.get(c)?.pow(2.2)?.toFloat() ?: 0f }
    val shine = FloatArray(3) { RIM[it].pow(2.2).toFloat() }
    return IntArray(dots * dots) { i ->
        val x = i % dots
        val y = i / dots
        val tuft = (1 + (bright(y * step * LAWN_DOTS + x * step) / usual - 1) * LIVELY).coerceIn(0.4f, 1.6f)
        val rim = if (places == null) 0f else rimAt(places[i])
        // Nothing at the edge of the plot, or the picture would be seen to float.
        val edge = (minOf(x, dots - 1 - x, minOf(y, dots - 1 - y)) * step / 2f).coerceAtMost(1f)
        val shade = (light[i] / FULL_SUN.toFloat() * SHADES).toInt().coerceIn(0, SHADES)
        var colour = 0xFF
        for (c in 0..2) colour = (colour shl 8) or painted((least[c] + gold[c][shade] + shine[c] * rim) * tuft * edge)
        colour
    }
}

private const val SHADES = 512

/** The number from 0 to 255 that stands for so much light in a picture. */
private fun painted(light: Float) = PAINTED[(light * (PAINTED.size - 1)).toInt().coerceIn(0, PAINTED.size - 1)]

private val PAINTED = IntArray(4096) { ((it / 4095.0).pow(1 / 2.2) * 255 + 0.5).toInt() }

/** Brightest just inside the edge of a place, and gone a step further in and out. */
private fun rimAt(inside: Float): Float {
    val off = inside - 0.58f
    return exp(-(off * off) / (if (off < 0) 0.045f else 0.075f))
}

/**
 * Where the middle of [bed] would have the light it wants: 1 there and 0 elsewhere, with soft ends, [PLACES] each way.
 * Null if it would have it nowhere that it can lie. The hours come from [map], and are right to a quarter of an hour or so.
 */
fun Garden.happyPlaces(bed: Thing, map: SunMap): FloatArray? {
    val wish = bed.crop?.hours ?: return null
    val others = things.filter { it.id != bed.id }
    // It always lands on one of these spots, and each has the ground around it to itself.
    val spots = (PLOT / SNAP).toInt() + 1
    var any = false
    val good =
        BooleanArray(spots * spots) { i ->
            val there = bed.copy(x = i % spots * SNAP - PLOT / 2, z = i / spots * SNAP - PLOT / 2)
            // An edge that is only there because something is in the way says nothing about the light, and gets no rim.
            val good = hoursAt(there, map) in wish
            if (good && there.fits() && others.none { it.overlaps(there) }) any = true
            good
        }
    if (!any) return null
    val ground = FloatArray(PLACES * PLACES) { i -> if (good[(i / PLACES + 1) / 2 * spots + (i % PLACES + 1) / 2]) 1f else 0f }
    return blurred(ground, PLACES)
}

/** The hours [bed] would get where it is, read from [map]. */
fun hoursAt(bed: Thing, map: SunMap) = bed.bedPoints().let { all -> all.sumOf { map.between(it.x / PLOT + 0.5, it.z / PLOT + 0.5) } / all.size }

/** The hours on the whole plot, [dots] each way from the north-west, without a bend or a step. */
fun SunMap.smooth(dots: Int) = smoothly(FloatArray(hours.size) { hours[it].toFloat() }, size, dots)

/** Corners become round, and edges soft over some 25 cm. */
private const val WIDE = 5

private fun blurred(from: FloatArray, size: Int): FloatArray {
    val near = FloatArray(WIDE + 1) { exp(-(it * it) / 8f) }
    val all = 2 * near.sum() - near[0]
    fun along(source: FloatArray, step: Int) =
        FloatArray(source.size) { i ->
            val at = i / step % size
            var sum = 0f
            for (k in -WIDE..WIDE) sum += source[i + ((at + k).coerceIn(0, size - 1) - at) * step] * near[abs(k)]
            sum / all
        }
    return along(along(from, 1), size)
}

/**
 * The same values with [to] dots each way instead of [size]: a curve that goes by them without a bend or a step, first
 * along the rows and then along the columns.
 */
internal fun smoothly(from: FloatArray, size: Int, to: Int): FloatArray {
    val first = IntArray(to)
    val share = FloatArray(to * 4)
    for (i in 0 until to) {
        val at = (i + 0.5f) / to * size - 0.5f
        val low = floor(at).toInt()
        val t = at - low
        first[i] = low - 1
        share[i * 4] = (1 - t) * (1 - t) * (1 - t) / 6
        share[i * 4 + 1] = (3 * t * t * t - 6 * t * t + 4) / 6
        share[i * 4 + 2] = (-3 * t * t * t + 3 * t * t + 3 * t + 1) / 6
        share[i * 4 + 3] = t * t * t / 6
    }
    val rows = FloatArray(size * to)
    for (row in 0 until size) for (i in 0 until to) {
        var sum = 0f
        for (k in 0..3) sum += from[row * size + (first[i] + k).coerceIn(0, size - 1)] * share[i * 4 + k]
        rows[row * to + i] = sum
    }
    val done = FloatArray(to * to)
    for (row in 0 until to) for (k in 0..3) {
        val source = (first[row] + k).coerceIn(0, size - 1) * to
        val part = share[row * 4 + k]
        for (i in 0 until to) done[row * to + i] += rows[source + i] * part
    }
    return done
}
