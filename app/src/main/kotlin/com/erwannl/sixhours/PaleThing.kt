package com.erwannl.sixhours

import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.resource.BlendingMode
import com.pico.spatial.core.math.Vector3
import kotlin.math.sin
import sixhours.Kind
import sixhours.Thing

private const val FAINT = 0.42f
private const val BREATH = 0.1f

/** The parts of each model that are not needed to know it by. What grows on it would cost more than all the rest. */
private val LEFT_OUT = listOf("plants", "tufts", "vine", "leaves", "nest_box")

/** The models that show [thing] in pale light, and the parts of each that do not. At full size a shed is a heap of boards: a plain block says more. */
internal fun paleModels(thing: Thing, plants: Boolean): Map<String, List<String>> =
    if (!plants && thing.kind.isWall) emptyMap()
    else if (thing.kind == Kind.BED) mapOf("bed" to LEFT_OUT) + if (plants) mapOf(thing.crop!!.model to emptyList()) else emptyMap()
    else mapOf(thing.kind.name.lowercase() to LEFT_OUT)

private val Kind.isWall
    get() = this == Kind.SHED || this == Kind.FENCE || this == Kind.HOUSE

/**
 * Where a hint wants a thing: the thing itself, made of pale light, breathing slowly. It throws no shadow, and nothing can touch it.
 * [ground] is a garden drawn at the size of the table. Of a bed [plants] show too, where there is room for so many triangles.
 */
class PaleThing(private val ground: Entity, private val plants: Boolean) {
    private var shown: Entity? = null
    private var files = emptyList<String>()
    private var closed = false

    /** Made for the first hint that is followed. Many players never ask for one. */
    private var light: Light? = null

    private class Light {
        // Its own front hides its back, or a shed would be a heap of boards.
        val paint = shining(0xFFF1C2, BlendingMode.TRANSPARENT).apply { setDepthWrite(true) }
    }

    /** Shows [thing] where it is told to be, or nothing. Whoever asks for another one meanwhile stops this. */
    suspend fun show(thing: Thing?) {
        clear()
        if (thing == null || closed) return
        val models = Visit.models
        val pale = Entity().apply { enabled = false }
        shown = pale
        val paint = (light ?: Light().also { light = it }).paint
        for ((name, leftOut) in paleModels(thing, plants)) {
            val file = models.onTable(name)
            // A twin with small pictures shares its shapes, and must not go before this does.
            models.keep(file)
            files += file
            val model = models.find(file) ?: continue
            if (closed || shown !== pale || !ground.valid) {
                model.destroy(true)
                return
            }
            for (part in leftOut) model.part(part)?.enabled = false
            model.paint(paint)
            pale.addChild(model)
        }
        // A crown of leaves is a ball for the rules too.
        if (thing.kind == Kind.TREE) pale.addChild(ball(Thing.CROWN.toFloat(), paint).at(0f, Thing.CROWN_HEIGHT.toFloat(), 0f))
        if (!plants && thing.kind.isWall) thing.kind.run { pale.addChild(box(width.toFloat(), height.toFloat(), depth.toFloat(), paint).at(0f, height.toFloat() / 2, 0f)) }
        pale.shadows(casts = false, receives = false)
        pale.position = Vector3((thing.x * SCALE).toFloat(), 0f, (thing.z * SCALE).toFloat())
        pale.quaternion = aboutY(if (thing.turned) 90f else 0f)
        pale.scale = Vector3(SCALE, SCALE, SCALE)
        ground.addChild(pale)
        pale.enabled = true
    }

    fun tick(time: Float) {
        if (shown != null) light?.paint?.setOpacity(FAINT + BREATH * sin(time * 2.5f))
    }

    private fun clear() {
        shown?.takeIf { it.valid }?.destroy(true)
        shown = null
        files.forEach(Visit.models::release)
        files.filter { it.isTwin && Visit.models.has(listOf(it.model)) }.forEach(Visit.models::forget)
        files = emptyList()
    }

    fun close() {
        if (closed) return
        closed = true
        clear()
        light?.paint?.takeIf { it.valid }?.close()
    }
}
