package com.erwannl.sixhours

import android.graphics.Bitmap
import sixhours.FULL_SUN
import sixhours.LAWN_DOTS
import sixhours.SunMap
import sixhours.Tint
import sixhours.litGrass
import sixhours.lawnPicture
import sixhours.middleOf

private const val PIXELS = LAWN_DOTS

/** What the lawn looks like from no sun at all to [FULL_SUN] hours of it: dusk to light, also for eyes that see no colour. */
val SUN_SCALE = List(9) { i -> litGrass(Tint(0.42, 0.52, 0.24), FULL_SUN * i / 8).hex() }

private fun Tint.hex() = listOf(r, g, b).fold(0) { all, it -> (all shl 8) or (it * 255 + 0.5).toInt().coerceIn(0, 255) }

/** The lawn on the table from above, tinted by the light each spot gets in a day. The full-size garden has a [Sward]. */
class Lawn(turf: Bitmap) {
    val grass =
        IntArray(PIXELS * PIXELS).also {
            Bitmap.createScaledBitmap(turf, PIXELS, PIXELS, true).getPixels(it, 0, PIXELS, 0, 0, PIXELS, PIXELS)
        }
    private val middle = middleOf(grass)

    /** Runs again for every step of a shed that is dragged. */
    fun paint(map: SunMap): Bitmap = Bitmap.createBitmap(lawnPicture(grass, middle, map), PIXELS, PIXELS, Bitmap.Config.ARGB_8888)
}
