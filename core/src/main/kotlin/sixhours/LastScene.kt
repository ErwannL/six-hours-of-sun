package sixhours

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.sqrt

/**
 * What the last letter tells, to be seen: her last summer, in the first garden. The tomatoes stand in the shade behind
 * the house, where the kitchen window looks. Of him there is only the shadow, and of her a shape behind the curtain.
 */
val HER_SUMMER = JUNE

/** An opening in a wall that looks to the north: [x] is its middle, and the wall goes from [outside] to [inside]. */
data class Opening(val x: Double, val halfWide: Double, val low: Double, val high: Double, val outside: Double, val inside: Double) {
    /** Whether somebody whose eyes are at [eye], in the room, sees [at], in the garden, through it. */
    fun shows(eye: Vec, at: Vec) =
        eye.z > inside && at.z < outside && listOf(outside, inside).all { z ->
            val there = eye + (at - eye) * ((eye.z - z) / (eye.z - at.z))
            abs(there.x - x) < halfWide && there.y in low..high
        }
}

/** The kitchen window, as models/buildings.py cuts it into the house of the first garden, and models/window.py builds the room behind it. */
val KITCHEN = Opening(-1.5, 0.65, 0.85, 2.15, 1.0, 1.26)

/** Her eyes, when she sits at the table. */
val HER_EYES = Vec(-1.44, 1.2, 2.15)

/** What she looks at from there, straight through the window. */
val HER_VIEW = Spot(HER_EYES.x, HER_EYES.z, 0.0, -1.0)

/** Where the player stands: behind the house, before the bed and the window. */
val BEHIND_THE_HOUSE = (hypot(-1.35 + 0.95, 1.0 + 2.3)).let { far -> Spot(-0.95, -2.3, (-1.35 + 0.95) / far, (1.0 + 2.3) / far) }

/** The four tomatoes, as models/window.py hangs them: FOUR, and the bed where it stood at first. */
val FOUR_TOMATOES = listOf(Vec(-1.97, 0.96, 0.46), Vec(-1.66, 0.84, 0.40), Vec(-1.30, 0.99, 0.50), Vec(-1.01, 0.87, 0.42))

/** Seen from the garden, the kitchen stands with its foot here. */
val KITCHEN_AT = Vec(KITCHEN.x, 0.0, KITCHEN.outside)

/** How the garden stands around somebody who sits in her chair. */
fun herPlace() = Pose(HER_VIEW.around(Vec(0.0, 0.0, 0.0)) + Vec(0.0, EYE_HEIGHT - HER_EYES.y, 0.0), 1.0, HER_VIEW.turn, 0.0)

// ---------------------------------------------------------------- the father's shadow

/** The shapes of models/figures.py: four steps, two with water, two with the hat in his hand. */
const val WATERS = 4
const val GREETS = 6
const val SHAPES = 8

/** He comes along the wall of the house, so many metres before it, and stops where his can reaches the bed. */
private const val BEFORE_WALL = 0.32
private const val STOPS = 0.3
private const val FROM = 2.35
private const val TO = 3.6

/** His morning, in hours: he comes with the first light, waters, looks up at the window, and is gone when the sun leaves the wall. */
private const val COMES = 4.5
private const val STANDS = 4.98
private const val WATERED = 5.5
private const val TURNS = 6.0
const val HE_IS_GONE = 6.8

/** The length of one step, in metres. */
private const val STRIDE = 0.36

/** Between these places on the wall, from west to east, his shadow fades away before the end of the house. */
private val FADES = 1.2..1.7

/** Where he is: his feet at [at], in one of the [SHAPES], and how much of his shadow is there. */
data class Father(val at: Vec, val shape: Int, val goesWest: Boolean, val there: Double)

