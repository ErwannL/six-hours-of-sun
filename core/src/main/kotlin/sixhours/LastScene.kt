package sixhours

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin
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

/** The shapes of models/figures.py: two steps in eight parts, two with water, two with the hat in his hand, and four in which he faces who sees him. */
const val STEPS = 8
const val WATERS = 8
const val GREETS = 10
const val FACES = 12
const val SHAPES = 16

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

/** How far he gets while one of the eight is seen, in metres: his feet do not slide. */
private const val STRIDE = 0.165

/** Of his steps, the one that looks most like standing. */
private const val STANDING = 3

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
            hour in WATERED..TURNS -> if (day < GREETS_FROM) STANDING else GREETS + if (hour > (WATERED * 2 + TURNS) / 3) 1 else 0
            else -> floor(abs(x - STOPS) / STRIDE).toInt() % STEPS
        }
    val way = sun.direction(hour)
    // Without a sun, and once it has left this side of the house, nobody has a shadow here.
    val there = if (way.y < 0.004 || way.z > -0.05 || hour !in COMES..HE_IS_GONE) 0.0 else 1 - softly((shadowOnWall(at, way).x - FADES.start) / (FADES.endInclusive - FADES.start))
    return Father(at, shape, goesWest = hour < TURNS, there)
}

const val GREETS_FROM = 2

/** Whether he looks up at her now: then she looks out. */
fun Father.greets() = shape in GREETS until FACES && there > 0.5

/**
 * What passes outside while somebody sits at her table, for so many [seconds] by now: he comes from behind the shed,
 * dark before the evening, stops where she can see him between the tomatoes, takes his hat off to whoever has her chair
 * now, and goes on until the evening is all that is left.
 */
fun passesBy(seconds: Double): Father {
    val arrives = PASSES_AT + (GREETS_HER - PASSES_FROM) / STROLL
    val leaves = arrives + STAYS
    val x =
        when {
            seconds < arrives -> PASSES_FROM + (seconds - PASSES_AT).coerceAtLeast(0.0) * STROLL
            seconds < leaves -> GREETS_HER
            else -> GREETS_HER + (seconds - leaves) * STROLL
        }
    val shape =
        if (seconds in arrives..leaves) {
            // Off in half a second, held for two, and on again.
            val here = seconds - arrives
            FACES + minOf((here - 0.45) / 0.17, (STAYS - 0.35 - here) / 0.17).coerceIn(0.0, 3.0).toInt()
        } else floor((x - PASSES_FROM) / STRIDE).toInt() % STEPS
    val there = if (seconds < PASSES_AT) 0.0 else 1 - softly((x - FADES_OUT.start) / (FADES_OUT.endInclusive - FADES_OUT.start))
    return Father(Vec(x, 0.0, PASSES), shape, goesWest = false, there)
}

/** When he comes, from where to where, how far behind the house, how fast in metres a second, and how long he stays, in seconds. */
private const val PASSES_AT = 4.0
private const val PASSES_FROM = -3.45
private const val GREETS_HER = -1.5
private const val PASSES = -1.45
private const val STROLL = 0.72
private const val STAYS = 4.0
private val FADES_OUT = -0.7..0.45

/** A bee looks in meanwhile: the seconds, and where it is then in the garden. It goes when he has gone. */
private val BEE =
    listOf(
        1.0 to Vec(-2.3, 1.5, -1.6), 2.6 to Vec(-1.95, 1.08, 0.34), 3.6 to Vec(-1.93, 1.05, 0.33), 4.5 to Vec(-1.60, 0.99, 0.28), 5.3 to Vec(-1.38, 1.13, 1.0),
        6.3 to Vec(-1.02, 1.07, 1.26), 8.6 to Vec(-1.00, 1.04, 1.27), 9.8 to Vec(-1.12, 0.92, 1.50), 13.2 to Vec(-1.14, 0.90, 1.52), 14.3 to Vec(-1.32, 1.12, 1.05),
        15.4 to Vec(-1.25, 1.10, 0.2), 17.2 to Vec(0.3, 1.9, -3.0),
    )

fun beeAt(seconds: Double): Vec? {
    val i = BEE.indexOfLast { it.first <= seconds }
    if (i < 0 || i == BEE.lastIndex) return null
    val (from, a) = BEE[i]
    val (to, b) = BEE[i + 1]
    return a + (b - a) * softly((seconds - from) / (to - from))
}

// ---------------------------------------------------------------- behind the curtain

/** The shapes in the picture of the curtain, by models/figures.py: hers, from the chin on her hand to the hand on the curtain, and then Odile's. */
const val HERS = 16
const val ODILES = 9

