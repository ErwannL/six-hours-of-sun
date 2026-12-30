package com.erwannl.sixhours

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import com.pico.spatial.core.ecs.DirectionalLightComponent
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.ImageBasedLightSource
import com.pico.spatial.core.ecs.LoadType
import com.pico.spatial.core.ecs.ModelEntity
import com.pico.spatial.core.ecs.StageEnvironmentLightingComponent
import com.pico.spatial.core.ecs.light.ShadowProjectionType
import com.pico.spatial.core.ecs.resource.BlendingMode
import com.pico.spatial.core.ecs.resource.ImageBasedLightingGenerationOption
import com.pico.spatial.core.ecs.resource.MeshModel
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.ecs.resource.ResourceLoadingException
import com.pico.spatial.core.ecs.resource.TextureResource
import com.pico.spatial.core.ecs.resource.UnlitMaterial
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.Vector2
import com.pico.spatial.core.math.Vector3
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import sixhours.CLOUDS_BY_A_HAIR
import sixhours.Hair
import sixhours.InTurn
import sixhours.Vec
import sixhours.daylight
import sixhours.haloColour
import sixhours.nightfall
import sixhours.sameAir
import sixhours.skyColour
import sixhours.sunHalo

/** Far enough to look endless, and beyond the hills of models/sky.py, which end 78 m from the plot. */
private const val SKY = 100f
private const val CLOUDS = 98f

/** The square of light around the sun must not cut through the clouds: its corners are at 95 m. */
private const val SUN_AWAY = 88.0

/** Five times as wide as the real sun. At its true half degree it looks like a dot in a headset. */
private const val SUN_SIZE = 2f

/** The light around it is some thirty degrees wide, and as good as gone long before its edge. */
private const val GLOW_SIZE = 50f

/** The picture of the sky is small: it holds only soft colours, and is painted again as the sun moves. */
private const val ACROSS = 144
private const val UP = 96

private const val SUNLIGHT = 3000f

/** From where the light shines, and the square it covers: the whole plot with the house and the tree. */
private const val LAMP_AWAY = 30.0
private const val LAMP_WIDTH = 19f
private const val LAMP_REACH = 110f

/** How much less light the sky gives while the sun is [SkyDome.warm], in powers of two. */
private const val DEEPER = 0.7f

/** The three parts of the light that take turns, and by how much the air has to be clearer before one of them is told. */
private const val LIT = 0
private const val SEEN = 1
private const val CLOUDED = 2
private const val PARTS = 3
private const val A_HAIR_CLEARER = 0.01

/** How long clouds take to come that are late, in seconds. */
private const val CLOUDS_COME = 2.5f

/**
 * The sky over the full-size garden, and all the light that comes from it. North is -z, as in the garden.
 * Its large pictures are the same on every visit: [fetchPictures] first.
 */
class SkyDome {
    val entity = Entity()

    private val air = unlit(BlendingMode.OPAQUE)

    /** The same sky while it spreads over the room, which shows through. */
    private val haze = unlit(BlendingMode.TRANSPARENT).apply { setDepthWrite(false) }
    private val clouds = unlit(BlendingMode.ADD)
    private val disc = unlit(BlendingMode.OPAQUE)
    private val glow = unlit(BlendingMode.ADD)
    private val meshes =
        listOf(
            kept("clouds") { domeMesh(CLOUDS, "clouds", whole = true) },
            kept("sky") { domeMesh(SKY, "sky", lowest = -90) },
            kept("sun") { MeshResource.createSphere(SUN_SIZE) },
            kept("light around the sun") { squareMesh(GLOW_SIZE) },
        )
    private val airDome = ModelEntity(meshes[1], air)
    private val hazeDome = ModelEntity(meshes[1], haze)
    private val cloudDome = ModelEntity(meshes[0], clouds)

    /** The sun hangs at the end of this, and its light at the end of [beam]: so each of them is one turn, and not a turn and a place. */
    private val sun = Entity()
    private val ball = ModelEntity(meshes[2], disc)
    private val beam = Entity()
    private val lamp = Entity().at(0f, 0f, LAMP_AWAY.toFloat())
    private val sunlight = DirectionalLightComponent(Color4(1f, 0.91f, 0.74f, 1f), SUNLIGHT, true)
    private var picture: TextureResource? = null

    /** The one on the veil: the same, unless it is closed over everything. */
    private var worn: TextureResource? = null
    private var everywhere: StageEnvironmentLightingComponent? = null

    /** Both before the first shadow map is made below: it would cover nothing, and a garden that never changes its size keeps it. */
    private var fitted = 0f
    private var beamWidth = LAMP_WIDTH

