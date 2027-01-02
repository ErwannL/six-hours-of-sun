package sixhours

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import sixhours.OldCat.Doing

private const val LARGE = 1.7
private const val FRAME = 1 / 60.0

class OldCatTest {
    private fun sunOf(level: Level) = Sun(level.place.latitude, level.seasons[0].dayOfYear)

    private fun catIn(garden: Garden, sun: Sun, hour: Double) =
        OldCat(LARGE).apply {
            eye = Vec(0.0, 8.0, 14.0)
            live(CatGround(garden, LARGE))
            see(sun, hour)
            settle()
        }

    private fun OldCat.live(seconds: Double, each: () -> Unit = {}) =
        repeat((seconds / FRAME).toInt()) {
            tick(FRAME)
            each()
        }

    /** Whether any place that he could lie on is in the sun. */
    private fun anySun(ground: CatGround, sun: Vec) =
        sun.y > 0 && (0 until 80 * 80).any { i -> pointAt(i % 80, i / 80, 80).let { ground.canLie(it.x, it.z) && ground.warmth(it.x, it.z, sun) >= CatGround.WARM } }

    @Test
    fun `wherever the sun stands, he lies in it`() {
        for (level in LEVELS) {
            val sun = sunOf(level)
            val ground = CatGround(level.garden, LARGE)
            val cat = catIn(level.garden, sun, 10.0)
            for (step in 0..10) {
                val hour = sun.sunrise + 0.5 + (sun.dayLength - 1) * step / 10
                cat.see(sun, hour)
                cat.live(25.0)
                if (!anySun(ground, sun.direction(hour))) continue
                assertEquals(Doing.LIES, cat.doing, "${level.title} at $hour: ${cat.at}")
                assertTrue(cat.warmth >= 0.5, "${level.title} at $hour: ${cat.warmth}")
                assertTrue(ground.space(cat.at.x, cat.at.z) >= 0.4)
            }
        }
    }

    @Test
    fun `he walks round everything, and never faster than a cat`() {
        for (level in LEVELS) {
            val sun = sunOf(level)
            val ground = CatGround(level.garden, LARGE)
            val cat = catIn(level.garden, sun, sun.within(8.0))
            for (hour in listOf(16.0, 9.0, 18.0, 12.0, 7.0)) {
                cat.see(sun, sun.within(hour))
                var last = cat.at
                cat.live(20.0) {
                    val at = cat.at
                    assertTrue(ground.space(at.x, at.z) > 0.1, "${level.title}: he is in something at $at")
                    assertTrue(abs(at.x) < PLOT / 2 && abs(at.z) < PLOT / 2)
                    assertTrue(hypot(at.x - last.x, at.z - last.z) <= 1.7 * LARGE * FRAME)
                    last = at
                }
            }
        }
    }

    @Test
    fun `when the shade takes him he curls up first, then stretches and goes`() {
        val level = LEVELS[0]
        val sun = sunOf(level)
        val cat = catIn(level.garden, sun, 10.0)
        cat.live(6.0)
        assertEquals(Doing.LIES, cat.doing)
        assertTrue(!cat.pose.awake)
        // A shed comes to stand between him and the sun.
        val light = sun.direction(10.0)
        val far = 1.5
        val way = hypot(light.x, light.z)
        val wall = Thing("wall", Kind.SHED, cat.at.x + light.x / way * far, cat.at.z + light.z / way * far)
        cat.live(CatGround(Garden(level.garden.things + wall), LARGE))
        val done = mutableListOf(cat.doing)
        cat.live(20.0) { if (done.last() != cat.doing) done += cat.doing }
        assertEquals(listOf(Doing.LIES, Doing.CURLS, Doing.STRETCHES, Doing.WALKS, Doing.TURNS, Doing.SITS, Doing.LIES), done)
        assertTrue(cat.warmth >= CatGround.WARM)
    }

    @Test
    fun `he looks up when the sun is taken, and sleeps on when it is let go`() {
        val level = LEVELS[0]
        val cat = catIn(level.garden, sunOf(level), 10.0)
        cat.live(4.0)
        val asleep = cat.pose.head.pitch
        cat.sunHeld = true
        cat.live(1.0)
        assertTrue(cat.pose.awake && cat.pose.head.pitch < asleep - 30)
        cat.sunHeld = false
        cat.live(2.0)
        assertTrue(!cat.pose.awake)
    }

    @Test
    fun `whatever is put down on him, he gets out of the way at once`() {
        val chance = Random(5)
        for (level in LEVELS) {
            val sun = sunOf(level)
            val cat = catIn(level.garden, sun, 11.0)
            repeat(6) {
                val loose = level.garden.things.filter { it.movable }.random(chance)
                val onHim = loose.copy(x = cat.at.x + chance.nextDouble(-0.4, 0.4), z = cat.at.z + chance.nextDouble(-0.2, 0.2))
                val ground = CatGround(Garden(level.garden.things.map { if (it.id == loose.id) onHim else it }), LARGE)
                cat.live(ground)
                cat.live(3.5)
                assertTrue(ground.space(cat.at.x, cat.at.z) > 0.1, "${level.title}: under the ${loose.kind} at ${cat.at}")
            }
        }
    }

