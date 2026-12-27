package sixhours

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** Nobody flies nearer to the player's eyes than this, in metres. */
const val ARMS_LENGTH = 0.9

/** A bird at one moment: where it is, and in degrees how it is turned about the vertical, nose up, and to its right. */
class Flying(val at: Vec, val turn: Double, val nose: Double, val bank: Double, val wings: Double, val tips: Double, val size: Double)

/**
 * Somebody who comes by the full-size garden, passes in front of the player and leaves: swifts, geese, a sea eagle, a
 * hummingbird, a blue morpho or cockatoos, as it befits the place. All of it is a function of the time since it began.
 *
 * [eye] is where the player's eyes are and [ahead] the way they look, a unit vector on the ground. Nobody flies through
 * a house, a tree or the player: whoever comes too low rises over what stands there.
 */
class Flight(private val land: Land, private val garden: Garden, private val eye: Vec, ahead: Vec) {
    /** The nearest way to where the player looks in which the sky is free. */
    private val ahead = openWay(ahead)
    private val aside = Vec(-this.ahead.z, 0.0, this.ahead.x)

    val count = count(land)

    /** How long it is here, in seconds. */
    val lasts =
        when (land) {
            Land.TOULON -> 30.0
            Land.EDINBURGH -> 20.0
            Land.TROMSO -> 48.0
            Land.QUITO -> 21.0
            Land.RIO -> 26.0
            Land.MELBOURNE -> 17.0
        }

    /** What the hummingbird looks at one after the other, and from where. */
    private val flowers by lazy { flowers() }

    /** Bird [i] at [time]. It has no size before the first moment and after the last one. */
    fun at(i: Int, time: Double): Flying {
        val here = place(i, time)
        val step = 0.04
        val before = place(i, time - step)
        val after = place(i, time + step)
        val speed = (after - before) * (0.5 / step)
        val flat = hypot(speed.x, speed.z)
        // What pulls it to its right makes it lean that way, like a bicycle.
        val pull = (after + before - here * 2.0) * (1 / (step * step))
        val right = if (flat > 0.1) (pull.x * -speed.z + pull.z * speed.x) / flat else 0.0
        val size = min(time / 1.2, (lasts - time) / 1.2).coerceIn(0.0, 1.0)
        val beat = beat(i, time)
        val turn = facing(speed.x, speed.z)
        val nose = atan2(speed.y, max(flat, 0.5)) * 180 / PI
        val bank = atan2(right, 9.8) * 180 / PI
        return when (land) {
            // It looks at its flower while it stands in the air, upright, and lies down to dart on.
            Land.QUITO -> hovering(time).let { (look, still) -> Flying(here, look, 32 * still + 8, 0.0, beat, beat, size) }
            Land.RIO -> Flying(here, turn, nose.coerceIn(-20.0, 20.0) * 0.5 + 8, bank.coerceIn(-15.0, 15.0), beat, beat, size)
            else -> Flying(here, turn, nose.coerceIn(-30.0, 30.0), bank.coerceIn(-62.0, 62.0), beat, tips(i, time), size)
        }
    }

    /** How high the wings are, in degrees. */
    private fun beat(i: Int, time: Double): Double =
        when (land) {
            // A burst of fast beats, then a glide with the wings a little down.
            Land.TOULON -> -6 + 34 * sin(time * 2 * PI * 7 + i) * burst(time * 0.55 + i * 0.37, 0.55)
            Land.EDINBURGH -> 4 + 26 * sin(time * 2 * PI * 2.6 - i * 0.8)
            // It soars, and only now and then takes a few slow strokes.
            Land.TROMSO -> 5 + 24 * sin(time * 2 * PI * 1.5) * burst(time / 13 + 0.35, 0.22)
            // No eye can follow these wings. It sees them up and down at once.
            Land.QUITO -> 12 + 52 * sin(time * 2 * PI * 23)
            // A few strokes that throw it upwards, then a glide on open wings: a flash of blue, then nothing.
            Land.RIO -> 14 + 58 * sin(time * 2 * PI * 3.1) * burst(time * 0.62, 0.66) + 8 * (1 - burst(time * 0.62, 0.66))
            Land.MELBOURNE -> 6 + 30 * sin(time * 2 * PI * 2.9 + i * 1.7) * (0.25 + 0.75 * burst(time * 0.35 + i * 0.29, 0.7))
        }

