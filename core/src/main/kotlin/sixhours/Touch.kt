package sixhours

import kotlin.math.sqrt

/**
 * Whether what a hand does is a tap or a drag. No hand is still: one that pinches trembles by a millimetre or two all the
 * time. So it counts how far the hand gets from where it began, and not the way it makes. Once it was further away than
 * [trembles], in metres, it is a drag, also if it comes back.
 */
class TapOrDrag(private val trembles: Double) {
    private var from = Vec(0.0, 0.0, 0.0)

    /** The furthest it ever was from where it began, in metres. */
    var farthest = 0.0
        private set

    var isDrag = false
        private set

    fun begin() {
        from = Vec(0.0, 0.0, 0.0)
        farthest = 0.0
        isDrag = false
    }

    /** One [step] more. What is pointed at from afar goes so many times [larger] a way than the hand, and so does its tremble. */
    fun add(step: Vec, larger: Double = 1.0) {
        from += step
        val far = sqrt(from dot from)
        farthest = maxOf(farthest, far)
        if (far > trembles * maxOf(larger, 1.0)) isDrag = true
    }
}

/**
 * What the player means who pinches the garden at [spot], if that cannot be moved: the first such thing between their eyes and
 * [spot]. Nobody knows exactly where they sit, so it has to be the same one from both of [EYES].
 */
fun Garden.fixedUnder(spot: Vec, stand: Stand): Thing? =
    EYES.map { place ->
        val eye = stand.toGarden(place) * (1 / METRE_ON_TABLE)
        val way = spot - eye
        val far = sqrt(way dot way)
        things.filter { !it.movable }.map { it to it.seenAt(eye, way * (1 / far)) }.filter { it.second < far }.minByOrNull { it.second }?.first
    }
        .distinct()
        .singleOrNull()

/**
 * Whether somebody at [eye] who points at [spot] means the cat, who lies at [cat] and is [large] times a real one. He has nothing
 * to take hold of either, so that he never stops a hand on its way to the sun. What stands before him hides him.
 */
fun Garden.catUnder(spot: Vec, eye: Vec, cat: Vec, large: Double): Boolean {
    val way = spot - eye
    val far = sqrt(way dot way)
    if (far < 1e-6) return false
    val ray = way * (1 / far)
    val to = cat + Vec(0.0, CAT_HIGH * large, 0.0) - eye
    // A finger that touches him ends in him.
    val along = (to dot ray).coerceIn(0.0, far)
    val beside = to - ray * along
    return sqrt(beside dot beside) < CAT_WIDE * large && things.none { it.seenAt(eye, ray) < along }
}

/** The same for somebody at the table: see [fixedUnder]. */
fun Garden.catUnder(spot: Vec, stand: Stand, cat: Vec, large: Double) =
    EYES.any { catUnder(spot, stand.toGarden(it) * (1 / METRE_ON_TABLE), cat, large) }

/** The middle of a cat who lies, and how far from it a hand still means him, in metres. */
private const val CAT_HIGH = 0.1
private const val CAT_WIDE = 0.3

/** How far a look goes from [eye] along [ray] before it meets this. For a bed, that is its plants. */
private fun Thing.seenAt(eye: Vec, ray: Vec) =
    if (kind == Kind.BED) reach(eye, ray, halfX, halfZ, crop?.tall ?: 0.3) else crossed(eye, ray)?.start ?: Double.MAX_VALUE

/** By how many degrees this turns when its ends move by [far], in metres of the garden: a house by less than a bed. */
fun Thing.nods(far: Double) = Math.toDegrees(far / maxOf(halfX, halfZ))
