package sixhours

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.tan

/** How far above and below the middle of the view something has to be seen, in degrees. The emulator shows 39. */
const val IN_VIEW_UP = 22.0

/** Between the plants of a bed in hand and the sign above them, in metres. */
private const val OVER_PLANTS = 0.06

/** Between a bed and the sign beside it, in radians. */
private const val BESIDE = 0.03

/** How far before a bed in hand its sign hangs, and how near to the eyes at most, in metres. */
private const val BEFORE_BED = 0.15
private const val NEAREST = 1.2

/** Where a head sees something: radians to the right of straight ahead, and up from the horizon. */
data class Look(val side: Double, val up: Double)

private val Head.ahead
    get() = toStage(Vec(0.0, 0.0, -1.0))

private val Head.right
    get() = toStage(Vec(1.0, 0.0, 0.0))

fun Head.lookAt(place: Vec): Look {
    val way = place - at
    return Look(atan2(way dot right, way.copy(y = 0.0) dot ahead), atan2(way.y, hypot(way.x, way.z)))
}

/** The place that is seen at [look], [far] metres away over the floor. */
fun Head.placeAt(look: Look, far: Double) = at + right * (sin(look.side) * far) + ahead * (cos(look.side) * far) + Vec(0.0, tan(look.up) * far, 0.0)

/** The nearest look at which a plate is seen whole that is [halfWide] and [halfHigh] radians large, wherever this head looks. */
fun Head.keepInView(look: Look, halfWide: Double, halfHigh: Double): Look {
    val aside = Math.toRadians(IN_VIEW) - halfWide
    val high = Math.toRadians(IN_VIEW_UP) - halfHigh
    val middle = Math.toRadians(up.coerceIn(-45.0, 45.0))
    return Look(look.side.coerceIn(-aside, aside), look.up.coerceIn(middle - high, middle + high))
}

/** How much larger than from afar a sign is seen, [far] metres away: it never gets smaller than it is there. */
private fun nearSign(far: Double) = max(1.0, 1.45 / far)

/**
 * Where the sign of a [bed] in hand hangs, around the player's feet, so that this head always sees all of it: over the
 * plants, or beside them, towards the middle of the view, where it would cover them. With the bed out of sight it stays
 * at that side of the view.
 */
fun Spot.signInHand(bed: Thing, head: Head): Vec {
    val foot = around(Vec(bed.x, 0.0, bed.z))
    val tall = bed.crop?.tall ?: 0.3
    val far = hypot(foot.x - head.at.x, foot.z - head.at.z).coerceAtLeast(0.6)
    val middle = head.lookAt(foot).side
    val round = hypot(bed.halfX, bed.halfZ)
    // Before the bed, not over it: a wall right behind it would cut the sign.
    val near = (far - round - BEFORE_BED).coerceIn(minOf(far, NEAREST), far)
    val wide = SIGN_HALF_WIDE * nearSign(near)
    val high = SIGN_HALF_HIGH * nearSign(near)
    val halfBed = atan2(round, far)
    val top = max(atan2(tall - head.at.y, far + round), atan2(tall - head.at.y, max(far - round, 0.3)))
    val bottom = atan2(-head.at.y, max(far - round, 0.3))
    fun covers(look: Look) = abs(look.side - middle) < halfBed + wide && look.up - high < top && look.up + high > bottom
    val above = head.keepInView(Look(middle, atan2(tall + OVER_PLANTS - head.at.y, far) + high), wide, high)
    if (!covers(above)) return head.placeAt(above, near)
    val inwards = if (middle > 0) -1 else 1
    val beside = head.keepInView(Look(middle + inwards * (halfBed + wide + BESIDE), top - high), wide, high)
    return head.placeAt(if (covers(beside)) above else beside, near)
}

/**
 * Whether a page like the one with the hour hides a bed from the player, who is at [here] with their eyes [eyesHigh]
 * metres up in the garden. [toPage] leads from their eyes to its middle, as they see it from there. The bed [but] does
 * not count: they sit in it.
 */
