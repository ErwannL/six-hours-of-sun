package com.erwannl.sixhours

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.pico.spatial.core.ecs.resource.TextureResource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import sixhours.FULL_SUN
import sixhours.Garden
import sixhours.Kind
import sixhours.PLOT
import sixhours.Sun
import sixhours.SunMap
import sixhours.Thing

/** Half a centimetre to a dot: a blade of grass is one of them wide. */
const val FINEST = 2048

/**
 * The same painting with fewer dots, for a player who is in the garden already: to hand over the finest holds up the
 * headset for half a second. And one that is there at once, for the way in and for a shed that is being moved.
 */
const val FINE = 1024
const val QUICK = 512

/** The mower leaves a lane this wide, light one way and dark the other. */
private const val LANE = 0.53

/** From -1 in the dark lanes to 1 in the light ones. */
internal fun lane(x: Double) = (sin(x / LANE * PI) * 3).coerceIn(-1.0, 1.0).toFloat()

/** What a day in the shade and a day in the sun do to grass: cold and dark, or a little dry. One is the meadow. */
private val SHADE = floatArrayOf(0.60f, 0.78f, 0.80f)
private val BRIGHT = floatArrayOf(1.14f, 1.08f, 0.96f)

/** How much of a lighter patch red, green and blue get. */
private val YELLOW = floatArrayOf(1.5f, 1f, 0.3f)

/** Trodden earth and dead grass before the door. */
private val TRODDEN = intArrayOf(0x86, 0x74, 0x50)
private const val WORN = 0.72

/**
 * The lawn of the full-size garden from above, [dots] each way: the same grass as in the meadow ([grass],
 * a square of [side] dots that repeats), mown, tinted by the light each spot gets in a day, dark at the foot of things, and worn before the door.
 */
class Sward(private val grass: IntArray, private val side: Int, private val map: SunMap, private val garden: Garden, private val dots: Int = FINEST) {
    /** The light changes slowly, so it is worked out for squares of so many dots. */
    private val square = if (dots > FINE) 4 else 2
    private val squares = dots / square
    private val tint = IntArray(squares * 3)
    private val worn = IntArray(squares)
    private var known = -1

    /** Row [y] from the north, into [out]. */
    fun row(y: Int, out: IntArray) {
        if (y / square != known) light(y / square)
        val from = (y % side) * side
        for (x in 0 until dots) {
            val blade = grass[from + x % side]
            val s = x / square
            val earth = worn[s]
            var colour = 0xFF
            for (c in 0..2) {
                val green = ((blade shr (16 - 8 * c) and 0xFF) * tint[s * 3 + c]) shr 8
                colour = (colour shl 8) or (green + (((TRODDEN[c] - green) * earth) shr 8)).coerceIn(0, 255)
            }
            out[x] = colour
        }
    }

    private fun light(row: Int) {
        known = row
        val v = (row + 0.5) / squares
        for (s in 0 until squares) {
            val u = (s + 0.5) / squares
            val part = (map.between(u, v) / FULL_SUN).coerceIn(0.0, 1.0).toFloat()
            val x = (u - 0.5) * PLOT
            val z = (v - 0.5) * PLOT
            val lane = 1 + 0.045f * lane(x)
            val patch = patch(x, z).toFloat()
            val sky = 1 - garden.nook(x, z).toFloat()
            // A dry patch is yellow before it is light, so blue has no part in it.
            for (c in 0..2) tint[s * 3 + c] = ((SHADE[c] + (BRIGHT[c] - SHADE[c]) * part) * (lane + patch * YELLOW[c]) * sky * 256).toInt()
            worn[s] = (garden.wear(x, z) * 256).toInt()
        }
    }

    /** Paints the rows [from] until [until] into [picture]. It has a [rest] now and then, for as long as that takes. */
    suspend fun paint(picture: Bitmap, from: Int, until: Int, rest: suspend () -> Unit) {
        val row = IntArray(dots)
        for (y in from until until) {
            if (y % ROWS == 0) rest()
            row(y, row)
            picture.setPixels(row, 0, dots, 0, y, dots, 1)
        }
    }
}

