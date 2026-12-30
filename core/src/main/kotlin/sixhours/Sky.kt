package sixhours

import kotlin.math.exp
import kotlin.math.pow

/** Red, green and blue, from 0 to 1, as painted on a screen. */
data class Tint(val r: Double, val g: Double, val b: Double) {
    operator fun get(c: Int) = if (c == 0) r else if (c == 1) g else b

    operator fun times(k: Double) = Tint(r * k, g * k, b * k)

    operator fun plus(o: Tint) = Tint(r + o.r, g + o.g, b + o.b)

    fun to(o: Tint, part: Double) = this * (1 - part) + o * part
}

private fun tint(hex: Int) = Tint((hex shr 16 and 0xFF) / 255.0, (hex shr 8 and 0xFF) / 255.0, (hex and 0xFF) / 255.0)

private val DAY_TOP = tint(0x2C6CB5)
private val DAY_LOW = tint(0xB9D8EE)
private val DAWN_TOP = tint(0x37509A)
private val DAWN_MIDDLE = tint(0xCB88A4)
private val DAWN_LOW = tint(0xF6AC72)
private val EMBER = tint(0xFF8226)

/**
 * The light around the sun itself: gold when it is low, and almost white when it is high, for gold over blue would be
 * a muddy green. Then a small part that is brighter still.
 */
private val GOLD = tint(0xFFC46C)
private val PALE = tint(0xFFF6E2)
private val GLARE = tint(0xFFF0C4)

/** 0 when the sun touches the horizon, 1 when it stands high enough for a plain blue day. */
fun daylight(sun: Vec) = smooth((sun.y / 0.42).coerceIn(0.0, 1.0))

/** 0 for as long as the sun is up, and 1 once it is so far below the horizon that nothing of it is left: only the last scene goes there. */
fun nightfall(sun: Vec) = smooth((-sun.y / 0.2).coerceIn(0.0, 1.0))

private fun smooth(t: Double) = t * t * (3 - 2 * t)

/**
 * The colour of the sky towards [look], a unit vector. Painted by eye, not by physics: blue that pales
 * towards the horizon by day, a band of orange below violet at both ends of the day, warmest under the sun.
 */
fun skyColour(look: Vec, sun: Vec): Tint {
    val day = daylight(sun)
    val up = look.y.coerceIn(0.0, 1.0)
    val blue = DAY_LOW.to(DAY_TOP, up.pow(0.55))
    val low = DAWN_LOW.to(DAWN_MIDDLE, smooth((up / 0.28).coerceIn(0.0, 1.0)))
    val dawn = low.to(DAWN_TOP, smooth(((up - 0.12) / 0.6).coerceIn(0.0, 1.0)))
    val near = (look dot sun).coerceIn(-1.0, 1.0)
    // How much this part of the sky lies on the sun's side, and how close to the ground it is.
    val ember = ((near + 1) / 2).pow(3) * exp(-up * 3.6) * (1 - day) * 0.95
    val ahead = near.coerceAtLeast(0.0)
    val gold = ahead.pow(8) * (0.12 + 0.34 * (1 - day)) + ahead.pow(40) * (0.34 + 0.16 * (1 - day))
    val glare = ahead.pow(260) * 0.5
    return dawn.to(blue, day).to(EMBER, ember).to(GOLD.to(PALE, day), gold.coerceAtMost(0.8)).to(GLARE, glare)
}

/** The light around the sun, from its middle, 0, to where it ends, 1: a soft heart, and a wide veil that has no edge. */
fun sunHalo(far: Double) = if (far >= 1) 0.0 else (0.80 * exp(-far * 13) + 0.30 * exp(-far * 3)) * (1 - far) * (1 - far)

/** Its colour, as so much light and not as numbers of a picture. */
fun haloColour(sun: Vec): Tint {
    val clear = (sun.y / 0.5).coerceIn(0.0, 1.0).let { it * (2 - it) }
    return Tint(1.0, 0.46 + 0.42 * clear, 0.14 + 0.48 * clear)
}

/** The clouds over a garden: how far their picture is [turn]ed about the vertical in degrees, how [high] they stand and how [bright] they are, both at most 1. */
class Clouds(val turn: Double, val high: Double, val bright: Double)

/** Which part of the one picture of clouds stands ahead in the first look of each garden, in degrees from its left edge. The last is for one's own. */
private val AHEAD = listOf(270, 146, 30, 313, 95, 200, 345, 120, 245, 60, 170, 292, 10)

/** No two gardens open on the same clouds, although there is one picture for all of them. [spot] is where the player stands. */
fun cloudsOver(garden: Garden, place: Place, spot: Spot): Clouds {
    val plants = garden.things.map { it.id }.toSet()
    val n = LEVELS.indexOfFirst { it.place == place && it.garden.things.map(Thing::id).toSet() == plants }.let { if (it < 0) LEVELS.size else it }
    return Clouds((AHEAD[n] - spot.turn).mod(360.0), 1 - 0.09 * (n * 2 % 4), 1 - 0.12 * (n * 2 % 5 % 3))
}
