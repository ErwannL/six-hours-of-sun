package sixhours

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.round

/** A page further from the eyes than this is too small to read, in metres. */
private const val TOO_FAR = 1.6

/** It only comes once the player has stood still for so long, in seconds, give or take a small step, in metres. */
private const val STANDS = 0.6
private const val SMALL_STEP = 0.15

/** Before the player's face first, then more and more to the side, in degrees: a wall may be in the way. */
private val SIDES = listOf(0) + (25..175 step 25).flatMap { listOf(it, -it) } + 180

/**
 * The page with the hour comes after a player who has walked away from it, to where it was before them on arrival:
 * [page] is that place around their feet. It stays where it is as long as it can be read.
 */
class PageWalks(private val page: Vec) {
    /** Around which place on the floor the page is, and by how many degrees it is turned to the left there. */
    var feet = Vec(0.0, 0.0, 0.0)
        private set
    var turn = 0.0
        private set

    /** Where the page is now. */
    val at
        get() = feet + Stand(0.0, turn).toRoom(page)

    private var aim: Pair<Vec, Double>? = null
    private var stood = 0.0
    private var where = feet

    /** To its place on arrival, or beside it if it has no room there: [free] tells. */
    fun putBack(free: (Vec) -> Boolean = { true }) {
        feet = Vec(0.0, 0.0, 0.0)
        turn = (SIDES.firstOrNull { free(Stand(0.0, it.toDouble()).toRoom(page)) } ?: 0).toDouble()
        aim = null
        stood = 0.0
    }

    /** True if the page has moved. [free] tells whether it has room at a place. */
    fun tick(head: Head, seconds: Double, free: (Vec) -> Boolean): Boolean {
        val now = Vec(head.at.x, 0.0, head.at.z)
        if (hypot(now.x - where.x, now.z - where.z) > SMALL_STEP) {
            where = now
            stood = 0.0
        }
        stood += seconds
        if (aim == null) {
            if (stood < STANDS || hypot(at.x - now.x, at.z - now.z) < TOO_FAR) return false
            val side = SIDES.firstOrNull { free(now + Stand(0.0, head.turn + it).toRoom(page)) } ?: return false
            aim = now to head.turn + side
        }
        val (toFeet, toTurn) = aim!!
        val pull = 1 - exp(-seconds * 7)
        val left = (toTurn - turn).let { it - 360 * round(it / 360) }
        feet += (toFeet - feet) * pull
        turn += left * pull
        if (hypot(toFeet.x - feet.x, toFeet.z - feet.z) < 0.005 && abs(left) < 0.5) {
            feet = toFeet
            turn = toTurn
            aim = null
        }
        return true
    }
}
