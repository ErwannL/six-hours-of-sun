package sixhours

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.hypot

// In the full-size garden the player has a shadow of their own. It is that of a figure in a straw hat, which stands where
// they stand and is never seen itself: the sun does the rest, so it falls on beds, bends up walls, and is gone in the shade
// of a house. The rules know nothing of it: no bed loses a minute to somebody who stands beside it.

/** The figure with its hat, in metres, for eyes [EYE_HEIGHT] over the ground: models/player.py. */
const val FIGURE_TALL = 1.79

/** No shadow of the player is longer, in metres: enough to leave the plot, and less than what the last light would make of it. */
const val LONGEST_SHADOW = 16.0

/** The middle of a body is so far behind its eyes, in metres. */
private const val BEHIND_EYES = 0.1

/** Between these heights over the ground the figure can have its eyes, in metres. */
private val FIGURE_EYES = 0.5..2.0

/** A head turns so far before its shoulders follow, in degrees. */
const val NECK = 30.0

/** How long the figure takes to catch up with the head, and with its turn, in seconds: a head is never quite still. */
private const val FOLLOWS = 0.12
private const val TURNS_IN = 0.35

/** A person moves at most this far between two looks, in metres. More is a new place. */
private const val ELSEWHERE = 1.0

/** How long the shadow takes to grow out of the player's feet, and to go back, in seconds. */
const val SHADOW_COMES = 1.4
const val SHADOW_GOES = 0.5

/** What nobody sees move: metres, degrees, and parts of its size. */
private const val STILL = 0.002
private const val STILL_TURN = 0.4
private const val STILL_SIZE = 0.004

/** How far the shadow of something so [tall] reaches over level ground while the sun stands at [sun]. */
fun shadowLength(tall: Double, sun: Vec) = if (sun.y <= 0) 0.0 else tall * hypot(sun.x, sun.z) / sun.y

/**
 * How much of its size a figure so [tall] keeps while the sun stands at [sun], from 0 to 1. Only when it is very low
 * the figure gets smaller, so that its shadow is no longer than [LONGEST_SHADOW]: at the horizon nothing is left of it.
 */
fun sizeUnder(tall: Double, sun: Vec): Double {
    if (sun.y <= 0) return 0.0
    val long = shadowLength(tall, sun)
    return if (long <= LONGEST_SHADOW) 1.0 else LONGEST_SHADOW / long
}

/**
 * Where the figure stands in the garden, its [turn] as [facing] has it, and its size: so many times as [wide] and as [tall] as it
 * was made. [size] is how much of the player it shows: all of them, but under a low sun, and while it comes or goes.
 */
data class Figure(val at: Vec, val turn: Double, val wide: Double, val tall: Double, val size: Double = 1.0)

/** Who throws the player's shadow. */
class OwnShadow {
    private var at: Vec? = null
    private var turn = 0.0

    /** How much of it has come, from 0 to 1. */
    private var there = 0.0
    private var shown: Figure? = null

    /**
     * After so many [seconds] more. [eyes] is where the player has them in the garden, one metre being one metre, and
     * [ahead] the way they look; null where they have no body, as in the place of a bed. The shadow only comes while the
     * garden [stands] still around them. Null while there is none; the same object as before if nothing moved.
     */
    fun tick(eyes: Vec?, ahead: Vec, sun: Vec, stands: Boolean, seconds: Double): Figure? {
        if (eyes == null) {
            // The sky is closed when that begins.
            there = 0.0
            at = null
            shown = null
            return null
        }
        // While the garden grows or shrinks, nobody knows any more where in it they are.
        if (stands || at == null) follow(eyes, ahead, seconds)
        there = (there + if (stands) seconds / SHADOW_COMES else -seconds / SHADOW_GOES).coerceIn(0.0, 1.0)
        val high = eyes.y.coerceIn(FIGURE_EYES) / EYE_HEIGHT
        val size = softly(there) * sizeUnder(FIGURE_TALL * high, sun)
        // Whoever crouches or is small is not as thin as they are short.
        val next = if (size < STILL_SIZE) null else Figure(at!!, turn, size * (1 + high) / 2, size * high, size)
        if (next == null || shown?.isLike(next) != true) shown = next
        return shown
    }

    private fun follow(eyes: Vec, ahead: Vec, seconds: Double) {
        val level = hypot(ahead.x, ahead.z)
        val looks = if (level < 1e-6) turn else facing(ahead.x, ahead.z)
        val back = if (level < 1e-6) 0.0 else BEHIND_EYES / level
        val feet = Vec(eyes.x - ahead.x * back, 0.0, eyes.z - ahead.z * back)
        val from = at
        if (from == null || hypot(feet.x - from.x, feet.z - from.z) > ELSEWHERE) {
            at = feet
            turn = looks
            return
        }
        at = from + (feet - from) * (1 - exp(-seconds / FOLLOWS))
        val left = (looks - turn + 540).mod(360.0) - 180
        val over = left - left.coerceIn(-NECK, NECK)
        turn = (turn + over * (1 - exp(-seconds / TURNS_IN)) + 540).mod(360.0) - 180
    }

    private fun Figure.isLike(o: Figure) =
        hypot(at.x - o.at.x, at.z - o.at.z) < STILL && abs((turn - o.turn + 540).mod(360.0) - 180) < STILL_TURN &&
            abs(wide - o.wide) < STILL_SIZE && abs(tall - o.tall) < STILL_SIZE
}
