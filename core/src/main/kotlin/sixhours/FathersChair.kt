package sixhours

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/** The garden after whose answer the father has taken his chair out to the ferns. */
val CHAIR_GARDEN = LETTERS.first { "chair out to the ferns" in it.answer }.garden

/** What she asks once that garden is solved, and what she writes when he has his shade. */
const val CHAIR_ASKS = 
    "He sits there from four now. The sun is in his eyes, and he says it is not. Please go in and move his chair. You have to sit in it to know."
const val CHAIR_THANKS = "He hung his hat on the chair and stayed until it was dark. He says nobody has moved it."

/** The hour she names. Half an hour later, trees far out in the land around Toulon come before the sun, which the rules do not know. */
const val CHAIR_HOUR = 16.0

/** The chair goes by this name where the things of a garden go by their ids. No thing is called that. */
const val CHAIR = "chair"

/** How high the eyes of somebody are who sits on it, in metres. */
const val EYES_IN_CHAIR = 1.2

/** From its middle to the edge of the plot, a bed, a trunk, a wall, and to whoever stands in the garden, in metres. */
private const val TO_EDGE = 0.4
private const val TO_BED = 0.42
private const val TO_TRUNK = 0.5
private const val TO_WALL = 0.7
private const val TO_PLAYER = 0.8

/** The sun in the sky is as wide as a coin at arm's length. All of it has to be hidden, and a little more. In radians from its middle. */
private val SUN_WIDE = Math.toRadians(1.6)

/** How high somebody who is not in the chair sees most of it. */
private const val SEAT = 0.5

/** Where the chair stands, and by how many degrees it is turned from south. */
data class ChairAt(val x: Double, val z: Double, val turn: Double) {
    /** Whoever sits in it, and what they see first. */
    val view
        get() = Spot(x, z, sin(Math.toRadians(turn)), cos(Math.toRadians(turn)))
}

/** The garden at its true size around somebody who sits: their eyes stay where they are, and the ground comes up. */
fun Spot.sitting() = Pose(around(Vec(0.0, 0.0, 0.0)) + Vec(0.0, EYE_HEIGHT - EYES_IN_CHAIR, 0.0), 1.0, turn, 0.0)

/** What the sun does as seen from the chair. It is only [HIDDEN] if nothing of it is left to see. */
enum class Seen { HIDDEN, OVER, UNDER, PAST, CLEAR, DOWN }

/** Where the sun is for whoever sits in the chair, and what stands before it, or almost does. */
data class FromChair(val sun: Seen, val by: String? = null) {
    val words
        get() =
            when (sun) {
                Seen.HIDDEN -> "The $by hides the sun"
                Seen.OVER -> "The sun looks over the $by"
                Seen.UNDER -> "The sun looks under the $by"
                Seen.PAST -> "The sun looks past the $by"
                Seen.CLEAR -> "The sun is in his eyes"
                Seen.DOWN -> "The sun is down"
            }
}

/** What whoever sits at ([x], [z]) sees of the sun at [hour]. The [props] around the plot count too: they do stand there. */
fun Garden.fromChair(x: Double, z: Double, sun: Sun, hour: Double = CHAIR_HOUR, props: List<PropAt> = emptyList()): FromChair {
    val eyes = Vec(x, EYES_IN_CHAIR, z)
    val way = sun.direction(hour)
    if (way.y <= 0) return FromChair(Seen.DOWN)
    fun before(ray: Vec): String? =
        things.filter { it.shades(eyes, ray) }.minByOrNull { it.distance(x, z) }?.kind?.label?.lowercase()
            ?: props.firstOrNull { it.hides(eyes, ray) }?.prop?.name?.lowercase()?.replace('_', ' ')
    val middle = before(way)
    val rim = rimOf(way).map(::before)
    if (middle != null && rim.all { it != null }) return FromChair(Seen.HIDDEN, middle)
    // Straight on, where the sun is, but above or below what is there.
    val flat = Vec(way.x, 0.0, way.z).unit()
    val steep = way.y / hypot(way.x, way.z)
    val tall =
        things.filter { it.kind != Kind.BED }
            .map { it to if (it.kind == Kind.TREE) it.reach(eyes, flat, Thing.CROWN * 0.7, Thing.CROWN * 0.7, it.kind.height) else it.reach(eyes, flat, it.halfX, it.halfZ, it.kind.height) }
            .filter { it.second * steep < NEAR_TO_IT }
            .minByOrNull { it.second }
    if (tall != null) {
        val (thing, away) = tall
        val name = thing.kind.label.lowercase()
        return if (thing.kind == Kind.TREE && EYES_IN_CHAIR + away * steep < Thing.CROWN_HEIGHT) FromChair(Seen.UNDER, name) else FromChair(Seen.OVER, name)
    }
    (middle ?: rim.firstOrNull { it != null })?.let { return FromChair(Seen.PAST, it) }
    return FromChair(Seen.CLEAR)
}

/** If the sun climbs more than this on the way to a thing, that thing has nothing to do with it any more, in metres. */
private const val NEAR_TO_IT = 5.0

private fun rimOf(way: Vec): List<Vec> {
    val side = atan2(way.x, way.z)
    val up = asin(way.y)
    return (0 until 8).map {
        val a = side + SUN_WIDE * cos(it * PI / 4) / cos(up)
        val b = up + SUN_WIDE * sin(it * PI / 4)
        Vec(sin(a) * cos(b), sin(b), cos(a) * cos(b))
    }
}

