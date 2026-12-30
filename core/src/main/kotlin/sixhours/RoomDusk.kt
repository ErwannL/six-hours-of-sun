package sixhours

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

// The player's own room takes the hour of the garden: nothing at noon, amber in the evening, and blue once the sun touches
// the horizon. Nobody but a stage may tint the room, so one opens beside the table with the dusk all around: see EveningStage.kt.
// Without it the dusk hangs in the volume, in a bowl behind the garden that is open to the player, and fades out before the
// volume ends. The glow low in the sky, the stars and the fireflies are in the volume either way.

/** From this height up, as a sine, there is no evening. In winter, where the sun never gets there, noon counts as high. */
private const val HIGH_SUN = 0.5

/** How much evening it is, from 0 to 1, with the sun at this [height] and at [noon] on the same day, both as sines. */
fun evening(height: Double, noon: Double) = if (noon <= 0) 0.0 else (1 - height / min(noon, HIGH_SUN)).coerceIn(0.0, 1.0)

/** The most that is taken from the light of the room. */
const val DARKEST = 0.60

/**
 * What lies over the room: a [veil] of this colour, as [solid] as that, the [ember] of the sky low behind the garden, and the
 * [night], which is stars, lit grass before the windows, and fireflies. The last three go from 0 to 1.
 */
class RoomLook(val veil: Tint, val solid: Double, val ember: Double, val night: Double)

private class Hue(val from: Double, val solid: Double, val veil: Tint)

private val HUES =
    listOf(
        Hue(0.22, 0.0, Tint(0.898, 0.604, 0.298)),
        Hue(0.55, 0.32, Tint(0.898, 0.604, 0.298)),
        Hue(0.75, 0.40, Tint(0.867, 0.518, 0.251)),
        Hue(0.88, 0.46, Tint(0.549, 0.322, 0.376)),
        Hue(1.00, DARKEST, Tint(0.078, 0.227, 0.455)),
    )

/** What lies over a wall: a [veil] of this colour, as [solid] as that. */
class Veil(val veil: Tint, val solid: Double)

private fun List<Hue>.at(evening: Double): Veil {
    if (evening <= first().from) return Veil(first().veil, 0.0)
    val next = indexOfFirst { evening <= it.from }.let { if (it < 0) lastIndex else it }
    val (a, b) = this[next - 1] to this[next]
    val part = softly((evening - a.from) / (b.from - a.from))
    return Veil(a.veil.to(b.veil, part), a.solid + (b.solid - a.solid) * part)
}

/** All around the player there is a little less of it: whoever gets up has to see where they go. */
const val ALL_AROUND = 0.85

/**
 * The bowl on its own, where the room can have no dusk all around. Only a part of a wall lies behind it, and in a bright room
 * whatever darkens that looks like a stain. So it is thin and light, and goes from amber over rose to a clear blue, never to grey.
 */
private val BOWL_HUES =
    listOf(
        Hue(0.22, 0.0, Tint(0.965, 0.733, 0.443)),
        Hue(0.55, 0.20, Tint(0.965, 0.733, 0.443)),
        Hue(0.75, 0.26, Tint(0.957, 0.624, 0.408)),
        Hue(0.88, 0.29, Tint(0.800, 0.410, 0.600)),
        Hue(1.00, 0.36, Tint(0.196, 0.361, 0.784)),
    )

fun bowlLook(evening: Double): Veil = BOWL_HUES.at(evening)

fun roomLook(evening: Double): RoomLook {
    val over = HUES.at(evening)
    if (over.solid == 0.0) return RoomLook(over.veil, 0.0, 0.0, 0.0)
    return RoomLook(
        over.veil,
        over.solid,
        softly((evening - 0.30) / 0.45) * (1 - 0.72 * softly((evening - 0.84) / 0.16)),
        softly((evening - 0.89) / 0.11),
    )
}

