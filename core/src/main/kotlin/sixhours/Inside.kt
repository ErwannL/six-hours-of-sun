package sixhours

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/** The height of a standing player's eyes, in metres. */
const val EYE_HEIGHT = 1.6

/** The room a standing person needs on every side. */
const val ELBOW_ROOM = 0.45

/** Where the player stands in the full-size garden, and where they look first: ([lookX], [lookZ]) is a unit vector. */
data class Spot(
    val x: Double,
    val z: Double,
    val lookX: Double,
    val lookZ: Double,
    /** Whether a tree may stand so near that its crown is over the player: they came for that. */
    val underLeaves: Boolean = false,
) {
    /** The turn about the vertical that brings what they look at straight ahead, to -z. In degrees. */
    val turn = Math.toDegrees(atan2(lookX, -lookZ))

    private val stand = Stand(0.0, turn)

    /** A place in the garden as the player finds it around their feet. */
    fun around(v: Vec) = stand.toRoom(v - Vec(x, 0.0, z))

    /** A movement of the player's hand, as seen from the garden. */
    fun toGarden(movement: Vec) = stand.toGarden(movement)
}

/** How far ([x], [z]) is from what stands on the ground here. 0 inside it. */
fun Thing.distance(x: Double, z: Double): Double {
    val tree = kind == Kind.TREE
    val overX = abs(x - this.x) - if (tree) Thing.TRUNK else halfX
    val overZ = abs(z - this.z) - if (tree) Thing.TRUNK else halfZ
    return hypot(max(overX, 0.0), max(overZ, 0.0))
}

private const val GRID = 0.25

/** How far from the bed one sees all of it, and still feels near it. From its middle, in metres. */
val VIEW_OF_BED = 2.25..3.5

/** No wall may stand nearer than this in front of the player, or fill the first view. */
const val CLEAR_AHEAD = 2.0

/** Nor anything but a bed nearer than this on any side: nobody wants a wall in their back. */
const val CLEAR_AROUND = 1.0

/** One may stand a little outside the plot: there is a meadow around it. */
private const val OUTSIDE = 1.25

/** Half of what a player takes in at one look, in degrees. */
private const val HALF_VIEW = 45

/**
 * Where the first look at the full-size garden is the most beautiful: a few steps from a bed, with
 * light on what lies ahead, the house or the tree in the picture, and the sun of [hour] in front or to the
 * side, so that the shadows come towards the player.
 */
fun Garden.standingSpot(sun: Sun, hour: Double = 10.0): Spot {
    val now = sun.direction(hour)
    // Before sunrise and in the polar night: as if it were noon, somewhere above the horizon.
    val light = if (now.y > 0.02) now else sun.direction(12.0).let { Vec(it.x, 0.4, it.z) }.unit()
    // One's own garden may have no beds: then all of it is the subject.
    if (beds.isEmpty()) return bestView(0.0, 0.0, 3.0..6.0, light) ?: fromOutside(0.0, 0.0, light)
    // The first bed is what the garden is about, unless there is much more to see beside another.
    return beds
        .mapNotNull { bed -> bestView(bed.x, bed.z, VIEW_OF_BED, light, bed) }
        .withIndex()
        .maxByOrNull { (i, spot) -> beauty(spot, light) - if (i == 0) 0.0 else ANOTHER_BED }
        ?.value
        // Beds walled in on every side: from outside the garden, over the wall.
        ?: fromOutside(beds[0].x, beds[0].z, light)
}

/** How much more beautiful it must be beside another bed than beside the first. */
private const val ANOTHER_BED = 0.5

/** The best free place at a distance [away] from ([x], [z]), looking at it. None if walls stand everywhere. */
private fun Garden.bestView(x: Double, z: Double, away: ClosedFloatingPointRange<Double>, light: Vec, bed: Thing? = null): Spot? {
    val steps = ceil((PLOT / 2 + OUTSIDE) / GRID).toInt()
    return (-steps..steps)
        .flatMap { i -> (-steps..steps).map { j -> i * GRID to j * GRID } }
        .filter { (atX, atZ) -> hypot(x - atX, z - atZ) in away }
        .map { (atX, atZ) -> towards(atX, atZ, x, z) }
        .filter { spot -> things.all { it.distance(spot.x, spot.z) >= if (it.kind == Kind.BED) ELBOW_ROOM else CLEAR_AROUND } }
        .filter { spot -> (-HALF_VIEW..HALF_VIEW step 5).all { roomAhead(spot, it.toDouble()) >= CLEAR_AHEAD } }
        .filter { spot -> bed == null || sees(spot, bed) }
        .map { it to beauty(it, light) }
        .sortedByDescending { it.second }
        .map { it.first }
        // Only among the best: to look for the page takes longer than all the rest.
        .let { all -> all.filter { firstLook(it).isOpen }.ifEmpty { all } }
        .let { best -> best.take(BEST).firstOrNull(::pageFits) ?: best.firstOrNull() }
}

