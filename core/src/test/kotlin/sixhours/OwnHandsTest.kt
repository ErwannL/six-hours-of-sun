package sixhours

import kotlin.math.abs
import kotlin.math.sqrt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class OwnHandsTest {
    private val still = Figure(Vec(1.0, 0.0, 2.0), 0.0, 1.0, 1.0)
    private val step = 1 / 72.0

    private fun long(v: Vec) = sqrt(v dot v)

    /** An open hand with its wrist [at] a place, that points up, its thumb towards +x. */
    private fun hand(at: Vec): List<Vec> =
        listOf(at) + listOf(Vec(0.03, 0.02, 0.0), Vec(0.055, 0.05, 0.0), Vec(0.075, 0.09, 0.0)) .map { at + it } +
            (0 until 4).flatMap { f -> listOf(0.09, 0.13, 0.18).map { at + Vec(0.036 - 0.024 * f, it, 0.0) } }

    /** What the quaternion makes of [v]. */
    private fun ArmPiece.turns(v: Vec): Vec {
        val q = Vec(turned[0], turned[1], turned[2])
        val t = (q.cross(v)) * 2.0
        return v + t * turned[3] + q.cross(t)
    }

    private fun ArmPiece.ends() = turns(Vec(0.0, long / 2, 0.0)).let { at - it to at + it }

    private fun OwnArm.wait(seconds: Double, figure: Figure = still, seen: List<Vec>? = null, each: (List<ArmPiece>?) -> Unit = {}): List<ArmPiece>? {
        var last: List<ArmPiece>? = null
        repeat((seconds / step).toInt()) { last = tick(figure, seen, step).also(each) }
        return last
    }

    @Test
    fun `an arm that nobody sees is the one of the body, and costs nothing`() {
        for (left in listOf(true, false)) {
            val arm = OwnArm(left)
            arm.wait(2.0) { assertNull(it) }
            assertNull(arm.palm)
            assertNull(arm.tick(null, hand(Vec(1.3, 1.4, 2.4)), step))
        }
    }

    @Test
    fun `the arm does what the real one does, wherever the player stands and however tall they are`() {
        for (high in listOf(0.7, 1.0, 1.12)) for (turn in listOf(0.0, 70.0, -160.0)) for (left in listOf(true, false)) {
            val figure = Figure(Vec(-2.0, 0.0, 1.0), turn, (1 + high) / 2, high)
            val side = if (left) 1 else -1
            val ahead = Math.toRadians(turn).let { Vec(kotlin.math.sin(it), 0.0, kotlin.math.cos(it)) }
            val aside = Vec(ahead.z, 0.0, -ahead.x) * (0.25 * side)
            val seen = hand(figure.at + ahead * (0.35 * high) + aside + Vec(0.0, 1.45 * high, 0.0))
            val arm = OwnArm(left)
            val pieces = assertNotNull(arm.wait(1.0, figure, seen))
            assertEquals(ARM_PIECES, pieces.size)
            // The forearm ends at the wrist, and the fingers at their tips, half of their thickness further on.
            assertEquals(0.0, long(pieces[1].ends().second - seen[0]), 0.023)
            for (finger in 0 until 5) assertEquals(0.0, long(pieces[4 + 2 * finger].ends().second - seen[3 + 3 * finger]), 0.01)
            // The upper arm begins at a shoulder on the right side, and the elbow lies below both.
            val shoulder = pieces[0].ends().first
            assertTrue((shoulder - figure.at) dot aside > 0)
            assertTrue(shoulder.y in 1.3 * high..1.5 * high)
            assertTrue(pieces[0].ends().second.y < shoulder.y)
            // The palm is as wide as the hand, and flat.
            assertEquals(0.099, pieces[2].wide, 0.002)
            assertTrue(abs(pieces[2].turns(Vec(1.0, 0.0, 0.0)).x) > 0.99 && pieces[2].deep < 0.05)
            assertEquals(0.0, long(assertNotNull(arm.palm) - (seen[0] + seen[4] + seen[13]) * (1 / 3.0)), 1e-9)
        }
    }

    @Test
    fun `it leaves the side and goes back to it without a jump, also when a hand comes and goes`() {
        val arm = OwnArm(true)
        val far = hand(Vec(1.3, 1.75, 2.3))
        val near = hand(Vec(1.4, 1.2, 2.45))
        val places = mutableListOf<List<Vec>>()
        fun watch(seconds: Double, seen: List<Vec>?) = arm.wait(seconds, seen = seen) { now -> now?.let { all -> places += all.map { it.at } } }
        watch(0.01, null)
        watch(0.5, far)
        watch(0.1, null)
        watch(0.3, near)
        watch(0.27, null)
        watch(0.1, far)
        assertNull(watch(HAND_BLINKS + ARM_COMES + 0.1, null))
        for ((a, b) in places.zipWithNext()) for (i in a.indices) assertTrue(long(b[i] - a[i]) < 0.075, "$i goes ${long(b[i] - a[i])} m in a frame")
        // At both ends it hangs as the arm of the body does: core has the same places as models/player.py.
        for (all in listOf(places.first(), places.last())) {
            assertTrue(all[2].y in 0.76..0.86 && all[2].x - still.at.x in 0.27..0.31, "${all[2]}")
        }
    }

    @Test
    fun `what cannot be a hand of the player is none`() {
        val good = hand(Vec(1.3, 1.4, 2.4))
        val strange = listOf(
            List(HAND_POINTS) { Vec(0.0, 0.0, 0.0) },
            good.map { it + Vec(1.5, 0.0, 0.0) },
            good.map { Vec(it.x, Double.NaN, it.z) },
            List(HAND_POINTS) { Vec(1.3, 1.4, 2.4) },
            good.drop(1),
        )
        for (seen in strange) OwnArm(true).wait(1.0, seen = seen) { assertNull(it) }
    }

    @Test
    fun `under a low sun the hands get smaller with the body`() {
        val half = Figure(still.at, 0.0, 0.5, 0.5, 0.5)
        val seen = hand(Vec(1.3, 1.4, 2.4))
        val whole = OwnArm(true).wait(1.0, seen = seen)!!
        val small = OwnArm(true).wait(1.0, half, seen)!!
        for ((a, b) in whole zip small) {
            assertEquals(0.0, long((a.at - still.at) * 0.5 - (b.at - still.at)), 1e-9)
            assertEquals(a.long / 2, b.long, 1e-9)
            assertEquals(a.wide / 2, b.wide, 1e-9)
        }
    }

    @Test
    fun `an elbow keeps the length of both halves, and a long reach stretches them`() {
        val shoulder = Vec(0.0, 1.4, 0.0)
        for (wrist in listOf(Vec(0.1, 1.5, 0.3), Vec(0.0, 0.9, 0.1), Vec(0.3, 1.8, -0.1), Vec(0.02, 1.4, 0.05))) {
            val at = elbow(shoulder, wrist, Vec(0.5, -1.0, -0.3))
            assertEquals(0.30, long(at - shoulder), 1e-9)
            assertTrue(at.y < 1.75)
            if (long(wrist - shoulder) > 0.04) assertEquals(0.27, long(at - wrist), 1e-6)
        }
        val straight = elbow(shoulder, Vec(0.0, 1.4, 0.8), Vec(0.0, -1.0, 0.0))
        assertEquals(0.8 * 0.30 / 0.57, straight.z, 1e-9)
    }

    private val bed = Thing("a", Kind.BED, 0.0, 0.0, crop = Crop.TOMATO)
    private val noon = Vec(0.0, 0.8, 0.6)

    /** A palm so high, whose shadow falls in the middle of the bed. */
    private fun over(sun: Vec, high: Double) = Vec(0.0, 0.4, 0.0) + sun * ((high - 0.4) / sun.y)

    @Test
    fun `a hand between the sun and a bed takes its light, and only then`() {
        val garden = Garden(listOf(bed))
        val eyes = Vec(0.0, 1.6, 1.6)
        assertEquals("a", garden.bedUnderHand(over(noon, 1.4), eyes, noon)?.id)
        // Beside it, below the waist, at night, and where the shadow is far away.
        assertNull(garden.bedUnderHand(over(noon, 1.4) + Vec(0.9, 0.0, 0.0), eyes, noon))
        assertNull(garden.bedUnderHand(over(noon, 0.7), eyes, noon))
        assertNull(garden.bedUnderHand(over(noon, 1.4), eyes, Vec(0.0, -0.6, 0.8)))
        val low = Vec(0.0, 0.1, sqrt(0.99))
        assertNull(garden.bedUnderHand(over(low, 1.4), eyes, low))
        // A house has taken it already: nothing is left for a hand.
        val house = Thing("h", Kind.HOUSE, 0.0, 3.0)
        assertNull(Garden(listOf(bed, house)).bedUnderHand(over(noon, 1.4), eyes, noon))
        // The rules do not know hands.
        assertTrue(garden.isLit(Vec(0.0, 0.0, 0.0), noon))
    }

    @Test
    fun `a hand that only passes takes nothing, and one that trembles takes it once`() {
        val thief = HandThief()
        fun wait(seconds: Double, on: String?): Int = (0 until (seconds / step).toInt()).count { thief.tick(on, step) }
        assertEquals(0, wait(0.8, "a"))
        assertEquals(0, wait(0.1, null))
        assertEquals(0, wait(0.8, "a"))
        assertNull(thief.bed)
        assertEquals(1, wait(0.4, "a"))
        assertEquals("a", thief.bed)
        assertEquals(0, wait(0.2, null) + wait(1.0, "a") + wait(0.3, null) + wait(1.0, "a"))
        // To another bed: the first is free again before the next one is taken.
        assertEquals(1, wait(0.5, "b"))
        assertNull(thief.bed)
        assertEquals(1, wait(1.1, "b"))
        assertEquals("b", thief.bed)
        assertEquals(1, wait(0.5, null))
        assertFalse(thief.tick(null, step))
    }
}
