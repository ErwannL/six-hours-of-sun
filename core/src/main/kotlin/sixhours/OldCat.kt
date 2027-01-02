package sixhours

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.sin

/** How long he puts up with the shade before he gets up, in seconds. While somebody pulls the sun he knows that it will not come back by itself. */
private const val BEARS_IT = 1.5
private const val BEARS_IT_PULLED = 0.7

/** A cat that has rested for so long stretches before he goes anywhere. */
private const val STIFF_AFTER = 5.0
private const val STRETCHES = 1.3
private const val SITS = 1.6

/** How fast he goes, for one of true size, in metres a second, and how much faster when something comes down on him or the sun is pulled. */
private const val PACE = 0.52
private const val HURRY = 1.7

/** How fast he turns, in degrees a second. */
private const val TURNS = 300.0

/** Less of him than this in the light, and he is cold. */
private const val COLD = 0.5

/** So long he purrs when somebody strokes him, in seconds: as long as tools/make_sounds.py makes it. He looks who it is first, then shuts his eyes. */
private const val LIKES = 3.8
private const val LOOKS_WHO = 0.7

/** So many places does he think about in one frame. */
private const val IN_ONE_FRAME = 90

/** How soon he looks again when there was no sun to be had, in seconds. */
private const val LOOKS_AGAIN = 0.8

/**
 * The father's old cat, who is [large] times a real one. He always lies in the sun: when the shade takes him he curls up,
 * then he goes and finds the best place on the lawn that is left. So whoever pulls the sun or moves a house sees by him where the
 * light is. He takes it from the rules, not from the picture, and the rules do not know him: he shades nothing and is in nobody's way.
 */
class OldCat(private val large: Double) {
    enum class Doing { LIES, CURLS, SITS, STRETCHES, WALKS, TURNS }

    var doing = Doing.CURLS
        private set

    /** Where he is on the lawn. */
    var at = Vec(0.0, 0.0, 0.0)
        private set

    /** Which way he looks: 0 is south. */
    var yaw = 0.0
        private set
    var pose = CatPose.CURL
        private set

    /** 1 when he has just got another body, and then less and less: what hides the change is that he gives and springs back. */
    var swap = 0.0
        private set

    /** The hour is in somebody's hand. He looks up. */
    var sunHeld = false

    /** Where the player's eye is, in the garden. He lies so that it sees his belly. */
    var eye: Vec? = null

    private var ground: CatGround? = null
    private var sun = Sun(43.1, 80)
    private var hour = 12.0
    private var search: CatGround.Search? = null
    private var way = emptyList<Vec>()
    private var next = 0
    private var time = 0.0
    private var since = 0.0
    private var rested = 0.0
    private var cold = 0.0
    private var waits = 0.0
    private var hurry = false
    private var walked = 0.0
    private var likes = 0.0

    /** Somebody has just stroked him. */
    val purrs
        get() = likes > 0

    /** What the garden is now. Things that are carried count where they would land. */
    fun live(on: CatGround) {
        ground = on
        // Whatever he had in mind was about another garden.
        search = null
        if (doing == Doing.WALKS && !wayIsFree()) look()
    }

    fun see(sun: Sun, hour: Double) {
        this.sun = sun
        this.hour = hour
    }

    /** A new garden: he has been lying there for a while already. */
    fun settle() {
        val ground = ground ?: return
        val found = ground.Search(at.x, at.z, sun, hour, eye).apply { look() }.best
        found?.let { at = it }
        yaw = bellyTo(eye)
        way = emptyList()
        search = null
        cold = 0.0
        go(if (found != null) Doing.LIES else Doing.CURLS)
        likes = 0.0
        pose = aim()
        swap = 0.0
        rested = 0.0
    }

    /** A hand on his back. True if he likes it: one who is on his way has no time. */
    fun stroke(): Boolean {
        if (ground == null || doing == Doing.WALKS || doing == Doing.TURNS || doing == Doing.STRETCHES) return false
        if (!purrs) likes = LIKES
        return true
    }

    private val direction
        get() = sun.direction(hour)

    /** How much of him lies in the sun, from 0 to 1. */
    val warmth
        get() = ground?.warmth(at.x, at.z, direction) ?: 0.0

