package com.erwannl.sixhours

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import sixhours.Kind
import sixhours.LEVELS

/** What a garden on the table costs the headset, and what it takes to load the first one. */
class TableCostTest {
    private val known = mutableMapOf<String, ModelFile>()

    private fun file(name: String) = known.getOrPut(name) { ModelFile(name) }

    @Test
    fun `a garden on the table stays cheap to draw`() {
        for (level in LEVELS) {
            val things =
                level.garden.things.flatMap {
                    when (it.kind) {
                        Kind.HOUSE -> file(level.place.house).parts
                        // The heavier of the two moods: only one of them is ever drawn.
                        Kind.BED -> file("bed").parts + listOf(file(it.crop!!.model), file("${it.crop!!.model}_sad")).maxBy { f -> f.triangles }.parts
                        else -> file(it.kind.name.lowercase()).parts
                    }
                }
            val animals = file("robin").parts + List(3) { file("bee").parts }.flatten() + file("cat").parts + file("hedgehog").parts
            val lawn = file("lawn").parts
            val plot = file("plot").parts
            val small = file("cat").parts + file("hedgehog").parts
            val shadows = things + plot + small
            // The hand of light is only there in the first garden, in one shape at a time.
            val hand = if (level == LEVELS[0]) file("hand").parts.take(1) else emptyList()
            // The pale shape of a hint: at most the heaviest of what can be moved.
            val pale = level.garden.things.filter { it.movable }.map { palePartsOf(it, plants = true, ::file) }.maxBy { all -> all.sumOf { it.triangles } }
            val drawn = things + animals + lawn + plot + hand + pale
            val triangles = drawn.sumOf { it.triangles }
            println(
                "${level.title}: ${drawn.size} meshes and ${shadows.size} again for shadows, $triangles triangles " +
                    "(things ${things.sumOf { it.triangles }}, lawn ${lawn.sumOf { it.triangles }}) and ${shadows.sumOf { it.triangles }} again"
            )
            assertTrue(drawn.size + shadows.size < 130, "${level.title}: ${drawn.size} + ${shadows.size}")
            assertTrue(triangles < 260_000, "${level.title}: $triangles")
        }
    }

    @Test
    fun `the first table asks for few pictures, and for the same shapes as the full-size garden`() {
        for (level in LEVELS) {
            val names = level.garden.things.flatMap { modelsOf(it, level.place) }.toSet()
            val size = listOf("plot", "lawn").sumOf { file(it).pictureBytes } + names.sumOf { file("table/$it").pictureBytes }
            println("${level.title}: ${size / 1_000_000} MB of pictures on the first table")
            assertTrue(size < 46_000_000, "${level.title}: $size")
            for (name in names) {
                assertEquals(file(name).parts.map { Triple(it.name, it.triangles, it.points) }, file("table/$name").parts.map { Triple(it.name, it.triangles, it.points) }, name)
            }
        }
    }

    @Test
    fun `the hand of light can open and close, and needs no picture`() {
        val hand = file("hand")
        assertEquals(setOf("open", "pinch"), hand.parts.map { it.name }.toSet())
        assertEquals(0, hand.pictureBytes)
        assertTrue(hand.triangles < 8_000)
    }

    @Test
    fun `a bed first shows its own mood`() {
        val bed = LEVELS[0].garden.beds[0]
        assertEquals(listOf("bed", "tomato"), modelsOf(bed, LEVELS[0].place, happy = true))
        assertEquals(listOf("bed", "tomato_sad"), modelsOf(bed, LEVELS[0].place, happy = false))
        assertEquals(listOf("bed", "tomato", "tomato_sad"), modelsOf(bed, LEVELS[0].place))
    }

    @Test
    fun `the pictures of a garden stay small enough to unpack`() {
        for (level in LEVELS) {
            val names = (listOf("plot", "lawn") + level.garden.things.flatMap { modelsOf(it, level.place) }).toSet()
            val size = names.sumOf { file(it).pictureBytes }
            println("${level.title}: pictures ${size / 1_000_000} MB in ${names.size} files")
            assertTrue(size < 135_000_000, "${level.title}: $size")
        }
    }
}
