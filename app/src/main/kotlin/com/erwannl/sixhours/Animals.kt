package com.erwannl.sixhours

import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.math.Vector3
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.sin
import kotlin.math.sqrt
import sixhours.Garden
import sixhours.Kind
import sixhours.Place
import sixhours.Style
import sixhours.Thing
import sixhours.Vec
import sixhours.facing
import sixhours.tall

/** How many times its true size each animal is shown. On the table a true robin is one centimetre long. */
class Sizes(val robin: Float, val bee: Float, val cat: Float, val hedgehog: Float)

val ON_TABLE = Sizes(robin = 2.5f, bee = 3f, cat = 1.7f, hedgehog = 1.9f)
val TRUE_SIZE = Sizes(robin = 1f, bee = 1f, cat = 1f, hedgehog = 1f)

private const val BEES = 3

/**
 * Those who live in the garden: a robin, bees, a cat and a hedgehog, the same on the table and at full size.
 * All places are in garden metres. They only look: none of them can be pinched, and none is known to the rules.
 */
class Animals(private val models: Models, private val sizes: Sizes) {
    val entity = Entity()
    var robin: Robin? = null
        private set

    private var bees = listOf<Bee>()
    private var cat: Entity? = null
    private var hedgehog: Hedgehog? = null

    /** So many bees come. The others fly home. */
    var most = BEES

    private var blooming = listOf<Thing>()
    private var dusk = false
    private var bed: Pair<Vec, Float>? = null
    private var walk: Pair<Vec, Vec>? = null
    private var time = 0f

    /** Comes after the garden itself, and leaves out who cannot be loaded. The robin first: it has things to do. Lets others work [between] two halves of it. */
    suspend fun load(between: suspend () -> Unit = {}) {
        // In the air or on a roof: a shadow of theirs on the lawn would be one that the rules do not know.
        robin = models.find("robin")?.let { Robin(it, sizes.robin) }?.also { entity.addChild(it.entity.shadows(casts = false)) }
        bees =
            List(BEES) { models.find("bee") }.filterNotNull().mapIndexed { i, model ->
                Bee(model, sizes.bee, i).also { entity.addChild(it.entity.shadows(casts = false)) }
            }
        between()
        if (!entity.valid) return
        cat = models.find("cat")?.also { entity.addChild(it.shadows().apply { enabled = false }) }
        hedgehog = models.find("hedgehog")?.let { Hedgehog(it, sizes.hedgehog) }?.also { entity.addChild(it.entity.shadows()) }
        bed?.let { (at, turn) -> sleepAt(at, turn) }
        walk?.let { (from, to) -> walkAlong(from, to) }
    }

    /** Where the cat sleeps, and which way it lies. */
    fun sleepAt(at: Vec, degrees: Float) {
        bed = at to degrees
        cat?.apply {
            position = at.metres()
            quaternion = aboutY(degrees)
            enabled = true
        }
    }

    /** Where the hedgehog goes to and fro in the evening. */
    fun walkAlong(from: Vec, to: Vec) {
        walk = from to to
        hedgehog?.walkAlong(from.metres(), to.metres())
    }

    fun showSun(direction: Vec) {
        dusk = isDusk(direction)
    }

    /** The beds worth a bee's visit. */
    fun showBlooming(beds: List<Thing>) {
        blooming = beds
    }

    fun tick(seconds: Float) {
        time += seconds
        robin?.tick(seconds, time)
        // Bees are home before the dew falls.
        bees.forEachIndexed { i, it -> it.tick(seconds, time, if (dusk || i >= most) emptyList() else blooming) }
        hedgehog?.tick(seconds, time, dusk)
        // Asleep: only the breath moves it.
        cat?.takeIf { bed != null }?.scale = Vector3(1f, 1f + 0.02f * sin(time * 1.5f), 1f) * sizes.cat
    }
}

