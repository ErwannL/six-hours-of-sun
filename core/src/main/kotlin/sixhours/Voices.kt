package sixhours

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** Where a voice of the garden comes from. */
enum class Haunt {
    /** Up in the tree, or on the tallest thing there is. */
    PERCH,

    /** Over the first bed. */
    BED,

    /** From beyond the edge, now here and now there. */
    EDGE,

    /** High over the garden, now here and now there. */
    SKY,
}

/**
 * All that is heard of a place besides the music: who lives there, and when they are heard. One [land] sounds unlike
 * another, and an April morning unlike a night in June. Some go on all the time. The others say what they have to say,
 * which takes so many [seconds], and rest as long as [rests] says, at their liveliest. Each is a file made by tools/make_sounds.py.
 */
enum class Voice(val lands: Set<Land>, val haunt: Haunt, val rests: ClosedRange<Double>? = null, val seconds: Double = 0.0) {
    WIND(Land.entries.toSet(), Haunt.PERCH),

    /** The dawn chorus of a European spring: a blackbird, a great tit, sparrows. */
    BIRDS(setOf(Land.TOULON, Land.EDINBURGH, Land.TROMSO), Haunt.PERCH, 1.0..6.0, 13.0),

    /** The only one that sings in autumn and winter too. */
    ROBIN(setOf(Land.TOULON, Land.EDINBURGH), Haunt.PERCH, 3.0..9.0, 11.5),
    PIGEON(setOf(Land.EDINBURGH), Haunt.EDGE, 6.0..16.0, 8.6),
    GULL(setOf(Land.TROMSO), Haunt.SKY, 4.0..13.0, 5.2),
    GULLS(setOf(Land.TROMSO), Haunt.EDGE, 3.0..10.0, 6.4),

    /** The rufous-collared sparrow, which wakes Quito. */
    SPARROW(setOf(Land.QUITO), Haunt.PERCH, 3.0..8.0, 7.4),

    /** The great kiskadee of Rio says its own name: bem-te-vi. */
    KISKADEE(setOf(Land.RIO), Haunt.PERCH, 3.0..10.0, 6.4),

    /** The Australian magpie, which is no magpie and sings like a flute. */
    MAGPIE(setOf(Land.MELBOURNE), Haunt.PERCH, 4.0..11.0, 12.6),
    BEES(Land.entries.toSet(), Haunt.BED),
    CICADAS(setOf(Land.TOULON, Land.RIO), Haunt.PERCH),
    CRICKETS(setOf(Land.TOULON, Land.MELBOURNE), Haunt.EDGE),
    FROGS(setOf(Land.QUITO, Land.RIO), Haunt.EDGE),

    /** The scops owl: one soft note, again and again, all through a summer night in the south of France. */
    SCOPS(setOf(Land.TOULON), Haunt.EDGE, 1.0..1.6, 1.4),

    /** The tawny owl, in the north. */
    OWL(setOf(Land.EDINBURGH), Haunt.EDGE, 7.0..15.0, 8.2);

    /** How loud it is under [sun] at [hour], from 0 to 1. The wind has its own way to be loud: see [windHeard]. */
    fun loudness(land: Land, sun: Sun, hour: Double): Double {
        if (land !in lands) return 0.0
        val height = sun.direction(hour).y
        val warm = sun.warmth()
        val spring = ramp(sun.season(BEST_SPRING), 0.0, 0.5)
        return when (this) {
            WIND -> 1.0
            BIRDS -> spring * sun.song(hour)
            ROBIN -> (1 - spring) * sun.song(hour)
            PIGEON, SPARROW, KISKADEE, MAGPIE -> sun.song(hour)
            // They hardly sleep where it does not get dark.
            GULL, GULLS -> 0.35 + 0.65 * sun.song(hour)
            BEES -> ramp(height, 0.45, 0.75)
            // Only in the heat of a summer's day: not one in April, and in September only around noon.
            CICADAS -> ramp(height, 0.6, 0.85) * ramp(warm, 0.3, 0.75)
            CRICKETS -> sun.dusk(hour) * ramp(warm, -0.75, 0.0)
            SCOPS -> sun.dusk(hour) * ramp(warm, -0.75, -0.2)
            FROGS, OWL -> sun.dusk(hour)
        }
    }