/** The room never follows faster than this, in parts of an evening in a second, however fast the sun is pulled. */
const val EVENING_FALLS = 0.32

/** How fast it goes for what is left of the way, and how fast it takes up its speed: together it never swings back. */
private const val FOLLOWS = 2.5
private const val TAKES_UP = 10.0

/** If the sun falls back by so much of an evening in one frame, nobody pulled it: it is another garden, or the dusk is not wanted. */
private const val LEAPS = 0.25

/** How long the dusk then takes to go, in seconds. */
const val DUSK_FADES = 1.2

/**
 * The evening in the room: it starts softly, goes after the sun without haste, and comes to rest where that is. When the sun
 * leaps back it does not follow, for on its way lies all the red of a sunset: it goes out in the colour it has. And where
 * there was none, a late sun that is suddenly there brings its own colour at once, out of nothing.
 */
class RoomEvening {
    var now = 0.0
        private set

    /** How much of its look is there: from 1 to 0 while it goes out, and back while it comes. */
    val left
        get() = 1 - softly(out)

    private var speed = 0.0
    private var before = 0.0
    private var goes = false
    private var out = 0.0

    fun tick(aim: Double, seconds: Double): Double {
        if (before - aim > LEAPS && now > 0) goes = true
        else if (aim - before > LEAPS && now == 0.0) {
            now = aim
            out = 1.0
        }
        before = aim
        if (goes) {
            out += seconds / DUSK_FADES
            if (out < 1) return now
            // Nothing of it is seen any more. From here it follows the new sun.
            goes = false
            out = 0.0
            now = 0.0
            speed = 0.0
            before = 0.0
            return now
        }
        out = (out - seconds / DUSK_FADES).coerceAtLeast(0.0)
        val wanted = ((aim - now) * FOLLOWS).coerceIn(-EVENING_FALLS, EVENING_FALLS)
        speed += (wanted - speed) * (1 - exp(-TAKES_UP * seconds))
        now = (now + speed * seconds).coerceIn(0.0, 1.0)
        if (abs(aim - now) < 0.002 && abs(speed) < 0.01) {
            now = aim
            speed = 0.0
        }
        return now
    }
}

/** The bowl is drawn for somebody who sits before the middle of the volume. For whoever leans or walks it stays a soft pool. */
val BOWL_EYE = Vec(-0.012, 0.015, (EYES[0].z + EYES[1].z) / 2 + EASEL_AT.z)

/** Half the size of the bowl: a hair less than the volume, or its edge would be cut. */
private val BOWL = VOLUME * 0.5 - Vec(0.012, 0.012, 0.012)

/** How far it goes to the sides and up and down, as slopes from [BOWL_EYE]. */
private const val BOWL_WIDE = 0.88
private const val BOWL_TALL = 0.535

/** The point of the bowl in the direction [right] and [up], which are 0 straight ahead and together 1 at its rim. */
fun bowl(right: Double, up: Double): Vec {
    val look = Vec(right * BOWL_WIDE, up * BOWL_TALL, -1.0)
    fun over(way: Double) = (BOWL_EYE + look * way).let { (it.x / BOWL.x).pow(6) + (it.y / BOWL.y).pow(6) + (it.z / BOWL.z).pow(6) - 1 }
    // Near the rim the way only cuts a corner of the bowl: from the deepest place inside, out to where it ends.
    var near = (0..100).map { BOWL_EYE.z - BOWL.z + 2 * BOWL.z * it / 100 }.minBy(::over)
    var far = BOWL_EYE.z + BOWL.z
    repeat(40) {
        val middle = (near + far) / 2
        if (over(middle) < 0) near = middle else far = middle
    }
    return BOWL_EYE + look * near
}

/** How much of the veil there is in that direction, and how much of the ember, from 0 to 1. Both are gone at the rim. */
fun veilAt(right: Double, up: Double) = 1 - softly((hypot(right, up) - 0.10) / 0.90)

