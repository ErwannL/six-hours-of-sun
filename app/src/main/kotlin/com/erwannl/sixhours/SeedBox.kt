package com.erwannl.sixhours

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.ModelEntity
import com.pico.spatial.core.ecs.resource.BlendingMode
import com.pico.spatial.core.ecs.resource.MeshModel
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.ecs.resource.TextureResource
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.Vector2
import com.pico.spatial.core.math.Vector3
import kotlin.math.pow
import sixhours.BoxLid
import sixhours.LID_BOARDS
import sixhours.Shape
import sixhours.Stand
import sixhours.Vec

/** The model of the lid. It is there for the first look only. */
const val LID = "lid"

/** Where the enamel plates are on the box, from the middle of the garden, in its metres: models/box.py leaves room for them. */
private const val PLATE_OUT = 5.605f
private const val PLATE_HIGH = -0.76f
private const val PLATE_HALF = 1.40f
private const val PLATE_TALL = 0.306f

/** The lanterns on its corners. */
private const val LANTERN_OUT = 5.42f
private const val LANTERN_HIGH = 0.06f
private const val LANTERN_GLOW = 1.9f

/**
 * The father's seed box, in which the garden on the table stands. The model has its wood, drawers and brass. Here is what
 * changes: the name on its plates, the light in its lanterns, and the lid that opens over the first garden.
 */
class SeedBox(private val table: Entity) {
    private val enamel = matt(BlendingMode.OPAQUE, 0x17406F, rough = 0.3f)
    private val names = ModelEntity(kept("name plates") { platesMesh() }, enamel).apply { enabled = false }
    private var picture: TextureResource? = null
    private var written: Pair<String, String>? = null

    private val flame =
        shining(0xFFB04A, BlendingMode.ADD).apply {
            setDepthWrite(false)
            setBaseColorTexture(kept("lantern light") { TextureResource.create(glowPicture { far -> 0.95 * (1 - far).coerceAtLeast(0.0).pow(2.0) }) })
        }
    private val lights =
        listOf(-1f to -1f, 1f to -1f, 1f to 1f, -1f to 1f).map { (x, z) ->
            ModelEntity(kept("lantern square") { squareMesh(LANTERN_GLOW * SCALE) }, flame)
                .at(x * LANTERN_OUT * SCALE, LANTERN_HIGH * SCALE, z * LANTERN_OUT * SCALE)
                .apply { enabled = false }
        }

    init {
        (lights + names).forEach { table.addChild(it) }
        names.shadows(casts = false)
        lights.forEach { it.shadows(casts = false, receives = false) }
    }

    /** Writes the name of the garden and its [place] on all four sides, so that one of them can always be read. */
    suspend fun write(title: String, place: String) {
        if (written == title to place) return
        val next = notLost { TextureResource.create(plate(title, place)) }
        if (closed) return next.close()
        written = title to place
        enamel.setBaseColor(colour(0xFFFFFF))
        enamel.setBaseColorTexture(next)
        picture?.close()
        picture = next
        names.enabled = true
    }

    /** The light of the lanterns, from 0 by day to 1 at the ends of it. They always face the player. */
    fun light(lamps: Float) {
        // They are lit before the windows are.
        val part = (lamps * 2).coerceAtMost(1f)
        val on = part > 0.02f
        if (lights[0].selfEnabled != on) lights.forEach { it.enabled = on }
        if (on) flame.setBaseColor(Color4(part, 0.66f * part, 0.28f * part, 1f))
    }

    fun face(stand: Stand) = lights.forEach { it.quaternion = lightTowards(stand.sight) }

    private var lid: BoxLid? = null
    private var boards = listOf<Pair<Pose, Entity>>()
    private var model: Entity? = null
    private var onOpens: () -> Unit = {}

    /** For the very first look at the table: a closed lid, if its [model] is here. Nobody waits for it. */
    fun close(model: Entity, first: Boolean, onOpens: () -> Unit) {
        val parts = listOf("east", "west").flatMap { side -> List(LID_BOARDS) { model.part("${side}_$it") } }
        if (closed || parts.any { it == null }) return model.destroy(true).let {}
        this.model = model
        this.onOpens = onOpens
        boards = parts.map { Pose(it!!) to it }
        lid = BoxLid(first)
        table.addChild(model.shadows())
        show()
    }

    val open
        get() = lid == null

    /** Whether nothing lies over somebody who stands [x] metres from the middle and is [wide] to each side. */
    fun clears(x: Double, wide: Double) = lid?.clears(x, wide) != false

    /** Whoever takes something has an open box at once. True if it was not open yet. */
    fun openAtOnce(): Boolean {
        val lid = lid ?: return false
        lid.openAtOnce()
        show()
        return true
    }

