package sixhours

/** The picture of the lawn on the table has so many dots each way. */
const val LAWN_DOTS = 256

/**
 * What a day without sun and a day full of it do to grass, and how much of the blotches of the turf is left.
 * On the table the real shadows are the puzzle. So the lawn there is even, or a dark patch would be taken
 * for one, and darker as a whole: the lamp above it is strong, and what it does not reach falls back clearly.
 */
private val MOSS = floatArrayOf(0.60f, 0.70f, 0.68f)
private val STRAW = floatArrayOf(0.92f, 0.86f, 0.66f)
private const val BLOTCHES = 0.6f

/** The [grass], whose colour is [middle] on the whole, with the light of [map]. Nothing is allocated for a single dot. */
fun lawnPicture(grass: IntArray, middle: FloatArray, map: SunMap): IntArray {
    val sun = map.smooth(LAWN_DOTS)
    return IntArray(LAWN_DOTS * LAWN_DOTS) { i ->
        val part = (sun[i] / FULL_SUN.toFloat()).coerceIn(0f, 1f)
        var colour = 0xFF
        for (c in 0..2) {
            val blade = middle[c] + ((grass[i] shr (16 - 8 * c) and 0xFF) - middle[c]) * BLOTCHES
            colour = (colour shl 8) or (blade * (MOSS[c] + (STRAW[c] - MOSS[c]) * part)).toInt().coerceIn(0, 255)
        }
        colour
    }
}

fun middleOf(grass: IntArray) = FloatArray(3) { c -> grass.sumOf { (it shr (16 - 8 * c) and 0xFF).toLong() } / grass.size.toFloat() }
