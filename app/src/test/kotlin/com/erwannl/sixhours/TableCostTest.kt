package com.erwannl.sixhours

import java.io.File
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import sixhours.CatBody
import sixhours.Crop
import sixhours.Kind
import sixhours.EASEL_AT
import sixhours.LEVELS
import sixhours.Leaves
import sixhours.LID_BOARDS
import sixhours.METRE_ON_TABLE
import sixhours.PLOT
import sixhours.Stand
import sixhours.Sun
import sixhours.TIPPED
import sixhours.Vec
import sixhours.looks
import sixhours.roomAround
import sixhours.sunRail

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
                        // The heaviest of its moods: only one of them is ever drawn.
                        Kind.BED -> file("bed").parts + it.crop!!.looks.map { look -> file(it.crop!!.modelOf(look)) }.maxBy { f -> f.triangles }.parts
                        else -> file(it.kind.name.lowercase()).parts
                    }
                }
            val animals = file("robin").parts + List(3) { file("bee").parts }.flatten() + file("cat").shownOfCat() + file("hedgehog").parts
            val lawn = file("lawn").parts
            val plot = file("plot").parts
            val small = file("cat").shownOfCat() + file("hedgehog").parts
            val shadows = things + plot + small
            // The hand of light is only there in the first garden, in one shape at a time.
            val hand = if (level == LEVELS[0]) file("hand").parts.take(1) else emptyList()
            // The pale shape of a hint: at most the heaviest of what can be moved.
            val pale = level.garden.things.filter { it.movable }.map { palePartsOf(it, plants = true, ::file) }.maxBy { all -> all.sumOf { it.triangles } }
            val sun = Sun(level.place.latitude, level.seasons[0].dayOfYear)
            // The rail of the sun, the names on the box and the light of its four lanterns.
            val rail = listOf(Part("rail", sunRail(sun).triangles.size / 3, 0), Part("names", 8, 0)) + List(4) { Part("lantern", 2, 0) }
            val drawn = things + animals + lawn + plot + hand + pale + rail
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
    fun `every look of every crop has a model, and only lettuce, strawberries and mint need three`() {
        for (crop in Crop.entries) assertEquals(crop.looks.size, crop.looks.map { File("src/main/assets/models/${crop.modelOf(it)}.glb").also { file -> assertTrue(file.exists(), file.name) } }.toSet().size)
        assertEquals(listOf(Crop.LETTUCE, Crop.STRAWBERRY, Crop.MINT), Crop.entries.filter { it.looks.size == 3 })
        assertEquals("fern_sad", Crop.FERN.modelOf(Leaves.DRY))
        assertEquals("mint_dry", Crop.MINT.modelOf(Leaves.DRY))
        assertEquals("mint_sad", Crop.MINT.modelOf(Leaves.PALE))
    }

    @Test
    fun `the cat has every piece that moves, and never more than 3,300 triangles on show`() {
        val cat = file("cat")
        val names = CatBody.entries.map { it.name.lowercase() } + listOf("leg_fl", "leg_fr", "leg_bl", "leg_br", "head", "awake", "asleep", "tail_1", "tail_2", "tail_3")
        assertEquals(names.toSet(), cat.parts.map { it.name }.toSet())
        println("the cat: ${cat.shownOfCat().sumOf { it.triangles }} triangles on show, ${cat.parts.map { "${it.name} ${it.triangles}" }}")
        assertTrue(cat.shownOfCat().sumOf { it.triangles } < 3_300)
    }

    @Test
    fun `a bed first shows its own mood`() {
        val bed = LEVELS[0].garden.beds[0]
        assertEquals(listOf("bed", "tomato"), modelsOf(bed, LEVELS[0].place, look = Leaves.WELL))
        assertEquals(listOf("bed", "tomato_sad"), modelsOf(bed, LEVELS[0].place, look = Leaves.PALE))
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

    @Test
    fun `the box is whole however it is turned, and leaves the lawn free`() {
        for (part in listOf("plot", "brass", "lamps")) {
            val corners = file("plot").corners(part).map { (x, y, z) -> Vec(x.toDouble(), y.toDouble(), z.toDouble()) }
            for (turn in 0 until 360 step 15) {
                val stand = Stand(TIPPED, turn.toDouble())
                corners.forEach { assertTrue(roomAround(EASEL_AT + stand.toRoom(it * METRE_ON_TABLE)) > 0, "$part is cut at $it, turned $turn") }
            }
            // Nothing stands on the lawn, and what stands around it is lower than the frame of a bed, but for the lanterns.
            for (it in corners) {
                val out = maxOf(abs(it.x), abs(it.z)) - PLOT / 2
                assertTrue(it.y < 0.08 || out > 0.2 && it.y < 0.4, "$part at $it")
            }
        }
    }

    @Test
    fun `the lanterns hide nothing of the lawn from a player who looks over them`() {
        val corners = file("plot").corners("brass").filter { it.second > 0f }.map { (x, y, z) -> Vec(x.toDouble(), y.toDouble(), z.toDouble()) }
        for (turn in 0 until 360 step 5) {
            val eye = Stand(TIPPED, turn.toDouble()).eye * (1 / METRE_ON_TABLE)
            for (at in corners) {
                // Where the look over it meets the ground: a bed never comes nearer to the corner than this.
                val ground = eye + (at - eye) * (eye.y / (eye.y - at.y))
                assertTrue(maxOf(abs(ground.x), abs(ground.z)) > PLOT / 2 - 0.25, "$at hides $ground, turned $turn")
            }
        }
    }

    @Test
    fun `the lid is a small file with a board for each place`() {
        val lid = file("lid")
        assertEquals(listOf("east", "west").flatMap { side -> List(LID_BOARDS) { "${side}_$it" } }.toSet(), lid.parts.map { it.name }.toSet())
        assertEquals(1, lid.pictures.size)
        assertTrue(lid.triangles < 1000)
        assertTrue(lid.pictureBytes < 1_500_000)
        // The box with its lid takes no more memory than the tray did, so the first table comes as fast.
        assertTrue(file("plot").pictureBytes + lid.pictureBytes < 12_600_000)
    }
}
