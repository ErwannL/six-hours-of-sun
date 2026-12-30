package sixhours

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BoxLidTest {
    private fun BoxLid.film(each: (BoxLid) -> Unit) {
        while (!open) {
            each(this)
            tick(1 / 60.0)
        }
    }

    @Test
    fun `a closed lid covers the garden without a gap`() {
        val lid = BoxLid(first = true)
        val half = HALF_LID / LID_BOARDS / 2
        var end = 0.0
        for (i in 0 until LID_BOARDS) lid.board(i)!!.let {
            assertEquals(0.0, it.tilt, 1e-9)
            assertEquals(end, it.x - half, 1e-9)
            end = it.x + half
        }
        assertEquals(HALF_LID, end, 1e-9)
        assertFalse(lid.clears(0.0, 0.5))
    }

    @Test
    fun `the first time it is seen closed, and later it is short`() {
        assertTrue(BoxLid(first = true).lasts <= 1.75)
        assertTrue(BoxLid(first = false).lasts <= 1.0)
        val lid = BoxLid(first = true)
        lid.tick(0.2)
        assertFalse(lid.moves)
        lid.tick(0.2)
        assertTrue(lid.moves)
    }

    @Test
    fun `each board goes down inside the box, and never through its wood`() {
        for (first in listOf(true, false)) BoxLid(first).film { lid ->
            for (i in 0 until LID_BOARDS) lid.board(i)?.let {
                val half = HALF_LID / LID_BOARDS / 2
                val a = Math.toRadians(it.tilt)
                for (s in listOf(-1, 1)) {
                    val x = it.x + s * half * cos(a)
                    val y = it.y + s * half * sin(a)
                    // The wood begins at 5.1 and ends a hand below the lawn. The bottom is at -1.38.
                    assertTrue(x < 5.1 - BOARD_THICK / 2 + 0.01, "a board in the wood at $x")
                    assertTrue(y > -TRAY_DEEP, "a board through the bottom at $y")
                }
            }
        }
    }

    @Test
    fun `no board runs into the next, and none jumps`() {
        BoxLid(first = false).film { lid ->
            val ends = (0 until LID_BOARDS).mapNotNull(lid::board).map { it.x - cos(Math.toRadians(it.tilt)) * HALF_LID / LID_BOARDS / 2 to it.x + cos(Math.toRadians(it.tilt)) * HALF_LID / LID_BOARDS / 2 }
            for ((a, b) in ends zip ends.drop(1)) assertTrue(b.first > a.second - 0.03, "$a is in $b")
        }
        val lid = BoxLid(first = true)
        var before = List(LID_BOARDS) { lid.board(it) }
        lid.film {
            val now = List(LID_BOARDS) { i -> it.board(i) }
            for ((a, b) in before zip now) if (a != null && b != null) assertTrue(abs(a.x - b.x) + abs(a.y - b.y) < 0.3, "from $a to $b")
            // Once a board is gone it stays away, and only from far below the lawn.
            for ((a, b) in before zip now) if (a == null) assertNull(b) else if (b == null) assertTrue(a.y < -0.45, "gone from $a")
            before = now
        }
    }

    @Test
    fun `the garden comes up from the middle, and all of it is there in the end`() {
        val lid = BoxLid(first = true)
        val came = mutableListOf<Double>()
        lid.film { for (x in listOf(0.0, 2.0, -4.0)) if (x !in came && it.clears(x, 0.75)) came += x }
        assertEquals(listOf(0.0, 2.0), came.take(2))
        assertTrue(lid.clears(-4.5, 3.0))
    }

    @Test
    fun `whoever takes something has the open garden in the same frame`() {
        val lid = BoxLid(first = true)
        lid.tick(0.1)
        assertNotNull(lid.board(0))
        lid.openAtOnce()
        assertTrue(lid.open)
        assertTrue((0 until LID_BOARDS).all { lid.board(it) == null })
        assertTrue(lid.clears(4.0, 1.0))
    }
}