/** What fills the first look, as parts of the square picture: walls without a window, all walls, the sky, and the ground. */
class FirstLook(val blank: Double, val walls: Double, val sky: Double, val land: Double) {
    /** Never mostly a wall, least of all a bare one, and both sky and land beside it. */
    val isOpen
        get() = blank <= 0.12 && walls <= 0.52 && sky >= 0.2 && land >= 0.2
}

/** What the player sees who looks level from [spot]. */
fun Garden.firstLook(spot: Spot): FirstLook {
    val eye = Vec(spot.x, EYE_HEIGHT, spot.z)
    var blank = 0
    var walls = 0
    var sky = 0
    var land = 0
    for (i in -5..5) for (j in -5..5) {
        val (u, v) = i / 5.5 * IN_SQUARE to j / 5.5 * IN_SQUARE
        val look = Vec(spot.lookX - spot.lookZ * u, v, spot.lookZ + spot.lookX * u).unit()
        val wall = things.filter { it.kind != Kind.BED && it.kind != Kind.TREE }.map { it to it.reachOfModel(eye, look) }.filter { it.second < Double.MAX_VALUE }.minByOrNull { it.second }
        when {
            wall != null -> {
                walls++
                if (wall.first.isBareAt(eye + look * wall.second)) blank++
            }
            things.any { it.kind == Kind.TREE && it.shades(eye, look) } -> {}
            v >= 0 -> sky++
            else -> land++
        }
    }
    return 121.0.let { FirstLook(blank / it, walls / it, sky / it, land / it) }
}

/** Whether nothing but bare wall is there: the houses have their doors and windows on both long sides, and none at their ends. */
private fun Thing.isBareAt(at: Vec): Boolean {
    if (kind != Kind.HOUSE) return false
    val (along, across) = if (turned) at.z - z to at.x - x else at.x - x to at.z - z
    return kind.width / 2 - abs(along) < kind.depth / 2 - abs(across)
}

/** So many of the most beautiful places are tried before the page may hide a part of a bed. */
private const val BEST = 12

/** Whether the page with the hour finds a place in the first look from [spot] where it hides no bed. */
private fun Garden.pageFits(spot: Spot): Boolean {
    val control = controlLook(spot)
    return HEADS.none { ahead -> controlPatch(control, ahead).let { page -> beds.any { spot.onwards(ahead).patchOf(it).overlaps(page) } } }
}

private fun towards(x: Double, z: Double, toX: Double, toZ: Double): Spot {
    val far = hypot(toX - x, toZ - z)
    return Spot(x, z, (toX - x) / far, (toZ - z) / far)
}

/** The side of the plot from which most can be seen. Nothing ever stands there. */
private fun Garden.fromOutside(x: Double, z: Double, light: Vec): Spot {
    val out = PLOT / 2 + 1.5
    return listOf(Vec(0.0, 0.0, -out), Vec(0.0, 0.0, out), Vec(-out, 0.0, 0.0), Vec(out, 0.0, 0.0))
        .map { towards(it.x, it.z, x, z) }
        .maxBy { beauty(it, light) }
}

/** The direction [degrees] to the right of what the player looks at, and [up] the same way. */
private fun Spot.ray(degrees: Double, up: Double = 0.0): Vec {
    val a = Math.toRadians(degrees)
    val b = Math.toRadians(up)
    return Vec((lookX * cos(a) - lookZ * sin(a)) * cos(b), sin(b), (lookZ * cos(a) + lookX * sin(a)) * cos(b))
}

