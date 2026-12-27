package com.erwannl.sixhours

import android.graphics.Bitmap
import android.util.Log
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.ModelEntity
import com.pico.spatial.core.ecs.resource.BlendingMode
import com.pico.spatial.core.ecs.resource.MeshModel
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.ecs.resource.TextureResource
import com.pico.spatial.core.math.Vector2
import com.pico.spatial.core.math.Vector3
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import sixhours.LeafLight
import sixhours.Tint
import sixhours.Vec

/** The picture goes all the way around, and from straight down to straight up. It is out of focus, so it can be small. */
private const val WIDE = 192
private const val HIGH = 96

/** How fast the light passes, in degrees a second: enough to be alive, and less than anybody turns their head. */
private const val PASSES = 9f

/** Near enough to hide what stands about, and far enough for somebody who has walked away from the middle, in metres. */
private val AWAY = listOf(1f, 12f)

/** So many steps from clear to closed. */
private const val STEPS = 24

/** Light through leaves, all around the player: it covers everything while the garden changes its size. See [LeafLight]. */
class LeafVeil(parent: Entity) {
    private val paint = shining(0xFFFFFF, BlendingMode.TRANSPARENT).apply {
        setOpacity(0f)
        setDepthWrite(false)
        try {
            // Nothing is so near that it stays before it.
            setDepthTest(false)
        } catch (e: RuntimeException) {
            Log.w("SixHours", "the leaves pass behind what is near", e)
        }
    }
    private val room = Entity().apply { enabled = false }
    private var picture: TextureResource? = null
    private var turned = 0f
    private var drawn = 0

    init {
        val mesh = kept("ball of leaves") { ballMesh() }
        AWAY.forEach { away -> room.addChild(ModelEntity(mesh, paint).apply { scale = Vector3(away, away, away) }) }
        room.shadows(casts = false, receives = false)
        parent.addChild(room)
    }

    /** Whether there is something to see on it: without its picture it would be plain white. */
    val ready
        get() = picture?.valid == true && paint.valid

    fun wear(next: TextureResource) {
        if (!paint.valid) return next.close()
        paint.setBaseColorTexture(next)
        picture?.let { if (it.valid) it.close() }
        picture = next
    }

    /** From 0, open, to 1, closed. */
    fun show(part: Float) {
        val next = (part * STEPS).roundToInt()
        if (next == drawn || !paint.valid) return
        if ((next == 0) != (drawn == 0)) room.enabled = next > 0
        drawn = next
        paint.setOpacity(next / STEPS.toFloat())
    }

    fun tick(seconds: Float) {
        if (drawn == 0) return
        turned += seconds * PASSES
        room.quaternion = aboutY(turned)
    }

    /** After the entities are gone. */
    fun close() = listOfNotNull(paint, picture).forEach { if (it.valid) it.close() }

    companion object {
        /** Takes some hundredths of a second: call it away from the main thread. */
        fun paint(sun: Vec): TextureResource {
            val light = LeafLight(sun)
            val dots =
                IntArray(WIDE * HIGH) { i ->
                    // The first and the last column are the same direction, so that no seam shows.
                    val around = 2 * PI * (i % WIDE) / (WIDE - 1)
                    val height = PI / 2 - PI * (i / WIDE) / (HIGH - 1)
                    light.towards(Vec(sin(around) * cos(height), sin(height), -cos(around) * cos(height))).argb(1.0)
                }
            return TextureResource.create(Bitmap.createBitmap(dots, WIDE, HIGH, Bitmap.Config.ARGB_8888))
        }
    }
}

internal fun Tint.argb(solid: Double): Int =
    listOf(solid, r, g, b).fold(0) { all, it -> (all shl 8) or (it * 255 + 0.5).toInt().coerceIn(0, 255) }

/** A ball of one metre, seen from inside. */
private fun ballMesh(): MeshResource {
    val sides = 32
    val rows = 16
    val points = (0..rows).flatMap { row -> (0..sides).map { row / rows.toDouble() to it / sides.toDouble() } }
    val places = points.map { (up, around) ->
        val height = PI * (up - 0.5)
        Vector3((sin(2 * PI * around) * cos(height)).toFloat(), sin(height).toFloat(), (-cos(2 * PI * around) * cos(height)).toFloat())
    }
    return MeshResource.createWithMeshModel(
        MeshModel(
            positions = places,
            triangleIndices = grid(rows, sides),
            normals = places.map { it * -1f },
            tangents = emptyList(),
            uv0 = points.map { (up, around) -> Vector2(((0.5 + around * (WIDE - 1)) / WIDE).toFloat(), ((0.5 + up * (HIGH - 1)) / HIGH).toFloat()) },
        ),
        boxBetween(Vector3(-1f, -1f, -1f), Vector3(1f, 1f, 1f)),
        "leaves",
    )
}

/** The triangles between [rows] + 1 rows of [sides] + 1 points: seen from the side on which the next row is up and the next point to the right. */
internal fun grid(rows: Int, sides: Int) =
    (0 until rows).flatMap { row ->
        (0 until sides).flatMap { side ->
            val a = row * (sides + 1) + side
            val above = a + sides + 1
            listOf(a, a + 1, above + 1, a, above + 1, above)
        }
    }