/** Whoever moves the sun moves him: he is where he is at this hour. From the third day on he greets the window. */
fun fatherAt(day: Int, hour: Double, sun: Sun): Father {
    val x =
        when {
            hour < STANDS -> FROM + (STOPS - FROM) * ((hour - COMES) / (STANDS - COMES)).coerceIn(0.0, 1.0)
            hour < TURNS -> STOPS
            else -> STOPS + (TO - STOPS) * ((hour - TURNS) / (HE_IS_GONE - TURNS)).coerceIn(0.0, 1.0)
        }
    val at = Vec(x, 0.0, KITCHEN.outside - BEFORE_WALL)
    val shape =
        when {
            hour in STANDS..WATERED -> WATERS + floor(hour / 0.09).toInt() % 2
            hour in WATERED..TURNS -> if (day < GREETS_FROM) 1 else GREETS + if (hour > (WATERED * 2 + TURNS) / 3) 1 else 0
            else -> floor(abs(x - STOPS) / STRIDE).toInt() % 4
        }
    val way = sun.direction(hour)
    // Without a sun, and once it has left this side of the house, nobody has a shadow here.
    val there = if (way.y < 0.004 || way.z > -0.05 || hour !in COMES..HE_IS_GONE) 0.0 else 1 - softly((shadowOnWall(at, way).x - FADES.start) / (FADES.endInclusive - FADES.start))
    return Father(at, shape, goesWest = hour < TURNS, there)
}

const val GREETS_FROM = 2

/** Whether he looks up at her now: then she looks out. */
fun Father.greets() = shape >= GREETS && there > 0.5

/**
 * Where the shadow of somebody who stands at [feet] has its feet on the wall of the house. He walks along the wall, so
 * his shape lies in a plane like it, and its shadow has his own size there. What would be below the ground is not seen.
 */
fun shadowOnWall(feet: Vec, sun: Vec): Vec {
    val far = (KITCHEN.outside - feet.z) / -sun.z
    return Vec(feet.x - sun.x * far, -sun.y * far, KITCHEN.outside)
}

/** Where the point of his shape so far [ahead], to the east, and so [high] has its shadow on the grass. */
fun shadowOnGrass(feet: Vec, ahead: Double, high: Double, sun: Vec) = Vec(feet.x + ahead - sun.x / sun.y * high, 0.0, feet.z - sun.z / sun.y * high)

/**
 * A picture that is drawn out to one side cannot be had from one turn and one scale, but from two turns with a scale in
 * between: first [first], in degrees, then [wide] and [long], then [last].
 */
data class Slant(val first: Double, val wide: Double, val long: Double, val last: Double)

/** How his shape lies on the grass, its own right being east and its own up being south. */
fun slantOnGrass(sun: Vec): Slant {
    // One step ahead is (1, 0), and one metre up is (b, d).
    val b = -sun.x / sun.y
    val d = -sun.z / sun.y
    val e = (1 + d) / 2
    val f = (1 - d) / 2
    val g = b / 2
    val h = -b / 2
    val q = hypot(e, h)
    val r = hypot(f, g)
    val one = atan2(g, f)
    val two = atan2(h, e)
    return Slant(Math.toDegrees((two - one) / 2), q + r, q - r, Math.toDegrees((two + one) / 2))
}

// ---------------------------------------------------------------- four days

/** How red tomato [i] is, from 0 to 1. One a day: it begins when he has gone, and by noon it is done. */
fun redness(i: Int, day: Int, hour: Double) = if (i < day) 1.0 else if (i > day) 0.0 else softly((hour - TURNS) / (12.5 - TURNS))

/** How fast the day goes on by itself, in hours a second, when no hand has the sun: slowly while he is there. */
fun pace(day: Int, hour: Double) = if (hour < HE_IS_GONE) if (day == 0 || day == FOUR - 1) 0.17 else 0.22 else 3.0

const val FOUR = 4

/** The last hour of a day that she sees. */
const val HER_EVENING = 19.05

enum class Part {
    /** Four days, one tomato each. */
    SUMMER,

    /** Four are red, and the window waits for the player. */
    CALLS,

    /** At the kitchen table. */
    SEATED,

    /** Years later, with one tomato in a pot. */
    NOW,

    /** It stands where somebody sees it. */
    SEEN,
}

/** What comes when, in the last scene. It only ever goes on. */
class LastScene {
    var part = Part.SUMMER
        private set

    /** Of the four, from 0 on. */
    var day = 0
        private set

