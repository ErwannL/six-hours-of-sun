package sixhours

import kotlin.math.hypot

// The rule of the garden in Rio: the player wants something too. Where they stand there is a chair, and at noon it has to
// lie in the shade. The sun is overhead then, so no wall helps, and whoever stands there has their own shadow under their feet.

/** The hour that counts, by the sun. */
const val SEAT_HOUR = 12.0

/** Nobody has shade whose hat sticks out of it: so far around the head it reaches, in metres. */
private const val HAT = 0.2

/** How far behind the player's place the chair stands, in metres: they have just got up from it. */
private const val BEHIND = 0.35

/** What a seat misses that no crown is anywhere near. The solver adds it up with the hours that beds miss. */
private const val NOWHERE = 3.0

/** The middle of the chair of whoever has their place here. */
val Spot.chair
    get() = Vec(x - lookX * BEHIND, 0.0, z - lookZ * BEHIND)

/** Where the head and the rim of the hat are of whoever has their place here. */
private val Spot.hat
    get() = listOf(0.0 to 0.0, HAT to 0.0, -HAT to 0.0, 0.0 to HAT, 0.0 to -HAT).map { (dx, dz) -> Vec(x + dx, EYE_HEIGHT, z + dz) }

/** Whether there is room for this around the seat, as whoever stands there needs it. A garden without one has room everywhere. */
fun Level.leavesSeat(thing: Thing) = seat == null || thing.leavesRoom(seat)

/** Whether the player has shade at noon, on every date that counts. Always, where they do not ask for it. */
fun Level.seatShaded(garden: Garden): Boolean {
    val seat = seat ?: return true
    return noons.all { noon -> garden.casting.any { it.shadesSeat(seat, noon) } }
}

/** Whether this takes the sun off the seat now. Nothing does that stands on it, as it could in an older version. */
fun Thing.shadesSeat(seat: Spot, light: Vec) = leavesRoom(seat) && seat.hat.all { shades(it, light) }

/** How much [thing] fails to give the seat, for the solver: nothing if it shades it, and less the nearer its crown is. */
internal fun Level.seatMisses(thing: Thing): Double {
    val seat = seat ?: return 0.0
    if (thing.kind == Kind.BED) return NOWHERE
    if (noons.all { thing.shadesSeat(seat, it) }) return 0.0
    if (thing.kind != Kind.TREE) return NOWHERE
    return (0.5 + hypot(thing.x - seat.x, thing.z - seat.z) / 4).coerceAtMost(NOWHERE)
}

/** Further ahead than this a trunk so near is all that one sees: the cosine of 50 degrees. The player may put it there, and a hint only for want of something better. */
private const val AHEAD = 0.64

/** How far the rim of a crown that shades the seat reaches beyond it, in metres. The sun takes about an hour for each. None if its trunk stands in the view. */
internal fun Level.seatSpare(thing: Thing): Double {
    val seat = seat ?: return Double.MAX_VALUE
    val far = hypot(thing.x - seat.x, thing.z - seat.z)
    val ahead = (thing.x - seat.x) * seat.lookX + (thing.z - seat.z) * seat.lookZ > AHEAD * far
    return if (ahead) 0.0 else Thing.CROWN - HAT - far
}

/** Where the player stands when the full-size [garden] has come: at their seat, if there is one and nothing stands on it, or where it is most beautiful. */
fun Level.arrival(garden: Garden, sun: Sun, hour: Double = 10.0): Spot =
    seat?.takeIf { spot -> garden.things.all { it.leavesRoom(spot) } } ?: garden.standingSpot(sun, hour)

/** What a hint says when it is about the player's own shade: when [hint] gives it and they do not have it yet. */
fun Level.clueOfSeat(hint: Hint, garden: Garden): String? {
    if (seatShaded(garden)) return null
    val thing = garden.things.find { it.id == hint.thingId } ?: return null
    if (!seatShaded(Garden(garden.things.map { if (it === thing) it.copy(x = hint.x, z = hint.z, turned = hint.turned) else it }))) return null
    return "Look at the ${thing.kind.label.lowercase()}. At noon it can stand between the sun and your chair."
}
