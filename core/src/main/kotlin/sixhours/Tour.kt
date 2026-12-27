package sixhours

import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sign
import kotlin.math.sin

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

/** North is on the player's right: so the shadows of noon point right in one garden and left in the other. The houses show their fronts. */
private const val NORTH_ON_THE_RIGHT = 230.0

/** The southern garden with its beds beside the house, as this side of it asks: where they were planted, the house hides one of them. */
private val SOUTHERN_NOON = SOUTHERN.garden.move("tomato", 2.0, 1.5).move("fern", 2.25, -2.0)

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
        TourStep(TourAct.Open(SOUTHERN, SOUTHERN_NOON, turn = NORTH_ON_THE_RIGHT), 2.0, "Melbourne at noon: every shadow points south."),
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

/** The words of the tour in the full-size garden: how far from the eyes, how far below them and how far aside, in degrees, and how wide in metres. */
private const val WORDS_AWAY = 1.5
private const val WORDS_LOW = -33.5
private const val WORDS_ASIDE = 10.0
const val WORDS_WIDE = 0.98

/** The most letters of one line there, which are larger than those over the table. */
const val WORDS_LETTERS = 36

/**
 * Where the words of the tour hang, around the player's feet: low in the first look, over nothing but grass, and a little
 * away from the page with the hour, which is seen at [control].
 */
fun wordsPlace(control: Pair<Double, Double>): Vec {
    val side = Math.toRadians(-WORDS_ASIDE * sign(control.first))
    val up = Math.toRadians(WORDS_LOW)
    return Vec(sin(side) * cos(up) * WORDS_AWAY, EYE_HEIGHT + sin(up) * WORDS_AWAY, -cos(side) * cos(up) * WORDS_AWAY - HEAD_AHEAD)
}

/** How far a plate that hangs [at] a place is tipped back to be read from [eyes], in degrees. Its lines stay level, wherever it hangs. */
fun tippedTo(at: Vec, eyes: Vec) = Math.toDegrees(atan2(at.y - eyes.y, eyes.z - at.z))