/** How far one can walk in this direction before a wall, a fence or a trunk. */
private fun Garden.roomAhead(spot: Spot, degrees: Double): Double {
    val ray = spot.ray(degrees)
    return things
        .filter { it.kind != Kind.BED }
        .minOfOrNull {
            val tree = it.kind == Kind.TREE
            it.reach(Vec(spot.x, 0.0, spot.z), ray, if (tree) Thing.TRUNK else it.halfX, if (tree) Thing.TRUNK else it.halfZ, 1.0)
        } ?: Double.MAX_VALUE
}

/** How far a [ray] goes from [from] until it meets a box around the foot of this thing. */
internal fun Thing.reach(from: Vec, ray: Vec, hx: Double, hz: Double, height: Double): Double {
    var near = 0.0
    var far = Double.MAX_VALUE
    fun slab(p: Double, d: Double, lo: Double, hi: Double) {
        if (abs(d) < 1e-12) {
            if (p !in lo..hi) far = -1.0
            return
        }
        near = maxOf(near, minOf((lo - p) / d, (hi - p) / d))
        far = minOf(far, maxOf((lo - p) / d, (hi - p) / d))
    }
    slab(from.x, ray.x, x - hx, x + hx)
    slab(from.y, ray.y, 0.0, height)
    slab(from.z, ray.z, z - hz, z + hz)
    return if (near <= far) near else Double.MAX_VALUE
}

/** Whether the middle and most of [bed] are in sight. */
private fun Garden.sees(spot: Spot, bed: Thing): Boolean {
    val eye = Vec(spot.x, EYE_HEIGHT, spot.z)
    fun open(at: Vec) = (at - eye).unit().let { look -> things.none { it.shades(eye, look) } }
    // Down at the soil: a look over a bed must not end in the wall behind it.
    return open(Vec(bed.x, 0.05, bed.z)) && bed.bedPoints().count { open(it + Vec(0.0, 0.05, 0.0)) } >= BED_POINTS - 1
}

/** How much one would like to open one's eyes here, with the sun in the direction [light]. */
private fun Garden.beauty(spot: Spot, light: Vec): Double {
    val eye = Vec(spot.x, EYE_HEIGHT, spot.z)
    val rays = VIEW.map { (side, up) -> spot.ray(side, up) }
    var points = rays.sumOf { glow(eye, it, light) } / rays.size * 4
    fun part(what: (Vec) -> Boolean) = rays.count(what).toDouble() / rays.size
    // A wall close by, in the shade above all, makes one garden look like the next. Sky and sun on the grass open it.
    points -= (part { wallAhead(eye, it) < CLOSE_BY } - WALL_ENOUGH).coerceAtLeast(0.0) * 8
    points += part { it.y > 0 && isOpen(eye, it) } * 3 + part { it.y < 0 && isOpen(eye, it) && isLit(eye + it * (eye.y / -it.y), light) } * 3
    // Not at one's elbow either, although one could stand there.
    if (things.any { it.kind != Kind.BED && it.distance(spot.x, spot.z) < ELBOW_WALL }) points -= 0.7
    // Two beds in one line look like one.
    if (beds.count { bed -> spot.around(Vec(bed.x, 0.0, bed.z)).let { it.z < 0 && abs(it.x) < 0.2 } } > 1) points -= 1.0
    // Beds that cannot be seen from here, or are behind the player, have to be looked for.
    points -= beds.count { bed -> spot.around(Vec(bed.x, 0.0, bed.z)).z > 0 || behind(spot, bed) != null } * 0.8
    // The sun ahead, or beside. From behind, all shadows hide behind what throws them.
    val flat = hypot(light.x, light.z).coerceAtLeast(1e-6)
    val ahead = (light.x * spot.lookX + light.z * spot.lookZ) / flat
    points += if (ahead > -0.2) 1.0 else (ahead + 1) * 0.6
    if (things.none { it.shades(eye, light) }) points += if (ahead > 0.75) 1.0 else 0.5
    // Something tall in the picture, or it is only a lawn.
    for (it in things) {
        val at = spot.around(Vec(it.x, 0.0, it.z))
        val inView = at.z < 0 && abs(at.x) < -at.z * 1.1
        if (inView) points += when (it.kind) { Kind.HOUSE -> 0.9; Kind.TREE -> 0.7; Kind.BED -> 0.3; else -> 0.1 }
        // Under the leaves the light is gone, and so is the sky.
        if (it.kind == Kind.TREE && hypot(it.x - spot.x, it.z - spot.z) < Thing.CROWN + 0.5) points -= 1.0
    }
    return points + if (max(abs(spot.x), abs(spot.z)) <= PLOT / 2 - ELBOW_ROOM) 0.2 else 0.0
}

