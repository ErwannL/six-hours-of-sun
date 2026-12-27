package com.erwannl.sixhours

import com.pico.spatial.core.ecs.Entity
import sixhours.FLOWERS_LEAN
import sixhours.GRASS_LEANS
import sixhours.Kind
import sixhours.Place

/** How many groups of plants there are around a plot: models/borders.py. */
private const val GROUPS = 12

const val BORDER = "border_"

/** What is planted around the plot there. */
val Place.border
    get() = BORDER + land.name.lowercase()

/**
 * The plants around the plot, those on the lawn, and those at the feet of walls and trees. The rules know none of them, so
 * they throw no shadow, and none stops the player. They stand in the [breeze].
 */
class Greenery(private val model: Entity, private val breeze: Breeze, private val turned: Boolean) {
    init {
        model.shadows(casts = false)
        if (turned) model.quaternion = aboutY(180f)
        for (group in (0 until GROUPS).map { "$it" } + "lawn") {
            val outer = model.findEntity("sway_$group") ?: continue
            val inner = model.part("plants_$group") ?: continue
            val at = outer.position
            val way = if (turned) -1 else 1
            val along = breeze.wind.along(at.x.toDouble() * way, at.z.toDouble() * way)
            breeze.add(Sway(outer, inner, breeze.wind, { along }, if (group == "lawn") GRASS_LEANS * 0.7 else FLOWERS_LEAN).also { it.held = if (turned) 180.0 else 0.0 })
        }
        FEET.forEach { model.part(it.foot)?.enabled = false }
    }

    /** What grows at the foot of a [kind] of thing, to go wherever that goes. */
    fun footOf(kind: Kind): Entity? =
        if (kind !in FEET) null
        else model.part(kind.foot)?.clone(Entity.CloneOptions(recursive = true, shouldShareMaterialInstance = true))?.apply { enabled = true }

    private companion object {
        val FEET = listOf(Kind.HOUSE, Kind.TREE, Kind.SHED, Kind.FENCE)
        val Kind.foot
            get() = "foot_" + name.lowercase()
    }
}
