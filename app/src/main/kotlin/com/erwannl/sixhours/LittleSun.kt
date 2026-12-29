package com.erwannl.sixhours

import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.ModelEntity
import com.pico.spatial.core.ecs.resource.BlendingMode
import com.pico.spatial.core.ecs.resource.MeshModel
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.ecs.resource.TextureResource
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.Vector2
import com.pico.spatial.core.math.Vector3
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin
import sixhours.GLOW_RADIUS
import sixhours.SUN_RADIUS
import sixhours.Stand
import sixhours.Vec
import sixhours.glowRadius

private const val RADIUS = SUN_RADIUS.toFloat()
private const val GLOW = GLOW_RADIUS.toFloat()

/** The sun above the table: a golden ball, and light around it that always faces the player. */
class LittleSun {
    private val gold = shining(0xFFCB46)

    /** Light added to the room and to the ball itself, whose middle turns white-hot. */
    private val light =
        shining(0xFFC24A, BlendingMode.ADD).apply {
            // It must not hide what is behind it.
            setDepthWrite(false)
            setBaseColorTexture(kept("glare") { TextureResource.create(glowPicture { far -> glare(far).pow(1 / 2.2) }) })
        }

    /** Against a white wall added light is lost. This is a veil of plain gold, which shows on anything. */
    private val veil =
        shining(0xFFB52E, BlendingMode.TRANSPARENT).apply {
            setDepthWrite(false)
            setOpacity(0.032f)
        }

    val ball = ball(RADIUS, gold)
    private val halo = Entity()
    private var direction = Vec(0.0, 1.0, 0.0)
    private var sight: Vec? = null
    private var room = 1f
    private var size = 1f

    val materials
        get() = listOf(gold, light, veil)

    init {
        // In front of the ball, so that the glare lies over it too. The veil is behind.
        halo.addChild(ModelEntity(kept("glow") { squareMesh(2 * GLOW) }, light).at(0f, 0f, RADIUS * 1.04f))
        halo.addChild(ModelEntity(kept("veil") { veilMesh() }, veil))
        ball.addChild(halo)
    }

    /** Puts the sun in its place, and its light towards the eye. */
    fun show(direction: Vec, stand: Stand) {
        this.direction = direction
        ball.position = direction.onArc()
        // It only turns when the table does.
        if (stand.sight != sight) halo.quaternion = lightTowards(stand.sight)
        sight = stand.sight
        // As wide as that leaves it: with the next breath, in the same frame.
        room = (glowRadius(direction, stand) / GLOW_RADIUS).toFloat()
    }

    /** Swells a little in the hand. */
    fun grab(held: Boolean) {
        size = if (held) 1.15f else 1f
        ball.scale = Vector3(size, size, size)
        spread(1f)
    }

    /** The light breathes, slowly enough to be felt more than seen. */
    fun tick(time: Float) = spread(0.965f + 0.035f * sin(time * 1.3f))

    private fun spread(breath: Float) {
        // The light keeps inside the volume, also when the ball it hangs on grows.
        val wide = minOf(room * breath, room / size)
        halo.scale = Vector3(wide, wide, 1f)
    }

    /** [clear] goes from 0 at sunrise and sunset to 1 when the sun is high. */
    fun colour(clear: Float) {
        repeat(3) { Told.one() }
        gold.setBaseColor(Color4(1f, 0.58f + 0.17f * clear, 0.15f + 0.20f * clear, 1f))
        light.setBaseColor(Color4(1f, 0.56f + 0.19f * clear, 0.20f + 0.38f * clear, 1f))
        veil.setBaseColor(Color4(1f, 0.53f + 0.19f * clear, 0.12f + 0.08f * clear, 1f))
    }
}

/** How strong the light is, from the middle of the sun, 0, to where it ends, 1. The ball ends at 0.28. */
private fun glare(far: Double) = (0.62 * exp(-(far / 0.30).pow(2)) + 0.40 * (1 - far).coerceAtLeast(0.0).pow(2.2)).coerceAtMost(1.0)

private const val VEILS = 20
private const val SIDES = 40

/** Discs behind each other, each a little wider and all equally thin: together they fade out softly. */
private fun veilMesh(): MeshResource {
    val points =
        (0 until VEILS).flatMap { i ->
            val radius = RADIUS + (GLOW * 0.9f - RADIUS) * ((i + 1f) / VEILS).pow(1.7f)
            // A hair apart, the widest furthest from the player.
            val z = -0.0004f * i
            listOf(Vector3(0f, 0f, z)) +
                (0 until SIDES).map { s -> (2 * PI * s / SIDES).let { Vector3((radius * cos(it)).toFloat(), (radius * sin(it)).toFloat(), z) } }
        }
    return MeshResource.createWithMeshModel(
        MeshModel(
            positions = points,
            // From the back to the front.
            triangleIndices =
                (VEILS - 1 downTo 0).flatMap { i ->
                    val middle = i * (SIDES + 1)
                    (0 until SIDES).flatMap { listOf(middle, middle + 1 + it, middle + 1 + (it + 1) % SIDES) }
                },
            normals = points.map { Vector3(0f, 0f, 1f) },
            tangents = emptyList(),
            uv0 = points.map { Vector2(0f, 0f) },
        ),
        boxBetween(Vector3(-GLOW, -GLOW, -0.01f), Vector3(GLOW, GLOW, 0.01f)),
        "veil",
    )
}
