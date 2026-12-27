package com.erwannl.sixhours

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import sixhours.LEVELS

/** What waits while Android has little memory left, and how much of it one more model takes. */
class MemoryTest {
    @Test
    fun `the largest model still fits when memory is not short`() {
        val names =
            (LEVELS.flatMap { it.garden.things.atFullSize(it.place) } + GUESTS + MEADOW).distinct()
        for (name in names) {
            // Its file, its pictures in the headset, and once more the largest of them where it is unpacked.
            val size = File("src/main/assets/models/$name.glb").length() + ModelFile(name).pictureBytes * 3 / 2
            assertTrue(size < ONE_MORE_MODEL, "$name takes $size")
        }
    }

    @Test
    fun `memory is short before Android begins to close apps`() {
        val threshold = 220_000_000L
        assertTrue(isShort(threshold, threshold))
        assertTrue(isShort(threshold + ONE_MORE_MODEL - 1, threshold))
        assertFalse(isShort(threshold + ONE_MORE_MODEL, threshold))
    }

    @Test
    fun `it waits before Android runs out of swap`() {
        val lines = listOf("MemTotal:        4026532 kB", "SwapCached:         1200 kB", "SwapTotal:       3006364 kB", "SwapFree:         216012 kB")
        val (all, free) = swapIn(lines)
        assertEquals(3006364L to 216012L, all to free)
        assertTrue(isSwapShort(all, free))
        assertFalse(isSwapShort(all, all / 4))
        // A headset without swap, or one that does not tell.
        assertFalse(isSwapShort(0, 0))
        assertEquals(0L to 0L, swapIn(emptyList()))
    }

    @Test
    fun `the twins that a table gives back take less than the pictures that come for them`() {
        for (level in LEVELS) {
            val names = level.garden.things.atFullSize(level.place)
            // The land and the border are only seen from inside the garden, and have no twin.
            val twins = (names - level.place.country - level.place.border).sumOf { ModelFile("table/$it").pictureBytes }
            val large = names.sumOf { ModelFile(it).pictureBytes }
            println("${level.title}: ${twins / 1_000_000} MB of twins go one by one, while ${large / 1_000_000} MB come")
            assertTrue(twins < large)
        }
    }

    @Test
    fun `right after the headset was switched on the app stays small`() {
        assertTrue(isJustStarted(35_000))
        assertFalse(isJustStarted(95_000))
    }
}
