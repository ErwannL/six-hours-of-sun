package sixhours

/** The most changes that can be taken back. */
private const val DEPTH = 50

/**
 * The garden as it is, and as it was before each change. A drag goes through many gardens between
 * [grab] and [release], and counts as one change.
 */
data class History(
    val garden: Garden,
    private val past: List<Garden> = emptyList(),
    private val grabbed: Garden? = null,
) {
    val canUndo
        get() = past.isNotEmpty()

    fun grab() = copy(grabbed = garden)

    fun release() = copy(grabbed = null).remember(grabbed ?: garden)

    /** While something is held, the change only counts once it is released. */
    fun change(to: Garden): History {
        val changed = copy(garden = to)
        return if (grabbed == null) changed.remember(garden) else changed
    }

    fun undo() = if (canUndo) History(past.last(), past.dropLast(1)) else this

    private fun remember(before: Garden) =
        if (before == garden) this else copy(past = (past + before).takeLast(DEPTH))
}
