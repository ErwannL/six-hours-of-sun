package com.erwannl.sixhours

import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.ModelComponent
import com.pico.spatial.core.ecs.OpacityControllerComponent
import com.pico.spatial.core.math.Vector3
import kotlin.math.roundToInt
import sixhours.softly

/** How long somebody who comes late takes to be there, and how long the grass takes to come up, in seconds. */
private const val COMES = 1.0f
private const val GROWS = 1.4f

/** Each step waits for the render thread, once for each part. */
private const val STEPS = 10

/** How much there is of something, from 0 to 1. Without the component it is drawn as solid as before. */
internal fun Entity.solid(part: Float) {
    if (part >= 1f) {
        components.remove(OpacityControllerComponent::class.java)
        return
    }
    components[OpacityControllerComponent::class.java]?.let { it.opacity = part } ?: components.set(OpacityControllerComponent(part))
}

/** What was not ready when the garden grew, and comes when the player is there already: out of thin air, but softly. */
class Newcomers {
    private class One(val parts: List<Entity>, var over: Float = 0f, var drawn: Int = 0)

    private val fading = mutableListOf<One>()
    private val growing = mutableListOf<Pair<Entity, FloatArray>>()

    fun fadeIn(all: Entity) {
        val parts = all.family().filter { it.components[ModelComponent::class.java] != null }
        parts.forEach { it.solid(0f) }
        fading += One(parts)
    }

    /** Grass, whose feet are at the bottom of [blades]. */
    fun growUp(blades: Entity) {
        blades.scale = Vector3(1f, 0.02f, 1f)
        growing += blades to floatArrayOf(0f)
    }

    fun tick(seconds: Float) {
        // One after the other, so that there is never much to do at once.
        fading.firstOrNull()?.let { one ->
            one.over += seconds
            val next = (softly((one.over / COMES).toDouble()) * STEPS).roundToInt()
            if (next != one.drawn) {
                one.drawn = next
                one.parts.forEach { if (it.valid) it.solid(next / STEPS.toFloat()) }
            }
            if (next == STEPS) fading.removeAt(0)
        }
        growing.removeAll { (blades, over) ->
            over[0] += seconds
            val part = softly((over[0] / GROWS).toDouble()).toFloat()
            if (blades.valid) blades.scale = Vector3(1f, 0.02f + 0.98f * part, 1f)
            part >= 1f || !blades.valid
        }
    }
}
