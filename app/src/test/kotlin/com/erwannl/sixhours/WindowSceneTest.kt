package com.erwannl.sixhours

import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import sixhours.Wind
import sixhours.Flight
import sixhours.BEHIND_THE_HOUSE
import sixhours.FOUR
import sixhours.FOUR_TOMATOES
import sixhours.HER_EYES
import sixhours.HER_SUMMER
import sixhours.KITCHEN
import sixhours.KITCHEN_AT
import sixhours.Kind
import sixhours.LEVELS
import sixhours.Vec
import sixhours.propsAround

/** The last scene is built from files that come from Blender and from numbers in core: here they have to agree. */
class WindowSceneTest {
    private val garden = LEVELS[0].garden

    private fun picture(name: String) = File("src/main/assets/models/$name").readBytes()

    @Test
    fun `its game is the first garden in her summer, and not the player's`() {
        val game = herSummer()
        assertEquals(garden, game.garden)
        assertEquals(HER_SUMMER, game.season)
        assertEquals(game.sun.sunrise, game.hour, 0.01)
        assertTrue(LEVELS.indices.all { game.best(it) == null })
    }

    @Test
    fun `the models have the parts that the game moves and paints`() {
        val four = ModelFile("tomato_four").parts.map { it.name }.toSet()
        assertTrue("plants" in four && (1..FOUR).all { "red_$it" in four }, "$four")
        assertTrue(ModelFile("tomato_pot").parts.map { it.name }.containsAll(listOf("plants", "red_1")))
        assertEquals(setOf("room", "curtain_left", "curtain_right"), ModelFile("kitchen").parts.map { it.name }.toSet())
        // Its one picture lies beside it, and is read only when it is needed.
        assertTrue(ModelFile("kitchen").pictures.isEmpty())
    }

    @Test
    fun `the pictures are there, and small`() {
        assertEquals(640 * 640, pixels(picture("window_nobody.jpg")))
        assertEquals(256 * 256, pixels(picture("kitchen_air.jpg")))
        assertEquals(2048 * 2048, pixels(picture("kitchen.jpg")))
        assertTrue(pixels(picture("window_light.jpg")) < 1024 * 1024)
        // How large a PNG is stands at its very beginning, and then that it can be seen through.
        for ((name, wide) in listOf("father.png" to 1408, "window_who.png" to 1280)) {
            val shapes = ByteBuffer.wrap(picture(name))
            assertEquals(wide, shapes.getInt(16), name)
            assertEquals(wide, shapes.getInt(20), name)
            assertEquals(6, shapes[25].toInt(), name)
        }
    }

    @Test
    fun `the clouds go all the way round, and the small sky from pixel to pixel`() {
        assertEquals(0f, aroundPicture(0.0, whole = true))
        assertEquals(1f, aroundPicture(2 * Math.PI, whole = true))
        assertEquals(0.5f / 144, aroundPicture(0.0, whole = false), 1e-6f)
        assertEquals(143.5f / 144, aroundPicture(2 * Math.PI, whole = false), 1e-6f)
    }

    /** Whether a straight line from [from] to [to] goes through a triangle of the [room]. */
    private fun hides(room: List<Array<Vec>>, from: Vec, to: Vec): Boolean {
        val way = to - from
        return room.any { (a, b, c) ->
            val one = b - a
            val two = c - a
            val p = way.cross(two)
            val det = one dot p
            if (abs(det) < 1e-12) return@any false
            val s = from - a
            val u = (s dot p) / det
            val q = s.cross(one)
            val v = (way dot q) / det
            u >= 0 && v >= 0 && u + v <= 1 && (two dot q) / det in 0.0..1.0
        }
    }

    private fun Vec.cross(o: Vec) = Vec(y * o.z - z * o.y, z * o.x - x * o.z, x * o.y - y * o.x)

    private fun triangles(model: String, part: String): List<Array<Vec>> {
        val file = ModelFile(model)
        val corners = file.corners(part).map { (x, y, z) -> Vec(x.toDouble(), y.toDouble(), z.toDouble()) }
        val bytes = ByteBuffer.wrap(file.shape(part).last()).order(ByteOrder.LITTLE_ENDIAN)
        val count = file.parts.first { it.name == part }.triangles * 3
        val wide = bytes.capacity() / count
        val order = List(count) { if (wide >= 4) bytes.getInt(4 * it) else bytes.getShort(2 * it).toInt() and 0xFFFF }
        return order.chunked(3) { (a, b, c) -> arrayOf(corners[a], corners[b], corners[c]) }
    }

