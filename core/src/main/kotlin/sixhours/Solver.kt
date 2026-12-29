package sixhours

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.random.Random

/** Where to put one thing, and which way round, so that the garden gets better. */
data class Hint(val thingId: String, val x: Double, val z: Double, val turned: Boolean) {
    /** Whether it still helps after [before] became [after]: only its own thing moved, and is not there yet. */
    fun stillHelps(before: Garden, after: Garden): Boolean {
        val thing = after.things.find { it.id == thingId } ?: return false
        val there = thing.turned == turned && hypot(thing.x - x, thing.z - z) < NEAR
        return !there && before.things.filter { it.id != thingId } == after.things.filter { it.id != thingId }
    }
}

/** A thing this close to the spot of a hint has followed it, in metres. */
private const val NEAR = 0.3

/** Positions are counted in eighths of a metre: the grid is 0.25 m, and a fence can stand 0.125 m off it. */
private const val PER_METRE = 8
private const val SPAN = 10 * PER_METRE
private const val ACROSS = 2 * SPAN + 1

/** Good starts kept after each step of the search, and how many of them may move the same thing. */
private const val BEAM = 24
private const val BEAM_PER_THING = 6
private const val LONGEST_PLAN = 3
private const val RANDOM_GARDENS = 30_000

/**
 * Finds out how a level can be solved, fast enough to help somebody who is waiting.
 *
 * Whether a thing shades a bed at a given moment depends only on where the one stands from the other.
 * So each such pair is worked out once, as one bit for each spot of the bed and each moment, and the
 * light of a whole garden is then a matter of counting bits.
 *
 * Not for use by several threads at once.
 */
class Solver(private val level: Level) {
    private val rays = level.seasons.map { season ->
        Sun(level.place.latitude, season.dayOfYear).moments().map { Ray(it.second) }
    }

    /** The bits of one date fill whole words, so that each date can be counted by itself. */
    private val words = rays.map { (it.size * BED_POINTS + 63) / 64 }
    private val allWords = words.sum()
    private val shadows = arrayOfNulls<Array<LongArray?>>(Kind.entries.size * 4)

    internal val things = level.garden.things
    internal val movable = things.indices.filter { things[it].movable }
    private val beds = things.indices.filter { things[it].kind == Kind.BED }

    /** Where everything stands, by the number of the thing. */
    internal class Layout(val x: IntArray, val z: IntArray, val turned: BooleanArray) {
        fun copy() = Layout(x.copyOf(), z.copyOf(), turned.copyOf())
    }

    /** How a garden does: hours missed, summed over beds and dates, and hours to spare on the tightest one. */
    internal class Result(val missed: Double, val spare: Double)

    /** One thing put somewhere, and what that gives. A drag counts one move, and so does a turn. */
    internal class Step(val thing: Int, val x: Int, val z: Int, val turned: Boolean, val moves: Int, val missed: Double, val spare: Double)

    private class Plan(val layout: Layout, val steps: List<Step>) {
        val moves = steps.sumOf { it.moves }
        val missed = steps.lastOrNull()?.missed ?: Double.MAX_VALUE
    }

    /**
     * The next thing to move in the shortest way to a solved garden that a quick search finds, or null
     * if the garden is solved or nothing helps.
     */
    fun hint(garden: Garden): Hint? = plan(garden).firstOrNull()

    /** All the steps from [garden] to a solved one. If no way is found, the one step that helps most. */
    fun plan(garden: Garden): List<Hint> {
        if (level.solvedBy(garden)) return emptyList()
        val start = layout(garden)
        val found = search(start) ?: atRandom(start)
        val steps = found ?: steps(start).minByOrNull { it.missed }?.takeIf { it.missed < judge(start).missed }?.let(::listOf)
        return steps.orEmpty().map { Hint(things[it.thing].id, metres(it.x), metres(it.z), it.turned) }
    }