/** The end of the day: the sun is in the west and low. */
fun isDusk(sun: Vec) = sun.x < 0 && sun.y < 0.22

/** Where a robin likes to sit on top of this. Measured on the models, in metres from the middle of its foot. */
fun Thing.perch(place: Place) =
    when (kind) {
        Kind.HOUSE -> Vector3(1f, if (place.style == Style.TOULON) 4.78f else if (place.style == Style.EDINBURGH) 4.69f else 4.42f, 0f)
        Kind.TREE -> Vector3(0.2f, 4.85f, 0f)
        Kind.SHED -> Vector3(0f, 2.4f, 0f)
        Kind.FENCE -> Vector3(0f, 1.8f, 0f)
        Kind.BED -> Vector3(0f, 0.29f, 0f)
    }

/** The corner of the wooden frame of this bed that is nearest to [to]: a robin's place to look for worms. */
fun Thing.corner(to: Vec): Vector3 {
    val right = if (to.x < x) -1 else 1
    val front = if (to.z < z) -1 else 1
    return Vec(x + right * (halfX - 0.05), 0.29, z + front * (halfZ - 0.05)).metres()
}

/** What a robin sits on: the house, or the tallest thing there is. */
fun Garden.perch() = things.filter { it.kind != Kind.BED }.maxByOrNull { if (it.kind == Kind.HOUSE) 100.0 else it.kind.height }

private fun ease(part: Float) = part * part * (3 - 2 * part)

/** A number between 0 and 1 that looks like chance, but is the same each time. */
private fun chance(n: Float) = (sin(n * 12.9898f) * 43758.547f).let { it - floor(it) }

/** Turns [from] towards [to] the short way round, in degrees. */
private fun towards(from: Float, to: Float, part: Float): Float {
    val way = ((to - from) % 360 + 540) % 360 - 180
    return from + way * part
}

private fun Vector3.far() = sqrt(x * x + y * y + z * z)

/** Shuts the parts of an animal up in one entity, so that its own transform never undoes that of the model. */
private fun body(model: Entity, size: Float) =
    Entity().apply {
        addChild(model)
        scale = Vector3(size, size, size)
    }

/** Sits at [home], looks about, and visits a place when it is sent there. */
class Robin(model: Entity, private val size: Float) {
    private val inner = Entity().apply { addChild(model) }
    val entity = body(inner, size)
    private val whole = Pose(entity)
    private val trunk = Pose(inner)
    private val head = model.part("head")?.let(::Pose)
    private val left = model.part("wing_left")?.let(::Pose)
    private val right = model.part("wing_right")?.let(::Pose)

    /** It may move: a robin rides along on a shed that is carried. A long way away, it flies there. */
    var home = Vector3(0f, 0f, 0f)
        set(value) {
            field = value
            if (!settled) at = value
            settled = true
        }

    private var settled = false
    private var away: Vector3? = null
    private var stay = 0f
    private var at = home
    private var from = home

    /** From 0 to 1 on the wing. At 1 it sits. */
    private var flight = 1f
    private var flightTime = 1f
    private var yaw = 0f

    val flying
        get() = flight < 1f

    /** Puts it somewhere at once, for as long as nobody sends it home. */
    fun sitAt(place: Vector3, looking: Float) {
        away = place
        stay = Float.MAX_VALUE
        at = place
        yaw = looking
        flight = 1f
        settled = true
    }

    /** Lets it come from somewhere far off. */
    fun comeFrom(place: Vector3) {
        at = place
        settled = true
        away = null
        takeOff()
    }

    fun visit(place: Vector3, seconds: Float) {
        away = place
        stay = seconds
        takeOff()
    }

    fun goHome() {
        if (away == null) return
        away = null
        takeOff()
    }

    private fun takeOff() {
        from = at
        flight = 0f
        val far = ((away ?: home) - at).far()
        flightTime = 0.45f + 0.5f * sqrt(far / size.coerceAtMost(2f))
    }

