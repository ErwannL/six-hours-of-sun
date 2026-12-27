package sixhours

import kotlin.math.abs

// What keeps a player well in a garden that sometimes moves. A world that goes where nobody walked makes one sick, the
// more so the faster it starts. A garden that only goes along with the head, as at a wall, stands still for the eyes.

/** The eyes of somebody who sits are between these heights over the floor, in metres. Children who stand are welcome too. */
val EYES_OF_A_SEAT = 0.7..1.4

/** So much a player on a chair may rise before the garden stops giving them the eyes of somebody who stands, in metres. */
private const val STRETCHES = 0.2

/**
 * How far the garden goes up or down with its player. Whoever sits when they come gets the eyes of somebody who stands: the
 * ground is a little lower than the floor, and all of the garden, its pages and its signs are where they belong. Once they
 * get up, that goes away as they rise. [between] is where a person can have their eyes: see [liftFor].
 */
class EyeLevel(private val between: ClosedFloatingPointRange<Double> = EYES_BETWEEN) {
    /** Whether the eyes have been seen, and it is decided whether they are those of somebody who sits. */
    var known = false
        private set

    /** By how much the player is raised, in metres. */
    var raised = 0.0
        private set

    /** The first look, with the [eyes] at this height. The garden may only do this while it is small: [mayRise]. */
    fun begin(eyes: Double, mayRise: Boolean) {
        if (known) return
        known = true
        // Where a mouse moves the head, nobody sits.
        if (mayRise && eyes in EYES_OF_A_SEAT && eyes in between) raised = EYE_HEIGHT - eyes
    }

    /** Where the ground of the garden is over the floor. */
    fun lift(eyes: Double): Double {
        // Below that the head has its garden to itself, or every nod would be swallowed.
        raised = minOf(raised, (EYE_HEIGHT + STRETCHES - eyes).coerceAtLeast(0.0))
        return liftFor(eyes + raised, between) - raised
    }
}

/** The fastest that the garden leads somebody out of what was put on them, in metres a second, and how fast it gets there. */
const val LED_AT = 1.0
const val LED_FASTER = 2.0

/** Somebody is led out of a thing that was put where they stand: softly at first, and never faster than one walks. */
class Led {
    private var speed = 0.0

    /** How far in these [seconds], in metres. */
    fun step(stuck: Boolean, seconds: Double): Double {
        speed = if (stuck) (speed + LED_FASTER * seconds).coerceAtMost(LED_AT) else 0.0
        return speed * seconds
    }
}

/** The most that is taken from the edges of the view while the garden goes along, and while it grows, from 0 to 1. */
private const val MOST_ALONG = 0.6
private const val MOST_GROWING = 0.35

/** Slower than this nobody minds, faster than that it does not get darker: metres a second, and sizes by a second. */
private val MINDS_ALONG = 0.15..1.2
private val MINDS_GROWING = 0.25..1.3

/** Faster than this, in metres a second, is no way but a leap, behind a closed sky. */
private const val LEAP = 8.0

/** How much darker it gets in a second at most, and lighter again. It must not flicker itself. */
private const val DARKER = 2.5
private const val LIGHTER = 0.9

/** How dark the edges of the view are: what is seen from the corners of the eyes is what makes one dizzy. */
class Dimming {
    var now = 0.0
        private set

    /**
     * The garden goes [along] at so many metres a second, and [grows] by so much of itself in a second: 0.7 is twice its
     * size after one. [seconds] have passed.
     */
    fun tick(along: Double, grows: Double, seconds: Double): Double {
        fun part(of: Double, range: ClosedFloatingPointRange<Double>) = softly((of - range.start) / (range.endInclusive - range.start))
        val aim = if (along > LEAP) now else maxOf(part(along, MINDS_ALONG) * MOST_ALONG, part(abs(grows), MINDS_GROWING) * MOST_GROWING)
        now += (aim - now).coerceIn(-LIGHTER * seconds, DARKER * seconds)
        return now
    }
}
