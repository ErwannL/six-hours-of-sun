package sixhours

import kotlin.math.abs
import kotlin.math.hypot

// The sun under the hand has to be as smooth as the hand. So while it moves, only what the eye follows is told to the
// headset in every frame: the sun and its shadows. The rest takes turns, and comes to rest exactly where it belongs.

/** What takes turns while the sun moves comes by so many times less often: twenty times a second instead of sixty. */
const val THIRDS = 3

/**
 * Things whose change makes the picture wait. Whoever has changed [ask]s, and in each frame at most one of them gets its
 * turn. Nobody waits longer than all the others together, and what was asked for last is always shown in the end.
 */
class InTurn(private val count: Int) {
    private val waits = BooleanArray(count)
    private var last = count - 1

    fun ask(which: Int) {
        waits[which] = true
    }

    /** Whose turn it is in this frame, or null if nothing has changed. */
    fun next(): Int? {
        for (step in 1..count) {
            val which = (last + step) % count
            if (!waits[which]) continue
            waits[which] = false
            last = which
            return which
        }
        return null
    }
}

/** A number that is read, like the hour: drawn again at most every so many seconds while it changes, and right at the end. */
class ToRead(private val every: Double) {
    private var since = every

    /** What to write by now, [seconds] after the last frame, if that is no longer what is [written]. */
    fun tick(value: Double, written: Double, seconds: Double): Double? {
        since += seconds
        if (value == written || since < every - 1e-9) return null
        since = 0.0
        return value
    }
}

/** Whether an ear could tell the volume [now] from the one that was [told]. Each time it is told costs a moment. The end of the way always counts. */
fun isHeard(told: Float, now: Float, goal: Float) = now != told && (now == goal || abs(now - told) > maxOf(0.003f, told * 0.04f))

/**
 * A moment in which a picture may stand still for a sixth of a second, and nobody notices: the player does nothing and
 * hardly moves their head. It never comes for some, so after [LONGEST] seconds any moment without a hand in the garden will do.
 */
class QuietMoment {
    private var still = 0.0
    private var waited = 0.0
    private var last: Head? = null

    /** True if that is now, and then it looks for the next one. The player is [idle] if they hold nothing and nothing goes on by itself. */
    fun tick(head: Head?, idle: Boolean, seconds: Double): Boolean {
        val before = last
        last = head
        waited += seconds
        val moves = head != null && before != null && seconds > 0 && moved(before, head) / seconds > CALM
        still = if (idle && !moves) still + seconds else 0.0
        if (still < STILL && !(idle && waited > LONGEST)) return false
        still = 0.0
        waited = 0.0
        return true
    }

    /** In degrees, a metre being worth as much as half a turn of the head. */
    private fun moved(a: Head, b: Head) =
        hypot(hypot(((b.turn - a.turn) % 360 + 540) % 360 - 180, b.up - a.up), hypot(b.at.x - a.at.x, hypot(b.at.y - a.at.y, b.at.z - a.at.z)) * 180)

    private companion object {
        /** In degrees a second. A head that is held still sways by two or three. */
        const val CALM = 8.0
        const val STILL = 0.7
    }
}

/** The longest that something waits for a [QuietMoment], in seconds. */
const val LONGEST = 3.0

/** The land waits no longer than this for the garden to grow, in seconds. What is there by then may still be met by the headset for a moment: see [landHoldsUp]. */
const val LAND_WAITS = 2.0
const val MEETS = 0.6

/** Whether the small garden still waits, [seconds] after it stands: for its land, or for the headset to have [met] a land that has [landed]. */
fun landHoldsUp(landed: Boolean, met: Boolean, seconds: Double) = !met && seconds < if (landed) LAND_WAITS + MEETS else LAND_WAITS

/** Frames that were counted: how many a second, the longest one, and how many were seen to be late, longer than two of a slow screen. */
class FrameCount {
    var frames = 0
        private set
    var seconds = 0.0
        private set
    var longest = 0.0
        private set
    var late = 0
        private set
    private var calls = 0L

    val rate
        get() = if (seconds > 0) frames / seconds else 0.0

    /** How many times something was told to the headset in each of them. */
    val callsEach
        get() = if (frames > 0) calls.toDouble() / frames else 0.0

    fun add(took: Double, calls: Int) {
        frames++
        seconds += took
        longest = maxOf(longest, took)
        if (took > LATE) late++
        this.calls += calls
    }

    private companion object {
        const val LATE = 0.035
    }
}

/** Counts the frames of a sun that is pulled apart from those before it, to hold the one against the other. */
class PullCount {
    private var rest = FrameCount()
    private var pull = FrameCount()
    private var since = 0.0

    /** One more frame. When a pull is over that was long enough to say something: what was counted before it and in it. */
    fun frame(took: Double, pulled: Boolean, calls: Int): Pair<FrameCount, FrameCount>? {
        if (pulled) {
            pull.add(took, calls)
            since = 0.0
            return null
        }
        val done = if (pull.seconds >= TELLS) rest to pull else null
        if (pull.frames > 0) {
            rest = FrameCount()
            pull = FrameCount()
        }
        // What the pull has left behind belongs to neither.
        since += took
        if (since > SETTLES) rest.add(took, calls)
        return done
    }

    private companion object {
        const val TELLS = 0.7
        const val SETTLES = 1.0
    }
}
