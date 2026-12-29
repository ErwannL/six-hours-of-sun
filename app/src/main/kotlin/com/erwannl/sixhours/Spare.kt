package com.erwannl.sixhours

import android.util.Log
import com.pico.spatial.core.ecs.Entity
import kotlin.math.hypot
import sixhours.Steady
import sixhours.Vec

/**
 * Parts of the models that throw no shadow in the full-size garden, from step [from] on: see [Steady]. A shadow costs its
 * part a second time. [part] is null for the whole model.
 */
internal class NoShadow(val file: String, val part: String?, val from: Int)

/**
 * Step 0 is for everybody, and nobody can see it: the grass that hangs over the boards of a bed is grass like the lawn,
 * whose blades throw none either, and the panes lie inside the walls. Step 1 is what lies flat or leans on something
 * that is larger: its shadow falls on itself, or into the shadow of the other. Every one of them still gets shade.
 */
internal val NO_SHADOW =
    listOf(NoShadow("bed", "tufts", 0)) +
        HOUSES.map { NoShadow(it, "glass", 0) } +
        HOUSES.map { NoShadow(it, "vine", 1) } +
        listOf("fern", "fern_sad", "lettuce", "lettuce_sad", "lettuce_dry", "strawberry", "strawberry_sad", "strawberry_dry").map { NoShadow(it, "plants", 1) } +
        listOf(NoShadow("shed", "plants", 1), NoShadow("barrel", "plants", 1), NoShadow("cold_frame", "plants", 1), NoShadow("cold_frame", "glass", 1), NoShadow("stepping_stones", null, 1))

/** What was spared so far, for as long as the app runs. A new garden is made without it, so that nothing goes before the player's eyes twice. */
object Spared {
    var step = 0
}

/** A copy of the model [name] that throws no more shadows than it has to by now. */
internal fun Entity.shadowsOf(name: String, step: Int = Spared.step) = apply {
    shadows()
    NO_SHADOW.filter { it.file == name && it.from <= step }.forEach { withoutShadow(it.part) }
}

internal fun Entity.withoutShadow(part: String?) = (if (part == null) this else part(part))?.shadows(casts = false)

/** One after the other, in seconds. What the player looks at waits this long for them to look elsewhere. */
private const val EACH = 0.3f
private const val WAITS = 15f

/** A shadow that may go: [part] of [model], which stands at [at]. */
class Caster(val at: Vec, val model: Entity, val part: String?)

/** Watches the frames of one visit, and takes away what a slow headset is spared: [casters] tells what of that is here. */
class Sparing(private val casters: (step: Int) -> List<Caster>) {
    private val steady = Steady(Spared.step)
    private val going = mutableListOf<Caster>()
    private var since = 0f

    /** [eyes] is where the player is and [ahead] where they look, both in the garden. */
    fun tick(seconds: Float, calm: Boolean, eyes: Vec, ahead: Vec) {
        // What is still on its way out has not helped yet.
        if (steady.tick(seconds.toDouble(), calm && going.isEmpty())) {
            Spared.step = steady.step
            going += casters(steady.step)
            since = 0f
            Log.i(LOG, "the headset is spared, step ${steady.step}: ${going.size} shadows go")
        }
        if (going.isEmpty()) return
        since += seconds
        if (since < EACH) return
        val next = going.firstOrNull { !inSight(it.at, eyes, ahead) } ?: (if (since > WAITS) going.first() else return)
        going -= next
        // The others have waited as long.
        if (inSight(next.at, eyes, ahead)) since -= EACH else since = 0f
        if (next.model.valid) next.model.withoutShadow(next.part)
    }

    private fun inSight(at: Vec, eyes: Vec, ahead: Vec): Boolean {
        val (x, z) = at.x - eyes.x to at.z - eyes.z
        return x * ahead.x + z * ahead.z > 0.5 * hypot(x, z) * hypot(ahead.x, ahead.z)
    }
}
