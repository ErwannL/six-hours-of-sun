package sixhours

import kotlin.math.PI
import kotlin.math.sin

// The land in the mist, before there is a country: so a garden that grows out of the table never hangs in an empty sky.

/** How far from the player the rings of the mist are, in metres of the room. The sky is behind the last. */
val MIST_RINGS = listOf(0.0, 0.8, 2.0, 4.0, 7.5, 14.0, 26.0, 48.0, 95.0)

private val MEADOW_NEAR = Tint(0.44, 0.55, 0.27)
private val MEADOW_FAR = Tint(0.66, 0.77, 0.66)
private val PALE = Tint(0.82, 0.90, 0.92)

/** Its colour on ring [far], from 0, at the player's feet, to 1, and [around], from 0 to 1. Meadows and hedges can be guessed. */
fun mistColour(far: Double, around: Double): Tint {
    val a = 2 * PI * around
    // Bands that never close to a ring: whoever turns sees another land.
    val bands = 0.5 * sin(far * 31 + 2.2 * sin(a * 2 + 0.7)) + 0.3 * sin(far * 57 + 1.9 * sin(a * 3)) + 0.2 * sin(a * 5 + far * 9)
    val land = MEADOW_NEAR.to(MEADOW_FAR, softly(far / 0.75)) * (1 + 0.075 * bands * softly(far / 0.3))
    return land.to(PALE, softly((far - 0.55) / 0.4))
}

/** How solid it is there: it ends in the haze, where the sky begins. */
fun mistSolid(far: Double) = 1 - softly((far - 0.7) / 0.28)

/** What the hour makes of it, to be multiplied with its colour. */
fun mistLight(sun: Vec) = Tint(1.12, 0.80, 0.70).to(Tint(1.0, 1.0, 1.0), daylight(sun))

/** How much of the mist is seen while the garden grows by this [part], and the [country] is there from 0 to 1. */
fun mistThere(part: Double, country: Double) = softly((part - 0.16) / 0.2) * (1 - country.coerceIn(0.0, 1.0))
