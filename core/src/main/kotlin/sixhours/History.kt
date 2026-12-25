package sixhours

/** The most changes that can be taken back. */
private const val DEPTH = 50

/** The garden before a change, and the moves it had taken to get there. */
private data class Past(val garden: Garden, val moves: Int)

/**
 * The garden as it is, and as it was before each change. A drag goes through many gardens between
 * [grab] and [release], and counts as one change.
 */
data class History
private constructor(
    val garden: Garden,
    /** The changes since the garden was opened or put back. A change that is taken back does not count. */
    val moves: Int,
    private val past: List<Past>,
    private val grabbed: Garden?,
) {
    constructor(garden: Garden, moves: Int = 0) : this(garden, moves, emptyList(), null)

    val canUndo
        get() = past.isNotEmpty()

    /** The garden that [undo] brings back. */
    val previous
        get() = past.lastOrNull()?.garden

    fun grab() = copy(grabbed = garden)

    fun release() = copy(grabbed = null).remember(grabbed ?: garden)

    /** While something is held, the change only counts once it is released. */
    fun change(to: Garden): History {
        val changed = copy(garden = to)
        return if (grabbed == null) changed.remember(garden) else changed
    }

    /** Puts [to] back, and counts from there. Like any change, it can be undone. */
    fun restart(to: Garden) = copy(garden = to, moves = 0, grabbed = null, past = if (to == garden) past else pastWith(garden))

    fun undo() = if (canUndo) copy(garden = past.last().garden, moves = past.last().moves, past = past.dropLast(1), grabbed = null) else this

    private fun remember(before: Garden) =
        if (before == garden) this else copy(past = pastWith(before), moves = moves + 1)

    private fun pastWith(before: Garden) = (past + Past(before, moves)).takeLast(DEPTH)
}
