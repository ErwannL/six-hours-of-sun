package com.erwannl.sixhours

import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.ModelEntity
import com.pico.spatial.core.ecs.resource.BlendingMode
import com.pico.spatial.core.ecs.resource.Material
import com.pico.spatial.core.ecs.resource.MeshModel
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Vector2
import com.pico.spatial.core.math.Vector3
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import sixhours.Beam
import sixhours.Garden
import sixhours.Kind
import sixhours.Thieves
import sixhours.Thing
import sixhours.Vec
import sixhours.ribbonTurn
import sixhours.skyEnd

/** The rays of a day, at most. There are fewer than this many hours to draw: see [HOURS_DRAWN]. */
private const val STRANDS = 18
private const val HOURS_DRAWN = 12

/** The widths of a ray in the sun, one in the shade, and the one of this very hour, in metres on the table. */
private const val SUNNY = 0.0060f * DRAWN
private const val SHADY = 0.0036f * DRAWN
private const val NOW = 0.0110f * DRAWN

/** How rays look, and where they end. The measures are those of the table, also in the full-size garden. */
abstract class RayLook(
    /** How thick they are, as a part of what is right for the table. */
    val thick: Float,
    /** The colour of the shade, and how strong each of its layers is. */
    val shade: Int,
    val shadeOpacity: Float,
    /** The colour of the light, how strong each layer of it is, and of the light of this hour, and how much thicker it is than the shade. */
    val light: Int,
    val lightOpacity: Float,
    val nowOpacity: Float,
    val lightThick: Float,
    /** How many sparks run down the light, how large they are, and over what length. */
    val sparks: Int,
    val spark: Float,
    val sparkRun: Float,
    /** How much lower than on the table the line around a thief lies, and how strong it is. */
    val lineDrop: Float,
    val lineOpacity: Float,
    /**
     * Whether the light is only a haze, and the line around a thief a soft shade at its foot. Seen from near, the bright
     * thread in the one looks like a wire, and the other like a pipe in the grass.
     */
    val haze: Boolean = false,
) {
    /** Where the light ends that comes to [from] along [way]. */
    abstract fun light(garden: Garden, from: Vec, way: Vec): Vec

    /** From where to where the shade behind a thief is drawn. */
    open fun shade(from: Vec, stop: Vec) = from to stop
}

/** On the table the light leans over to the little sun. */
private object OnTheTable :
    RayLook(
        1f, 0x34465A, 0.042f, light = 0xFFD890, lightOpacity = 0.06f, nowOpacity = 0.075f, lightThick = 1f,
        sparks = 3, spark = 0.0019f, sparkRun = Float.MAX_VALUE, lineDrop = 0f, lineOpacity = 0.11f,
    ) {
    override fun light(garden: Garden, from: Vec, way: Vec) = garden.skyEnd(from, way)
}

/** The most things that are marked and get a name at once. */
const val THIEVES = 3

/**
 * The light of one bed: a golden ray for each hour it is in the sun, and for the hours in the shade a cool one
 * that stops at the thing in between. The ray of the hour on show is the strongest, with sparks running down it.
 *
 * Everything is made once and moved from then on. Once the rays have settled only the sparks still move.
 */
class Rays(table: Entity, private val look: RayLook = OnTheTable) {
    private val gold = veil(look.light, look.lightOpacity)
    private val bright = veil(0xFFDC98, look.nowOpacity)
    private val cool = veil(look.shade, look.shadeOpacity)
    private val moon = veil(if (look.haze) DIM else MOON, look.lineOpacity)
    private val spark = shining(0xFFF0B4)
    private val entity = Entity()

    private val open = if (look.haze) kept("haze ray") { rayShape(WITHOUT_THREAD).mesh() } else kept("open ray") { rayShape(THREAD).mesh() }
    private val stopped = kept("shade ray") { shadeShape().mesh() }
    private val sunny = List(STRANDS) { Strand(ModelEntity(open, gold)) }
    private val shady = List(STRANDS) { Strand(ModelEntity(stopped, cool)) }

    /** The light of this hour, and the shade behind the thing that stops it. */
    private val nowLight = Strand(ModelEntity(open, bright))
    private val nowShade = Strand(ModelEntity(stopped, cool))
    private val strands = sunny + shady + nowLight + nowShade
    private val drop = (look.spark * DRAWN).let { size -> kept("ball $size") { MeshResource.createSphere(size) } }
    private val sparks = List(look.sparks) { ModelEntity(drop, spark) }

    private val glowing = List(THIEVES) { Glow() }

