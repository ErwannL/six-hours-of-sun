package sixhours

import kotlin.math.atan2

/** What a bed looks like: well, long and pale from too little sun, or small and brown from too much. */
enum class Leaves { WELL, PALE, DRY }

/** How a bed fares: its [look], and by how much its day is [off] what it asks for, from 0 to 1. */
data class Fares(val look: Leaves, val off: Double = 0.0)

/** How a crop fares with so many [hours] of sun in its day. */
fun Crop.fares(hours: Double): Fares {
    val least = this.hours.start
    val most = this.hours.endInclusive
    return when {
        hours in this.hours -> Fares(Leaves.WELL)
        hours < least -> Fares(Leaves.PALE, (least - hours) / least)
        else -> Fares(Leaves.DRY, ((hours - most) / most).coerceAtMost(1.0))
    }
}

/** The looks that a crop can have. Tomatoes never have too much sun, and ferns never too little. */
val Crop.looks
    get() = listOfNotNull(Leaves.WELL, Leaves.PALE.takeIf { hours.start > 0 }, Leaves.DRY.takeIf { hours.endInclusive < 24 })

/**
 * How the plants of a bed hold themselves: so many times as [high] and as [wide] as they were made, and leaning by [lean]
 * degrees [towards] a point of the compass, given as the turn about the vertical that brings east there.
 */
data class Bearing(val high: Double, val wide: Double, val lean: Double, val towards: Double)

/** How much further a bed leans that is in the player's hand: that is the moment to look at it. */
private const val IN_HAND = 1.35

/**
 * How a bed that [fares] so holds itself while [lit], a part of it from 0 to 1, lies in the sun, which stands towards [sun].
 * What the light reaches gets up and leans to it, and what the shadow covers sinks at once: so a player sees with
 * the leaves where the light is. What has had too much of it turns away.
 */
fun bearing(fares: Fares, lit: Double, sun: Vec, inHand: Boolean = false): Bearing {
    val (high, wide, lean) =
        when (fares.look) {
            Leaves.WELL -> Triple(0.92 + 0.14 * lit, 0.96 + 0.08 * lit, 3 + 10 * lit)
            // It has grown for the light all its life, and reaches for it even in the shade.
            Leaves.PALE -> Triple(0.90 - 0.26 * fares.off + 0.16 * lit, 1.0 + 0.04 * lit, 6 + 12 * lit)
            Leaves.DRY -> Triple(0.96 - 0.16 * fares.off - 0.10 * lit, 0.96 - 0.14 * fares.off, -2 - 7 * lit)
        }
    return Bearing(high, wide, lean * if (inHand) IN_HAND else 1.0, Math.toDegrees(atan2(-sun.z, sun.x)))
}

/** The part of a [bed] that lies in the sun now, from 0 to 1. */
fun Garden.litPart(bed: Thing, sun: Vec): Double {
    if (sun.y <= 0) return 0.0
    val points = bed.bedPoints()
    return points.count { isLit(it, sun) } / points.size.toDouble()
}

/** The one word, or two, for what a crop asks for. No number says it before somebody asks for one. */
val Crop.taste
    get() =
        when (this) {
            Crop.TOMATO -> "lots of sun"
            Crop.SUNFLOWER -> "sun all day"
            Crop.STRAWBERRY -> "sun, not all day"
            Crop.LETTUCE -> "sun and shade"
            Crop.MINT -> "some shade"
            Crop.FERN -> "shade"
        }
