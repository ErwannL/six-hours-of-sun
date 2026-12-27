package sixhours

import kotlin.math.abs
import kotlin.math.hypot

/** The garden after whose answer the father has taken his chair out to the ferns. */
val CHAIR_GARDEN = LETTERS.first { "chair out to the ferns" in it.answer }.garden

/** Between the chair and the bed, and between the chair and anything else, in metres from its middle. */
private val KNEES = listOf(0.62, 0.85, 1.1)
private const val AROUND_CHAIR = 0.4

/** How high somebody sees most of it. */
private const val SEAT = 0.5

/** Where the chair stands, and by how many degrees it is turned from south: to its ferns, but not quite. */
data class ChairAt(val x: Double, val z: Double, val turn: Double)

/**
 * A place for the chair beside the ferns, where whoever looks from [eye] sees it, best on their side of the bed. It is only
 * there to be seen: the rules know nothing of it. None if there is no room.
 */
fun Garden.chairByFerns(eye: Vec): ChairAt? {
    val ferns = beds.firstOrNull { it.crop == Crop.FERN } ?: return null
    val along = listOf(-1.0, -0.5, 0.0, 0.5, 1.0)
    val places =
        KNEES.flatMap { out ->
            listOf(-1, 1).flatMap { side ->
                along.map { ferns.x + it * ferns.halfX to ferns.z + side * (ferns.halfZ + out) } + along.map { ferns.x + side * (ferns.halfX + out) to ferns.z + it * ferns.halfZ }
            }
        }
    return places
        .filter { (x, z) -> maxOf(abs(x), abs(z)) <= PLOT / 2 - AROUND_CHAIR && things.all { it.distance(x, z) >= AROUND_CHAIR } }
        .filter { (x, z) -> hypot(eye.x - x, eye.z - z) > 1.2 }
        .minByOrNull { (x, z) ->
            val at = Vec(x, SEAT, z)
            hypot(eye.x - x, eye.z - z) + if (isLit(at, (eye - at).unit())) 0.0 else 100.0
        }
        ?.let { (x, z) -> ChairAt(x, z, facing(ferns.x - x, ferns.z - z) + 24) }
}