/** Three of Odile's have her steps in them, and in the others her hand goes up. */
private const val ODILE_STEPS = 3

/** Her shape when she has got as far as [up], from 0 to 1. */
fun herShape(up: Double) = (up.coerceIn(0.0, 1.0) * (HERS - 1)).roundToInt()

/** Somebody on the curtain: one of the shapes, so far beside its place, and so much higher with a step. */
data class OnCurtain(val shape: Int, val aside: Double, val up: Double)

/** Years later: so many [seconds] after somebody saw the pot, Odile walks up to the window, and lays her hand on the curtain. */
fun odileAt(seconds: Double): OnCurtain {
    val walks = (seconds / 2.6).coerceIn(0.0, 1.0)
    val aside = 1.05 * (1 - walks) * (1 - walks)
    if (walks < 1) {
        val step = (1.05 - aside) / 0.24
        return OnCurtain(HERS + listOf(0, 2, 1, 2)[floor(step * 2).toInt() % 4], aside, 0.012 * abs(sin(step * Math.PI)))
    }
    val up = softly((seconds - 3.1) / 1.3)
    return OnCurtain(HERS + ODILE_STEPS - 1 + (up * (ODILES - ODILE_STEPS)).roundToInt(), 0.0, 0.0)
}

/** How long somebody sits at the table before the garden is years older, in seconds. */
const val SITS_FOR = 18.0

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

/** How long the night between two of the days takes, in seconds. The garden is in view all the while. */
const val NIGHT_LASTS = 2.0

/** Where the sun is in the night after a day that ended at the hour [from], from 0 to 1: it goes on below the horizon, and comes up in the east. */
fun sunAtNight(from: Double, sun: Sun, part: Double): Vec = if (part >= 1) sun.direction(sun.sunrise) else sun.direction(from + (24 + sun.sunrise - from) * softly(part))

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

    private var idle = 0.0
    private var since = 0.0

    /**
     * To be told of the time while the pot waits for its place, and whether a hand [holds] it. True once nobody seems to
     * find that place: then the pot goes there by itself, and the story has its end.
     */
    fun waits(seconds: Double, holds: Boolean): Boolean {
        if (part != Part.NOW) return false
        since += seconds
        idle = if (holds) 0.0 else idle + seconds
        return !holds && (idle > ALONE_FOR || since > TRIED_FOR && idle > 2)
    }

    /** The pot was put down at ([x], [z]). True if this ends the story. */
    fun putDown(garden: Garden, x: Double, z: Double): Boolean = (part == Part.NOW && garden.seenFromKitchen(x, z)).also { if (it) part = Part.SEEN }
}

// ---------------------------------------------------------------- one more tomato

/** The tomato in the pot hangs so high. */
const val POT_HIGH = 0.6

/** So long the pot stands where nobody took it, and so long somebody may try, in seconds. */
const val ALONE_FOR = 26.0
const val TRIED_FOR = 75.0

/** The best place of all: in the bed, under the window. */
val POT_BELONGS = Vec(-1.5, 0.0, 0.42)

/** Where the pot waits for a hand: before the player, and just out of sight of the window. */
val POT_WAITS = Vec(-0.25, 0.0, 0.35)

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

/**
 * Where the pot can be: the grass between the player and the house, and the bed, always before the player's eyes and
 * within reach. The corners go around with the sun, seen from above.
 */
private val POT_GROUND = listOf(-2.45 to -0.4, -1.75 to -1.1, -0.2 to -1.1, 0.45 to -0.4, 0.45 to 0.6, -2.45 to 0.6)

/** How far the pot and its leaves reach, and how far its middle keeps from the boards of the bed. */
private const val POT_ROOM = 0.2

/** The nearest place to ([x], [z]) where the pot can stand: see [POT_GROUND], and never on the boards of the bed. */
fun Garden.placeForPot(x: Double, z: Double): Vec {
    var (atX, atZ) = if (inside(x, z)) x to z else POT_GROUND.indices.map { POT_GROUND[it] to POT_GROUND[(it + 1) % POT_GROUND.size] }.map { (a, b) -> nearest(a, b, x, z) }.minBy { (i, j) -> hypot(i - x, j - z) }
    val bed = beds.first()
    val far = maxOf(abs(atX - bed.x) - bed.halfX, abs(atZ - bed.z) - bed.halfZ)
    if (abs(far) < POT_ROOM) {
        val (inX, inZ) = bed.halfX - POT_ROOM to bed.halfZ - POT_ROOM
        // In, where the middle of the pot is over the soil, or else out of it.
        if (far < 0) {
            atX = atX.coerceIn(bed.x - inX, bed.x + inX)
            atZ = atZ.coerceIn(bed.z - inZ, bed.z + inZ)
        } else {
            // Before the bed, or beside it. Behind it is the wall.
            val side = abs(atX - bed.x) - bed.halfX
            if (bed.z - bed.halfZ - atZ >= side) atZ = bed.z - bed.halfZ - POT_ROOM
            else atX = bed.x + (bed.halfX + POT_ROOM) * if (atX < bed.x) -1 else 1
        }
    }
    return Vec(atX, soilAt(atX, atZ), atZ)
}

