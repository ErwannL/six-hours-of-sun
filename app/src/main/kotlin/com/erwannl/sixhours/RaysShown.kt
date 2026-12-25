package com.erwannl.sixhours

import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import com.pico.spatial.core.math.Vector3
import sixhours.EASEL_AT
import sixhours.TIPPED
import sixhours.Stand
import sixhours.bedUnder

/** Who steals the light of a bed, and when: the rays, the glow and the names, for the bed that [watch] has. */
class SunThieves(private val game: Game, private val scene: Scene) {
    val watch = RayWatch(game)
    private val rays = Rays(scene.table)
    val names = ThiefNames(scene.root)

    /** Follows the game until the table closes. */
    suspend fun follow() = coroutineScope {
        launch {
            snapshotFlow { Triple(watch.thieves, game.garden, game.tableTurn) }
                .collect { (thieves, garden, turn) ->
                    rays.show(thieves, garden, game.hour, game.sun.neverSets)
                    names.show(thieves, garden, Stand(TIPPED, turn.toDouble()), game.sun.direction(game.hour))
                }
        }
        launch { snapshotFlow { game.hour }.collect { rays.showHour(it) } }
        // Another garden, the tour, or a golden day that wants the table for itself.
        launch { snapshotFlow { game.page }.drop(1).collect { watch.dismiss() } }
        launch { snapshotFlow { game.solved }.collect { if (it) watch.dismiss() } }
    }

    /** The player took hold of something. */
    fun grabbed(id: String?) = if (id != null && isBed(id)) watch.show(id) else watch.touch()

    /** A short pinch on a thing. True if it turns: a bed first shows its light. */
    fun tapTurns(id: String): Boolean {
        if (isBed(id)) return watch.tapTurns(id)
        watch.touch()
        return true
    }

    /** A short pinch on the lawn, at [spot] in the volume. A bed that is dug in cannot be taken, but it can be asked. */
    fun tappedLawn(spot: Vector3?) {
        val at = spot?.let { scene.ontoTable(it - EASEL_AT.metres(), pointing = false).inGarden() }
        val bed = at?.let { game.garden.bedUnder(it, scene.stand.sight) }
        if (bed == null) watch.dismiss() else watch.toggle(bed.id)
    }

    fun tick(seconds: Float) {
        watch.tick(seconds)
        rays.tick(seconds, scene.stand.eye)
        names.tick(seconds)
    }

    fun close() = rays.close()

    private fun isBed(id: String) = game.garden.beds.any { it.id == id }
}
