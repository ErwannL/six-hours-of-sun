package sixhours

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull

class SavedTest {
    private val level = LEVELS[1]

    private fun afterSaving(garden: Garden) = restore(save(level, garden))

    @Test
    fun `every level comes back as it opens`() =
        LEVELS.forEach { assertEquals(it to it.garden, restore(save(it, it.garden))) }

    @Test
    fun `what was moved and turned stays there`() {
        val played = level.garden.move("fern", 4.0, -3.0).turn("fence")
        assertNotEquals(level.garden, played)
        assertEquals(level to played, afterSaving(played))
    }

    @Test
    fun `a layout that is not allowed starts the level afresh`() {
        val fence = level.garden["fence"]
        for (bad in listOf(fence.copy(x = 40.0), fence.copy(x = -1.5, z = 3.0), fence.copy(x = Double.NaN))) {
            val garden = Garden(level.garden.things.map { if (it.id == bad.id) bad else it })
            assertEquals(level to level.garden, afterSaving(garden))
        }
    }

    @Test
    fun `text that was cut short starts the level afresh`() {
        val text = save(level, level.garden.move("fern", 4.0, -3.0))
        assertEquals(level to level.garden, restore(text.dropLast(12)))
        assertEquals(level to level.garden, restore(level.title))
    }

    @Test
    fun `a level that is gone, or nothing at all, restores nothing`() {
        assertNull(restore("The old greenhouse\nshed 1.0 1.0 false"))
        assertNull(restore(""))
    }
}