    fun tick(seconds: Float, time: Float) {
        val goal = away ?: home
        if (!flying && (goal - at).far() > LEAP * size) takeOff()
        if (flying) fly(seconds, goal) else sit(seconds, time, goal)
        whole.position = at
    }

    private fun fly(seconds: Float, goal: Vector3) {
        flight = minOf(flight + seconds / flightTime, 1f)
        val way = goal - from
        val part = ease(flight)
        val rise = (0.25f * way.far()).coerceAtMost(2.5f)
        at = from + way * part + Vector3(0f, rise * 4 * part * (1 - part), 0f)
        if (abs(way.x) + abs(way.z) > 0.01f) {
            yaw = towards(yaw, facing(way.x.toDouble(), way.z.toDouble()).toFloat(), 1 - exp(-seconds * 12f))
        }
        // Beats in bursts, as small birds do, and brakes with the wings wide open.
        val beat = 90f + 50f * sin(flight * flightTime * 2 * PI.toFloat() * WING_BEATS)
        val open = minOf(flight / 0.08f, (1 - flight) / 0.08f, 1f)
        spread(beat * open)
        trunk.quaternion = aboutX(-22f * open * (1 - 1.4f * flight))
        whole.quaternion = aboutY(yaw)
        head?.quaternion = aboutX(0f)
    }

    private fun sit(seconds: Float, time: Float, goal: Vector3) {
        if (away != null) {
            stay -= seconds
            if (stay <= 0f) goHome()
        }
        // One small thing at a time: a hop on the spot to look the other way, then a turn of the head.
        val beat = floor(time / HOP_EVERY)
        val since = time - beat * HOP_EVERY
        val hop = (since / 0.22f).coerceAtMost(1f)
        val hops = chance(beat) > 0.45f
        if (hops && hop < 1f) yaw = towards(yaw, yaw + (chance(beat + 0.5f) - 0.5f) * 100f, seconds / 0.22f)
        at = goal + Vector3(0f, if (hops) 0.05f * size * sin(PI.toFloat() * hop) else 0f, 0f)
        spread(0f)
        // On a visit it pecks, at home it only looks around. A bird's head moves in jerks.
        val pecks = away != null && stay < 1000f && since in 0.6f..1.4f
        trunk.quaternion = aboutX(if (pecks) 32f * abs(sin((since - 0.6f) * 3.9f * PI.toFloat() / 1.56f)) else 0f)
        val look = floor(time / 0.9f)
        head?.quaternion = aboutY((chance(look + 0.3f) - 0.5f) * 110f) * aboutZ((chance(look) - 0.5f) * 24f)
        whole.quaternion = aboutY(yaw)
    }

    /** The wings hang down by its sides, and open upwards. */
    private fun spread(degrees: Float) {
        left?.quaternion = aboutZ(-degrees)
        right?.quaternion = aboutZ(degrees)
    }

    private companion object {
        /** What is further than this many bodies is flown to. */
        const val LEAP = 0.6f
        const val HOP_EVERY = 2.3f
        const val WING_BEATS = 9f
    }
}

/** Hangs over a flower, then darts to the next. Gone when nothing blooms. */
class Bee(model: Entity, private val size: Float, private val seed: Int) {
    val entity = body(model, size)
    private val left = model.part("wing_left")
    private val right = model.part("wing_right")
    private var at = Vector3(0f, 0f, 0f)
    private var here = 0f
    private var drawn = -1f
    private var shown = true
    private var flower = -1f
    private var aim = Vector3(0f, 0f, 0f)
    private var yaw = 0f