    @Test
    fun `at night he stays where he is`() {
        val sun = sunOf(LEVELS[0])
        val cat = catIn(LEVELS[0].garden, sun, 12.0)
        val at = cat.at
        cat.see(sun, sun.sunset)
        cat.live(10.0)
        assertEquals(at, cat.at)
        assertEquals(Doing.CURLS, cat.doing)
    }

    @Test
    fun `he keeps away from the player`() {
        val level = LEVELS[0]
        val sun = sunOf(level)
        val cat = catIn(level.garden, sun, 10.0)
        val player = Taken(cat.at.x, cat.at.z, 0.6)
        cat.live(CatGround(level.garden, LARGE, listOf(player)))
        cat.live(8.0)
        assertTrue(hypot(cat.at.x - player.x, cat.at.z - player.z) > 1.0)
    }

    @Test
    fun `a pull through the whole day never makes him jump, and he is back in the sun soon after`() {
        for (level in LEVELS) {
            val sun = sunOf(level)
            val cat = catIn(level.garden, sun, sun.within(9.0))
            cat.sunHeld = true
            var yaw = cat.yaw
            var head = cat.pose.head
            repeat(8 * 60) {
                cat.see(sun, sun.within(9.0 + 8.0 * it / 480))
                cat.tick(FRAME)
                assertTrue(abs(between(yaw, cat.yaw)) < 8)
                assertTrue(abs(cat.pose.head.pitch - head.pitch) < 14)
                yaw = cat.yaw
                head = cat.pose.head
            }
            cat.sunHeld = false
            cat.live(14.0)
            if (anySun(CatGround(level.garden, LARGE), sun.direction(sun.within(17.0)))) assertTrue(cat.warmth >= 0.5, level.title)
        }
    }

    @Test
    fun `a way leads round the house and not through it`() {
        val garden = Garden(listOf(Thing("house", Kind.HOUSE, 0.0, 0.0)))
        val ground = CatGround(garden, LARGE)
        val way = ground.way(0.0, -3.0, Vec(0.125, 0.0, 3.125))
        assertNotNull(way.lastOrNull())
        assertEquals(Vec(0.125, 0.0, 3.125), way.last())
        assertTrue(way.any { abs(it.x) > 3.0 })
        assertTrue(way.size <= 6, "$way")
    }

    @Test
    fun `no frame waits for him`() {
        val level = LEVELS.maxBy { it.garden.things.size }
        val sun = sunOf(level)
        val ground = CatGround(level.garden, LARGE)
        // Once to warm up.
        repeat(20) { ground.Search(0.0, 3.0, sun, 10.0, null).look() }
        val search = ground.Search(0.0, 3.0, sun, 10.0, null)
        var most = 0L
        var frames = 0
        while (!search.over) {
            val start = System.nanoTime()
            search.look(90)
            most = maxOf(most, System.nanoTime() - start)
            frames++
        }
        println("a cat finds the sun in $frames frames, ${most / 1000} microseconds for the slowest")
        assertTrue(frames < 12)
    }

    @Test
    fun `stroked, he lifts his head to the hand and purrs, and then sleeps on`() {
        val level = LEVELS[0]
        val cat = catIn(level.garden, sunOf(level), 10.0)
        cat.live(6.0)
        val bed = cat.at
        val low = cat.pose.neck.y
        assertTrue(cat.stroke())
        cat.live(0.5)
        assertTrue(cat.purrs && cat.pose.awake)
        cat.live(1.5)
        assertTrue(cat.purrs && !cat.pose.awake && cat.pose.neck.y > low + 0.01)
        // Once more in the middle of it: it does not begin again.
        assertTrue(cat.stroke())
        cat.live(2.5)
        assertTrue(!cat.purrs)
        assertEquals(bed, cat.at)
        cat.live(2.0)
        assertEquals(Doing.LIES, cat.doing)
        assertEquals(low, cat.pose.neck.y, 1e-3)
    }

    @Test
    fun `he stays in the shade for a hand, but not for long, and never with the sun in it`() {
        val level = LEVELS[0]
        val sun = sunOf(level)
        for (pulled in listOf(false, true)) {
            val cat = catIn(level.garden, sun, 10.0)
            cat.live(2.0)
            val light = sun.direction(10.0)
            val way = hypot(light.x, light.z)
            val wall = Thing("wall", Kind.SHED, cat.at.x + light.x / way * 1.5, cat.at.z + light.z / way * 1.5)
            cat.live(CatGround(Garden(level.garden.things + wall), LARGE))
            assertTrue(cat.stroke())
            cat.sunHeld = pulled
            // On his way he has no time.
            var refused = false
            fun watch(seconds: Double) = cat.live(seconds) { if (cat.doing == Doing.WALKS && !cat.stroke()) refused = true }
            watch(3.0)
            assertEquals(!pulled, cat.purrs)
            assertEquals(pulled, cat.doing != Doing.CURLS, "${cat.doing}")
            watch(10.0)
            assertTrue(refused)
        }
    }
}