    init {
        entity.addChild(airDome)
        entity.addChild(hazeDome)
        hazeDome.enabled = false
        entity.addChild(cloudDome)
        cloudDome.enabled = false
        // Its glow is a flat picture that faces the player.
        for (it in listOf(ball, ModelEntity(meshes[3], glow))) sun.addChild(it.at(0f, 0f, -SUN_AWAY.toFloat()))
        glow.setBaseColorTexture(
            kept("sunshine") { TextureResource.create(glowPicture(::sunHalo)) }
        )
        entity.addChild(sun)
        entity.shadows(casts = false, receives = false)
        // The usual shadow stretches over everything in view, up to the hills, and turns to blocks at one's
        // feet. This one covers the plot only. Whatever lies in its shadow outside is in the same beam.
        fitShadows(1f)
        lamp.components.set(sunlight)
        beam.addChild(lamp)
    }

    /** Where less has to be in the light, the same shadow map covers only [wide] metres, and every shadow is finer. */
    fun narrowShadows(wide: Float) {
        beamWidth = wide
        val scale = fitted
        fitted = 0f
        fitShadows(scale)
    }

    /** The shadow map is measured in metres of the room, so it grows with a garden of [scale] times its size. */
    fun fitShadows(scale: Float) {
        // It is made anew each time: a step that nobody sees is not worth it.
        if (scale == fitted || scale != 1f && abs(scale / fitted - 1) < 0.05f) return
        fitted = scale
        sunlight.shadowProjectionType =
            ShadowProjectionType.Fixed(1f * scale, LAMP_REACH * scale, beamWidth * scale, beamWidth * scale)
    }

    private var spread = 1f
    private var lights = 1f

    /**
     * How much of the sky is there, from 0 to 1: first its colours, [spread] over the room, then the sun and the
     * clouds, the [lights]. They come when the colours are solid: two see-through skies would hide each other.
     */
    fun appear(spread: Float, lights: Float) {
        if (spread != this.spread) {
            this.spread = spread
            if (hazy) wearAir()
            haze.setOpacity(spread)
            hazeDome.enabled = hazy
            airDome.enabled = spread >= 1f
        }
        if (lights != this.lights) {
            this.lights = lights
            cloudDome.enabled = lights > 0f && clouded
            sun.enabled = lights > 0f
            ball.scale = Vector3(lights, lights, lights)
            showLights()
        }
    }

    /** Whether the room still shows through the sky. */
    private val hazy
        get() = spread > 0f && spread < 1f

    /**
     * The sky once more, close around the player: it covers everything when the garden has to change its size. One is
     * nearer than anything that stands about, the other is there for somebody who has walked away from the middle.
     */
    val veil = Entity()
    private val veils = listOf(1.0f, 12f).map { ModelEntity(meshes[1], haze).apply { scale = Vector3(it / SKY, it / SKY, it / SKY) } }
    private var covered = 0f

    /** Whether it hides everything now. */
    val closed
        get() = covered >= 1f

    /** Light through leaves in place of the plain sky, for a change that takes no longer than a moment. */
    private val leaves = LeafVeil(veil)
    private var leafy = false

    /** The next time that this covers everything, it is with these: see [LeafVeil.paint]. */
    fun wearLeaves(picture: TextureResource) = leaves.wear(picture)

    init {
        veils.forEach {
            it.shadows(casts = false, receives = false)
            it.enabled = false
            veil.addChild(it)
        }
    }

    /** Closes the sky over everything, from 0, open, to 1. Its colours are those of the hour when it began to close, and it never turns while it is seen. */
    fun cover(part: Float, withLeaves: Boolean = false) {
        if (part == covered || !haze.valid) return
        if (covered == 0f) leafy = withLeaves && leaves.ready
        if (leafy) {
            covered = part
            leaves.show(part)
            // The sun and the clouds would shine through.
            return appear(1f, 1 - part)
        }
        if (covered == 0f) {
            wearAir()
            veil.quaternion = entity.quaternion
        }
        // Then also what is nearer than the veil goes behind it.
        if (covered == 0f || part == 0f) {
            try {
                haze.setDepthTest(part == 0f)
            } catch (e: RuntimeException) {
                Log.w(LOG, "the veil lies behind what is near", e)
            }
        }
        covered = part
        haze.setOpacity(part)
        veils.forEach { it.enabled = part > 0f }
        // The sun and the clouds would shine through.
        appear(1f, 1 - part)
    }