    /** To be told when the sun is at [hour]. True when a night has to pass. */
    fun sunAt(hour: Double, sun: Sun): Boolean {
        if (part != Part.SUMMER) return false
        if (day == FOUR - 1) {
            if (hour >= HER_EVENING) part = Part.CALLS
            return false
        }
        return hour >= sun.sunset - 0.05
    }

    fun nextDay() {
        if (part == Part.SUMMER && day < FOUR - 1) day++
    }

    /** Whether the player may take her chair now. */
    fun sitDown(): Boolean = (part == Part.CALLS).also { if (it) part = Part.SEATED }

    fun standUp(): Boolean = (part == Part.SEATED).also { if (it) part = Part.NOW }

    /** The pot was put down at ([x], [z]). True if this ends the story. */
    fun putDown(garden: Garden, x: Double, z: Double): Boolean = (part == Part.NOW && garden.seenFromKitchen(x, z)).also { if (it) part = Part.SEEN }
}

// ---------------------------------------------------------------- one more tomato

/** The tomato in the pot hangs so high. */
const val POT_HIGH = 0.6

/** Where the pot waits for a hand: before the player, and just out of sight of the window. */
val POT_WAITS = Vec(0.15, 0.0, -0.25)

/** Whether somebody at the kitchen table sees a pot that stands at ([x], [z]), over the sill and past the shed and the tree. */
fun Garden.seenFromKitchen(x: Double, z: Double): Boolean {
    val at = Vec(x, soilAt(x, z) + POT_HIGH, z)
    if (!KITCHEN.shows(HER_EYES, at)) return false
    val way = (at - HER_EYES)
    val far = sqrt(way dot way)
    // From outside the window: the house itself has the opening.
    val from = HER_EYES + way * ((HER_EYES.z - KITCHEN.outside + 0.01) / (HER_EYES.z - at.z))
    val left = far - (from - HER_EYES).let { sqrt(it dot it) }
    return things.none { it.kind != Kind.BED && it.kind != Kind.HOUSE && (it.crossed(from, way.unit())?.start ?: 1e9) < left }
}

/** How high the ground is there: a bed lies higher than the grass. */
fun Garden.soilAt(x: Double, z: Double) = if (beds.any { it.distance(x, z) == 0.0 }) SOIL_OF_BED else 0.0

private const val SOIL_OF_BED = 0.2

/**
 * Where the light of the window falls on the grass in the evening, as models/window.py paints it: its corner in the
 * north-west, how wide it is and how deep.
 */
val WINDOW_LIGHT = listOf(-5.5, -4.5, 8.0, 5.5)

/** The nearest place to ([x], [z]) where a pot can stand: on the plot, and in no wall, trunk or player at [spot]. */
fun Garden.placeForPot(x: Double, z: Double, spot: Spot): Vec {
    val edge = PLOT / 2 - POT_ROOM
    var atX = x.coerceIn(-edge, edge)
    var atZ = z.coerceIn(-edge, edge)
    val walls = things.filter { it.kind != Kind.BED }.map {
        val trunk = it.kind == Kind.TREE
        Solid(it.x, it.z, (if (trunk) Thing.TRUNK else it.halfX) + POT_ROOM, (if (trunk) Thing.TRUNK else it.halfZ) + POT_ROOM)
    } + Solid(spot.x, spot.z, POT_ROOM * 2, POT_ROOM * 2)
    fun free(x: Double, z: Double) = abs(x) <= edge && abs(z) <= edge && walls.none { it.out(x, z) != null }
    walls.firstNotNullOfOrNull { it.out(atX, atZ) }?.let { (outX, outZ) ->
        val near = outX to outZ
        // Between two walls the way out of the one leads into the other.
        val best = if (free(outX, outZ)) near else GRID_OF_POTS.flatMap { i -> GRID_OF_POTS.map { i to it } }.filter { (i, j) -> free(i, j) }.minBy { (i, j) -> hypot(i - atX, j - atZ) }
        atX = best.first
        atZ = best.second
    }
    return Vec(atX, soilAt(atX, atZ), atZ)
}

private val GRID_OF_POTS = (-24..24).map { it * 0.2 }

private const val POT_ROOM = 0.2
