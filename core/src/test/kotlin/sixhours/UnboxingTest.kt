package sixhours

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** In what order things come to an empty table. */
class UnboxingTest {
    private class Table(val lid: BoxLid?, rise: Double = lid?.rises ?: RISES) {
        val told = mutableListOf<Unboxed>()
        val look = Unboxing(lid, rise) { told += it }

        /** How long it takes until [step], in seconds, if it comes at all. */
        fun until(step: Unboxed): Double {
            var time = 0.0
            while (!look.has(step) && time < 60) {
                look.tick(FRAME)
                time += FRAME
            }
            return time
        }
    }

    private val inOrder = Unboxed.entries.toList()

    @Test
    fun `the box comes first, and stays closed until all is there`() {
        for (first in listOf(true, false)) with(Table(BoxLid(first))) {
            // Nothing before the box, however long that takes.
            repeat(1000) { look.tick(FRAME) }
            assertTrue(told.isEmpty())
            look.boxIsThere()
            repeat((4 / FRAME).toInt()) {
                look.tick(FRAME)
                assertTrue(lid!!.closed)
                assertFalse(look.clears(0.0, 0.0))
                assertEquals(0.0, look.shade(0.0))
            }
            look.allIsThere()
            val lasts = until(Unboxed.STANDS)
            assertEquals(if (first) 1.75 else 1.0, lasts, 0.05)
            assertEquals(inOrder, told)
        }
    }

    @Test
    fun `a box whose garden is there at once is still seen closed`() =
        with(Table(BoxLid(first = true))) {
            look.boxIsThere()
            look.allIsThere()
            assertTrue(until(Unboxed.OPENS) in 0.25..0.35)
        }

    @Test
    fun `a model that never comes does not keep it closed`() =
        with(Table(BoxLid(first = false))) {
            look.boxIsThere()
            assertEquals(LONGEST_CLOSED, until(Unboxed.OPENS), 0.05)
            repeat(200) { look.tick(FRAME) }
            // What is there comes up. Its shade waits for the rest.
            assertTrue(look.clears(4.0, 0.8))
            assertEquals(0.0, look.shade(1.0))
            assertEquals(listOf(Unboxed.BOX, Unboxed.OPENS), told)
            look.allIsThere()
            assertTrue(until(Unboxed.STANDS) < 0.5)
        }

    @Test
    fun `a hand that comes too early is remembered`() =
        with(Table(BoxLid(first = true))) {
            look.boxIsThere()
            look.tick(FRAME)
            assertFalse(look.take())
            look.tick(FRAME)
            assertTrue(lid!!.closed)
            look.allIsThere()
            // Nothing more to wait for.
            assertTrue(until(Unboxed.OPENS) < 0.05)
            assertEquals(1.75, until(Unboxed.STANDS), 0.06)
        }

    @Test
    fun `whoever takes something once all is there has it in the same frame`() =
        with(Table(BoxLid(first = true))) {
            look.boxIsThere()
            look.allIsThere()
            assertTrue(look.take())
            assertTrue(lid!!.open && look.clears(4.0, 1.0))
            assertEquals(1.0, look.shade(1.0))
            assertEquals(inOrder, told)
            assertFalse(look.take())
        }

    @Test
    fun `without a lid nothing rises before all is there`() =
        with(Table(null)) {
            look.boxIsThere()
            repeat(60) { look.tick(FRAME) }
            assertFalse(look.clears(0.0, 0.8))
            look.allIsThere()
            assertEquals(RISES, until(Unboxed.STANDS), 0.05)
            assertEquals(inOrder, told)
        }

    @Test
    fun `without a lid the lawn comes with its garden, and under one it is there`() {
        with(Table(null)) {
            look.boxIsThere()
            repeat(60) { look.tick(FRAME) }
            assertEquals(0.0, look.lawn)
            look.allIsThere()
            val seen = List(45) { look.tick(FRAME).let { look.lawn } }
            assertTrue(seen.first() < 0.05 && seen.zipWithNext().all { (a, b) -> b >= a })
            assertEquals(1.0, seen.last())
        }
        with(Table(BoxLid(first = false))) {
            assertEquals(0.0, look.lawn)
            look.boxIsThere()
            assertEquals(1.0, look.lawn)
        }
        with(Table(null, rise = 0.0)) {
            look.boxIsThere()
            assertEquals(0.0, look.lawn)
            look.allIsThere()
            assertEquals(1.0, look.lawn)
        }
    }

    @Test
    fun `whoever comes back finds everything as it was`() =
        with(Table(null, rise = 0.0)) {
            look.boxIsThere()
            look.allIsThere()
            assertEquals(inOrder, told)
            assertEquals(1.0, look.shade(1.0))
        }

    @Test
    fun `the shade comes with what casts it`() =
        with(Table(BoxLid(first = false))) {
            look.boxIsThere()
            look.allIsThere()
            assertEquals(0.0, look.shade(1.0))
            until(Unboxed.OPENS)
            assertEquals(0.0, look.shade(0.0))
            assertEquals(0.4, look.shade(0.4))
        }

    @Test
    fun `between two lawns each colour goes straight from one to the other`() {
        val bare = intArrayOf(0xFF80C020.toInt())
        val shaded = intArrayOf(0xFF406010.toInt())
        assertEquals(bare[0], between(bare, shaded, 0f)[0])
        assertEquals(0xFF609018.toInt(), between(bare, shaded, 0.5f)[0])
        assertEquals(shaded[0], between(bare, shaded, 1f)[0])
    }

    private companion object {
        const val FRAME = 1 / 60.0
    }
}
