package sixhours

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class HisShadowTest {
    private val sun = Sun(HIS_WALL.latitude, HIS_WALL.dayOfYear)
    private val house = HIS_WALL.garden["house"]

    @Test
    fun `the garden can be kept and opened like the player's own`() {
        assertEquals(HIS_WALL.garden["house"].copy(movable = true), OwnGarden.restore(HIS_WALL.save())!!.garden["house"])
        assertEquals("25 November", HIS_WALL.level.seasons.single().label)
    }

    @Test
    fun `both hours are in the day, and their sun lies on the whole wall`() {
        for (who in OnHisWall.entries) {
            assertTrue(sun.direction(who.hour).y > 0.2, "$who")
            for (x in listOf(-1.24, 0.0, 1.24)) for (y in listOf(0.05, 2.5)) {
                val at = FOOT_OF_WALL + Vec(x, y, 0.01)
                assertTrue(!house.shades(at, sun.direction(who.hour)), "$who at $at")
            }
        }
        assertEquals(FOOT_OF_WALL.z, house.z + house.halfZ, 1e-9)
        // Nothing is given away on arrival.
        assertTrue(OnHisWall.entries.all { abs(it.hour - NOBODYS_HOUR) > 3 })
    }

    @Test
    fun `a shadow falls away from the sun, and down`() {
        val (x, y) = onHisWall(FOOT_OF_WALL + Vec(0.0, 1.0, 1.0), sun.direction(OnHisWall.HE.hour))
        assertEquals(-1.02, x, 0.02)
        assertEquals(0.71, y, 0.02)
        // What stands far enough before the wall for one of the two misses it for the other.
        val (a, _) = onHisWall(FOOT_OF_WALL + Vec(0.6, 1.0, 1.5), sun.direction(OnHisWall.HE.hour))
        val (b, _) = onHisWall(FOOT_OF_WALL + Vec(0.6, 1.0, 1.5), sun.direction(OnHisWall.SHE.hour))
        assertTrue(abs(a) < house.halfX && b > house.halfX)
    }

    @Test
    fun `his things stand to both sides of the way, and nobody walks through them`() {
        val solids = HIS_WALL.garden.solids() + HIS_THINGS_STAND.map { it.solid }
        val here = Vec(BEFORE_HIS_WALL.x, 0.0, BEFORE_HIS_WALL.z)
        assertTrue(solids.none { it.out(here.x, here.z) != null })
        // Whoever comes before the things is stopped before they have them in their face, from wherever they come.
        for (block in HIS_THINGS_STAND) for (goal in listOf(block.west, (block.west + block.east) / 2, block.east)) {
            val walk = Walk()
            walk.follow(here, solids, 0.0)
            val end = (1..80).map { walk.follow(here + (Vec(goal, 0.0, block.north) - here) * (it / 80.0), solids, 0.0) }
            for (at in end) assertTrue(at.x !in block.west - 0.3..block.east + 0.3 || at.z !in block.north - 0.3..block.south + 0.3, "$at in $block")
        }
        // Between them one can go up to the wall.
        val walk = Walk()
        walk.follow(here, solids, 0.0)
        val end = (1..80).map { walk.follow(Vec(0.0, 0.0, here.z - it * 0.045), solids, 0.0) }.last()
        assertTrue(end.z < FOOT_OF_WALL.z + 0.5, "$end")
    }

    @Test
    fun `from where the player arrives none of it stands before the middle of the wall`() {
        for (high in listOf(1.2, 1.6)) for (step in listOf(-0.2, 0.0, 0.2)) {
            val eyes = Vec(BEFORE_HIS_WALL.x + step, high, BEFORE_HIS_WALL.z)
            for ((west, east, north, south) in HIS_THINGS_STAND) {
                val hidden = listOf(west, east).flatMap { x -> listOf(north, south).map { hiddenOnHisWall(Vec(x, 1.0, it), eyes).first } }
                assertTrue(hidden.all { it > 0.85 } || hidden.all { it < -0.85 }, "$hidden")
            }
        }
        // What is right before the wall hides the place behind it, and what is half way twice as far out.
        val eyes = Vec(0.0, 1.6, 5.0)
        assertEquals(1.0 to 1.6, hiddenOnHisWall(Vec(0.5, 1.6, 3.0), eyes))
    }

    @Test
    fun `somebody is found when their hour is held for a second, and once`() {
        val finds = FindTheHour()
        repeat(100) { assertNull(finds.tick(NOBODYS_HOUR, 0.1)) }
        repeat(9) { assertNull(finds.tick(8.8, 0.1)) }
        assertNull(finds.here)
        assertEquals(OnHisWall.HE, (1..2).firstNotNullOf { finds.tick(8.8, 0.1) })
        repeat(50) { assertNull(finds.tick(8.75, 0.1)) }
        assertEquals(OnHisWall.HE, finds.here)
        assertNull(finds.tick(9.0, 0.1))
        assertNull(finds.here)
        assertEquals(OnHisWall.SHE, (1..11).firstNotNullOf { finds.tick(15.2, 0.1) })
    }

    @Test
    fun `a sun that only passes by finds nobody`() {
        val finds = FindTheHour()
        // The whole day in half a minute.
        var hour = sun.sunrise
        while (hour < sun.sunset) {
            assertNull(finds.tick(hour, 1 / 72.0))
            hour += sun.dayLength / 30 / 72
        }
    }

    @Test
    fun `who was found is written down, and an older version's words still count`() {
        val before = Progress().solvedIn(LEVELS[0], 1).read(LETTERS[0])
        assertEquals(emptySet(), Progress.restore(before.save()).shadows)
        val after = before.copy(shadows = setOf(OnHisWall.SHE))
        assertEquals(after, Progress.restore(after.save()))
        assertEquals(before, Progress.restore(before.save() + "\nshadow NOBODY"))
        assertTrue("shadow" !in before.save())
    }
}