    fun tick(seconds: Float, time: Float, beds: List<Thing>) {
        val was = here
        here = (here + if (beds.isEmpty()) -seconds else seconds).coerceIn(0f, 1f)
        if ((here > 0f) != shown) {
            shown = here > 0f
            entity.enabled = shown
        }
        if (!shown) return
        val next = floor(time / 1.7f + seed * 0.37f)
        if (beds.isNotEmpty() && (next != flower || was == 0f)) {
            flower = next
            // Two flowers on a bed, then on to another.
            val bed = beds[(floor(next / 3f).toInt() + seed) % beds.size]
            val dx = (chance(next + seed * 7f) - 0.5f) * 1.7f * bed.halfX.toFloat()
            val dz = (chance(next + seed * 11f) - 0.5f) * 1.7f * bed.halfZ.toFloat()
            aim = Vector3(bed.x.toFloat() + dx, (bed.crop?.tall ?: 0.5).toFloat() + 0.05f * size + 0.2f * chance(next + seed), bed.z.toFloat() + dz)
            if (was == 0f) at = aim + Vector3(0f, 0.6f, 0f)
        }
        val way = aim - at
        at += way * (1 - exp(-seconds * 4.5f))
        if (abs(way.x) + abs(way.z) > 0.08f) {
            yaw = towards(yaw, facing(way.x.toDouble(), way.z.toDouble()).toFloat(), 1 - exp(-seconds * 14f))
        }
        val wobble = 0.012f * size
        entity.position = at + Vector3(wobble * sin(time * 5.3f + seed), wobble * sin(time * 7.1f + seed * 2), wobble * sin(time * 4.1f + seed * 3))
        entity.quaternion = aboutY(yaw)
        if (here != was || drawn != here) entity.scale = Vector3(1f, 1f, 1f) * (size * here)
        drawn = here
        // Too fast for the eye, so it only has to blur.
        val beat = 38f * sin(time * 97f + seed)
        left?.quaternion = aboutZ(-beat)
        right?.quaternion = aboutZ(beat)
    }
}

/** Comes out at dusk, and goes to and fro without haste. */
class Hedgehog(model: Entity, private val size: Float) {
    private val inner = Entity().apply { addChild(model) }
    val entity = body(inner, size)
    private var from = Vector3(0f, 0f, 0f)
    private var to = Vector3(0f, 0f, 0f)
    private var part = 0f
    private var way = 1f
    private var yaw = 0f
    private var here = 0f

    init {
        entity.enabled = false
    }

    fun walkAlong(from: Vector3, to: Vector3) {
        this.from = from
        this.to = to
        part = 0f
        way = 1f
        yaw = facingWay()
    }

    private fun facingWay() = facing(((to.x - from.x) * way).toDouble(), ((to.z - from.z) * way).toDouble()).toFloat()

    fun tick(seconds: Float, time: Float, dusk: Boolean) {
        val far = (to - from).far()
        val was = here
        here = (here + (if (dusk && far > 0f) seconds else -seconds) / 1.2f).coerceIn(0f, 1f)
        if (here == 0f) {
            if (was > 0f) entity.enabled = false
            return
        }
        if (was == 0f) entity.enabled = true
        // It stops every few steps to sniff.
        val sniffs = (time % 7f) > 5.2f
        val aim = facingWay()
        val turned = towards(yaw, aim, 1 - exp(-seconds * 2.5f))
        val straight = abs(((aim - yaw) % 360 + 540) % 360 - 180) < 12f
        yaw = turned
        if (!sniffs && straight) {
            part += way * seconds * WALK * size / far
            if (part !in 0f..1f) {
                part = part.coerceIn(0f, 1f)
                way = -way
            }
        }
        entity.position = from + (to - from) * part
        entity.quaternion = aboutY(yaw)
        entity.scale = Vector3(1f, 1f, 1f) * (size * ease(here))
        inner.quaternion =
            if (sniffs) aboutX(5f * sin(time * 9f)) else aboutZ(3.5f * sin(time * 8f)) * aboutX(1.5f * sin(time * 16f))
    }

    private companion object {
        /** Metres in a second, for one of true size. */
        const val WALK = 0.11f
    }
}
