package sixhours

/** A rule of the third garden: [thing] stays where it is unless somebody sleeps, at these [hours]. The sun is the key. */
data class Nap(val thing: String, val hours: ClosedFloatingPointRange<Double>) {
    fun guards(id: String?, hour: Double) = id == thing && hour !in hours

    val from
        get() = "%d:00".format(hours.start.toInt())

    val until
        get() = "%d:00".format(hours.endInclusive.toInt())

    /** For whoever took the thing while he was awake, and for a hint about it. */
    val refusal
        get() = "He is awake. The $thing moves from $from to $until."
}

/** After lunch, by the sun. */
val AFTER_LUNCH = Nap("shed", 13.0..15.0)

/**
 * A garden without numbers: which arrangements have had their day, from sunrise to sunset. Only those say how many hours they give.
 */
data class DayCount(
    /** How many days went by over something the player had arranged. How the garden was found is no guess. */
    val days: Int = 0,
    /** The arrangements whose day has passed, the one that was looked at last at the end. */
    val seen: List<Garden> = emptyList(),
) {
    fun knows(garden: Garden) = garden in seen

    /** The day of [garden] has passed. A second look at the same garden is free. */
    fun passed(garden: Garden, start: Garden) =
        if (knows(garden)) lookedAt(garden) else DayCount(if (garden == start) days else days + 1, seen + garden)

    /** The plants keep the look of the last garden that was known, so [garden] goes to the end if it is one. */
    fun lookedAt(garden: Garden) = if (knows(garden) && seen.last() != garden) copy(seen = seen - garden + garden) else this
}

/**
 * What a garden without numbers writes down where the others write their moves: the first right day is worth as much as the
 * fewest moves. So the stars of an earlier version stay what they were.
 */
fun Level.scoreOf(days: Int) = par - 1 + maxOf(days, 1)
