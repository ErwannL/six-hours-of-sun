package com.erwannl.sixhours

import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.ModelEntity
import com.pico.spatial.core.ecs.resource.Material
import com.pico.spatial.core.ecs.resource.MeshModel
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.math.Vector2
import com.pico.spatial.core.math.Vector3
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import sixhours.Bearing
import sixhours.Leaves
import sixhours.bearing

/** How fast plants follow the light, as a part of the way that is left in each second. */
private const val FOLLOWS = 6f

/** The plants look so far from where the light is before they are turned to it, in degrees. */
private const val ASKEW = 5.0

/**
 * A bed's plants: one model in [slots] for each way a bed can look, of which one shows. The light moves them too, a little
 * at a time: see [bearing]. They stand on soil that is [soil] high. [bend] is what lets them lean, where no wind does.
 */
class Plants(private val slots: Map<Leaves, Entity>, private val soil: Float, private val bend: Sway? = null, private val seed: Float = 0f) {
    private var shown = slots.keys.first()

    /** How the bed looks, which can only be shown once the model for it is there: until then there is [only] another one. */
    private var wanted = shown
    private var only: Leaves? = null
    private var change = 1f
    private val poses = slots.mapValues { Pose(it.value) }

    /** Where the leaves are, and where the light wants them. */
    private var aim = Bearing(1.0, 1.0, 0.0, 0.0)
    private var high = 1f
    private var wide = 1f
    private var lean = 0f

    init {
        show()
    }

    fun feel(look: Leaves) {
        // Some crops cannot fare badly in both ways.
        wanted = if (look in slots) look else slots.keys.last()
        val next = only ?: wanted
        if (next == shown) return
        shown = next
        change = 0f
        show()
    }

    /** The other models come later. Until then this one stays. */
    fun startAs(look: Leaves) {
        only = null
        feel(look)
        only = shown
    }

    /** Now all models are there. */
    fun complete() {
        only = null
        feel(wanted)
    }

    /** The bed itself may be [turned] by a quarter, and they with it. */
    fun hold(bearing: Bearing, turned: Boolean = false) {
        aim = if (turned) bearing.copy(towards = bearing.towards - 90) else bearing
    }

    /** They grow into their new shape with a small overshoot, like something that takes a breath. */
    fun tick(seconds: Float, time: Float) {
        change = minOf(change + seconds / 0.7f, 1f)
        val spring = 1 - exp(-5f * change) * cos(9f * change) * (1 - change)
        val size = 0.6f + 0.4f * spring
        val part = 1 - exp(-seconds * FOLLOWS)
        fun near(now: Float, goal: Double) = (goal.toFloat() - now).let { if (abs(it) < 2e-4f) goal.toFloat() else now + it * part }
        high = near(high, aim.high)
        wide = near(wide, aim.wide)
        lean = near(lean, aim.lean)
        // Those that are well move in air that nobody else feels.
        val sway = if (shown == Leaves.WELL) 1.5f * sin(time * 1.6f + seed) + 0.6f * sin(time * 3.7f + seed * 2) else 0f
        poses.getValue(shown).apply {
            scale = Vector3(size * wide, size * high, size * wide)
            // They get lower, and their feet stay in the soil.
            position = Vector3(0f, soil * (1 - size * high), 0f)
            if (bend == null) quaternion = aboutX(if (shown == Leaves.WELL) 1.2f * sin(time * 1.7f) else 0f)
        }
        bend?.lean((lean + sway).toDouble(), aim.towards, ASKEW)
    }

    private fun show() = slots.forEach { (look, slot) -> slot.enabled = look == shown }
}

/** What a swarm of butterflies has in common: each mesh is made on the main thread, while the table is not there yet. */
class ButterflyShape {
    val left = kept("left wing") { wingMesh(-1f) }
    val right = kept("right wing") { wingMesh(1f) }
    val body = kept("butterfly") { MeshResource.createSphere(0.0008f) }
}

/**
 * A butterfly that visits the happy beds, and leaves when there is none. A [guest] only comes when
 * there is something to celebrate.
 */
