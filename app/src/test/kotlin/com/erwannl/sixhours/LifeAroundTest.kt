package com.erwannl.sixhours

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import sixhours.LANDMARKS
import sixhours.PLOT

/** What grows around the plot and who comes by, in each of the six places: models/borders.py and models/visitors.py. */
class LifeAroundTest {
    private val sways = (0 until 12).map { "plants_$it" } + "plants_lawn"

    @Test
    fun `every border has its groups for the wind and nothing else`() {
        for (place in LANDMARKS) {
            val names = ModelFile(place.border).parts.map { it.name }
            assertEquals((sways + "still" + listOf("foot_house", "foot_shed", "foot_fence", "foot_tree")).sorted(), names.sorted(), place.label)
        }
    }

    /** The rules know none of it. So on the plot it is lower than the frame of a bed, and beyond it a person can wade through. */
    @Test
    fun `no plant is in the way or hides the sun`() {
        for (place in LANDMARKS) {
            val file = ModelFile(place.border)
            assertTrue(file.corners("plants_lawn").all { (_, y, _) -> y < 0.29f }, place.label)
            assertTrue(file.corners("still").filter { (x, _, z) -> maxOf(abs(x), abs(z)) < PLOT / 2 }.all { (_, y, _) -> y < 0.12f }, place.label)
            val tallest = sways.maxOf { group -> file.corners(group).maxOf { it.second } }
            println("${place.label}: ${file.triangles} triangles, the tallest plant ${"%.2f".format(tallest)} m, ${file.pictureBytes / 1000} kB of pictures")
            assertTrue(tallest < 2.0f, "${place.label}: $tallest")
            assertTrue(file.pictureBytes < 3_000_000)
            assertEquals(1, file.materials)
        }
    }

    @Test
    fun `every visitor has two wings and costs next to nothing`() {
        for (place in LANDMARKS) {
            val file = ModelFile(place.visitor)
            val names = file.parts.map { it.name }.toSet()
            assertTrue(setOf("body", "wing_left", "wing_right").all { it in names }, "${place.label}: $names")
            assertTrue(names.all { it in setOf("body", "wing_left", "wing_right", "tip_left", "tip_right") }, "${place.label}: $names")
            assertTrue(file.triangles < 1_700, "${place.label}: ${file.triangles}")
            assertTrue(file.pictureBytes < 800_000)
        }
    }
}