/** Whether there is room for the chair at ([x], [z]): on the plot, and not in anything, nor on whoever stands at [player]. */
fun Garden.chairFits(x: Double, z: Double, player: Spot? = null): Boolean =
    maxOf(abs(x), abs(z)) <= PLOT / 2 - TO_EDGE + 1e-9 &&
        (player == null || hypot(player.x - x, player.z - z) >= TO_PLAYER) &&
        things.all { it.distance(x, z) >= if (it.kind == Kind.BED) TO_BED else if (it.kind == Kind.TREE) TO_TRUNK else TO_WALL }

/** The free place nearest to ([x], [z]), where a hand wants the chair. None if the whole garden is full. */
fun Garden.chairNear(x: Double, z: Double, player: Spot? = null): Pair<Double, Double>? {
    val room = PLOT / 2 - TO_EDGE
    val atX = x.coerceIn(-room, room)
    val atZ = z.coerceIn(-room, room)
    if (chairFits(atX, atZ, player)) return atX to atZ
    for (ring in 1..90) for (i in 0 until 32) {
        val a = i * PI / 16
        val nextX = atX + ring * RING * sin(a)
        val nextZ = atZ + ring * RING * cos(a)
        if (chairFits(nextX, nextZ, player)) return nextX to nextZ
    }
    return null
}

private const val RING = 0.1

/**
 * How the chair is turned where it stands: to the evening sun, as he likes it, and a little aside if there are the
 * ferns to see, or nothing but a wall right before it.
 */
fun Garden.chairAt(x: Double, z: Double, sun: Sun): ChairAt {
    val way = sun.direction(CHAIR_HOUR)
    val to = facing(way.x, way.z)
    val ferns = beds.firstOrNull { it.crop == Crop.FERN }
    fun off(turn: Double): Double = if (ferns == null) 0.0 else abs((facing(ferns.x - x, ferns.z - z) - turn + 540).mod(360.0) - 180)
    val best =
        (-ASIDE..ASIDE step 5).minBy {
            val at = ChairAt(x, z, to + it)
            val look = firstLook(at.view)
            abs(it) * 0.02 + look.walls * 1.2 + (off(at.turn) - 25).coerceIn(0.0, 40.0) * 0.015
        }
    return ChairAt(x, z, to + best)
}

/** The sun stays in the first look, whatever else there is to see. In degrees. */
private const val ASIDE = 25

/**
 * Where he has put it himself: beside the ferns, where the sun is in his eyes at four, and where whoever looks from
 * [eye] sees it. None if there are no ferns, or no room.
 */
fun Garden.chairByFerns(sun: Sun, eye: Vec, player: Spot? = null, props: List<PropAt> = emptyList()): ChairAt? {
    val ferns = beds.firstOrNull { it.crop == Crop.FERN } ?: return null
    val way = sun.direction(CHAIR_HOUR)
    val steps = ((PLOT / 2 - TO_EDGE) / GRID).toInt()
    return (-steps..steps)
        .flatMap { i -> (-steps..steps).map { i * GRID to it * GRID } }
        .filter { (x, z) -> chairFits(x, z, player) && hypot(eye.x - x, eye.z - z) > FROM_EYE }
        .filter { (x, z) -> fromChair(x, z, sun, props = props).sun.let { it != Seen.HIDDEN && it != Seen.PAST } && isLit(Vec(x, EYES_IN_CHAIR, z), way) }
        .sortedBy { (x, z) ->
            val at = Vec(x, SEAT, z)
            val far = ferns.distance(x, z)
            // With the ferns between him and the evening, he looks at both.
            val before = ((ferns.x - x) * way.x + (ferns.z - z) * way.z) / hypot(ferns.x - x, ferns.z - z)
            val aside = player?.around(at)?.let { abs(Math.toDegrees(atan2(it.x, -it.z))) } ?: 0.0
            far + (1 - before) + (if (far > BY_FERNS) 10.0 else 0.0) + (if (chairSeen(x, z, eye)) 0.0 else 5.0) + (if (aside > IN_VIEW) 3.0 else 0.0)
        }
        // Not so near to the shade that a push is enough.
        .let { all ->
            all.take(NEAREST).filter { (x, z) -> ferns.distance(x, z) <= BY_FERNS }.firstOrNull { (x, z) -> (0 until 8).none { i -> fromChair(x + APART * sin(i * PI / 4), z + APART * cos(i * PI / 4), sun, props = props).sun == Seen.HIDDEN } }
                ?: all.firstOrNull()
        }
        ?.let { (x, z) -> chairAt(x, z, sun) }
}

private const val NEAREST = 20
private const val APART = 0.7

/** Whether whoever has their eyes at [eye] sees a chair at ([x], [z]), and can take it. */
fun Garden.chairSeen(x: Double, z: Double, eye: Vec): Boolean = Vec(x, SEAT, z).let { at -> isLit(at, (eye - at).unit()) }

/** What gives him most of the shade that there is at four: for whoever has looked for it and not found it. */
fun Garden.bestShade(sun: Sun, player: Spot? = null, props: List<PropAt> = emptyList()): String? {
    val steps = (PLOT / 2 / GRID).toInt()
    val places = (-steps..steps).flatMap { i -> (-steps..steps).map { i * GRID to it * GRID } }.filter { (x, z) -> chairFits(x, z, player) }
    return places.map { (x, z) -> fromChair(x, z, sun, props = props) }.filter { it.sun == Seen.HIDDEN }.groupingBy { it.by }.eachCount().maxByOrNull { it.value }?.key
}

private const val GRID = 0.25
private const val FROM_EYE = 1.2

/** Further from the bed than this he is not beside it any more, in metres. */
private const val BY_FERNS = 1.3
