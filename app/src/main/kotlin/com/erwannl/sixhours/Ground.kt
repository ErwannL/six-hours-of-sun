package com.erwannl.sixhours

import android.graphics.Bitmap
import sixhours.FULL_SUN
import sixhours.Garden
import sixhours.LAWN_DOTS
import sixhours.PLOT
import sixhours.Sun
import sixhours.SunMap
import sixhours.TABLE_DOTS
import sixhours.Tint
import sixhours.between
import sixhours.litGrass
import sixhours.lawnPicture

/** What the lawn looks like from no sun at all to [FULL_SUN] hours of it: dusk to light, also for eyes that see no colour. */
val SUN_SCALE = List(9) { i -> litGrass(Tint(0.42, 0.52, 0.24), FULL_SUN * i / 8).hex() }

private fun Tint.hex() = listOf(r, g, b).fold(0) { all, it -> (all shl 8) or (it * 255 + 0.5).toInt().coerceIn(0, 255) }

/** The mower's lanes on the table, a little clearer than at true size: they are only 4 cm wide there. */
private const val STRIPES = 0.06f

/** The foot of walls is painted in squares of so many dots. */
private const val SQUARE = 4

/** In how many steps the shade comes over the lawn while the garden rises: each is a picture, made while the lid is closed. */
private const val SHADES = 7

/** The lawn on the table from above, tinted by the light each spot gets in a day. The full-size garden has a [Sward]. */
class Lawn(turf: Bitmap) {
    private val fine =
        IntArray(TABLE_DOTS * TABLE_DOTS).also {
            Bitmap.createScaledBitmap(turf, TABLE_DOTS, TABLE_DOTS, true).getPixels(it, 0, TABLE_DOTS, 0, 0, TABLE_DOTS, TABLE_DOTS)
        }

    /** The same as coarse as the light that falls on it while something is in hand. */
    val grass = halved(fine, TABLE_DOTS)

    /** Runs again for every step of a shed that is dragged: then it is [coarse], a quarter of the work and of the picture. */
    fun paint(map: SunMap, garden: Garden, coarse: Boolean): Bitmap {
        val dots = if (coarse) LAWN_DOTS else TABLE_DOTS
        return picture(dots(map, garden, dots), dots)
    }

    /** The lawn on the day of [sun] with nothing on it, for as long as one garden makes room for the next. */
    fun paintBare(sun: Sun): Bitmap = picture(open(sun), TABLE_DOTS)

    private fun open(sun: Sun) = Garden(emptyList()).let { dots(SunMap(it, sun), it, TABLE_DOTS) }

    /** The same lawn on the day of [sun], from the first without anything that shades it to the last with all of it. */
    fun paintShade(map: SunMap, garden: Garden, sun: Sun): List<Bitmap> {
        val open = open(sun)
        val shaded = dots(map, garden, TABLE_DOTS)
        return List(SHADES) { picture(if (it == 0) open else if (it == SHADES - 1) shaded else between(open, shaded, it / (SHADES - 1f)), TABLE_DOTS) }
    }

    private fun dots(map: SunMap, garden: Garden, dots: Int) = lawnPicture(if (dots == LAWN_DOTS) grass else fine, map, garden.tableGround(dots / SQUARE))

    private fun picture(colours: IntArray, dots: Int) = Bitmap.createBitmap(colours, dots, dots, Bitmap.Config.ARGB_8888)
}

/** The lawn of the table without its grass, [squares] each way: mown in lanes, and dark where a wall or a trunk meets it. */
internal fun Garden.tableGround(squares: Int) =
    FloatArray(squares * squares) { i ->
        val x = ((i % squares + 0.5) / squares - 0.5) * PLOT
        val z = ((i / squares + 0.5) / squares - 0.5) * PLOT
        (1 + STRIPES * lane(x)) * (1 - nook(x, z).toFloat())
    }
