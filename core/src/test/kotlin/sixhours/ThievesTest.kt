package sixhours

import kotlin.math.abs
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ThievesTest {
    private val days =
        LEVELS.flatMap { level ->
            level.seasons.flatMap { season ->
                level.garden.beds.map { Triple(level.garden, it, Sun(level.place.latitude, season.dayOfYear)) }
            }
        }

    @Test
    fun `sun and stolen hours add up to the day in every garden`() {
        for ((garden, bed, sun) in days) {
            val thieves = Thieves(garden, bed, sun)
            val whole = BedDay(Garden(listOf(bed)), bed, sun).hours
            assertEquals(whole, BedDay(garden, bed, sun).hours + thieves.lost.values.sum(), 1e-9)
        }
    }

    @Test
    fun `the spans cover the day without a gap and change hands at each cut`() {
        for ((garden, bed, sun) in days) {
            val spans = Thieves(garden, bed, sun).spans
            assertEquals(sun.sunrise, spans.first().from)
            assertEquals(sun.sunset, spans.last().to)
            spans.zipWithNext { a, b ->
                assertEquals(a.to, b.from)
                assertTrue(a.thief != b.thief)
            }
        }
    }

    @Test
    fun `a span in the sun is lit for the game too, and without its thief there is more light`() {
        for ((garden, bed, sun) in days) {
            val thieves = Thieves(garden, bed, sun)
            for ((hour, ray) in sun.moments()) {
                val lit = bed.bedPoints().count { garden.isLit(it, ray) }
                assertEquals(lit * 2 >= BED_POINTS, thieves.at(hour)!!.thief == null)
            }
            for (id in thieves.lost.keys) {
                val without = Garden(garden.things.filter { it.id != id })
                assertTrue(BedDay(without, bed, sun).hours >= BedDay(garden, bed, sun).hours)
            }
        }
    }

    @Test
    fun `a ray enters exactly the things that shade`() {
        val chance = Random(3)
        fun any(reach: Double) = chance.nextDouble(-reach, reach)
        repeat(20000) {
            val thing = Thing("t", Kind.entries[it % 4], any(3.0), any(3.0), turned = it % 2 == 0)
            val from = Vec(any(5.0), 0.0, any(5.0))
            val ray = Vec(any(1.0), chance.nextDouble(0.01, 1.0), any(1.0)).unit()
            val crossed = thing.crossed(from, ray)
            assertEquals(thing.shades(from, ray), crossed != null)
            // Just before it there is nothing yet: seen backwards from there the thing does not stand in the way.
            if (crossed != null && crossed.start > 0.01) {
                val before = from + ray * (crossed.start - 0.005)
                assertTrue(before.y > 0 && !thing.shades(before, ray * -1.0))
            }
        }
    }

    @Test
    fun `the house behind the first bed is caught`() {
        val level = LEVELS[0]
        val thieves = Thieves(level.garden, level.garden["tomato"], Sun(level.place.latitude, level.seasons[0].dayOfYear))
        assertEquals("house", thieves.named.first())
        val beam = assertNotNull(thieves.beam(12.0))
        assertEquals("house", beam.thief)
        // From the middle of the bed south to the wall of the house, at noon.
        val wall = beam.from + beam.way * beam.reach
        assertEquals(1.0, wall.z, 1e-6)
        assertTrue(beam.beyond > beam.reach)
    }

    @Test
    fun `every beam agrees with the bed it belongs to`() {
        for ((garden, bed, sun) in days) {
            val thieves = Thieves(garden, bed, sun)
            for ((hour, _) in sun.moments()) {
                val beam = thieves.beam(hour)!!
                assertEquals(thieves.at(hour)!!.thief, beam.thief)
                assertTrue(abs(beam.from.x - bed.x) <= bed.halfX && abs(beam.from.z - bed.z) <= bed.halfZ)
                assertEquals(garden.isLit(beam.from, beam.way), beam.thief == null)
            }
        }
    }

    @Test
    fun `a thief is told in words`() {
        val bed = Thing("bed", Kind.BED, 0.0, -1.0, crop = Crop.TOMATO)
        val sun = Sun(43.1, 80)
        fun told(vararg things: Thing) = Thieves(Garden(listOf(bed) + things), bed, sun).let { t -> t.named.map { it to t.told(it) } }
        assertEquals(emptyList(), told())
        val house = told(Thing("house", Kind.HOUSE, 0.0, 1.0)).single()
        assertTrue(Regex("\\d+:\\d[05] to \\d+:\\d[05]").matches(house.second), house.second)
        // A wall in the east takes the morning.
        val fence = told(Thing("fence", Kind.FENCE, 1.0, -1.0, turned = true)).single()
        assertTrue(fence.second.startsWith("sunrise to "), fence.second)
        // The whole day in a yard, though nobody could build one.
        val under = told(Thing("shed", Kind.SHED, 0.0, -1.0)).single()
        assertEquals("the whole day", under.second)
    }

    @Test
    fun `under the midnight sun a shadow goes on past midnight`() {
        val bed = Thing("bed", Kind.BED, 0.0, 1.0, crop = Crop.FERN)
        val thieves = Thieves(Garden(listOf(bed, Thing("house", Kind.HOUSE, 0.0, -1.0))), bed, Sun(69.6, 172))
        val (from, to) = thieves.told("house").split(" to ").map { it.substringBefore(':').toInt() }
        assertTrue(from in 18..23 && to in 1..6, thieves.told("house"))
    }

    @Test
    fun `no sun no thieves`() {
        val bed = Thing("bed", Kind.BED, 0.0, 1.0, crop = Crop.FERN)
        val thieves = Thieves(Garden(listOf(bed)), bed, Sun(80.0, 355))
        assertTrue(thieves.spans.isEmpty() && thieves.lost.isEmpty() && thieves.samples(12).isEmpty())
        assertNull(thieves.beam(12.0))
        assertNull(thieves.at(12.0))
    }

    @Test
    fun `there are enough rays for every thief and never a hedgehog`() {
        for ((garden, bed, sun) in days) {
            val thieves = Thieves(garden, bed, sun)
            val samples = thieves.samples(12)
            assertTrue(samples.size <= 18, "${samples.size}")
            assertEquals(samples.sorted(), samples)
            assertTrue(thieves.named.all { id -> samples.any { thieves.at(it)!!.thief == id } })
        }
    }

    /** Turns [v] by the quaternion [q]. */
    private fun turned(q: DoubleArray, v: Vec): Vec {
        fun cross(a: Vec, b: Vec) = Vec(a.y * b.z - a.z * b.y, a.z * b.x - a.x * b.z, a.x * b.y - a.y * b.x)
        val u = Vec(q[0], q[1], q[2])
        return v + cross(u, cross(u, v) + v * q[3]) * 2.0
    }

    @Test
    fun `a ribbon runs along its ray and faces the eye`() {
        val chance = Random(5)
        fun any() = Vec(chance.nextDouble(-1.0, 1.0), chance.nextDouble(-1.0, 1.0), chance.nextDouble(-1.0, 1.0))
        val ways = List(500) { any().unit() } + listOf(Vec(0.0, 1.0, 0.0), Vec(0.0, 0.0, 1.0), Vec(0.0, -1.0, 0.0))
        for (way in ways) {
            val eye = any()
            val q = ribbonTurn(way, eye)
            val along = turned(q, Vec(0.0, 1.0, 0.0))
            assertTrue((along - way).let { it dot it } < 1e-12)
            assertEquals(0.0, turned(q, Vec(1.0, 0.0, 0.0)) dot eye, 1e-6)
            assertTrue(turned(q, Vec(0.0, 0.0, 1.0)) dot eye > 0)
        }
        assertTrue(ribbonTurn(Vec(0.0, 0.0, 1.0), Vec(0.0, 0.0, 2.0)).all { it.isFinite() })
    }

    @Test
    fun `a ray ends on the ball`() {
        val from = Vec(3.0, 0.0, -4.0)
        val way = Vec(1.0, 1.0, 1.0).unit()
        val end = from + way * insideBall(from, way, 7.0)
        assertEquals(49.0, end dot end, 1e-9)
        assertEquals(0.0, insideBall(Vec(9.0, 0.0, 0.0), Vec(1.0, 0.0, 0.0), 7.0))
    }

    @Test
    fun `a ray in the light leans to the little sun but never through a thing`() {
        val path = SUN_PATH / METRE_ON_TABLE
        fun far(a: Vec, b: Vec) = (a - b).let { it dot it }
        for ((garden, bed, sun) in days) {
            val thieves = Thieves(garden, bed, sun)
            for (hour in thieves.samples(12)) {
                val beam = thieves.beam(hour)!!
                val ball = beam.way * path
                val end = garden.skyEnd(beam.lit, beam.way)
                if (end.y > 0) assertTrue(garden.isLit(beam.lit + beam.way * 0.02, (end - beam.lit - beam.way * 0.02).unit()))
                // It never leans away from the sun, and stays in the volume with the sun's path.
                assertTrue(far(end, ball) <= far(beam.lit + beam.way * insideBall(beam.lit, beam.way, path), ball) + 1e-9)
                assertTrue(end dot end <= path * path + 1e-6)
                // With nothing in the way it goes all the way there.
                assertTrue(far(Garden(listOf(bed)).skyEnd(beam.from, beam.way), ball) < 1e-9)
            }
        }
        // The light over the roof behind the first bed leans too, although it starts at the roof.
        val first = LEVELS[0]
        val noon = Thieves(first.garden, first.garden["tomato"], Sun(43.1, 91)).beam(12.0)!!
        assertTrue(far(first.garden.skyEnd(noon.lit, noon.way), noon.way * path) < 1e-9)
    }

    @Test
    fun `plates give way to each other but stay in the volume`() {
        val eye = Vec(0.0, 0.0, 1.5)
        val sign = Plate(Vec(0.0, 0.0, 0.1), 0.04, 0.04)
        val name = Plate(Vec(0.02, 0.0, 0.0), 0.08, 0.03)
        val moved = name.clearOf(listOf(sign), eye, 0.4)
        assertTrue(moved.middle.y in 0.07..0.09, "${moved.middle}")
        assertEquals(name, name.clearOf(listOf(sign.copy(middle = Vec(0.3, 0.0, 0.0))), eye, 0.4))
        assertEquals(name.middle, name.clearOf(listOf(sign), eye, 0.05).middle)
    }

    @Test
    fun `pointing at a bed or at its plants finds it`() {
        val garden = LEVELS[2].garden
        val bed = garden["lettuce"]
        val sight = Stand(TIPPED, 30.0).sight
        assertEquals(bed, garden.bedUnder(Vec(bed.x, 0.0, bed.z), sight))
        // The ray went through the leaves and met the lawn behind them.
        val behind = Vec(bed.x, 0.0, bed.z) - Vec(sight.x, 0.0, sight.z) * (0.6 / sight.y)
        assertNotNull(garden.bedUnder(behind, sight))
        assertNull(garden.bedUnder(Vec(-4.0, 0.0, 4.0), sight))
    }

    @Test
    fun `words keep off the columns of sun`() {
        for ((garden, bed, sun) in days) {
            val day = BedDay(garden, bed, sun)
            for (span in day.thieves.spans.filter { it.thief != null }) {
                val room = day.roomToWrite(span) ?: continue
                assertTrue(room.start >= span.from && room.endInclusive <= span.to)
                assertTrue(day.byHour[room.start.toInt()] <= 0.25)
            }
        }
    }

    @Test
    fun `asking for the thieves is cheap enough for every move`() {
        val (garden, bed, sun) = days.maxBy { it.third.dayLength }
        repeat(200) { Thieves(garden, bed, sun) }
        val start = System.nanoTime()
        repeat(100) { Thieves(garden, bed, sun) }
        val each = (System.nanoTime() - start) / 1e8
        assertTrue(each < 5, "$each ms")
    }
}