    private var cloudColour = Vector3(1f, 1f, 1f)
    private var cloudTurn = 0f
    private val drift = Hair(CLOUDS_BY_A_HAIR)
    private var cloudLight = 1f

    /** Each garden has another part of the one picture before it, lower or higher, and more or less of it. */
    fun placeClouds(turn: Double, high: Double, bright: Double) {
        cloudTurn = turn.toFloat()
        cloudLight = bright.toFloat()
        cloudDome.quaternion = aboutY(cloudTurn)
        cloudDome.scale = Vector3(1f, high.toFloat(), 1f)
    }
    private var glowColour = Vector3(1f, 1f, 1f)

    /** Both are added to the sky: black is nothing. */
    private fun showLights() {
        lightClouds()
        lightGlow()
    }

    private fun lightClouds() {
        Told.one()
        clouds.setBaseColor((cloudColour * (lights * cloudLight * cloudsCame)).let { Color4(it.x, it.y, it.z, 1f) })
    }

    private fun lightGlow() {
        Told.one()
        glow.setBaseColor((glowColour * (lights * (1 - night))).let { Color4(it.x, it.y, it.z, 1f) })
    }

    /** The lamp belongs to the garden, not to the sky around the player: its beam is centred on the plot. */
    fun lightUp(garden: Entity) = garden.addChild(beam)

    /** How much of the clouds has come, for a player who is there before them. */
    private var cloudsCame = 1f

    /** Once the pictures are there. [softly], if somebody already looks at the sky. */
    fun showClouds(softly: Boolean = false) {
        clouds.setBaseColorTexture(cloudPicture ?: return)
        if (softly && lights > 0f) {
            cloudsCame = 0f
            lightClouds()
        }
        clouded = true
        cloudDome.enabled = lights > 0f
    }

    /** Without its picture the dome of the clouds would be nothing but white. */
    private var clouded = false

    /**
     * The soft light of the sky itself, which fills the shadows. Without it the system's own stays on. Belongs
     * to the stage, so it comes once that is open.
     */
    fun fillShadows() {
        if (everywhere != null) return
        val texture = skylight ?: return
        everywhere = StageEnvironmentLightingComponent(ImageBasedLightSource.Single(texture), softness).also { entity.components.set(it) }
    }

    private var softness = SOFT_LIGHT
    private var day = 1f

    /** How much of a night it is, and how much of it the sky was last told. */
    private var night = 0f
    private var darkened = 0f

    /** What each part of the light was last told of how clear the air is, or, for the clouds, how much of the day it is. */
    private val shown = List(PARTS) { Hair(A_HAIR_CLEARER) }
    private val turns = InTurn(PARTS)
    private var clear = 1f

    /**
     * Where the sun and its shadows are: told with every step. Its colours wait for the render thread one after the other,
     * so they take turns: see [tick]. Before there are frames, all of it is done [atOnce].
     */
    fun moveSun(direction: Vec, atOnce: Boolean = false) {
        // Never from below: it goes out before that would be seen.
        beam.quaternion = lightTowards(if (direction.y < 0) Vec(direction.x, 0.0, direction.z) else direction)
        night = nightfall(direction).toFloat()
        sun.quaternion = lightTowards(direction * -1.0)
        clear = clearness(direction)
        day = daylight(direction).toFloat()
        glowColour = haloColour(direction).let { Vector3(it.r.toFloat(), it.g.toFloat(), it.b.toFloat()) }
        val bright = (0.72f + 0.1f * day) * (1 - 0.7f * night)
        cloudColour = Vector3(bright, bright * (0.52f + 0.48f * day), bright * (0.38f + 0.62f * day))
        // While the sun is high nothing of this changes at all.
        for (part in 0 until PARTS) if (shown[part].moves(((if (part == CLOUDED) day else clear) - night).toDouble())) turns.ask(part)
        if (atOnce) while (true) lightPart(turns.next() ?: break)
    }

    private fun lightPart(part: Int) {
        when (part) {
            // The same colours as on the table: low sun shines through more air, turns orange and weakens.
            LIT -> {
                shine()
                Told.one()
            }
            // The brightest thing there is, in a golden light that no sky swallows.
            SEEN -> {
                disc.setBaseColor(Color4(1f, 0.90f + 0.07f * clear, 0.62f + 0.22f * clear, 1f))
                if (night != darkened) {
                    darkened = night
                    Told.one()
                    air.setBaseColor(Color4(1 - 0.75f * night, 1 - 0.68f * night, 1 - 0.5f * night, 1f))
                }
                lightGlow()
            }
            else -> {
                lightClouds()
                softness = SOFT_LIGHT - 1.5f * (1 - day) - 0.8f * night
                fillIn()
            }
        }
        Told.one()
    }

