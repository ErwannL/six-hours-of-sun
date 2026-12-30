package sixhours

import kotlin.math.sqrt

/** The light on the lawn while something is in hand has so many dots each way. */
const val LAWN_DOTS = 256

/** And the lawn on the table itself: every tuft of it is a dot or two wide. */
const val TABLE_DOTS = 2 * LAWN_DOTS

/**
 * What a day without sun and a day full of it do to grass. On the table the real shadows are the puzzle. So the turf
 * there has no patches, or a dark one would be taken for a shadow, and it is darker as a whole: the lamp above it is
 * strong, and what it does not reach falls back clearly.
 */
private val MOSS = floatArrayOf(0.62f, 0.72f, 0.70f)
private val STRAW = floatArrayOf(0.93f, 0.93f, 0.80f)

/**
 * The [grass], a square of dots, with the light of [map]. [ground] is a coarser square: what else makes a spot lighter or
 * darker, 1 being the open lawn. Nothing is allocated for a single dot.
 */
fun lawnPicture(grass: IntArray, map: SunMap, ground: FloatArray = floatArrayOf(1f)): IntArray {
    val dots = sqrt(grass.size.toFloat()).toInt()
    val sun = map.smooth(dots)
    val squares = sqrt(ground.size.toFloat()).toInt()
    return IntArray(grass.size) { i ->
        val part = (sun[i] / FULL_SUN.toFloat()).coerceIn(0f, 1f)
        val share = ground[i / dots * squares / dots * squares + i % dots * squares / dots]
        var colour = 0xFF
        for (c in 0..2) colour = (colour shl 8) or ((grass[i] shr (16 - 8 * c) and 0xFF) * share * (MOSS[c] + (STRAW[c] - MOSS[c]) * part)).toInt().coerceIn(0, 255)
        colour
    }
}

/** Between two pictures of the same lawn: the first with [part] 0, the second with 1. */
fun between(first: IntArray, second: IntArray, part: Float) =
    IntArray(first.size) { i ->
        var colour = 0xFF
        for (c in 2 downTo 0) {
            val shift = 8 * c
            val from = first[i] shr shift and 0xFF
            colour = (colour shl 8) or (from + ((second[i] shr shift and 0xFF) - from) * part + 0.5f).toInt()
        }
        colour
    }
