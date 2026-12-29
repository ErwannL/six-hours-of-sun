package sixhours

import java.util.Locale

/** A few minutes of shade in a whole day are not worth words, in hours. */
private const val WORTH_WORDS = 0.1

/** The bed that loses the most sun to the thing [id] among [days], and how many hours. Null if none loses any. */
fun robbedMost(id: String, days: List<Pair<Thing, BedDay>>): Pair<Thing, Double>? =
    days.mapNotNull { (bed, day) -> day.thieves.lost[id]?.let { bed to it } }.maxByOrNull { it.second }?.takeIf { it.second >= WORTH_WORDS }

/** What a thing takes from the beds on the day of [days], and that it can be turned, or why it cannot be [moved][refusal]: for the first tap on it. */
fun Thing.inWords(days: List<Pair<Thing, BedDay>>, refusal: String? = null): String {
    val takes = robbedMost(id, days)?.let { (bed, hours) -> "${hours(hours)} of sun from the ${bed.crop!!.plants}" } ?: "no sun from any bed"
    return "The ${kind.label.lowercase()} takes $takes." + if (refusal != null) " $refusal" else if (turns) " Tap it again to turn it." else ""
}

/**
 * The first half of a hint: which thing to think about, and what is wrong with the light there. Where to put it is
 * the second half. [days] are those of [garden], on every date that counts.
 */
fun Hint.clue(garden: Garden, days: Map<Season, List<Pair<Thing, BedDay>>>): String {
    val thing = garden.things.find { it.id == thingId } ?: return "Try to move something else."
    val wrong = days.flatMap { (season, beds) -> beds.map { (bed, day) -> Case(bed, day, if (days.size > 1) " on ${season.label}" else "") } }
    val dark = wrong.filter { it.day.hours < it.crop.hours.start }
    val burnt = wrong.filter { it.day.hours > it.crop.hours.endInclusive }
    if (thing.kind == Kind.BED) {
        val look = "Look at the ${thing.crop!!.plants}."
        val case = (dark + burnt).firstOrNull { it.bed.id == thingId } ?: return "$look Another place is better for the whole garden."
        val thief = case.day.thieves.named.firstOrNull()?.takeIf { case in dark }
        return if (thief == null) "$look ${case.tooMuch(if (case.crop.many) "They" else "It")}"
        else "$look The ${case.day.thieves.nameOf(thief)} takes ${hours(case.day.thieves.lost.getValue(thief))} of ${if (case.crop.many) "their" else "its"} sun${case.date}."
    }
    val look = "Look at the ${thing.kind.label.lowercase()}."
    val robbed = dark.filter { (it.day.thieves.lost[thingId] ?: 0.0) >= WORTH_WORDS }.maxByOrNull { it.day.thieves.lost.getValue(thingId) }
    if (robbed != null) return "$look It takes ${hours(robbed.day.thieves.lost.getValue(thingId))} of sun from the ${robbed.crop.plants}${robbed.date}."
    val hot = burnt.maxByOrNull { it.day.hours - it.crop.hours.endInclusive } ?: return "$look Another place is better for the whole garden."
    return "$look ${hot.tooMuch("The ${hot.crop.plants}")}"
}

/** The same without numbers: what is wrong. Whoever has not [lived] a day in that place yet only learns what to watch there. */
fun Hint.clueByEye(garden: Garden, days: Map<Season, List<Pair<Thing, BedDay>>>, lived: Boolean): String {
    val (bed, day) = days.values.first().firstOrNull { it.first.id == thingId } ?: return clue(garden, days)
    val crop = bed.crop!!
    val wants = if (crop.many) "They want" else "It wants"
    val thief = day.thieves.named.firstOrNull()?.takeIf { day.hours < crop.hours.start }?.let(day.thieves::nameOf)
    if (!lived) return "Spend a day with the ${crop.plants}, and watch ${thief?.let { "the $it" } ?: "the sun"}."
    return "Look at the ${crop.plants}. " +
        when {
            thief != null -> "The $thief takes too much of ${if (crop.many) "their" else "its"} sun."
            day.hours > crop.hours.endInclusive -> "$wants more shade than this."
            else -> "Another place is better for the whole garden."
        }
}

/** A bed on one of the dates. */
private class Case(val bed: Thing, val day: BedDay, val date: String) {
    val crop = bed.crop!!

    fun tooMuch(who: String) = "$who ${if (crop.many) "get" else "gets"} ${hours(day.hours)}$date, and ${crop.wants}."
}

private val Crop.plants
    get() = label.lowercase()

private fun hours(number: Double) = "%.1f h".format(Locale.ROOT, number)

/** Two presses in less time are one hand that trembles, in milliseconds. */
private const val DELIBERATE = 450L

/**
 * Whether a press on the last scene opens it. Whoever [knows] how the story ends goes straight in. All others are asked
 * once more, since [asked], and a second press only counts if there was time to read.
 */
fun opensTheEnding(knows: Boolean, asked: Long?, now: Long) = knows || asked != null && now - asked >= DELIBERATE
