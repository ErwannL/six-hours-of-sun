package com.erwannl.sixhours

import android.util.Log
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.math.Vector3
import kotlin.math.abs
import kotlin.math.sqrt
import sixhours.Lean
import sixhours.Thing
import sixhours.Vec
import sixhours.Wind

/** What cannot be sheared is turned about the middle of its group, but only by so much of it: some feet leave the ground. */
private const val TURNED_ONLY = 0.15

/** How long the wind takes to get up after the garden has come to rest, in seconds. */
private const val GETS_UP = 3f

/**
 * Plants that lean with the wind together, each about its own foot: see [Lean]. [inner] holds them and never moves
 * again. [outer] moves with every frame. The feet are [high] metres up, and [most] is how far they lean, in degrees.
 */
class Sway(private val outer: Entity, private val inner: Entity, private val wind: Wind, private val along: () -> Double, private val most: Double, high: Double = 0.0) {
    /** How far what holds them is turned about the vertical, in degrees. */
    var held = 0.0
        set(value) {
            if (field == value) return
            field = value
            face()
        }

    init {
        outer.position = Vector3(0f, high.toFloat(), 0f) + outer.position
        val down = (-high * sqrt(0.5)).toFloat()
        inner.position = Vector3(down, down, 0f)
        face()
    }

    private val turn
        get() = (wind.turn - held).toFloat()

    private fun face() {
        inner.quaternion = aboutZ(Lean.BACK.toFloat()) * aboutY(-turn)
        lean(0.0)
    }

    fun tick(time: Double, part: Double) = lean(wind.lean(along(), time, most) * part)

    fun lean(degrees: Double) {
        val lean = Lean(if (shears) degrees else degrees * TURNED_ONLY * 2)
        outer.quaternion = aboutY(turn) * aboutZ(lean.turn.toFloat())
        if (shears) outer.scale = Vector3(lean.longer.toFloat(), lean.shorter.toFloat(), 1f)
    }

    companion object {
        /** Whether this headset bends things: see [Trial]. Until that is known they are only turned. */
        var shears = false
    }
}

/**
 * Finds out whether this headset stretches what is turned inside of what is stretched, as [Lean] needs it. An engine
 * could also keep nothing but one turn and one scale for each thing. Then everything is turned as a whole, and less.
 * It works with things that have no shape, and asks the engine where a point of them ends up.
 */
private class Trial(private val stage: Entity) {
    private val inner = Entity().apply { quaternion = aboutZ(Lean.BACK.toFloat()) }
    private val outer = Entity().apply { addChild(inner) }
    private var frames = 0

    init {
        val lean = Lean(DEGREES)
        outer.quaternion = aboutZ(lean.turn.toFloat())
        outer.scale = Vector3(lean.longer.toFloat(), lean.shorter.toFloat(), 1f)
        stage.addChild(outer)
    }

    /** True once it is known. The engine gets some frames to take note of where things are, and takes none of what is not on show. */
    fun over(): Boolean {
        if (!stage.selfEnabled) return false
        if (++frames < 5) return false
        Sway.shears =
            try {
                val at = inner.convertPositionTo(Vector3(0.5f, 1f, 0f), stage)
                val (x, y) = Lean(DEGREES).of(0.5, 1.0)
                abs(at.x - x) + abs(at.y - y) + abs(at.z) < 0.02
            } catch (e: Exception) {
                Log.w("SixHours", "no way to tell how the wind bends things", e)
                false
            }
        Log.i("SixHours", if (Sway.shears) "the wind bends the plants" else "the wind only turns the plants")
        outer.destroy(true)
        return true
    }

    private companion object {
        const val DEGREES = 24.0
    }
}

/** All that the wind moves in the full-size garden, which stands on [stage]. */
class Breeze(val wind: Wind, stage: Entity) {
    // Once is enough for as long as the app runs.
    private var trial: Trial? = if (Sway.shears) null else Trial(stage)
    private val sways = mutableListOf<Sway>()
    private val held = mutableMapOf<String, Sway>()
    private var time = 0.0
    private var up = 0f

    /** Puts [plants] into something that sways, and gives that back. [at] is where they stand. */
    fun put(plants: Entity, most: Double, at: Vec = Vec(0.0, 0.0, 0.0), turned: Double = 0.0): Entity {
        val inner = Entity()
        val outer = Entity().apply { addChild(inner) }
        inner.addChild(plants)
        outer.position = at.metres()
        val along = wind.along(at.x, at.z)
        add(Sway(outer, inner, wind, { along }, most).also { it.held = turned })
        return outer
    }

    /** The same for a pair of nodes that stand in a model already. */
    fun add(sway: Sway) {
        sways += sway
    }

    /** The plants of a bed, which go where the bed goes. */
    fun carry(id: String, outer: Entity, inner: Entity, most: Double, high: Double, where: () -> Thing?) {
        val sway = Sway(outer, inner, wind, { where()?.let { wind.along(it.x, it.z) } ?: 0.0 }, most, high)
        add(sway)
        held[id] = sway
    }

    fun place(things: List<Thing>) = things.forEach { held[it.id]?.held = if (it.turned) 90.0 else 0.0 }

    /** What stands on a stem of its own, like the crown of a tree, just leans about its foot. */
    fun crown(most: Double, thing: Thing) =
        aboutY(wind.turn.toFloat()) * aboutZ(-(wind.lean(wind.along(thing.x, thing.z), time, most) * up).toFloat()) * aboutY(-wind.turn.toFloat())

    fun tick(seconds: Float, blows: Boolean) {
        if (blows && trial?.over() == true) trial = null
        time += seconds
        up = (up + (if (blows) seconds else -seconds) / GETS_UP).coerceIn(0f, 1f)
        for (it in sways) it.tick(time, up.toDouble())
    }
}
