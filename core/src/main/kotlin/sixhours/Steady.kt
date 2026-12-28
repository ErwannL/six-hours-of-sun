package sixhours

import kotlin.math.abs

// What keeps the picture steady in the full-size garden. What nobody can see move is not told to the headset, and a
// headset that stays too slow for the garden is quietly spared what nobody misses. Never anything of the puzzle or the story.

/** Less than this no plant is seen to lean, in degrees: the tip of one that is as tall as the player's hip goes half a millimetre. And no crown of a tree. */
const val LEANS_BY_A_HAIR = 0.02
const val CROWN_BY_A_HAIR = 0.01

/** So far the clouds drift before they are turned again, in degrees: a fifth of a dot of the headset. */
const val CLOUDS_BY_A_HAIR = 0.01

/** Remembers what was told last, and lets only through what is at least a [hair] away from that. */
class Hair(private val hair: Double) {
    private var told = Double.NaN

    fun moves(to: Double): Boolean {
        if (abs(to - told) < hair) return false
        told = to
        return true
    }

    /** The next one counts, whatever it is. */
    fun forget() {
        told = Double.NaN
    }
}

/** The sun goes so far before its sky is painted again, as the cosine of a third of a degree. The picture of the sky has dots of two and a half. */
private const val SAME_AIR = 0.9999831

/** Whether nobody could tell the sky under the sun at [a] from that under the sun at [b]. */
fun sameAir(a: Vec, b: Vec) = (a dot b) > SAME_AIR

/** So many times the garden can be made easier to draw. What goes with each step: Spare.kt in the app. */
const val MOST_SPARED = 2

/** So many of a flock and of the bees still come when a headset is spared. */
const val FLOCK_SPARED = 3
const val BEES_SPARED = 1

/**
 * Below so many frames a second the first and the second step come. A headset shows 72 or 90, a screen that stands in for
 * one 60. The second is lower, so that a garden for which the first was nearly enough keeps the rest.
 */
private val TOO_SLOW = listOf(57.0, 52.0)

/** So long frames are counted before that is decided, in seconds, and so long nothing may have happened before it. */
const val LOOKS_FOR = 3.0
const val AFTER_STIR = 4.0

/**
 * Decides when a garden has to be made easier to draw. It only ever goes one way: what is spared does not come back while
 * the app runs, so nothing flickers. [step] is what was spared before.
 */
class Steady(step: Int = 0) {
    var step = step
        private set

    private var still = 0.0
    private var over = 0.0
    private var frames = 0

    /** One more frame that took so many [seconds]. True if a step more is needed. Only a [calm] garden counts: nobody is on the way, holds something or lets the day go by. */
    fun tick(seconds: Double, calm: Boolean): Boolean {
        if (!calm || step >= MOST_SPARED) return forget()
        still += seconds
        if (still < AFTER_STIR) return false
        over += seconds
        frames++
        if (over < LOOKS_FOR) return false
        val slow = frames / over < TOO_SLOW[step]
        over = 0.0
        frames = 0
        if (!slow) return false
        step++
        // To take something away costs a moment itself, and that does not count.
        still = 0.0
        return true
    }

    private fun forget(): Boolean {
        still = 0.0
        over = 0.0
        frames = 0
        return false
    }
}