    @Test
    fun `from her chair nothing in the kitchen hides a tomato`() {
        val room = triangles("kitchen", "room")
        for (tomato in FOUR_TOMATOES) assertTrue(!hides(room, HER_EYES - KITCHEN_AT, tomato - KITCHEN_AT), "$tomato")
        // And the wall is a wall: beside the window nothing can be seen.
        assertTrue(hides(room, HER_EYES - KITCHEN_AT, Vec(KITCHEN.x + 1.3, 1.0, 0.0) - KITCHEN_AT))
    }

    @Test
    fun `no leaf hides a tomato, from her chair or from the garden`() {
        val bed = garden.beds.first()
        val foot = Vec(bed.x, 0.0, bed.z)
        val leaves = triangles("tomato_four", "plants")
        for (eye in listOf(HER_EYES, Vec(BEHIND_THE_HOUSE.x, 1.6, BEHIND_THE_HOUSE.z))) for (tomato in FOUR_TOMATOES) {
            // Up to its skin: the star and the stalk grow out of it.
            val near = eye + (tomato - eye) * 0.965
            assertTrue(!hides(leaves, eye - foot, near - foot), "$tomato from $eye")
        }
    }

    @Test
    fun `no plant of the border hides a tomato or the window`() {
        val border = LEVELS[0].place.border
        val house = garden.things.first { it.kind == Kind.HOUSE }
        assertTrue(!house.turned)
        val foot = triangles(border, "foot_house").map { all -> Array(3) { all[it] + Vec(house.x, 0.0, house.z) } }
        // Leaning in the wind counts for little: the groups stand beyond the edge of the plot.
        val rest = ModelFile(border).parts.map { it.name }.filter { !it.startsWith("foot_") }.flatMap { triangles(border, it) }
        val plants = foot + rest
        val eye = Vec(BEHIND_THE_HOUSE.x, 1.6, BEHIND_THE_HOUSE.z)
        for (tomato in FOUR_TOMATOES) for (from in listOf(eye, HER_EYES)) assertTrue(!hides(plants, from, tomato), "$tomato from $from")
        for (across in listOf(-0.9, 0.0, 0.9)) for (up in listOf(0.1, 0.5, 0.9)) {
            val at = Vec(KITCHEN.x + across * KITCHEN.halfWide, KITCHEN.low + up * (KITCHEN.high - KITCHEN.low), KITCHEN.outside - 0.01)
            assertTrue(!hides(plants, eye, at), "$at")
        }
        println("the tallest at the foot of the house: ${foot.maxOf { all -> all.maxOf { it.y } }}, on its north side ${foot.filter { it[0].z < KITCHEN.outside }.maxOfOrNull { all -> all.maxOf { it.y } }}")
    }

    @Test
    fun `the scene never draws more than any other garden at full size`() {
        fun of(name: String) = ModelFile(name).triangles
        val level = LEVELS[0]
        val grass = lawnModels(garden, BEHIND_THE_HOUSE, Wind.of(level.place.land)).sumOf { it.model.triangleIndices.size / 3 }
        val things =
            garden.things.sumOf {
                when (it.kind) {
                    Kind.HOUSE -> 0
                    Kind.BED -> of("bed") + of("tomato_four")
                    else -> of(it.kind.name.lowercase())
                }
            }
        val props = garden.propsAround(BEHIND_THE_HOUSE, herSummer().sun).sumOf { of(it.prop.name.lowercase()) }
        val animals = of("robin") + 3 * of("bee") + ModelFile("cat").shownOfCat().sumOf { it.triangles } + of("hedgehog")
        val rest = grass + things + props + animals + ModelFile(MEADOW).atRest + of(level.place.country) + of(level.place.border) + of(level.place.visitor) * Flight.count(level.place.land) + 2 * 48 * 24 * 2 + 1500 + 1100
        // Outside there is the house, and at her table the kitchen: never both.
        val all = rest + maxOf(of(level.place.house) + of("tomato_pot"), of("kitchen"))
        println("the last scene: $all")
        assertTrue(all < 242_000, "$all")
    }
}
