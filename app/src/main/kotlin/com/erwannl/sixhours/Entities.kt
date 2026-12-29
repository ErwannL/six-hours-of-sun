package com.erwannl.sixhours

import com.pico.spatial.core.ecs.BoundingBox
import com.pico.spatial.core.ecs.CollisionComponent
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.InteractableComponent
import com.pico.spatial.core.ecs.ModelEntity
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.ecs.resource.BlendingMode
import com.pico.spatial.core.ecs.resource.Material
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.ecs.resource.PhysicallyBasedMaterial
import com.pico.spatial.core.ecs.resource.PhysicsMaterialResource
import com.pico.spatial.core.ecs.resource.ShapeResource
import com.pico.spatial.core.ecs.resource.UnlitMaterial
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Vector3
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import sixhours.Vec

/** A colour that needs no light, and is shown as painted: with tone mapping even gold turns grey. */
internal fun shining(hex: Int, mode: BlendingMode = BlendingMode.OPAQUE) =
    UnlitMaterial.create(mode).apply {
        setBaseColor(colour(hex))
        setApplyToneMapping(false)
        toGlobal()
    }

internal fun matt(mode: BlendingMode, hex: Int = 0xFFFFFF, rough: Float = 0.9f, metal: Float = 0f) =
    PhysicallyBasedMaterial.create(mode).apply {
        setBaseColor(colour(hex))
        setRoughness(rough)
        setMetallic(metal)
        // Shared by every garden: without this, clearing one garden closes them.
        toGlobal()
    }

internal fun colour(hex: Int) = Color4.fromSRGBHex("#%06X".format(hex))

internal fun box(w: Float, h: Float, d: Float, material: Material) =
    ModelEntity(kept("box $w $h $d") { MeshResource.createBox(Vector3(w, h, d), 0f) }, material)

internal fun ball(radius: Float, material: Material) =
    ModelEntity(kept("ball $radius") { MeshResource.createSphere(radius) }, material)

internal fun Entity.at(x: Float, y: Float, z: Float) = apply { position = Vector3(x, y, z) }

/** How everything feels that a hand can take: the SDK wants to know, although nothing here ever falls. */
internal fun touch() = kept("touch") { PhysicsMaterialResource(0.5f, 0.5f, 0f) }

/**
 * An entity can be dragged only with both of these. None glows under the player's look: the system's glow turns a bed or the
 * sun into a grey ghost, and a player looks at them all the time. What is taken has its brass ring: see [Marks].
 */
internal fun Entity.canBeDragged(shape: ShapeResource) {
    components.set(CollisionComponent(listOf(shape), touch()))
    components.set(InteractableComponent())
}

/**
 * What an entity that moves by itself was last told. Most of what lives in a garden sits still most of the time,
 * and then has nothing to tell the renderer. For parts that nobody else moves.
 */
class Pose(private val entity: Entity) {
    var position: Vector3? = null
        set(value) {
            if (value == null || value == field) return
            field = value
            entity.position = value
        }

    var quaternion: Quat? = null
        set(value) {
            if (value == null || value == field) return
            field = value
            entity.quaternion = value
        }

    var scale: Vector3? = null
        set(value) {
            if (value == null || value == field) return
            field = value
            entity.scale = value
        }
}

/** How many times the headset was told something by a frame, for [FrameMeter]: where things are, and the light and the colours of the sun. */
object Told {
    var count = 0
        private set

    fun one() {
        count++
    }
}

var Entity.position: Vector3
    get() = components[TransformComponent::class.java]?.position ?: Vector3.ZERO
    set(value) {
        Told.one()
        components[TransformComponent::class.java]?.position = value
    }

var Entity.quaternion: Quat
    get() = components[TransformComponent::class.java]?.quaternion ?: NO_TURN
    set(value) {
        Told.one()
        components[TransformComponent::class.java]?.quaternion = value
    }

var Entity.scale: Vector3
    get() = components[TransformComponent::class.java]?.scaleVector ?: Vector3(1f, 1f, 1f)
    set(value) {
        Told.one()
        components[TransformComponent::class.java]?.scaleVector = value
    }

private val NO_TURN = Quat(0f, 0f, 0f, 1f)

private fun sine(degrees: Float) = sin(Math.toRadians(degrees / 2.0)).toFloat()

private fun cosine(degrees: Float) = cos(Math.toRadians(degrees / 2.0)).toFloat()

fun aboutX(degrees: Float) = Quat(sine(degrees), 0f, 0f, cosine(degrees))

fun aboutY(degrees: Float) = Quat(0f, sine(degrees), 0f, cosine(degrees))

fun aboutZ(degrees: Float) = Quat(0f, 0f, sine(degrees), cosine(degrees))

/** A light shines along its own -z axis: this turns -z to point away from the sun. */
fun lightTowards(sun: Vec): Quat {
    // Shortest turn from (0, 0, -1) to -sun: axis = from × to, w = 1 + from · to.
    val w = 1 + sun.z
    if (w < 1e-6) return aboutY(180f)
    val length = sqrt(sun.y * sun.y + sun.x * sun.x + w * w)
    return Quat((-sun.y / length).toFloat(), (sun.x / length).toFloat(), 0f, (w / length).toFloat())
}

/**
 * The box from its lowest to its highest corner. The box of the SDK takes its centre and half its size, and a mesh
 * with a wrong box is left out as soon as the player turns away from where the SDK believes it is.
 */
fun boxBetween(low: Vector3, high: Vector3) = BoundingBox((low + high) * 0.5f, (high - low) * 0.5f)
