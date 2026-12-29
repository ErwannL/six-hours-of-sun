package sixhours

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class InViewTest {
    @Test
    fun `a head sees what is on its right on the right`() {
        val head = Head(Vec(1.0, 1.6, 2.0), 90.0)
        // Turned to the left it looks towards -x, and -z is on its right.
        assertEquals(0.0, head.lookAt(Vec(-3.0, 1.6, 2.0)).side, 1e-9)
        assertEquals(Math.PI / 2, head.lookAt(Vec(1.0, 1.6, -3.0)).side, 1e-9)
        val place = Vec(-2.0, 0.4, 0.5)
        val back = head.placeAt(head.lookAt(place), hypot(3.0, 1.5))
        assertTrue((back - place).let { it dot it } < 1e-18)
    }

    /** Somewhere a bed of [level] can be carried to, with a head that is not quite where it was on arrival. */
    private fun everywhere(check: (Level, Spot, Thing, Head) -> Unit) {
        for (level in LEVELS) {
            val spot = level.arrival(level.garden, Sun(level.place.latitude, level.seasons[0].dayOfYear))
            val random = Random(5)
            for (bed in level.garden.beds.filter { it.movable }) repeat(300) {
                val there = bed.copy(x = random.nextDouble(-4.5, 4.5), z = random.nextDouble(-4.5, 4.5))
                if (!there.leavesRoom(spot)) return@repeat
                check(level, spot, there, Head(Vec(random.nextDouble(-0.2, 0.2), 1.6, random.nextDouble(-0.3, 0.1)), random.nextDouble(-180.0, 180.0), random.nextDouble(-40.0, 20.0)))
            }
        }
    }

    @Test
    fun `the sign of a bed in hand never leaves the view, wherever it is carried and the player looks`() =
        everywhere { level, spot, bed, head ->
            val at = spot.signInHand(bed, head)
            val far = hypot(at.x - head.at.x, at.z - head.at.z)
            val near = maxOf(1.0, 1.45 / far)
            val (side, up) = head.lookAt(at)
            assertTrue(abs(Math.toDegrees(side)) + Math.toDegrees(SIGN_HALF_WIDE * near) <= IN_VIEW + 1e-6, "${level.title}: $bed, $head")
            assertTrue(abs(Math.toDegrees(up) - head.up) + Math.toDegrees(SIGN_HALF_HIGH * near) <= IN_VIEW_UP + 1e-6, "${level.title}: $bed, $head")
        }

    @Test
    fun `and does not hide the bed that the player looks at`() {
        var hidden = 0
        var all = 0
        everywhere { _, spot, bed, head ->
            val foot = spot.around(Vec(bed.x, 0.0, bed.z))
            val to = head.lookAt(foot)
            if (hypot(foot.x - head.at.x, foot.z - head.at.z) < 1.8) return@everywhere
            // Whoever carries it looks at it, more or less.
            val eyes = head.copy(turn = head.turn - Math.toDegrees(to.side) + head.turn % 20, up = Math.toDegrees(to.up) / 2)
            val at = eyes.lookAt(spot.signInHand(bed, eyes))
            val own = Spot(spot.x, spot.z, spot.lookX, spot.lookZ).patchOf(bed)
            val middle = (own.left + own.right) / 2
            val sign = eyes.lookAt(spot.signInHand(bed, eyes)).side - eyes.lookAt(foot).side + middle
            all++
            if (Patch(sign - SIGN_HALF_WIDE, sign + SIGN_HALF_WIDE, at.up - SIGN_HALF_HIGH, at.up + SIGN_HALF_HIGH).overlaps(own)) hidden++
        }
        println("a sign in hand is before its bed in $hidden of $all")
        assertTrue(hidden < all * 0.05, "$hidden of $all")
    }
}
