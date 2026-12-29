package sixhours

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt

// Where the headset sees the player's hands, the arms of their shadow leave its side and do what the real ones do. As the body
// they belong to, nobody ever sees them, and the rules know nothing of them: a hand over a bed takes no minute from it.

/** What a hand is told by: its wrist, then the root, the middle and the tip of the thumb and of the four fingers. */
const val HAND_POINTS = 16
private const val INDEX = 4
private const val LITTLE = 13

/** So many pieces make an arm: the upper arm, the forearm, the palm, and two for each finger. */
const val ARM_PIECES = 13

/** How long the arm takes from the side to the real hand, and back, in seconds. */
const val ARM_COMES = 0.35

/** A hand that is out of sight for less than that, in seconds, has not gone. */
const val HAND_BLINKS = 0.2

/** No hand is further from its shoulder, in metres. What tells of one there tells of something else. */
private const val LONGEST_ARM = 0.95

/** From the wrist to the root of a finger, in metres. */
private val PALMS = 0.03..0.16

/** The two halves of an arm, for a figure of its true size, in metres. */
private const val UPPER_ARM = 0.30
private const val FOREARM = 0.27

/** Half of how thick they are drawn, in metres. A shadow of the breadth of a finger is lost between the dots of the picture it is drawn in, so these are thick ones. */
private const val SLEEVE = 0.064
private const val WRIST = 0.043
private const val THUMB = 0.0165
private const val FINGER = 0.0135
private const val FLAT = 0.02

/** The shoulder and the hand of an arm that hangs, to the left of a figure that looks to +z: as models/player.py has them. */
private val SHOULDER = Vec(0.19, 1.395, -0.008)
private val HANGING = listOf(
    Vec(0.298, 0.850, 0.062),
    Vec(0.292, 0.825, 0.080), Vec(0.290, 0.785, 0.098), Vec(0.290, 0.750, 0.104),
    Vec(0.297, 0.775, 0.103), Vec(0.296, 0.740, 0.108), Vec(0.291, 0.722, 0.104),
    Vec(0.297, 0.770, 0.088), Vec(0.296, 0.735, 0.092), Vec(0.291, 0.717, 0.088),
    Vec(0.297, 0.772, 0.074), Vec(0.296, 0.738, 0.077), Vec(0.291, 0.720, 0.073),
    Vec(0.297, 0.778, 0.060), Vec(0.296, 0.746, 0.062), Vec(0.291, 0.728, 0.060),
)

/** Where an elbow goes when a hand comes near its shoulder: down, out and a little back. */
private val ELBOW = Vec(0.5, -1.0, -0.3)

/**
 * One piece of an arm in the garden: a round thing a metre long and a metre thick, with its middle [at] a place, [turned] so
 * (x, y, z, w) and made so large: [wide], [long], [deep].
 */
class ArmPiece(val at: Vec, val turned: DoubleArray, val wide: Double, val long: Double, val deep: Double)

/** One arm of the player's shadow, on the [left] or on the right. */
class OwnArm(left: Boolean) {
    private val side = if (left) 1.0 else -1.0

    /** The hand as the shadow has it now, how far it was from where it goes when that last changed, and how long ago. */
    private var now = listOf<Vec>()
    private var off = listOf<Vec>()
    private var since = ARM_COMES

    /** The hand as it was seen last, how long ago, and whether the arm goes to it. */
    private var last = listOf<Vec>()
    private var unseen = 0.0
    private var up = false

    /** The middle of the palm in the garden, as long as the hand is seen. */
    val palm: Vec? get() = if (up) middle(last) else null

