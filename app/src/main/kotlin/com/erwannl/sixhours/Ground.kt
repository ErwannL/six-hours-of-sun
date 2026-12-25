package com.erwannl.sixhours

import android.graphics.Bitmap
import sixhours.SunMap

private const val PIXELS = 256

/** Soil colours from no sun at all to ten hours of it. */
private val SOIL =
    listOf(0x1F3A3D, 0x31544C, 0x6B6B45, 0xB58A3E, 0xF0B541, 0xFFE08A).map(::parts)
private const val FULL_SUN = 10.0

/** What a day without sun and a day full of it do to grass. */
private val MOSS = floatArrayOf(0.52f, 0.68f, 0.66f)
private val STRAW = floatArrayOf(1.16f, 1.04f, 0.78f)

private fun parts(colour: Int) =
    floatArrayOf((colour shr 16 and 0xFF) / 1f, (colour shr 8 and 0xFF) / 1f, (colour and 0xFF) / 1f)

/** The lawn from above, tinted by the light each spot gets in a day. */
class Lawn(turf: Bitmap) {
    private val grass =
        IntArray(PIXELS * PIXELS).also {
            Bitmap.createScaledBitmap(turf, PIXELS, PIXELS, true).getPixels(it, 0, PIXELS, 0, 0, PIXELS, PIXELS)
        }

    /** With [plainly], the light stands out more than the grass: that is what counts while placing a thing. */
    fun paint(map: SunMap, plainly: Boolean): Bitmap {
        // Runs again for every step of a drag: nothing is allocated for a single pixel.
        val pixels =
            IntArray(PIXELS * PIXELS) { i ->
                val hours = map.between((i % PIXELS + 0.5) / PIXELS, (i / PIXELS + 0.5) / PIXELS)
                val part = (hours / FULL_SUN).coerceIn(0.0, 1.0).toFloat()
                val at = part * (SOIL.size - 1)
                val low = at.toInt().coerceAtMost(SOIL.size - 2)
                var colour = 0xFF
                for (c in 0..2) {
                    val blade = (grass[i] shr (16 - 8 * c) and 0xFF).toFloat()
                    var level = blade * (MOSS[c] + (STRAW[c] - MOSS[c]) * part)
                    if (plainly) {
                        val light = SOIL[low][c] + (SOIL[low + 1][c] - SOIL[low][c]) * (at - low)
                        level = level * 0.25f + light * 0.75f
                    }
                    colour = (colour shl 8) or level.toInt().coerceIn(0, 255)
                }
                colour
            }
        return Bitmap.createBitmap(pixels, PIXELS, PIXELS, Bitmap.Config.ARGB_8888)
    }
}
