package sixhours

private const val STEPS_AN_HOUR = 6
private const val STEP = 1.0 / STEPS_AN_HOUR

/** Every ten minutes of daylight, with the sun already worked out. */
internal fun Sun.moments(): List<Pair<Double, Vec>> =
    generateSequence(sunrise + STEP / 2) { it + STEP }
        .takeWhile { it < sunset }
        .map { it to direction(it) }
        .toList()

/** Hours of direct sun each square of the plot gets in a day, row by row from the north-west. */
class SunMap(garden: Garden, sun: Sun, val size: Int = 40) {
    val hours: DoubleArray

    init {
        val moments = sun.moments().map { it.second }
        hours =
            DoubleArray(size * size) { i ->
                val point = pointAt(i % size, i / size, size)
                moments.count { garden.isLit(point, it) } * STEP
            }
    }

    /** The hours at any spot, blended from the squares around it. [u] goes east and [v] south, 0 to 1. */
    fun between(u: Double, v: Double): Double {
        val x = (u * size - 0.5).coerceIn(0.0, size - 1.0)
        val y = (v * size - 0.5).coerceIn(0.0, size - 1.0)
        val left = x.toInt().coerceAtMost(size - 2)
        val top = y.toInt().coerceAtMost(size - 2)
        fun row(r: Int) = hours[r * size + left] * (left + 1 - x) + hours[r * size + left + 1] * (x - left)
        return row(top) * (top + 1 - y) + row(top + 1) * (y - top)
    }
}

/** The middle of square ([column], [row]) of a plot cut into [size] by [size]. */
fun pointAt(column: Int, row: Int, size: Int) =
    Vec((column + 0.5) / size * PLOT - PLOT / 2, 0.0, (row + 0.5) / size * PLOT - PLOT / 2)

/** The spots of a bed where its light is measured. */
internal const val BED_POINTS = 6

internal fun Thing.bedPoints() =
    listOf(-0.6, 0.0, 0.6).flatMap { u -> listOf(-0.5, 0.5).map { v -> Vec(x + u * halfX, 0.0, z + v * halfZ) } }

/** [lit] counts one for each spot of a bed and each moment that it is in the sun. */
internal fun hoursOf(lit: Int) = lit / (STEPS_AN_HOUR * BED_POINTS).toDouble()

/** The day of one bed: how much light it got, and when. */
class BedDay(garden: Garden, bed: Thing, sun: Sun) {
    /** The share of the bed in the sun, for each hour of the day from midnight. */
    val byHour: List<Double>

    /** Hours of direct sun, averaged over the bed. */
    val hours: Double

    /** Who takes the light, worked out when somebody asks. */
    val thieves by lazy { Thieves(garden, bed, sun) }

    init {
        val points = bed.bedPoints()
        // Whole numbers, because a bed that gets exactly six hours must not end up a hair under.
        val lit = IntArray(24)
        for ((hour, direction) in sun.moments()) {
            lit[hour.toInt().coerceIn(0, 23)] += points.count { garden.isLit(it, direction) }
        }
        byHour = lit.map { hoursOf(it).coerceAtMost(1.0) }
        hours = hoursOf(lit.sum())
    }
}