    fun tick(seconds: Double) {
        val ground = ground ?: return
        time += seconds
        since += seconds
        waits -= seconds
        likes = if (sunHeld) 0.0 else (likes - seconds).coerceAtLeast(0.0)
        when (doing) {
            Doing.LIES, Doing.CURLS, Doing.SITS -> rest(ground, seconds)
            Doing.STRETCHES -> if (since > STRETCHES) go(Doing.WALKS)
            Doing.WALKS -> walk(ground, seconds)
            Doing.TURNS -> {
                val aim = bellyTo(eye)
                yaw = turned(yaw, aim, seconds * TURNS * 0.8)
                walked += seconds * 0.35 / CatPose.STRIDE
                if (abs(between(yaw, aim)) < 2) go(Doing.SITS)
            }
        }
        val aim = aim()
        if (aim.body != pose.body) swap = 1.0
        swap = (swap - seconds / 0.45).coerceAtLeast(0.0)
        pose = pose.towards(aim, 1 - exp(-seconds * if (doing == Doing.WALKS) 16.0 else 8.0))
    }

    private fun rest(ground: CatGround, seconds: Double) {
        rested += seconds
        val crowded = ground.space(at.x, at.z) < 0.08 * large
        val warm = !crowded && ground.warmth(at.x, at.z, direction) >= COLD
        if (warm) {
            cold = 0.0
            search = null
            if (doing == Doing.CURLS && since > 0.7) go(Doing.LIES)
            if (doing == Doing.SITS && since > SITS && !sunHeld) go(Doing.LIES)
            return
        }
        cold += seconds
        if (doing != Doing.CURLS && cold > 0.2 && !crowded) go(Doing.CURLS)
        // He bears a little more shade for a hand that strokes him.
        if (purrs && !crowded) return
        hurry = crowded || sunHeld
        if (!crowded && cold < (if (sunHeld) BEARS_IT_PULLED else BEARS_IT) || waits > 0) return
        val looks = search ?: ground.Search(at.x, at.z, sun, hour, eye).also { search = it }
        looks.look(IN_ONE_FRAME)
        if (!looks.over) return
        search = null
        val there = looks.best
        // Better to lie in the shade than under a shed.
        way = if (there != null) looks.way() else if (crowded) ground.nearestFree(at.x, at.z)?.let { listOf(it) }.orEmpty() else emptyList()
        next = 0
        if (way.isEmpty()) {
            waits = LOOKS_AGAIN
            return
        }
        go(if (rested > STIFF_AFTER && !crowded) Doing.STRETCHES else Doing.WALKS)
        rested = 0.0
    }

    /** On his way he thinks again, and goes on meanwhile. */
    private fun look() {
        search = ground?.Search(at.x, at.z, sun, hour, eye)
    }

    private fun walk(ground: CatGround, seconds: Double) {
        search?.let {
            it.look(IN_ONE_FRAME)
            if (it.over) {
                search = null
                way = it.way().takeIf { way -> way.isNotEmpty() } ?: return go(Doing.CURLS)
                next = 0
            }
        }
        val goal = way.lastOrNull() ?: return go(Doing.CURLS)
        if (search == null && waits <= 0) {
            waits = 0.25
            if (direction.y > CatGround.DUSK && ground.warmth(goal.x, goal.z, direction) < CatGround.WARM || !ground.canLie(goal.x, goal.z) && next < way.lastIndex) look()
        }
        val corner = way.getOrNull(next) ?: return arrive(ground)
        val dx = corner.x - at.x
        val dz = corner.z - at.z
        val far = hypot(dx, dz)
        if (far < 0.02) {
            next++
            return
        }
        val aim = facing(dx, dz)
        yaw = turned(yaw, aim, seconds * TURNS)
        // He turns before he goes, and does not slide round a corner.
        val ahead = cos(Math.toRadians(between(yaw, aim))).coerceAtLeast(0.0).let { it * it }
        val step = minOf(seconds * PACE * large * (if (hurry || sunHeld) HURRY else 1.0) * ahead, far)
        val to = Vec(at.x + dx / far * step, 0.0, at.z + dz / far * step)
        // A shed that comes down before him stops him, but whoever is in it already has to get out.
        if (!ground.canWalk(to.x, to.z) && ground.space(to.x, to.z) < ground.space(at.x, at.z) - 1e-9 && ground.space(to.x, to.z) < 0.02) {
            if (search == null) look()
            return
        }
        at = to
        walked += step / large / CatPose.STRIDE
    }

