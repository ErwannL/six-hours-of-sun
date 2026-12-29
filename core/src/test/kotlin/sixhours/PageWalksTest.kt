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
        repeat(300) { walks.tick(head(0.0, 3.0), 0.02, free = wall) }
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

    @Test
    fun `it makes way for a bed that is put down behind it, and only then`() {
        val walks = PageWalks(page)
        val bed = { at: Vec -> at.x < 0 || at.z > -0.5 }
        walks.makeWay(head(0.0, 0.0), { true }, { true })
        assertFalse(walks.tick(head(0.0, 0.0), 0.02) { true })
        walks.makeWay(head(0.0, 0.0), { true }, bed)
        // The hidden bed is worse than nothing: there is a free place on the other side.
        repeat(300) { walks.tick(head(0.0, 0.0), 0.02) { true } }
        assertTrue(bed(walks.at), "${walks.at}")
        assertEquals(hypot(page.x, page.z), hypot(walks.at.x, walks.at.z), 1e-9)
        // Never out of sight.
        assertTrue(abs(Math.toDegrees(head(0.0, 0.0).lookAt(walks.at).side)) < 35)
        // Without a better place it stays.
        val there = walks.at
        walks.makeWay(head(0.0, 0.0), { true }, { false })
        assertFalse(walks.tick(head(0.0, 0.0), 0.02) { true })
        assertEquals(there, walks.at)
    }

    /** Whether the page hides a bed from somebody who has just taken the place of one, or stood up. */
    @Test
    fun `from the seat in every bed it hides no other bed`() {
        for (level in LEVELS) for (season in level.seasons) {
            val sun = Sun(level.place.latitude, season.dayOfYear)
            val spot = level.arrival(level.garden, sun)
            for (bed in level.garden.beds) {
                val view = level.garden.placeOf(bed, sun)
                val eyes = Vec(0.0, EYE_HEIGHT, 0.0)
                val clear = { at: Vec -> !level.garden.pageHidesBed(view, EYES_IN_BED, at - eyes, but = bed.id) }
                val walks = PageWalks(controlAt(level.garden.controlLook(spot)))
                walks.putBack(clear = clear)
                assertTrue(clear(walks.at), "${level.title}, ${bed.id}")
                assertTrue(abs(walks.turn) <= 75, "${level.title}, ${bed.id}: turned by ${walks.turn}")
            }
        }
    }

    @Test
    fun `it hides a sign that is right behind it, also behind the player, and none beside it`() {
        val page = Vec(0.3, -0.3, -0.7)
        assertTrue(pageHidesSign(page, page * 3.0))
        assertTrue(pageHidesSign(Vec(0.02, -0.3, 0.8), Vec(-0.05, -1.0, 2.6)))
        assertFalse(pageHidesSign(page, Vec(-0.6, -0.9, -2.1)))
    }

    @Test
    fun `what hides a bed is told alike by both ways to reckon it`() {
        for (level in LEVELS) {
            val spot = level.arrival(level.garden, Sun(level.place.latitude, level.seasons[0].dayOfYear))
            for (side in -170..170 step 10) for (up in listOf(-40, -25, -10)) {
                val look = Math.toRadians(side.toDouble()) to Math.toRadians(up.toDouble())
                val page = controlAt(look) - Vec(0.0, EYE_HEIGHT, -HEAD_AHEAD)
                val hides = level.garden.pageHidesBed(spot, EYE_HEIGHT, page)
                if (level.garden.beds.any { spot.patchOf(it).overlaps(controlPatch(look)) } && abs(side) < 90) assertTrue(hides, "${level.title}: $side, $up")
            }
        }
    }
}
