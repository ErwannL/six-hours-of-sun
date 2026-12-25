package com.erwannl.sixhours

import androidx.compose.runtime.withFrameNanos
import com.pico.spatial.core.ecs.BoundingBox
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.ModelEntity
import com.pico.spatial.core.ecs.resource.Material
import com.pico.spatial.core.ecs.resource.MeshModel
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.math.Vector2
import com.pico.spatial.core.math.Vector3
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

// The six seconds after a garden is solved: the thing lands, the sun goes back to the morning, then
// once through the day into the golden hour, and it is calm again.
private const val LANDED = 0.6f
private const val MORNING = 1.4f
private const val EVENING = 5.0f
private const val CALM = 6.2f

/** The part of the day that is over when the sweep ends: long shadows, warm light. */
private const val GOLDEN_HOUR = 0.92

/** Everybody is happy: one golden day goes by over the garden. Any touch ends it. */
class SolvedMoment(private val game: Game, private val scene: Scene) {
    private var playing = false
    private var before = 0.0

    suspend fun play() {
        val sun = game.sun
        val garden = game.garden
        val golden = sun.sunrise + sun.dayLength * GOLDEN_HOUR
        before = game.hour
        playing = true
        var shown = before
        var t = 0f
        var last = withFrameNanos { it }
        try {
            while (playing && t < CALM) {
                val now = withFrameNanos { it }
                t += ((now - last) / 1e9f).coerceAtMost(0.1f)
                last = now
                // Skipped during the frame, or somebody else moves the sun or the garden: leave it to them.
                if (!playing || game.sun !== sun || game.garden != garden || game.hour != shown) break
                when {
                    t < LANDED -> {}
                    t < MORNING -> game.showHour(before + (sun.sunrise - before) * ease((t - LANDED) / (MORNING - LANDED)))
                    else -> game.showHour(sun.sunrise + (golden - sun.sunrise) * ease((t - MORNING) / (EVENING - MORNING)))
                }
                shown = game.hour
                scene.celebrate(t, minOf((t - LANDED) / 0.8f, (CALM - t) / (CALM - EVENING)).coerceIn(0f, 1f))
            }
        } finally {
            playing = false
            scene.celebrate(0f, 0f)
        }
    }

    /** Back to the hour the player had, unless the player is about to choose another: [takesSun]. */
    fun skip(takesSun: Boolean = false) {
        if (!playing) return
        playing = false
        if (!takesSun) game.showHour(before)
    }

    private fun ease(part: Float) = part.coerceIn(0f, 1f).let { it * it * (3 - 2 * it) }
}

private const val PETALS = 26

/** Petals that drift down over the garden while the golden day goes by. */
class Petals(materials: List<Material>) {
    val entity = Entity()
    private val petals = petalMesh().let { mesh -> List(PETALS) { ModelEntity(mesh, materials[it % materials.size]) } }

    init {
        petals.forEach { entity.addChild(it) }
        entity.shadows(casts = false, receives = false)
        entity.enabled = false
    }

    /** [strength] is 0 when there is nothing to see. */
    fun tick(time: Float, strength: Float) {
        if (strength <= 0f) {
            if (entity.selfEnabled) entity.enabled = false
            return
        }
        if (!entity.selfEnabled) entity.enabled = true
        petals.forEachIndexed { i, petal ->
            // Spread by the golden ratio, so that no two fall together.
            val seed = i * 0.618f % 1f
            val fall = (seed + time * (0.13f + 0.05f * (i % 3))) % 1f
            val angle = i * 2.4f + time * 0.35f
            val reach = 0.06f + 0.2f * (i * 0.382f % 1f)
            petal.position =
                Vector3(
                    reach * cos(angle) + 0.02f * sin(time * 1.9f + i),
                    0.34f * (1 - fall) + 0.01f,
                    reach * sin(angle) + 0.02f * cos(time * 1.5f + i),
                )
            petal.quaternion = aboutY(time * 60f + i * 40f) * aboutX(50f * sin(time * 2.3f + i))
            // They appear in the air and are gone before they touch the grass.
            val size = strength * minOf(fall / 0.15f, (1 - fall) / 0.15f, 1f)
            petal.scale = Vector3(size, size, size)
        }
    }
}

/** A small oval, seen from both sides. */
private fun petalMesh(): MeshResource {
    val rim =
        (0 until 8).map {
            val a = 2 * PI * it / 8
            Vector3((0.0034 * cos(a)).toFloat(), 0f, (0.0055 * sin(a)).toFloat())
        }
    val fan = (1 until rim.size - 1).flatMap { listOf(0, it + 1, it) }
    val back = fan.chunked(3).flatMap { (a, b, c) -> listOf(a + rim.size, c + rim.size, b + rim.size) }
    return MeshResource.createWithMeshModel(
        MeshModel(
            positions = rim + rim,
            triangleIndices = fan + back,
            normals = rim.map { Vector3.UP } + rim.map { Vector3.DOWN },
            tangents = emptyList(),
            uv0 = (rim + rim).map { Vector2(0f, 0f) },
        ),
        BoundingBox(Vector3(-0.004f, -0.001f, -0.006f), Vector3(0.004f, 0.001f, 0.006f)),
        "petal",
    )
}