/** So many rows are painted before a rest. */
private const val ROWS = 32

/** As many strips of lawn are painted side by side. */
private const val STRIPS = 4

/** Paints the lawn of the full-size garden again and again, as things are moved on it. */
class Greenkeeper(context: Context) {
    private val coarse = Lawn(context.picture("turf.png"))

    /** The grass as the table has it. */
    val turf
        get() = coarse.grass
    private val side: Int
    private val dots: IntArray

    init {
        // Only its dots are kept, not the picture they came from.
        val grass = context.picture("grass.jpg")
        side = grass.width
        dots = IntArray(side * side).also { grass.getPixels(it, 0, side, 0, 0, side, side) }
        grass.recycle()
    }

    private val half by lazy { halved(dots, side) }
    private val quarter by lazy { halved(half, side / 2) }

    /** The same lanes, patches and worn places in the same colours, and only its blades are blurred. */
    suspend fun quickly(garden: Garden, map: SunMap) = paint(garden, map, QUICK)

    suspend fun paint(garden: Garden, map: SunMap, wide: Int = FINEST, rest: suspend () -> Unit = {}): Bitmap {
        val picture = Bitmap.createBitmap(wide, wide, Bitmap.Config.ARGB_8888)
        val grass = if (wide == FINEST) dots else if (wide == FINE) half else quarter
        coroutineScope {
            for (strip in 0 until STRIPS) {
                launch(Dispatchers.Default) {
                    Sward(grass, side * wide / FINEST, map, garden, wide).paint(picture, wide * strip / STRIPS, wide * (strip + 1) / STRIPS, rest)
                }
            }
        }
        return picture
    }

    private fun Context.picture(name: String) = assets.open("models/$name").use { BitmapFactory.decodeStream(it) }
}

/** A square picture of [side] dots each way with half as many, each the mean of four. */
internal fun halved(dots: IntArray, side: Int): IntArray {
    val half = side / 2
    return IntArray(half * half) { i ->
        val at = (i / half) * 2 * side + (i % half) * 2
        var colour = 0xFF
        for (shift in listOf(16, 8, 0)) {
            fun part(dot: Int) = dot shr shift and 0xFF
            colour = (colour shl 8) or ((part(dots[at]) + part(dots[at + 1]) + part(dots[at + side]) + part(dots[at + side + 1]) + 2) / 4)
        }
        colour
    }
}

/** The light of the last garden that was asked for. It takes long to work out, both gardens need the same, and no bed changes it. */
class LightKept {
    @Volatile private var last: Triple<List<Thing>, Sun, SunMap>? = null

    /** Whoever asks while it is worked out waits for that, rather than doing the same once more. */
    @Synchronized
    fun of(garden: Garden, sun: Sun): SunMap =
        last?.takeIf { it.first == garden.casting && it.second === sun }?.third
            ?: SunMap(garden, sun).also { last = Triple(garden.casting, sun, it) }
}

/**
 * The fine picture of a lawn as the headset has it: four million dots, and seconds of work. Every visit to the same
 * garden shows the same one. It goes when there is a [newer] one and nobody shows it any more. Main thread only.
 */
class FineLawn(val garden: Garden, val sun: Sun, val texture: TextureResource, val wide: Int) {
    private var shown = 0
    private var old = false

    fun show() {
        shown++
    }

    fun hide() {
        shown--
        tidyUp()
    }

    fun newer() {
        old = true
        tidyUp()
    }

    private fun tidyUp() {
        if (old && shown <= 0 && texture.valid) texture.close()
    }
}

/** Both lawns, painted before anybody asks. The fine one of the full-size garden takes seconds, so the last is kept. */
class LawnAhead {

    private val oneAtATime = Mutex()
    private val oneKeeper = Mutex()
    private var keeper: Greenkeeper? = null
    private var last: FineLawn? = null
    private var small: Lawn? = null
    private val oneSmall = Mutex()

