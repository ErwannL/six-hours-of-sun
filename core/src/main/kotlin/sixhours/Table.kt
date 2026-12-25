package sixhours

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.round
import kotlin.math.sin

/**
 * How the garden stands in front of the player: turned by [turn] degrees about its own vertical, then
 * tipped towards the player by [tip] degrees.
 */
data class Stand(val tip: Double, val turn: Double) {
    private val sinTip = sin(Math.toRadians(tip))
    private val cosTip = cos(Math.toRadians(tip))
    private val sinTurn = sin(Math.toRadians(turn))
    private val cosTurn = cos(Math.toRadians(turn))

    /** A direction in the garden, as the player sees it. */
    fun toRoom(v: Vec): Vec {
        val x = v.x * cosTurn + v.z * sinTurn
        val z = -v.x * sinTurn + v.z * cosTurn
        return Vec(x, v.y * cosTip - z * sinTip, v.y * sinTip + z * cosTip)
    }

    /** A movement of the player's hand, as seen from the garden. */
    fun toGarden(v: Vec): Vec {
        val y = v.y * cosTip + v.z * sinTip
        val z = -v.y * sinTip + v.z * cosTip
        return Vec(v.x * cosTurn - z * sinTurn, y, v.x * sinTurn + z * cosTurn)
    }

    /** The player's eye, in metres from the middle of the plot, as seen from the garden. */
    val eye = toGarden(EYE)

    /** The direction of the player's eye, as seen from the garden. */
    val sight = eye.unit()

    /**
     * The movement along the ground that keeps a thing under the hand that points at it from afar.
     * Up in the room is then away from the player, by as much as it looks.
     */
    fun followPointer(v: Vec): Vec {
        val moved = toGarden(v)
        return moved - sight * (moved.y / sight.y)
    }
}

/**
 * Where the player's eye is when the garden opens, in metres from the middle of the plot: in front, a
 * little above and to the right. Players sit nearer or further; these two were measured on
 * screenshots from the emulator, and [EYE] is halfway.
 */
val EYES = listOf(Vec(0.30, 0.15, 1.32), Vec(0.34, 0.16, 1.88))
val EYE = (EYES[0] + EYES[1]) * 0.5

/** The size on the table of one metre of the garden, in metres. */
const val METRE_ON_TABLE = 0.056

/** The share of [bed] that the player sees past everything else, from the worse of [EYES]. */
fun Garden.seen(bed: Thing, stand: Stand): Double {
    val points =
        listOf(-0.9, -0.3, 0.3, 0.9).flatMap { u ->
            listOf(-0.8, 0.0, 0.8).map { v -> Vec(bed.x + u * bed.halfX, 0.3, bed.z + v * bed.halfZ) }
        }
    return EYES.minOf { place ->
        val eye = stand.toGarden(place) * (1 / METRE_ON_TABLE)
        points.count { isLit(it, (eye - it).unit()) } / points.size.toDouble()
    }
}

/**
 * How open the sun's path looks: 0 when it is seen edge on, as a line, and 1 from straight above it.
 * The path is a circle around the axis of the sky, which points north at the height of the latitude.
 */
fun openness(latitude: Double, stand: Stand): Double {
    val lat = Math.toRadians(latitude)
    return abs(Vec(0.0, sin(lat), -cos(lat)) dot stand.sight)
}

/**
 * The turn that hides the beds least and keeps the sun's path open enough to drag along. Corners
 * first: a garden seen square on looks flat.
 */
fun Garden.bestTurn(tip: Double, latitude: Double): Double =
    listOf(150, 210, 30, 330, 120, 240, 60, 300, 135, 225, 45, 315, 165, 195, 15, 345, 105, 255, 75, 285)
        .map { it.toDouble() }
        .maxBy { turn ->
            val stand = Stand(tip, turn)
            val shares = beds.map { seen(it, stand) }
            // To the nearest tenth: less than that makes no difference to the hand.
            val open = round(minOf(openness(latitude, stand), 0.5) * 10)
            // A garden of one's own may have no beds at all.
            (shares.minOrNull() ?: 0.0) * 100 + shares.sum() + open * 10
        }