    internal fun layout(garden: Garden): Layout {
        val now = things.map { garden[it.id] }
        return Layout(
            IntArray(now.size) { eighths(now[it].x) },
            IntArray(now.size) { eighths(now[it].z) },
            BooleanArray(now.size) { now[it].turned },
        )
    }

    internal fun garden(layout: Layout) =
        Garden(things.mapIndexed { i, it -> it.copy(x = metres(layout.x[i]), z = metres(layout.z[i]), turned = layout.turned[i]) })

    internal fun judge(layout: Layout): Result {
        var missed = 0.0
        var spare = Double.MAX_VALUE
        val dark = LongArray(allWords)
        for (bed in beds) {
            dark.fill(0)
            for (other in things.indices) cover(dark, layout, bed, other)
            missed += missed(bed, dark, null)
            spare = minOf(spare, lastSpare)
        }
        if (level.seat != null) {
            val best = things.indices.map { seat(it, layout.x[it], layout.z[it], layout.turned[it]) }.minBy { it.missed }
            missed += best.missed
            if (best.missed == 0.0) spare = minOf(spare, best.spare)
        }
        return Result(missed, spare)
    }

    /** What the player's own seat gets from [thing] if it stands there. */
    private fun seat(thing: Int, x: Int, z: Int, turned: Boolean): Result {
        val there = things[thing].copy(x = metres(x), z = metres(z), turned = turned)
        return Result(level.seatMisses(there), level.seatSpare(there))
    }

    /** Every place where one thing could stand instead, everything else staying put. */
    internal fun steps(from: Layout): Sequence<Step> =
        movable.asSequence().flatMap { thing ->
            val ways = if (things[thing].turns) listOf(false, true) else listOf(from.turned[thing])
            ways.asSequence().flatMap { turned -> steps(from, thing, turned) }
        }

    internal fun steps(from: Layout, thing: Int, turned: Boolean): List<Step> {
        val kind = things[thing].kind
        val found = ArrayList<Step>()
        val others = beds.filter { it != thing }
        // What the beds get from everything that stays.
        val dark = others.map { bed ->
            LongArray(allWords).also { for (other in things.indices) if (other != thing) cover(it, from, bed, other) }
        }
        var steady = 0.0
        var steadySpare = Double.MAX_VALUE
        if (kind == Kind.BED) {
            others.forEachIndexed { i, bed ->
                steady += missed(bed, dark[i], null)
                steadySpare = minOf(steadySpare, lastSpare)
            }
        }
        // What the player's seat gets from everything that stays.
        val shade = if (level.seat == null) null else things.indices.filter { it != thing }.map { seat(it, from.x[it], from.z[it], from.turned[it]) }.minByOrNull { it.missed }
        val to = from.copy()
        to.turned[thing] = turned
        val own = LongArray(allWords)
        for (x in spots(halfX(kind, turned))) for (z in spots(halfZ(kind, turned))) {
            val dragged = x != from.x[thing] || z != from.z[thing]
            val spun = turned != from.turned[thing]
            if (!dragged && !spun) continue
            to.x[thing] = x
            to.z[thing] = z
            if (!free(to, thing)) continue
            var missed = steady
            var spare = steadySpare
            if (kind == Kind.BED) {
                own.fill(0)
                for (other in things.indices) cover(own, to, thing, other)
                missed += missed(thing, own, null)
                spare = minOf(spare, lastSpare)
            } else {
                others.forEachIndexed { i, bed ->
                    missed += missed(bed, dark[i], shadow(to, bed, thing))
                    spare = minOf(spare, lastSpare)
                }
            }
            if (shade != null) {
                val best = if (shade.missed == 0.0) shade else seat(thing, x, z, turned).takeIf { it.missed < shade.missed } ?: shade
                missed += best.missed
                if (best.missed == 0.0) spare = minOf(spare, best.spare)
            }
            found += Step(thing, x, z, turned, (if (dragged) 1 else 0) + (if (spun) 1 else 0), missed, spare)
        }
        return found
    }

