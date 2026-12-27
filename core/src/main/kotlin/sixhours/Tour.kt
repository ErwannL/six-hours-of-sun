package sixhours

/** What happens in one step of the tour. The app does each of these with the same calls as the player's hand. */
sealed interface TourAct {
    /** Nothing moves: time to look. */
    data object Look : TourAct

    /** Puts [level] on the table, with its things where [garden] has them, turned by [turn] or its own best way. Its letter may lie [open]. */
    data class Open(val level: Level, val garden: Garden = level.garden, val turn: Double? = null, val open: Boolean = false) : TourAct

    /** Draws the sun along its path until [hour]. */
    data class DrawSun(val hour: Double) : TourAct {
        fun at(from: Double, part: Double) = from + (hour - from) * likeAHand(part)
    }

    /** Shows who takes the sun of the bed [id], and when. */
    data class Ask(val id: String) : TourAct

    /** Lifts [id] and carries it to ([x], [z]), in a bow that leans towards ([byX], [byZ]). */
    data class Carry(val id: String, val x: Double, val z: Double, val byX: Double, val byZ: Double) : TourAct {
        /** Where the hand is after [part] of the way that began at [from]: x and z. */
        fun at(from: Thing, part: Double): Pair<Double, Double> {
            val p = likeAHand(part)
            fun bow(a: Double, by: Double, b: Double) = a * (1 - p) * (1 - p) + 2 * by * p * (1 - p) + b * p * p
            return bow(from.x, byX, x) to bow(from.z, byZ, z)
        }
    }

    /** From the table into the full-size garden. */
    data object StepIn : TourAct

    /** The day goes by around the player, until sunset. */
    data object WatchTheDay : TourAct

    /** Back to the table. */
    data object StepBack : TourAct
}

/** One step, how long it takes, and the words that stand near the garden meanwhile. */
data class TourStep(val act: TourAct, val seconds: Double, val caption: String)

/** A hand starts softly, is fastest halfway and stops softly. Both go from 0 to 1. */
fun likeAHand(part: Double): Double {
    val p = part.coerceIn(0.0, 1.0)
    return p * p * p * (10 + p * (6 * p - 15))
}

/** Out of the shade and towards the player, who sees the bed all the way: nine hours of sun, a short way off. */
val INTO_THE_LIGHT = TourAct.Carry("tomato", x = -1.25, z = -2.5, byX = -0.5, byZ = -1.0)

private val HOME = LEVELS[0]

/** The first garden as the tour leaves it. */
private val MENDED = HOME.garden.move(INTO_THE_LIGHT.id, INTO_THE_LIGHT.x, INTO_THE_LIGHT.z)

private val NORTHERN = LEVELS.first { it.title == "North of here" }
private val SOUTHERN = LEVELS.first { it.title == "Upside down" }

/** North is on the player's right: so the shadows of noon point right in one garden and left in the other. */
private const val NORTH_ON_THE_RIGHT = 270.0

/**
 * The tour that plays itself, in about 90 seconds: one garden is mended, two others show that the shadows of
 * the south point the other way, and then the player stands in the first one at its true size.
 */
val TOUR: List<TourStep> =
    listOf(
        // Somebody first, and then what it is about: her letter lies open until the sun is taken.
        TourStep(TourAct.Open(HOME, open = true), 6.0, "Odile's father picks four tomatoes a year."),
        TourStep(TourAct.DrawSun(7.0), 2.0, "Take the sun, and the shadows follow."),
        TourStep(TourAct.DrawSun(17.0), 7.0, "Take the sun, and the shadows follow."),
        TourStep(TourAct.DrawSun(12.0), 2.5, "The house keeps the tomatoes in its shade."),
        TourStep(TourAct.Look, 1.5, "The house keeps the tomatoes in its shade."),
        TourStep(TourAct.Ask("tomato"), 5.0, "A tap shows who takes their sun."),
        TourStep(INTO_THE_LIGHT, 4.5, "So we carry them into the light."),
        // The game itself celebrates here, with a golden day of about six seconds, and her answer comes.
        TourStep(TourAct.Look, 7.0, "Over six hours of sun: happy tomatoes!"),
        TourStep(TourAct.Open(NORTHERN, turn = NORTH_ON_THE_RIGHT), 2.0, "Edinburgh at noon: every shadow points north."),
        TourStep(TourAct.DrawSun(12.0), 2.5, "Edinburgh at noon: every shadow points north."),
        TourStep(TourAct.Look, 3.0, "Edinburgh at noon: every shadow points north."),
        TourStep(TourAct.Open(SOUTHERN, turn = NORTH_ON_THE_RIGHT), 2.0, "Melbourne at noon: every shadow points south."),
        TourStep(TourAct.DrawSun(12.0), 2.5, "Melbourne at noon: every shadow points south."),
        TourStep(TourAct.Look, 3.0, "Melbourne at noon: every shadow points south."),
        TourStep(TourAct.Open(HOME, MENDED), 2.0, "Now let us step into our garden."),
        TourStep(TourAct.DrawSun(9.5), 1.5, "Now let us step into our garden."),
        TourStep(TourAct.StepIn, 9.0, "Now let us step into our garden."),
        TourStep(TourAct.Look, 3.5, "The same garden, at its true size."),
        TourStep(TourAct.WatchTheDay, 17.0, "The same sun passes over your head."),
        TourStep(TourAct.StepBack, 4.0, "And back to the table."),
        TourStep(TourAct.Look, 4.5, "Now it is your turn. Enjoy the sun."),
    )

/** The steps that happen in the full-size garden. [TourAct.StepBack] is the last of them. */
val TOUR_INSIDE: IntRange =
    TOUR.indexOfFirst { it.act == TourAct.StepIn } + 1..TOUR.indexOfFirst { it.act == TourAct.StepBack }

/** The garden that the tour steps into: the last one it opens before that. */
val TOUR_GARDEN: Level =
    TOUR.take(TOUR_INSIDE.first).mapNotNull { it.act as? TourAct.Open }.last().level