class Butterfly(
    wings: Material,
    body: Material,
    private val seed: Int,
    private val guest: Boolean = false,
    shape: ButterflyShape = ButterflyShape(),
) {
    val entity = Entity()
    private val left = ModelEntity(shape.left, wings)
    private val right = ModelEntity(shape.right, wings)
    private var at = Vector3(0.3f * cos(seed * 2f), 0.3f, 0.3f * sin(seed * 2f))
    private var size = 0f
    private var shown = false

    init {
        entity.addChild(left)
        entity.addChild(right)
        entity.addChild(
            ModelEntity(shape.body, body).apply { scale = Vector3(1f, 1f, 5f) }
        )
        entity.shadows()
        entity.scale = Vector3.ZERO
        entity.enabled = false
    }

    /** [beds] are the places worth a visit, on the table. With [dance] at 1 they all gather above the garden. */
    fun tick(seconds: Float, time: Float, beds: List<Vector3>, dance: Float) {
        val here = if (guest) dance > 0f else beds.isNotEmpty()
        if (!here && !shown) return
        val was = size
        size += ((if (here) 1f else 0f) - size) * minOf(seconds * (if (dance > 0f) 3f else 1.5f), 1f)
        if (here && size > 0.998f) size = 1f
        val visible = size >= 0.01f
        if (visible != shown) entity.enabled = visible
        shown = visible
        if (!visible) return
        if (size != was) entity.scale = Vector3(size, size, size)
        val t = time + seed * 7.3f
        val home = beds.getOrNull(((t / 9f).toInt() + seed) % maxOf(beds.size, 1)) ?: Vector3(0f, 0.5f, 0f)
        val visit =
            Vector3(
                home.x + 0.055f * sin(t * 0.9f) + 0.02f * sin(t * 2.3f),
                home.y + 0.085f + 0.02f * sin(t * 1.4f) + 0.004f * sin(t * 9f),
                home.z + 0.055f * cos(t * 0.7f) + 0.02f * cos(t * 2.9f),
            )
        val turn = time * 1.5f + seed * 0.785f
        val ring = 0.1f + 0.025f * (seed % 3)
        val aim =
            if (dance <= 0f) visit
            else visit + (Vector3(ring * cos(turn), 0.17f + 0.035f * sin(t * 1.3f), ring * sin(turn)) - visit) * dance
        val step = (aim - at) * minOf(seconds * (1.6f + 1.6f * dance), 1f)
        at += step
        entity.position = at
        if (abs(step.x) + abs(step.z) > 1e-6f) {
            entity.quaternion = aboutY(Math.toDegrees(atan2(step.x.toDouble(), step.z.toDouble())).toFloat())
        }
        val flap = 35f + 40f * sin(t * 26f)
        left.quaternion = aboutZ(-flap)
        right.quaternion = aboutZ(flap)
    }
}

/** Two wings on one side of the body, which points along +z. Seen from above and from below. */
private fun wingMesh(side: Float): MeshResource {
    val outline =
        listOf(
            0f to 0.003f, 0.006f to 0.0085f, 0.0105f to 0.0075f, 0.0095f to 0.002f, 0.006f to 0f,
            0.008f to -0.004f, 0.0055f to -0.0085f, 0.002f to -0.006f, 0f to -0.002f,
        )
    val points = outline.map { (x, z) -> Vector3(x * side, 0f, z) }
    val fan = (1 until points.size - 1).flatMap { listOf(0, it, it + 1) }
    val back = fan.chunked(3).flatMap { (a, b, c) -> listOf(a + points.size, c + points.size, b + points.size) }
    // Seen from above, the outline of the right wing runs anticlockwise.
    val (over, under) = if (side > 0) Vector3.UP to Vector3(0f, -1f, 0f) else Vector3(0f, -1f, 0f) to Vector3.UP
    return MeshResource.createWithMeshModel(
        MeshModel(
            positions = points + points,
            triangleIndices = fan + back,
            normals = points.map { over } + points.map { under },
            tangents = emptyList(),
            uv0 = (points + points).map { Vector2(0f, 0f) },
        ),
        boxBetween(Vector3(-0.011f, -0.001f, -0.01f), Vector3(0.011f, 0.001f, 0.01f)),
        "wing$side",
    )
}
