package com.erwannl.sixhours

import android.util.Log
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Vector3
import kotlin.math.abs
import kotlin.math.sqrt
import sixhours.CROWN_BY_A_HAIR
import sixhours.Hair
import sixhours.LEANS_BY_A_HAIR
import sixhours.Lean
import sixhours.THIRDS
import sixhours.Thing
import sixhours.Vec
import sixhours.Wind
import sixhours.between
import sixhours.pressed

/** What cannot be sheared is turned about the middle of its group, but only by so many degrees in the strongest gust: some feet leave the ground. */
private const val TURNED_ONLY = 0.9

/** What leans less than this is not pressed down either, in degrees: a tall plant that gets shorter looks like rubber. */
private const val STIFF = 8.0

/** How long the wind takes to get up after the garden has come to rest, in seconds. */
private const val GETS_UP = 3f

/**
 * Plants that lean with the wind together, each about its own foot: see [Lean]. [inner] holds them and never moves
 * again. [outer] moves with every frame. The feet are [high] metres up, and [most] is how far they lean, in degrees.
 */
class Sway(private val outer: Entity, private val inner: Entity, private val wind: Wind, private val along: () -> Double, private val most: Double, private val high: Double = 0.0) {
    /** How far what holds them is turned about the vertical, in degrees. */
    var held = 0.0
        set(value) {
            if (field == value) return
            field = value
            face()
        }

    /** Whether [inner] is turned back by [Lean.BACK]. */
    private var askew = false
    private val hair = Hair(LEANS_BY_A_HAIR)

    init {
        outer.position = Vector3(0f, high.toFloat(), 0f) + outer.position
        face()
    }

    private val turn
        get() = (wind.turn - held).toFloat()

    private fun face() {
        hair.forget()
        set(askew = shears)
        lean(0.0)
    }

    /** Askew for the shear, whose stretch lies across the plants. Without it the scale has to have their own axes. */
    private fun set(askew: Boolean) {
        this.askew = askew
        val down = (-high * sqrt(0.5)).toFloat()
        inner.position = if (askew) Vector3(down, down, 0f) else Vector3(0f, (-high).toFloat(), 0f)
        inner.quaternion = if (askew) aboutZ(Lean.BACK.toFloat()) * aboutY(-turn) else aboutY(-turn)
    }

    fun tick(time: Double, part: Double) = lean(wind.lean(along(), time, most) * part)

    /** The same, but [towards] somewhere else than down the wind, unless they do so within [near] degrees already. */
    fun lean(degrees: Double, towards: Double, near: Double) {
        if (abs(between(turn.toDouble(), towards)) > near) held = wind.turn - towards
        lean(degrees)
    }

    fun lean(degrees: Double) {
        if (askew != shears) {
            hair.forget()
            set(shears)
        }
        // While the garden grows the air stands still, and most of a gust is less than an eye can see from one frame to the next.
        if (!hair.moves(degrees)) return
        if (shears) {
            val lean = Lean(degrees)
            outer.quaternion = aboutY(turn) * aboutZ(lean.turn.toFloat())
            outer.scale = Vector3(lean.longer.toFloat(), lean.shorter.toFloat(), 1f)
            return
        }
        outer.quaternion = aboutY(turn) * aboutZ(-(degrees * minOf(TURNED_ONLY / most, 0.3)).toFloat())
        if (most > STIFF) outer.scale = Vector3(1f, pressed(degrees).toFloat(), 1f)
    }

    companion object {
        /** Whether this headset bends things: see [Trial]. Until that is known they are pressed down. */
        var shears = false
    }
}

/**
 * Finds out whether this headset stretches what is turned inside of what is stretched, as [Lean] needs it. An engine
 * could also keep nothing but one turn and one scale for each thing. Then everything is turned as a whole, by a hair, and pressed down.
 * It works with things that have no shape, and asks the engine where a point of them ends up.
 */
internal class Trial(private val stage: Entity) {
    private val inner = Entity().apply { quaternion = aboutZ(Lean.BACK.toFloat()) }
    private val outer = Entity().apply { addChild(inner) }
    private var frames = 0

    /** Turned, but not stretched: every engine knows where this one is. As long as this one does not, it has not looked yet. */
    private val control = Entity().apply { quaternion = aboutZ(90f) }

    init {
        stage.addChild(control)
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
                val known = control.convertPositionTo(Vector3(1f, 0f, 0f), stage)
                if (abs(known.x) + abs(known.y - 1) + abs(known.z) > 0.02 && frames < LONGEST) return false
                val at = inner.convertPositionTo(Vector3(0.5f, 1f, 0f), stage)
                val (x, y) = Lean(DEGREES).of(0.5, 1.0)
                Log.i(LOG, "the trial of the wind, after $frames frames: control $known, seen $at, bent $x $y")
                abs(at.x - x) + abs(at.y - y) + abs(at.z) < 0.02
            } catch (e: Exception) {
                Log.w(LOG, "no way to tell how the wind bends things", e)
                false
            }
        Log.i(LOG, if (Sway.shears) "the wind bends the plants" else "the wind presses the plants down")
        control.destroy(true)
        outer.destroy(true)
        return true
    }

    private companion object {
        const val DEGREES = 24.0
        const val LONGEST = 120
    }
}

/** All that the wind moves in the full-size garden, which stands on [stage]. */
class Breeze(val wind: Wind, stage: Entity) {
    // Once is enough for as long as the app runs.
    private var trial: Trial? = if (Sway.shears) null else Trial(stage)
    private val sways = mutableListOf<Sway>()
    private val held = mutableMapOf<String, Sway>()
    private val crowns = mutableMapOf<String, Hair>()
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

    /** How strong the wind is at ([x], [z]) as it is drawn now, from 0 to 1. */
    fun strength(x: Double, z: Double) = wind.strength(wind.along(x, z), time) * up

    /** What stands on a stem of its own, like the crown of a tree, just leans about its foot. Null if nobody could see it move. */
    fun crown(most: Double, thing: Thing): Quat? {
        val lean = wind.lean(wind.along(thing.x, thing.z), time, most) * up
        if (!crowns.getOrPut(thing.id) { Hair(CROWN_BY_A_HAIR) }.moves(lean)) return null
        return aboutY(wind.turn.toFloat()) * aboutZ(-lean.toFloat()) * aboutY(-wind.turn.toFloat())
    }

    private var turn = 0

    /** While the sun is pulled they lean [inTurn], a third of them in each frame: what the eye follows then is the edge of a shadow. */
    fun tick(seconds: Float, blows: Boolean, inTurn: Boolean = false) {
        if (blows && trial?.over() == true) trial = null
        time += seconds
        up = (up + (if (blows) seconds else -seconds) / GETS_UP).coerceIn(0f, 1f)
        turn++
        for ((i, it) in sways.withIndex()) if (!inTurn || (i + turn) % THIRDS == 0) it.tick(time, up.toDouble())
    }
}
