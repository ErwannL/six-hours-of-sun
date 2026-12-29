package sixhours

import kotlin.math.abs
import kotlin.math.atan2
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
 * The size on the table of one metre of the garden, in metres: a 10 m plot is 78 cm wide. The tray is then 1.27 m from
 * corner to corner, and with the panel beside it that takes the whole width of [VOLUME].
 */
const val METRE_ON_TABLE = 0.0784

/** All that is made by hand for the table was drawn when a metre of garden was 5.6 cm. It is so many times larger now. */
const val LARGER = METRE_ON_TABLE / 0.056

/**
 * The size of the volume on the player's table, in metres. Whatever sticks out of it is cut off. The system takes
 * no more than 2.16 m each way (5400 dots, in the log of the emulator). The manifest must say the same.
 */
val VOLUME = Vec(2.0, 1.26, 1.26)

/** How far the garden is tipped towards the player, in degrees. */
const val TIPPED = 32.0

/** Where the middle of the plot stands in the volume: as far left as the corners of the tray and the sun allow. */
val EASEL_AT = Vec(-0.355, -0.196, -0.056)

/** From the middle of the plot to the outside of the box, and how far down that goes, in garden metres. */
const val TRAY = 5.73
const val TRAY_DEEP = 1.36

/** Its outline, out and down from the lawn: it is narrow at its foot, or its far corner sticks out of the volume. */
internal val TRAY_OUTLINE = listOf(TRAY to 0.0, TRAY to -0.3, 5.6 to -1.135, 5.57 to -1.17, 5.5 to -TRAY_DEEP)

/** How far from the middle of the plot the little sun travels, in metres. */
const val SUN_PATH = 0.38 * LARGER

/** The size of the little sun, and of the light around it where nothing is in the way. */
const val SUN_RADIUS = 0.032 * LARGER
const val GLOW_RADIUS = 0.115 * LARGER

/**
 * Where the panel stands in the volume, how it is turned to the player, and how many times larger it is than its dots
 * make it. Its words are read from about 1.6 m.
 */
val PANEL_AT = Vec(0.64, -0.028, 0.14)
const val PANEL_PITCH = -8.0
const val PANEL_YAW = -22.0
const val PANEL_LARGER = 1.45

/** How many dots a panel has to the metre, measured in the emulator: 3750 pixels, two to a dot, were 1.5 m. */
const val DOTS_PER_METRE = 1250.0

/**
 * Where the player's eye is when the garden opens, in metres from the middle of the plot: in front, a
 * little above and to the right. The system puts the middle of the volume before the player. Players sit nearer
 * or further; these two were measured from there on screenshots from the emulator, and [EYE] is halfway.
 */
val EYES = listOf(Vec(-0.032, 0.01, 1.26), Vec(0.008, 0.02, 1.82)).map { it - EASEL_AT }
val EYE = (EYES[0] + EYES[1]) * 0.5

/** How far [at], a place in the volume, is from its nearest side. */
fun roomAround(at: Vec) = minOf(VOLUME.x / 2 - abs(at.x), VOLUME.y / 2 - abs(at.y), VOLUME.z / 2 - abs(at.z))

/** How wide the light around the sun may be when it stands at [direction]: it fades out before the volume ends. */
fun glowRadius(direction: Vec, stand: Stand) =
    minOf(GLOW_RADIUS, roomAround(EASEL_AT + stand.toRoom(direction * SUN_PATH)) - 0.002)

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

/** The share of the lawn that the player sees, and the shadows on it with it. */
fun Garden.lawnSeen(stand: Stand): Double {
    val eye = stand.toGarden(EYE) * (1 / METRE_ON_TABLE)
    val spots = (0 until 100).map { pointAt(it % 10, it / 10, 10) }
    return spots.count { isLit(it, (eye - it).unit()) } / spots.size.toDouble()
}

/**
 * How well the front of a house shows: 1 up to 35 degrees from square on, 0 from its bare end. Houses have
 * a door, shutters and flowers on both long walls.
 */
fun frontSeen(stand: Stand): Double {
    val aside = Math.toDegrees(atan2(abs(stand.sight.x), abs(stand.sight.z)))
    return ((90 - aside) / 55).coerceIn(0.0, 1.0)
}

/**
 * The turn for the first look: every bed in view, the front of the house rather than its end, much of the
 * lawn where the shadows fall, and the sun's path open enough to drag along. Corners first: a garden seen
 * square on looks flat.
 */
fun Garden.bestTurn(tip: Double, latitude: Double): Double {
    val house = things.any { it.kind == Kind.HOUSE }
    return listOf(165, 195, 15, 345, 150, 210, 30, 330, 135, 225, 45, 315, 120, 240, 60, 300, 105, 255, 75, 285, 180, 0, 90, 270)
        .map { it.toDouble() }
        .maxBy { turn ->
            val stand = Stand(tip, turn)
            val shares = beds.map { seen(it, stand) }
            // To the nearest tenth: less than that makes no difference to the hand.
            val open = round(minOf(openness(latitude, stand), 0.5) * 10)
            // A garden of one's own may have no beds at all.
            val worst = shares.minOrNull() ?: 1.0
            // A path that is a line, or a bed out of sight, cannot be played, however pretty the rest.
            val playable = openness(latitude, stand) > 0.33 && worst >= 0.75
            (if (playable) 200 else 0) + (if (signsRead(stand)) 60 else 0) + worst * 100 + shares.sum() + open * 6 +
                (if (house) 65 * frontSeen(stand) else 0.0) + 40 * lawnSeen(stand)
        }
}
