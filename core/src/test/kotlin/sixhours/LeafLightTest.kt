package sixhours

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertTrue

class LeafLightTest {
    private fun way(around: Double, up: Double) = Vec(sin(around) * cos(up), sin(up), -cos(around) * cos(up))

    private fun Tint.bright() = 0.3 * r + 0.59 * g + 0.11 * b

    @Test
    fun `wherever the player looks there is something to see, also below and at sunrise`() {
        for (sun in listOf(Vec(0.4, 0.6, -0.5).unit(), Vec(0.95, 0.03, -0.1).unit())) {
            val light = LeafLight(sun)
            for (up in -80..80 step 20) for (around in 0 until 360 step 20) {
                // A piece as wide as two hands held out.
                val seen = (-4..4).flatMap { a -> (-4..4).map { b -> way(Math.toRadians(around + a * 5 / cos(Math.toRadians(up.toDouble())).coerceAtLeast(0.2)), Math.toRadians((up + b * 5.0).coerceIn(-90.0, 90.0))) } }.map { light.towards(it).bright() }
                assertTrue(seen.max() - seen.min() > 0.12, "flat at $around, $up: ${seen.min()} to ${seen.max()}")
                // Neither a dark moment nor a flash.
                assertTrue(seen.average() in 0.4..0.85, "${seen.average()} at $around, $up")
            }
        }
    }

    @Test
    fun `its edges are soft, and it has no seam`() {
        val light = LeafLight(Vec(0.4, 0.6, -0.5).unit())
        for (i in 0 until 2000) {
            val a = light.towards(way(2 * PI * i / 2000, -0.4)).bright()
            val b = light.towards(way(2 * PI * (i + 1) / 2000, -0.4)).bright()
            assertTrue(kotlin.math.abs(a - b) < 0.08, "at $i: $a, $b")
        }
    }
}