    private var warmth = 0f

    /** The light of the sky, which is all there is in a shadow. While the sun is stronger there is less of it, so that whoever is on a wall is dark. */
    private fun fillIn() {
        everywhere?.intensityExponent = softness - DEEPER * warmth
    }

    /** The light of the sun gets warmer and stronger for a while, from 0 to 1. The sun itself stays as it is. */
    fun warm(part: Float) {
        if (abs(part - warmth) < 0.02f && (part == warmth || part > 0f && part < 1f)) return
        warmth = part
        shine()
        fillIn()
    }

    private fun shine() {
        sunlight.color = Color4(1f, (0.46f + 0.45f * clear) * (1 - 0.10f * warmth), (0.16f + 0.58f * clear) * (1 - 0.35f * warmth), 1f)
        sunlight.intensity = SUNLIGHT * (0.36f + 0.64f * clear) * (1 + 0.35f * warmth) * (1 - night)
    }

    /** The sun under which the picture of the sky was painted that is there. */
    private var airOf: Vec? = null

    /** Whether the sky has to be painted again for this [sun]: each picture is a new one for the headset. */
    fun needsAir(sun: Vec) = airOf?.let { sameAir(it, sun) } != true

    /** The sky as it was painted for this [sun]. */
    fun showAir(next: TextureResource, sun: Vec) {
        airOf = sun
        air.setBaseColorTexture(next)
        picture?.let { if (it !== worn) it.close() }
        picture = next
        Told.one()
        // Nobody sees the veil, so it does not need every one of them.
        if (hazy && covered == 0f) wearAir()
    }

    /** The veil takes the colours of the hour when it begins to be seen, and keeps them for as long as it is. */
    private fun wearAir() {
        val next = picture ?: return
        if (next === worn) return
        haze.setBaseColorTexture(next)
        worn?.close()
        worn = next
    }

    /** Clouds drift too slowly to be felt, only noticed after a while. */
    fun tick(time: Float, seconds: Float) {
        leaves.tick(seconds)
        turns.next()?.let(::lightPart)
        if (cloudsCame < 1f && clouded) {
            cloudsCame = (cloudsCame + seconds / CLOUDS_COME).coerceAtMost(1f)
            lightClouds()
        }
        val turn = cloudTurn + time * 0.02f
        if (drift.moves(turn.toDouble())) cloudDome.quaternion = aboutY(turn)
    }

    /** Comes after the entities are gone. */
    fun close() {
        leaves.close()
        (listOf(air, haze, clouds, disc, glow) + setOfNotNull(picture, worn)).forEach { if (it.valid) it.close() }
    }

    companion object {
        /** Loaded once and kept: every visit has the same clouds, and the skylight takes long to work out. */
        private var cloudPicture: TextureResource? = null
        private var skylight: TextureResource? = null

        private val oneAtATime = Mutex()

        suspend fun fetchPictures(context: Context) = oneAtATime.withLock { fetch(context) }

        private suspend fun fetch(context: Context) {
            if (cloudPicture == null) {
                val picture =
                    notLost {
                        context.assets.open("models/clouds.png").use { TextureResource.create(BitmapFactory.decodeStream(it)) }
                    }
                picture.toGlobal()
                cloudPicture = picture
            }
            if (skylight != null) return
            for (path in listOf("models/skylight.png", "asset://models/skylight.png")) {
                try {
                    val picture =
                        notLost {
                            TextureResource.load(path, LoadType.FROM_ASSETS, ImageBasedLightingGenerationOption())
                        }
                    picture.toGlobal()
                    skylight = picture
                    return
                } catch (e: ResourceLoadingException) {
                    Log.w(LOG, "no light from the sky at $path", e)
                }
            }
        }

        /** A power of two. Eight is what PICO's own sample room uses, but shade out of doors is brighter. */
        private const val SOFT_LIGHT = 8.4f

        /** Where each dot of the picture is in the sky. The first and the last column are the same direction, so that no seam shows. */
        private val looks by lazy {
            Array(ACROSS * UP) { i -> towards(2 * PI * (i % ACROSS) / (ACROSS - 1), PI / 2 * (1 - (i / ACROSS) / (UP - 1.0))) }
        }

        /** Slow enough for a frame to be missed: call it away from the main thread. */
        fun paintAir(sun: Vec): TextureResource {
            val looks = looks
            val pixels =
                IntArray(ACROSS * UP) { i ->
                    val c = skyColour(looks[i], sun)
                    (0xFF shl 24) or (c.r.level() shl 16) or (c.g.level() shl 8) or c.b.level()
                }
            return TextureResource.create(Bitmap.createBitmap(pixels, ACROSS, UP, Bitmap.Config.ARGB_8888))
        }
    }
}