    /** After so many [seconds] more. [seen] are the [HAND_POINTS] of the hand in the garden, or null. Null while the arm hangs at the side of the [figure]. */
    fun tick(figure: Figure?, seen: List<Vec>?, seconds: Double): List<ArmPiece>? {
        if (figure == null || figure.size <= 0) {
            up = false
            since = ARM_COMES
            return null
        }
        val shoulder = figure.place(SHOULDER)
        val here = seen?.takeIf { isHand(it, shoulder) }
        if (here != null) {
            if (up && unseen > 0) sets(now, here)
            last = here
            unseen = 0.0
        } else unseen += seconds
        val rises = here != null || up && unseen < HAND_BLINKS
        // Where nobody sees them the arms are those of the body, and cost nothing.
        if (!rises && !up && since >= ARM_COMES) return null
        val hangs = HANGING.map { figure.place(it) }
        if (rises != up) {
            // An arm that has gone back is where the body has it now, wherever that was when it did.
            val from = if (since >= ARM_COMES && rises) hangs else now
            up = rises
            sets(from, if (up) last else hangs)
        }
        since += seconds
        val left = 1 - softly((since / ARM_COMES).coerceAtMost(1.0))
        val to = if (up) last else hangs
        now = if (left <= 0) to else List(HAND_POINTS) { to[it] + off[it] * left }
        return pieces(figure, shoulder)
    }

    /** On the way [from] one place to another, without a jump. */
    private fun sets(from: List<Vec>, to: List<Vec>) {
        off = List(HAND_POINTS) { from[it] - to[it] }
        since = 0.0
    }

    private fun middle(hand: List<Vec>) = (hand[0] + hand[INDEX] + hand[LITTLE]) * (1 / 3.0)

    private fun isHand(hand: List<Vec>, shoulder: Vec): Boolean {
        if (hand.size != HAND_POINTS || hand.any { !it.x.isFinite() || !it.y.isFinite() || !it.z.isFinite() }) return false
        return apart(hand[0], shoulder) < LONGEST_ARM && apart(hand[0], hand[INDEX]) in PALMS && apart(hand[0], hand[LITTLE]) in PALMS
    }

    /** From the figure of true size into the garden. */
    private fun Figure.place(p: Vec): Vec = at + turned(Vec(p.x * side * wide / size, p.y * tall / size, p.z * wide / size))

    private fun Figure.turned(p: Vec): Vec {
        val s = sin(turn * PI / 180)
        val c = cos(turn * PI / 180)
        return Vec(p.x * c + p.z * s, p.y, p.z * c - p.x * s)
    }

    private fun pieces(figure: Figure, shoulder: Vec): List<ArmPiece> {
        val wrist = now[0]
        val out = figure.turned(Vec(ELBOW.x * side, ELBOW.y, ELBOW.z))
        val elbow = elbow(shoulder, wrist, out, figure.tall / figure.size)
        val across = now[INDEX] - now[LITTLE]
        val knuckles = (now[INDEX] + now[LITTLE]) * 0.5
        val palm = length(across) / 2 + FINGER
        val made = ArrayList<ArmPiece>(ARM_PIECES)
        fun piece(from: Vec, to: Vec, wide: Double, deep: Double = wide) {
            made += figure.piece(from, to, across, wide, deep)
        }
        piece(shoulder, elbow, SLEEVE)
        piece(elbow, wrist, WRIST)
        piece(knuckles, wrist, palm, FLAT)
        for (finger in 0 until 5) {
            val root = 1 + 3 * finger
            val thick = if (finger == 0) THUMB else FINGER
            piece(now[root], now[root + 1], thick)
            piece(now[root + 1], now[root + 2], thick)
        }
        return made
    }

    /** Between the two. Its breadth lies [across], as near as that can be. Smaller around the player's feet if the figure is. */
    private fun Figure.piece(from: Vec, to: Vec, across: Vec, wide: Double, deep: Double): ArmPiece {
        val way = to - from
        val long = length(way)
        val y = if (long < 1e-6) Vec(0.0, 1.0, 0.0) else way * (1 / long)
        val x = level(across, y)
        val middle = (from + to) * 0.5
        return ArmPiece(at + (middle - at) * size, turn(x, y, x.cross(y)), 2 * wide * size, (long + deep) * size, 2 * deep * size)
    }
}

/** Where the elbow is between [shoulder] and [wrist], on the side of [out]. An arm that is too short gets longer. */
internal fun elbow(shoulder: Vec, wrist: Vec, out: Vec, tall: Double = 1.0): Vec {
    val upper = UPPER_ARM * tall
    val fore = FOREARM * tall
    val way = wrist - shoulder
    val far = length(way)
    if (far >= upper + fore) return shoulder + way * (upper / (upper + fore))
    val along = way * (1 / far.coerceAtLeast(1e-6))
    // Folded together as far as it goes, the arm is still an arm.
    val on = ((upper * upper - fore * fore + far * far) / (2 * far.coerceAtLeast(1e-6))).coerceIn(-upper, upper)
    return shoulder + along * on + level(out, along) * sqrt((upper * upper - on * on).coerceAtLeast(0.0))
}

