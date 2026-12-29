package com.erwannl.sixhours

import androidx.compose.ui.graphics.luminance
import kotlin.math.sqrt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import sixhours.DOTS_PER_METRE
import sixhours.EASEL_AT
import sixhours.EYE
import sixhours.LARGER
import sixhours.PANEL_AT
import sixhours.PANEL_LARGER
import sixhours.SIGN
import sixhours.METRE_ON_TABLE

/** The height of a capital, as a part of the size of its letters. */
private const val CAPITALS = 0.71

/** What is read beside the table and on it, from where the player's eyes are when it opens. */
class ReadingTest {
    private val away = (PANEL_AT - EASEL_AT - EYE).let { sqrt(it dot it) }
    private val dot = PANEL_LARGER / DOTS_PER_METRE / away

    @Test
    fun `the page is read without leaning towards it`() {
        assertTrue(Math.toDegrees(22 * CAPITALS * dot) >= 0.6, "its labels")
        assertTrue(BODY * dot >= 0.019, "its sentences")
        assertTrue(Math.toDegrees(58 * dot) >= 2.48, "its lowest buttons")
        // A little further than the page, as the back of the plot is.
        val far = sqrt(EYE dot EYE) + 0.1
        assertTrue(Math.toDegrees(25 * LARGER / 1360 * CAPITALS / far) >= 0.58, "the names of the thieves")
        assertTrue(Math.toDegrees(SIGN * METRE_ON_TABLE * 0.205 * CAPITALS / far) >= 0.58, "the hours on the sign of a bed")
    }

    @Test
    fun `every ink is dark enough for its paper`() {
        val papers = listOf(Paper, PaperLight, PaperDeep, LeafPale)
        for (ink in listOf(Ink, InkSoft, BrassInk, Leaf, Rust, ShadeInk, Night)) for (paper in papers) {
            val contrast = (paper.luminance() + 0.05) / (ink.luminance() + 0.05)
            assertTrue(contrast >= 4.5, "$ink on $paper: $contrast")
        }
        assertTrue((PaperLight.luminance() + 0.05) / (Leaf.luminance() + 0.05) >= 4.5)
    }

    @Test
    fun `no colour is needed to know how a bed is`() {
        assertEquals(Mood.entries.size, Mood.entries.map { it.words }.toSet().size)
        assertEquals(Mood.entries.size, Mood.entries.map { it.drawing }.toSet().size)
    }
}
