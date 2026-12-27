package com.erwannl.sixhours

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import sixhours.Kind

class RaysTest {
    @Test
    fun `a ray in the shade is gone before the wall, and no ray has a blunt end`() {
        for (ray in listOf(rayShape(THREAD), rayShape(WITHOUT_THREAD), shadeShape())) {
            val end = ray.points.maxOf { it.y }
            if (ray.name == "ray") assertEquals(1f, end, 1e-4f) else assertTrue(end < 0.99f)
            for (edge in listOf(end, ray.points.minOf { it.y })) assertTrue(ray.points.filter { it.y == edge }.all { it.x == 0f })
        }
        // On the table a thin thread in a wide haze.
        val table = rayShape(THREAD)
        assertTrue(table.points.maxOf { it.x } > 6 * table.points.takeLast(10).maxOf { it.x })
    }

    /** How many layers of [ray] lie over each other at ([x], [y]). */
    private fun layers(ray: ThinShape, x: Float, y: Float) =
        ray.points.chunked(8).count { layer ->
            layer.chunked(2).map { it[1] }.zipWithNext().any { (a, b) -> y >= a.y && y < b.y && x < a.x + (b.x - a.x) * (y - a.y) / (b.y - a.y) }
        }

    @Test
    fun `the shade is as dark at its sides as in its middle, and fades at both ends`() {
        val shade = shadeShape()
        val middle = layers(shade, 0.01f, 0.5f)
        assertEquals(middle, layers(shade, 0.33f, 0.5f))
        assertTrue((1..49).map { layers(shade, 0.01f, it / 100f) }.zipWithNext().all { (a, b) -> b in a..a + 2 })
        assertTrue((50..99).map { layers(shade, 0.01f, it / 100f) }.zipWithNext().all { (a, b) -> b in a - 2..a })
        // All of it together only dims what is behind it.
        assertTrue(shade.triangles.size / 3 <= 150)
    }

    @Test
    fun `the shade around a thief fades away from its walls`() {
        for (kind in listOf(Kind.HOUSE, Kind.SHED, Kind.FENCE, Kind.TREE)) {
            val shape = shadeAround(kind)
            // How far from the wall each band ends. The first ends nearest, so there most of them lie over each other.
            val ends = shape.points.chunked(shape.points.size / 6).map { band -> band.maxOf { abs(it.x) / SCALE - kind.width / 2 } }
            assertTrue(ends.zipWithNext().all { (a, b) -> b > a + 0.04 } && ends.last() < 0.55, "$kind: $ends")
            assertTrue(shape.triangles.size / 3 <= 700)
        }
    }

    @Test
    fun `a ray costs few triangles`() = assertTrue(rayShape(THREAD).triangles.size / 3 <= 150)

    @Test
    fun `the line around a thief is thin and keeps clear of its walls`() {
        for (kind in listOf(Kind.HOUSE, Kind.SHED, Kind.FENCE)) {
            val out = lineShape(kind).points.map { p -> maxOf(abs(p.x) / SCALE - kind.width / 2, abs(p.z) / SCALE - kind.depth / 2) }
            assertTrue(out.max() < 0.55 && out.max() - 0.15 > 0.1, "$kind: ${out.max()}")
            // Nothing lies inside the walls.
            assertTrue(lineShape(kind).points.none { abs(it.x) / SCALE < kind.width / 2 && abs(it.z) / SCALE < kind.depth / 2 })
        }
    }
}