    /** Where it is heard from the [turn]th time, in garden metres. A tree sounds unlike a shed, and its birds go where it goes. */
    fun spot(things: List<Thing>, turn: Int): Vec {
        val around = Math.toRadians(turn * GOLDEN + ordinal * 100.0)
        return when (haunt) {
            Haunt.PERCH -> {
                val perch = things.firstOrNull { it.kind == Kind.TREE } ?: things.maxByOrNull { it.kind.height }
                if (perch == null) Vec(-4.0, 3.0, -4.0) else Vec(perch.x, perch.kind.height * if (rests == null) 0.7 else 1.0, perch.z)
            }
            Haunt.BED -> things.firstOrNull { it.kind == Kind.BED }?.let { Vec(it.x, 0.6, it.z) } ?: Vec(0.0, 0.6, 0.0)
            Haunt.EDGE -> Vec(EDGE * cos(around), if (this == CRICKETS || this == FROGS) 0.1 else 3.0, EDGE * sin(around))
            Haunt.SKY -> Vec(SKY * cos(around), SKY, SKY * sin(around))
        }
    }

    /** How long it is silent now that it was heard, in seconds: longer when it is not at its liveliest. [chance] is from 0 to 1. */
    fun rest(loudness: Double, chance: Double): Double {
        val rests = rests ?: return 0.0
        return (rests.start + (rests.endInclusive - rests.start) * chance) / loudness.coerceIn(0.4, 1.0)
    }

    companion object {
        /** Who is heard on a day with this [sun] at all. Nobody else has to be loaded. */
        fun on(land: Land, sun: Sun): List<Voice> =
            entries.filter { voice -> (0..24).any { voice.loudness(land, sun, sun.sunrise + sun.dayLength * it / 24) > FAINT } }

        private const val FAINT = 0.05
    }
}

/** What of the wind is heard while it is so [strong], from 0 to 1, as it is seen in the grass: see [Wind.strength]. */
fun windHeard(strong: Double) = 0.25 + 0.75 * strong.coerceIn(0.0, 1.0)

/**
 * How much of the music there is after so many [seconds] of it. It is 40 seconds long. After it was heard twice it steps
 * back for one round and leaves the garden to those who live there, so nobody hears the same tune without an end.
 */
fun musicHeard(seconds: Double): Double {
    val at = seconds.mod(ROUND * 3)
    val away = ramp(at, ROUND * 2, ROUND * 2 + 6) * (1 - ramp(at, ROUND * 3 - 6, ROUND * 3))
    return 1 - (1 - STEPS_BACK) * away
}

private const val ROUND = 40.0
private const val STEPS_BACK = 0.25

/** How far out the edge of the garden is where the crickets are, and how high the gulls fly, in metres. */
private const val EDGE = 6.0
private const val SKY = 7.0

/** One turn after another by this angle never comes back to the same side. */
private const val GOLDEN = 137.5

/** The first of May, and the first of August. South of the equator half a year later. */
private const val BEST_SPRING = 121
private const val WARMEST = 213

/** From 1 on the [best] day of the year to -1 half a year from it. */
private fun Sun.season(best: Int) = cos(2 * PI * (dayOfYear - best) / 365.25) * if (latitude < 0) -1 else 1

/** Near the equator it is never cold, nor quite as hot. */
private fun Sun.warmth() = if (abs(latitude) < 10) 0.5 else season(WARMEST)

/** Birds are at their liveliest in the first two hours of light. They are quiet at noon, and sing once more before the night. */
private fun Sun.song(hour: Double): Double {
    // Without a night they rest all the same, late in the evening.
    if (neverSets) return NOON_SONG + (1 - NOON_SONG) * softly(0.5 + 0.5 * cos(2 * PI * (hour - 4) / 24))
    if (dayLength == 0.0) return 0.0
    val morning = 1 - ramp(hour - sunrise, 1.5, dayLength / 3)
    val evening = 0.6 * ramp(hour - sunset, -3.0, -1.5)
    return (NOON_SONG + (1 - NOON_SONG) * maxOf(morning, evening)) * (1 - ramp(hour - sunset, -0.8, -0.1))
}

private const val NOON_SONG = 0.3

/** From 0 by day to 1 when the sun goes down. The last of the night can still be heard at sunrise. */
private fun Sun.dusk(hour: Double): Double {
    if (neverSets || dayLength == 0.0) return 0.0
    val height = direction(hour).y
    return if (hour > 12) 1 - ramp(height, 0.0, 0.3) else 0.6 * (1 - ramp(height, 0.0, 0.1))
}

/** Goes softly from 0 at [from] to 1 at [to]. */
private fun ramp(value: Double, from: Double, to: Double) = softly((value - from) / (to - from))