private fun inside(x: Double, z: Double) =
    POT_GROUND.indices.all {
        val (ax, az) = POT_GROUND[it]
        val (bx, bz) = POT_GROUND[(it + 1) % POT_GROUND.size]
        (bx - ax) * (z - az) - (bz - az) * (x - ax) >= -1e-9
    }

private fun nearest(a: Pair<Double, Double>, b: Pair<Double, Double>, x: Double, z: Double): Pair<Double, Double> {
    val (wayX, wayZ) = b.first - a.first to b.second - a.second
    val t = (((x - a.first) * wayX + (z - a.second) * wayZ) / (wayX * wayX + wayZ * wayZ)).coerceIn(0.0, 1.0)
    return a.first + wayX * t to a.second + wayZ * t
}

/**
 * Carries the pot for a hand. [foot] is where it stands and [held] what the hand has of it, both around the player's
 * feet. The pinch itself may have been anywhere, [far] metres away: on a wall behind the pot, or in the sky.
 */
class PotInHand(private val foot: Vec, private var held: Vec, private val far: Double) {
    private val aim = GroundAim(foot, held)
    private val eyes = Vec(0.0, EYE_HEIGHT, 0.0)
    private var direct = foot

    /** The pinch went [moved]. [swings]: that is the way of the hand alone, which turns what it points at. */
    fun move(moved: Vec, swings: Boolean): Vec {
        // The same angle for the pot as for the place that was pinched.
        val away = sqrt((held - eyes) dot (held - eyes))
        held += moved * (away / if (swings) ARM_LONG else far.coerceAtLeast(0.6))
        return aim.at(held)
    }

    /** The pot is between the fingers, and goes where they go. */
    fun carry(moved: Vec): Vec {
        direct += moved
        return direct
    }
}

/** How far a hand moves, in metres, to swing what it points at through 45 degrees. */
private const val ARM_LONG = 0.9

// ---------------------------------------------------------------- what there is to read

/**
 * Where the two cards hang, around the player's feet, both in view of whoever looks at the window: the line over it, and
 * the way back to the right and low, beside the bed and, in the kitchen, beside the cup. What is near is seen further to
 * the side than from the middle of the stage, for the eyes are before it: so outside the way back hangs further away.
 */
val HINT_AT = beside(-1.0, 17.0, 1.1)
val WAY_BACK_AT = beside(28.4, -22.0, 2.0)
val WAY_BACK_IN_KITCHEN = beside(27.5, -24.0, 0.5) + Vec(0.0, 0.0, -HEAD_AHEAD)

/** How much larger it is outside, and smaller in the kitchen, before the wall and the jug on the board of the window. */
const val WAY_BACK_LARGER = 2.0 / 0.85
const val WAY_BACK_SMALLER = 0.5 / 0.85

/** How near to the way back a head has to turn for it to show, and how far away again for it to go, in degrees. Straight ahead is 35 away. */
private const val LOOKS_AT_IT = 22.0
private const val LOOKS_AWAY = 28.0

/** So long the way back is still there at the kitchen table, in seconds: whoever sits down sees first that there is one. */
private const val SETTLES = 1.5

/**
 * Whether the way back steps aside: while the hand holds something, as every page does, and at the kitchen table, where
 * there is only the garden to look at. There it comes when the [head] turns to it, and it stays where nobody knows
 * where the head is: nobody has to search for the way out. [gone] is how it was before.
 */
fun wayBackSteps(part: Part, holds: Boolean, seconds: Double, head: Head?, gone: Boolean): Boolean {
    if (holds) return true
    if (part != Part.SEATED || seconds < SETTLES || head == null) return false
    val look = head.lookAt(WAY_BACK_IN_KITCHEN)
    return Math.toDegrees(hypot(look.side, look.up - Math.toRadians(head.up))) > if (gone) LOOKS_AT_IT else LOOKS_AWAY
}

private fun beside(right: Double, up: Double, far: Double): Vec {
    val (side, high) = Math.toRadians(right) to Math.toRadians(up)
    return Vec(sin(side) * cos(high) * far, EYE_HEIGHT + sin(high) * far, -cos(side) * cos(high) * far)
}
