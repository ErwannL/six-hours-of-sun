package sixhours

import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.pow
import kotlin.test.Test
import kotlin.test.assertTrue

/** Paints what the headset adds up on the lawn, with the code of the game, into core/build/look. */
class LightLookTest {
    private val folder = File("build/look").also { it.mkdirs() }
    private val dots = 256
    private val turf =
        ImageIO.read(File("../app/src/main/assets/models/turf.png")).let { from ->
            BufferedImage(dots, dots, BufferedImage.TYPE_INT_RGB).also { it.createGraphics().drawImage(from.getScaledInstance(dots, dots, java.awt.Image.SCALE_AREA_AVERAGING), 0, 0, null) }
        }.getRGB(0, 0, dots, dots, null, 0, dots)

    private fun save(name: String, pixels: IntArray, side: Int) =
        ImageIO.write(BufferedImage(side, side, BufferedImage.TYPE_INT_RGB).also { it.setRGB(0, 0, side, side, pixels, 0, side) }, "png", File(folder, "$name.png"))

    private fun light(colour: Int, c: Int) = ((colour shr (16 - 8 * c) and 0xFF) / 255.0).pow(2.2)

    @Test
    fun `more sun is lighter grass everywhere, in every garden`() {
        for ((n, level) in LEVELS.withIndex()) for ((s, season) in level.seasons.withIndex()) {
            val map = SunMap(level.garden, Sun(level.place.latitude, season.dayOfYear))
            val lawn = lawnPicture(turf, middleOf(turf), map)
            val bed = level.garden.beds.firstOrNull { it.movable }
            val plain = poolPicture(map, turf)
            val pool = poolPicture(map, turf, bed?.let { level.garden.happyPlaces(it, map) })
            fun lit(pool: IntArray, dim: Tint = DUSK) = IntArray(dots * dots) { i ->
                val added = pool[i]
                (0..2).fold(0xFF) { all, c ->
                    val dusk = dim[c].pow(2.2)
                    (all shl 8) or ((light(lawn[i], c) * dusk + light(added, c)).coerceAtMost(1.0).pow(1 / 2.2) * 255).toInt()
                }
            }
            save("lawn-$n-$s", lawn, dots)
            save("pool-$n-$s", pool, dots)
            save("lit-$n-$s", lit(pool), dots)
            // At true size, where the shade of the house takes two thirds of the light of the grass itself.
            val large = lit(poolPicture(map, turf, glimmer = GLIMMER), DUSK_LARGE)
            save("large-$n-$s", large, dots)
            // Every two hours of the day apart, the lawn on the whole is clearly lighter. The rim is left out.
            for ((sum, least) in listOf(lit(plain) to 1.12, large to 1.08)) {
            fun level(hours: Double): Double? {
                val there = sum.indices.filter { i ->
                    val (x, y) = i % dots to i / dots
                    x in 8 until dots - 8 && y in 8 until dots - 8 && map.between((x + 0.5) / dots, (y + 0.5) / dots) in hours - 0.4..hours + 0.4
                }
                if (there.size < 150) return null
                return there.sumOf { 0.2126 * light(sum[it], 0) + 0.7152 * light(sum[it], 1) + 0.0722 * light(sum[it], 2) } / there.size
            }
            val steps = (0..FULL_SUN.toInt() step 2).mapNotNull { level(it.toDouble()) }
            println("${level.title}: " + steps.joinToString { "%.3f".format(it) })
            assertTrue(steps.zipWithNext().all { (a, b) -> b > a * least }, "${level.title}: $steps")
            }
        }
    }
}