    /** The hand of a large wing follows its arm, and bends the other way. */
    private fun tips(i: Int, time: Double) =
        when (land) {
            Land.EDINBURGH -> beat(i, time - 0.09) - beat(i, time) - 6
            Land.MELBOURNE -> beat(i, time - 0.08) - beat(i, time) - 5
            Land.TROMSO -> beat(i, time - 0.15) - beat(i, time) + 9
            else -> 0.0
        }

    /** 1 for the first [part] of every turn and 0 for the rest, with soft ends. */
    private fun burst(turns: Double, part: Double): Double {
        val t = turns - kotlin.math.floor(turns)
        return min(ease(t / 0.08), 1 - ease((t - part) / 0.12))
    }

    private fun place(i: Int, time: Double): Vec {
        val at =
            when (land) {
                Land.TOULON -> swift(i, time)
                Land.EDINBURGH -> goose(i, time)
                Land.TROMSO -> eagle(time)
                Land.QUITO -> hummingbird(time)
                Land.RIO -> morpho(time)
                Land.MELBOURNE -> cockatoo(i, time)
            }
        // Over the roof rather than through it.
        return Vec(at.x, max(at.y, clear(at.x, at.z)), at.z)
    }

    private fun around(forward: Double, right: Double, up: Double) = Vec(eye.x + ahead.x * forward + aside.x * right, up, eye.z + ahead.z * forward + aside.z * right)

    /** They race around over the roofs in a screaming party, each on a wheel of its own, and are gone. */
    private fun swift(i: Int, time: Double): Vec {
        val t = time - i * 0.16
        val wheel = t * 1.12 + 0.3 * sin(t * 0.7)
        val r = 8.5 + 0.5 * i + 1.6 * sin(t * 0.9 + i)
        val away = away(time, 3.4) * 38
        return around(11 + r * cos(wheel) + away * 0.8, r * 1.15 * sin(wheel) + away * (if (time < lasts / 2) -1 else 1), 7.6 + 1.7 * sin(wheel * 1.5 + i * 0.6) + 0.25 * i + away * 0.12)
    }

    /** Seven geese in a V, from the left to the right and over the garden. The V breathes: no goose keeps its place. */
    private fun goose(i: Int, time: Double): Vec {
        val along = (time / lasts - 0.5) * 2 * 80
        val rank = (i + 1) / 2
        val side = if (i % 2 == 0) 1 else -1
        val back = rank * 1.5 + 0.25 * sin(time * 0.8 + i * 2.1)
        val out = side * rank * 1.35 + 0.2 * sin(time * 0.6 + i)
        // They fly to the right and a little towards the player.
        val dx = 0.93
        val dz = -0.36
        val right = (along - back) * dx - out * dz
        val forward = 19 + (along - back) * dz + out * dx * 1.0
        return around(forward, right, 11.5 + 0.35 * sin(time * 0.5 + i * 0.5) - 0.12 * rank)
    }

    /** It comes in high from the fjord, circles and is carried off again by the wind. */
    private fun eagle(time: Double): Vec {
        val wheel = time * 2 * PI / 15 - 0.6
        val away = away(time, 9.0) * 60
        return around(19 + 11 * cos(wheel) + away, 12 * sin(wheel) + away * 0.5, 12.5 + 1.2 * sin(time * 0.21) + away * 0.12)
    }

    /** It is hardly afraid of anybody: from flower to flower, then a look at the player, face to face, and off. */
    private fun hummingbird(time: Double): Vec {
        val (from, to, part) = leg(time)
        val dart = ease(part)
        val at = from + (to - from) * dart
        val still = 1 - 4 * dart * (1 - dart)
        val sway = Vec(0.018 * sin(time * 2.9), 0.022 * sin(time * 2.1 + 1), 0.018 * cos(time * 2.4))
        // It does not dart in a straight line, but in a shallow arc.
        return at + sway * still + Vec(0.0, 0.10 * (1 - still), 0.0)
    }

