package com.erwannl.sixhours

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking

/** What the table says of its evening, and what the system says of the app, in every order it may come. */
class EveningToldTest {
    private var now = 1_000_000_000_000L
    private val told = EveningTold { now }

    @Test
    fun `an old table that goes late takes nothing from the new one`() {
        told.begins("old")
        told.says("old", 1.0, 1.0, 1.0)
        // Opened from its icon again: the new table stands before the system has taken the old one apart.
        told.begins("new")
        told.says("new", 1.0, 0.4, 1.0)
        told.says("old", 0.0, 0.0, 1.0)
        assertEquals(0.4, told.evening)
        told.ends("old")
        assertTrue(told.ready && told.heard && told.near && told.dusky)
        assertEquals(0.4, told.evening)
        told.ends("new")
        assertFalse(told.ready || told.heard || told.near || told.dusky)
        assertEquals(0.0, told.evening)
    }

    @Test
    fun `a table that goes or falls silent leaves nobody in its dusk`() {
        assertFalse(told.heard)
        told.begins("table")
        assertFalse(told.heard, "it has said nothing yet")
        told.says("table", 1.0, 1.0, 1.0)
        now += 600_000_000
        assertTrue(told.heard, "a long frame")
        now += 200_000_000
        assertFalse(told.heard)
        told.says("table", 1.0, 1.0, 1.0)
        assertTrue(told.heard)
        told.ends("table")
        assertFalse(told.heard)
    }

    @Test
    fun `a stage without frames is found out within about a second, and only while it is wanted`() {
        repeat(200) { assertFalse(told.stands(1 / 60.0, wanted = true)).also { told.drawn() } }
        repeat(200) { assertFalse(told.stands(1 / 60.0, wanted = false)) }
        val frames = generateSequence { told.stands(1 / 60.0, wanted = true) }.indexOfFirst { it }
        assertTrue(frames in 55..65, "$frames")
    }

    private fun seen(story: suspend PartsSeen<String>.() -> Unit) = runBlocking {
        PartsSeen<String>(this, between = 20).story()
        coroutineContext.cancelChildren()
    }

    private val PartsSeen<String>.away
        get() = hidden || paused

    @Test
    fun `whichever part goes first, whoever comes back is there again`() {
        val leave: List<PartsSeen<String>.() -> Unit> =
            listOf({ paused("table") }, { stopped("table") }, { paused("stage") }, { stopped("stage") }, { gone("stage") })
        for (order in listOf(listOf(0, 1, 2, 3, 4), listOf(2, 3, 4, 0, 1), listOf(2, 0, 3, 4, 1), listOf(0, 2, 1, 3, 4), listOf(4, 0, 1), listOf(0, 1, 4), listOf(0, 4, 1))) seen {
            for (part in listOf("table", "stage")) started(part).also { resumed(part) }
            assertFalse(away)
            for (step in order) leave[step](this)
            assertTrue(hidden, "$order")
            delay(50)
            assertTrue(paused, "$order")
            // Back on show, but without the focus.
            started("table")
            assertFalse(away, "$order")
            delay(50)
            assertFalse(away, "$order")
        }
    }

    @Test
    fun `behind a question of the system the dusk goes, and a hand on the garden brings it back`() = seen {
        started("table")
        resumed("table")
        paused("table")
        assertFalse(paused, "only on the way from one part to the next")
        delay(50)
        assertTrue(paused)
        assertFalse(hidden)
        touched()
        assertFalse(away)
        stopped("table")
        assertTrue(hidden)
    }

    @Test
    fun `from one part to the next nobody has left`() = seen {
        started("table")
        resumed("table")
        started("stage")
        paused("table")
        resumed("stage")
        delay(50)
        assertFalse(away)
        paused("stage")
        resumed("table")
        delay(50)
        assertFalse(away)
        stopped("stage")
        assertFalse(away)
    }
}