/** Where the eye goes in the first moment, in degrees to the right and up. */
private val VIEW = listOf(-40.0, -28.0, -14.0, 0.0, 14.0, 28.0, 40.0).flatMap { side -> listOf(-25.0, -12.0, 4.0, 20.0, 34.0).map { side to it } }

/** Nearer than this, in metres, a wall beside the player leaves no room to look past it. */
private const val ELBOW_WALL = 1.4

/** A wall nearer than this looks near, in metres, and more of them than this part of the view is too much. */
private const val CLOSE_BY = 5.0
private const val WALL_ENOUGH = 0.15

/** How far this [look] goes before a wall. Leaves do not count. */
private fun Garden.wallAhead(eye: Vec, look: Vec) =
    things
        .filter { it.kind != Kind.BED && it.kind != Kind.TREE }
        .minOfOrNull { it.reach(eye, look, it.halfX, it.halfZ, it.kind.height) } ?: Double.MAX_VALUE

/** Whether this [look] ends in the sky or on the ground. */
private fun Garden.isOpen(eye: Vec, look: Vec) = things.none { it.shades(eye, look) }

/** How bright it is where the player's [look] ends. Nothing dulls a view more than a wall in the shade. */
private fun Garden.glow(eye: Vec, look: Vec, light: Vec): Double {
    val hits = things.filter { it.kind != Kind.BED && it.shades(eye, look) }
    val wall = hits.filter { it.kind != Kind.TREE }.minByOrNull { it.reach(eye, look, it.halfX, it.halfZ, it.kind.height) }
    if (wall != null) {
        val far = wall.reach(eye, look, wall.halfX, wall.halfZ, wall.kind.height)
        return if (isLit(eye + look * (far - 0.02), light)) 1.1 else -0.9
    }
    if (hits.isNotEmpty()) return 0.6
    if (look.y >= 0) return 0.9
    return if (isLit(eye + look * (eye.y / -look.y), light)) 1.0 else 0.35
}

/** How high the plants of this crop stand when they are well, in metres. */
val Crop.tall
    get() =
        when (this) {
            Crop.SUNFLOWER -> 1.8
            Crop.TOMATO -> 1.25
            Crop.MINT -> 0.75
            else -> 0.5
        }

/** A part of what the player sees from where they stand, in radians to the right and up. */
data class Patch(val left: Double, val right: Double, val low: Double, val high: Double) {
    fun overlaps(o: Patch) = left < o.right && o.left < right && low < o.high && o.low < high
}

/** Everything between the ground around [bed] and the tips of its plants, for eyes [high] metres above that ground. */
fun Spot.patchOf(bed: Thing, high: Double = EYE_HEIGHT): Patch {
    val corners =
        listOf(-1, 1).flatMap { u -> listOf(-1, 1).map { v -> around(Vec(bed.x + u * bed.halfX, 0.0, bed.z + v * bed.halfZ)) } }
    val middle = around(Vec(bed.x, 0.0, bed.z)).let { atan2(it.x, -it.z) }
    // Measured from the middle, or a bed right behind the player would seem to go all the way round.
    val sides = corners.map { middle + ((atan2(it.x, -it.z) - middle) / PI * 180 + 540).mod(360.0).minus(180) * PI / 180 }
    val far = corners.map { hypot(it.x, it.z).coerceAtLeast(0.3) }
    val top = (bed.crop?.tall ?: 0.3) - high
    return Patch(sides.min(), sides.max(), atan2(-high, far.min()), atan2(top, if (top < 0) far.max() else far.min()))
}

/** The half width and half height of the sign of a bed, as the player sees it, in radians. */
const val SIGN_HALF_WIDE = 0.18
const val SIGN_HALF_HIGH = 0.055

/**
 * How far before the middle of the stage the player's eyes are on arrival, in metres. Measured in the emulator, on four
 * points of garden 6 and three of garden 12: they fit to 4 dots of 1100 with the eyes 20 cm ahead. What is near is
 * seen further to the side from there. A headset may do otherwise, so all this also has to be right from the middle.
 */
const val HEAD_AHEAD = 0.2

/** Places where the eyes may be, so many metres before the middle of the stage. */
private val HEADS = listOf(0.0, HEAD_AHEAD / 2, HEAD_AHEAD)

