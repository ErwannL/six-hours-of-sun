package sixhours

import kotlin.math.PI
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.sin

/** East is +x, up is +y, south is +z. One unit is one metre in the real garden. */
data class Vec(val x: Double, val y: Double, val z: Double) {
    operator fun plus(o: Vec) = Vec(x + o.x, y + o.y, z + o.z)

    operator fun minus(o: Vec) = Vec(x - o.x, y - o.y, z - o.z)

    operator fun times(k: Double) = Vec(x * k, y * k, z * k)

    infix fun dot(o: Vec) = x * o.x + y * o.y + z * o.z
}

/**
 * The sun over one place on one day.
 *
 * Hours are solar time: at 12.0 the sun is at its highest. Clock time differs by up to a couple of
 * hours, depending on longitude and daylight saving, but the length of the light does not.
 */
class Sun(val latitude: Double, val dayOfYear: Int) {
    private val lat = Math.toRadians(latitude)
    private val declination =
        asin(sin(Math.toRadians(-23.44)) * cos(2 * PI * (dayOfYear + 10) / 365.25))

    /** Half the length of the day, in hours. 0 in the polar night, 12 under the midnight sun. */
    private val halfDay: Double =
        acos((-kotlin.math.tan(lat) * kotlin.math.tan(declination)).coerceIn(-1.0, 1.0)) * 12 / PI

    val sunrise = 12 - halfDay
    val sunset = 12 + halfDay
    val dayLength = 2 * halfDay

    /** Unit vector from the garden towards the sun. */
    fun direction(hour: Double): Vec {
        val h = (hour - 12) * PI / 12
        return Vec(
            x = -cos(declination) * sin(h),
            y = sin(lat) * sin(declination) + cos(lat) * cos(declination) * cos(h),
            z = sin(lat) * cos(declination) * cos(h) - cos(lat) * sin(declination),
        )
    }

    /** The daylight hour whose sun is closest to [towards], for when somebody drags the sun. */
    fun hourNearest(towards: Vec): Double {
        if (dayLength == 0.0) return 12.0
        val steps = 288
        return (0..steps)
            .map { sunrise + dayLength * it / steps }
            .maxBy { direction(it) dot towards }
    }
}
