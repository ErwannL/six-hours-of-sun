package sixhours

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class OwnShadowTest {
    private val north = Vec(0.0, 0.0, -1.0)
    private val eyes = Vec(1.0, EYE_HEIGHT, 2.0)
    private val june = Sun(43.1, 172)
    private val noon = june.direction(12.0)

    private fun OwnShadow.wait(seconds: Double, eyes: Vec? = this@OwnShadowTest.eyes, ahead: Vec = north, sun: Vec = noon, stands: Boolean = true, each: (Figure?) -> Unit = {}): Figure? {
        var last: Figure? = null
        repeat((seconds * 50).toInt()) { last = tick(eyes, ahead, sun, stands, 0.02).also(each) }
        return last
    }

    /** Where the top of the hat has its shadow on the ground, as the light of [sun] draws it. */
    private fun Figure.tip(sun: Vec) = at - Vec(sun.x, 0.0, sun.z) * (FIGURE_TALL * tall / sun.y)

    private fun apart(a: Vec, b: Vec) = hypot(a.x - b.x, a.z - b.z)

    @Test
    fun `it is short at noon, long in the morning, and goes round with the sun`() {
        fun tip(hour: Double) = june.direction(hour).let { sun -> assertNotNull(OwnShadow().wait(2.0, sun = sun)).let { it.tip(sun) - it.at } }
        val (morning, midday, evening) = listOf(6.5, 12.0, 17.5).map(::tip)
        fun Vec.long() = hypot(x, z)
        assertTrue(midday.long() in 0.4..0.8, "at noon ${midday.long()} m")
        assertTrue(morning.long() > 4.5 && evening.long() > 4.5, "morning ${morning.long()} m, evening ${evening.long()} m")
        // To the west in the morning, to the north at noon, to the east in the evening.
        assertTrue(morning.x < -4 && evening.x > 4)
        assertTrue(midday.z < 0 && abs(midday.x) < 0.01)
        assertEquals(shadowLength(FIGURE_TALL, june.direction(6.5)), morning.long(), 0.03)
    }

    @Test
    fun `south of the equator it falls to the south at noon`() {
        val sun = Sun(-37.8, 172).direction(12.0)
        val figure = assertNotNull(OwnShadow().wait(2.0, sun = sun))
        assertTrue(figure.tip(sun).z > figure.at.z + 1)
    }

    @Test
    fun `it stops at a limit under a low sun, without a step, and nothing is left at the horizon`() {
        var before: Double? = null
        for (level in LEVELS) for (season in level.seasons) {
            val sun = Sun(level.place.latitude, season.dayOfYear)
            var hour = 0.0
            before = null
            while (hour < 24) {
                val way = sun.direction(hour)
                val size = sizeUnder(FIGURE_TALL, way)
                assertTrue(shadowLength(FIGURE_TALL * size, way) <= LONGEST_SHADOW + 1e-9)
                if (way.y <= 0) assertEquals(0.0, size)
                // Half a minute of sun never changes it so that one sees a jump.
                before?.let { assertTrue(abs(size - it) < 0.05, "${level.title} at $hour: $it, then $size") }
                before = size
                hour += 1 / 120.0
            }
        }
        // The midnight sun of the north: still a shadow, and still of a person.
        val low = Sun(69.65, 172).direction(0.0)
        assertTrue(low.y > 0 && sizeUnder(FIGURE_TALL, low) in 0.4..0.7, "${sizeUnder(FIGURE_TALL, low)}")
        assertEquals(1.0, sizeUnder(FIGURE_TALL, Sun(69.65, 172).direction(9.0)))
    }

    @Test
    fun `there is none at night, and none in the place of a bed`() {
        val own = OwnShadow()
        assertNull(own.wait(2.0, sun = Vec(0.8, -0.6, 0.0)))
        assertNotNull(own.wait(0.1))
        assertNull(own.tick(null, north, noon, true, 0.02))
        // Afterwards it grows out of the feet again.
        assertTrue((own.wait(0.1)?.tall ?: 0.0) < 0.1)
    }

    @Test
    fun `it comes and goes softly with the garden, and stays where it was while that shrinks`() {
        val own = OwnShadow()
        assertNull(own.wait(1.0, stands = false))
        var last = 0.0
        val whole = own.wait(SHADOW_COMES + 0.1) { val now = it?.tall ?: 0.0; assertTrue(now - last in 0.0..0.04); last = now }
        assertEquals(1.0, whole!!.tall, 0.004)
        assertNull(own.wait(SHADOW_GOES + 0.1, eyes = Vec(1.6, 9.0, 2.0), stands = false) {
            val now = it?.tall ?: 0.0
            assertTrue(it == null || it.at == whole.at)
            assertTrue(last * 1.3 - now >= -1e-9 && last - now < 0.1)
            last = now
        })
    }

    @Test
    fun `it stands under the head, a little behind the eyes`() {
        for (ahead in listOf(north, Vec(1.0, 0.0, 0.0), Vec(-0.6, 0.0, 0.8))) {
            val figure = assertNotNull(OwnShadow().wait(2.0, ahead = ahead))
            assertEquals(0.0, figure.at.y)
            assertEquals(0.1, apart(figure.at, eyes), 1e-9)
            assertTrue((eyes - figure.at) dot ahead > 0.099)
            assertEquals(1.0, kotlin.math.cos(Math.toRadians(facing(ahead.x, ahead.z) - figure.turn)), 1e-9)
        }
    }

    @Test
    fun `it follows a walk, and not the trembling of a head`() {
        val own = OwnShadow()
        val still = assertNotNull(own.wait(3.0))
        var i = 0
        repeat(200) {
            val shake = if (i++ % 2 == 0) 0.002 else -0.002
            assertSame(still, own.tick(eyes + Vec(shake, shake, 0.0), Vec(shake, 0.0, -1.0), noon, true, 0.014))
        }
        // A walk of a metre in a second: never further behind than a hand is long.
        repeat(50) { n ->
            val now = eyes + Vec(0.02 * (n + 1), 0.0, 0.0)
            assertTrue(apart(own.tick(now, north, noon, true, 0.02)!!.at, now - Vec(0.0, 0.0, -0.1)) < 0.14)
        }
        // Somewhere else all at once: there at once, not on the way.
        val there = Vec(-3.0, EYE_HEIGHT, -3.0)
        assertTrue(apart(own.tick(there, north, noon, true, 0.02)!!.at, there) < 0.11)
    }

    @Test
    fun `a glance does not turn the shoulders, a turn does, the short way round`() {
        val own = OwnShadow()
        fun towards(degrees: Double) = Math.toRadians(degrees).let { Vec(kotlin.math.sin(it), 0.0, kotlin.math.cos(it)) }
        assertEquals(170.0, own.wait(2.0, ahead = towards(170.0))!!.turn, 0.5)
        assertEquals(170.0, own.wait(2.0, ahead = towards(170.0 + NECK - 1))!!.turn, 0.5)
        val after = own.wait(3.0, ahead = towards(-120.0)) { assertTrue(abs(it!!.turn) > 100) }
        assertEquals(-120.0 - NECK, after!!.turn, 0.6)
    }

    @Test
    fun `it is as tall as the player`() {
        val sitting = assertNotNull(OwnShadow().wait(2.0, eyes = Vec(0.0, 1.15, 0.0)))
        assertEquals(1.15 / EYE_HEIGHT, sitting.tall, 0.004)
        assertTrue(sitting.wide in sitting.tall..1.0)
        // Nobody becomes a giant, or a flat thing on the grass.
        assertTrue(OwnShadow().wait(2.0, eyes = Vec(0.0, 6.0, 0.0))!!.tall < 1.3)
        assertTrue(OwnShadow().wait(2.0, eyes = Vec(0.0, 0.0, 0.0))!!.tall > 0.3)
    }

    @Test
    fun `deep in the shade of the house no part of the figure stands in the sun`() {
        // The shadow is drawn by the light itself, so this is what makes it disappear there.
        val garden = LEVELS[0].garden
        val house = garden.things.first { it.kind == Kind.HOUSE }
        val sun = Sun(LEVELS[0].place.latitude, 355).direction(12.0)
        val feet = Vec(house.x, 0.0, house.z - house.halfZ - 0.6)
        for (up in 0..9) assertTrue(!garden.isLit(feet + Vec(0.0, FIGURE_TALL * up / 9, 0.0), sun))
    }
}