    /** Whoever needs the quick picture does not wait until a fine one is painted. */
    suspend fun keeper(context: Context) = oneKeeper.withLock { keeper ?: withContext(Dispatchers.Default) { Greenkeeper(context) }.also { keeper = it } }

    /** For the table, which needs nothing else from here. */
    suspend fun onTable(context: Context): Lawn =
        oneSmall.withLock {
            small ?: withContext(Dispatchers.IO) { context.assets.open("models/turf.png").use { Lawn(BitmapFactory.decodeStream(it)) } }.also { small = it }
        }

    private val shades = Ahead<Pair<Garden, Sun>, List<Bitmap>>()

    /** The pictures of the first garden's shade, made while its box is still on its way. */
    suspend fun shadeAhead(context: Context, garden: Garden, sun: Sun) =
        shades.make(garden to sun) {
            val steps = Steps("the first lawn")
            onTable(context).let { withContext(Dispatchers.Default) { it.paintShade(Visit.light.of(garden, sun), garden, sun) } }.also { steps.done("painted") }
        }

    /** The same for the table, which needs them once. */
    suspend fun shade(lawn: Lawn, garden: Garden, sun: Sun): List<Bitmap> =
        shades.take(garden to sun) ?: withContext(Dispatchers.Default) { lawn.paintShade(Visit.light.of(garden, sun), garden, sun) }

    /** The one for [garden] on the day of [sun], if it is there already. Beds cast no shadow: they may have moved since. */
    fun ready(garden: Garden, sun: Sun) = last?.takeIf { it.garden.casting == garden.casting && it.sun === sun && it.texture.valid }

    /**
     * The same, painted now if it is not, or has fewer dots than are [wide]. That is asked again before the headset gets
     * it: somebody may have stepped into the garden meanwhile, and the finest would hold them up for half a second. It
     * [rest]s when that is wanted, between two rows and before it is handed over.
     */
    suspend fun paint(context: Context, garden: Garden, sun: Sun, wide: () -> Int, rest: suspend () -> Unit): FineLawn =
        oneAtATime.withLock {
            ready(garden, sun)?.let { if (it.wide >= wide()) return it }
            val keeper = keeper(context)
            val dots = wide()
            val painted = withContext(Dispatchers.Default) { keeper.paint(garden, Visit.light.of(garden, sun), dots, rest) }
            rest()
            val most = wide()
            val picture = if (most >= dots) painted else withContext(Dispatchers.Default) { Bitmap.createScaledBitmap(painted, most, most, true) }.also { if (it !== painted) painted.recycle() }
            // To copy it takes seconds too.
            val texture = notLost { TextureResource.create(picture) }
            texture.toGlobal()
            last?.newer()
            FineLawn(garden, sun, texture, picture.width).also { last = it }
        }
}

/** From 0, whole grass, to [WORN], where everybody treads: before the two doors of a house. */
fun Garden.wear(x: Double, z: Double): Double {
    val house = things.firstOrNull { it.kind == Kind.HOUSE } ?: return 0.0
    val (along, across) = if (house.turned) z - house.z to x - house.x else x - house.x to z - house.z
    val out = abs(across) - house.kind.depth / 2
    if (out < -0.1 || out > 2.0) return 0.0
    // Nobody walks in a straight line, and grass does not die in one.
    val ragged = 0.13 * sin(x * 7.3 + cos(z * 5.1) * 2) + 0.09 * sin(z * 13.7 + x * 11.9)
    val far = abs(along) / (0.75 + 0.2 * out) + ragged
    val aside = 1 - smooth(far, 0.35, 1.1)
    return WORN * aside * (1 - smooth(out + ragged, 0.4, 1.7))
}

private fun smooth(x: Double, from: Double, to: Double): Double {
    val t = ((x - from) / (to - from)).coerceIn(0.0, 1.0)
    return t * t * (3 - 2 * t)
}
