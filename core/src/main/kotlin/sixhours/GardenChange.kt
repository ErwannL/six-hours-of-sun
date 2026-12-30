package sixhours

// From one garden to the next, on a table that stands. The page answers the press at once, and the old one goes when the new one is ready. That
// one rises, and its page is turned, in one and the same frame: nobody reads about a garden while they look at another.

/** How long a garden takes to go, in seconds. */
const val SINKS = 0.3

/** How a garden on the table goes, and how the next one comes. It begins with one that stands. */
class GardenChange(private val rises: Double = RISES) {
    private var down = 0.0
    private var up = 1.0

    /** Whether another garden is wanted than the one that is there. */
    var goes = false
        private set

    /** What is left of the size of everything that stands there, from 1 to 0. It sets out softly. */
    val left
        get() = 1 - down * down

    /** Whether nothing of the old one is seen any more. */
    val gone
        get() = goes && down == 1.0

    /** Whether things may come up: nothing goes, nor is it on its way back. */
    val comes
        get() = !goes && down == 0.0

    val stands
        get() = comes && up == 1.0

    /** Another garden is asked for. However often that happens, there is only one that goes. */
    fun leave() {
        goes = true
    }

    /** The one that is there is wanted after all. */
    fun stay() {
        goes = false
    }

    /** The new one is in its place, still too small to be seen. */
    fun swap() {
        goes = false
        down = 0.0
        up = 0.0
    }

    fun tick(seconds: Double) {
        if (goes) down = (down + seconds / SINKS).coerceAtMost(1.0)
        else if (down > 0) down = (down - seconds / SINKS).coerceAtLeast(0.0)
        else up = (up + seconds / rises).coerceAtMost(1.0)
    }
}

/** Whether the page may be read: it is about the garden that is [there], or the first is still on its way. After [waited] seconds it is, whatever is there. */
fun pageTurned(there: Int, asked: Int, waited: Double = 0.0) = there < 0 || there == asked || waited >= LONGEST_BLANK

/** The longest that a page stays without its words, in seconds. */
const val LONGEST_BLANK = 6.0