/**
 * How far to the side something has to be seen, in degrees. One eye in the emulator sees 39.6 to every side, also up and
 * down: its picture is a square. Measured on five corners of garden 1, which fit to 11 dots of 1100.
 */
const val IN_VIEW = 37.0

/** How far from the middle of that square a page may reach for whoever looks level, as a part of its distance. Its edge is at 0.83. */
val IN_SQUARE = tan(Math.toRadians(36.5))

/** The page with the hour is within reach of a hand, this far from the eyes. */
const val CONTROL_AWAY = 0.85

/** How many times larger it is than its dots make it. Its smallest words look as large as those beside the table. */
const val CONTROL_LARGER = 0.8

/** Half its width and half its height, in metres: a strip as narrow as its buttons. */
const val CONTROL_HALF_WIDE = 216 / DOTS_PER_METRE * CONTROL_LARGER / 2
const val CONTROL_HALF_HIGH = 332 / DOTS_PER_METRE * CONTROL_LARGER / 2

/** Where it is best seen, in degrees: so low that it is out of the way ahead, and so high that all of it is in view. */
private const val LOW = -23
private val LOW_ENOUGH = -28..-15

/** The eyes in the emulator are a little higher and further on than reckoned, in metres. From there, the page with the hour keeps a margin to the edge of that square. */
private val EYES_FOUND = Vec(0.0, 0.04, -0.07)
private val PAGE_IN_SQUARE = tan(Math.toRadians(37.8))
private const val ASIDE = 20

private fun controlCorners(control: Pair<Double, Double>): List<Vec> {
    val (side, up) = control
    val right = Vec(cos(side), 0.0, sin(side)) * CONTROL_HALF_WIDE
    val top = Vec(-sin(up) * sin(side), cos(up), sin(up) * cos(side)) * CONTROL_HALF_HIGH
    return listOf(-1.0, 1.0).flatMap { u -> listOf(-1.0, 1.0).map { v -> controlAt(control) + right * u + top * v } }
}

/** Whether whoever looks level sees all of a plate with these [corners] in a square picture, with their eyes [ahead] metres before the middle of the stage. */
fun inSquare(corners: List<Vec>, ahead: Double = HEAD_AHEAD, part: Double = IN_SQUARE) =
    corners.all { (-it.z - ahead).let { far -> far > 0 && abs(it.x) <= part * far && abs(it.y - EYE_HEIGHT) <= part * far } }

/** What is taken up by a plate with these [corners], for eyes [ahead] metres before the middle of the stage. */
private fun patchOf(corners: List<Vec>, ahead: Double): Patch {
    val sides = corners.map { atan2(it.x, -it.z - ahead) }
    val ups = corners.map { atan2(it.y - EYE_HEIGHT, hypot(it.x, it.z + ahead)) }
    return Patch(sides.min(), sides.max(), ups.min(), ups.max())
}

/** Where the middle of the page is, around the player's feet, that is seen at [control] on arrival. */
fun controlAt(control: Pair<Double, Double>): Vec {
    val (side, up) = control
    val flat = CONTROL_AWAY * cos(up)
    return Vec(flat * sin(side), EYE_HEIGHT + CONTROL_AWAY * sin(up), -flat * cos(side) - HEAD_AHEAD)
}

/** What the page hides that is seen at [control] on arrival, for eyes [ahead] metres before the middle of the stage. */
fun controlPatch(control: Pair<Double, Double>, ahead: Double = HEAD_AHEAD): Patch = patchOf(controlCorners(control), ahead)

/** The player so many metres further on in the direction of the first look. */
private fun Spot.onwards(ahead: Double) = copy(x = x + lookX * ahead, z = z + lookZ * ahead)

/**
 * Where the page with the hour is seen on arrival, in radians to the right and up: at the side of the way ahead and
 * below it, but all of it in the first look. It never hides a bed, and never the sun, which is not that low.
 */
