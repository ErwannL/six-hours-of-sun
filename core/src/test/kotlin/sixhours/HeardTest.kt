package sixhours

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class HeardTest {
    @Test
    fun `the music goes first, then the garden, and then everything is back`() {
        val round = generateSequence(Heard.EVERYTHING) { it.next }.take(4).toList()
        assertEquals(listOf(Heard.EVERYTHING, Heard.GARDEN, Heard.NOTHING, Heard.EVERYTHING), round)
        assertTrue(Heard.GARDEN.sounds)
        assertFalse(Heard.GARDEN.music)
    }

    @Test
    fun `whoever had muted an older version of the game still hears nothing`() {
        assertEquals(Heard.NOTHING, Heard.of(null, any = false))
        assertEquals(Heard.EVERYTHING, Heard.of(null, any = true))
        assertEquals(Heard.EVERYTHING, Heard.of("something newer", any = true))
    }

    @Test
    fun `what was chosen comes back`() {
        for (heard in Heard.entries) for (any in listOf(true, false)) assertEquals(heard, Heard.of(heard.name, any))
    }
}