    private fun arrive(ground: CatGround) {
        hurry = false
        way = emptyList()
        go(if (ground.warmth(at.x, at.z, direction) >= COLD) Doing.TURNS else Doing.CURLS)
    }

    private fun wayIsFree() = ground?.let { on -> way.drop(next).all { on.canWalk(it.x, it.z) } } == true && !crossed()

    /** Whether something stands across the rest of his way now. */
    private fun crossed(): Boolean {
        val on = ground ?: return true
        var from = at
        for (to in way.drop(next)) {
            val steps = (hypot(to.x - from.x, to.z - from.z) / 0.1).toInt() + 1
            if ((1..steps).any { i -> on.space(from.x + (to.x - from.x) * i / steps, from.z + (to.z - from.z) * i / steps) < 0.05 }) return true
            from = to
        }
        return false
    }

    private fun go(to: Doing) {
        if (to == doing) return
        doing = to
        since = 0.0
    }

    /** What he would look like if he had been doing this for a while. */
    private fun aim(): CatPose {
        // The end of the tail has a life of its own.
        val flick = 16 * sin(time * 2.1) * (0.5 + 0.5 * sin(time * 0.37))
        fun CatPose.alive(part: Double = 1.0) = copy(tail = tail.mapIndexed { i, it -> if (i == 0) it else it.copy(yaw = it.yaw + flick * part * i / 2) })
        // His eyes shut, his head up to whoever it is.
        if (purrs) return when (doing) {
            Doing.LIES -> CatPose.LIE_AWAKE
            Doing.CURLS -> CatPose.CURL_AWAKE
            else -> CatPose.SIT
        }.alive(1.6).lookingAt(eye).copy(awake = likes > LIKES - LOOKS_WHO)
        return when (doing) {
            Doing.WALKS -> CatPose.walk(walked % 1)
            Doing.TURNS -> CatPose.walk(walked % 1)
            Doing.STRETCHES -> CatPose.STRETCH
            Doing.SITS -> CatPose.SIT.alive().let { if (sunHeld) it.lookingUp(70.0) else it.lookingAt(eye) }
            Doing.LIES -> if (sunHeld) CatPose.LIE_AWAKE.alive().lookingUp(75.0) else (if (since < 1.5) CatPose.LIE_AWAKE else CatPose.LIE).alive()
            Doing.CURLS -> if (sunHeld || since < 0.8) CatPose.CURL_AWAKE.lookingUp(40.0) else CatPose.CURL
        }
    }

    /** With his head turned to the sun, as far as a neck allows. */
    private fun CatPose.lookingUp(most: Double): CatPose {
        val sun = direction
        if (sun.y <= 0) return this
        val up = Math.toDegrees(asin(sun.y.coerceIn(-1.0, 1.0)))
        return copy(head = Turned(between(yaw, facing(sun.x, sun.z)).coerceIn(-most, most), -(up * 0.8).coerceAtMost(46.0), head.roll * 0.4), awake = true)
    }

    private fun CatPose.lookingAt(who: Vec?): CatPose {
        val to = who?.minus(at) ?: return this
        val up = Math.toDegrees(atan2(to.y, hypot(to.x, to.z)))
        return copy(head = Turned(between(yaw, facing(to.x, to.z)).coerceIn(-70.0, 70.0), -(up * 0.7).coerceIn(-10.0, 30.0)))
    }

    /** The turn that shows his belly to somebody at [who]: his left is where his legs are when he lies. */
    private fun bellyTo(who: Vec?): Double {
        val to = (who ?: Vec(0.0, 0.0, 100.0)) - at
        return atan2(-to.z, to.x) * 180 / PI
    }
}

/** From one direction to another the short way round, in degrees. */
fun between(from: Double, to: Double) = ((to - from) % 360 + 540) % 360 - 180

private fun turned(from: Double, to: Double, most: Double) = from + between(from, to).coerceIn(-most, most)
