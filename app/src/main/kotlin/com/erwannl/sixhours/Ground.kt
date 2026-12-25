package com.erwannl.sixhours

import android.graphics.Bitmap
import sixhours.SunMap

private const val PIXELS = 256

/** From no sun at all to [FULL_SUN] hours of it: dark and cold to light and warm, also for eyes that see no colour. */
val SUN_SCALE = listOf(0x17323A, 0x2F5348, 0x6B6B3C, 0xA87C2C, 0xD99A24, 0xF2BC3C)
private val SOIL = SUN_SCALE.map(::parts)

/** A bed in the sun this long or longer has the lightest colour. */
const val FULL_SUN = 10.0

/** While something is placed, a line runs over the lawn at every so many hours of sun. */
const val LINE_EVERY = 3

/** What a day without sun and a day full of it do to grass, and how much of the blotches of the turf is left. */
private class Look(val moss: FloatArray, val straw: FloatArray, val blotches: Float)

private val AT_FULL_SIZE = Look(floatArrayOf(0.52f, 0.68f, 0.66f), floatArrayOf(1.16f, 1.04f, 0.78f), 1f)

/**
 * On the table the real shadows are the puzzle. So the lawn there is even, or a dark patch would be taken
 * for one, and darker as a whole: the lamp above it is strong, and what it does not reach falls back clearly.
 */
private val ON_THE_TABLE = Look(floatArrayOf(0.60f, 0.70f, 0.68f), floatArrayOf(0.92f, 0.86f, 0.66f), 0.6f)

/** The lamp over the table is strong: what is painted for the page has to be darker here. */
private const val PAINT = 0.72f

private fun parts(colour: Int) =
    floatArrayOf((colour shr 16 and 0xFF) / 1f, (colour shr 8 and 0xFF) / 1f, (colour and 0xFF) / 1f)

/** The lawn from above, tinted by the light each spot gets in a day. */
class Lawn(turf: Bitmap, onTable: Boolean = false) {
    private val look = if (onTable) ON_THE_TABLE else AT_FULL_SIZE
    private val grass =
        IntArray(PIXELS * PIXELS).also {
            Bitmap.createScaledBitmap(turf, PIXELS, PIXELS, true).getPixels(it, 0, PIXELS, 0, 0, PIXELS, PIXELS)
        }
    private val middle = FloatArray(3) { c -> grass.sumOf { (it shr (16 - 8 * c) and 0xFF).toLong() } / grass.size.toFloat() }

    /** With [plainly], the light stands out more than the grass: that is what counts while placing a thing. */
    fun paint(map: SunMap, plainly: Boolean): Bitmap {
        // Runs again for every step of a drag: nothing is allocated for a single pixel.
        val sun = FloatArray(PIXELS * PIXELS) { i -> map.between((i % PIXELS + 0.5) / PIXELS, (i / PIXELS + 0.5) / PIXELS).toFloat() }
        val pixels =
            IntArray(PIXELS * PIXELS) { i ->
                val hours = sun[i]
                val part = (hours / FULL_SUN).coerceIn(0.0, 1.0).toFloat()
                val at = part * (SOIL.size - 1)
                val low = at.toInt().coerceAtMost(SOIL.size - 2)
                val line = plainly && onLine(sun, i)
                var colour = 0xFF
                for (c in 0..2) {
                    val blade = middle[c] + ((grass[i] shr (16 - 8 * c) and 0xFF) - middle[c]) * look.blotches
                    var level = blade * (look.moss[c] + (look.straw[c] - look.moss[c]) * part)
                    if (plainly) {
                        val light = SOIL[low][c] + (SOIL[low + 1][c] - SOIL[low][c]) * (at - low)
                        level = (level * 0.2f + light * PAINT * 0.8f) * if (line) 0.45f else 1f
                    }
                    colour = (colour shl 8) or level.toInt().coerceIn(0, 255)
                }
                colour
            }
        return Bitmap.createBitmap(pixels, PIXELS, PIXELS, Bitmap.Config.ARGB_8888)
    }

    /** Whether the pixel to the right or the one below lies on the other side of a line. */
    private fun onLine(sun: FloatArray, i: Int): Boolean {
        val here = (sun[i] / LINE_EVERY).toInt()
        val right = i % PIXELS + 1 < PIXELS && (sun[i + 1] / LINE_EVERY).toInt() != here
        return right || i + PIXELS < sun.size && (sun[i + PIXELS] / LINE_EVERY).toInt() != here
    }
}