    internal fun after(layout: Layout, step: Step) =
        layout.copy().also {
            it.x[step.thing] = step.x
            it.z[step.thing] = step.z
            it.turned[step.thing] = step.turned
        }

    /** Follows the most promising gardens, one thing at a time, until one of them is solved. */
    private fun search(start: Layout): List<Step>? {
        var open = listOf(Plan(start, emptyList()))
        repeat(LONGEST_PLAN) {
            val next = ArrayList<Plan>()
            var best: Plan? = null
            for (plan in open) {
                // One of each neighbourhood is enough, or the best few would all be the same garden.
                val nearby = HashMap<Int, Step>()
                for (step in steps(plan.layout)) {
                    if (step.missed == 0.0) {
                        if (best == null || better(plan, step, best)) {
                            val solved = Plan(after(plan.layout, step), plan.steps + step)
                            if (level.solvedBy(garden(solved.layout))) best = solved
                        }
                    } else {
                        val key = ((step.thing * 2 + if (step.turned) 1 else 0) * 100 + (step.x + SPAN) / 12) * 100 + (step.z + SPAN) / 12
                        val known = nearby[key]
                        if (known == null || step.missed < known.missed) nearby[key] = step
                    }
                }
                nearby.values.sortedBy { it.missed }.groupBy { it.thing }.values.forEach { steps ->
                    steps.take(BEAM_PER_THING).mapTo(next) { Plan(after(plan.layout, it), plan.steps + it) }
                }
            }
            best?.let { return it.steps }
            open =
                next.groupBy { it.steps.last().thing }
                    .values
                    .flatMap { plans -> plans.sortedBy { it.missed }.take(BEAM_PER_THING) }
                    .sortedBy { it.missed }
                    .take(BEAM)
        }
        return null
    }

    /** Fewer moves first, then more hours to spare: a good spot forgives a hand that lands beside it. */
    private fun better(plan: Plan, step: Step, best: Plan): Boolean {
        val moves = plan.moves + step.moves
        return moves < best.moves || moves == best.moves && step.spare > best.steps.last().spare
    }

    /** When following the promising ones leads nowhere: any solved garden, with nothing moved in vain. */
    private fun atRandom(start: Layout): List<Step>? {
        val random = Random(1)
        var best: List<Step>? = null
        repeat(RANDOM_GARDENS) {
            val layout = anyLayout(random) ?: return@repeat
            if (judge(layout).missed > 0) return@repeat
            for (thing in movable.shuffled(random)) {
                val back = layout.copy()
                back.x[thing] = start.x[thing]
                back.z[thing] = start.z[thing]
                back.turned[thing] = start.turned[thing]
                if (free(back, thing) && judge(back).missed == 0.0) {
                    layout.x[thing] = back.x[thing]
                    layout.z[thing] = back.z[thing]
                    layout.turned[thing] = back.turned[thing]
                }
            }
            val steps = inOrder(start, layout) ?: return@repeat
            if (steps.sumOf { it.moves } < (best?.sumOf { it.moves } ?: Int.MAX_VALUE) && level.solvedBy(garden(layout))) best = steps
        }
        return best
    }

    /** The steps from one garden to another, in an order where each thing finds its new place free. */
    private fun inOrder(from: Layout, to: Layout): List<Step>? {
        var now = from
        val left = movable.filter { from.x[it] != to.x[it] || from.z[it] != to.z[it] || from.turned[it] != to.turned[it] }.toMutableList()
        val steps = ArrayList<Step>()
        while (left.isNotEmpty()) {
            val (step, next) =
                left.firstNotNullOfOrNull { thing ->
                    val dragged = now.x[thing] != to.x[thing] || now.z[thing] != to.z[thing]
                    val spun = now.turned[thing] != to.turned[thing]
                    val step = Step(thing, to.x[thing], to.z[thing], to.turned[thing], (if (dragged) 1 else 0) + (if (spun) 1 else 0), 0.0, 0.0)
                    val next = after(now, step)
                    if (free(next, thing)) step to next else null
                } ?: return null
            steps += step
            left -= step.thing
            now = next
        }
        return steps
    }

