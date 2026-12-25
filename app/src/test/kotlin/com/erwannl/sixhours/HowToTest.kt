package com.erwannl.sixhours

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import sixhours.Kind
import sixhours.LEVELS

class HowToTest {
    @Test
    fun `the page in the garden says what a tap does, and fits in its lines`() {
        for (level in LEVELS) {
            val things = level.garden.things
            val words = howTo(things)
            println("${level.title}: $words")
            assertTrue(words.length <= 125, "${words.length} letters: $words")
            assertTrue("Tap a bed for its light" in words)
            assertEquals(things.any { it.movable }, "to turn it" in words, level.title)
        }
        assertEquals("Drag anywhere to move the sun", howTo(emptyList()))
        assertEquals("Tap the shed to turn it. Drag the shed to move it, anywhere else to move the sun", howTo(LEVELS.flatMap { it.garden.things }.filter { it.kind == Kind.SHED && it.movable }))
    }
}
