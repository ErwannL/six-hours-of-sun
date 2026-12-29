package sixhours

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class WalkTest {
    private fun at(x: Double, z: Double) = Vec(x, 0.0, z)

    @Test
    fun `nobody gets into anything, wherever they run`() {
        for (level in LEVELS) {
            val sun = Sun(level.place.latitude, level.seasons[0].dayOfYear)
            val spot = level.arrival(level.garden, sun)
            val solids = level.garden.solids(level.garden.propsAround(spot, sun))
            assertTrue(solids.none { it.out(spot.x, spot.z) != null }, "${level.title}: arrives in something")
            val random = Random(5)
            val walk = Walk()
            var wish = at(spot.x, spot.z)
            walk.follow(wish, solids, 0.05)
            repeat(20) {
                val (x, z) = random.nextDouble(-0.3, 0.3) to random.nextDouble(-0.3, 0.3)
                repeat(60) {
                    val real = walk.follow(wish + at(x, z), solids, 0.05)
                    wish = real
                    assertTrue(solids.none { it.out(real.x, real.z) != null }, "${level.title}: $real")
                    assertTrue(hypot(real.x, real.z) <= WALK_AWAY + 1e-9)
                }
            }
        }
    }

    @Test
    fun `a wall stops who runs at it, and lets them go along it`() {
        val garden = Garden(listOf(Thing("house", Kind.HOUSE, 0.0, 0.0)))
        val walk = Walk()
        val wall = Kind.HOUSE.depth / 2 + HEAD_ROOM
        walk.follow(at(0.0, 3.0), garden.solids(), 0.0)
        // Even in one long step, that would end behind the house.
        val stopped = walk.follow(at(0.0, 1.2), garden.solids(), 0.0)
        assertEquals(wall, stopped.z, 1e-9)
        val along = walk.follow(at(1.0, wall - 0.4), garden.solids(), 0.0)
        assertEquals(1.0, along.x, 1e-9)
        assertEquals(wall, along.z, 1e-9)
        // And away again at once.
        assertEquals(wall + 0.3, walk.follow(at(1.0, wall + 0.3), garden.solids(), 0.0).z, 1e-9)
    }

    @Test
    fun `whoever has free ground before them is never held`() {
        val walk = Walk()
        val solids = LEVELS[0].garden.solids()
        walk.follow(at(3.5, 0.0), solids, 0.0)
        for (i in 1..20) assertEquals(at(3.5 + i * 0.05, 0.0), walk.follow(at(3.5 + i * 0.05, 0.0), solids, 0.0))
    }

    @Test
    fun `whoever takes the place of a bed is not pushed out of it, and has the page before them`() {
        // The bed itself would push them out, so far that they see the page from behind.
        val second = LEVELS[1].garden
        val bed = second["fern"].let { at(it.x, it.z) }
        assertTrue(abs(Walk().follow(bed, second.solids(larger = BED_LARGER), 0.0).z - bed.z) * BED_LARGER > 1.5)
        for (level in LEVELS) for (season in level.seasons) {
            val sun = Sun(level.place.latitude, season.dayOfYear)
            val spot = level.arrival(level.garden, sun)
            val props = level.garden.propsAround(spot, sun)
            val page = controlAt(level.garden.controlLook(spot))
            for (bed in level.garden.beds) {
                val solids = level.garden.solids(props, setOf(bed.id), BED_LARGER)
                val here = level.garden.placeOf(bed, sun).let { at(it.x, it.z) }
                val real = Walk().follow(here, solids, 0.01, 0.02)
                val view = level.garden.placeOf(bed, sun)
                fun free(v: Vec) = (view.toGarden(at(v.x, v.z) * (1 / BED_LARGER)) + here).let { p -> solids.none { it.out(p.x, p.z) != null } }
                assertEquals(here, real, "${level.title}, ${bed.id}")
                assertTrue(free(page), "${level.title}, ${bed.id}: the page is in something")
            }
        }
    }

    @Test
    fun `one leans over a bed but does not walk through it`() {
        val garden = Garden(listOf(Thing("bed", Kind.BED, 0.0, 0.0, crop = Crop.TOMATO)))
        val walk = Walk()
        walk.follow(at(0.0, 1.0), garden.solids(), 0.0)
        assertEquals(0.35, walk.follow(at(0.0, 0.35), garden.solids(), 0.0).z, 1e-9)
        assertEquals(0.3, walk.follow(at(0.0, -0.4), garden.solids(), 0.0).z, 1e-9)
    }

    @Test
    fun `what is put on somebody leads them out without a jump`() {
        val shed = listOf(Thing("shed", Kind.SHED, 0.0, 0.0))
        val walk = Walk()
        var last = walk.follow(at(0.2, 0.5), emptyList(), 0.0)
        var ticks = 0
        while (Garden(shed).solids().any { it.out(last.x, last.z) != null }) {
            val next = walk.follow(last, Garden(shed).solids(), 0.04)
            assertTrue(hypot(next.x - last.x, next.z - last.z) <= 0.04 + 1e-9)
            last = next
            assertTrue(++ticks < 100)
        }
        // What is still in the hand is in nobody's way.
        assertTrue(Garden(shed).solids(but = setOf("shed")).isEmpty())
    }

    @Test
    fun `nobody flies and nobody sinks into the ground`() {
        assertEquals(0.0, liftFor(1.6))
        assertEquals(0.0, liftFor(0.6))
        assertEquals(8.0, liftFor(10.0), 1e-9)
        assertEquals(-1.3, liftFor(-1.0), 1e-9)
    }

    @Test
    fun `in the place of a bed walls are as far from the eyes as they look`() {
        val garden = LEVELS[0].garden
        val near = garden.solids(larger = BED_LARGER).first { it.halfX < 3.2 && it.halfX > 3.0 }
        assertEquals(Kind.HOUSE.width / 2 + HEAD_ROOM / BED_LARGER, near.halfX, 1e-9)
    }

    @Test
    fun `whoever runs past a corner does not see into it, though the picture comes later`() {
        val shed = Thing("shed", Kind.SHED, 0.0, 0.0)
        val solids = Garden(listOf(shed)).solids()
        // From beside its corner across it, 1.5 m in half a second, seen six frames later at 60 a second.
        for (turn in 0 until 360 step 15) {
            val way = at(sin(Math.toRadians(turn.toDouble())), cos(Math.toRadians(turn.toDouble())))
            val walk = Walk()
            var head = at(shed.halfX + 0.4, shed.halfZ + 0.4)
            var gone = at(0.0, 0.0)
            val seen = ArrayDeque(List(6) { gone })
            walk.follow(head, solids, 0.0)
            repeat(40) { i ->
                if (i < 30) head += way * 0.05
                val wish = head - gone
                gone += wish - walk.follow(wish, solids, 0.04, 1 / 60.0)
                seen += gone
                val drawn = head - seen.removeFirst()
                assertTrue(shed.distance(drawn.x, drawn.z) > 0.15, "$turn degrees, look $i: ${shed.distance(drawn.x, drawn.z)}")
            }
        }
    }

    @Test
    fun `with a mouse for a head nobody becomes a dwarf or a giant`() {
        for (eyes in listOf(-3.0, 0.3, 1.2, 1.6, 1.65, 2.0, 6.0)) assertTrue(eyes - liftFor(eyes, EYES_OF_A_MOUSE) in 1.599..1.701)
        assertEquals(0.0, liftFor(1.65, EYES_OF_A_MOUSE))
        // On a headset somebody may really crouch.
        assertEquals(0.0, liftFor(0.8))
    }

    /** The largest step between two pictures of a player who pushes at a wall, or walks along it. */
    private fun shake(wayX: Double, wayZ: Double): Double {
        val random = Random(3)
        val solids = listOf(Solid(0.0, 0.0, 50.0, 2.0))
        val walk = Walk(100.0)
        fun head(t: Double) = at(wayX * t, 3.0 - wayZ * t)
        var time = 0.0
        var goneX = 0.0
        var goneZ = 0.0
        val seen = mutableListOf<Double>()
        while (time < 4) {
            val step = random.nextDouble(0.012, 0.035)
            time += step
            // The head is only told of fifty times a second.
            val eyes = head(floor(time * 50) / 50)
            val wish = at(eyes.x - goneX, eyes.z - goneZ)
            val real = walk.follow(wish, solids, 0.05, step)
            goneX += wish.x - real.x
            goneZ += wish.z - real.z
            if (time > 2) seen += head(time + 0.12).z - goneZ
        }
        return seen.zipWithNext { a, b -> abs(a - b) }.max()
    }

    @Test
    fun `a wall holds without shaking`() {
        for ((x, z) in listOf(0.0 to 1.5, 1.0 to 1.0, 1.5 to 0.4)) assertTrue(shake(x, z) < 0.06, "$x $z: ${shake(x, z)}")
    }
}
