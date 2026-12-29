package com.erwannl.sixhours

import java.io.File
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.sqrt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import sixhours.BEFORE_HIS_WALL
import sixhours.EYE_HEIGHT
import sixhours.FOOT_OF_WALL
import sixhours.HIS_LAMP
import sixhours.HIS_THINGS_STAND
import sixhours.HIS_WALL
import sixhours.LEVELS
import sixhours.NOBODYS_HOUR
import sixhours.OnHisWall
import sixhours.Sun
import sixhours.Vec
import sixhours.hiddenOnHisWall
import sixhours.onHisWall

/** The shadow of the model that is in the game, under the sun of the game, against the two who should be on the wall. */
class ShadowGardenTest {
    private val sun = Sun(HIS_WALL.latitude, HIS_WALL.dayOfYear)
    private val heap = ModelFile(HIS_THINGS).let { file -> file.parts.flatMap { file.triangles(it.name) } }.map { (x, y, z) -> FOOT_OF_WALL + Vec(x.toDouble(), y.toDouble(), z.toDouble()) }

    /** Fifty dots to the metre, over the 2.5 m of the wall and up to 2.1 m. */
    private fun wanted(who: OnHisWall) = File("src/test/resources/${if (who == OnHisWall.HE) "he_waters" else "she_sits"}.txt").readLines().map { row -> row.map { it == '#' } }

    private fun shadow(hour: Double) = sun.direction(hour).let { way -> covered { onHisWall(it, way) } }

    /** The dots on the wall that some of the heap is before, [seen] the way that tells where each point of it comes to lie. */
    private fun covered(seen: (Vec) -> Pair<Double, Double>): List<BooleanArray> {
        val wall = List(ROWS) { BooleanArray(COLUMNS) }
        val flat = heap.map { p -> seen(p).let { (x, y) -> (x + WIDE / 2) * DOTS - 0.5 to (HIGH - y) * DOTS - 0.5 } }
        for ((a, b, c) in flat.chunked(3)) {
            fun side(p: Pair<Double, Double>, q: Pair<Double, Double>, x: Int, y: Int) = (q.first - p.first) * (y - p.second) - (q.second - p.second) * (x - p.first)
            val three = listOf(a, b, c)
            for (y in ceil(three.minOf { it.second }).toInt().coerceAtLeast(0)..floor(three.maxOf { it.second }).toInt().coerceAtMost(ROWS - 1))
                for (x in ceil(three.minOf { it.first }).toInt().coerceAtLeast(0)..floor(three.maxOf { it.first }).toInt().coerceAtMost(COLUMNS - 1)) {
                    val sides = listOf(side(a, b, x, y), side(b, c, x, y), side(c, a, x, y))
                    if (sides.all { it >= 0 } || sides.all { it <= 0 }) wall[y][x] = true
                }
        }
        return wall
    }

    /** What both have, as a part of what either has. */
    private fun alike(hour: Double, who: OnHisWall): Double {
        val is_ = shadow(hour).flatMap { it.asList() }
        val should = wanted(who).flatten()
        assertEquals(should.size, is_.size)
        return is_.zip(should).count { (a, b) -> a && b }.toDouble() / is_.zip(should).count { (a, b) -> a || b }
    }

    @Test
    fun `at their hour the shadow is a man and a woman, and at others it is neither`() {
        for (who in OnHisWall.entries) {
            val there = alike(who.hour, who)
            println("$who: $there, and " + listOf(-1.5, -0.75, -1 / 3.0, 1 / 3.0, 0.75, 1.5).joinToString { "%+.2f h %.2f".format(it, alike(who.hour + it, who)) })
            assertTrue(there >= 0.85, "$who: $there")
            for (off in listOf(-1.5, -0.75, 0.75, 1.5)) assertTrue(alike(who.hour + off, who) < 0.25, "$who $off")
            for (off in listOf(-1 / 3.0, 1 / 3.0)) assertTrue(alike(who.hour + off, who) < 0.4, "$who $off")
            alike(NOBODYS_HOUR, who).let { assertTrue(it < 0.25, "$who at noon: $it") }
        }
    }