fun Garden.controlLook(spot: Spot): Pair<Double, Double> {
    val taken = HEADS.map { ahead -> spot.onwards(ahead).let { eyes -> beds.map { eyes.patchOf(it) } } }
    return (ASIDE..36).flatMap { listOf(it, -it) }
        .flatMap { side -> LOW_ENOUGH.map { side to it } }
        .minBy { (side, up) ->
            val look = Math.toRadians(side.toDouble()) to Math.toRadians(up.toDouble())
            val pages = HEADS.map { controlPatch(look, it) }
            val hidden = pages.zip(taken).sumOf { (page, beds) -> beds.count { it.overlaps(page) } }
            val corners = controlCorners(look)
            val cut = !inSquare(corners)
            val atEdge = !inSquare(corners.map { it - EYES_FOUND }, part = PAGE_IN_SQUARE)
            (if (cut) 10_000.0 else 0.0) + (if (atEdge) 400.0 else 0.0) + hidden * 1000 + abs(side) + abs(up - LOW) * 1.5
        }
        .let { (side, up) -> Math.toRadians(side.toDouble()) to Math.toRadians(up.toDouble()) }
}

/** What the models have around the simple shapes that the rules know: shutters, eaves, roots, in metres. */
private const val AROUND_MODEL = 0.15

/** How far before the place beside its bed a sign may hang, as a part of the way there, when something is in between. */
private val NEARER = listOf(1.0, 0.8, 0.6)

/** No sign hangs nearer than this, in metres: there it would seem larger than it is reckoned here. */
private const val SIGN_NEAREST = 1.45

/** How far away and how high the sign of a bed may hang that cannot be seen: before what hides it, in metres, and never in the sky, in radians. */
private val BEFORE = listOf(4.0, 3.2, 2.6, 2.0, SIGN_NEAREST)
private val NEVER_IN_THE_SKY = -0.24..0.03

/** What the player at [spot] has before [bed], so that neither its soil nor its plants are seen. Null if they see some of it. */
fun Garden.behind(spot: Spot, bed: Thing): Kind? {
    val eye = Vec(spot.x, EYE_HEIGHT, spot.z)
    val points = bed.bedPoints().flatMap { listOf(it + Vec(0.0, 0.1, 0.0), it + Vec(0.0, bed.crop?.tall ?: 0.3, 0.0)) }
    if (points.any { at -> (at - eye).let { way -> things.none { it.reachOfModel(eye, way.unit()) < sqrt(way dot way) && it.kind != Kind.BED } } }) return null
    val way = (Vec(bed.x, 0.5, bed.z) - eye).unit()
    return things.filter { it.kind != Kind.BED }.minByOrNull { it.reachOfModel(eye, way) }?.kind
}

/**
 * Where the sign of each bed stands, around the player's feet: beside its bed as they see it, before what would
 * hide it there, or above it. Never in front of any bed, another sign or the page with the hour at [control], and
 * never behind a thing or one of the [props] around the plot.
 */
