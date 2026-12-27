package sixhours

import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.round

/** How the garden stands on the stage: its middle at [at], [scale] times its true size, turned and tipped, and then [faced] to a player who has turned. */
data class Pose(val at: Vec, val scale: Double, val turn: Double, val tip: Double, val faced: Double = 0.0)

/** Where the model on the table is, around the feet of a player who looks at it. */
private val ON_THE_TABLE = Vec(0.0, EYE_HEIGHT, 0.0) - EYE

/** Lower and nearer, so that the garden is seen from above although it stands upright by now. */
private val UPRIGHT = Vec(-0.12, 1.0, -1.35)

/** How far the eyes stay away from anything solid on their way, in garden metres. */
private const val CLEARANCE = 0.3

/**
 * How the model on the table becomes the garden around the player, and back.
 *
 * First it is [straighten]ed: still small, it lets go of the tip and the turn it had on the table. Then it
 * grows, and never turns while it does. Seen from the garden, the player comes down to it from afar and high
 * up, over the roofs if they are in the way, and ends exactly at the standing [spot].
 */
class Growing(private val garden: Garden, private val spot: Spot, private val tableTurn: Double) {
    private val turnThere = tableTurn + (spot.turn - tableTurn).let { it - 360 * round(it / 360) }
    private val middle = spot.around(Vec(0.0, 0.0, 0.0))

    /** Where the player's eyes are when growing starts, in garden metres around the standing spot. */
    private val start = (EYES_AT - UPRIGHT) * (1 / METRE_ON_TABLE) + middle

    /** As low as the garden allows: the eyes come down no further than they must. */
    private val lift = LIFTS.minBy { timeInside(it) * 1000 + it }

    /** The part of the way from the table, 0, to upright, 1. */
    fun straighten(part: Double): Pose {
        val done = softly(part)
        return Pose(
            ON_THE_TABLE + (UPRIGHT - ON_THE_TABLE) * done,
            METRE_ON_TABLE,
            tableTurn + (turnThere - tableTurn) * done,
            TIPPED * (1 - done),
        )
    }

    /** The part of the way from upright and small, 0, to true size, 1. */
    fun grow(part: Double): Pose {
        val scale = scaleAt(part)
        // The eyes stay where they are, so the garden has to go where it brings them.
        return Pose(EYES_AT - (eyes(part, lift) - middle) * scale, scale, turnThere, 0.0)
    }

    /** Where the player's eyes are in the garden, in its own metres. */
    fun eyesInGarden(part: Double) = inGarden(eyes(part, lift))

    /** The part of the growing that the eyes spend inside something, or too near to it. */
    val inside
        get() = timeInside(lift)

    private fun inGarden(aroundSpot: Vec) = spot.toGarden(aroundSpot) + Vec(spot.x, 0.0, spot.z)

    private fun eyes(part: Double, lift: Double): Vec {
        // The way that is left goes down with the scale, as if the garden grew about one still point.
        val left = (1 / scaleAt(part) - 1) / (1 / METRE_ON_TABLE - 1)
        val over = lift * softly(part / 0.4) * (1 - softly((part - DOWN_FROM) / (1 - DOWN_FROM)))
        return EYES_AT + (start - EYES_AT) * left + Vec(0.0, over, 0.0)
    }

    private fun timeInside(lift: Double) =
        (0..STEPS).count { i -> inGarden(eyes(i / STEPS.toDouble(), lift)).let { eye -> garden.things.any { it.holds(eye) } } } / (STEPS + 1.0)

    private companion object {
        val EYES_AT = Vec(0.0, EYE_HEIGHT, 0.0)
        const val STEPS = 140
        const val DOWN_FROM = 0.5

        /** What lifts the eyes over a roof, in metres. */
        val LIFTS = (0..12).map { it * 0.5 }
    }
}

/** Where the player's head is on the stage, by how many degrees it is turned to the left of the first look, and how far it looks [up]. */
data class Head(val at: Vec, val turn: Double, val up: Double = 0.0) {
    /** Whether a head can be there: a place that nobody has filled in yet is on the floor. */
    fun isTrue() = listOf(at.x, at.z, turn).all { it.isFinite() } && at.y in 0.5..2.3 && hypot(at.x, at.z) < 2 * WALK_AWAY

    /** A movement as this head sees it, -z being straight ahead, as the stage has it. */
    fun toStage(seen: Vec): Vec {
        val a = Math.toRadians(turn)
        return Vec(seen.x * cos(a) + seen.z * sin(a), seen.y, seen.z * cos(a) - seen.x * sin(a))
    }
}

/**
 * How far the player has walked and turned inside. The next table opens before them as the first one did, so the garden
 * that gets small goes along: as far as it has to from the [first] place of the head to the [last].
 */
class Walked(private val first: Head, private val last: Head) {
    /** The same [pose] for a player who has walked. [part] goes from 0, as if they had not, to 1, all the way. */
    fun along(pose: Pose, part: Double): Pose {
        val done = softly(part)
        val turned = (last.turn - first.turn).let { it - 360 * round(it / 360) } * done
        val from = Vec(first.at.x, 0.0, first.at.z)
        // Never up or down: whoever stoops to a bed does not want the table on the floor.
        val to = from + Vec(last.at.x - first.at.x, 0.0, last.at.z - first.at.z) * done
        return pose.copy(at = to + Stand(0.0, turned).toRoom(pose.at - from), faced = turned)
    }

    companion object {
        /** None if one of the two places cannot be true. Then the garden goes back to where the first table was. */
        fun between(first: Head?, last: Head?) =
            if (first != null && last != null && first.isTrue() && last.isTrue()) Walked(first, last) else null
    }
}

/** From [METRE_ON_TABLE] to 1, by the same part of itself in the same time, with soft ends. */
fun scaleAt(part: Double) = METRE_ON_TABLE.pow(1 - softly(part))

/** What the garden that rises from the table measures at first, and at last on the way back, as a part of its size there. */
const val SEED = 0.12

/** The size of a garden that grows from a seed, for the [part] of the way from 0 to 1. */
fun fromSeed(part: Double) = SEED + (1 - SEED) * softly(part)

/** The same back to the seed, for a garden that is as large as [from]. */
fun toSeed(from: Double, part: Double) = from + (SEED - from) * softly(part)

/** The least that is left of a small garden that waits for the table, and after how many seconds half the way is done. */
private const val WAITS_AT = 0.6
private const val HALF_WAY = 1.2

/** The size of such a garden after so many [seconds]: it sets out softly, never stands still, and is never gone. */
fun sizeAfterWaiting(seconds: Double) = (seconds.coerceAtLeast(0.0) / HALF_WAY).let { it * it }.let { 1 - (1 - WAITS_AT) * it / (1 + it) }

/** Soft at both ends. */
fun softly(part: Double) = part.coerceIn(0.0, 1.0).let { it * it * (3 - 2 * it) }

/** Whether [eye] is inside this, or so near that it would be cut open. */
private fun Thing.holds(eye: Vec): Boolean {
    if (kind == Kind.TREE && hypot(hypot(eye.x - x, eye.z - z), eye.y - Thing.CROWN_HEIGHT) < Thing.CROWN + CLEARANCE) return true
    // Roofs and chimneys are a little higher than the walls that the rules know.
    val top = if (kind == Kind.TREE) Thing.CROWN_HEIGHT else max(kind.height, 0.4) + if (kind == Kind.HOUSE) 0.4 else 0.0
    return eye.y < top + CLEARANCE && distance(eye.x, eye.z) < CLEARANCE
}
