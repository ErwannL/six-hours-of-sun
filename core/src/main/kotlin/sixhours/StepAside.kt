package sixhours

/** A tap that trembles begins like a drag: nothing goes away for that, in seconds. */
private const val HESITATES = 0.12
private const val GOES = 0.22

/** After the hand has let go, for a look at what it did. */
private const val RESTS = 0.45
private const val COMES = 0.7

/** Below this a page is as good as gone, and nobody can press it. */
const val TOO_FAINT = 0.5

/** How much of a page is seen: it goes away while something else counts, and comes back softly after it. [out] is how it begins. */
class StepAside(private var out: Boolean = false) {
    /** From 0, gone, to 1. */
    var seen = if (out) 0.0 else 1.0
        private set

    private var since = 0.0

    /** Whether nothing changes any more as long as it is wanted [out], or not. */
    fun rests(out: Boolean) = out == this.out && seen == if (out) 0.0 else 1.0

    fun tick(seconds: Double, out: Boolean) {
        if (out != this.out) since = 0.0
        this.out = out
        since += seconds
        if (out && since > HESITATES) seen -= seconds / GOES
        if (!out && since > RESTS) seen += seconds / COMES
        seen = seen.coerceIn(0.0, 1.0)
    }
}
