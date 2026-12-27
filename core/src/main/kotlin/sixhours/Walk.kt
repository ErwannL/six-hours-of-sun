package sixhours

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.hypot

/** The room a head needs to what is as high as a wall, in metres. The eyes can be [HEAD_AHEAD] before what the system calls the head. */
const val HEAD_ROOM = 0.35

/** Over what is low one can lean, by this much from its edge, but nobody walks through the middle of a bed. */
private const val LEANING = 0.2

/** What is lower than this one can lean over. */
private const val CHEST = 1.3

/** Nobody walks away from the garden further than this from its middle, in metres. */
const val WALK_AWAY = 9.0

/** Between these heights over the ground a person has their eyes, from lying down to standing on tiptoe, in metres. */
val EYES_BETWEEN = 0.3..2.0

/**
 * In an emulator a mouse moves the head, and whoever looks down and walks would sink into the grass, or rise over the
 * roof when they look up. There is nobody who could really crouch, so the eyes stay at the height of somebody who stands.
 */
val EYES_OF_A_MOUSE = 1.6..1.7

/** A person moves at most this far between two looks. More is a new place, not a way there. */
private const val JUMP = 2.0

/** The way is tried in steps as long as this: thinner than any wall with the room a head needs. */
private const val STEP = 0.1

/**
 * What the game moves is seen this much later than the head moves, in seconds. Whoever runs at a wall is stopped so
 * much earlier, or they would look into it for a moment. A person's head is never faster than [FAST], in metres a second.
 */
private const val SEEN_LATER = 0.12
private const val FAST = 3.0

/** The head is not told of as often as it is asked for, nor evenly. Its speed is taken over about so many seconds. */
private const val STEADY = 0.1

/** A block on the ground that nobody can walk through. */
data class Solid(val x: Double, val z: Double, val halfX: Double, val halfZ: Double) {
    /** The nearest place outside, for a head at ([atX], [atZ]) in it. Null if it is outside already. */
    fun out(atX: Double, atZ: Double): Pair<Double, Double>? {
        val overX = halfX - abs(atX - x)
        val overZ = halfZ - abs(atZ - z)
        if (overX <= 1e-9 || overZ <= 1e-9) return null
        return if (overX < overZ) x + (if (atX < x) -halfX else halfX) to atZ else atX to z + (if (atZ < z) -halfZ else halfZ)
    }
}

/**
 * Where nobody can walk: everything in the garden but the things with the ids [but], which are in the hand or have the
 * player in their place, and the [props] around it. [larger] is how many times larger the garden is than it should be: then a head needs so much less room in it.
 */
fun Garden.solids(props: List<PropAt> = emptyList(), but: Set<String?> = emptySet(), larger: Double = 1.0): List<Solid> {
    fun solid(x: Double, z: Double, halfX: Double, halfZ: Double, height: Double): Solid? {
        val room = (if (height * larger < CHEST) -LEANING else HEAD_ROOM) / larger
        return Solid(x, z, halfX + room, halfZ + room).takeIf { it.halfX > 0 && it.halfZ > 0 }
    }
    return things.filter { it.id !in but }.mapNotNull {
        val trunk = it.kind == Kind.TREE
        val height = if (it.kind == Kind.BED) 0.5 else it.kind.height
        solid(it.x, it.z, if (trunk) Thing.TRUNK else it.halfX, if (trunk) Thing.TRUNK else it.halfZ, height)
    } + props.filter { it.prop != Prop.STEPPING_STONES && it.prop != Prop.PERGOLA }.mapNotNull { solid(it.x, it.z, it.halfX, it.halfZ, it.prop.height) }
}

/** Walks through the garden as a person does: along the walls, and not through them. */
class Walk(private val limit: Double = WALK_AWAY) {
    /** Where the player was at the last look, on the ground of the garden. */
    var at: Vec? = null
        private set

    /** How fast the player goes, in metres a second, without the unevenness of the single looks. */
    private var speedX = 0.0
    private var speedZ = 0.0

    /** The player is somewhere else now, for another reason than their own feet. */
    fun forget() {
        at = null
        speedX = 0.0
        speedZ = 0.0
    }

    /** Whether one of [solids] was put where the player stands. */
    fun standsIn(solids: List<Solid>) = at?.let { here -> solids.any { it.out(here.x, here.z) != null } } ?: false

    /**
     * How far somebody really gets who wants [to]. If something was put where they stand, it is not their step that
     * takes them out of it: they are led out by at most [lead] metres. [seconds] have passed since the last look.
     */
    fun follow(to: Vec, solids: List<Solid>, lead: Double, seconds: Double = 0.0): Vec {
        val from = at?.takeIf { hypot(to.x - it.x, to.z - it.z) < JUMP } ?: to
        var x = from.x
        var z = from.z
        val stuck = standsIn(solids)
        val steps = ceil(hypot(to.x - x, to.z - z) / STEP).toInt().coerceAtLeast(1)
        val byX = (to.x - x) / steps
        val byZ = (to.z - z) / steps
        repeat(steps) {
            val (nextX, nextZ) = free(x + byX, z + byZ, solids) ?: return@repeat
            // Out of what stands on them they come slowly, but wherever they like.
            if (stuck) {
                val far = hypot(nextX - x - byX, nextZ - z - byZ)
                val part = if (far < 1e-9) 0.0 else (lead / steps / far).coerceAtMost(1.0)
                x += byX + (nextX - x - byX) * part
                z += byZ + (nextZ - z - byZ) * part
            } else {
                x = nextX
                z = nextZ
            }
        }
        if (!stuck && seconds > 0) {
            val part = 1 - exp(-seconds / STEADY)
            speedX += ((to.x - from.x) / seconds - speedX) * part
            speedZ += ((to.z - from.z) / seconds - speedZ) * part
            val ahead = SEEN_LATER * minOf(1.0, FAST / hypot(speedX, speedZ).coerceAtLeast(1e-9))
            val soonX = x + speedX * ahead
            val soonZ = z + speedZ * ahead
            free(soonX, soonZ, solids)?.let { (freeX, freeZ) ->
                val backX = x + freeX - soonX
                val backZ = z + freeZ - soonZ
                if (solids.none { it.out(backX, backZ) != null }) {
                    x = backX
                    z = backZ
                }
            }
        }
        val far = hypot(x, z)
        if (far > limit) {
            x *= limit / far
            z *= limit / far
        }
        return Vec(x, 0.0, z).also { at = it }
    }

    /** The nearest place that is free, or none, as in a corner that is too narrow. */
    private fun free(x: Double, z: Double, solids: List<Solid>): Pair<Double, Double>? {
        var at = x to z
        repeat(4) {
            at = solids.firstNotNullOfOrNull { it.out(at.first, at.second) } ?: return at
        }
        return at.takeIf { solids.none { it.out(at.first, at.second) != null } }
    }
}

/** How far the garden goes up or down with a player whose [eyes] would be where no person on this ground has them. */
fun liftFor(eyes: Double, between: ClosedFloatingPointRange<Double> = EYES_BETWEEN) = eyes - eyes.coerceIn(between)
