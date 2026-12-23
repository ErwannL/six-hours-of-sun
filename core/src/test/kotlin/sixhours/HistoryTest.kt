package sixhours

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class HistoryTest {
    private val start = Garden(listOf(Thing("shed", Kind.SHED, 0.0, 0.0, movable = true)))

    private fun History.dragged(vararg xs: Double) =
        xs.fold(grab()) { h, x -> h.change(h.garden.move("shed", x, 0.0)) }.release()

    @Test
    fun `a whole drag is one change`() {
        val dragged = History(start).dragged(1.0, 2.0, 3.0)
        assertEquals(3.0, dragged.garden["shed"].x)
        assertEquals(start, dragged.undo().garden)
        assertFalse(dragged.undo().canUndo)
    }

    @Test
    fun `changes come back one at a time, the last one first`() {
        val moved = History(start).dragged(2.0)
        val turned = moved.change(moved.garden.turn("shed"))
        assertEquals(moved.garden, turned.undo().garden)
        assertEquals(start, turned.undo().undo().garden)
    }

    @Test
    fun `putting the garden back can be undone too`() {
        val moved = History(start).dragged(2.0)
        assertEquals(moved.garden, moved.change(start).undo().garden)
    }

    @Test
    fun `a drag that ends where it began is not a change`() =
        assertFalse(History(start).dragged(1.0, 0.0).canUndo)

    @Test
    fun `a move against the edge is not a change`() {
        val edge = History(start).dragged(9.0)
        assertEquals(start, edge.dragged(9.0).undo().garden)
    }

    @Test
    fun `undo with nothing to undo leaves the garden alone`() =
        assertEquals(start, History(start).undo().garden)

    @Test
    fun `a very long game forgets its oldest changes and nothing else`() {
        var h = History(start)
        repeat(60) { h = h.dragged(if (it % 2 == 0) 1.0 else 2.0) }
        repeat(50) { h = h.undo() }
        assertFalse(h.canUndo)
    }
}
