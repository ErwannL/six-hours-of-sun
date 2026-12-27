package com.erwannl.sixhours

import android.graphics.Bitmap
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.ModelEntity
import com.pico.spatial.core.ecs.resource.BlendingMode
import com.pico.spatial.core.ecs.resource.MeshModel
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.ecs.resource.TextureResource
import com.pico.spatial.core.math.Vector2
import com.pico.spatial.core.math.Vector3
import kotlin.math.abs
import kotlin.math.exp
import sixhours.SkyPath
import sixhours.Span
import sixhours.Sun
import sixhours.sunny

/** Just behind the sun, which rides on it, and before the clouds. The hills hide what lies low. */
private const val PATH_AWAY = 91.0

/** The picture that colours it: the day from left to right. */
private const val PARTS = 512
private const val HIGH = 4

/** Nobody asks yet: a thread of gold. For a bed that is asked, gold where it has sun, and a quiet blue where something takes it. */
private const val PLAIN = 0xF9CF7A
private const val SUNNY = 0xFFCB66
private const val SHADY = 0x4A6596

/** How strong each of the four layers is, and nothing at all while nobody asks: while the sun is pulled along it, and for a bed. */
private const val PULLED = 0.14f
private const val STRONG = 0.26f

/** How strong it gets in how many steps: each one waits for the render thread. */
private const val STEPS = 12

/** The sun's whole way across the sky of the full-size garden. It knows the bed that the player asks about. */
class PathInSky(private val sky: Entity, private val sun: Sun) {
    val day = sun.dayOfYear
    private val paint = shining(0xFFFFFF, BlendingMode.TRANSPARENT).apply { setDepthWrite(false) }
    private val shape = SkyPath(sun).takeIf { it.triangles.isNotEmpty() }?.mesh()
    private val body = shape?.let { ModelEntity(it, paint).shadows(casts = false, receives = false) }

    /** The colours for the bed, and for no bed. */
    private var picture: TextureResource? = null
    private val plain by lazy { kept("plain path") { picture(IntArray(HIGH) { opaque(PLAIN) }) } }
    private var asked: List<Span>? = null

    private var strength = 0f
    private var drawn = 0f

    /** False while the sky comes or goes. */
    var on = true

    /** Whether the sun is on its way, in a hand or by itself. */
    var pulled = false

    init {
        body?.let {
            it.enabled = false
            paint.setOpacity(0f)
            paint.setBaseColorTexture(plain)
            sky.addChild(it)
        }
    }

    /** The day of the bed that is asked about, or null. */
    fun ask(spans: List<Span>?) {
        if (body == null || spans == asked) return
        asked = spans
        // The colours stay until they have faded: see [tick].
        if (spans == null) return
        val next = picture(spans.sunny(sun, PARTS).map { opaque(if (it) SUNNY else SHADY) }.toIntArray())
        paint.setBaseColorTexture(next)
        picture?.close()
        picture = next
    }

    fun tick(seconds: Float) {
        if (body == null) return
        val aim = if (!on) 0f else if (asked != null) STRONG else if (pulled) PULLED else 0f
        if (strength == aim) return fadeOut()
        strength += (aim - strength) * (1 - exp(-seconds * 6f))
        if (abs(strength - aim) < 0.004f) strength = aim
        val next = if (strength == aim) aim else (strength / STRONG * STEPS).toInt() * STRONG / STEPS
        if (next == drawn) return
        drawn = next
        body.enabled = next > 0f
        paint.setOpacity(next)
    }

    /** Another date is on show, which has a path of its own. */
    fun vanish() {
        asked = null
        strength = 0f
        drawn = 0f
        body?.enabled = false
        paint.setOpacity(0f)
        fadeOut()
    }

    private fun fadeOut() {
        if (asked != null || picture == null) return
        paint.setBaseColorTexture(plain)
        picture?.close()
        picture = null
    }

    /** After the entities are gone. */
    fun close() = listOfNotNull(paint, shape, picture).forEach { if (it.valid) it.close() }
}

private fun opaque(hex: Int) = (0xFF shl 24) or hex

private fun picture(row: IntArray) =
    TextureResource.create(Bitmap.createBitmap(IntArray(row.size * HIGH) { row[it % row.size] }, row.size, HIGH, Bitmap.Config.ARGB_8888))

private fun SkyPath.mesh(): MeshResource {
    val reach = PATH_AWAY.toFloat()
    return MeshResource.createWithMeshModel(
        MeshModel(
            positions = points.map { (at, _) -> (at * PATH_AWAY).metres() },
            triangleIndices = triangles,
            normals = points.map { (at, _) -> (at * -1.0).metres() },
            tangents = emptyList(),
            // To the middle of the outer parts, never past them.
            uv0 = points.map { (_, part) -> Vector2(((0.5 + part * (PARTS - 1)) / PARTS).toFloat(), 0.5f) },
        ),
        boxBetween(Vector3(-reach, -reach, -reach), Vector3(reach, reach, reach)),
        "path in the sky",
    )
}
