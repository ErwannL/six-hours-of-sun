package sixhours

import kotlin.math.ceil

/** Half the width of the sun's path in the sky, and half the length of the bead at a full hour and at noon, in radians. */
private const val HALF_WIDE = 0.0100
private const val BEAD = 0.0170
private const val NOON_BEAD = 0.0240

/** So high up, as the sine of the angle, the path is as wide as it gets. Below that it thins out towards the horizon. */
private const val CLEAR_OF_HAZE = 0.12

/** What is left of its width at the horizon. Where the sun never sets, its way along the horizon has to be seen. */
private const val AT_HORIZON = 0.35
private const val AT_MIDNIGHT = 0.5

/** The path is so many straight pieces, and as wide as each of these parts of its width: its edges are fainter than its middle. */
private const val PIECES = 120
private val WIDTHS = listOf(1.0, 0.72, 0.45, 0.22)

/**
 * The way of [sun] across the sky from sunrise to sunset, as a ribbon with a bead at every full hour. It is made for
 * somebody in its middle, who sees the front of every triangle. Empty when the sun does not rise.
 */
class SkyPath(private val sun: Sun) {
    /** Directions from the eye, each with its part of the day, from 0 at sunrise to 1 at sunset. */
    val points = mutableListOf<Pair<Vec, Double>>()
    val triangles = mutableListOf<Int>()

    init {
        if (sun.dayLength > 0) for (wide in WIDTHS) {
            val first = points.size
            for (i in 0..PIECES) {
                val hour = sun.sunrise + sun.dayLength * i / PIECES
                val side = sideAt(hour) * (HALF_WIDE * wide * clearAt(hour))
                add(hour, side * -1.0)
                add(hour, side)
            }
            for (i in 0 until PIECES) {
                val a = first + 2 * i
                triangles += listOf(a, a + 1, a + 3, a, a + 3, a + 2)
            }
            var hour = ceil(sun.sunrise + 0.1)
            while (hour < sun.sunset - 0.1) {
                bead(hour, (if (hour == 12.0) NOON_BEAD else BEAD) * wide * clearAt(hour))
                hour++
            }
        }
    }

    private fun bead(hour: Double, half: Double) {
        val a = points.size
        val on = aheadAt(hour) * half
        val side = sideAt(hour) * half
        for (it in listOf(on * -1.0, side, on, side * -1.0)) add(hour, it)
        triangles += listOf(a, a + 1, a + 2, a, a + 2, a + 3)
    }

    /** How wide the path is at [hour], from 0 to 1: a ribbon that narrows in the haze at both ends. */
    private fun clearAt(hour: Double): Double {
        val up = (sun.direction(hour).y / CLEAR_OF_HAZE).coerceIn(0.0, 1.0)
        val least = if (sun.neverSets) AT_MIDNIGHT else AT_HORIZON
        return least + (1 - least) * up * up * (3 - 2 * up)
    }

    private fun add(hour: Double, off: Vec) {
        points += (sun.direction(hour) + off).unit() to ((hour - sun.sunrise) / sun.dayLength).coerceIn(0.0, 1.0)
    }

    /** Where the sun goes at [hour]. */
    private fun aheadAt(hour: Double) = (sun.direction(hour + 0.05) - sun.direction(hour - 0.05)).unit()

    private fun sideAt(hour: Double) = sun.direction(hour).cross(aheadAt(hour)).unit()
}

/** For each of [count] equal parts of the day, whether the bed with these spans of light and shade is in the sun. */
fun List<Span>.sunny(sun: Sun, count: Int): List<Boolean> =
    List(count) { i ->
        val hour = sun.sunrise + sun.dayLength * (i + 0.5) / count
        (firstOrNull { hour < it.to } ?: last()).thief == null
    }

internal fun Vec.cross(o: Vec) = Vec(y * o.z - z * o.y, z * o.x - x * o.z, x * o.y - y * o.x)
