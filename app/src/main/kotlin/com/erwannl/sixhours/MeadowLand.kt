package com.erwannl.sixhours

import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.math.Vector3
import sixhours.GrassPiece
import sixhours.MEADOW_PIECES
import sixhours.PIECES_HALF
import sixhours.groundHigh
import sixhours.landLow
import sixhours.meadowSinks
import sixhours.outFor
import sixhours.plantsHigh
import sixhours.size

/** What the pieces of grass are called in the model of the [MEADOW]. */
private const val PIECE = "spread_"

/** The meadow that spreads lies so much lower than the lawn, in garden metres. Its middle parts are a little higher: models/sky.py. */
private const val UNDER_LAWN = -0.08f

/**
 * The meadow that spreads around the small garden as it grows, made of a few pieces that come up one after the other: see
 * core Mist.kt. They wear the picture of the true meadow, under the same light, so nobody sees the one become the other.
 */
class MeadowLand(garden: Entity) {
    private class Grass(val piece: GrassPiece, val entity: Entity, var size: Float = 0f)

    private val all = Entity().apply { enabled = false }
    private val grass = mutableListOf<Grass>()
    private var low = 0f

    init {
        garden.addChild(all)
    }

    val isHere
        get() = grass.isNotEmpty()

    /** Takes its pieces out of [field], the model of the meadow, where they are not seen, a few in each frame. */
    suspend fun lay(field: Entity, wanted: () -> Boolean) {
        val kinds = PIECES_HALF.indices.map { field.part("$PIECE$it") ?: return }
        val laid = mutableListOf<Grass>()
        for ((i, piece) in MEADOW_PIECES.withIndex()) {
            if (i % PIECES_HALF.size == 0) breathe()
            if (!wanted()) return
            val one = kinds[piece.ring].clone(Entity.CloneOptions(recursive = true, shouldShareMaterialInstance = true)) ?: return
            one.quaternion = aboutY(piece.turn.toFloat())
            one.enabled = false
            all.addChild(one.shadows(casts = false))
            laid += Grass(piece, one)
        }
        // Not before all of it is there.
        grass += laid
    }

    /** [spread] of it has come, from 0 to 1, and so much of the country that rises through it. Then it is not needed any more. */
    fun show(spread: Double, comes: Double) {
        if (!isHere) return
        val on = spread > 0.0 && comes < 1.0
        if (on != all.selfEnabled) all.enabled = on
        if (!on) return
        val sinks = -meadowSinks(comes).toFloat()
        if (sinks != low) {
            low = sinks
            all.position = Vector3(0f, sinks, 0f)
        }
        // Only what moves: a few of them at any time.
        for (it in grass) {
            val size = it.piece.size(spread).toFloat()
            if (size == it.size) continue
            if ((size == 0f) != (it.size == 0f)) it.entity.enabled = size > 0f
            it.size = size
            if (size == 0f) continue
            val out = outFor(size.toDouble()).toFloat()
            it.entity.position = Vector3(it.piece.x.toFloat() * out, UNDER_LAWN, it.piece.z.toFloat() * out)
            it.entity.scale = Vector3(size, size, size)
        }
    }
}

/** Takes the pieces of grass out of sight, in a [field] that is itself on show. */
fun hidePieces(field: Entity) = PIECES_HALF.indices.forEach { field.part("$PIECE$it")?.enabled = false }

/**
 * Puts one part of the country, or of what grows around the plot, as high as it is when so much of all of it has come. If
 * it is known how much had come [before], only what has changed since is touched.
 */
fun Entity.riseFromGround(comes: Double, ground: Boolean, before: Double? = null) {
    val on = comes > 0.0
    if (on != selfEnabled) enabled = on
    if (!on) return
    // As long as it was not there, nobody had told it anything.
    val last = before?.takeIf { it > 0.0 }
    fun high(comes: Double) = if (ground) groundHigh(comes) else plantsHigh(comes)
    if (last == null || high(last) != high(comes)) scale = Vector3(1f, high(comes).toFloat(), 1f)
    if (last == null || landLow(last) != landLow(comes)) position = Vector3(0f, -landLow(comes).toFloat(), 0f)
}
