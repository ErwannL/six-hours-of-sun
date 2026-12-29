package sixhours

import java.io.File
import javax.imageio.ImageIO
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The pictures of the first look: the turf of the table, and the shade on the walls of the houses. */
class TurfTest {
    private fun picture(name: String) = ImageIO.read(File("../app/src/main/assets/models/$name"))

    @Test
    fun `no part of the turf is so dark that it would be taken for a shadow`() {
        val turf = picture("turf.png")
        assertEquals(TABLE_DOTS, turf.width)
        // Squares of 1.25 metres.
        val side = TABLE_DOTS / 8
        fun light(x: Int, y: Int) = turf.getRGB(x, y).let { (it shr 16 and 0xFF) + 2 * (it shr 8 and 0xFF) + (it and 0xFF) } / 4.0
        val squares = List(64) { i -> (0 until side * side).sumOf { light(i % 8 * side + it % side, i / 8 * side + it / side) } / (side * side) }
        val all = squares.average()
        println("squares of turf: ${squares.min() / all} to ${squares.max() / all}")
        assertTrue(squares.all { abs(it / all - 1) < 0.04 })
    }

    @Test
    fun `the shade of every house dims its walls and never hides them`() {
        for (style in Style.entries) {
            val shade = picture("house_${style.name.lowercase()}_shade.png")
            assertTrue(shade.colorModel.hasAlpha() && shade.width == 512 && shade.height == 512, style.name)
            val most = (0 until 512 * 512).maxOf { shade.getRGB(it % 512, it / 512) ushr 24 }
            assertTrue(most in 60..150, "$style: $most")
        }
    }
}