    private var thieves: Thieves? = null
    private var garden = Garden(emptyList())

    /** Each hour drawn, its light, and where that comes from. */
    private var samples = listOf<Triple<Double, Beam, Vec>>()
    private var nearHour = 1.0
    private var neverSets = false
    private var eye = Vec(0.0, 1.0, 1.0)
    private var time = 0f

    /** Whether there is anything to see or anything still going away. */
    private var alive = false

    init {
        table.addChild(entity)
        strands.forEach { entity.addChild(it.entity) }
        sparks.forEach { entity.addChild(it) }
        entity.shadows(casts = false, receives = false)
        (strands.map { it.entity } + sparks).forEach { it.enabled = false }
    }

    /** Shows the light of the bed that [thieves] is about. With null the rays go. */
    fun show(thieves: Thieves?, garden: Garden, hour: Double, neverSets: Boolean) {
        val fresh = this.thieves == null
        this.thieves = thieves
        this.neverSets = neverSets
        this.garden = garden
        if (thieves == null) {
            strands.forEach { it.go() }
            glowing.forEach { it.leave() }
            sparks.forEach { it.enabled = false }
            samples = listOf()
            return
        }
        alive = true
        val hours = thieves.samples(HOURS_DRAWN)
        nearHour = if (hours.size < 2) 1.0 else ((hours.last() - hours.first()) / (hours.size - 1)).coerceIn(0.5, 2.0)
        samples = hours.mapNotNull { h -> thieves.beam(h)?.let { Triple(h, it, look.light(garden, it.lit, it.way)) } }.take(STRANDS)
        // One after the other, from the morning to the evening, the first time.
        if (fresh) samples.indices.forEach { i ->
            sunny[i].wait(0.045f * i)
            shady[i].wait(0.045f * i)
        }
        val named = thieves.named
        glowing.forEachIndexed { i, glow ->
            val thing = named.getOrNull(i)?.let { id -> garden.things.firstOrNull { it.id == id } }
            if (thing == null) glow.leave() else glow.surround(thing)
        }
        showHour(hour)
    }

    /** The sun moves on, and with it the ray of the hour. */
    fun showHour(hour: Double) {
        val thieves = thieves ?: return
        for (i in 0 until STRANDS) {
            val sample = samples.getOrNull(i)
            if (sample == null) {
                sunny[i].go()
                shady[i].go()
                continue
            }
            val (at, beam, sky) = sample
            // The strong ray takes the place of the one it passes over.
            val apart = abs(at - hour).let { if (neverSets) minOf(it, 24 - it) else it }
            val share = (apart / nearHour * 1.6 - 0.3).coerceIn(0.0, 1.0).toFloat()
            if (beam.thief == null) sunny[i].aim(beam.from, sky, SUNNY * look.thick * look.lightThick * share) else sunny[i].go()
            if (beam.thief != null) shady[i].aim(look.shade(beam.from, beam.stop), SHADY * look.thick * share) else shady[i].go()
        }
        val beam = thieves.beam(hour)
        if (beam == null) {
            nowLight.go()
            nowShade.go()
            return
        }
        // The light comes as far as the thing, and behind it there is only shade.
        nowLight.aim(beam.lit, look.light(garden, beam.lit, beam.way), NOW * look.thick * look.lightThick)
        if (beam.thief != null) nowShade.aim(look.shade(beam.from, beam.stop), NOW * look.thick * 0.8f) else nowShade.go()
    }

    /** [eye] is where the player looks from, in metres from the middle of the plot, as seen from the garden. */
    fun tick(seconds: Float, eye: Vec) {
        if (!alive) return
        time += seconds
        val turned = eye != this.eye
        this.eye = eye
        var busy = thieves != null
        for (it in strands) if (it.tick(seconds, turned)) busy = true
        for (it in glowing) if (it.tick(seconds)) busy = true
        fadeLines()
        if (thieves != null) runSparks()
        alive = busy
    }

    private var lines = LINE_STEPS

    /** They come and go together, in a few steps: each one waits for the render thread. */
    private fun fadeLines() {
        val next = (glowing.maxOf { it.size } * LINE_STEPS + 0.5f).toInt()
        if (next == lines) return
        lines = next
        moon.setOpacity(look.lineOpacity * next / LINE_STEPS)
    }

