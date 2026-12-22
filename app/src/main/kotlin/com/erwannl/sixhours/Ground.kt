package com.erwannl.sixhours

import android.graphics.Bitmap
import sixhours.Garden
import sixhours.SunMap
import sixhours.Vec
import sixhours.pointAt

private const val PIXELS = 96

/** Soil colours from no sun at all to ten hours of it. */
private val SOIL =
    listOf(0x1F3A3D, 0x31544C, 0x6B6B45, 0xB58A3E, 0xF0B541, 0xFFE08A).map {
        floatArrayOf((it shr 16 and 0xFF) / 1f, (it shr 8 and 0xFF) / 1f, (it and 0xFF) / 1f)
    }
private const val FULL_SUN = 10.0

fun soilColour(hours: Double): Int {
    val at = (hours / FULL_SUN).coerceIn(0.0, 1.0) * (SOIL.size - 1)
    val low = at.toInt().coerceAtMost(SOIL.size - 2)
    val part = (at - low).toFloat()
    return rgb(FloatArray(3) { SOIL[low][it] + (SOIL[low + 1][it] - SOIL[low][it]) * part })
}

private fun rgb(c: FloatArray) =
    (0xFF shl 24) or (c[0].toInt() shl 16) or (c[1].toInt() shl 8) or c[2].toInt()

private fun darker(colour: Int) =
    rgb(
        floatArrayOf(
            (colour shr 16 and 0xFF) * 0.5f,
            (colour shr 8 and 0xFF) * 0.55f,
            (colour and 0xFF) * 0.65f,
        )
    )

/**
 * The plot from above. Its colour is the light each spot gets in the day; the darker patches are the
 * shadows at this very moment, worked out by the same code that keeps the score.
 */
fun paintGround(garden: Garden, map: SunMap, sun: Vec): Bitmap {
    val pixels =
        IntArray(PIXELS * PIXELS) { i ->
            val column = i % PIXELS
            val row = i / PIXELS
            val hours = map.hours[row * map.size / PIXELS * map.size + column * map.size / PIXELS]
            val colour = soilColour(hours)
            if (garden.isLit(pointAt(column, row, PIXELS), sun)) colour else darker(colour)
        }
    return Bitmap.createBitmap(pixels, PIXELS, PIXELS, Bitmap.Config.ARGB_8888)
}