    /** True in the frame in which the last board is gone. */
    fun tick(seconds: Float): Boolean {
        val lid = lid ?: return false
        val moved = lid.moves
        lid.tick(seconds.toDouble())
        if (!moved && lid.moves) onOpens()
        show()
        return lid.open
    }

    private fun show() {
        val lid = lid ?: return
        for ((n, part) in boards.withIndex()) {
            val (pose, entity) = part
            val at = lid.board(n % LID_BOARDS)
            if (at == null) {
                if (entity.selfEnabled) entity.enabled = false
                continue
            }
            val side = if (n < LID_BOARDS) 1 else -1
            pose.position = Vec(side * at.x, at.y, 0.0).metres()
            pose.quaternion = aboutZ((side * at.tilt).toFloat())
        }
        if (!lid.open) return
        // It comes once, so nothing of it stays.
        this.lid = null
        boards = emptyList()
        model?.destroy(true)
        model = null
        Visit.models.forget(LID)
    }

    private var closed = false

    /** The entities go with the table. */
    fun close() {
        closed = true
        lid = null
        picture?.takeIf { it.valid }?.close()
        listOf(enamel, flame).forEach { if (it.valid) it.close() }
    }
}

/** White on blue, in a white line, like the plate at the corner of a street in the south. */
private fun plate(title: String, place: String): Bitmap {
    val wide = 512
    val high = 112
    val bitmap = Bitmap.createBitmap(wide, high, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    canvas.drawColor(0xFF17406F.toInt())
    val pen = Paint(Paint.ANTI_ALIAS_FLAG)
    pen.style = Paint.Style.STROKE
    pen.strokeWidth = 2.5f
    pen.color = 0xFFF4EFE0.toInt()
    canvas.drawRoundRect(RectF(7f, 7f, wide - 7f, high - 7f), 10f, 10f, pen)
    pen.style = Paint.Style.FILL
    pen.textAlign = Paint.Align.CENTER
    pen.typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
    fun line(words: String, size: Float, middle: Float, colour: Int) {
        pen.textSize = size
        val room = wide - 60f
        pen.measureText(words).let { if (it > room) pen.textSize = size * room / it }
        pen.color = colour
        canvas.drawText(words, wide / 2f, middle - (pen.ascent() + pen.descent()) / 2, pen)
    }
    line(title, 48f, 43f, 0xFFFBF7EA.toInt())
    line(place, 23f, 84f, 0xFFF0C868.toInt())
    return bitmap
}

/** Four plates, one for each side of the box, in one shape. */
private fun platesMesh(): MeshResource {
    val spots = mutableListOf<Vector3>()
    val normals = mutableListOf<Vector3>()
    for ((x, z) in listOf(0f to 1f, 1f to 0f, 0f to -1f, -1f to 0f)) for ((u, v) in CORNERS) {
        // To the right of somebody who looks at this side.
        val (rightX, rightZ) = z to -x
        spots += Vector3(x * PLATE_OUT + rightX * u * PLATE_HALF, PLATE_HIGH + v * PLATE_TALL, z * PLATE_OUT + rightZ * u * PLATE_HALF) * SCALE
        normals += Vector3(x, 0f, z)
    }
    val reach = PLATE_OUT * SCALE + 0.001f
    return MeshResource.createWithMeshModel(
        MeshModel(
            positions = spots,
            triangleIndices = (0 until 4).flatMap { listOf(4 * it, 4 * it + 1, 4 * it + 2, 4 * it, 4 * it + 2, 4 * it + 3) },
            normals = normals,
            tangents = emptyList(),
            uv0 = List(4) { CORNERS.map { (u, v) -> Vector2((u + 1) / 2, (v + 1) / 2) } }.flatten(),
        ),
        boxBetween(Vector3(-reach, (PLATE_HIGH - PLATE_TALL) * SCALE, -reach), Vector3(reach, (PLATE_HIGH + PLATE_TALL) * SCALE, reach)),
        "plates",
    )
}

private val CORNERS = listOf(-1f to -1f, 1f to -1f, 1f to 1f, -1f to 1f)

/** What core has made of brass, as the headset wants it. It lies within [reach] of the middle. */
internal fun Shape.mesh(name: String, reach: Float) =
    MeshResource.createWithMeshModel(
        MeshModel(
            positions = points.map { it.inTable() },
            triangleIndices = triangles,
            normals = normals.map { it.inTable() },
            tangents = emptyList(),
            uv0 = points.map { Vector2(0f, 0f) },
        ),
        boxBetween(Vector3(-reach, -reach, -reach), Vector3(reach, reach, reach)),
        name,
    )

private fun Vec.inTable() = Vector3(x.toFloat(), y.toFloat(), z.toFloat())
