package sixhours

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.sin
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private const val FRAME = 1 / 60.0

class ComfortTest {
    /** Where the eyes are over the ground of the garden. */
    private fun EyeLevel.eyes(head: Double) = head - lift(head)

    @Test
    fun `whoever sits has the eyes of somebody who stands`() {
        for (head in listOf(0.75, 1.0, 1.15, 1.3, 1.4)) {
            val level = EyeLevel().apply { begin(head, mayRise = true) }
            assertEquals(EYE_HEIGHT, level.eyes(head), 1e-9)
            // A nod, a stretch and a look under the table are their own.
            for (nod in listOf(0.1, -0.1, 0.19, -0.3, 0.0)) assertEquals(EYE_HEIGHT + nod, level.eyes(head + nod), 1e-9, "$head $nod")
        }
    }

    @Test
    fun `whoever stands is left alone`() {
        for (head in listOf(1.45, 1.6, 1.75, 1.95)) {
            val level = EyeLevel().apply { begin(head, mayRise = true) }
            assertEquals(head, level.eyes(head), 1e-9)
            // They may crouch before a bed, and nobody pulls them up.
            assertEquals(0.8, level.eyes(0.8), 1e-9)
        }
    }

    @Test
    fun `who gets up from the chair is no giant, and the ground never leaps`() {
        val level = EyeLevel().apply { begin(1.15, mayRise = true) }
        var last = level.eyes(1.15)
        for (i in 1..100) {
            val head = 1.15 + 0.6 * softly(i / 100.0)
            val eyes = level.eyes(head)
            assertTrue(eyes >= last - 1e-9 && eyes - last < 0.01, "$head: $last to $eyes")
            assertTrue(eyes <= 1.8 + 1e-9)
            last = eyes
        }
    }

    @Test
    fun `it is decided once, only while the garden is small, and never where a mouse is the head`() {
        val late = EyeLevel().apply { begin(1.1, mayRise = false) }
        late.begin(1.1, mayRise = true)
        assertEquals(1.1, late.eyes(1.1), 1e-9)
        val mouse = EyeLevel(EYES_OF_A_MOUSE).apply { begin(1.1, mayRise = true) }
        for (head in listOf(-2.0, 1.1, 1.65, 4.0)) assertEquals(liftFor(head, EYES_OF_A_MOUSE), mouse.lift(head), 1e-9)
        // A system that measures from the eyes, not from the floor: that is nobody's height.
        val lost = EyeLevel().apply { begin(0.0, mayRise = true) }
        assertEquals(0.0, lost.raised)
        assertEquals(EYES_BETWEEN.start, lost.eyes(0.0), 1e-9)
    }

    @Test
    fun `the garden leads nobody faster than they walk, nor starts with a jerk`() {
        val led = Led()
        var last = 0.0
        repeat(120) {
            val speed = led.step(stuck = true, FRAME) / FRAME
            assertTrue(speed <= LED_AT + 1e-9 && speed - last <= LED_FASTER * FRAME + 1e-9)
            last = speed
        }
        assertEquals(LED_AT, last, 1e-9)
        assertEquals(0.0, led.step(stuck = false, FRAME))
        assertTrue(led.step(stuck = true, FRAME) / FRAME < 0.05)
    }

    @Test
    fun `whoever stands still sees a garden that stands still, and is led out softly of what is put on them`() {
        for (level in LEVELS) {
            val spot = level.arrival(level.garden, Sun(level.place.latitude, level.seasons[0].dayOfYear))
            val walk = Walk()
            val led = Led()
            val head = Vec(spot.x, 0.0, spot.z)
            var gone = Vec(0.0, 0.0, 0.0)
            var speed = 0.0
            fun look(solids: List<Solid>) {
                val wish = head - gone
                val step = wish - walk.follow(wish, solids, led.step(walk.standsIn(solids), FRAME), FRAME)
                gone += step
                speed = hypot(step.x, step.z) / FRAME
            }
            val solids = level.garden.solids()
            repeat(60) {
                look(solids)
                assertEquals(0.0, speed, 1e-9)
            }
            // A shed comes down on them.
            val shed = solids + Garden(listOf(Thing("new", Kind.SHED, head.x + 0.2, head.z + 0.1))).solids()
            var last = 0.0
            var frames = 0
            while (walk.standsIn(shed) && frames++ < 600) {
                look(shed)
                assertTrue(speed <= LED_AT + 1e-6, "${level.title}: $speed")
                assertTrue(speed - last <= LED_FASTER * FRAME + 1e-6, "${level.title}: from $last to $speed")
                last = speed
            }
            assertTrue(frames < 600, "${level.title}: never led out")
        }
    }

    @Test
    fun `at a wall the garden never goes faster than the head`() {
        val random = Random(8)
        val solids = LEVELS[0].garden.solids()
        repeat(60) {
            val walk = Walk()
            var gone = Vec(0.0, 0.0, 0.0)
            var head = Vec(3.5, 0.0, 0.0)
            walk.follow(head, solids, 0.0, FRAME)
            val way = random.nextDouble(2 * PI)
            val fast = random.nextDouble(0.3, 1.6)
            var most = 0.0
            for (i in 0 until 180) {
                // They set out, walk and stop, as people do.
                head += Vec(kotlin.math.cos(way), 0.0, sin(way)) * (fast * softly(i / 20.0) * softly((150 - i) / 20.0) * FRAME)
                val wish = head - gone
                val step = wish - walk.follow(wish, solids, 0.0, FRAME)
                gone += step
                most = maxOf(most, hypot(step.x, step.z) / FRAME)
            }
            // It stops them a little before the wall, because the picture comes later. That is the only extra.
            assertTrue(most <= fast * 2.6, "$fast m/s: $most")
        }
    }

    @Test
    fun `the garden grows without a jerk and never turns while it is large`() {
        for (level in LEVELS) for (tableTurn in listOf(0.0, 150.0, 270.0)) {
            val garden = level.garden
            val growing = Growing(garden, garden.standingSpot(Sun(level.place.latitude, level.seasons[0].dayOfYear)), tableTurn)
            for ((seconds, most) in listOf(3.6 to 1.1, 2.8 to 1.4)) {
                val frames = (seconds / FRAME).toInt()
                val poses = (0..frames).map { growing.grow(it / frames.toDouble()) }
                assertEquals(1, poses.map { it.turn }.distinct().size)
                val rates = poses.zipWithNext { a, b -> ln(b.scale / a.scale) / FRAME }
                assertTrue(rates.max() < most, "${rates.max()} in $seconds s")
                assertTrue(rates.zipWithNext { a, b -> abs(a - b) }.max() < 0.08)
            }
        }
    }

    @Test
    fun `the edges of the view get darker while something moves, and never flicker`() {
        val dim = Dimming()
        fun run(seconds: Double, along: Double, grows: Double = 0.0): Double {
            repeat((seconds / FRAME).toInt()) {
                val before = dim.now
                dim.tick(along, grows, FRAME)
                assertTrue(abs(dim.now - before) < 0.05)
            }
            return dim.now
        }
        assertEquals(0.0, run(1.0, 0.1))
        assertTrue(run(0.5, 1.3) > 0.55)
        assertTrue(run(3.0, 5.0) <= 0.6 + 1e-9)
        assertEquals(0.0, run(1.0, 0.0))
        // The place of a bed is taken in one leap behind the closed sky.
        dim.tick(200.0, 0.0, FRAME)
        assertEquals(0.0, dim.now)
        assertEquals(0.35, run(1.0, 0.0, 1.4), 0.01)
        assertEquals(0.0, run(1.0, 0.0, 0.0))
    }
}