fun Garden.signPlaces(spot: Spot, control: Pair<Double, Double>, props: List<PropAt> = emptyList()): Map<String, Vec> {
    val patches = beds.map { spot.patchOf(it) }
    val edge = Math.toRadians(IN_VIEW)
    val taken = (patches + HEADS.map { controlPatch(control, it) }).toMutableList()
    return beds.mapIndexed { i, bed ->
        val own = patches[i]
        val far = hypot(bed.x - spot.x, bed.z - spot.z)
        val middle = (own.left + own.right) / 2
        val above = own.high + SIGN_HALF_HIGH + 0.03
        fun place(look: Pair<Double, Double>, away: Double) =
            Vec(sin(look.first) * away, EYE_HEIGHT + tan(look.second) * away, -cos(look.first) * away)
        fun patch(look: Pair<Double, Double>) =
            Patch(look.first - SIGN_HALF_WIDE, look.first + SIGN_HALF_WIDE, look.second - SIGN_HALF_HIGH, look.second + SIGN_HALF_HIGH)
        val low = atan2(0.55 - EYE_HEIGHT, far)
        val beside = SIGN_HALF_WIDE + 0.03
        val ways = NEARER.map { it * far }.filter { it == far || it >= SIGN_NEAREST }
        fun tries(looks: List<Pair<Double, Double>>) =
            looks.filter { look -> taken.none { it.overlaps(patch(look)) } }.flatMap { look -> ways.map { look to it } }
        fun seen(look: Pair<Double, Double>, away: Double) =
            // From its left end to its right end, and from its foot to its top. A watering can is not wide.
            (-5..5).all { u ->
                (-1..1).all { v ->
                    val end = place(look.first + u / 5.0 * SIGN_HALF_WIDE to look.second + v * SIGN_HALF_HIGH, away)
                    !hidden(spot, end, props)
                }
            }
        // One that the edge of the first look cuts through is worse than one further from its bed.
        fun whole(look: Pair<Double, Double>) = abs(abs(look.first) - edge) > SIGN_HALF_WIDE
        val besides = tries(listOf(0.0, 0.08, 0.16).flatMap { up -> listOf(own.left - beside to low + up, own.right + beside to low + up) })
        val others = tries(
            (0..5).map { middle to above + it * 0.06 } +
                // A crowd of beds: the free place nearest to its own.
                (-20..20).flatMap { i -> (-4..14).map { j -> middle + i * 0.08 to j * 0.06 } }
                    .sortedBy { (side, up) -> hypot(side - middle, up - above) }
        )
        // Nobody looks for a bed above the roof that hides it: its sign hangs before the wall, on the way to it.
        val before =
            if (behind(spot, bed) == null) emptyList()
            else (-25..25).flatMap { i -> (-6..2).map { j -> middle + i * 0.04 to j * 0.04 } }
                .filter { it.second - SIGN_HALF_HIGH >= NEVER_IN_THE_SKY.start && it.second + SIGN_HALF_HIGH <= NEVER_IN_THE_SKY.endInclusive + SIGN_HALF_HIGH }
                .sortedBy { (side, up) -> hypot(side - middle, up + 0.08) }
                .filter { look -> taken.none { it.overlaps(patch(look)) } }
                .flatMap { look -> BEFORE.filter { it < far }.map { look to it } }
        val best =
            before.firstOrNull { (look, away) -> whole(look) && seen(look, away) } ?: besides.firstOrNull { (look, away) -> whole(look) && seen(look, away) }
                ?: others.firstOrNull { (look, away) -> whole(look) && seen(look, away) }
                ?: (besides + others).firstOrNull { (look, away) -> seen(look, away) }
                ?: ((middle to 0.9) to far)
        taken += patch(best.first)
        bed.id to place(best.first, best.second)
    }
        .toMap()
}

/** Whether anything is drawn between the player at [spot] and [at], a place around their feet, or right behind it. */
fun Garden.hidden(spot: Spot, at: Vec, props: List<PropAt>): Boolean =
    HEADS.any { ahead ->
        val eye = spot.onwards(ahead).let { Vec(it.x, EYE_HEIGHT, it.z) }
        val way = Vec(spot.x, 0.0, spot.z) + spot.toGarden(at) - eye
        val ray = way.unit()
        val far = sqrt(way dot way) + AROUND_MODEL
        things.any { it.kind != Kind.BED && it.reachOfModel(eye, ray) < far } || props.any { it.reach(eye, ray) < far }
    }

/** How far a look from [eye] along [ray] goes before this, as it is drawn. A bed lies too low to be in the way. */
private fun Thing.reachOfModel(eye: Vec, ray: Vec): Double {
    if (kind != Kind.TREE) return reach(eye, ray, halfX + AROUND_MODEL, halfZ + AROUND_MODEL, kind.height + AROUND_MODEL)
    val trunk = reach(eye, ray, Thing.TRUNK + AROUND_MODEL, Thing.TRUNK + AROUND_MODEL, Thing.CROWN_HEIGHT)
    return minOf(trunk, crossed(eye, ray)?.start ?: Double.MAX_VALUE)
}

/** The same for what stands around the plot, with whoever sleeps on it. */
private fun PropAt.reach(eye: Vec, ray: Vec) = Thing("", Kind.BED, x, z).reach(eye, ray, halfX, halfZ, prop.height)

/** Where to turn to see the sun, in words, for a player who looks ahead from here. Null when they see it already. */
fun Spot.wayToSun(direction: Vec): String? {
    // At sunrise and sunset it stands on the horizon, give or take a rounding.
    if (direction.y < -0.01) return "The sun is below the horizon"
    val at = around(direction + Vec(x, 0.0, z))
    val side = Math.toDegrees(atan2(at.x, -at.z))
    val up = Math.toDegrees(asin(at.y.coerceIn(-1.0, 1.0)))
    val hand = if (side < 0) "left" else "right"
    return when {
        up > 65 -> "The sun is high above you"
        abs(side) > 150 -> "The sun is right behind you"
        abs(side) > 105 -> "Sun behind you, on the $hand"
        abs(side) > 35 -> "The sun is on your $hand"
        up > 32 -> "The sun is ahead, higher up"
        else -> null
    }
}

