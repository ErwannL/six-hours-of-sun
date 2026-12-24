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

private fun soil(hours: Double): FloatArray {
    val at = (hours / FULL_SUN).coerceIn(0.0, 1.0) * (SOIL.size - 1)
    val low = at.toInt().coerceAtMost(SOIL.size - 2)
    val part = (at - low).toFloat()
    return FloatArray(3) { SOIL[low][it] + (SOIL[low + 1][it] - SOIL[low][it]) * part }
}

private fun rgb(c: FloatArray) =
    (0xFF shl 24) or (c[0].level() shl 16) or (c[1].level() shl 8) or c[2].level()

private fun Float.level() = toInt().coerceIn(0, 255)

/** The lawn from above, tinted by the light each spot gets in a day. */
class Lawn(turf: Bitmap) {
    private val grass =
        IntArray(PIXELS * PIXELS).also {
            Bitmap.createScaledBitmap(turf, PIXELS, PIXELS, true).getPixels(it, 0, PIXELS, 0, 0, PIXELS, PIXELS)
        }

    /** With [plainly], the light stands out more than the grass: that is what counts while placing a thing. */
    fun paint(map: SunMap, plainly: Boolean): Bitmap {
        val pixels =
            IntArray(PIXELS * PIXELS) { i ->
                val hours = map.between((i % PIXELS + 0.5) / PIXELS, (i / PIXELS + 0.5) / PIXELS)
                val part = (hours / FULL_SUN).coerceIn(0.0, 1.0).toFloat()
                val blade = parts(grass[i])
                val living = FloatArray(3) { blade[it] * (MOSS[it] + (STRAW[it] - MOSS[it]) * part) }
                if (plainly) {
                    val light = soil(hours)
                    rgb(FloatArray(3) { living[it] * 0.25f + light[it] * 0.75f })
                } else {
                    rgb(living)
                }
            }
        return Bitmap.createBitmap(pixels, PIXELS, PIXELS, Bitmap.Config.ARGB_8888)
    }
}
