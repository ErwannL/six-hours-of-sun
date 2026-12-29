package com.erwannl.sixhours

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import sixhours.APRIL
import sixhours.CONTROL_AWAY
import sixhours.CONTROL_LARGER
import sixhours.Crop
import sixhours.DECEMBER
import sixhours.DOTS_PER_METRE
import sixhours.JUNE
import sixhours.LEVELS
import sixhours.SEPTEMBER
import sixhours.Spot
import sixhours.Vec
import sixhours.invitation
import sixhours.wayToSun

class StripTest {
    /** How many lines these words take where so many letters fit on one. */
    private fun lines(words: String, letters: Int = 17) =
        words.split('\n').sumOf { part ->
            var lines = 1
            var room = letters
            for (word in part.split(' ')) {
                if (word.length > room) {
                    lines++
                    room = letters
                }
                assertTrue(word.length <= letters, word)
                room -= word.length + 1
            }
            lines
        }

    private fun known(pulled: Boolean = false, moved: Boolean = false, asked: Boolean = false) = { Known.pulled = pulled; Known.moved = moved; Known.asked = asked }

    @Test
    fun `it says one thing at a time, and all of it fits on two short lines`() {
        val ways = listOf(-1.0, 0.0, 1.0).flatMap { x -> listOf(-1.0, 0.0, 1.0).flatMap { z -> listOf(-0.5, 0.5).map { Spot(0.0, 0.0, 0.0, -1.0).wayToSun(Vec(x, it, z).unit()) } } }
        for (level in LEVELS) for (way in ways) for (other in level.seasons.map { it.label } + null) for (solved in listOf(true, false))
            for (set in listOf(known(), known(pulled = true), known(true, true), known(true, true, true))) {
                set()
                val words = stripWords(solved, other, level.garden.things, way)
                assertTrue(lines(words) <= 2, words)
            }
        for (level in LEVELS) for (hour in listOf(9.0, 14.0, 16.0)) for (uncounted in listOf(true, false))
            ruleOnStrip(level.nap, hour, uncounted)?.let { assertTrue(lines(it) <= 2, it) }
        assertTrue(lines(ruleOnStrip(null, 9.0, uncounted = true, lost = true)!!) <= 2)
        assertTrue(lines(stripWords(false, null, LEVELS[0].garden.things, null, hinted = true)) <= 2)
        val things = LEVELS[0].garden.things
        known()()
        assertEquals("Pull anywhere to move the sun", stripWords(false, null, things, null))
        known(pulled = true)()
        assertEquals("Take ", stripWords(false, null, things, null).take(5))
        known(true, true)()
        assertEquals("Tap a bed to see its light", stripWords(false, null, things, null))
        known(true, true, true)()
        assertEquals("The sun is before you", stripWords(false, null, things, null))
        known()()
        assertEquals("Pull anywhere to move the sun", stripWords(false, null, emptyList(), null))
        for (words in listOf(HAND_STEALS, LOOK_DOWN)) assertTrue(lines(words) <= 2, words)
        assertEquals("All happy! Odile has written", stripWords(true, null, things, null))
        // A day that a moved bed has spoilt is told to everybody, also before the first pull at the sun.
        val lost = ruleOnStrip(null, 9.0, uncounted = true, lost = true)
        assertEquals(lost, stripWords(false, null, things, null, rule = lost, lost = true))
    }

    @Test
    fun `the dates fit on the strip, which never grows`() {
        // Its paper is 332 high, with a margin of 12.
        assertEquals(listOf(308, 308), listOf(ONE_DATE.all, TWO_DATES.all))
        // Fingers and rays need 2.5 degrees, and the letters of a label capitals of 0.6: what is read there is 0.85 m away.
        fun degrees(dots: Double) = Math.toDegrees(dots / DOTS_PER_METRE * CONTROL_LARGER / CONTROL_AWAY)
        for (high in listOf(ONE_DATE, TWO_DATES)) assertTrue(listOf(high.dates, high.hour, high.seat, high.back).filter { it > 0 }.all { degrees(it.toDouble()) >= 2.5 })
        assertTrue(degrees(20 * CAPITALS) >= 0.6)
        // A line of so many dots takes 1.26 times that, and the drawings of the dates are 20 high.
        fun line(size: Int) = size * 1.26
        assertTrue(line(22) + 20 <= TWO_DATES.dates)
        assertTrue(line(26) + line(20) <= TWO_DATES.hour && line(32) + line(22) <= ONE_DATE.hour)
        assertTrue(line(21) * 2 <= TWO_DATES.seat && line(20) * 2 <= TWO_DATES.words)
        assertEquals(listOf("1 April", "21 June", "21 Sep", "21 Dec"), listOf(APRIL, JUNE, SEPTEMBER, DECEMBER).map(::shortDate))
        assertEquals(3, LEVELS.count { it.seasons.size == 2 })
        assertTrue(LEVELS.none { it.seasons.size > 2 })
    }

    @Test
    fun `the way into a bed is named in two lines`() {
        for (crop in Crop.entries) {
            assertEquals(2, inTwo(crop.invitation).lines().size)
            assertTrue(inTwo(crop.invitation).lines().all { it.length <= 16 }, crop.invitation)
        }
    }
}

/** The height of a capital, as a part of the size of its letters. */
private const val CAPITALS = 0.71
