package sixhours

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class StepAsideTest {
    private fun StepAside.after(seconds: Double, out: Boolean): Double {
        repeat((seconds * 50).toInt()) { tick(0.02, out) }
        return seen
    }

    @Test
    fun `a page goes quickly and comes back softly`() {
        val page = StepAside()
        assertTrue(page.rests(false) && !page.rests(true))
        assertTrue(page.after(0.25, true) in 0.2..0.8)
        assertEquals(0.0, page.after(0.2, true))
        assertTrue(page.rests(true))
        assertEquals(0.0, page.after(0.4, false), "not at once")
        assertTrue(page.after(0.4, false) in 0.2..0.8)
        assertEquals(1.0, page.after(0.6, false))
        assertTrue(page.rests(false))
    }

    @Test
    fun `it does not blink for a tap that trembles`() {
        val page = StepAside()
        assertEquals(1.0, page.after(0.1, true))
        assertEquals(1.0, page.after(2.0, false))
    }

    @Test
    fun `it can begin out of the way`() {
        val page = StepAside(out = true)
        assertTrue(page.rests(true) && page.seen == 0.0)
        assertFalse(page.rests(false))
        assertEquals(1.0, page.after(2.0, false))
    }
}
