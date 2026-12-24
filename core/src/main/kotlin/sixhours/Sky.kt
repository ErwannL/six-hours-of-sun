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
private val DAWN_TOP = tint(0x3E5488)
private val DAWN_MIDDLE = tint(0xB393AE)
private val DAWN_LOW = tint(0xE9B08A)
private val EMBER = tint(0xFF9A45)
private val GLARE = tint(0xFFF3D6)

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
    val ember = ((near + 1) / 2).pow(4) * exp(-up * 4.5) * (1 - day) * 0.85
    val glare = near.coerceAtLeast(0.0).pow(24) * (0.22 + 0.25 * (1 - day)) + near.coerceAtLeast(0.0).pow(220) * 0.45
    return dawn.to(blue, day).to(EMBER, ember).to(GLARE, glare.coerceAtMost(0.8))
}