/** 0 at sunrise and sunset, 1 when the sun is high: how clear the air is that its light comes through. */
fun clearness(sun: Vec) = (sun.y.toFloat() / 0.5f).coerceIn(0f, 1f).let { it * (2 - it) }

fun Vec.metres() = Vector3(x.toFloat(), y.toFloat(), z.toFloat())

private fun Double.level() = (this * 255 + 0.5).toInt().coerceIn(0, 255)

/** [around] goes from north by east, in radians. */
private fun towards(around: Double, height: Double) =
    Vec(sin(around) * cos(height), sin(height), -cos(around) * cos(height))

private fun unlit(mode: BlendingMode) =
    UnlitMaterial.create(mode).apply {
        // Painted colours, to be shown as they are.
        setApplyToneMapping(false)
        // Light that is added must not hide the light behind it.
        if (mode == BlendingMode.ADD) setDepthWrite(false)
    }

/**
 * Where the direction [around] is in a picture of the sky, from 0 to 1. In the small one that [SkyDome.paintAir] makes the
 * first and the last column are the same direction, so it goes from the middle of the one to the middle of the other.
 */
internal fun aroundPicture(around: Double, whole: Boolean): Float =
    if (whole) (around / (2 * PI)).toFloat() else ((0.5 + around / (2 * PI) * (ACROSS - 1)) / ACROSS).toFloat()

/**
 * A ball seen from inside. Its picture goes around from north by east, and from the horizon at the bottom
 * to straight up at the top. Below the horizon the lowest line goes on, down to [lowest] degrees. A picture that goes
 * [whole] around, like that of the clouds, ends where it begins: with a piece left out, its clouds would be cut in the north.
 */
fun domeMesh(radius: Float, name: String, lowest: Int = -12, whole: Boolean = false): MeshResource {
    val sides = 48
    val rows = 24
    val points =
        (0..rows).flatMap { row ->
            val height = Math.toRadians(lowest + (90.0 - lowest) * row / rows)
            (0..sides).map { side -> height to 2 * PI * side / sides }
        }
    return MeshResource.createWithMeshModel(
        MeshModel(
            positions = points.map { (height, around) -> towards(around, height).metres() * radius },
            triangleIndices =
                (0 until rows).flatMap { row ->
                    (0 until sides).flatMap { side ->
                        val a = row * (sides + 1) + side
                        val above = a + sides + 1
                        listOf(a, a + 1, above + 1, a, above + 1, above)
                    }
                },
            normals = points.map { (height, around) -> towards(around, height).metres() * -1f },
            tangents = emptyList(),
            uv0 =
                points.map { (height, around) ->
                    Vector2(
                        aroundPicture(around, whole),
                        ((0.5 + (height / (PI / 2)).coerceAtLeast(0.0) * (UP - 1)) / UP).toFloat(),
                    )
                },
        ),
        boxBetween(Vector3(-radius, -radius, -radius), Vector3(radius, radius, radius)),
        name,
    )
}

/** Stands upright and faces +z. */
internal fun squareMesh(size: Float): MeshResource {
    val half = size / 2
    val corners = listOf(-1f to -1f, 1f to -1f, 1f to 1f, -1f to 1f)
    return MeshResource.createWithMeshModel(
        MeshModel(
            positions = corners.map { (x, y) -> Vector3(x * half, y * half, 0f) },
            triangleIndices = listOf(0, 1, 2, 0, 2, 3),
            normals = corners.map { Vector3(0f, 0f, 1f) },
            tangents = emptyList(),
            uv0 = corners.map { (x, y) -> Vector2((x + 1) / 2, (y + 1) / 2) },
        ),
        boxBetween(Vector3(-half, -half, -0.01f), Vector3(half, half, 0.01f)),
        "glow",
    )
}

/** A round of light on black, to be added to what is behind it. [light] goes from the middle, 0, to the edge, 1. */
internal fun glowPicture(light: (Double) -> Double): Bitmap {
    val size = 128
    val pixels =
        IntArray(size * size) { i ->
            val x = (i % size + 0.5) / size * 2 - 1
            val y = (i / size + 0.5) / size * 2 - 1
            val level = light(sqrt(x * x + y * y)).level()
            (0xFF shl 24) or (level shl 16) or (level shl 8) or level
        }
    return Bitmap.createBitmap(pixels, size, size, Bitmap.Config.ARGB_8888)
}
