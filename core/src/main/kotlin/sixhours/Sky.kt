package sixhours

import kotlin.math.exp
import kotlin.math.pow

/** Red, green and blue, from 0 to 1, as painted on a screen. */
data class Tint(val r: Double, val g: Double, val b: Double) {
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

/** The light around the sun itself: wide and golden, then a small part that is brighter still. */
private val GOLD = tint(0xFFD27A)
private val GLARE = tint(0xFFE9AC)

/** 0 when the sun touches the horizon, 1 when it stands high enough for a plain blue day. */
fun daylight(sun: Vec) = smooth((sun.y / 0.42).coerceIn(0.0, 1.0))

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
    val gold = ahead.pow(10) * (0.16 + 0.2 * (1 - day)) + ahead.pow(50) * 0.55
    val glare = ahead.pow(300) * 0.6
    return dawn.to(blue, day).to(EMBER, ember).to(GOLD, gold.coerceAtMost(0.75)).to(GLARE, glare)
}
