package sixhours

import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * What passes before the player's eyes while the garden changes its size: light that falls through leaves, out of focus.
 * All around them, also below, for whoever looks at a bed looks down. Its colours are those of the hour.
 */
class LeafLight(private val sun: Vec, seed: Int = 4) {
    /** A round of light, or a leaf before it: where it is, the cosine of its rim, and how much of its colour it gives. */
    private class Round(val at: Vec, val rim: Double, val soft: Double, val tint: Tint, val strong: Double)

    private val rounds: List<Round>
    private val day = daylight(sun)

    init {
        val random = Random(seed)
        fun round(i: Int, of: Int, wide: ClosedFloatingPointRange<Double>, tint: Tint, strong: Double): Round {
            // Spread evenly over the whole ball, and then moved a little: so there is no place without any.
            val y = (1 - 2 * (i + 0.5) / of + random.nextDouble(-0.06, 0.06)).coerceIn(-1.0, 1.0)
            val around = i * PI * (3 - sqrt(5.0)) + random.nextDouble(-0.25, 0.25)
            val flat = sqrt(1 - y * y)
            val half = Math.toRadians(random.nextDouble(wide.start, wide.endInclusive))
            return Round(Vec(sin(around) * flat, y, -cos(around) * flat), cos(half), cos(half * 0.55) - cos(half), tint, strong)
        }
        rounds =
            List(LEAVES) { round(it, LEAVES, 13.0..26.0, LEAF.to(LEAF_AT_DAWN, 1 - day), random.nextDouble(0.35, 0.7)) } +
                List(LIGHTS) { round(it, LIGHTS, 3.0..10.0, if (it % 3 == 0) FRESH.to(ROSY, 1 - day) else BRIGHT.to(GOLDEN, 1 - day), random.nextDouble(0.3, 0.85)) }
    }

    /** The colour towards [look], a unit vector. */
    fun towards(look: Vec): Tint {
        // From the light sky above, down to the green of the garden.
        val up = asin(look.y.coerceIn(-1.0, 1.0)) / (PI / 2)
        val sky = skyColour(Vec(look.x, 0.25 + 0.3 * up.coerceAtLeast(0.0), look.z).unit(), sun)
        var tint = DEEP.to(DEEP_AT_DAWN, 1 - day).to(sky, 0.25 + 0.6 * softly((up + 0.35) / 0.9))
        for (it in rounds) {
            val near = look dot it.at
            if (near > it.rim) tint = tint.to(it.tint, it.strong * softly((near - it.rim) / it.soft))
        }
        return tint
    }

    private companion object {
        const val LEAVES = 40
        const val LIGHTS = 190
        val DEEP = Tint(0.52, 0.70, 0.34)
        val DEEP_AT_DAWN = Tint(0.84, 0.60, 0.36)
        val LEAF = Tint(0.38, 0.60, 0.22)
        val LEAF_AT_DAWN = Tint(0.66, 0.50, 0.22)
        val FRESH = Tint(0.80, 0.92, 0.52)
        val ROSY = Tint(1.0, 0.76, 0.56)
        val BRIGHT = Tint(1.0, 0.98, 0.84)
        val GOLDEN = Tint(1.0, 0.92, 0.68)
    }
}