    /** Down the ray to the bed, or as far as they get. */
    private fun runSparks() {
        val length = nowLight.length
        val shown = nowLight.settled && length > 0.03f * DRAWN
        // Down a long ray they come only the last part of the way, or they would rush past.
        val run = minOf(1f, look.sparkRun / length)
        for (i in sparks.indices) {
            val spark = sparks[i]
            if (spark.selfEnabled != shown) spark.enabled = shown
            if (!shown) continue
            val part = 1 - (time / 2.4f + i / sparks.size.toFloat()) % 1f
            spark.position = nowLight.at(part * run)
            // They come out of nothing in the sky and sink into the leaves.
            val size = minOf((1 - part) / 0.3f, part / 0.08f, 1f)
            spark.scale = Vector3(size, size, size)
        }
    }

    /** After the entities, which go with the table. */
    fun close() = listOf(gold, bright, cool, moon, spark).forEach { if (it.valid) it.close() }

    /** One ray, on its way from where it was to where it should be. */
    private inner class Strand(val entity: Entity) {
        // Six numbers: where it starts and where it ends.
        private val now = FloatArray(6)
        private val aim = FloatArray(6)
        private var width = 0f
        private var aimWidth = 0f
        private var delay = 0f
        var settled = true
            private set

        val length: Float
            get() {
                val x = now[3] - now[0]
                val y = now[4] - now[1]
                val z = now[5] - now[2]
                return sqrt(x * x + y * y + z * z)
            }

        fun wait(seconds: Float) {
            delay = seconds
        }

        fun aim(ends: Pair<Vec, Vec>, width: Float) = aim(ends.first, ends.second, width)

        fun aim(from: Vec, to: Vec, width: Float) {
            put(aim, 0, from)
            put(aim, 3, to)
            // A new one grows out of its foot, and never sweeps across the garden from an old place.
            if (this.width == 0f) for (i in 0..5) now[i] = aim[i % 3]
            aimWidth = width
            settled = false
        }

        fun go() {
            aimWidth = 0f
            delay = 0f
            if (width > 0f) settled = false
        }

        fun at(part: Float) =
            Vector3(now[0] + (now[3] - now[0]) * part, now[1] + (now[4] - now[1]) * part, now[2] + (now[5] - now[2]) * part)

        /** True while there is something to see. */
        fun tick(seconds: Float, turned: Boolean): Boolean {
            if (delay > 0f) {
                delay -= seconds
                return true
            }
            if (settled && !(turned && width > 0f)) return width > 0f
            if (!settled) move(seconds)
            draw()
            return width > 0f
        }

        private fun move(seconds: Float) {
            val pull = 1 - exp(-seconds * 8f)
            var left = 0f
            for (i in 0..5) {
                now[i] += (aim[i] - now[i]) * pull
                left += abs(aim[i] - now[i])
            }
            width += (aimWidth - width) * pull
            if (left < 3e-4f && abs(aimWidth - width) < 5e-5f || aimWidth == 0f && width < 2e-4f) {
                aim.copyInto(now)
                width = aimWidth
                settled = true
            }
        }

        private fun draw() {
            val length = length
            val shown = width > 0f && length > 1e-3f
            if (entity.selfEnabled != shown) entity.enabled = shown
            if (!shown) return
            val from = Vec(now[0].toDouble(), now[1].toDouble(), now[2].toDouble())
            val way = Vec(now[3].toDouble(), now[4].toDouble(), now[5].toDouble()) - from
            val turn = ribbonTurn(way.unit(), eye - from - way * 0.5)
            entity.position = from.metres()
            entity.quaternion = Quat(turn[0].toFloat(), turn[1].toFloat(), turn[2].toFloat(), turn[3].toFloat())
            entity.scale = Vector3(width, length, 1f)
        }

        private fun put(into: FloatArray, at: Int, spot: Vec) {
            into[at] = (spot.x * SCALE).toFloat()
            into[at + 1] = (spot.y * SCALE).toFloat()
            into[at + 2] = (spot.z * SCALE).toFloat()
        }
    }

