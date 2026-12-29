package sixhours

/** This many gardens past the solved ones are open, so that nobody is stuck behind a single one. */
private const val AHEAD = 2

private const val SOLVED = "solved"
private const val REACHED = "reached"
private const val PLAYING = "playing"
private const val OWN = "own"
private const val LETTER = "letter"
private const val HIS_CHAIR = "chair"
private const val PASSED = "days"
private const val SHADOW = "shadow"

/**
 * What the player has done so far. Gardens go by title, as in [save], so that a new one in the middle
 * of the list takes nothing away.
 */
data class Progress(
    /** The fewest moves each solved garden took, by its title. */
    val best: Map<String, Int> = emptyMap(),
    /** The furthest garden that was ever opened. */
    val reached: String? = null,
    /** The moves made in the garden that was open last. */
    val playing: Pair<String, Int>? = null,
    val own: OwnGarden? = null,
    /** The gardens whose letters were read. */
    val letters: Set<String> = emptySet(),
    /** Where the father's chair has its shade, once it was carried there. */
    val chair: Pair<Double, Double>? = null,
    /** In a garden without numbers that is [playing]: the wrong days, and words about the others, which Game.kt in the app writes and reads. */
    val days: Pair<Int, List<String>>? = null,
    /** Who was found on the wall behind the house, after the last scene. */
    val shadows: Set<OnHisWall> = emptySet(),
) {
    fun solvedIn(level: Level, moves: Int) = copy(best = best + (level.title to minOf(moves, best[level.title] ?: moves)))

    fun opened(level: Level, levels: List<Level> = LEVELS) =
        if (levels.placeOf(level.title) > levels.placeOf(reached)) copy(reached = level.title) else this

    fun read(letter: Letter) = copy(letters = letters + letter.garden)

    /** From 0, not solved yet, to 3. */
    fun stars(level: Level) = best[level.title]?.let(level::starsFor) ?: 0

    fun unlocked(level: Level, levels: List<Level> = LEVELS): Boolean {
        val place = levels.placeOf(level.title)
        return place in 0..levels.count { it.title in best } + AHEAD || place in 0..levels.placeOf(reached)
    }

    /** As text, one line for each thing worth knowing. */
    fun save(): String =
        (best.map { (title, moves) -> "$SOLVED $moves $title" } +
                listOfNotNull(reached?.let { "$REACHED $it" }, playing?.let { (title, moves) -> "$PLAYING $moves $title" }) +
                own?.save()?.lines()?.map { "$OWN $it" }.orEmpty() +
                letters.map { "$LETTER $it" } + listOfNotNull(chair?.let { (x, z) -> "$HIS_CHAIR $x $z" }, days?.let { (n, words) -> (listOf(PASSED, n) + words).joinToString(" ") }) +
                shadows.map { "$SHADOW ${it.name}" })
            .joinToString("\n")

    companion object {
        /** Reads what [Progress.save] wrote. A line that makes no sense is skipped, and the rest is kept. */
        fun restore(text: String?): Progress {
            val lines = text.orEmpty().lines().map { it.substringBefore(' ') to it.substringAfter(' ', "") }
            fun all(word: String) = lines.filter { it.first == word }.map { it.second }
            fun counted(line: String) =
                line.substringBefore(' ').toIntOrNull()?.takeIf { it >= 0 }?.let { line.substringAfter(' ', "") to it }
            return Progress(
                best = all(SOLVED).mapNotNull(::counted).filter { it.second > 0 }.groupBy({ it.first }, { it.second }).mapValues { it.value.min() },
                reached = all(REACHED).firstOrNull(),
                playing = all(PLAYING).firstNotNullOfOrNull(::counted),
                own = OwnGarden.restore(all(OWN).joinToString("\n")),
                letters = all(LETTER).filter { it.isNotBlank() }.toSet(),
                chair = all(HIS_CHAIR).firstNotNullOfOrNull(::placeOnPlot),
                days = all(PASSED).firstNotNullOfOrNull(::counted)?.let { (words, days) -> days to words.split(' ').filter { it.isNotEmpty() } },
                shadows = all(SHADOW).mapNotNull { name -> OnHisWall.entries.find { it.name == name } }.toSet(),
            )
        }
    }
}

private fun placeOnPlot(line: String): Pair<Double, Double>? {
    val at = line.split(' ').map { it.toDoubleOrNull() ?: return null }
    return if (at.size == 2 && at.all { it in -PLOT / 2..PLOT / 2 }) at[0] to at[1] else null
}

private fun List<Level>.placeOf(title: String?) = indexOfFirst { it.title == title }

/** The fewest moves that can lead from the start to [garden], for a game whose moves nobody counted. */
fun Level.leastMoves(garden: Garden) =
    this.garden.things.zip(garden.things).sumOf { (from, to) ->
        (if (from.x != to.x || from.z != to.z) 1 else 0) + (if (from.turned != to.turned) 1 else 0)
    }
