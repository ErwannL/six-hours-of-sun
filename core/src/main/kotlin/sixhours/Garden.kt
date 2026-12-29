package sixhours

import kotlin.math.abs

const val PLOT = 10.0
internal const val SNAP = 0.25

enum class Kind(val label: String, val width: Double, val height: Double, val depth: Double) {
    HOUSE("House", 6.0, 4.5, 2.5),
    SHED("Shed", 2.0, 2.4, 1.5),
    FENCE("Fence", 4.0, 1.8, 0.25),
    TREE("Tree", 3.0, 5.0, 3.0),
    BED("Bed", 1.5, 0.0, 1.0),
}

/** What a bed is planted with, and the light it asks for. */
enum class Crop(val label: String, val hours: ClosedFloatingPointRange<Double>) {
    TOMATO("Tomatoes", 6.0..24.0),
    LETTUCE("Lettuce", 3.0..7.0),
    FERN("Ferns", 0.0..4.0),

    // Full sun, but in the longest days the berries cook.
    STRAWBERRY("Strawberries", 6.0..10.0),
    SUNFLOWER("Sunflowers", 8.0..24.0),
    // What seed packets call part shade.
    MINT("Mint", 3.0..6.0);

    val wish: String
        get() =
            when {
                hours.start == 0.0 -> "under ${hours.endInclusive.toInt()} h"
                hours.endInclusive == 24.0 -> "${hours.start.toInt()} h or more"
                else -> "${hours.start.toInt()} to ${hours.endInclusive.toInt()} h"
            }

    /** Many tomatoes want what one mint wants. */
    val many
        get() = label.endsWith("s")

    val wants
        get() = (if (many) "want " else "wants ") + wish
}

/** Something standing on the plot, centred on ([x], [z]) with the plot's middle at the origin. */
data class Thing(
    val id: String,
    val kind: Kind,
    val x: Double,
    val z: Double,
    val turned: Boolean = false,
    val movable: Boolean = false,
    val crop: Crop? = null,
) {
    /** Whether a quarter turn makes a difference. A tree is as good from every side. */
    val turns = movable && kind != Kind.TREE

    val halfX = (if (turned) kind.depth else kind.width) / 2
    val halfZ = (if (turned) kind.width else kind.depth) / 2

    fun fits() = abs(x) + halfX <= PLOT / 2 + 1e-9 && abs(z) + halfZ <= PLOT / 2 + 1e-9

    /** Only a tree's trunk is in the way on the ground: a bed may sit under its branches. */
    private fun footX() = if (kind == Kind.TREE) TRUNK else halfX

    private fun footZ() = if (kind == Kind.TREE) TRUNK else halfZ

    fun overlaps(o: Thing) =
        abs(x - o.x) < footX() + o.footX() - 1e-9 && abs(z - o.z) < footZ() + o.footZ() - 1e-9

    /** Does this thing block light travelling along [ray] (a unit vector) from [from]? */
    fun shades(from: Vec, ray: Vec): Boolean =
        when (kind) {
            Kind.BED -> false
            Kind.TREE -> hitsBall(from, ray, Vec(x, CROWN_HEIGHT, z), CROWN) || hitsBox(from, ray, TRUNK, TRUNK, CROWN_HEIGHT)
            else -> hitsBox(from, ray, halfX, halfZ, kind.height)
        }

    private fun hitsBall(from: Vec, ray: Vec, centre: Vec, radius: Double): Boolean {
        val to = centre - from
        val along = to dot ray
        val missSquared = (to dot to) - along * along
        return missSquared <= radius * radius && (along > 0 || (to dot to) < radius * radius)
    }

    internal fun hitsBox(from: Vec, ray: Vec, hx: Double, hz: Double, height: Double): Boolean {
        var near = 0.0
        var far = Double.MAX_VALUE
        fun slab(p: Double, d: Double, lo: Double, hi: Double): Boolean {
            if (abs(d) < 1e-12) return p in lo..hi
            val a = (lo - p) / d
            val b = (hi - p) / d
            near = maxOf(near, minOf(a, b))
            far = minOf(far, maxOf(a, b))
            return near <= far
        }
        return slab(from.x, ray.x, x - hx, x + hx) &&
            slab(from.y, ray.y, 0.0, height) &&
            slab(from.z, ray.z, z - hz, z + hz)
    }

    companion object {
        const val TRUNK = 0.15
        const val CROWN = 1.5
        const val CROWN_HEIGHT = 3.5
    }
}

data class Garden(val things: List<Thing>) {
    val beds = things.filter { it.kind == Kind.BED }

    /** All that casts a shadow. Two gardens with the same here have the same light everywhere. */
    val casting = things.filter { it.kind != Kind.BED }

    operator fun get(id: String) = things.first { it.id == id }

    /** Moves [id] as close to ([x], [z]) as the rules allow, or leaves the garden as it was. */
    fun move(id: String, x: Double, z: Double): Garden {
        val thing = this[id]
        if (!thing.movable) return this
        val roomX = PLOT / 2 - thing.halfX
        val roomZ = PLOT / 2 - thing.halfZ
        return place(
            thing.copy(
                x = snap(x).coerceIn(-roomX, roomX),
                z = snap(z).coerceIn(-roomZ, roomZ),
            )
        )
    }

    /** Turns [id] a quarter, nudging it back onto the plot if it would stick out. */
    fun turn(id: String): Garden {
        val thing = this[id]
        if (!thing.turns) return this
        val turned = thing.copy(turned = !thing.turned)
        val roomX = PLOT / 2 - turned.halfX
        val roomZ = PLOT / 2 - turned.halfZ
        return place(
            turned.copy(x = turned.x.coerceIn(-roomX, roomX), z = turned.z.coerceIn(-roomZ, roomZ))
        )
    }

    private fun place(moved: Thing): Garden {
        val blocked = things.any { it.id != moved.id && it.overlaps(moved) }
        return if (blocked) this else Garden(things.map { if (it.id == moved.id) moved else it })
    }

    fun isLit(point: Vec, sun: Vec) = sun.y > 0 && things.none { it.shades(point, sun) }

    private fun snap(v: Double) = Math.round(v / SNAP) * SNAP
}