    /** Everything that moves, put down anywhere it fits. Null if there was no room for the last ones. */
    internal fun anyLayout(random: Random): Layout? {
        val layout = layout(level.garden)
        for (thing in movable) layout.x[thing] = ABSENT
        for (thing in movable) {
            val turned = random.nextBoolean() && things[thing].turns
            layout.turned[thing] = turned
            var tries = 0
            do {
                if (tries++ == 20) return null
                layout.x[thing] = spots(halfX(things[thing].kind, turned)).random(random)
                layout.z[thing] = spots(halfZ(things[thing].kind, turned)).random(random)
            } while (!free(layout, thing))
        }
        return layout
    }

    internal fun free(layout: Layout, thing: Int): Boolean {
        if (level.seat != null && !level.leavesSeat(things[thing].copy(x = metres(layout.x[thing]), z = metres(layout.z[thing]), turned = layout.turned[thing]))) return false
        val kind = things[thing].kind
        val footX = foot(kind, halfX(kind, layout.turned[thing]))
        val footZ = foot(kind, halfZ(kind, layout.turned[thing]))
        for (other in things.indices) {
            if (other == thing) continue
            val its = things[other].kind
            val gapX = abs(layout.x[thing] - layout.x[other]) / PER_METRE.toDouble()
            val gapZ = abs(layout.z[thing] - layout.z[other]) / PER_METRE.toDouble()
            if (gapX < footX + foot(its, halfX(its, layout.turned[other])) - 1e-9 &&
                gapZ < footZ + foot(its, halfZ(its, layout.turned[other])) - 1e-9
            ) return false
        }
        return true
    }

    private var lastSpare = 0.0

    /** The hours [bed] is short of or over, given its shade so far and one more. Sets [lastSpare]. */
    private fun missed(bed: Int, dark: LongArray, more: LongArray?): Double {
        val wish = things[bed].crop!!.hours
        var missed = 0.0
        var spare = Double.MAX_VALUE
        var word = 0
        for (date in words.indices) {
            var shaded = 0
            repeat(words[date]) {
                shaded += java.lang.Long.bitCount(if (more == null) dark[word] else dark[word] or more[word])
                word++
            }
            val hours = hoursOf(rays[date].size * BED_POINTS - shaded)
            if (hours < wish.start) missed += wish.start - hours
            if (hours > wish.endInclusive) missed += hours - wish.endInclusive
            if (wish.start > 0) spare = minOf(spare, hours - wish.start)
            if (wish.endInclusive < 24) spare = minOf(spare, wish.endInclusive - hours)
        }
        lastSpare = spare
        return missed
    }

    private fun cover(dark: LongArray, layout: Layout, bed: Int, other: Int) {
        val shadow = shadow(layout, bed, other) ?: return
        for (i in dark.indices) dark[i] = dark[i] or shadow[i]
    }

    /** When and where [other] shades [bed], one bit for each spot and moment, or null if it is a bed too. */
    private fun shadow(layout: Layout, bed: Int, other: Int): LongArray? {
        val kind = things[other].kind
        if (kind == Kind.BED) return null
        val which = kind.ordinal * 4 + (if (layout.turned[other]) 2 else 0) + if (layout.turned[bed]) 1 else 0
        val x = layout.x[other] - layout.x[bed]
        val z = layout.z[other] - layout.z[bed]
        if (abs(x) > SPAN || abs(z) > SPAN) return null
        val known = shadows[which] ?: arrayOfNulls<LongArray>(ACROSS * ACROSS).also { shadows[which] = it }
        val at = (x + SPAN) * ACROSS + z + SPAN
        return known[at] ?: cast(kind, layout.turned[other], layout.turned[bed], metres(x), metres(z)).also { known[at] = it }
    }

