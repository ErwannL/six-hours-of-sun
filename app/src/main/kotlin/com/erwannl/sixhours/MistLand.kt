package com.erwannl.sixhours

import android.graphics.Bitmap
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.ModelEntity
import com.pico.spatial.core.ecs.resource.MeshModel
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.ecs.resource.TextureResource
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.Vector2
import com.pico.spatial.core.math.Vector3
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import sixhours.MIST_RINGS
import sixhours.Vec
import sixhours.mistColour
import sixhours.mistLight

private const val DOTS = 64
private const val SIDES = 40

/**
 * Meadows in the mist, as far as the horizon, at the height of the garden's ground: the land into which the garden grows
 * until its country is there. It has the size of the room, whatever that of the garden, and stays around the player.
 */
class MistLand(room: Entity) {
    private val paint = shining(0xFFFFFF).apply {
        setBaseColorTexture(kept("mist") { TextureResource.create(picture()) })
    }
    private val land =
        ModelEntity(kept("land in the mist") { ringsMesh() }, paint).apply {
            shadows(casts = false, receives = false)
            enabled = false
            room.addChild(this)
        }
    private var reach = 0f
    private var low = 0f
    private var lit = -1.0
    private var sun = Vec(0.0, 1.0, 0.0)

    /** It [reach]es from 0, not there, to 1, the horizon, and the ground of the garden is [low], in metres of the room. */
    fun show(reach: Double, low: Float) {
        if (!paint.valid || !land.valid) return
        val next = reach.toFloat()
        if (next > 0f && low != this.low) {
            this.low = low
            land.position = Vector3(0f, low, 0f)
        }
        if (next == this.reach) return
        if ((next == 0f) != (this.reach == 0f)) land.enabled = next > 0f
        val comes = this.reach == 0f
        this.reach = next
        if (comes) light()
        if (next > 0f) land.scale = Vector3(next, 1f, next)
    }

    fun moveSun(direction: Vec) {
        sun = direction
        if (reach > 0f) light()
    }

    /** Only while it is there. */
    private fun light() {
        if (abs(sun.y - lit) < 0.02 || !paint.valid) return
        lit = sun.y
        mistLight(sun).let { paint.setBaseColor(Color4(it.r.toFloat(), it.g.toFloat(), it.b.toFloat(), 1f)) }
    }

    /** After the entities are gone. */
    fun close() {
        if (paint.valid) paint.close()
    }

    /** Around from left to right, and from the player's feet at the bottom to the horizon at the top. */
    private fun picture(): Bitmap {
        val dots =
            IntArray(DOTS * DOTS) { i ->
                val far = 1 - (i / DOTS) / (DOTS - 1.0)
                mistColour(far, (i % DOTS) / (DOTS - 1.0)).argb(1.0)
            }
        return Bitmap.createBitmap(dots, DOTS, DOTS, Bitmap.Config.ARGB_8888)
    }
}

private fun ringsMesh(): MeshResource {
    val rows = MIST_RINGS.lastIndex
    val points = MIST_RINGS.indices.flatMap { row -> (0..SIDES).map { row to it / SIDES.toDouble() } }
    val reach = MIST_RINGS.last().toFloat()
    fun inPicture(part: Double) = ((0.5 + part * (DOTS - 1)) / DOTS).toFloat()
    return MeshResource.createWithMeshModel(
        MeshModel(
            positions = points.map { (row, around) -> Vector3((sin(2 * PI * around) * MIST_RINGS[row]).toFloat(), 0f, (-cos(2 * PI * around) * MIST_RINGS[row]).toFloat()) },
            // Clockwise from the north and outwards, so that it is seen from above.
            triangleIndices = grid(rows, SIDES),
            normals = points.map { Vector3.UP },
            tangents = emptyList(),
            uv0 = points.map { (row, around) -> Vector2(inPicture(around), inPicture(row / rows.toDouble())) },
        ),
        boxBetween(Vector3(-reach, -0.01f, -reach), Vector3(reach, 0.01f, reach)),
        "mist",
    )
}
