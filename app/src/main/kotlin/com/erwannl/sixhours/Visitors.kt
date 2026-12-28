package com.erwannl.sixhours

import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.math.Vector3
import kotlin.math.hypot
import sixhours.Flight
import sixhours.Garden
import sixhours.Place
import sixhours.Quiet
import sixhours.Vec

private const val VISITOR = "visitor_"

/** Who comes by there: models/visitors.py. */
val Place.visitor
    get() = VISITOR + land.name.lowercase()

/** Of all borders and visitors only those of [place] stay, and what a garden still shows. */
fun Models.leaveOtherLife(place: Place) =
    names.filter { (it.startsWith(BORDER) || it.startsWith(VISITOR)) && it != place.border && it != place.visitor }.forEach(::forget)

/**
 * Swifts, geese or whoever comes by in this place, while the player stands still: see [Flight] for the way they take and
 * [Quiet] for the time. All places are in garden metres. Between two visits nothing of them is there.
 */
class Visitors(private val models: Models, private val place: Place) {
    val entity = Entity().apply { enabled = false }
    private val quiet = Quiet()
    private var birds = listOf<Bird>()
    private var flight: Flight? = null
    private var time = 0.0
    private var last: Vec? = null

    /** So many of a flock come. Whoever is in the air already goes on. */
    var most = Int.MAX_VALUE
    private var coming = listOf<Bird>()

    /** A model with wings, in a holder that carries it along. */
    private class Bird(model: Entity) {
        val holder = Entity().apply { addChild(model) }
        val wings = listOf("wing_left" to -1, "wing_right" to 1).mapNotNull { (name, side) -> model.part(name)?.let { it to side } }
        val tips = listOf("tip_left" to -1, "tip_right" to 1).mapNotNull { (name, side) -> model.part(name)?.let { it to side } }
    }

    /** Comes last of all. Whoever cannot be loaded does not come. */
    suspend fun load() {
        if (birds.isNotEmpty()) return
        val all = List(Flight.count(place.land)) { models.find(place.visitor) ?: return }
        // The garden may have closed meanwhile.
        if (!entity.valid) return all.forEach { it.destroy(true) }
        birds = all.map(::Bird)
        // High in the air: their shadows would be ones that the rules do not know.
        birds.forEach { entity.addChild(it.holder.shadows(casts = false)) }
    }

    /**
     * [eyes] is where the player is and [ahead] the way they look. They leave with the garden when it no
     * longer [stands] at its full size, and nobody new comes unless they [may].
     */
    fun tick(seconds: Float, garden: Garden, eyes: Vec, ahead: Vec, stands: Boolean, may: Boolean) {
        val moved = last?.let { hypot(eyes.x - it.x, eyes.z - it.z) } ?: 0.0
        last = eyes
        val now = flight
        if (now == null) {
            if (birds.isEmpty() || !quiet.tick(seconds.toDouble(), moved, stands && may)) return
            flight = Flight(place.land, garden, eyes, ahead)
            time = 0.0
            coming = birds.take(most)
            birds.drop(most).forEach { it.holder.enabled = false }
            entity.enabled = true
            return
        }
        time += seconds
        if (time >= now.lasts || !stands) {
            flight = null
            entity.enabled = false
            return
        }
        coming.forEachIndexed { i, bird ->
            val it = now.at(i, time)
            bird.holder.position = it.at.metres()
            bird.holder.quaternion = aboutY(it.turn.toFloat()) * aboutX(-it.nose.toFloat()) * aboutZ(it.bank.toFloat())
            val size = it.size.toFloat().coerceAtLeast(0.001f)
            bird.holder.scale = Vector3(size, size, size)
            for ((wing, side) in bird.wings) wing.quaternion = aboutZ(side * it.wings.toFloat())
            for ((tip, side) in bird.tips) tip.quaternion = aboutZ(side * it.tips.toFloat())
        }
    }
}
