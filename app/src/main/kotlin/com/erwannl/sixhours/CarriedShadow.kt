package com.erwannl.sixhours

import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.ModelEntity
import com.pico.spatial.core.ecs.resource.BlendingMode
import com.pico.spatial.core.math.Vector3
import sixhours.Thing

/** How high a thing in hand hangs over the lawn at true size, in metres on the table: a hand's breadth in the garden. */
const val LOW_LIFT = 0.11f * SCALE

/** Among the tips of the grass, under the light of the day, in metres. */
private const val AMONG_BLADES = 0.085f

private const val LAYERS = 6

/** The soft dark place under a thing in hand, in the full-size garden: without it nobody sees how high it hangs. */
class CarriedShadow(land: Entity) {
    private val dark =
        shining(0x14241C, BlendingMode.TRANSPARENT).apply {
            setDepthWrite(false)
            setOpacity(0.075f)
        }
    private val entity = Entity()

    init {
        // One over the other, each a little larger: dark under the middle, and gone a step beyond the boards.
        for (layer in 0 until LAYERS) {
            val size = 0.80f + 0.11f * layer
            entity.addChild(
                ModelEntity(kept("shadow of a thing") { shadowShape().mesh() }, dark).apply {
                    scale = Vector3(size, 1f, size)
                    position = Vector3(0f, layer * 4e-4f, 0f)
                }
            )
        }
        entity.shadows(casts = false, receives = false)
        entity.enabled = false
        land.addChild(entity)
    }

    fun under(thing: Thing) {
        val turned = if (thing.turned) 90f else 0f
        entity.quaternion = aboutY(turned)
        entity.scale = Vector3(thing.kind.width.toFloat(), 1f, thing.kind.depth.toFloat())
        entity.enabled = true
    }

    /** [body] is what hangs over it, in the measures of the table. */
    fun follow(body: Entity) {
        if (!entity.selfEnabled) return
        val at = body.position
        entity.position = Vector3(at.x / SCALE, AMONG_BLADES, at.z / SCALE)
    }

    fun hide() {
        entity.enabled = false
    }

    /** After the entities are gone. */
    fun close() {
        if (dark.valid) dark.close()
    }
}

/** A square one wide with round corners, that is seen from above. */
internal fun shadowShape(): ThinShape {
    val round = 0.16f
    val rim =
        (0 until 4).flatMap { corner ->
            (0..4).map { step ->
                val a = Math.PI / 2 * (corner + step / 4.0)
                val x = (if (corner == 0 || corner == 3) 1 else -1) * (0.5f - round) + round * kotlin.math.cos(a).toFloat()
                val z = (if (corner < 2) 1 else -1) * (0.5f - round) + round * kotlin.math.sin(a).toFloat()
                Vector3(x, 0f, z)
            }
        }
    val points = listOf(Vector3(0f, 0f, 0f)) + rim
    val triangles = rim.indices.flatMap { listOf(0, 1 + (it + 1) % rim.size, 1 + it) }
    return ThinShape(points, triangles, Vector3(-0.5f, -0.001f, -0.5f), Vector3(0.5f, 0.001f, 0.5f), "shadow")
}
