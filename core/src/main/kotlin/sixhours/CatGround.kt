package sixhours

import java.util.PriorityQueue
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.hypot

/** One step of the ground that a cat thinks in, in metres. */
private const val CELL = 0.25
private const val CELLS = (PLOT / CELL).toInt()

/** So near to anything does he walk, and so much room does he want to lie down, for a cat of true size. On the table he is larger. */
private const val SQUEEZE = 0.14
private const val ROOM = 0.30

/** How far his nose and his tail are from his middle when he lies, in metres. */
private const val LONG = 0.40

/** How high plants stand between him and an eye, in metres. */
private const val TALL = 1.3

/** He looks no further ahead than this, in hours: a cat knows that the sun moves, but not where to. */
private const val AHEAD = 2.0
private const val LOOKS_EVERY = 0.25

/** A round place that is taken by something that the rules do not know, like the player. */
data class Taken(val x: Double, val z: Double, val room: Double)

/**
 * The lawn of a [garden] as the cat knows it, who is [large] times a real one. He goes round everything, and lies nowhere
 * but on free grass. The light is that of the rules: [Garden.isLit].
 */
class CatGround(val garden: Garden, private val large: Double, private val taken: List<Taken> = emptyList()) {
    private val edge = PLOT / 2 - 0.30 * large

    /** How far the next thing is from here. */
    fun space(x: Double, z: Double) =
        minOf(garden.things.minOfOrNull { it.distance(x, z) } ?: PLOT, taken.minOfOrNull { hypot(it.x - x, it.z - z) - it.room } ?: PLOT).coerceAtLeast(0.0)

    private fun inside(x: Double, z: Double) = abs(x) <= edge && abs(z) <= edge

    fun canWalk(x: Double, z: Double) = inside(x, z) && space(x, z) >= SQUEEZE * large

    fun canLie(x: Double, z: Double) = inside(x, z) && space(x, z) >= ROOM * large

    /** How much of him would lie in the sun there, from 0 to 1. */
    fun warmth(x: Double, z: Double, sun: Vec): Double {
        val r = 0.2 * large
        return BODY.count { (dx, dz) -> garden.isLit(Vec(x + dx * r, 0.05, z + dz * r), sun) } / BODY.size.toDouble()
    }

    private val walkable by lazy { BooleanArray(CELLS * CELLS) { canWalk(middle(it % CELLS), middle(it / CELLS)) } }

    /** The nearest place on which nothing stands, for somebody who has to get out from under something. */
    fun nearestFree(x: Double, z: Double): Vec? =
        walkable.indices.filter { walkable[it] }.minByOrNull { hypot(middle(it % CELLS) - x, middle(it / CELLS) - z) }?.let { Vec(middle(it % CELLS), 0.0, middle(it / CELLS)) }

    /** How far it is on foot from ([x], [z]) to every cell, and by which cell he comes there. */
    private inner class Ways(x: Double, z: Double) {
        val far = DoubleArray(CELLS * CELLS) { Double.MAX_VALUE }
        val by = IntArray(CELLS * CELLS) { -1 }

        init {
            // Something was put down on him: out by the shortest way.
            val start = cellAt(x, z).takeIf { walkable[it] } ?: nearestFree(x, z)?.let { cellAt(it.x, it.z) }
            if (start != null) {
                far[start] = 0.0
                val open = PriorityQueue<Pair<Double, Int>>(compareBy { it.first })
                open += 0.0 to start
                while (true) {
                    val (d, cell) = open.poll() ?: break
                    if (d > far[cell]) continue
                    for ((dx, dz) in STEPS) {
                        val cx = cell % CELLS + dx
                        val cz = cell / CELLS + dz
                        if (cx !in 0 until CELLS || cz !in 0 until CELLS) continue
                        val next = cz * CELLS + cx
                        // Never across the corner of a thing.
                        if (!walkable[next] || dx != 0 && dz != 0 && !(walkable[cell + dx] && walkable[cell + dz * CELLS])) continue
                        val there = d + if (dx != 0 && dz != 0) DIAGONAL else 1.0
                        if (there >= far[next]) continue
                        far[next] = there
                        by[next] = cell
                        open += there to next
                    }
                }
            }
        }
    }

