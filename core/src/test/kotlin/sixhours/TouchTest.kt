package sixhours

import kotlin.math.sqrt
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TouchTest {
    /** A second of a hand that is held still at 90 frames, never more than [noise] metres from its place. */
    private fun trembling(noise: Double, random: Random): List<Vec> {
        val places = List(90) { Vec(random.nextDouble(-1.0, 1.0), random.nextDouble(-1.0, 1.0), random.nextDouble(-1.0, 1.0)).unit() * noise }
        return places.zipWithNext { a, b -> b - a }
    }

    @Test
    fun `a hand that trembles for a second still taps`() {
        for (trembles in listOf(0.006, 0.009)) for (seed in 0..50) for (noise in listOf(0.001, 0.002)) {
            val steps = trembling(noise, Random(seed))
            // What made it a drag before: the way it makes is long.
            assertTrue(steps.sumOf { sqrt(it dot it) } > 0.03)
            val hand = TapOrDrag(trembles)
            steps.forEach(hand::add)
            assertFalse(hand.isDrag, "$noise, $seed: ${hand.farthest}")
        }
    }

    @Test
    fun `a centimetre is a drag, in one step or in many, also with a tremble`() {
        for (trembles in listOf(0.006, 0.009)) {
            assertTrue(TapOrDrag(trembles).apply { add(Vec(0.0, 0.01, 0.0)) }.isDrag)
            val hand = TapOrDrag(trembles)
            trembling(0.001, Random(1)).forEach { hand.add(it + Vec(0.012 / 89, 0.0, 0.0)) }
            assertTrue(hand.isDrag)
        }
    }

    @Test
    fun `a drag that comes back stays one until the next begins`() {
        val hand = TapOrDrag(0.006)
        repeat(10) { hand.add(Vec(0.002, 0.0, 0.0)) }
        repeat(10) { hand.add(Vec(-0.002, 0.0, 0.0)) }
        assertTrue(hand.isDrag)
        assertEquals(0.02, hand.farthest, 1e-9)
        hand.begin()
        assertFalse(hand.isDrag)
        assertEquals(0.0, hand.farthest)
    }

    @Test
    fun `what is far away trembles more, and what is near no less`() {
        // Three metres away it sweeps 3.3 times as far as the hand.
        assertFalse(TapOrDrag(0.009).apply { add(Vec(0.025, 0.0, 0.0), 3 / 0.9) }.isDrag)
        assertTrue(TapOrDrag(0.009).apply { add(Vec(0.035, 0.0, 0.0), 3 / 0.9) }.isDrag)
        assertFalse(TapOrDrag(0.009).apply { add(Vec(0.008, 0.0, 0.0), 0.5) }.isDrag)
    }

    private val house = Thing("house", Kind.HOUSE, 0.0, 0.0)
    private val shed = Thing("shed", Kind.SHED, 0.0, 3.5, movable = true)
    private val stands = listOf(0.0, 90.0, 180.0, 270.0, 30.0).map { Stand(TIPPED, it) }

    /** Where a look at [at] that nothing stops ends on the lawn, from halfway between [EYES]. */
    private fun lawnBehind(at: Vec, stand: Stand): Vec {
        val eye = stand.eye * (1 / METRE_ON_TABLE)
        return eye + (at - eye) * (eye.y / (eye.y - at.y))
    }

    @Test
    fun `whoever points at the wall of a house means the house, from every side`() {
        for (stand in stands) {
            val garden = Garden(listOf(house))
            assertEquals(house, garden.fixedUnder(lawnBehind(Vec(0.0, 1.0, 0.0), stand), stand))
            // The lawn before it and far beside it is only the lawn.
            val before = stand.eye.let { Vec(it.x, 0.0, it.z).unit() * 4.2 }
            assertEquals(null, garden.fixedUnder(before, stand), "$stand")
        }
    }

    @Test
    fun `the lawn behind a thing that can be moved means nothing`() {
        for (stand in stands) assertEquals(null, Garden(listOf(shed)).fixedUnder(lawnBehind(Vec(0.0, 1.0, 3.5), stand), stand))
    }

    @Test
    fun `the nearer of two things is meant, and a bed that is dug in too`() {
        val stand = Stand(TIPPED, 0.0)
        val bed = Thing("bed", Kind.BED, 0.0, 3.0, crop = Crop.TOMATO)
        val garden = Garden(listOf(house, bed))
        assertEquals(bed, garden.fixedUnder(Vec(0.0, 0.0, 3.0), stand))
        assertEquals(house, garden.fixedUnder(lawnBehind(Vec(0.0, 2.0, 0.0), stand), stand))
        val tree = Thing("tree", Kind.TREE, 0.0, 0.0)
        assertEquals(tree, Garden(listOf(tree)).fixedUnder(lawnBehind(Vec(0.0, Thing.CROWN_HEIGHT, 0.0), stand), stand))
    }

    @Test
    fun `a house turns less than a bed when it nods`() {
        assertEquals(1.5, house.nods(0.08), 0.1)
        assertTrue(Thing("bed", Kind.BED, 0.0, 0.0).nods(0.08) in 5.0..7.0)
    }

    @Test
    fun `a hand that points at the cat means him, unless something stands before him`() {
        val cat = Vec(1.0, 0.0, 2.0)
        val eye = Vec(0.0, 1.6, 6.0)
        val lawn = Garden(emptyList())
        fun past(at: Vec) = eye + (at - eye) * 1.3
        assertTrue(lawn.catUnder(past(cat), eye, cat, 1.0))
        // A finger that stops at his back.
        assertTrue(lawn.catUnder(cat + Vec(0.0, 0.2, 0.0), eye, cat, 1.0))
        assertTrue(!lawn.catUnder(cat + Vec(0.0, 0.9, 0.3), eye, cat, 1.0))
        assertTrue(!lawn.catUnder(past(cat + Vec(0.8, 0.0, 0.0)), eye, cat, 1.0))
        // He is not behind the player.
        assertTrue(!lawn.catUnder(eye * 2.0 - cat, eye, cat, 1.0))
        val shed = Thing("shed", Kind.SHED, 0.5, 4.0)
        assertTrue(!Garden(listOf(shed)).catUnder(past(cat), eye, cat, 1.0))
        assertTrue(Garden(listOf(Thing("shed", Kind.SHED, 2.0, -1.0))).catUnder(past(cat), eye, cat, 1.0))
        for (stand in stands) assertTrue(lawn.catUnder(cat, stand, cat, 1.7), "$stand")
    }
}