    private fun leg(time: Double): Triple<Vec, Vec, Double> {
        val n = (time / STOP).toInt().coerceIn(0, flowers.size - 2)
        // It needs less than a second for the way, and stays there for the rest of the time.
        val far = flowers[n + 1].first - flowers[n].first
        val takes = (0.35 + hypot(far.x, far.z) * 0.16).coerceAtMost(STOP * 0.85)
        return Triple(flowers[n].first, flowers[n + 1].first, ((time - n * STOP) / takes).coerceIn(0.0, 1.0))
    }

    /** Where it looks, in degrees, and whether it stands still: 1, or not: 0. */
    private fun hovering(time: Double): Pair<Double, Double> {
        val n = (time / STOP).toInt().coerceIn(0, flowers.size - 2)
        val (from, to, part) = leg(time)
        val now = flowers[n + 1].second - flowers[n + 1].first
        val before = flowers[n].second - flowers[n].first
        val way = to - from
        val dart = ease(part * 2.5)
        val arrive = ease(part * 2.5 - 1.5)
        // It turns to its way first, and at the end of it to the flower.
        val look = blend(blend(before.flat(), way.flat(), dart), now.flat(), arrive)
        return facing(look.x, look.z) to 1 - 4 * ease(part) * (1 - ease(part))
    }

    private fun blend(a: Vec, b: Vec, part: Double): Vec {
        val from = facing(a.x, a.z)
        val by = ((facing(b.x, b.z) - from + 540).mod(360.0) - 180) * part
        val turn = (from + by) * PI / 180
        return Vec(sin(turn), 0.0, cos(turn))
    }

    private fun Vec.flat() = Vec(x, 0.0, z)

    /** Pairs of where it stands in the air and what it looks at. The first and the last are far off. */
    private fun flowers(): List<Pair<Vec, Vec>> {
        fun beside(flower: Vec): Pair<Vec, Vec> {
            val way = Vec(eye.x - flower.x, 0.0, eye.z - flower.z).let { if (hypot(it.x, it.z) < 0.01) ahead else it.unit() }
            // Seen from the side, so that its bill shows.
            val from = flower + Vec(-way.z, 0.0, way.x) * 0.22 + way * 0.10
            return from to flower
        }
        val beds =
            garden.things.filter { it.kind == Kind.BED && it.crop != null }
                .map { Vec(it.x, 0.32 + (it.crop!!.tall), it.z) }
                .filter { hypot(it.x - eye.x, it.z - eye.z) in 1.3..4.5 && (Vec(it.x - eye.x, 0.0, it.z - eye.z).unit() dot ahead) > 0.3 }
                .sortedBy { hypot(it.x - eye.x, it.z - eye.z) }
        val left = beds.getOrNull(0) ?: around(2.3, -0.9, 1.05)
        val right = beds.getOrNull(1) ?: around(2.1, 0.9, 1.2)
        val face = around(FACE_TO_FACE, 0.12, eye.y - 0.06)
        return listOf(around(12.0, -9.0, 7.0).let { it to left }, beside(left), beside(right), beside(left + Vec(0.12, 0.08, 0.1)), face to eye, around(1.9, 0.7, eye.y + 0.25).let { it to eye }, around(12.0, 9.0, 7.5).let { it to it + ahead })
    }

    /** It never knows where it wants to go: up and down like a scrap of blue paper, nearer, once around, and off. */
    private fun morpho(time: Double): Vec {
        val t = time / lasts
        val right = -9 + 18 * t + 1.1 * sin(time * 0.9) + 0.35 * sin(time * 2.3)
        val near = 1 - ease(abs(t - 0.5) * 2.2)
        val forward = 7.0 - 5.0 * near + 0.7 * sin(time * 0.7 + 1) + 0.25 * sin(time * 2.7)
        val up = 1.55 + 0.28 * sin(time * 1.3) + 0.13 * sin(time * 3.9)
        return around(max(forward, 1.35), right, up)
    }

