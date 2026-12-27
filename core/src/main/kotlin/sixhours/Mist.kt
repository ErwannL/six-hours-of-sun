package sixhours

import kotlin.math.PI
import kotlin.math.pow
import kotlin.math.sin

// The land in the mist, before there is a country: so a garden that grows out of the table never hangs in an empty sky.

/** How far from the player the rings of the mist are, in metres of the room. The sky is behind the last. */
val MIST_RINGS = listOf(0.0, 0.8, 2.0, 4.0, 7.5, 14.0, 26.0, 48.0, 95.0)

private val MEADOW_NEAR = Tint(0.44, 0.55, 0.27)
private val MEADOW_FAR = Tint(0.60, 0.72, 0.52)
private val PALE = Tint(0.74, 0.84, 0.74)

/** Its colour on ring [far], from 0, at the player's feet, to 1, and [around], from 0 to 1. Meadows and hedges can be guessed. While it spreads all of it is near, so only its rim is pale. */
fun mistColour(far: Double, around: Double): Tint {
    val a = 2 * PI * around
    // Bands that never close to a ring: whoever turns sees another land.
    val bands = 0.5 * sin(far * 31 + 2.2 * sin(a * 2 + 0.7)) + 0.3 * sin(far * 57 + 1.9 * sin(a * 3)) + 0.2 * sin(a * 5 + far * 9)
    val land = MEADOW_NEAR.to(MEADOW_FAR, softly(far / 0.75)) * (1 + 0.13 * bands * softly(far / 0.3))
    return land.to(PALE, softly((far - 0.88) / 0.12))
}

/** What the hour makes of it, to be multiplied with its colour. */
fun mistLight(sun: Vec) = Tint(1.12, 0.80, 0.70).to(Tint(1.0, 1.0, 1.0), daylight(sun))

/** While it grows by this part of the way, the garden sees its meadows spread around it. */
private const val SPREAD_BY = 0.3

/** So far they may be before the garden grows at all, as a part of that way. */
const val MIST_WAITS = 0.6 * SPREAD_BY

/** From nothing to a patch as wide as the small garden, and then to the horizon, as parts of its size. */
private const val PATCH = 0.004

/**
 * How far the mist reaches while the garden grows by this [part], from 0, not there, to 1, the horizon. It spreads from
 * under the garden, always by the same part of itself, and is solid from the start: two see-through things hide each other.
 */
fun mistReach(part: Double) = if (part <= 0.0) 0.0 else PATCH.pow(1 - softly(part / SPREAD_BY))
