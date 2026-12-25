package sixhours

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

const val OWN_TITLE = "Your own garden"

/** More things than this are too many for a plot of ten metres, and for the hand that sorts them. */
const val MOST_THINGS = 12

/** Close to the poles there is only one day and one night a year, and nothing to garden for. */
val LATITUDES = -80.0..80.0
val DAYS = 1..365

private val MONTHS =
    listOf("January" to 31, "February" to 28, "March" to 31, "April" to 30, "May" to 31, "June" to 30, "July" to 31, "August" to 31, "September" to 30, "October" to 31, "November" to 30, "December" to 31)

/** The date of any day of the year, from 1 to 365. */
fun seasonOf(dayOfYear: Int): Season {
    var day = dayOfYear.coerceIn(DAYS)
    for ((month, days) in MONTHS) {
        if (day <= days) return Season("$day $month", dayOfYear.coerceIn(DAYS))
        day -= days
    }
    error("a year has 365 days")
}

/** Any place, by how far it is from the equator. The ones the player knows from the gardens have names. */
fun placeAt(latitude: Double): Place {
    val at = latitude.coerceIn(LATITUDES)
    LANDMARKS.find { it.latitude == at }?.let { return it }
    val degrees = abs(at).roundToInt()
    return Place(if (degrees == 0) "The equator, 0°" else "$degrees° ${if (at > 0) "N" else "S"}", at)
}

/** A whole degree, or the place with a name that is no more than [reach] degrees away. */
fun tidyLatitude(degrees: Double, reach: Double = 0.5): Double {
    val at = degrees.coerceIn(LATITUDES)
    val near = LANDMARKS.minBy { abs(it.latitude - at) }.latitude
    return if (abs(near - at) <= reach) near else at.roundToInt().toDouble()
}

/** One degree further north ([by] is 1) or south (-1), and never past a place with a name. */
fun stepLatitude(from: Double, by: Int) = tidyLatitude(from.roundToInt() + by.toDouble())

/** The day before or after, round the year. */
fun stepDay(from: Int, by: Int) = (from - 1 + by).mod(DAYS.last) + 1

/** A garden without a goal: the player says where on earth it is, what day it is and what stands in it. */
data class OwnGarden(val latitude: Double = 43.1, val dayOfYear: Int = JUNE.dayOfYear, val garden: Garden = OWN_START) {
    /** The same garden as a level, for everything that shows levels. It opens and is put back as [OWN_START]. */
    val level =
        Level(
            title = OWN_TITLE,
            brief = "Nobody to please here but yourself. Put in what you have at home, pick your latitude and a day, and see where the light goes.",
            place = placeAt(latitude),
            seasons = listOf(seasonOf(dayOfYear)),
            garden = OWN_START,
        )

    /** Like [sixhours.save], with the place and the day on the second line and the kind of each thing. */
    fun save(): String =
        (listOf(OWN_TITLE, "$latitude $dayOfYear") +
                garden.things.map { "${it.id} ${it.kind} ${it.crop ?: "-"} ${it.x} ${it.z} ${it.turned}" })
            .joinToString("\n")

    companion object {
        /** Null if [text] is not such a garden, or not a legal one. */
        fun restore(text: String): OwnGarden? {
            val lines = text.lines()
            if (lines.first() != OWN_TITLE || lines.size < 2) return null
            val latitude = lines[1].substringBefore(' ').toDoubleOrNull()?.takeIf { it in LATITUDES } ?: return null
            val day = lines[1].substringAfter(' ').toIntOrNull()?.takeIf { it in DAYS } ?: return null
            val things = lines.drop(2).map { thing(it) ?: return null }
            val legal = things.size <= MOST_THINGS && things.distinctBy { it.id }.size == things.size && Garden(things).isLegal()
            return if (legal) OwnGarden(latitude, day, Garden(things)) else null
        }

        private fun thing(line: String): Thing? {
            val words = line.split(' ')
            if (words.size != 6) return null
            val kind = Kind.entries.find { it.name == words[1] } ?: return null
            val crop = Crop.entries.find { it.name == words[2] }
            if ((kind == Kind.BED) != (crop != null)) return null
            return Thing(
                id = words[0],
                kind = kind,
                x = words[3].toDoubleOrNull() ?: return null,
                z = words[4].toDoubleOrNull() ?: return null,
                turned = words[5].toBooleanStrictOrNull() ?: return null,
                movable = true,
                crop = crop,
            )
        }
    }
}

/** Something to begin with: an empty lawn asks more questions than it answers. */
val OWN_START =
    Garden(
        listOf(
            Thing("house", Kind.HOUSE, 0.0, 3.0, movable = true),
            Thing("tomato", Kind.BED, 0.0, -1.0, movable = true, crop = Crop.TOMATO),
            Thing("tree", Kind.TREE, -3.0, -2.0, movable = true),
        )
    )

/**
 * This garden with one more thing, on the free spot nearest to the middle, or null if there is no room.
 * With a path around it if there is one to be had, so that it is not taken for a part of its neighbour.
 * A bed needs a [crop]: tomatoes, if nobody says otherwise.
 */
fun Garden.add(kind: Kind, crop: Crop? = null): Garden? {
    if (things.size >= MOST_THINGS) return null
    val planted = if (kind == Kind.BED) crop ?: Crop.TOMATO else null
    val name = (planted?.name ?: kind.name).lowercase()
    val id = generateSequence(1) { it + 1 }.map { if (it == 1) name else "$name-$it" }.first { id -> things.none { it.id == id } }
    val steps = (-20..20).map { it * 0.25 }
    return listOf(false, true).firstNotNullOfOrNull { turned ->
        steps
            .flatMap { x -> steps.map { z -> Thing(id, kind, x, z, turned, movable = true, crop = planted) } }
            .filter { new -> new.fits() && things.none { it.overlaps(new) } }
            .minByOrNull { new -> hypot(new.x, new.z) + if (hasPath(new)) 0.0 else PLOT }
            ?.let { Garden(things + it) }
    }
}

private const val PATH = 0.5

private fun Garden.hasPath(new: Thing) =
    listOf(-PATH, 0.0, PATH).all { x -> listOf(-PATH, 0.0, PATH).all { z -> new.copy(x = new.x + x, z = new.z + z).let { moved -> things.none { it.overlaps(moved) } } } }

/** Where on the plot it stands, in words, to tell two of a kind apart. */
val Thing.corner: String
    get() {
        val northSouth = if (z < -PLOT / 6) "north" else if (z > PLOT / 6) "south" else null
        val eastWest = if (x < -PLOT / 6) "west" else if (x > PLOT / 6) "east" else null
        return listOfNotNull(northSouth, eastWest).joinToString("-").ifEmpty { "middle" }
    }

fun Garden.remove(id: String) = Garden(things.filter { it.id != id })
