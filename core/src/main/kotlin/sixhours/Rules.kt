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
 * A garden that only tells whoever sits in it: which beds had the player beside them for a day, from sunrise to sunset, and
 * where. No bed shades another, so what was learned about one stays true while the others are moved.
 */
data class DayCount(
    /** How many of these days went by in a place that the player had chosen, and that was wrong. How the garden was found is no guess. */
    val wrong: Int = 0,
    /** The beds as they stood on such a day, and whether they were happy. The one that was looked at last is at the end. */
    val lived: Map<Thing, Boolean> = emptyMap(),
    /** Whether the last days went by at the table, after a hint had said that all is well: see [Level.scoreOf]. */
    val told: Boolean = false,
) {
    fun knows(bed: Thing) = bed in lived

    fun knows(garden: Garden) = garden.beds.all(::knows)

    /** The player has spent a day with [bed], which was found as in [start]. A second one in the same place is free. */
    fun passed(bed: Thing, happy: Boolean, start: Garden) =
        if (knows(bed)) lookedAt(bed) else copy(wrong = if (happy || bed in start.things) wrong else wrong + 1, lived = lived + (bed to happy))

    /** Whether the plants of [bed] look happy: as they are, or else as they were in the last place where that was known. */
    fun looks(bed: Thing) = lived[bed] ?: lived.entries.lastOrNull { it.key.id == bed.id }?.value ?: false

    /** The plants keep the look of the last place that was known, so [bed] goes to the end if this is one. */
    fun lookedAt(bed: Thing) = lived[bed]?.let { copy(lived = lived - bed + (bed to it)) } ?: this

    fun lookedAt(garden: Garden) = garden.beds.fold(this) { count, bed -> count.lookedAt(bed) }
}

/** So much more than the fewest moves is worth one star. */
private const val ONE_STAR = 3

/**
 * What such a garden writes down where the others write their moves: no wrong day is worth as much as the fewest moves.
 * So the stars of an earlier version stay what they were. Whoever let the hints find it, and never sat in a bed, gets one.
 */
fun Level.scoreOf(count: DayCount) = par + if (count.told) ONE_STAR else count.wrong
