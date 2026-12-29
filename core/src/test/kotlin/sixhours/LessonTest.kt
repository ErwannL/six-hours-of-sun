package sixhours

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LessonTest {
    private val level = LEVELS[0]
    private val sun = Sun(level.place.latitude, level.seasons[0].dayOfYear)
    private val bed = level.garden["tomato"]
    private val quiet = LessonLook(ready = true, sunMoved = false, bedMoved = false, happy = false, busy = false)

    /** Goes on for [seconds] with thirty frames a second, or until the part changes. Tells how long that took. */
    private fun Lesson.play(look: LessonLook, seconds: Double = 100.0): Double {
        val start = part
        var over = 0.0
        while (part == start && over < seconds) {
            tick(1 / 30.0, look)
            over += 1 / 30.0
        }
        return over
    }

    private fun lessonAt(part: LessonPart) =
        Lesson().apply {
            if (part == LessonPart.WAITS) return@apply
            play(quiet)
            if (part == LessonPart.SHOWS_SUN) return@apply
            play(quiet)
            if (part == LessonPart.SUN_IS_YOURS) return@apply
            play(quiet.copy(sunMoved = true))
            if (part == LessonPart.SHOWS_BED) return@apply
            play(quiet.copy(sunMoved = true))
        }.also { assertEquals(part, it.part) }

    @Test
    fun `it shows the sun, then the bed, and each time leaves the rest to the player`() {
        val lesson = Lesson()
        val seen = mutableListOf(lesson.part)
        var look = quiet
        while (lesson.part != LessonPart.OVER) {
            // The player does what was shown, and nothing before.
            if (lesson.part == LessonPart.SUN_IS_YOURS) look = look.copy(sunMoved = true)
            if (lesson.part == LessonPart.BED_IS_YOURS) look = look.copy(bedMoved = true, happy = true)
            lesson.play(look)
            seen += lesson.part
        }
        assertEquals(LessonPart.entries.toList(), seen.toList())
    }

    @Test
    fun `only a player who has never held anything is taken for lost, and has time to read how`() {
        val lesson = lessonAt(LessonPart.SUN_IS_YOURS)
        lesson.play(quiet, LOST - 0.5)
        assertFalse(lesson.lost)
        lesson.play(quiet, 1.0)
        assertTrue(lesson.lost)
        assertTrue(PATIENCE - LOST >= 10)
        // They take it, and let it go again too soon.
        lesson.tick(1 / 30.0, quiet.copy(busy = true))
        lesson.play(quiet, LOST + 1)
        assertEquals(LessonPart.SUN_IS_YOURS, lesson.part)
        assertFalse(lesson.lost)
    }

    @Test
    fun `whoever acts early has the turn at once`() {
        for ((part, turn) in listOf(
            LessonPart.WAITS to LessonPart.SUN_IS_YOURS,
            LessonPart.SHOWS_SUN to LessonPart.SUN_IS_YOURS,
            LessonPart.SHOWS_BED to LessonPart.BED_IS_YOURS,
        )) {
            val lesson = lessonAt(part)
            lesson.touched()
            assertEquals(turn, lesson.part)
            assertFalse(lesson.shows)
        }
    }

    @Test
    fun `whoever takes the bed first is not shown how`() {
        val lesson = lessonAt(LessonPart.SUN_IS_YOURS)
        lesson.tick(0.03, quiet.copy(bedMoved = true, busy = true))
        assertEquals(LessonPart.BED_IS_YOURS, lesson.part)
        lesson.tick(0.03, quiet.copy(bedMoved = true, happy = true, busy = true))
        assertEquals(LessonPart.BED_IS_YOURS, lesson.part, "not while the bed is in hand")
        lesson.tick(0.03, quiet.copy(bedMoved = true, happy = true))
        assertEquals(LessonPart.OVER, lesson.part)
    }

    @Test
    fun `the hand never comes while the player holds the sun`() {
        val lesson = lessonAt(LessonPart.SUN_IS_YOURS)
        lesson.play(quiet.copy(sunMoved = true, busy = true), 60.0)
        assertEquals(LessonPart.SUN_IS_YOURS, lesson.part)
        assertEquals(1.2, lesson.play(quiet.copy(sunMoved = true)), 0.1)
        assertEquals(LessonPart.SHOWS_BED, lesson.part)
    }

    @Test
    fun `the page comes after a while without a hand, and always in the end`() {
        for (part in listOf(LessonPart.SUN_IS_YOURS, LessonPart.BED_IS_YOURS)) {
            val lesson = lessonAt(part)
            lesson.play(quiet.copy(sunMoved = part == LessonPart.BED_IS_YOURS), PATIENCE - 1)
            assertEquals(part, lesson.part)
            lesson.touched()
            assertEquals(PATIENCE, lesson.play(quiet), 0.1)
            assertEquals(LessonPart.OVER, lesson.part)
        }
        // The garden does not come at all.
        val lesson = Lesson()
        assertTrue(lesson.play(quiet.copy(ready = false)) < 50)
        assertEquals(LessonPart.OVER, lesson.part)
        // Nothing brings it back.
        lesson.touched()
        lesson.tick(1.0, quiet)
        assertEquals(LessonPart.OVER, lesson.part)
    }

    @Test
    fun `whoever moved the sun last time is only shown the bed`() {
        val lesson = Lesson()
        lesson.play(quiet.copy(sunMoved = true))
        assertEquals(LessonPart.SHOWS_BED, lesson.part)
    }

    @Test
    fun `the hand comes empty, brings back what it took, and goes empty`() {
        val moments = (0..1000).map { ghostAt(GHOST_TAKES * it / 1000) }
        assertEquals(Ghost(0.0, false, 0.0), moments.first())
        assertEquals(0.0, moments.last().there, 1e-9)
        assertEquals(0.0, moments.last().way, 1e-9)
        for (ghost in moments) {
            // Whatever is moved is held, and only by a hand that can be seen.
            if (ghost.way > 0) assertTrue(ghost.holds)
            if (ghost.holds) assertEquals(1.0, ghost.there, 1e-9)
        }
        assertTrue(moments.zipWithNext().all { (a, b) -> abs(a.way - b.way) < 0.01 })
        // Time enough to see what has changed.
        assertTrue(moments.count { it.way == 1.0 } * GHOST_TAKES / 1000 > 1.4)
        assertEquals(1, moments.zipWithNext().count { (a, b) -> !a.holds && b.holds })
    }

    @Test
    fun `nobody waits long for their turn`() {
        val lesson = Lesson()
        // From the garden that stands to the sun, and from the sun to the bed.
        assertTrue(lesson.play(quiet) + lesson.play(quiet) < 10)
        assertTrue(lesson.play(quiet.copy(sunMoved = true)) + lesson.play(quiet.copy(sunMoved = true)) < 10)
        assertEquals(LessonPart.BED_IS_YOURS, lesson.part)
    }

    @Test
    fun `what it shows is true`() {
        fun lit(garden: Garden, hour: Double) = garden["tomato"].bedPoints().count { garden.isLit(it, sun.direction(hour)) }
        // The shadow leaves the bed when the sun is pulled, and is back at the end.
        assertEquals(0, lit(level.garden, 10.0))
        assertEquals(BED_POINTS, lit(level.garden, GHOST_SUN.hour))
        // At nine the bed stands in the shade, and where the hand carries it in the sun.
        assertEquals(0, lit(level.garden, GHOST_MORNING.hour))
        val there = level.garden.move(bed.id, INTO_THE_LIGHT.x, INTO_THE_LIGHT.z)
        assertEquals(BED_POINTS, lit(there, GHOST_MORNING.hour))
        assertTrue(level.solvedBy(there))
    }
}