    private fun cast(kind: Kind, turned: Boolean, bedTurned: Boolean, x: Double, z: Double): LongArray {
        val bits = LongArray(allWords)
        val bed = Thing("", Kind.BED, 0.0, 0.0, bedTurned)
        val points = bed.bedPoints()
        val halfX = halfX(kind, turned)
        val halfZ = halfZ(kind, turned)
        var first = 0
        rays.forEachIndexed { date, moments ->
            for (p in points.indices) {
                // From the spot on the bed to the middle of the thing.
                val dx = x - points[p].x
                val dz = z - points[p].z
                for (m in moments.indices) {
                    val ray = moments[m]
                    val hit =
                        if (kind == Kind.TREE) ray.hitsCrown(dx, dz) || ray.hitsBox(dx, dz, Thing.TRUNK, Thing.TRUNK, Thing.CROWN_HEIGHT)
                        else ray.hitsBox(dx, dz, halfX, halfZ, kind.height)
                    if (hit) {
                        val bit = p * moments.size + m
                        bits[first + bit / 64] = bits[first + bit / 64] or (1L shl (bit % 64))
                    }
                }
            }
            first += words[date]
        }
        return bits
    }

    /** The same questions as [Thing.shades], for a spot on the ground and without making objects. */
    private class Ray(private val d: Vec) {
        fun hitsCrown(dx: Double, dz: Double): Boolean {
            val along = dx * d.x + Thing.CROWN_HEIGHT * d.y + dz * d.z
            val far = dx * dx + Thing.CROWN_HEIGHT * Thing.CROWN_HEIGHT + dz * dz
            return along > 0 && far - along * along <= Thing.CROWN * Thing.CROWN
        }

        fun hitsBox(dx: Double, dz: Double, halfX: Double, halfZ: Double, height: Double): Boolean {
            var near = 0.0
            var far = height / d.y
            if (abs(d.x) < 1e-12) {
                if (abs(dx) > halfX) return false
            } else {
                val a = (dx - halfX) / d.x
                val b = (dx + halfX) / d.x
                near = maxOf(near, minOf(a, b))
                far = minOf(far, maxOf(a, b))
                if (near > far) return false
            }
            if (abs(d.z) < 1e-12) return abs(dz) <= halfZ
            val a = (dz - halfZ) / d.z
            val b = (dz + halfZ) / d.z
            return maxOf(near, minOf(a, b)) <= minOf(far, maxOf(a, b))
        }
    }

    internal companion object {
        /** Far enough away to be in nobody's way. */
        private const val ABSENT = 1000

        fun eighths(metres: Double) = Math.round(metres * PER_METRE).toInt()

        fun metres(eighths: Int) = eighths / PER_METRE.toDouble()

        private fun halfX(kind: Kind, turned: Boolean) = (if (turned) kind.depth else kind.width) / 2

        private fun halfZ(kind: Kind, turned: Boolean) = (if (turned) kind.width else kind.depth) / 2

        private fun foot(kind: Kind, half: Double) = if (kind == Kind.TREE) Thing.TRUNK else half

        private val spots = HashMap<Double, List<Int>>()

        /** Where the middle of something can be along one side of the plot: on the grid, or against the edge. */
        @Synchronized
        fun spots(half: Double): List<Int> =
            spots.getOrPut(half) {
                val room = eighths(PLOT / 2 - half)
                (-room..room).filter { it % 2 == 0 || abs(it) == room }
            }
    }
}

/** This garden as the hints would solve it. Takes a moment. */
fun Level.solvedOnce(): Garden =
    Solver(this).plan(garden).fold(garden) { now, hint -> Garden(now.things.map { if (it.id == hint.thingId) it.copy(x = hint.x, z = hint.z, turned = hint.turned) else it }) }
