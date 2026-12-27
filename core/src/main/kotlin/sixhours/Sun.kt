package sixhours

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** East is +x, up is +y, south is +z. One unit is one metre in the real garden. */
data class Vec(val x: Double, val y: Double, val z: Double) {
    operator fun plus(o: Vec) = Vec(x + o.x, y + o.y, z + o.z)

    operator fun minus(o: Vec) = Vec(x - o.x, y - o.y, z - o.z)

    operator fun times(k: Double) = Vec(x * k, y * k, z * k)

    infix fun dot(o: Vec) = x * o.x + y * o.y + z * o.z

    fun unit() = this * (1 / sqrt(this dot this))
}

/** The most the sun moves in one step of a drag, in hours. */
private const val REACH = 1.0
private const val REACH_STEPS = 60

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

    /** Under the midnight sun one day runs into the next, and so does a drag. */
    val neverSets = dayLength >= 24

    fun isUp(hour: Double) = neverSets || hour > sunrise && hour < sunset

    /** The hour to show when somebody asks for [hour]: within the day, or round the clock if the sun never sets. */
    fun within(hour: Double) = if (neverSets) hour.mod(24.0) else hour.coerceIn(sunrise, sunset)

    /** Unit vector from the garden towards the sun. */
    fun direction(hour: Double): Vec {
        val h = (hour - 12) * PI / 12
        return Vec(
            x = -cos(declination) * sin(h),
            y = sin(lat) * sin(declination) + cos(lat) * cos(declination) * cos(h),
            z = sin(lat) * cos(declination) * cos(h) - cos(lat) * sin(declination),
        )
    }

    /** How far the sun has climbed, from 0 at sunrise and sunset to [steps] - 1 around noon. */
    fun step(hour: Double, steps: Int): Int {
        if (dayLength == 0.0) return 0
        return ((1 - abs(hour - 12) / halfDay) * steps).toInt().coerceIn(0, steps - 1)
    }

    /**
     * The hour that brings the sun closest to [hand], for when somebody drags it from [hour].
     *
     * What counts is what the player sees from [eye]: how far away the hand seems is mostly
     * guesswork. All three are measured from the middle of the plot, in lengths of the sun's path. The
     * sun never moves more than [REACH] hours at once, or it would jump across the day where its path
     * crosses itself in the player's view.
     *
     * Under the midnight sun the answer may lie a little before 0 or after 24: see [within].
     */
    fun follow(hand: Vec, hour: Double, eye: Vec): Double {
        if (dayLength == 0.0) return 12.0
        val aim = (hand - eye).unit()
        return (-REACH_STEPS..REACH_STEPS)
            .map { hour + REACH * it / REACH_STEPS }
            .map { if (neverSets) it else it.coerceIn(sunrise, sunset) }
            .maxBy { (direction(it) - eye).unit() dot aim }
    }

    /**
     * The hour when somebody who stands under this sky and looks towards [sight] pushes the sun by [step] from [hour],
     * in lengths of its distance.
     *
     * Right is right and up is up as they would see it if they turned to the sun, so whoever keeps pulling to one side
     * takes it all the way round, also behind their back. As in [follow], the answer may lie beyond midnight.
     *
     * In the tropics the sun climbs straight up and goes down straight, and a pull to the side would say nothing or change
     * its mind on the way. There it leads towards the west or the east, whichever is on that side of somebody who looks
     * to the sun at noon. If that stands right overhead, their look decides, or else [first], the one they came with.
     */
    fun push(hour: Double, step: Vec, sight: Vec, first: Vec = sight): Double {
        if (dayLength == 0.0) return 12.0
        val ahead = Vec(sight.x, 0.0, sight.z).unit()
        val right = step dot ahead.cross(UP)
        val noon = direction(12.0).z
        // A little below nothing is nothing.
        val later = (if (abs(noon) > 0.2) noon else if (abs(ahead.z) > 0.35) ahead.z else first.z) > -0.05
        val steep = abs(latitude) < TROPICS
        var at = hour
        repeat(PUSHES) {
            val sun = direction(at)
            // Right overhead every way is as good as another, and only the look tells where right is.
            val to = Vec(sun.x, 0.0, sun.z) + ahead * OVERHEAD
            val side = to.unit().cross(UP)
            val hourly = (direction(at + 0.01) - direction(at - 0.01)) * 50.0
            val speed = sqrt(hourly dot hourly)
            var sideways = (side dot hourly) / speed
            if (steep) sideways = abs(sideways).coerceAtLeast(LEANING) * if (later) 1 else -1
            val upwards = (side.cross(sun) dot hourly) / speed
            at += (sideways * right + upwards * step.y) / PUSHES / speed
            if (!neverSets) at = at.coerceIn(sunrise, sunset)
        }
        return at
    }
}

private val UP = Vec(0.0, 1.0, 0.0)

/** A push is taken in so many small ones, because the way of the sun bends. */
private const val PUSHES = 8

/** How much the player's own look counts against the direction of the sun, whose weight is the cosine of its height. */
private const val OVERHEAD = 0.15

/** Nearer to the equator than this, in degrees, the way of the sun is too steep for a hand that pulls to the side. */
private const val TROPICS = 30.0

/** How much of a pull to the side counts there. */
private const val LEANING = 0.6

/** The direction on the way from this one to [other], softly, when [part] of the way is over. Both have a length of 1. */
fun Vec.between(other: Vec, part: Double): Vec {
    val k = softly(part)
    val way = this * (1 - k) + other * k
    // Right across the sky from each other there is no shortest way.
    return if ((way dot way) < 1e-6) other else way.unit()
}
