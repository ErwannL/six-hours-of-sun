package sixhours

// What comes when on an empty table. First the box, closed, and nothing before it. Then all that stands in the garden is
// loaded and put in its place, small, below the lid. Only then the lid opens, and everything rises with its shade.

/** How long a thing takes to come up, in seconds. */
const val RISES = 0.7

/** The longest that a garden keeps its lid closed, in seconds. A model that does not come is not waited for any longer. */
const val LONGEST_CLOSED = 6.0

/** The box is there; all that stands in it is there; it opens; and the garden stands. */
enum class Unboxed { BOX, ALL, OPENS, STANDS }

/**
 * The first look at a table, with a [lid] or without one. Things then take so long to [rise]: no time at all if nobody
 * sees them come. It [tell]s of each step once.
 */
class Unboxing(private val lid: BoxLid? = null, private val rise: Double = lid?.rises ?: RISES, private val tell: (Unboxed) -> Unit = {}) {
    private val said = mutableSetOf<Unboxed>()
    private var waited = 0.0
    private var up = 0.0
    private var opened = 0.0
    private var wanted = false

    fun has(step: Unboxed) = step in said

    private fun say(step: Unboxed) {
        if (said.add(step)) tell(step)
    }

    fun boxIsThere() = say(Unboxed.BOX)

    fun allIsThere() {
        say(Unboxed.ALL)
        if (rise > 0) return
        say(Unboxed.OPENS)
        say(Unboxed.STANDS)
    }

    private val mayOpen
        get() = has(Unboxed.BOX) && (has(Unboxed.ALL) || waited >= LONGEST_CLOSED)

    /**
     * Somebody wants to do something. True if whatever is still opening or rising is there now. If not all of it has
     * come yet, this is remembered, and it opens as soon as it can.
     */
    fun take(): Boolean {
        if (has(Unboxed.STANDS)) return false
        wanted = true
        if (!mayOpen) return false
        lid?.openAtOnce()
        say(Unboxed.OPENS)
        if (has(Unboxed.ALL)) say(Unboxed.STANDS)
        return true
    }

    fun tick(seconds: Double) {
        if (!has(Unboxed.BOX) || has(Unboxed.STANDS)) return
        waited += seconds
        if (wanted && mayOpen) lid?.hurry()
        lid?.tick(seconds, mayOpen)
        if (mayOpen && lid?.closed != true) say(Unboxed.OPENS)
        if (has(Unboxed.OPENS)) opened += seconds
        if (!has(Unboxed.ALL) || lid?.open == false) return
        up += seconds
        if (up >= rise) say(Unboxed.STANDS)
    }

    /** Whether somebody may come up who stands [x] metres from the middle and is [wide] to each side. */
    fun clears(x: Double, wide: Double) = has(Unboxed.OPENS) && lid?.clears(x, wide) != false

    /**
     * How far the lawn has come up, from 0 to 1. Under a lid it lies there already. Without one it rises with the garden:
     * nobody sees a lawn on which nothing stands.
     */
    val lawn
        get() = if (has(Unboxed.STANDS) || lid != null && has(Unboxed.BOX)) 1.0 else if (!has(Unboxed.OPENS)) 0.0 else softly(opened / rise)

    /** How much of the garden's shade lies on the lawn while the least of what casts it has [grown] so far, from 0 to 1. */
    fun shade(grown: Double) = if (has(Unboxed.STANDS)) 1.0 else if (!has(Unboxed.OPENS) || !has(Unboxed.ALL)) 0.0 else grown.coerceIn(0.0, 1.0)
}
