package sixhours

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.sin

/** How far each kind of thing leans in the strongest gust, in degrees. */
const val GRASS_LEANS = 26.0
const val FLOWERS_LEAN = 11.0
const val CROPS_LEAN = 5.0
const val CROWN_LEANS = 1.3

/** How far the plants of a bed lean. Those that are tied to a stake hardly do. */
val Crop.leans
    get() = if (this == Crop.TOMATO) 1.2 else CROPS_LEAN

/** How much of its height a lawn loses in the strongest gust where it cannot be bent, and what leans less in proportion. */
private const val PRESSED = 0.30

/**
 * What the wind leaves of the height of plants that lean by [degrees], if the headset cannot bend them: it presses them
 * down. So a gust still runs over the lawn as a wave, and every foot keeps its place.
 */
fun pressed(degrees: Double) = 1 - PRESSED * (degrees / GRASS_LEANS).coerceIn(0.0, 1.3)

/**
 * The wind over the full-size garden of one place. It is never quite still, and every few seconds a gust runs across
 * the lawn: what stands [along] its way leans one after the other, and springs back. A function of place and time only.
 *
 * [from] is where it comes from, in degrees clockwise from north, as in a weather report. [force] is 1 for a fresh
 * breeze, and [gustsEvery] the time from one gust to the next in seconds.
 */
class Wind(from: Double, private val force: Double, private val gustsEvery: Double) {
    private val way = Math.toRadians(from + 180)

    /** Where it blows to: a unit vector on the ground. North is -z. */
    val x = sin(way)
    val z = -cos(way)

    /** The turn about the vertical that brings east to where the wind blows, in degrees. */
    val turn = 90 - (from + 180) % 360

    /** How far down the wind a place lies, in metres from the middle of the garden. */
    fun along(x: Double, z: Double) = x * this.x + z * this.z

    /** How strong it is there at [time], in seconds: from 0, hardly any, to 1 in the heart of the strongest gust. */
    fun strength(along: Double, time: Double): Double {
        val t = time - along / GUST_SPEED
        // A gust comes fast and dies away slowly. Every one is different, and the smaller ones come between them.
        val gust = gust(t / gustsEvery) + 0.45 * gust(t / gustsEvery * 1.618 + 0.4)
        return ((BREEZE + (1 - BREEZE) * gust) * force).coerceIn(0.0, 1.0)
    }

    /** How far something at this place leans now, in degrees, if the strongest gust makes it lean by [most]. */
    fun lean(along: Double, time: Double, most: Double): Double {
        val strength = strength(along, time)
        // It trembles while it leans, and nods a little when the air is nearly still. What is stiff trembles less often.
        val pace = if (most > 15) 9.0 else if (most > 3) 5.0 else 2.2
        val tremble = 0.16 * sin(time * pace - along * 1.9) + 0.09 * sin(time * pace * 0.43 + along * 0.7)
        return most * (strength + tremble * (0.35 + strength))
    }

    private fun gust(turns: Double): Double {
        val number = kotlin.math.floor(turns)
        val part = turns - number
        // Between 0.35 and 1, always the same for the same gust.
        val size = 0.35 + 0.65 * ((sin(number * 12.9898) * 43758.547).let { it - kotlin.math.floor(it) })
        val rise = 1 - exp(-part * 14)
        val fall = exp(-part * 3.2) * (1 - part)
        return size * rise * fall * 1.9
    }

    companion object {
        /** As fast as a gust runs over the grass, in metres a second: slow enough for the eye to follow it. */
        const val GUST_SPEED = 3.2

        /** What always blows, as a part of the strongest gust. */
        private const val BREEZE = 0.14

        fun of(land: Land) =
            when (land) {
                // The mistral.
                Land.TOULON -> Wind(320.0, 0.95, 7.0)
                Land.EDINBURGH -> Wind(245.0, 1.0, 6.0)
                // Down the fjord.
                Land.TROMSO -> Wind(20.0, 0.8, 8.0)
                Land.QUITO -> Wind(100.0, 0.7, 9.0)
                // From the sea.
                Land.RIO -> Wind(170.0, 0.65, 8.0)
                Land.MELBOURNE -> Wind(225.0, 0.9, 6.5)
            }
    }
}

/**
 * How to make many stems lean by [degrees] with one movement, each about its own foot. To turn them all together would
 * lift some feet out of the ground and push others into it. A shear does not, and a shear is a stretch between two turns:
 * the plants are turned back by [BACK] once and for all, then stretched by [longer] and [shorter], then turned by [turn].
 * All of it happens in the upright plane of the wind. Every stem keeps its length, and its foot its place.
 */
class Lean(degrees: Double) {
    private val half = Math.toRadians(degrees) / 2
    val turn = 45 - degrees / 2
    val longer = cos(half) + sin(half)
    val shorter = max(cos(half) - sin(half), 0.01)

    /** Where a point goes that is [along] metres down the wind and [up] metres high. The app leaves this to the headset. */
    fun of(along: Double, up: Double): Pair<Double, Double> {
        fun turned(a: Double, u: Double, degrees: Double): Pair<Double, Double> {
            val t = degrees * PI / 180
            return a * cos(t) - u * sin(t) to a * sin(t) + u * cos(t)
        }
        val (a, u) = turned(along, up, BACK)
        return turned(a * longer, u * shorter, turn)
    }

    companion object {
        const val BACK = -45.0
    }
}
