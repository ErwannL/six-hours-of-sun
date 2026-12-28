package com.erwannl.sixhours

import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.math.Vector3
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sin
import sixhours.Thing

/** How high a thing is lifted, in metres on the table. */
const val LIFT = 0.014f * DRAWN

/** Much gentler than the real one, or a fall of a centimetre is over before anybody sees it. */
private const val GRAVITY = 0.45f * DRAWN
private const val BOUNCE = 0.42f

/** How far a thing turns that has no room to turn, in degrees. */
private const val REFUSES = 7f

/** The most a thing leans, in degrees. */
private const val LEAN = 9f

/**
 * How a thing gets to where the game has it: lifted by the hand, leaning as it is carried, set down
 * with a small bounce. It costs nothing while the thing stands still.
 */
class Mover(private val entity: Entity, private val lift: Float = LIFT) {
    private var x = 0f
    private var z = 0f
    private var aimX = 0f
    private var aimZ = 0f
    private var turn = 0f
    private var aimTurn = 0f
    private var height = 0f
    private var fall = 0f
    private var leanX = 0f
    private var leanZ = 0f
    private var shake = 0f

    /** How far it turns when it shakes, in degrees. */
    private var swing = REFUSES
    private var bob = 0f
    private var bobbing = false
    private var held = false
    private var awake = true

    fun jumpTo(thing: Thing) {
        goTo(thing)
        x = aimX
        z = aimZ
        turn = aimTurn
        height = 0f
        fall = 0f
        held = false
        bobbing = false
        awake = true
    }

    fun goTo(thing: Thing) {
        aimTurn = if (thing.turned) 90f else 0f
        if (!held) aimAt(thing.x, thing.z)
        awake = true
    }

    fun hold() {
        held = true
        awake = true
    }

    /** Only while it is held: the thing stays with the hand, wherever it would land. */
    fun follow(x: Double, z: Double) = aimAt(x, z)

    fun letGo(at: Thing) {
        held = false
        goTo(at)
    }

    /** Off the ground for a moment, to turn. */
    fun hop() {
        fall = 0.09f * DRAWN
        awake = true
    }

    /** Refuses to turn. */
    fun shake() {
        shake = 1f
        swing = REFUSES
        awake = true
    }

    /** It was meant, but it stands fast: turns by a hair, so many [degrees], and back. A pinch that trembles asks twice. */
    fun nod(degrees: Double) {
        if (shake > 0f || held) return
        shake = 1f
        swing = degrees.toFloat()
        awake = true
    }

    /** Up and down by a hair, to say: move me. */
    fun callOut(on: Boolean) {
        if (on == bobbing) return
        bobbing = on
        awake = true
    }

    private fun aimAt(x: Double, z: Double) {
        aimX = (x * SCALE).toFloat()
        aimZ = (z * SCALE).toFloat()
        awake = true
    }

    fun tick(seconds: Float, time: Float) {
        if (!awake || seconds <= 0f) return
        val pull = 1 - exp(-seconds * if (held) 24f else 13f)
        val stepX = (aimX - x) * pull
        val stepZ = (aimZ - z) * pull
        x += stepX
        z += stepZ
        turn += (aimTurn - turn) * (1 - exp(-seconds * 11f))

        if (held) {
            fall = 0f
            height += (lift - height) * (1 - exp(-seconds * 14f))
        } else if (height > 0f || fall != 0f) {
            fall -= GRAVITY * seconds
            height += fall * seconds
            if (height <= 0f) {
                height = 0f
                fall = if (fall < -0.025f * DRAWN) -fall * BOUNCE else 0f
            }
        }

        // The top lags behind the foot. A thing at rest in the hand still hangs a little askew.
        val lag = 1 - exp(-seconds * 9f)
        val askew = if (held) 2.5f else 0f
        leanX += ((-stepZ / seconds * 40f / DRAWN).coerceIn(-LEAN, LEAN) - leanX) * lag
        leanZ += ((stepX / seconds * 40f / DRAWN + askew).coerceIn(-LEAN, LEAN) - leanZ) * lag

        shake = (shake - seconds / 0.45f).coerceAtLeast(0f)
        bob += ((if (bobbing) 1f else 0f) - bob) * (1 - exp(-seconds * 5f))
        val rise = height + 0.005f * DRAWN * bob * (0.5f + 0.5f * sin(time * 4f))

        val still =
            !held && !bobbing && height == 0f && fall == 0f && shake == 0f && bob < 0.01f &&
                abs(aimX - x) + abs(aimZ - z) < 1e-5f && abs(aimTurn - turn) < 0.05f &&
                abs(leanX) + abs(leanZ) < 0.05f
        if (still) {
            awake = false
            entity.position = Vector3(aimX, 0f, aimZ)
            entity.quaternion = aboutY(aimTurn)
            return
        }
        entity.position = Vector3(x, rise, z)
        entity.quaternion = aboutX(leanX) * aboutZ(leanZ) * aboutY(turn + swing * shake * sin(shake * 28f))
    }
}