private fun length(v: Vec) = sqrt(v dot v)

private fun apart(a: Vec, b: Vec) = length(a - b)

/** The part of [v] that is square to [up], one metre long. Any such, if there is none. */
private fun level(v: Vec, up: Vec): Vec {
    val flat = v - up * (v dot up)
    val long = length(flat)
    if (long > 1e-4) return flat * (1 / long)
    val other = if (kotlin.math.abs(up.x) < 0.9) Vec(1.0, 0.0, 0.0) else Vec(0.0, 0.0, 1.0)
    return level(other, up)
}

/** The turn that takes the three ways of a room to [x], [y] and [z], as x, y, z, w. */
private fun turn(x: Vec, y: Vec, z: Vec): DoubleArray {
    val all = x.x + y.y + z.z
    return when {
        all > 0 -> (2 * sqrt(all + 1)).let { doubleArrayOf((y.z - z.y) / it, (z.x - x.z) / it, (x.y - y.x) / it, it / 4) }
        x.x > y.y && x.x > z.z -> (2 * sqrt(1 + x.x - y.y - z.z)).let { doubleArrayOf(it / 4, (y.x + x.y) / it, (z.x + x.z) / it, (y.z - z.y) / it) }
        y.y > z.z -> (2 * sqrt(1 + y.y - x.x - z.z)).let { doubleArrayOf((y.x + x.y) / it, it / 4, (z.y + y.z) / it, (z.x - x.z) / it) }
        else -> (2 * sqrt(1 + z.z - x.x - y.y)).let { doubleArrayOf((z.x + x.z) / it, (z.y + y.z) / it, it / 4, (x.y - y.x) / it) }
    }
}

/** How high the leaves of a bed are, more or less, in metres: that is where a shadow on it is seen. */
private const val LEAVES = 0.4

/** A hand is held up, and does not just hang there, if it is less than that below the eyes, in metres. */
private const val HELD_UP = 0.75

/** Further away nobody can tell any more whose shadow it is, in metres over the ground. */
private const val HAND_REACHES = 5.0

/** The bed on which a [palm] in the garden throws its shadow while the sun stands at [sun]. None if that place has no sun to take. */
fun Garden.bedUnderHand(palm: Vec, eyes: Vec, sun: Vec): Thing? {
    if (sun.y <= 0 || palm.y < eyes.y - HELD_UP || palm.y <= LEAVES) return null
    val at = palm - sun * ((palm.y - LEAVES) / sun.y)
    if (hypot(at.x - palm.x, at.z - palm.z) > HAND_REACHES) return null
    val bed = beds.firstOrNull { at.x in it.x - it.halfX..it.x + it.halfX && at.z in it.z - it.halfZ..it.z + it.halfZ } ?: return null
    return bed.takeIf { isLit(at, sun) }
}

/** How long a hand has to stay before the light of a bed, and how long to be gone, in seconds. */
const val HAND_TAKES = 1.0
private const val HAND_LEAVES = 0.4

/** Notices when a hand is held before the light of a bed, and does not just pass. */
class HandThief {
    private var over: String? = null
    private var seconds = 0.0

    /** The bed whose light the hand takes. */
    var bed: String? = null
        private set

    /** After so many [seconds] more, with the shadow of a hand on the bed [on]. True if [bed] has changed. */
    fun tick(on: String?, seconds: Double): Boolean {
        if (on == bed) {
            this.seconds = 0.0
            over = on
            return false
        }
        if (on != over) this.seconds = 0.0
        over = on
        this.seconds += seconds
        // From one bed to the next, or away: the first one is free again soon.
        if (this.seconds < if (bed == null) HAND_TAKES else HAND_LEAVES) return false
        this.seconds = 0.0
        bed = if (bed == null) on else null
        return true
    }
}
