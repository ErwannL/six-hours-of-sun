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

    /** Takes the place of the bed [id], three times smaller. */
    data class SitDown(val id: String) : TourAct

    /** The day of that bed goes by around the player, until sunset. */
    data object WatchTheDay : TourAct

    /** Back to the player's own size. */
    data object StandUp : TourAct

    /** Seen from further off, early on a summer's day: somebody waters four tomatoes. It is not said who, or why there. */
    data object HisMorning : TourAct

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

private val NIGHTLESS = LEVELS.first { it.title == "The sun that never sets" }

/**
 * The tour that plays itself. One garden is mended on the table, and one shows a sun that never sets. Then the player
 * stands where the tomatoes were planted at first: only there the sun goes behind the roof before their eyes, and
 * whoever waters them comes there too. That morning is as much as the tour gives away of the last letter.
 */
val TOUR: List<TourStep> =
    listOf(
        // Somebody first, and then what it is about: her letter lies open until the sun is taken.
        TourStep(TourAct.Open(HOME, open = true), 8.5, "Odile sends you a garden and a letter."),
        TourStep(TourAct.DrawSun(7.0), 2.8, "Take the sun, and the shadows follow."),
        TourStep(TourAct.DrawSun(17.0), 6.0, "Take the sun, and the shadows follow."),
        TourStep(TourAct.DrawSun(12.0), 3.6, "The house keeps the tomatoes in its shade."),
        TourStep(TourAct.Ask("tomato"), 4.4, "A tap shows who takes their sun."),
        TourStep(INTO_THE_LIGHT, 5.6, "So we carry them into the light."),
        // The game itself celebrates here, with a golden day of about six seconds, and her answer comes.
        TourStep(TourAct.Look, 6.5, "Over six hours of sun: happy tomatoes!"),
        TourStep(TourAct.Open(NIGHTLESS), 1.2, "Up in Tromsø, the sun shines at midnight."),
        TourStep(TourAct.DrawSun(23.95), 7.0, "Up in Tromsø, the sun shines at midnight."),
        TourStep(TourAct.Look, 0.8, "Up in Tromsø, the sun shines at midnight."),
        TourStep(TourAct.Open(HOME), 1.6, "Now step in, to where he planted them."),
        TourStep(TourAct.StepIn, 2.4, "Now step in, to where he planted them."),
        TourStep(TourAct.Look, 3.5, "The same garden, at its true size."),
        TourStep(TourAct.SitDown("tomato"), 3.5, "Sit where the tomatoes stand."),
        TourStep(TourAct.WatchTheDay, 12.0, "At seven, the roof takes their sun."),
        TourStep(TourAct.StandUp, 2.2, "Stand up, and all is small again."),
        TourStep(TourAct.Look, 1.4, "Stand up, and all is small again."),
        TourStep(TourAct.HisMorning, 9.0, "At dawn, somebody waters them."),
        // He is there until the table has come.
        TourStep(TourAct.StepBack, 0.3, "At dawn, somebody waters them."),
        TourStep(TourAct.Look, 3.5, "Now it is your turn."),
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
