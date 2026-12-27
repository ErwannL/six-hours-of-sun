package sixhours

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class StretchedTest {
    @Test
    fun `the way of a hand is stretched until it shows its true length`() {
        val emulator = Stretched()
        assertTrue(emulator.isSo)
        emulator.add(0.04, null)
        repeat(100) { emulator.add(0.05, 0.0018) }
        assertTrue(emulator.isSo)
        val hand = Stretched()
        repeat(100) { hand.add(0.002, 0.002) }
        assertFalse(hand.isSo)
        // A thing within arm's reach, pointed at: both are the same, and nothing is far away then.
        val silent = Stretched()
        repeat(100) { silent.add(0.05, null) }
        assertTrue(silent.isSo)
    }
}