/** From a trunk to whoever wants to be in its shade, in metres: the chair is between them, and the leaves begin over their head. */
private const val UNDER_LEAVES = 0.75

/** Whether a player at [spot] still has room to stand and to look around when this stands here. */
fun Thing.leavesRoom(spot: Spot) =
    distance(spot.x, spot.z) >=
        when (kind) {
            Kind.BED -> ELBOW_ROOM
            // Its lowest leaves hang about the head.
            Kind.TREE -> if (spot.underLeaves) UNDER_LEAVES else 1.2
            else -> CLEAR_AROUND
        }

/** What [landing] says, and also no when the thing would stand on the player at [spot]. */
fun Garden.landingBeside(spot: Spot, id: String, x: Double, z: Double) = landing(id, x, z).let { it.copy(free = it.free && it.thing.leavesRoom(spot)) }

/** The same for a quarter turn. */
fun Garden.turningBeside(spot: Spot, id: String) = turning(id).let { it.copy(free = it.free && it.thing.leavesRoom(spot)) }

/** Those of [props] that would shade a bed of this garden on any date of [suns], which the rules do not know about. */
fun Garden.spoiledBy(props: List<PropAt>, vararg suns: Sun): List<PropAt> {
    val rays = suns.flatMap { sun -> sun.moments().map { it.second } }
    val ground = beds.flatMap { it.bedPoints() }
    return props.filter { prop -> rays.any { ray -> ground.any { prop.hides(it, ray) } } }
}

/** As flat as a hand may point at the ground, in degrees below the horizon. That is some 13 m away. */
private const val FLATTEST = 7.0
private const val STEEPEST = 85.0

/** So far below the eyes something has to be taken to be pulled along like a cloth on a table, in metres. */
private const val WELL_BELOW = 0.5

/**
 * Carries a thing over the ground for a hand that points at it from afar: what was taken stays under the hand. A roof
 * is no cloth on a table, though. A look at it hardly meets its height, or never, so a hand that goes up or down there
 * pushes and pulls as if it had the [foot] of the thing. All places are around the player's own place. Their [eyes] are
 * over it, unless they have walked.
 */
class GroundAim(private val foot: Vec, private val grabbed: Vec, private val eyes: Vec = Vec(0.0, EYE_HEIGHT, 0.0)) {
    private val up = upOf(foot)
    private val below = eyes.y - grabbed.y

    /** Where the foot of the thing goes when the hand points at [now]. */
    fun at(now: Vec): Vec {
        if (below > WELL_BELOW) return foot + level(now) - level(grabbed)
        val farther = groundAt(up + upOf(now) - upOf(grabbed)) / groundAt(up)
        val to = sideOf(now)
        val far = flat(grabbed) * farther
        return foot + Vec(sin(to) * far - (grabbed.x - eyes.x), 0.0, -cos(to) * far - (grabbed.z - eyes.z))
    }

    /** Where the look to [v] meets the height at which the thing was taken. */
    private fun level(v: Vec): Vec {
        val down = (-upOf(v)).coerceIn(Math.toRadians(FLATTEST), Math.toRadians(STEEPEST))
        val far = below / tan(down)
        return Vec(sin(sideOf(v)) * far, 0.0, -cos(sideOf(v)) * far)
    }

    private fun sideOf(v: Vec) = atan2(v.x - eyes.x, -(v.z - eyes.z))

    private fun upOf(v: Vec) = atan2(v.y - eyes.y, flat(v))

    /** How far away a look [up], or rather down, meets the ground. */
    private fun groundAt(up: Double) = eyes.y / tan((-up).coerceIn(Math.toRadians(FLATTEST), Math.toRadians(STEEPEST)))

    /** How far away this is over the ground. */
    private fun flat(v: Vec) = hypot(v.x - eyes.x, v.z - eyes.z)
}

/**
 * Whether the garden may be put back to [before] while the player stands at [spot]: nothing may come down on them,
 * and nothing may come or go, because only the table can build a garden.
 */
fun Garden.canGoBackTo(before: Garden, spot: Spot): Boolean {
    if (before.things.map { it.id }.toSet() != things.map { it.id }.toSet()) return false
    return before.things.all { it in things || it.leavesRoom(spot) }
}