    @Test
    fun `there are no holes in the two of them`() {
        for (who in OnHisWall.entries) {
            val should = wanted(who)
            val is_ = shadow(who.hour)
            // Three dots from the edge, which may be a little off: what is thin does not count.
            val within = should.indices.flatMap { y -> should[0].indices.map { it to y } }.filter { (x, y) -> (-3..3).all { i -> (-3..3).all { j -> should.getOrNull(y + i)?.getOrNull(x + j) != false } } }
            assertTrue(within.size > 250, "${within.size}")
            assertEquals(emptyList(), within.filter { (x, y) -> !is_[y][x] }, "$who")
        }
    }

    @Test
    fun `nothing stands between the player and the two of them`() {
        for (high in listOf(1.2, EYE_HEIGHT)) for (step in listOf(-0.15, 0.0, 0.15)) {
            val eyes = Vec(BEFORE_HIS_WALL.x + step, high, BEFORE_HIS_WALL.z)
            val hidden = covered { hiddenOnHisWall(it, eyes) }
            for (who in OnHisWall.entries) {
                val should = wanted(who)
                // Ten centimetres around them are free too.
                val near = should.indices.flatMap { y -> should[0].indices.map { it to y } }.filter { (x, y) -> hidden[y][x] && (-5..5).any { should[y].getOrElse(x + it) { false } } }
                assertEquals(emptyList(), near, "$who from $eyes")
            }
        }
    }

    @Test
    fun `nobody can walk into what is as high as they are`() {
        val high = heap.filter { it.y > 0.7 }
        for (p in high) assertTrue(HIS_THINGS_STAND.any { p.x in it.west..it.east && p.z in it.north..it.south }, "$p")
    }

    @Test
    fun `all that throws a shadow on the wall is in the beam of the light, at every hour`() {
        // The beam goes through the eyes of the player: see SkyDome.
        val eyes = Vec(BEFORE_HIS_WALL.x, EYE_HEIGHT, BEFORE_HIS_WALL.z)
        val corners = heap + listOf(-1.25, 1.25).flatMap { x -> listOf(0.0, 3.0).map { FOOT_OF_WALL + Vec(x, it, 0.0) } }
        var hour = sun.sunrise
        while (hour < sun.sunset) {
            val way = sun.direction(hour)
            val far = corners.maxOf { p -> (p - eyes).let { sqrt((it dot it) - (it dot way) * (it dot way)) } }
            assertTrue(far < HIS_LAMP / 2, "$far at $hour")
            hour += 0.25
        }
    }

    @Test
    fun `nothing of the house but what climbs up it is before the wall`() {
        // The part that this scene leaves out is all that may be there: see InsideScene.
        val house = ModelFile("house_toulon")
        for (part in house.parts.map { it.name }.toSet() - "vine")
            for ((x, y, z) in house.corners(part)) if (y in 0.05f..2.1f && abs(z) < 1.2f) assertTrue(abs(x) < 3.03f, "$part at $x $y $z")
        assertTrue(house.corners("vine").any { (x, y, z) -> y < 2.1f && abs(z) < 1.2f && abs(x) > 3.03f })
    }

    @Test
    fun `it is a game of its own, and costs no more than another garden`() {
        val game = hisThings()
        assertTrue(game.own)
        assertEquals(NOBODYS_HOUR, game.hour)
        assertEquals(BEFORE_HIS_WALL, game.ownSpot)
        assertEquals(HIS_WALL.dayOfYear, game.season.dayOfYear)
        assertEquals("house_toulon", game.level.place.house)
        assertTrue(LEVELS.indices.all { game.best(it) == null })
        // Less than the bed, the trees and the bench that are not here.
        assertTrue(ModelFile(HIS_THINGS).triangles < 8_500)
        assertEquals(2, ModelFile(HIS_THINGS).parts.size)
    }

    @Test
    fun `who was found stays found, and is not in the way of the garden on the table`() {
        val game = Game().apply { resume(null) }
        game.shadowFound(OnHisWall.HE)
        val again = Game().apply {
            resume(game.saved())
            resumeProgress(game.progress())
        }
        assertEquals(setOf(OnHisWall.HE), again.shadowsFound)
        assertEquals(0, again.levelIndex)
    }

    private companion object {
        const val WIDE = 2.5
        const val HIGH = 2.1
        const val DOTS = 50
        const val COLUMNS = 125
        const val ROWS = 105
    }
}