fun emberAt(right: Double, up: Double): Double {
    val x = right * BOWL_WIDE
    val y = up * BOWL_TALL + 0.09
    return exp(-(y / 0.20).pow(2)) * (1 - softly((hypot(x / 0.84, y / 0.42) - 0.15) / 0.85)) * (1 - softly((hypot(right, up) - 0.7) / 0.3))
}

/** A small light: where it is in the volume, and how large. */
class Spark(val at: Vec, val size: Double)

/** Stars before the upper part of the bowl, well inside the dusk. No two are near each other. */
val STARS: List<Spark> by lazy {
    val found = mutableListOf<Triple<Double, Double, Double>>()
    var n = 0
    while (found.size < 46) {
        n++
        val right = 1.6 * (n * 0.754877666 % 1) - 0.8
        val up = 0.24 + 0.56 * (n * 0.569840291 % 1)
        if (hypot(right, up) > 0.8 || found.any { hypot(it.first - right, (it.second - up) * 0.7) < 0.075 }) continue
        found += Triple(right, up, 0.0011 + 0.0018 * (n * 0.618033989 % 1).pow(2))
    }
    found.map { (right, up, size) -> Spark(BOWL_EYE + (bowl(right, up) - BOWL_EYE) * 0.985, size) }
}

/** Fireflies over the lawn, wherever the table is turned to: they stay over the circle inside the plot. */
val FIREFLIES: List<Spark> by lazy {
    val stand = Stand(TIPPED, 0.0)
    (0 until 14).map { n ->
        val far = 1.6 + 2.7 * (n * 0.618033989 % 1)
        val angle = n * 2.399963
        Spark(EASEL_AT + stand.toRoom(Vec(far * cos(angle), 0.5 + 1.5 * (n * 0.381966 % 1), far * sin(angle)) * METRE_ON_TABLE), 0.0021)
    }
}

/** So much nearer than the dusk is all that shines before it, in metres: more than the fireflies drift. */
const val BEFORE_DUSK = 0.03

/** How far the fireflies drift, in metres of the volume. */
const val DRIFTS = 0.016

fun drift(time: Double, group: Int) =
    Vec(sin(time * 0.43 + group * 2.1), sin(time * 0.71 + group) * 0.6, cos(time * 0.37 + group * 1.3)) * DRIFTS

/** Light from the windows on the grass before one long side of the house: from the middle [at] of its wall, [deep] metres out, [turn]ed about the vertical in degrees. */
class WindowLight(val at: Vec, val deep: Double, val turn: Double)

/** How far that light reaches, in metres of the garden. */
const val LIGHT_REACHES = 2.9

/** On both long sides, as far as there is lawn: beyond that it would hang in the air. */
fun Thing.windowLight(): List<WindowLight> =
    listOf(1.0, -1.0).mapNotNull { side ->
        val away = side * (kind.depth / 2 + 0.02)
        val at = if (turned) Vec(x + away, 0.0, z) else Vec(x, 0.0, z + away)
        val room = PLOT / 2 - 0.05 - (if (turned) at.x else at.z) * side
        if (room < 0.6) null else WindowLight(at, min(room, LIGHT_REACHES), (if (turned) 90.0 else 0.0) + if (side > 0) 0.0 else 180.0)
    }

/** How bright it is there: [along] the wall from -1 to 1, and [out] from the wall, 0, to where it ends, 1. */
fun windowLightAt(along: Double, out: Double): Double {
    val x = along * 3
    val y = out * LIGHT_REACHES
    val wide = 0.42 + 0.42 * y
    val lit = listOf(-1.95, -0.25, 1.95).map { exp(-((x - it) / wide).pow(2)) * 0.42 / wide }.sum()
    return lit * exp(-(y / 1.35).pow(2)) * softly(y / 0.15) * softly((1 - out) / 0.3) * softly((1 - abs(along)) / 0.2)
}