    /**
     * Looks for the best place in the sun that a cat at ([fromX], [fromZ]) can walk to at this [hour], some places with each
     * [look], so that no frame has to wait for it. He wants all of himself in the light, then for it to stay, then room around
     * him, then not to have to walk far, and to be seen from [eye], for he is vain.
     */
    inner class Search(private val fromX: Double, private val fromZ: Double, private val sun: Sun, private val hour: Double, private val eye: Vec?) {
        private val ways = Ways(fromX, fromZ)
        private val now = sun.direction(hour)
        private val later = generateSequence(hour + LOOKS_EVERY) { it + LOOKS_EVERY }.takeWhile { it <= hour + AHEAD + 1e-9 }.map(sun::direction).toList()
        private var next = 0
        private var most = 0.0

        /** Where he goes, or null as long as there is no sun anywhere. */
        var best: Vec? = null
            private set
        var over = now.y <= DUSK
            private set

        fun look(places: Int = Int.MAX_VALUE) {
            var left = places
            while (!over && left-- > 0) {
                val cell = next
                // Every second one each way is enough for somebody of his size.
                next += if (next % CELLS >= CELLS - 2) CELLS + 2 - next % CELLS else 2
                if (next >= CELLS * CELLS) over = true
                val worth = worthOf(cell)
                if (worth > most) {
                    most = worth
                    best = Vec(middle(cell % CELLS), 0.0, middle(cell / CELLS))
                }
            }
        }

        private fun worthOf(cell: Int): Double {
            if (ways.far[cell] == Double.MAX_VALUE) return 0.0
            val x = middle(cell % CELLS)
            val z = middle(cell / CELLS)
            if (!canLie(x, z)) return 0.0
            val warm = warmth(x, z, now)
            if (warm < WARM) return 0.0
            val middle = Vec(x, 0.05, z)
            val stays = later.takeWhile { garden.isLit(middle, it) }.size * LOOKS_EVERY
            val seen = eye == null || listOf(-LONG, LONG).all { along -> seen(Vec(x + along * large, 0.15, z), eye) }
            return 10 * warm + stays + 0.5 * space(x, z).coerceAtMost(1.0) - 0.12 * ways.far[cell] * CELL + if (seen) 5.0 else 0.0
        }

        /** Whether [eye] sees his nose or his tail [end]. Plants throw no shadow in the rules, but they do hide a cat. */
        private fun seen(end: Vec, eye: Vec): Boolean {
            val way = (eye - end).unit()
            if (garden.casting.any { it.shades(end, way) }) return false
            return way.y <= 0.05 || garden.beds.none { bed -> (0..4).any { i -> (end + way * (TALL * i / 4 / way.y)).let { bed.distance(it.x, it.z) } < 0.1 } }
        }

        /** The way there from where he was, with no more corners than it needs. He is there at the last of them. */
        fun way(): List<Vec> = best?.let { wayTo(it, ways) }.orEmpty()
    }

    /** From ([x], [z]) to [goal] round everything. Empty if there is no way. */
    fun way(x: Double, z: Double, goal: Vec) = wayTo(goal, Ways(x, z))

    private fun wayTo(goal: Vec, ways: Ways): List<Vec> {
        var cell = cellAt(goal.x, goal.z)
        if (ways.far[cell] == Double.MAX_VALUE) return emptyList()
        val corners = mutableListOf(goal)
        while (ways.by[cell] >= 0) {
            cell = ways.by[cell]
            corners += Vec(middle(cell % CELLS), 0.0, middle(cell / CELLS))
        }
        corners.reverse()
        // Straight on for as long as nothing is in the way.
        val short = mutableListOf(corners.first())
        var at = 0
        while (at < corners.lastIndex) {
            at = (corners.lastIndex downTo at + 1).first { it == at + 1 || straight(corners[at], corners[it]) }
            short += corners[at]
        }
        return short
    }

    private fun straight(a: Vec, b: Vec): Boolean {
        val steps = (hypot(b.x - a.x, b.z - a.z) / 0.08).toInt() + 1
        return (0..steps).all { canWalk(a.x + (b.x - a.x) * it / steps, a.z + (b.z - a.z) * it / steps) }
    }

    companion object {
        /** So much of him has to lie in the sun, or he looks for something better. */
        const val WARM = 0.7

        /** The sun does not warm anybody any more that stands no higher than this. */
        const val DUSK = 0.02
        private val DIAGONAL = hypot(1.0, 1.0)
        private val STEPS = listOf(1 to 0, -1 to 0, 0 to 1, 0 to -1, 1 to 1, 1 to -1, -1 to 1, -1 to -1)
        private val BODY = listOf(0.0 to 0.0, 1.0 to 0.0, -1.0 to 0.0, 0.0 to 1.0, 0.0 to -1.0)

        private fun middle(cell: Int) = (cell + 0.5) * CELL - PLOT / 2

        private fun cellAt(x: Double, z: Double): Int {
            fun one(v: Double) = floor((v + PLOT / 2) / CELL).toInt().coerceIn(0, CELLS - 1)
            return one(z) * CELLS + one(x)
        }
    }
}
