package sixhours

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

// The first look at the table: a closed box with a painted sun on its lid. The lid parts in the middle, its boards run to both
// sides like those of a roll-top desk and go down inside the wood, and the garden comes up behind them. All in garden metres.

/** So many boards go to each side. */
const val LID_BOARDS = 4

/** From the middle of the closed lid to its ends, and up from the lawn to the middle of a board. */
const val HALF_LID = 4.92
const val LID_HIGH = 0.18

/** How thick a board is. */
const val BOARD_THICK = 0.09
private const val LONG = HALF_LID / LID_BOARDS

/** How sharply the boards turn down into the gap between the lawn and the wood. */
private const val BEND = 0.12

/** When its middle is so deep, a board is out of sight. */
private const val SUNK = 0.72
private const val OVER = PI / 2 * BEND

/** How far the front of a board has to go, from the middle of the lid. */
private const val DOWN = HALF_LID + OVER + LID_HIGH - BEND + SUNK + LONG / 2

/** The boards set out one after the other, the outermost first. A board that tips over the edge needs so much room behind it. */
private const val APART = 0.47
private const val WAY = DOWN - LONG + APART * (LID_BOARDS - 1) + APART / 2

/** Where a board is: [x] towards the side it goes to, [y] up from the lawn, and how far it is tilted, in degrees. */
data class BoardAt(val x: Double, val y: Double, val tilt: Double)

/** The way of the boards after [along] metres from the middle: flat, round the bend, and down. */
private fun track(along: Double): Pair<Double, Double> {
    val turned = ((along - HALF_LID) / BEND).coerceIn(0.0, PI / 2)
    val down = (along - HALF_LID - OVER).coerceAtLeast(0.0)
    return minOf(along, HALF_LID) + BEND * sin(turned) to LID_HIGH - BEND * (1 - cos(turned)) - down
}

/** How far back the other end of a board is that has its front [at]. It is stiff: both its ends are on the way, and the rest cuts the corner. */
private fun behind(at: Double): Double {
    val (x, y) = track(at)
    var near = at - LONG
    var far = at - 2 * LONG
    repeat(30) {
        val middle = (near + far) / 2
        val (u, v) = track(middle)
        if (hypot(u - x, v - y) < LONG) near = middle else far = middle
    }
    return near
}

/** From standing still to going along, without a jerk. */
private fun setOut(far: Double) = if (far <= 0) 0.0 else if (far < APART) far * far / (2 * APART) else far - APART / 2

/** The first look, from its first frame to its last. [first]: for somebody who has never seen it. Later it is short. */
class BoxLid(first: Boolean) {
    private val waits = if (first) 0.9 else 0.2
    private val opens = if (first) 1.9 else 0.65

    /** How long a thing takes to come up once nothing lies over it: with the boards 2.6 seconds, and later one. */
    val rises = if (first) RISES else 0.35
    private var time = 0.0

    /** How long all of it takes, in seconds. */
    val lasts = waits + opens

    val open
        get() = time >= lasts

    /** Whether the boards are on their way. */
    val moves
        get() = time > waits && !open

    /** Whether they have not set out yet. */
    val closed
        get() = time <= waits

    /** Until it [may] open, it stays closed. */
    fun tick(seconds: Double, may: Boolean = true) {
        time = if (may || !closed) time + seconds else minOf(time + seconds, waits)
    }

    /** It has been looked at for long enough. */
    fun hurry() {
        time = maxOf(time, waits)
    }

    /** Somebody wants to do something: it is open now. */
    fun openAtOnce() {
        time = lasts
    }

    /** Where the front of board number [i] from the middle is, along its way. */
    private fun front(i: Int): Double {
        val gone = ((time - waits) / opens).coerceIn(0.0, 1.0).let { it * it * (3 - 2 * it) } * WAY
        return LONG * (i + 1) + setOut(gone - APART * (LID_BOARDS - 1 - i))
    }

    /** The board number [i] from the middle, or nothing once it is down inside the box. */
    fun board(i: Int): BoardAt? {
        val front = front(i)
        if (open || front >= DOWN) return null
        val (x1, y1) = track(behind(front))
        val (x2, y2) = track(front)
        return BoardAt((x1 + x2) / 2, (y1 + y2) / 2, Math.toDegrees(atan2(y2 - y1, x2 - x1)))
    }

    /** Whether nothing is over somebody who stands [x] metres from the middle and is [wide] to each side. */
    fun clears(x: Double, wide: Double) = open || behind(front(0)) >= minOf(abs(x) + wide, HALF_LID)
}
