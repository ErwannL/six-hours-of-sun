package com.erwannl.sixhours

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import sixhours.FLOCK_SPARED
import sixhours.Flight
import sixhours.Kind
import sixhours.LANDMARKS
import sixhours.LEVELS
import sixhours.Prop
import sixhours.Sun
import sixhours.Vec
import sixhours.Wind
import sixhours.standingSpot

/** What a headset does not have to draw in the full-size garden: Spare.kt and InsideLawn.kt. */
class SpareTest {
    private fun parts(rule: NoShadow) = ModelFile(rule.file).parts.filter { rule.part == null || it.name == rule.part }

    @Test
    fun `whatever throws no shadow is in its file, and nothing that the rules know is among it`() {
        for (rule in NO_SHADOW) {
            assertTrue(parts(rule).isNotEmpty(), "${rule.file} ${rule.part}")
            assertTrue(rule.file !in listOf("tree", "fence", "pergola", "player", "chair"), rule.file)
            assertTrue(rule.part !in listOf("house", "wall", "foot", "shed", "boards", "bed", "leaves", "trunk"), "${rule.file} ${rule.part}")
        }
        // Only plants that are lower than a hand is long.
        for (crop in NO_SHADOW.filter { it.from == 1 && ModelFile("bed").parts.none { p -> p.name == it.part } && it.file.removeSuffix("_sad") in listOf("fern", "lettuce", "strawberry") }) {
            val corners = ModelFile(crop.file).corners(crop.part!!)
            assertTrue(corners.maxOf { it.second } - corners.minOf { it.second } < 0.36f, crop.file)
        }
    }

    @Test
    fun `no sunbeam that meets a pane of glass gets past its house`() {
        val suns = (0 until 24).flatMap { a -> listOf(4, 12, 25, 40, 60, 80).map { h -> Vec(sin(a * 0.2618) * cos(Math.toRadians(h * 1.0)), sin(Math.toRadians(h * 1.0)), cos(a * 0.2618) * cos(Math.toRadians(h * 1.0))) } }
        for (house in HOUSES) {
            val file = ModelFile(house)
            fun faces(part: String) = file.triangles(part).map { (x, y, z) -> Vec(x.toDouble(), y.toDouble(), z.toDouble()) }.chunked(3)
            val solid = file.parts.map { it.name }.filter { it in listOf("wall", "house", "foot") }.distinct().flatMap(::faces)
            var beams = 0
            var open = 0
            for ((a, b, c) in faces("glass")) for (sun in suns) {
                beams++
                val at = (a + b + c) * (1 / 3.0)
                if (solid.none { it.stops(at, sun) || it.stops(at, sun * -1.0) }) open++
            }
            println("$house: $open of $beams beams")
            assertEquals(0, open, house)
        }
    }

    private fun List<Vec>.stops(from: Vec, way: Vec): Boolean {
        val (a, b, c) = this
        val (e, f) = b - a to c - a
        fun cross(p: Vec, q: Vec) = Vec(p.y * q.z - p.z * q.y, p.z * q.x - p.x * q.z, p.x * q.y - p.y * q.x)
        val p = cross(way, f)
        val det = e dot p
        if (abs(det) < 1e-12) return false
        val t = from - a
        val u = (t dot p) / det
        val q = cross(t, e)
        val v = (way dot q) / det
        return u >= 0 && v >= 0 && u + v <= 1 && (f dot q) / det > 1e-4
    }

    @Test
    fun `the lawn keeps every blade, in fewer pieces`() {
        for (level in LEVELS) {
            val spot = level.garden.standingSpot(Sun(level.place.latitude, level.seasons[0].dayOfYear))
            val lawn = lawnModels(level.garden, spot, Wind.of(level.place.land))
            println("${level.title}: the lawn in ${lawn.size} pieces")
            // A handful of blades is only left where there is no other lane beside it.
            for (beyond in listOf(true, false)) assertTrue(lawn.filter { it.beyond == beyond }.count { it.model.positions.size < 700 } <= 1, level.title)
            for (it in lawn) {
                assertTrue(it.model.triangleIndices.max() < it.model.positions.size)
                assertEquals(it.model.positions.size, it.model.normals!!.size)
                assertEquals(it.model.positions.size, it.model.uv0!!.size)
                // Where it stands is also where its light comes from, so a blade that was put elsewhere would show here.
                if (!it.beyond) it.model.positions.zip(it.model.uv0!!).forEach { (p, light) ->
                    val u = ((p.x + it.at.x) / sixhours.PLOT + 0.5).coerceIn(0.002, 0.998)
                    assertTrue(abs(u - light.x) < 0.02, "${level.title}: $u and ${light.x}")
                }
            }
        }
    }

    /** The table for whoever wants to know what it is worth. */
    @Test
    fun `what each step is worth`() {
        for (level in LEVELS) {
            val files =
                level.garden.things.flatMap { if (it.kind == Kind.BED) listOf("bed", it.crop!!.model) else if (it.kind == Kind.HOUSE) listOf(level.place.house) else listOf(it.kind.name.lowercase()) } +
                    Prop.entries.map { it.model }
            val all = files.sumOf { ModelFile(it).triangles } to files.sumOf { ModelFile(it).parts.size }
            val steps = (0..1).map { step -> files.flatMap { file -> NO_SHADOW.filter { it.file == file && it.from == step }.flatMap(::parts) }.let { it.sumOf { p -> p.triangles } to it.size } }
            println("${level.title}: shadows of ${all.first} triangles in ${all.second} parts. Nobody misses ${steps[0]}, a slow headset ${steps[1]}")
            assertTrue(steps[0].first >= 1512)
        }
        for (place in LANDMARKS) println("${place.label}: a flock of ${Flight.count(place.land)} birds in ${ModelFile(place.visitor).parts.size} parts each becomes ${minOf(FLOCK_SPARED, Flight.count(place.land))}")
    }
}
