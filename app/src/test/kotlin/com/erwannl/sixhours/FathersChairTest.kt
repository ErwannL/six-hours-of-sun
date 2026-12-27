package com.erwannl.sixhours

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import sixhours.CHAIR_ASKS
import sixhours.CHAIR_GARDEN
import sixhours.CHAIR_HOUR
import sixhours.CHAIR_THANKS
import sixhours.EYES_IN_CHAIR
import sixhours.LEVELS
import sixhours.Seen
import sixhours.Sun
import sixhours.Vec
import sixhours.FromChair
import sixhours.solvedOnce

class FathersChairTest {
    private val index = LEVELS.indexOfFirst { it.title == CHAIR_GARDEN }

    @Test
    fun `it never stands in the way of the next garden, and is kept once it has its shade`() {
        val game = Game()
        game.open(index, LEVELS[index].solvedOnce())
        assertTrue(game.solved)
        assertEquals(CHAIR_ASKS, chairNote(game))
        val moves = game.moves
        game.chairStands(2.0 to -1.0)
        assertEquals(CHAIR_THANKS, chairNote(game))
        // It is no move, and no thing of the garden.
        assertTrue(game.solved && game.moves == moves && !game.canUndo)
        val again = Game()
        again.resume(game.saved())
        again.resumeProgress(game.progress())
        assertEquals(2.0 to -1.0, again.chairPlace)
        again.open(index + 1)
        assertNull(chairNote(again))
        assertEquals(2.0 to -1.0, again.chairPlace)
    }

    @Test
    fun `the strip says one thing at a time, in two short lines`() {
        val all =
            listOf(true, false).flatMap { held -> listOf(true, false).flatMap { done -> listOf(true, false).flatMap { moved -> listOf(true, false).flatMap { lost ->
                (0..3).flatMap { tries -> listOf(null, "tree", "shed", "fence", "pergola").map { chairWords(held, done, moved, tries, it, lost) } }
            } } } }.toSet()
        for (words in all) {
            // At most two lines of 17 letters.
            val first = words.split(' ').runningReduce { line, word -> "$line $word" }.last { it.length <= 17 }
            assertTrue(words.length - first.length - 1 <= 17, words)
        }
        assertEquals("At four the sun is in his eyes", chairWords(false, false, false, 0, null, false))
        assertEquals("Sit down and look for the sun", chairWords(false, false, true, 0, null, true))
        assertEquals("Carry his chair out of the sun", chairWords(false, false, false, 1, null, false))
        assertEquals("Try right behind the shed", chairWords(false, false, false, 2, "shed", false))
        assertEquals("He says it is not", FromChair(Seen.CLEAR).more(four = true))
        assertNull(FromChair(Seen.HIDDEN, "shed").more(four = true))
    }

    @Test
    fun `his hat is a part of its own, which can be hidden`() {
        assertEquals(setOf("chair", "hat"), ModelFile("chair").parts.map { it.name }.toSet())
        assertTrue(ModelFile("chair").triangles <= 1000)
    }

    /** What the rules do not know of: hills, hedges and trees far out. At four none of them is before the sun. */
    @Test
    fun `nothing in the land around hides the sun from the chair at four`() {
        val level = LEVELS[index]
        val way = Sun(level.place.latitude, level.seasons[0].dayOfYear).direction(CHAIR_HOUR)
        val ways = listOf(Vec(0.0, 0.0, 0.0), Vec(0.0, 0.03, 0.0), Vec(0.0, -0.03, 0.0), Vec(0.01, 0.0, 0.03), Vec(-0.01, 0.0, -0.03)).map { (way + it).unit() }
        for (name in listOf(MEADOW, level.place.country, level.place.border)) {
            val file = ModelFile(name)
            for (part in file.parts.map { it.name }.distinct()) {
                val corners = file.triangles(part).map { (x, y, z) -> Vec(x.toDouble(), y.toDouble(), z.toDouble()) }
                for ((a, b, c) in corners.chunked(3)) for (x in -4..4 step 2) for (z in -4..4 step 2) for (ray in ways)
                    assertTrue(!hits(Vec(x.toDouble(), EYES_IN_CHAIR, z.toDouble()), ray, a, b, c), "$name, $part")
            }
        }
    }

    private fun hits(from: Vec, ray: Vec, a: Vec, b: Vec, c: Vec): Boolean {
        fun cross(p: Vec, q: Vec) = Vec(p.y * q.z - p.z * q.y, p.z * q.x - p.x * q.z, p.x * q.y - p.y * q.x)
        val ab = b - a
        val ac = c - a
        val p = cross(ray, ac)
        val det = ab dot p
        if (abs(det) < 1e-12) return false
        val s = from - a
        val u = (s dot p) / det
        if (u < 0 || u > 1) return false
        val q = cross(s, ab)
        val v = (ray dot q) / det
        return v >= 0 && u + v <= 1 && (ac dot q) / det > 0.01
    }
}
