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

/** The next place first, in degrees, and how far from the middle of the view it may be for all of it to be seen. */
private val BESIDE = (5..90 step 5).flatMap { listOf(it, -it) }
private const val STILL_SEEN = 25.0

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

    /**
     * To its place on arrival, or beside it if it has no room there: [free] tells. Best is one that hides nothing:
     * [clear]. Before a player who looks as [first] it is in sight if there is any room, even if it hides a little.
     */
    fun putBack(clear: (Vec) -> Boolean = { true }, first: Head? = null, free: (Vec) -> Boolean = { true }) {
        feet = Vec(0.0, 0.0, 0.0)
        val seen = first?.let { head -> (listOf(0) + BESIDE).map { it.toDouble() }.filter { inSight(head, it) && free(feet + Stand(0.0, it).toRoom(page)) } }.orEmpty()
        turn = seen.firstOrNull { clear(feet + Stand(0.0, it).toRoom(page)) } ?: seen.firstOrNull() ?: sideOf(feet, 0.0, free, clear) ?: 0.0
        aim = null
        stood = 0.0
    }

    private fun sideOf(feet: Vec, turn: Double, free: (Vec) -> Boolean, clear: (Vec) -> Boolean): Double? {
        val sides = SIDES.map { turn + it }.filter { free(feet + Stand(0.0, it).toRoom(page)) }
        return sides.firstOrNull { clear(feet + Stand(0.0, it).toRoom(page)) } ?: sides.firstOrNull()
    }

    /**
     * Something was put down behind it. If it hides that now, it goes round the player to the next place where it does
     * not, but never out of the sight of this [head]: a page that nobody finds is worse than one that hides a little.
     */
    fun makeWay(head: Head, free: (Vec) -> Boolean, clear: (Vec) -> Boolean) {
        if (aim != null || clear(at)) return
        val side =
            BESIDE.map { turn + it }.firstOrNull {
                val there = feet + Stand(0.0, it).toRoom(page)
                inSight(head, it) && free(there) && clear(there)
            }
        if (side != null) aim = feet to side
    }

    private fun inSight(head: Head, turn: Double) = abs(Math.toDegrees(head.lookAt(feet + Stand(0.0, turn).toRoom(page)).side)) < STILL_SEEN

    /** True if the page has moved. [free] tells whether it has room at a place, and [clear] whether it hides nothing there. */
    fun tick(head: Head, seconds: Double, clear: (Vec) -> Boolean = { true }, free: (Vec) -> Boolean): Boolean {
        val now = Vec(head.at.x, 0.0, head.at.z)
        if (hypot(now.x - where.x, now.z - where.z) > SMALL_STEP) {
            where = now
            stood = 0.0
        }
        stood += seconds
        if (aim == null) {
            if (stood < STANDS || hypot(at.x - now.x, at.z - now.z) < TOO_FAR) return false
            aim = now to (sideOf(now, head.turn, free, clear) ?: return false)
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