    /** A thin cool line around the foot of a thief. */
    private inner class Glow {
        private val bodies = mutableMapOf<Kind, Entity>()
        private var body: Entity? = null
        private var thing: Thing? = null
        private var there = Vector3.ZERO
        var size = 0f
            private set
        private var wanted = 0f

        private fun footOf(thing: Thing) = Vec(thing.x, 0.0, thing.z).onTable() - Vector3(0f, look.lineDrop, 0f)

        fun surround(thing: Thing) {
            val before = this.thing
            val spot = footOf(thing)
            // Another thing: its own glow takes the place of the old one. The same thing takes its glow along.
            if (before?.id != thing.id || before.kind != thing.kind) {
                body?.enabled = false
                body = bodies.getOrPut(thing.kind) { body(thing.kind) }
                there = spot
                size = 0f
            }
            this.thing = thing
            body?.quaternion = aboutY(if (thing.turned) 90f else 0f)
            wanted = 1f
        }

        private fun body(kind: Kind) =
            ModelEntity(if (look.haze) kept("shade around $kind") { shadeAround(kind).mesh() } else kept("line around $kind") { lineShape(kind).mesh() }, moon).also {
                it.shadows(casts = false, receives = false)
                it.enabled = false
                entity.addChild(it)
            }

        fun leave() {
            wanted = 0f
        }

        fun tick(seconds: Float): Boolean {
            val thing = thing ?: return false
            val body = body ?: return false
            val spot = footOf(thing)
            if (size == wanted && spot == there) return size > 0f
            val pull = 1 - exp(-seconds * 9f)
            there += (spot - there) * pull
            if ((spot - there).length() < 1e-4f) there = spot
            size += (wanted - size) * pull
            if (abs(size - wanted) < 0.01f) size = wanted
            val shown = size > 0f
            if (body.selfEnabled != shown) body.enabled = shown
            if (shown) {
                body.position = there
                // It draws close around the thing.
                val wide = 1.1f - 0.1f * size
                body.scale = Vector3(wide, 1f, wide)
            }
            return shown
        }
    }
}

/** Thin colour, of which several layers lie over each other. The veil around the sun is made the same way. */
private fun veil(hex: Int, opacity: Float) =
    shining(hex, BlendingMode.TRANSPARENT).apply {
        setDepthWrite(false)
        setOpacity(opacity)
    }

private const val LINE_STEPS = 10

/** The light of the moon, for the line around a thief: pale, so that it shows on grass in the sun and in the shade. */
private const val MOON = 0xCCD8EA

/** The shade at the foot of a thief, for somebody who stands beside it. */
private const val DIM = 0x1C2E3A

private const val LAYERS = 9

/** Points and triangles, and the box around them. */
internal class ThinShape(val points: List<Vector3>, val triangles: List<Int>, val low: Vector3, val high: Vector3, val name: String) {
    /** A mesh without shading or picture. */
    fun mesh() =
        MeshResource.createWithMeshModel(
            MeshModel(
                positions = points,
                triangleIndices = triangles,
                normals = points.map { Vector3.UP },
                tangents = emptyList(),
                uv0 = points.map { Vector2(0f, 0f) },
            ),
            boxBetween(low, high),
            name,
        )
}

/** Half the width of the narrowest layer of a ray of light: a bright thread, or none. */
internal const val THREAD = 0.045f
internal const val WITHOUT_THREAD = 0.16f

/**
 * A ribbon one wide and one long, along +y, that is seen from both sides, like light in dusty air. It is made of thin
 * layers: together they are a fine bright thread, with half the width [core], in a faint wide haze, which has no edge
 * anywhere and no end. It is strong at the bed and thins out to a point.
 */
internal fun rayShape(core: Float): ThinShape {
    val points = mutableListOf<Vector3>()
    val triangles = mutableListOf<Int>()
    for (layer in 0 until LAYERS) {
        val part = layer / (LAYERS - 1f)
        val half = 0.5f * (1 - part).pow(1.7f) + core
        // The narrow layers reach further than the wide ones, at either end.
        val start = 0.10f * (1 - part)
        val end = 0.5f + 0.5f * part
        fun at(share: Float) = start + (end - start) * share
        val outline = listOf(0f to at(0f), 0.7f to at(0.10f), 1f to at(0.28f), 0.72f to at(0.62f), 0f to at(1f))
        val first = points.size
        for ((wide, along) in outline) {
            // A hair apart, for a renderer that is strict about depth.
            points += Vector3(-half * wide, along, layer * 2e-5f)
            points += Vector3(half * wide, along, layer * 2e-5f)
        }
        for (row in 0 until outline.lastIndex) {
            val a = first + row * 2
            triangles += listOf(a, a + 1, a + 3, a, a + 3, a + 2)
            triangles += listOf(a, a + 3, a + 1, a, a + 2, a + 3)
        }
    }
    return ThinShape(points, triangles, Vector3(-0.5f - core, 0f, -0.001f), Vector3(0.5f + core, 1f, 0.001f), "ray")
}

private const val SHADE_LAYERS = 7

/**
 * The same for the shade between a bed and its thief. It is equally dark from side to side, for what is darker in its middle
 * looks round, like a pipe. Its layers end one after the other: it comes out of the bed and is gone before the wall that
 * stops it, or it would seem to cut into it.
 */
