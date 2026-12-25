package sixhours

import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.round

/** Who stands between [from] and the sun of [light], if anybody does. */
private fun Garden.thiefAt(from: Vec, light: Vec): String? =
    things.mapNotNull { thing -> thing.crossed(from, light)?.let { thing.id to it.start } }.minByOrNull { it.second }?.first

/** Whether the player at [spot] has a shadow on the face while the sun stands at [light]. */
fun Garden.shadesPlayer(spot: Spot, light: Vec) = thiefAt(Vec(spot.x, EYE_HEIGHT, spot.z), light) != null

/** Whether more than half of [bed] is in the shade, which is how [Thieves] counts too. */
fun Garden.shadesBed(bed: Thing, light: Vec) = bed.bedPoints().count { thiefAt(it, light) != null } * 2 > BED_POINTS

/** What somebody feels when the light changes. */
enum class Felt {
    COOL,
    WARM,
}

/** Lets something happen, but never sooner than [gap] milliseconds after the last time. */
class Pace(private val gap: Long) {
    private var last: Long? = null

    fun ready(now: Long): Boolean {
        if (last?.let { now - it < gap } == true) return false
        last = now
        return true
    }
}

/** How long a breath of air or a warm note has to itself, in milliseconds: longer than either lasts. */
const val FELT_GAP = 2500L

/** Notices when a shadow comes over a place and when it goes. A place that was only just chosen has nothing to say yet. */
class LightWatch {
    private var place: Any? = null
    private var shaded = false
    private val paces = Felt.entries.associateWith { Pace(FELT_GAP) }

    /** [place] is null where nobody is asked about, and at night. */
    fun see(place: Any?, shaded: Boolean, now: Long): Felt? {
        val changed = place != null && place == this.place && shaded != this.shaded
        this.place = place
        this.shaded = shaded
        if (!changed) return null
        return (if (shaded) Felt.COOL else Felt.WARM).takeIf { paces.getValue(it).ready(now) }
    }
}

/** How far the sun has to go from a full hour, in hours, before the same one counts again. */
private const val AWAY = 0.12

/** Notices when a hand takes the sun past a full hour. One that trembles on the hour passes it once. */
class FullHours {
    private var last: Int? = null

    fun passed(before: Double, now: Double): Boolean {
        if (last?.let { apart(now, it.toDouble()) > AWAY } == true) last = null
        if (floor(before) == floor(now)) return false
        // Under the midnight sun the clock goes round. A step over several hours counts as the last of them.
        val on = round(if (abs(now - before) > 12) 0.0 else if (now > before) floor(now) else floor(now) + 1).toInt() % 24
        if (on == last) return false
        last = on
        return true
    }

    private fun apart(a: Double, b: Double) = abs(a - b).let { minOf(it, 24 - it) }
}

/** Up to here everything in the garden is as loud as it was made, in metres. */
private const val NEAR = 3.0

/** What is left at the far end of the garden, so that nothing falls silent. */
private const val FAINTEST = 0.5

/** How loud something is that is [away] metres from the ear, from 0 to 1: half as loud at twice the distance, as in the open. */
fun nearness(away: Double) = (NEAR / maxOf(away, NEAR)).coerceAtLeast(FAINTEST)

/** The way from one's feet to where the sun stands, level with the ground: a shadow and its cool air come from there. */
fun sideOf(light: Vec): Vec {
    val flat = hypot(light.x, light.z)
    return if (flat < 1e-6) Vec(0.0, 0.0, 0.0) else Vec(light.x / flat, 0.0, light.z / flat)
}
