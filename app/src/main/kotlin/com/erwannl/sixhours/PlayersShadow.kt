package com.erwannl.sixhours

import android.util.Log
import com.pico.spatial.core.ecs.DynamicShadowComponent
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.ModelComponent
import com.pico.spatial.core.math.Vector3
import sixhours.Figure
import sixhours.OwnShadow

/** Whose shadow it is: models/player.py. */
internal const val PLAYER = "player"

/**
 * The player's own shadow in the full-size garden: long at sunrise, short at noon. A figure stands in their place, of which
 * only the shadow is drawn, so it lies on grass, beds and walls as every other. Where it stands: core OwnShadow.kt.
 */
class PlayersShadow(private val scene: InsideScene, private val hands: PlayersHands) {
    private val own = OwnShadow()
    private var body: Entity? = null
    private var shown: Figure? = null

    /** Once the player is there. If anything is not as it should be, they have no shadow, as before. */
    suspend fun load() {
        if (body != null || scene.closed) return
        val model = Visit.models.find(PLAYER) ?: return
        if (scene.closed || !model.throwsOnlyShadow()) return model.destroy(true).let {}
        val holder = Entity()
        holder.enabled = false
        holder.addChild(model)
        scene.land.addChild(holder)
        body = holder
        hands.join(model.part("arm_left") ?: return, model.part("arm_right") ?: return)
    }

    fun tick(seconds: Float) {
        val holder = body ?: return
        if (scene.closed) return
        val (eyes, ahead) = scene.eyesInGarden()
        val next = own.tick(eyes, ahead, scene.sunNow, scene.atRest, seconds.toDouble())
        hands.tick(next, seconds.toDouble())
        if (next === shown) return
        if ((next == null) != (shown == null)) holder.enabled = next != null
        shown = next
        if (next == null) return
        holder.position = next.at.metres()
        holder.quaternion = aboutY(next.turn.toFloat())
        holder.scale = Vector3(next.wide.toFloat(), next.tall.toFloat(), next.wide.toFloat())
    }
}

/** Whether nothing of it is drawn but its shadow. Nobody may ever stand inside a body. */
internal fun Entity.throwsOnlyShadow() =
    try {
        val parts = family().filter { it.components[ModelComponent::class.java] != null }
        parts.forEach { it.components.set(DynamicShadowComponent(true, false, true)) }
        parts.isNotEmpty() && parts.all { it.components[DynamicShadowComponent::class.java]?.shadowOnlyEnabled == true }
    } catch (e: RuntimeException) {
        Log.w(TAG, "the player stays without a shadow", e)
        false
    } catch (e: LinkageError) {
        Log.w(TAG, "this system knows no shadow without a body", e)
        false
    }

private const val TAG = "SixHours"