fun Garden.pageHidesBed(here: Spot, eyesHigh: Double, toPage: Vec, but: String? = null): Boolean {
    val page = pagePatch(toPage)
    return beds.any { bed ->
        if (bed.id == but) return@any false
        here.patchOf(bed, eyesHigh).meets(page)
    }
}

/** The same for the sign of a bed: [toPage] and [toSign] lead from the player's eyes to the middle of each. */
fun pageHidesSign(toPage: Vec, toSign: Vec): Boolean {
    val page = pagePatch(toPage)
    val middle = (page.left + page.right) / 2
    val side = (atan2(toSign.x, -toSign.z) - middle).let { it - 2 * PI * Math.round(it / (2 * PI)) } + middle
    val up = atan2(toSign.y, hypot(toSign.x, toSign.z))
    return page.overlaps(Patch(side - SIGN_HALF_WIDE, side + SIGN_HALF_WIDE, up - SIGN_HALF_HIGH, up + SIGN_HALF_HIGH))
}

/** Half the size of a small page that asks something, in metres, and how far from the eyes it hangs. */
const val QUESTION_HALF_WIDE = 340 / DOTS_PER_METRE / 2
const val QUESTION_HALF_HIGH = 270 / DOTS_PER_METRE / 2
const val QUESTION_AWAY = 0.9

/** Where it hangs, in degrees: as near as there is room to straight ahead, and a little below the horizon, where eyes rest. */
private val ASKS_ASIDE = listOf(0, 8, 16, 24, 32, 40, 48).flatMap { listOf(it, -it) }.distinct()
private val ASKS_UP = listOf(-6.0, -2.0, 2.0)

/**
 * Where a page that asks something stands upright before these [eyes], on the stage: never over a bed, one of the [signs] or the
 * [strip] with the hour. [here] is where the player stands in the garden. Null if there is no such place with [room].
 */
fun Garden.askingPlace(here: Spot, eyes: Head, signs: Collection<Vec>, strip: Vec, room: (Vec) -> Boolean): Vec? {
    val beds = beds.map { here.patchOf(it) }
    val taken = beds + signs.map { it - eyes.at }.map { (x, y, z) ->
        val side = atan2(x, -z)
        val up = atan2(y, hypot(x, z))
        Patch(side - SIGN_HALF_WIDE, side + SIGN_HALF_WIDE, up - SIGN_HALF_HIGH, up + SIGN_HALF_HIGH)
    } + pagePatch(strip - eyes.at)
    for (side in ASKS_ASIDE) for (up in ASKS_UP) {
        val at = eyes.placeAt(Look(Math.toRadians(side.toDouble()), Math.toRadians(up)), QUESTION_AWAY)
        val page = pagePatch(at - eyes.at, QUESTION_HALF_WIDE, QUESTION_HALF_HIGH)
        if (room(at) && taken.none { it.meets(page) }) return at
    }
    return null
}

/** What a page takes up for eyes that it is turned to. [toPage] leads from them to its middle. */
private fun pagePatch(toPage: Vec, halfWide: Double = CONTROL_HALF_WIDE, halfHigh: Double = CONTROL_HALF_HIGH): Patch {
    val side = atan2(toPage.x, -toPage.z)
    val up = atan2(toPage.y, hypot(toPage.x, toPage.z))
    val right = Vec(cos(side), 0.0, sin(side)) * halfWide
    val top = Vec(-sin(up) * sin(side), cos(up), sin(up) * cos(side)) * halfHigh
    val corners = listOf(-1.0, 1.0).flatMap { u -> listOf(-1.0, 1.0).map { v -> toPage + right * u + top * v } }
    // Measured from its middle, or one behind the player would go all the way round.
    val sides = corners.map { atan2(it.x, -it.z) - side }.map { it - 2 * PI * Math.round(it / (2 * PI)) + side }
    val ups = corners.map { atan2(it.y, hypot(it.x, it.z)) }
    return Patch(sides.min(), sides.max(), ups.min(), ups.max())
}
