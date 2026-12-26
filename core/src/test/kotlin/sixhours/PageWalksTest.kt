package sixhours

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PageWalksTest {
    private val page = Vec(0.3, 1.3, -0.9)
    private fun head(x: Double, z: Double, turn: Double = 0.0) = Head(Vec(x, 1.6, z), turn)

    @Test
    fun `it stays as long as it can be read, and while the player walks`() {
        val walks = PageWalks(page)
        repeat(300) { assertFalse(walks.tick(head(0.5, 0.2, 170.0), 0.02) { true }) }
        repeat(100) { assertFalse(walks.tick(head(0.0, 1.0 + it * 0.04), 0.02) { true }) }
        assertEquals(page, walks.at)
    }

    @Test
    fun `it comes to somebody who stands somewhere else, as it was on arrival`() {
        val walks = PageWalks(page)
        repeat(300) { walks.tick(head(3.0, 2.0, 90.0), 0.02) { true } }
        assertEquals(Vec(3.0, 0.0, 2.0), walks.feet)
        // Whoever has turned to the left looks towards -x.
        assertEquals(3.0 - 0.9, walks.at.x, 1e-9)
        assertEquals(2.0 - 0.3, walks.at.z, 1e-9)
        assertFalse(walks.tick(head(3.0, 2.0, 90.0), 0.02) { true })
        walks.putBack()
        assertEquals(page, walks.at)
    }

    @Test
    fun `it goes to the side when there is a wall ahead`() {
        val walks = PageWalks(page)
        val wall = { at: Vec -> at.z > 2.6 }
        repeat(300) { walks.tick(head(0.0, 3.0), 0.02, wall) }
        assertTrue(wall(walks.at))
        assertEquals(hypot(page.x, page.z), hypot(walks.at.x, walks.at.z - 3.0), 1e-9)
        assertTrue(abs(walks.turn) in 25.0..180.0)
        // The same for somebody who takes a new place all at once.
        PageWalks(page).run {
            putBack { it.x > 0.5 }
            assertTrue(at.x > 0.5 && turn in -75.0..-25.0, "$turn")
        }
        // No room anywhere: it stays where it is.
        assertFalse(PageWalks(page).run { (1..100).any { tick(head(0.0, 3.0), 0.02) { false } } })
    }
}
