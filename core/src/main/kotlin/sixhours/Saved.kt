package sixhours

/**
 * A game to come back to, as text: the title of the level, then one line for each thing that can move.
 * Levels go by title, so that a new one in the middle of the list does not open the wrong garden.
 */
fun save(level: Level, garden: Garden): String =
    (listOf(level.title) + garden.things.filter { it.movable }.map { "${it.id} ${it.x} ${it.z} ${it.turned}" })
        .joinToString("\n")

/**
 * The level and the garden that [text] describes, or null if the level is gone. A layout that this
 * version of the game would not allow is dropped, and the level starts afresh.
 */
fun restore(text: String, levels: List<Level> = LEVELS): Pair<Level, Garden>? {
    val lines = text.lines()
    val level = levels.find { it.title == lines.first() } ?: return null
    return level to (level.garden.arranged(lines.drop(1)) ?: level.garden)
}

private fun Garden.arranged(lines: List<String>): Garden? {
    val places = lines.map { it.split(' ') }.associateBy { it.first() }
    val movable = things.filter { it.movable }.map { it.id }.toSet()
    if (places.keys != movable) return null
    val moved =
        things.map { thing ->
            val place = places[thing.id] ?: return@map thing
            thing.copy(
                x = place.getOrNull(1)?.toDoubleOrNull() ?: return null,
                z = place.getOrNull(2)?.toDoubleOrNull() ?: return null,
                turned = place.getOrNull(3)?.toBooleanStrictOrNull() ?: return null,
            )
        }
    return Garden(moved).takeIf { it.isLegal() }
}

/** Whether everything is on the plot and nothing stands in anything else. */
internal fun Garden.isLegal() = things.all { it.fits() } && things.none { a -> things.any { b -> a !== b && a.overlaps(b) } }
