package sixhours

import kotlin.math.abs
import kotlin.math.hypot

// The second half of a hint, in words: where to put the thing, told by what stands there and by the sun. Nobody measures a
// garden in metres, and on a table that turns nobody knows where north is. The pale shape on the lawn shows the exact spot.

/** Beside something: up to here "right" beside it, and from there on a few steps away, in metres from edge to edge. */
internal const val RIGHT_BY = 0.6
internal const val STEPS_AWAY = 1.6

/** Nothing is a landmark for a place further from it than this. */
private const val TOO_FAR = 4.5

/** A shorter way is only a step. */
internal const val A_STEP = 1.3

/** A thing that takes less from a bed than this, in hours, is not put there for its shadow. */
private const val SHADES = 0.5

/** The noon sun is overhead when it leans less than this: then nothing has a sunny side. */
private const val LEANS = 0.15

/** The four sides of a thing, told by the sun that comes to them. */
internal enum class Towards { MORNING, EVENING, NOON, AWAY_FROM_NOON }

/** Where to put the thing of this hint, in one short sentence. */
fun Hint.whereTo(level: Level, garden: Garden): String {
    val thing = garden.things.find { it.id == thingId } ?: return "Try to move something else."
    val there = thing.copy(x = x, z = z, turned = turned)
    val name = thing.nameAmong(garden)
    val them = if (thing.crop?.many == true) "them" else "it"
    val turn = turned != thing.turned
    val far = hypot(x - thing.x, z - thing.z)
    if (far < 0.01) return if (turn) "Tap the $name to turn $them." else "The $name ${if (thing.crop?.many == true) "are" else "is"} in a good place."
    val others = Garden(garden.things.map { if (it === thing) there else it })
    val place = there.placeIn(level, others)
    return (if (far <= A_STEP) "Move the $name just a step: $place" else "Put the $name $place") + if (turn) ", and tap to turn $them." else "."
}

/** Where this stands in [garden], which has it there already. */
internal fun Thing.placeIn(level: Level, garden: Garden): String {
    val suns = level.seasons.map { it to Sun(level.place.latitude, it.dayOfYear) }
    level.seat?.let { if (kind == Kind.TREE && level.noons.all { noon -> shadesSeat(it, noon) }) return "beside your chair, with its leaves over it" }
    val others = garden.things.filter { it !== this }
    // On the equator the noon sun changes sides with the season.
    fun date(mark: Thing, side: Towards, on: Pair<Season, Sun>) =
        if (side in listOf(Towards.NOON, Towards.AWAY_FROM_NOON) && suns.any { mark.towards(this, it.second) != side }) " in ${on.first.label.substringAfter(' ')}" else ""
    if (kind == Kind.BED) others.firstOrNull { it.kind == Kind.TREE && hypot(it.x - x, it.z - z) < Thing.CROWN }?.let { return "under the tree" }
    else {
        // What throws a shadow is put somewhere for a bed.
        val robbed =
            garden.beds.flatMap { bed -> suns.map { on -> Triple(bed, on, Thieves(garden, bed, on.second).lost[id] ?: 0.0) } }.filter { it.third >= SHADES }.sortedByDescending { it.third }
        for ((bed, on, _) in robbed) {
            val name = bed.nameAmong(garden)
            if (kind == Kind.TREE && hypot(bed.x - x, bed.z - z) < Thing.CROWN) return "right beside the $name, with its leaves over ${if (bed.crop!!.many) "them" else "it"}"
            val towards = bed.towards(this, on.second) ?: continue
            if (takesSun(bed, towards, on.second)) return "between the $name and the ${towards.sun} sun${date(bed, towards, on)}"
        }
    }
    val near = others.filter { it.gapTo(this) <= TOO_FAR }.sortedBy { it.gapTo(this) + if (it.kind == Kind.HOUSE) 0.0 else if (it.kind == Kind.BED) 1.0 else 0.4 }
    for (mark in near) {
        val name = mark.nameAmong(garden)
        val gap = mark.gapTo(this)
        val towards = mark.towards(this, suns.first().second) ?: continue
        val date = date(mark, towards, suns.first())
        val by = if (gap <= RIGHT_BY) "right by the $name" else if (gap <= STEPS_AWAY) "by the $name" else "a few steps from the $name"
        return when (towards) {
            Towards.AWAY_FROM_NOON ->
                if (mark.kind == Kind.BED) "$by, away from the noon sun$date"
                else (if (gap <= RIGHT_BY) "right " else if (gap <= STEPS_AWAY) "" else "a few steps ") + "behind the $name, on its shady side$date"
            Towards.NOON -> if (mark.kind == Kind.BED) "$by, towards the noon sun$date" else "$by, on its sunny side$date"
            else -> "$by, towards the ${towards.sun} sun"
        }
    }
    val nearest = others.minByOrNull { it.gapTo(this) } ?: return "anywhere you like"
    return if (nearest.gapTo(this) <= STEPS_AWAY) "close to the ${nearest.nameAmong(garden)}" else "out in the open, away from everything"
}

/** When the sun is on that side, give or take. Nothing is taken from the side where it never is. */
private val Towards.hours
    get() =
        when (this) {
            Towards.MORNING -> 0.0..11.0
            Towards.EVENING -> 13.0..24.0
            Towards.NOON -> 10.0..14.0
            Towards.AWAY_FROM_NOON -> 0.0..-1.0
        }

/** Whether this really stands between [bed] and the sun of that side. */
private fun Thing.takesSun(bed: Thing, side: Towards, sun: Sun) = sun.moments().any { (hour, ray) -> hour in side.hours && bed.bedPoints().any { shades(it, ray) } }

private val Towards.sun
    get() = name.lowercase()

/** What it is called, also beside another of its kind. */
internal fun Thing.nameAmong(garden: Garden): String {
    val name = (crop?.label ?: kind.label).lowercase()
    return if (garden.things.count { it.kind == kind && it.crop == crop } > 1) "nearest $name" else name
}

/** How much lawn there is between this and [other], in metres. */
internal fun Thing.gapTo(other: Thing) =
    hypot((abs(other.x - x) - halfX - other.halfX).coerceAtLeast(0.0), (abs(other.z - z) - halfZ - other.halfZ).coerceAtLeast(0.0))

/** On which side of this [other] stands, on the day of [sun]. Null past a corner, and where the sun gives that side no name. */
internal fun Thing.towards(other: Thing, sun: Sun): Towards? {
    val dx = other.x - x
    val dz = other.z - z
    val besideX = (abs(dx) - halfX).coerceAtLeast(0.0)
    val besideZ = (abs(dz) - halfZ).coerceAtLeast(0.0)
    val noon = sun.direction(12.0)
    return when {
        besideX > besideZ * 1.5 -> if (dx > 0) Towards.MORNING else Towards.EVENING
        besideZ <= besideX * 1.5 || abs(noon.z) < LEANS -> null
        else -> if (dz > 0 == noon.z > 0) Towards.NOON else Towards.AWAY_FROM_NOON
    }
}
