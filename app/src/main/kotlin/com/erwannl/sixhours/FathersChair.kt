package com.erwannl.sixhours

import androidx.compose.runtime.snapshotFlow
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.math.Vector3
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import sixhours.CHAIR_GARDEN
import sixhours.Garden
import sixhours.Vec
import sixhours.chairByFerns

/** The garden has a moment for itself first, in milliseconds. */
private const val COMES_AFTER = 1600L

/**
 * "He took his chair out to the ferns this evening." It stands there as soon as that garden is solved, and as long as it is:
 * in [ground], which is measured in garden metres times [metre], for somebody whose [eye] is in garden metres.
 */
suspend fun fathersChair(game: Game, ground: Entity, metre: Float, eye: () -> Vec) {
    var chair: Entity? = null
    snapshotFlow { game.garden.takeIf { game.solved && game.letter?.garden == CHAIR_GARDEN } }
        .collectLatest { garden: Garden? ->
            val at = garden?.chairByFerns(eye())
            if (at == null) {
                chair?.takeIf { it.valid }?.enabled = false
                return@collectLatest
            }
            delay(COMES_AFTER)
            val it = chair ?: Visit.models.find("chair")?.shadows() ?: return@collectLatest
            chair = it
            if (!it.valid) return@collectLatest
            if (!ground.valid) return@collectLatest it.destroy(true).let {}
            it.position = Vector3(at.x.toFloat() * metre, 0f, at.z.toFloat() * metre)
            it.quaternion = aboutY(at.turn.toFloat())
            it.scale = Vector3(0.01f, 0.01f, 0.01f) * metre
            ground.addChild(it)
            it.enabled = true
            animate(0.5) { part -> (metre * (1 - (1 - part) * (1 - part)).toFloat().coerceAtLeast(0.01f)).let { size -> it.scale = Vector3(size, size, size) } }
        }
}
