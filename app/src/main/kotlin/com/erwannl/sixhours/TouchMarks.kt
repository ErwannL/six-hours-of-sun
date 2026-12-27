package com.erwannl.sixhours

import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.ModelEntity
import com.pico.spatial.core.ecs.resource.Material
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Vector3
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.sin
import sixhours.Kind
import sixhours.Sun
import sixhours.Thing
import sixhours.Vec

/** Just above the blades of grass, in metres on the table. */
private const val ABOVE_GRASS = 0.0095f * DRAWN
private const val BAR = 0.0032f * DRAWN
private const val MARGIN = 0.12f

/** The outline of a thing on the ground: four bars, and two more for a [cross]. */
class Outline(material: Material, private val cross: Boolean = false) {
    val entity = Entity()
    private val bars = List(if (cross) 6 else 4) { bar(material) }

    init {
        bars.forEach { entity.addChild(it) }
        entity.shadows(casts = false, receives = false)
        entity.enabled = false
    }

    fun show(thing: Thing) {
        val halfX = (thing.halfX.toFloat() + MARGIN) * SCALE
        val halfZ = (thing.halfZ.toFloat() + MARGIN) * SCALE
        entity.position = Vector3((thing.x * SCALE).toFloat(), ABOVE_GRASS, (thing.z * SCALE).toFloat())
        lay(0, 0f, -halfZ, 2 * halfX + BAR, 0f)
        lay(1, 0f, halfZ, 2 * halfX + BAR, 0f)
        lay(2, -halfX, 0f, 2 * halfZ + BAR, 90f)
        lay(3, halfX, 0f, 2 * halfZ + BAR, 90f)
        if (cross) {
            val slant = Math.toDegrees(atan2(halfZ.toDouble(), halfX.toDouble())).toFloat()
            lay(4, 0f, 0f, 2 * hypot(halfX, halfZ), slant)
            lay(5, 0f, 0f, 2 * hypot(halfX, halfZ), -slant)
        }
        entity.enabled = true
    }

    fun hide() {
        entity.enabled = false
    }

    /** Breathes, to be noticed. */
    fun pulse(time: Float) {
        val size = 1.05f + 0.07f * sin(time * 4f)
        entity.scale = Vector3(size, 1f, size)
    }

    private fun lay(bar: Int, x: Float, z: Float, length: Float, turn: Float) {
        bars[bar].position = Vector3(x, 0f, z)
        bars[bar].scale = Vector3(length, BAR * 0.6f, BAR)
        bars[bar].quaternion = aboutY(turn)
    }
}

private fun bar(material: Material) = ModelEntity(kept("bar") { MeshResource.createBox(Vector3(1f, 1f, 1f), 0f) }, material)

/** Where the thing in hand will stand, and a cross where it cannot. */
class Marks(brass: Material, red: Material, light: Material) {
    val entity = Entity()
    private val landing = Outline(brass)
    private val blocked = Outline(red, cross = true)
    private val hint = Outline(light)
    private val chosen = Outline(brass)

    /** The thing itself may hide the cross on the ground, so another one floats above it. */
    private val badge = Entity()
    private var refusal = 0f

    init {
        for (turn in listOf(45f, -45f)) {
            badge.addChild(
                bar(red).apply {
                    scale = Vector3(0.026f, 0.0045f, 0.0035f) * DRAWN
                    quaternion = aboutZ(turn)
                }
            )
        }
        badge.shadows(casts = false, receives = false)
        badge.enabled = false
        listOf(landing.entity, blocked.entity, hint.entity, chosen.entity, badge).forEach { entity.addChild(it) }
    }

    /** [standing] is where the game has the thing, [wanted] where the hand has it if that is not allowed. */
    fun show(standing: Thing, wanted: Thing?) {
        refusal = 0f
        landing.show(standing)
        refuse(wanted)
    }

    /** Shows for a moment that there is no room for [wanted]. */
    fun refuseFor(seconds: Float, wanted: Thing) {
        refusal = seconds
        refuse(wanted)
    }

    fun hide() {
        refusal = 0f
        landing.hide()
        refuse(null)
    }

    fun hint(thing: Thing?) = if (thing == null) hint.hide() else hint.show(thing)

    /** The thing that was tapped, and what the next tap is about. */
    fun choose(thing: Thing?) = if (thing == null) chosen.hide() else chosen.show(thing)

    fun tick(seconds: Float, time: Float) {
        if (hint.entity.selfEnabled) hint.pulse(time)
        if (refusal > 0f) {
            refusal -= seconds
            if (refusal <= 0f) refuse(null)
        }
    }

    /** Keeps the cross upright in front of the player. */
    fun face(upright: Quat) {
        badge.quaternion = upright
    }

    private fun refuse(wanted: Thing?) {
        badge.enabled = wanted != null
        if (wanted == null) {
            blocked.hide()
            return
        }
        blocked.show(wanted)
        val top = if (wanted.kind == Kind.BED) 1.6 else wanted.kind.height
        badge.position = Vec(wanted.x, top + 0.7, wanted.z).onTable()
    }
}

private const val SPARKS = 9

/** The hours one round of the trail covers, and the seconds it takes. */
private const val TRAIL_HOURS = 3.5f
private const val TRAIL_SECONDS = 2.4f

/** Sparks that run ahead of the sun along its path: slide me this way. */
class SunTrail(light: Material) {
    val entity = Entity()
    private val sparks = List(SPARKS) { ball((0.0075f - 0.0005f * it) * DRAWN, light) }

    init {
        sparks.forEach { entity.addChild(it) }
        entity.shadows(casts = false, receives = false)
        entity.enabled = false
    }

    fun show(on: Boolean) {
        if (on != entity.selfEnabled) entity.enabled = on
    }

    fun tick(time: Float, sun: Sun, hour: Double) {
        // Towards the longer part of the day, where there is room to slide.
        val way = if (sun.sunset - hour > hour - sun.sunrise) 1 else -1
        val round = time / TRAIL_SECONDS % 1f
        val run = (round * 1.25f).coerceAtMost(1f)
        // Quick to start and slow to arrive, like a hand.
        val head = 1 - (1 - run) * (1 - run)
        val fade = ((1 - round) / 0.2f).coerceAtMost(1f)
        sparks.forEachIndexed { i, spark ->
            val lead = head * TRAIL_HOURS - 0.16f * i
            val at = hour + way * lead
            val size = if (lead > 0.35f && at > sun.sunrise && at < sun.sunset) fade else 0f
            spark.scale = Vector3(size, size, size)
            if (size > 0f) spark.position = sun.direction(at).onArc()
        }
    }
}