internal fun shadeShape(): ThinShape {
    val points = mutableListOf<Vector3>()
    val triangles = mutableListOf<Int>()
    for (layer in 0 until SHADE_LAYERS) {
        val part = layer / (SHADE_LAYERS - 1f)
        val half = 0.5f - 0.16f * part
        val start = 0.02f + 0.26f * part
        val end = 0.96f - 0.30f * part
        val outline = listOf(0f to start, 1f to start + 0.12f, 1f to end - 0.12f, 0f to end)
        val first = points.size
        for ((wide, along) in outline) {
            points += Vector3(-half * wide, along, layer * 2e-5f)
            points += Vector3(half * wide, along, layer * 2e-5f)
        }
        for (row in 0 until outline.lastIndex) {
            val a = first + row * 2
            triangles += listOf(a, a + 1, a + 3, a, a + 3, a + 2)
            triangles += listOf(a, a + 3, a + 1, a, a + 2, a + 3)
        }
    }
    return ThinShape(points, triangles, Vector3(-0.5f, 0f, -0.001f), Vector3(0.5f, 1f, 0.001f), "shade")
}

private const val CORNER = 6

/** Above the blades of grass, and above the marks of a thing in hand, in metres on the table. */
private const val OVER_GRASS = 0.0104f * DRAWN

/** Rings around the foot of a [kind] of thing, and bands between them. */
private class Around(private val kind: Kind) {
    private val points = mutableListOf<Vector3>()
    private val triangles = mutableListOf<Int>()
    private val around = 4 * (CORNER + 1)

    // The crown of a tree is round.
    private val round = if (kind == Kind.TREE) kind.width / 2 else 0.05
    fun ring(out: Double, y: Float) {
        for (corner in 0 until 4) for (step in 0..CORNER) {
            val angle = PI / 2 * (corner + step / CORNER.toDouble())
            val x = (if (corner == 0 || corner == 3) 1 else -1) * (kind.width / 2 - round) + (round + out) * cos(angle)
            val z = (if (corner < 2) 1 else -1) * (kind.depth / 2 - round) + (round + out) * sin(angle)
            points += Vector3((x * SCALE).toFloat(), y, (z * SCALE).toFloat())
        }
    }
    fun band(low: Int, high: Int) {
        for (i in 0 until around) {
            val a = low + i
            val b = low + (i + 1) % around
            val c = high + i
            val d = high + (i + 1) % around
            triangles += listOf(a, b, d, a, d, c, a, d, b, a, c, d)
        }
    }

    /** A band over the lawn, from [out] to [far] metres away from the thing. */
    fun flat(out: Double, far: Double, y: Float) {
        val inner = points.size
        ring(out, y)
        ring(far, y)
        band(inner, inner + around)
    }

    fun shape(): ThinShape {
        val x = ((kind.width / 2 + 1) * SCALE).toFloat()
        val z = ((kind.depth / 2 + 1) * SCALE).toFloat()
        return ThinShape(points, triangles, Vector3(-x, 0f, -z), Vector3(x, 0.06f * DRAWN, z), "thief")
    }
}

/** How wide the line around a thief is, from its bright middle to its faint edges, in metres of the garden. */
private val LINE_WIDE = listOf(0.016, 0.024, 0.036, 0.055, 0.085, 0.13)

/**
 * A line on the lawn around the foot of a [kind] of thing. It keeps away from the walls, and before a house also from its
 * doorstep and the pots beside it.
 */
internal fun lineShape(kind: Kind) = Around(kind).run {
    val out = if (kind == Kind.HOUSE) 0.42 else 0.20
    LINE_WIDE.forEachIndexed { layer, wide -> flat(out - wide / 2, out + wide / 2, OVER_GRASS + layer * 4e-5f) }
    shape()
}

/** How far the shade around a thief reaches, in metres of the garden. */
private val SHADE_WIDE = listOf(0.10, 0.16, 0.23, 0.31, 0.40, 0.50)

/**
 * What a player at true size sees there instead: a flat shade on the grass that is darkest at the foot of the wall and fades
 * away from it, with no line in it. Under a tree it fills the place under the leaves.
 */
internal fun shadeAround(kind: Kind) = Around(kind).run {
    val from = if (kind == Kind.TREE) -1.3 else 0.02
    SHADE_WIDE.forEachIndexed { layer, wide -> flat(from, wide, OVER_GRASS + layer * 4e-5f) }
    shape()
}