    /** A loose and noisy handful: they come low over the hedge, bank around the garden and are gone. */
    private fun cockatoo(i: Int, time: Double): Vec {
        val t = time - i * 0.42
        val turn = (t / lasts - 0.45) * 2 * PI * 0.95
        // Around a point ahead of the player, on a way that is nearly straight before it and after it.
        val open = 13 + 62 * (turn / PI * (turn / PI)) * abs(turn / PI)
        val spread = Vec(1.1 * sin(i * 2.4), 0.5 * cos(i * 1.7), 1.1 * cos(i * 2.4))
        return around(14 - open * 0.62 * cos(turn * 0.62) + spread.x, open * sin(turn * 0.62) + spread.z + 0.4 * sin(t + i), 6.9 + spread.y + 0.3 * sin(t * 1.3 + i) + 0.05 * abs(open - 13))
    }

    /** 1 at the very first and the very last moment, and 0 from [soon] seconds after and before them. */
    private fun away(time: Double, soon: Double) = 1 - ease(min(time, lasts - time) / soon)

    /** So high somebody has to fly here to miss what stands there, with soft slopes around it. */
    private fun clear(x: Double, z: Double): Double {
        // Those that fly high are above it anyway. The hummingbird visits beds, and its wings are short.
        val low = land == Land.QUITO || land == Land.RIO
        val room = if (low) 0.25 else 1.0
        val slope = if (low) 1.5 else 2.2
        var high = 0.3
        for (it in garden.things) {
            if (it.kind == Kind.BED) continue
            // There is room under a crown for whoever is small.
            val far = if (it.kind == Kind.TREE && !low) hypot(x - it.x, z - it.z) - it.halfX else it.distance(x, z)
            val top = it.kind.height + 0.5
            high = max(high, (top + room) * (1 - ease((far - room) / slope)))
        }
        return high
    }

    /** Looks for a free sky from straight ahead to both sides: only what is not hidden by a wall is an event. */
    private fun openWay(ahead: Vec): Vec {
        val look = facing(ahead.x, ahead.z)
        val low = land == Land.QUITO || land == Land.RIO
        fun way(degrees: Double) = ((look + degrees) * PI / 180).let { Vec(sin(it), 0.0, cos(it)) }
        fun hidden(degrees: Double): Int =
            (-20..20 step 10).sumOf { spread ->
                val it = way(degrees + spread)
                // Those near the ground need room to fly, most of all right before the player. The others need a look over the roofs.
                if (low) (1..8).sumOf { m -> if (garden.things.any { thing -> thing.kind != Kind.BED && thing.distance(eye.x + it.x * m * 0.5, eye.z + it.z * m * 0.5) < 0.9 }) 9 - m else 0 }
                else if (garden.things.any { thing -> thing.shades(eye, Vec(it.x * 0.88, 0.47, it.z * 0.88)) }) 25 else 0
            }
        return way((0..18).map { ceil(it / 2.0) * 10 * if (it % 2 == 0) 1 else -1 }.minBy { hidden(it) + abs(it) })
    }

    companion object {
        /** So long the hummingbird needs for one flower and the way to it, in seconds. */
        private const val STOP = 3.5
        private const val FACE_TO_FACE = 1.05

        /** How many come. */
        fun count(land: Land) =
            when (land) {
                Land.TOULON -> 6
                Land.EDINBURGH -> 7
                Land.MELBOURNE -> 5
                else -> 1
            }
    }
}

private fun ease(part: Double) = part.coerceIn(0.0, 1.0).let { it * it * (3 - 2 * it) }

/**
 * When somebody comes by. The first one comes once the player has stood still for a few seconds, for that is when there
 * is time to look, and the next ones after a longer while. Never at night.
 */
class Quiet {
    private var still = 0.0
    private var wait = FIRST

    /** True when it is time. [moved] is how far the player went since the last call, in metres. */
    fun tick(seconds: Double, moved: Double, light: Boolean): Boolean {
        still = if (moved > STEP * seconds) 0.0 else still + seconds
        wait -= seconds
        if (still < STILL || wait > 0 || !light) return false
        wait = NEXT
        still = 0.0
        return true
    }

    companion object {
        /** Who stands still still sways: slower than this, in metres a second, is no step. */
        const val STEP = 0.35
        const val STILL = 4.0
        const val FIRST = 6.0
        const val NEXT = 75.0
    }
}
